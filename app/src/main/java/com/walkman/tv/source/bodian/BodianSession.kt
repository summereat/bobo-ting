package com.walkman.tv.source.bodian

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Bodian (波点音乐 / QQ音乐简洁版) account session.
 *
 * Protocol compatibility based on the open-source `yoho-bodian` plugin
 * (Yohoia/yoho-music-plugin); this is an independent Kotlin implementation (no source copied).
 * Bodian's API is plain REST under bd-api.kuwo.cn with headers naming the app; a login token
 * is bound to the install's device id (`devid`), which we generate once and persist alongside
 * the session. The QR sign-in flow is:
 *   GET  ucenter/login/qrCode            -> qrCode
 *   show https://bodian-oia.kuwo.cn/bodian/download.html?pageName=login_pc&pt=3&id=<qrCode>
 *   GET  ucenter/login/qrCodeStatus      -> status (wait for confirmed)
 *   POST ucenter/users/login {authType:10, qrCode} -> token + uid
 */
class BodianSession(context: Context, private val client: OkHttpClient) {

    data class Session(val uid: String, val token: String)
    data class QrLogin(val qrCode: String, val content: String)

    sealed interface LoginState {
        data object Idle : LoginState
        data class Waiting(val qr: QrLogin) : LoginState
        data class SignedIn(val uid: String) : LoginState
        data class Failed(val message: String) : LoginState
    }

    private val storeFile = File(context.filesDir, "bodian-session.json")

    private val _loginState = MutableStateFlow<LoginState>(LoginState.Idle)
    val loginState: StateFlow<LoginState> = _loginState.asStateFlow()

    @Volatile private var session: Session? = null
    @Volatile private var devidValue: String = ""

    val isSignedIn: Boolean get() = session != null
    val uid: String? get() = session?.uid
    val devid: String get() = devidValue

    init {
        load()
    }

    fun load() {
        runCatching {
            val text = storeFile.readText(Charsets.UTF_8)
            val obj = JSONObject(text)
            devidValue = obj.optString("devid").ifEmpty { newDevid() }
            val token = obj.optString("token")
            val uid = obj.optString("uid")
            session = if (token.isNotEmpty() && uid.isNotEmpty()) Session(uid, token) else null
            if (session != null) _loginState.value = LoginState.SignedIn(uid)
        }.onFailure {
            devidValue = newDevid()
            session = null
            _loginState.value = LoginState.Idle
        }
        if (devidValue.isEmpty()) devidValue = newDevid()
    }

    private fun save() {
        runCatching {
            val obj = JSONObject()
                .put("devid", devidValue)
                .put("uid", session?.uid.orEmpty())
                .put("token", session?.token.orEmpty())
            storeFile.writeText(obj.toString(), Charsets.UTF_8)
        }
    }

    fun signOut() {
        session = null
        save()
        _loginState.value = LoginState.Idle
    }

    private fun newDevid(): String = UUID.randomUUID().toString().replace("-", "").uppercase()

    private fun headers(extra: Map<String, String> = emptyMap()): Map<String, String> {
        val h = linkedMapOf(
            "User-Agent" to UA,
            "plat" to "win",
            "channel" to "W1",
            "ver" to "1.1.7",
            "svrver" to "13",
            "api-ver" to "application/json",
            "brand" to "Windows",
            "net" to "wifi",
            "devid" to devidValue,
            "qimei36" to devidValue,
        )
        session?.let { s ->
            h["uid"] = s.uid
            h["token"] = s.token
        }
        h.putAll(extra)
        return h
    }

