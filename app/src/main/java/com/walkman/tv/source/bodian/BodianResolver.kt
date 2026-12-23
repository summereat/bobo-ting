package com.walkman.tv.source.bodian

import com.walkman.tv.data.model.Quality
import com.walkman.tv.source.ResolveOrigin
import com.walkman.tv.source.ResolvedTrack
import org.json.JSONObject

/**
 * Resolves play URLs using the signed-in Bodian member session.
 *
 * Bodian's `musicId` is the same Kuwo rid that walkman-tv's catalog uses (`track.songmid`), so
 * every Kuwo search result — including VIP / lossless tracks — can be played with the user's
 * Bodian membership instead of Kuwo's DRM placeholder.
 *
 * Bit rate param is a string (`320kmp3` / `128kmp3`) — numeric `320` silently falls back to 128k.
 * Response `data.audioHttpsUrl` / `data.audioUrl` is a signed direct link.
 */
class BodianResolver(private val session: BodianSession) {

    class Unavailable(message: String) : Exception(message)

    suspend fun resolve(songmid: String, preferred: Quality): ResolvedTrack {
        if (!session.isSignedIn) throw Unavailable("未登录波点会员")
        val rid = songmid.filter { it.isDigit() }
        if (rid.isEmpty()) throw Unavailable("无效的歌曲 ID")

        val tiers = bitrateLadder(preferred)
        var best: Result? = null
        for (br in tiers) {
            val data = runCatching {
                session.api(
                    "play/music/v2/audioUrl",
                    query = mapOf(
                        "devId" to session.devid,
                        "musicId" to rid,
                        "br" to br,
                        "freeSign" to "",
                    ),
                )
            }.getOrNull() ?: continue

            // MP3 is decoded by the system decoder; FLAC is decoded by the bundled libFLAC
            // extension (LibflacAudioRenderer) — this TV's Android 6 has no system FLAC decoder.
            val format = data.optString("format").lowercase()
            if (format != "mp3" && format != "flac") continue
            val url = safeURL(data.optString("audioHttpsUrl")) ?: safeURL(data.optString("audioUrl"))
            if (url == null) continue
            val bitRate = data.optInt(
                "bitrate",
                when (br) {
                    "320kmp3" -> 320
                    "2000", "20000" -> 2000
                    else -> 128
                },
            )
            val quality = when {
                // 无损 FLAC：保留用户选的无损档位（Hi-Res 24bit / Hi-Res 高解析），
                // 播放页 displayQuality 会按 AudioSpecProbe 实测位深自动只降不升：
                //   24bit → 显示 Hi-Res；16bit → 自动降为 FLAC（SQ）并显示 FLAC 16bit/44.1kHz。
                // 其它档（无损 FLAC / 臻品全景声 / 母带等，波点拿不到对应格式）按普通 FLAC 显示。
                format == "flac" -> when (preferred) {
                    Quality.FLAC24, Quality.HIRES -> preferred
                    else -> Quality.FLAC
                }
                bitRate >= 320 -> Quality.K320
                else -> Quality.K128
            }
            val candidate = Result(url, quality, bitRate)
            val prev = best
            if (prev == null || qualityRank(quality) > qualityRank(prev.quality) ||
                (qualityRank(quality) == qualityRank(prev.quality) && bitRate > prev.bitRate)) {
                best = candidate
            }
            if (qualityRank(quality) >= qualityRank(targetQuality(preferred))) break
        }
        return best?.let { ResolvedTrack(it.url, ResolveOrigin.BodianMember, it.quality, null) }
            ?: throw Unavailable("波点会员无法播放这首歌曲")
    }

    private data class Result(val url: String, val quality: Quality, val bitRate: Int)

    private fun targetQuality(q: Quality): Quality = when (q) {
        Quality.K128 -> Quality.K128
        Quality.K320 -> Quality.K320
        else -> Quality.FLAC
    }

    /**
     * 实测（真实会员 token，2026-12）波点 `play/music/v2/audioUrl` 的 br 参数约定：
     *   - MP3 档 br 必须是字符串：有效值只有 `128kmp3` 和 `320kmp3`；数字 `320` 或任何无效字符串都会兜底返回 128k MP3。
     *   - 无损档用数字 `2000` / `20000`，返回 FLAC（16bit/44.1kHz，完整曲目）。
     *   - 无损优先 FLAC，不可用（无权限/无 FLAC 版本）时逐级回落到 320kmp3 → 128kmp3。
     */
    private fun bitrateLadder(q: Quality): List<String> = when (q) {
        Quality.K128 -> listOf("128kmp3")
        Quality.K320 -> listOf("320kmp3", "128kmp3")
        else -> listOf("2000", "20000", "320kmp3", "128kmp3")
    }

    private fun qualityRank(q: Quality): Int = when (q) {
        Quality.K128 -> 1
        Quality.K320 -> 2
        else -> 3
    }

    private fun safeURL(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        return if (s.startsWith("https://") || s.startsWith("http://")) s else null
    }
}