    /** Raw Bodian API call returning the `data` envelope. Throws on HTTP / API errors. */
    suspend fun api(
        path: String,
        query: Map<String, Any?> = emptyMap(),
        postBody: Map<String, Any?>? = null,
        withSession: Boolean = true,
    ): JSONObject = withContext(Dispatchers.IO) {
        val q = StringBuilder()
        fun appendQ(k: String, v: Any?) {
            if (v == null) return
            if (q.isNotEmpty()) q.append('&')
            q.append(k).append('=').append(java.net.URLEncoder.encode(v.toString(), "UTF-8"))
        }
        if (withSession) session?.let { s ->
            appendQ("uid", s.uid)
            appendQ("token", s.token)
        }
        query.forEach { (k, v) -> appendQ(k, v) }
        val url = API + path + if (q.isNotEmpty()) "?$q" else ""
        val builder = Request.Builder().url(url)
        headers().forEach { (k, v) -> builder.header(k, v) }
        if (postBody != null) {
            val json = JSONObject().apply { postBody.forEach { (k, v) -> if (v != null) put(k, v) } }
            builder.post(json.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        }
        client.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("波点接口 HTTP ${resp.code}")
            val env = runCatching { JSONObject(body) }.getOrNull()
                ?: throw IllegalStateException("波点接口返回无效数据")
            val code = env.optInt("code", -1)
            if (code != 200) {
                if (code == -101 || code == 11012) {
                    session = null
                    save()
                    _loginState.value = LoginState.Idle
                    throw IllegalStateException("波点登录已过期，请重新扫码")
                }
                throw IllegalStateException("波点接口错误 $code")
            }
            env.optJSONObject("data") ?: JSONObject()
        }
    }

    /** Step 1 of QR sign-in: get a QR code to display on the TV. */
    suspend fun beginQrLogin(): QrLogin {
        val data = api("ucenter/login/qrCode", withSession = false)
        val qr = data.optString("qrCode").ifEmpty { data.optString("qrcode") }
        if (qr.isEmpty()) throw IllegalStateException("未获取到波点登录二维码")
        val content = "https://bodian-oia.kuwo.cn/bodian/download.html?pageName=login_pc&pt=3&id=$qr"
        _loginState.value = LoginState.Waiting(QrLogin(qr, content))
        return QrLogin(qr, content)
    }

    /** Poll until the user confirms on their phone, then exchange for a session. */
    suspend fun awaitQrLogin(qr: QrLogin, timeoutMs: Long = 240_000L): Session {
        val start = System.currentTimeMillis()
        try {
            // Bodian qrCodeStatus semantics (per yoho-bodian):
            //   status = 1 -> waiting for scan / confirmation
            //   status = 2 -> QR code expired
            //   status = 3 -> confirmed on the phone, ready to exchange for a token
            var confirmed = false
            while (System.currentTimeMillis() - start < timeoutMs) {
                kotlinx.coroutines.delay(1500)
                val status = runCatching {
                    api("ucenter/login/qrCodeStatus", mapOf("qrCode" to qr.qrCode), withSession = false)
                }.getOrNull()
                val code = status?.optInt("status", -1) ?: -1
                if (code == 2) throw IllegalStateException("登录二维码已过期，请重新扫码")
                if (code == 3) {
                    confirmed = true
                    break
                }
            }
            if (!confirmed) throw IllegalStateException("登录超时，请重新扫码")

            // The phone confirmed it; the token may take a moment to be issued, so retry briefly.
            var lastError: Exception? = null
            repeat(5) { attempt ->
                val answer = runCatching {
                    api(
                        "ucenter/users/login",
                        postBody = mapOf("authType" to 10, "qrCode" to qr.qrCode),
                        withSession = false,
                    )
                }.getOrElse {
                    lastError = it as? Exception ?: IllegalStateException(it.message)
                    null
                }
                val token = answer?.optString("token").orEmpty()
                val uid = answer?.optString("id").orEmpty()
                    .ifEmpty { answer?.optJSONObject("userInfo")?.optString("id").orEmpty() }
                if (token.isNotEmpty() && uid.isNotEmpty()) {
                    val s = Session(uid, token)
                    session = s
                    save()
                    _loginState.value = LoginState.SignedIn(uid)
                    return s
                }
                if (lastError == null) lastError = IllegalStateException("波点未返回登录凭证")
                if (attempt < 4) kotlinx.coroutines.delay(1000)
            }
            throw lastError ?: IllegalStateException("波点未返回登录凭证")
        } catch (e: Exception) {
            // Reset the UI state so the button returns to "扫码登录波点会员" after a failure.
            if (_loginState.value is LoginState.Waiting) _loginState.value = LoginState.Idle
            throw e
        }
    }

    companion object {
        const val API = "https://bd-api.kuwo.cn/api/"
        const val UA = "Dart/3.3 (dart:io)"
    }
}
