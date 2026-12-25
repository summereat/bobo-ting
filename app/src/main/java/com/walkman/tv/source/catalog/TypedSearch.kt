package com.walkman.tv.source.catalog

import com.walkman.tv.data.model.Quality
import com.walkman.tv.data.model.SearchAlbum
import com.walkman.tv.data.model.SearchArtist
import com.walkman.tv.data.model.SearchKind
import com.walkman.tv.data.model.SearchMv
import com.walkman.tv.data.model.SearchSlice
import com.walkman.tv.data.model.SearchUser
import com.walkman.tv.data.model.SonglistInfo
import com.walkman.tv.data.model.SourceID
import com.walkman.tv.data.model.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

/**
 * 分类搜索：歌曲、视频、专辑、歌单、歌词、歌手、用户。
 * [source] 为 null 时合并各平台当前页。每页 30 条，[page] 从 1 开始。
 */
class TypedSearch(
    private val http: CatalogHttp,
    private val catalogs: Catalogs,
    private val songlists: Songlists,
) {
    fun supports(source: SourceID?, kind: SearchKind): Boolean {
        val platforms = platformsFor(kind)
        return if (source == null) platforms.isNotEmpty() else source in platforms
    }

    suspend fun songs(source: SourceID?, keyword: String, page: Int): SearchSlice<Track> {
        val platforms = selected(source, SearchKind.Song)
        val pages = coroutineScope {
            platforms.map { src -> async { src to runCatching { catalogs.search(src, keyword, page) }.getOrDefault(emptyList()) } }.awaitAll()
        }
        val items = if (source == null) interleave(pages) else pages.flatMap { it.second }
        val total = items.size
        val hasMore = pages.any { it.second.size >= PAGE }
        return SearchSlice(items, total, hasMore)
    }

    suspend fun lyrics(source: SourceID?, keyword: String, page: Int): SearchSlice<Track> =
        merge(source, SearchKind.Lyric, page) { src, p -> lyricPage(src, keyword, p) }

    suspend fun playlists(source: SourceID?, keyword: String, page: Int): SearchSlice<SonglistInfo> =
        merge(source, SearchKind.Playlist, page) { src, p ->
            val items = songlists.serviceFor(src)?.search(keyword, p).orEmpty()
            SearchSlice(items, items.size, items.size >= PAGE)
        }

    suspend fun albums(source: SourceID?, keyword: String, page: Int): SearchSlice<SearchAlbum> =
        merge(source, SearchKind.Album, page) { src, p -> albumPage(src, keyword, p) }

    suspend fun artists(source: SourceID?, keyword: String, page: Int): SearchSlice<SearchArtist> =
        merge(source, SearchKind.Artist, page) { src, p -> artistPage(src, keyword, p) }

    suspend fun mvs(source: SourceID?, keyword: String, page: Int): SearchSlice<SearchMv> =
        merge(source, SearchKind.Mv, page) { src, p -> mvPage(src, keyword, p) }

    suspend fun users(source: SourceID?, keyword: String, page: Int): SearchSlice<SearchUser> =
        merge(source, SearchKind.User, page) { src, p -> userPage(src, keyword, p) }

    suspend fun albumTracks(album: SearchAlbum): List<Track> = runCatching {
        when (album.source) {
            SourceID.KW -> kuwoAlbumTracks(album.id)
            SourceID.TX -> qqAlbumTracks(album.id)
            SourceID.KG -> kugouAlbumTracks(album.id)
            SourceID.WY -> neteaseAlbumTracks(album.id)
            else -> emptyList()
        }
    }.getOrDefault(emptyList())

    suspend fun artistTracks(artist: SearchArtist): List<Track> = runCatching {
        when (artist.source) {
            SourceID.KW -> kuwoArtistTracks(artist.id)
            SourceID.TX -> qqArtistTracks(artist.id)
            SourceID.KG -> kugouArtistTracks(artist.id)
            SourceID.WY -> neteaseArtistTracks(artist.id)
            else -> emptyList()
        }
    }.getOrDefault(emptyList())

    suspend fun userPlaylists(user: SearchUser): List<SonglistInfo> = runCatching {
        when (user.source) {
            SourceID.TX -> qqUserPlaylists(user)
            SourceID.WY -> neteaseUserPlaylists(user)
            else -> emptyList()
        }
    }.getOrDefault(emptyList())

    fun mvTrack(mv: SearchMv): Track = Track(
        id = Track.makeID(mv.source, "mv_${mv.id}"),
        name = mv.name,
        singer = mv.artist,
        source = mv.source,
        songmid = mv.id,
        picURL = mv.picURL,
        extras = mapOf("mvId" to mv.id),
    )

    private suspend fun <T> merge(
        source: SourceID?,
        kind: SearchKind,
        page: Int,
        fetch: suspend (SourceID, Int) -> SearchSlice<T>,
    ): SearchSlice<T> {
        val platforms = selected(source, kind)
        if (platforms.isEmpty()) return SearchSlice(emptyList(), 0, false)
        val pages = coroutineScope {
            platforms.map { src -> async { runCatching { fetch(src, page) }.getOrDefault(SearchSlice(emptyList(), 0, false)) } }.awaitAll()
        }
        val items = pages.flatMap { it.items }
        val total = pages.sumOf { it.total.coerceAtLeast(it.items.size) }
        return SearchSlice(items, total, pages.any { it.hasMore })
    }

    private fun selected(source: SourceID?, kind: SearchKind): List<SourceID> {
        val platforms = platformsFor(kind)
        return if (source == null) platforms else platforms.filter { it == source }
    }

    private fun platformsFor(kind: SearchKind): List<SourceID> = when (kind) {
        SearchKind.Song, SearchKind.Playlist, SearchKind.Album, SearchKind.Artist ->
            listOf(SourceID.KW, SourceID.KG, SourceID.TX, SourceID.WY)
        SearchKind.Mv -> listOf(SourceID.KG, SourceID.TX, SourceID.WY)
        SearchKind.Lyric -> listOf(SourceID.TX, SourceID.WY)
        SearchKind.User -> listOf(SourceID.TX, SourceID.WY)
    }

    private fun interleave(pages: List<Pair<SourceID, List<Track>>>): List<Track> {
        val order = listOf(SourceID.KW, SourceID.WY, SourceID.KG, SourceID.TX)
        val map = pages.toMap()
        val iters = order.associateWith { (map[it] ?: emptyList()).iterator() }
        val out = mutableListOf<Track>()
        var going = true
        while (going) {
            going = false
            for (src in order) {
                val it = iters[src] ?: continue
                if (it.hasNext()) {
                    out.add(it.next())
                    going = true
                }
            }
        }
        return out
    }

    // ---- lyric --------------------------------------------------------------------------------

    private suspend fun lyricPage(source: SourceID, keyword: String, page: Int): SearchSlice<Track> = when (source) {
        SourceID.TX -> qqSongPage(keyword, page, searchType = 7)
        SourceID.WY -> neteaseSongPage(keyword, page, type = 1006)
        else -> SearchSlice(emptyList(), 0, false)
    }

    // ---- album --------------------------------------------------------------------------------

    private suspend fun albumPage(source: SourceID, keyword: String, page: Int): SearchSlice<SearchAlbum> = when (source) {
        SourceID.KW -> kuwoAlbums(keyword, page)
        SourceID.TX -> qqAlbums(keyword, page)
        SourceID.KG -> kugouAlbums(keyword, page)
        SourceID.WY -> neteaseAlbums(keyword, page)
        else -> SearchSlice(emptyList(), 0, false)
    }

    private suspend fun kuwoAlbums(keyword: String, page: Int): SearchSlice<SearchAlbum> {
        val url = "http://search.kuwo.cn/r.s?all=${urlEncode(keyword)}&ft=album&itemset=web_2013&client=kt" +
            "&pn=${page - 1}&rn=$PAGE&rformat=json&encoding=utf8&mobi=1"
        val json = JSONObject(http.getText(url, UA))
        val base = json.optString("BASEPICPATH")
        val list = json.optJSONArray("albumlist") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("albumid")?.toString()?.ifEmpty { null } ?: return@mapNotNull null
            SearchAlbum(
                id = id,
                source = SourceID.KW,
                name = d.optString("name").decodeHtmlEntities().ifEmpty { "未知专辑" },
                artist = d.optString("artist").decodeHtmlEntities(),
                picURL = kuwoPic(d.optString("img").ifEmpty { d.optString("hts_img") }.ifEmpty { d.optString("pic") }, base),
                songCount = d.optString("musiccnt").toIntOrNull() ?: d.optInt("musiccnt").takeIf { it > 0 },
                publishTime = d.optString("pub").ifEmpty { null },
            )
        }
        return slice(items, json.optString("TOTAL").toIntOrNull() ?: json.optInt("TOTAL"), page, PAGE)
    }

    private suspend fun qqAlbums(keyword: String, page: Int): SearchSlice<SearchAlbum> {
        val data = qqData(keyword, page, 2) ?: return SearchSlice(emptyList(), 0, false)
        val list = data.optJSONObject("body")?.optJSONObject("album")?.optJSONArray("list") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.optString("albumMID").ifEmpty { return@mapNotNull null }
            SearchAlbum(
                id = id,
                source = SourceID.TX,
                name = d.optString("albumName").decodeHtmlEntities().ifEmpty { "未知专辑" },
                artist = d.optString("singerName").decodeHtmlEntities(),
                picURL = d.optString("albumPic").ifEmpty { null },
                songCount = d.optInt("song_count").takeIf { it > 0 },
                publishTime = d.optString("publicTime").ifEmpty { null },
            )
        }
        return slice(items, data.optJSONObject("meta")?.optInt("sum") ?: items.size, page)
    }

    private suspend fun kugouAlbums(keyword: String, page: Int): SearchSlice<SearchAlbum> {
        val url = "http://mobilecdn.kugou.com/api/v3/search/album?format=json&keyword=${urlEncode(keyword)}" +
            "&page=$page&pagesize=$PAGE&showtype=1"
        val data = JSONObject(http.getText(url, UA)).optJSONObject("data") ?: return SearchSlice(emptyList(), 0, false)
        val list = data.optJSONArray("info") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("albumid")?.toString()?.ifEmpty { null } ?: return@mapNotNull null
            SearchAlbum(
                id = id,
                source = SourceID.KG,
                name = d.optString("albumname").decodeHtmlEntities().ifEmpty { "未知专辑" },
                artist = d.optString("singername").decodeHtmlEntities(),
                picURL = d.optString("imgurl").ifEmpty { null }?.replace("{size}", "240"),
                songCount = d.optInt("songcount").takeIf { it > 0 },
                publishTime = d.optString("publishtime").take(10).ifEmpty { null },
            )
        }
        return slice(items, data.optInt("total"), page)
    }

    private suspend fun neteaseAlbums(keyword: String, page: Int): SearchSlice<SearchAlbum> {
        val result = neteaseResult(keyword, page, 10) ?: return SearchSlice(emptyList(), 0, false)
        val list = result.optJSONArray("albums") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("id")?.toString() ?: return@mapNotNull null
            SearchAlbum(
                id = id,
                source = SourceID.WY,
                name = d.optString("name").ifEmpty { "未知专辑" },
                artist = d.optJSONObject("artist")?.optString("name").orEmpty(),
                picURL = d.optString("picUrl").ifEmpty { null },
                songCount = d.optInt("size").takeIf { it > 0 },
            )
        }
        return slice(items, result.optInt("albumCount"), page)
    }

    // ---- artist -------------------------------------------------------------------------------

    private suspend fun artistPage(source: SourceID, keyword: String, page: Int): SearchSlice<SearchArtist> = when (source) {
        SourceID.KW -> kuwoArtists(keyword, page)
        SourceID.TX -> qqArtists(keyword, page)
        SourceID.KG -> kugouArtists(keyword, page)
        SourceID.WY -> neteaseArtists(keyword, page)
        else -> SearchSlice(emptyList(), 0, false)
    }

    private suspend fun kuwoArtists(keyword: String, page: Int): SearchSlice<SearchArtist> {
        val url = "http://search.kuwo.cn/r.s?client=kt&all=${urlEncode(keyword)}&pn=${page - 1}&rn=$PAGE" +
            "&ft=artist&encoding=utf8&rformat=json&mobi=1"
        val text = http.getText(url, UA)
        val json = runCatching { JSONObject(text) }.getOrNull()
        val list = json?.optJSONArray("abslist") ?: KuwoTolerantJSON.array(text, "abslist")
        val base = json?.optString("BASEPICPATH").orEmpty().ifEmpty { "http://img1.kuwo.cn/star/starheads/" }
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("ARTISTID")?.toString()?.ifEmpty { null } ?: return@mapNotNull null
            SearchArtist(
                id = id,
                source = SourceID.KW,
                name = d.optString("ARTIST").decodeHtmlEntities().ifEmpty { "未知歌手" },
                picURL = kuwoPic(d.optString("hts_PICPATH").ifEmpty { d.optString("PICPATH") }, base),
                songCount = d.optString("SONGNUM").toIntOrNull(),
                albumCount = d.optString("ALBUMNUM").toIntOrNull(),
            )
        }
        val total = json?.optString("TOTAL")?.toIntOrNull() ?: items.size
        return slice(items, total, page)
    }

    private suspend fun qqArtists(keyword: String, page: Int): SearchSlice<SearchArtist> {
        val data = qqData(keyword, page, 1) ?: return SearchSlice(emptyList(), 0, false)
        val list = data.optJSONObject("body")?.optJSONObject("singer")?.optJSONArray("list") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.optString("singerMID").ifEmpty { return@mapNotNull null }
            SearchArtist(
                id = id,
                source = SourceID.TX,
                name = d.optString("singerName").decodeHtmlEntities().ifEmpty { "未知歌手" },
                picURL = d.optString("singerPic").ifEmpty { null },
                songCount = d.optInt("songNum").takeIf { it > 0 },
                albumCount = d.optInt("albumNum").takeIf { it > 0 },
            )
        }
        return slice(items, data.optJSONObject("meta")?.optInt("sum") ?: items.size, page)
    }

    private suspend fun kugouArtists(keyword: String, page: Int): SearchSlice<SearchArtist> {
        val url = "http://mobilecdn.kugou.com/api/v3/search/singer?format=json&keyword=${urlEncode(keyword)}" +
            "&page=$page&pagesize=$PAGE"
        val json = JSONObject(http.getText(url, UA))
        val list = json.optJSONArray("data") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("singerid")?.toString()?.ifEmpty { null } ?: return@mapNotNull null
            SearchArtist(
                id = id,
                source = SourceID.KG,
                name = d.optString("singername").decodeHtmlEntities().ifEmpty { "未知歌手" },
                picURL = d.optString("imgurl").ifEmpty { null }?.replace("{size}", "240"),
            )
        }
        return SearchSlice(items, items.size, items.size >= PAGE)
    }

    private suspend fun neteaseArtists(keyword: String, page: Int): SearchSlice<SearchArtist> {
        val result = neteaseResult(keyword, page, 100) ?: return SearchSlice(emptyList(), 0, false)
        val list = result.optJSONArray("artists") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("id")?.toString() ?: return@mapNotNull null
            SearchArtist(
                id = id,
                source = SourceID.WY,
                name = d.optString("name").ifEmpty { "未知歌手" },
                picURL = d.optString("picUrl").ifEmpty { d.optString("img1v1Url") }.ifEmpty { null },
                songCount = d.optInt("musicSize").takeIf { it > 0 },
                albumCount = d.optInt("albumSize").takeIf { it > 0 },
            )
        }
        return slice(items, result.optInt("artistCount"), page)
    }

    // ---- mv -----------------------------------------------------------------------------------

    private suspend fun mvPage(source: SourceID, keyword: String, page: Int): SearchSlice<SearchMv> = when (source) {
        SourceID.TX -> qqMvs(keyword, page)
        SourceID.KG -> kugouMvs(keyword, page)
        SourceID.WY -> neteaseMvs(keyword, page)
        else -> SearchSlice(emptyList(), 0, false)
    }

    private suspend fun qqMvs(keyword: String, page: Int): SearchSlice<SearchMv> {
        val data = qqData(keyword, page, 4) ?: return SearchSlice(emptyList(), 0, false)
        val list = data.optJSONObject("body")?.optJSONObject("mv")?.optJSONArray("list") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.optString("v_id").ifEmpty { d.optString("vid") }.ifEmpty { return@mapNotNull null }
            SearchMv(
                id = id,
                source = SourceID.TX,
                name = d.optString("mv_name").decodeHtmlEntities().ifEmpty { "未知视频" },
                artist = d.optString("singer_name").decodeHtmlEntities(),
                picURL = d.optString("mv_pic_url").ifEmpty { null },
            )
        }
        return slice(items, data.optJSONObject("meta")?.optInt("sum") ?: items.size, page)
    }

    private suspend fun kugouMvs(keyword: String, page: Int): SearchSlice<SearchMv> {
        val url = "http://mvsearch.kugou.com/mv_search?keyword=${urlEncode(keyword)}&page=$page&pagesize=$PAGE" +
            "&platform=WebFilter&userid=-1&iscorrection=1"
        val data = JSONObject(http.getText(url, UA)).optJSONObject("data") ?: return SearchSlice(emptyList(), 0, false)
        val list = data.optJSONArray("lists") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.optString("MvHash").ifEmpty { return@mapNotNull null }
            val pic = d.optString("Pic")
            SearchMv(
                id = id,
                source = SourceID.KG,
                name = d.optString("MvName").ifEmpty { d.optString("FileName") }.ifEmpty { "未知视频" },
                artist = d.optString("SingerName"),
                picURL = pic.takeIf { it.startsWith("http") },
            )
        }
        return slice(items, data.optInt("total"), page)
    }

    private suspend fun neteaseMvs(keyword: String, page: Int): SearchSlice<SearchMv> {
        val result = neteaseResult(keyword, page, 1004) ?: return SearchSlice(emptyList(), 0, false)
        val list = result.optJSONArray("mvs") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("id")?.toString() ?: return@mapNotNull null
            SearchMv(
                id = id,
                source = SourceID.WY,
                name = d.optString("name").ifEmpty { "未知视频" },
                artist = d.optString("artistName"),
                picURL = d.optString("cover").ifEmpty { null },
            )
        }
        return slice(items, result.optInt("mvCount"), page)
    }

    // ---- user ---------------------------------------------------------------------------------

    private suspend fun userPage(source: SourceID, keyword: String, page: Int): SearchSlice<SearchUser> = when (source) {
        SourceID.TX -> qqUsers(keyword, page)
        SourceID.WY -> neteaseUsers(keyword, page)
        else -> SearchSlice(emptyList(), 0, false)
    }

    private suspend fun qqUsers(keyword: String, page: Int): SearchSlice<SearchUser> {
        val data = qqData(keyword, page, 8) ?: return SearchSlice(emptyList(), 0, false)
        val list = data.optJSONObject("body")?.optJSONObject("user")?.optJSONArray("list") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.optString("encrypt_uin").ifEmpty { return@mapNotNull null }
            val fans = d.optInt("fans_num")
            SearchUser(
                id = id,
                source = SourceID.TX,
                name = d.optString("title").decodeHtmlEntities().ifEmpty { "未知用户" },
                picURL = d.optString("pic").ifEmpty { null },
                subtitle = if (fans > 0) "粉丝 ${formatPlayCount(fans.toLong())}" else null,
            )
        }
        return slice(items, data.optJSONObject("meta")?.optInt("sum") ?: items.size, page)
    }

    private suspend fun neteaseUsers(keyword: String, page: Int): SearchSlice<SearchUser> {
        val result = neteaseResult(keyword, page, 1002) ?: return SearchSlice(emptyList(), 0, false)
        val list = result.optJSONArray("userprofiles") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("userId")?.toString() ?: return@mapNotNull null
            val fans = d.optInt("followeds")
            SearchUser(
                id = id,
                source = SourceID.WY,
                name = d.optString("nickname").ifEmpty { "未知用户" },
                picURL = d.optString("avatarUrl").ifEmpty { null },
                subtitle = if (fans > 0) "粉丝 ${formatPlayCount(fans.toLong())}" else d.optString("signature").ifEmpty { null },
            )
        }
        return slice(items, result.optInt("userprofileCount"), page)
    }

    // ---- detail -------------------------------------------------------------------------------

    private suspend fun kuwoAlbumTracks(albumId: String): List<Track> {
        val url = "http://wapi.kuwo.cn/api/www/album/albumInfo?albumId=$albumId&pn=1&rn=100"
        val list = JSONObject(http.getText(url, REFERER_KW)).optJSONObject("data")?.optJSONArray("musicList") ?: return emptyList()
        return (0 until list.length()).mapNotNull { kuwoDetailTrack(list.optJSONObject(it)) }
    }

    private suspend fun kuwoArtistTracks(artistId: String): List<Track> {
        val url = "http://wapi.kuwo.cn/api/www/artist/artistMusic?artistid=$artistId&pn=1&rn=50"
        val list = JSONObject(http.getText(url, REFERER_KW)).optJSONObject("data")?.optJSONArray("list") ?: return emptyList()
        return (0 until list.length()).mapNotNull { kuwoDetailTrack(list.optJSONObject(it)) }
    }

    private fun kuwoDetailTrack(d: JSONObject?): Track? {
        d ?: return null
        val rid = d.opt("rid")?.toString()?.ifEmpty { null }
            ?: d.optString("musicrid").replace("MUSIC_", "").ifEmpty { null }
            ?: return null
        val extras = mutableMapOf<String, String>()
        if (d.optInt("hasmv") == 1) extras["mvId"] = rid
        val qs = mutableListOf(Quality.K128, Quality.K320)
        if (d.optInt("hasLossless") == 1) qs.add(Quality.FLAC)
        return Track(
            id = Track.makeID(SourceID.KW, rid),
            name = d.optString("name").decodeHtmlEntities().ifEmpty { "未知" },
            singer = d.optString("artist").decodeHtmlEntities().ifEmpty { "未知歌手" },
            albumName = d.optString("album").decodeHtmlEntities().ifEmpty { null },
            albumId = d.opt("albumid")?.toString(),
            source = SourceID.KW,
            songmid = rid,
            duration = d.optInt("duration").takeIf { it > 0 },
            picURL = d.optString("pic").ifEmpty { d.optString("albumpic") }.ifEmpty { null },
            qualities = qs,
            extras = extras,
        )
    }

    private suspend fun qqAlbumTracks(albumMid: String): List<Track> {
        val url = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_album_info_cp.fcg?albummid=$albumMid" +
            "&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
        val data = JSONObject(http.getText(url, REFERER_QQ)).optJSONObject("data") ?: return emptyList()
        val albumName = data.optString("name")
        val list = data.optJSONArray("list") ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val mid = d.optString("songmid").ifEmpty { return@mapNotNull null }
            qqSimpleTrack(
                mid = mid,
                name = d.optString("songname"),
                singer = joinSingers(d.optJSONArray("singer")),
                albumName = d.optString("albumname").ifEmpty { albumName },
                albumMid = d.optString("albummid").ifEmpty { albumMid },
                duration = d.optInt("interval").takeIf { it > 0 },
                mediaMid = d.optString("strMediaMid"),
                songId = d.opt("songid")?.toString(),
                mvId = d.optString("vid"),
            )
        }
    }

    private suspend fun qqArtistTracks(singerMid: String): List<Track> {
        val req = JSONObject().put(
            "singer",
            JSONObject()
                .put("module", "musichall.song_list_server")
                .put("method", "GetSingerSongList")
                .put("param", JSONObject().put("singermid", singerMid).put("order", 1).put("begin", 0).put("num", 50)),
        )
        val list = JSONObject(http.postJson("https://u.y.qq.com/cgi-bin/musicu.fcg", req.toString(), REFERER_QQ))
            .optJSONObject("singer")?.optJSONObject("data")?.optJSONArray("songList") ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val info = list.optJSONObject(i)?.optJSONObject("songInfo") ?: return@mapNotNull null
            val mid = info.optString("mid").ifEmpty { return@mapNotNull null }
            val album = info.optJSONObject("album")
            val file = info.optJSONObject("file")
            qqSimpleTrack(
                mid = mid,
                name = info.optString("name"),
                singer = joinSingers(info.optJSONArray("singer")),
                albumName = album?.optString("name"),
                albumMid = album?.optString("mid"),
                duration = info.optInt("interval").takeIf { it > 0 },
                mediaMid = file?.optString("media_mid"),
                songId = info.opt("id")?.toString(),
                mvId = info.optJSONObject("mv")?.optString("vid"),
            )
        }
    }

    private fun qqSimpleTrack(
        mid: String,
        name: String,
        singer: String,
        albumName: String?,
        albumMid: String?,
        duration: Int?,
        mediaMid: String?,
        songId: String?,
        mvId: String?,
    ): Track {
        val extras = mutableMapOf<String, String>()
        albumMid?.takeIf { it.isNotEmpty() }?.let { extras["albumMid"] = it }
        mediaMid?.takeIf { it.isNotEmpty() }?.let { extras["strMediaMid"] = it }
        songId?.takeIf { it.isNotEmpty() }?.let { extras["songId"] = it }
        mvId?.takeIf { it.isNotEmpty() }?.let { extras["mvId"] = it }
        return Track(
            id = Track.makeID(SourceID.TX, mid),
            name = name.decodeHtmlEntities().ifEmpty { "未知" },
            singer = singer.ifEmpty { "未知歌手" },
            albumName = albumName?.decodeHtmlEntities()?.ifEmpty { null },
            source = SourceID.TX,
            songmid = mid,
            duration = duration,
            picURL = albumMid?.takeIf { it.isNotEmpty() }?.let { "https://y.gtimg.cn/music/photo_new/T002R300x300M000$it.jpg" },
            qualities = listOf(Quality.K128, Quality.K320, Quality.FLAC),
            extras = extras,
        )
    }

    private suspend fun kugouAlbumTracks(albumId: String): List<Track> {
        val url = "http://mobilecdn.kugou.com/api/v3/album/song?albumid=$albumId&page=1&pagesize=100&format=json"
        val list = JSONObject(http.getText(url, UA)).optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        return (0 until list.length()).mapNotNull { kugouDetailTrack(list.optJSONObject(it)) }
    }

    private suspend fun kugouArtistTracks(singerId: String): List<Track> {
        val url = "http://mobilecdn.kugou.com/api/v3/singer/song?singerid=$singerId&page=1&pagesize=50&format=json"
        val list = JSONObject(http.getText(url, UA)).optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        return (0 until list.length()).mapNotNull { kugouDetailTrack(list.optJSONObject(it)) }
    }

    private fun kugouDetailTrack(d: JSONObject?): Track? {
        d ?: return null
        val hash = d.optString("hash").ifEmpty { return null }
        val filename = d.optString("filename")
        val singer = d.optString("singername").ifEmpty { filename.substringBefore(" - ", "").trim() }
        val name = d.optString("songname").ifEmpty { filename.substringAfter(" - ", filename).trim() }
        val audioId = d.opt("audio_id")?.toString()?.ifEmpty { hash } ?: hash
        val extras = mutableMapOf("hash" to hash)
        d.optString("mvhash").ifEmpty { null }?.let { extras["mvId"] = it }
        val albumId = d.opt("album_id")?.toString()?.ifEmpty { null }
        albumId?.let { extras["albumId"] = it }
        val durationRaw = d.optInt("duration")
        val duration = when {
            durationRaw <= 0 -> null
            durationRaw > 10_000 -> durationRaw / 1000
            else -> durationRaw
        }
        return Track(
            id = Track.makeID(SourceID.KG, audioId),
            name = name.ifEmpty { "未知" },
            singer = singer.ifEmpty { "未知歌手" },
            albumId = albumId,
            source = SourceID.KG,
            songmid = audioId,
            duration = duration,
            qualities = listOf(Quality.K128, Quality.K320, Quality.FLAC),
            extras = extras,
        )
    }

    private suspend fun neteaseAlbumTracks(albumId: String): List<Track> {
        val json = JSONObject(http.getText("https://music.163.com/api/album/$albumId", REFERER_WY))
        val album = json.optJSONObject("album")
        val list = json.optJSONArray("songs") ?: album?.optJSONArray("songs") ?: return emptyList()
        val albumName = album?.optString("name")
        val pic = album?.optString("picUrl")
        return (0 until list.length()).mapNotNull { neteaseDetailTrack(list.optJSONObject(it), albumName, pic) }
    }

    private suspend fun neteaseArtistTracks(artistId: String): List<Track> {
        val json = JSONObject(http.getText("https://music.163.com/api/artist/$artistId", REFERER_WY))
        val list = json.optJSONArray("hotSongs") ?: return emptyList()
        return (0 until list.length()).mapNotNull { neteaseDetailTrack(list.optJSONObject(it), null, null) }
    }

    private fun neteaseDetailTrack(d: JSONObject?, albumName: String?, albumPic: String?): Track? {
        d ?: return null
        val id = d.opt("id")?.toString() ?: return null
        val artists = d.optJSONArray("artists") ?: d.optJSONArray("ar")
        val singer = (0 until (artists?.length() ?: 0))
            .mapNotNull { artists?.optJSONObject(it)?.optString("name") }
            .filter { it.isNotEmpty() }.joinToString(" / ")
        val album = d.optJSONObject("album") ?: d.optJSONObject("al")
        val durationMs = d.optInt("duration").takeIf { it > 0 } ?: d.optInt("dt")
        val extras = mutableMapOf<String, String>()
        d.optLong("mvid").takeIf { it > 0 }?.toString()?.let { extras["mvId"] = it }
        return Track(
            id = Track.makeID(SourceID.WY, id),
            name = d.optString("name").ifEmpty { "未知" },
            singer = singer.ifEmpty { "未知歌手" },
            albumName = album?.optString("name")?.ifEmpty { null } ?: albumName,
            albumId = album?.opt("id")?.toString(),
            source = SourceID.WY,
            songmid = id,
            duration = durationMs.takeIf { it > 0 }?.div(1000),
            picURL = album?.optString("picUrl")?.ifEmpty { null } ?: albumPic,
            qualities = listOf(Quality.K128, Quality.K320, Quality.FLAC),
            extras = extras,
        )
    }

    private suspend fun qqUserPlaylists(user: SearchUser): List<SonglistInfo> {
        val url = "https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostUin=0&hostuin=${urlEncode(user.id)}" +
            "&sin=0&size=30&g_tk=5381&loginUin=0&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
        val list = JSONObject(http.getText(url, REFERER_QQ)).optJSONObject("data")?.optJSONArray("disslist") ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("tid")?.toString()?.takeIf { it.isNotEmpty() && it != "0" } ?: return@mapNotNull null
            SonglistInfo(
                id = id,
                source = SourceID.TX,
                name = d.optString("diss_name").ifEmpty { "未知歌单" },
                author = user.name,
                picURL = d.optString("diss_cover").ifEmpty { null },
                trackCount = d.optInt("song_cnt").takeIf { it > 0 },
            )
        }
    }

    private suspend fun neteaseUserPlaylists(user: SearchUser): List<SonglistInfo> {
        val url = "https://music.163.com/api/user/playlist/?uid=${user.id}&offset=0&limit=30"
        val list = JSONObject(http.getText(url, REFERER_WY)).optJSONArray("playlist") ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val d = list.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("id")?.toString() ?: return@mapNotNull null
            SonglistInfo(
                id = id,
                source = SourceID.WY,
                name = d.optString("name").ifEmpty { "未知歌单" },
                author = d.optJSONObject("creator")?.optString("nickname") ?: user.name,
                picURL = d.optString("coverImgUrl").ifEmpty { null },
                trackCount = d.optInt("trackCount").takeIf { it > 0 },
                playCount = d.optLong("playCount").takeIf { it > 0 }?.let { formatPlayCount(it) },
            )
        }
    }

    // ---- shared parsers -----------------------------------------------------------------------

    private suspend fun qqSongPage(keyword: String, page: Int, searchType: Int): SearchSlice<Track> {
        val data = qqData(keyword, page, searchType) ?: return SearchSlice(emptyList(), 0, false)
        val list = data.optJSONObject("body")?.optJSONObject("song")?.optJSONArray("list") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { qqSearchTrack(list.optJSONObject(it)) }
        return slice(items, data.optJSONObject("meta")?.optInt("sum") ?: items.size, page)
    }

    private fun qqSearchTrack(d: JSONObject?): Track? {
        d ?: return null
        val mid = d.optString("mid").ifEmpty { return null }
        val album = d.optJSONObject("album")
        val albumMid = album?.optString("mid")?.ifEmpty { null }
        val file = d.optJSONObject("file") ?: JSONObject()
        val extras = mutableMapOf<String, String>()
        albumMid?.let { extras["albumMid"] = it }
        file.optString("media_mid").ifEmpty { null }?.let { extras["strMediaMid"] = it }
        d.opt("id")?.toString()?.let { extras["songId"] = it }
        d.optJSONObject("mv")?.optString("vid")?.ifEmpty { null }?.let { extras["mvId"] = it }
        return Track(
            id = Track.makeID(SourceID.TX, mid),
            name = d.optString("name").ifEmpty { d.optString("title") }.ifEmpty { "未知" },
            singer = joinSingers(d.optJSONArray("singer")).ifEmpty { "未知歌手" },
            albumName = album?.optString("name")?.ifEmpty { null },
            source = SourceID.TX,
            songmid = mid,
            duration = d.optInt("interval").takeIf { it > 0 },
            picURL = albumMid?.let { "https://y.gtimg.cn/music/photo_new/T002R300x300M000$it.jpg" },
            qualities = listOf(Quality.K128, Quality.K320, Quality.FLAC),
            extras = extras,
        )
    }

    private suspend fun neteaseSongPage(keyword: String, page: Int, type: Int): SearchSlice<Track> {
        val result = neteaseResult(keyword, page, type) ?: return SearchSlice(emptyList(), 0, false)
        val list = result.optJSONArray("songs") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { neteaseDetailTrack(list.optJSONObject(it), null, null) }
        val total = result.optInt("songCount").takeIf { it > 0 } ?: items.size
        return slice(items, total, page)
    }

    private suspend fun qqData(keyword: String, page: Int, searchType: Int): JSONObject? {
        val param = JSONObject()
            .put("query", keyword).put("num_per_page", PAGE).put("page_num", page)
            .put("search_type", searchType).put("grp", 0).put("nqc_flag", 0)
        val req = JSONObject().put(
            "req",
            JSONObject()
                .put("module", "music.search.SearchCgiService")
                .put("method", "DoSearchForQQMusicDesktop")
                .put("param", param),
        )
        val root = JSONObject(http.postJson("https://u.y.qq.com/cgi-bin/musicu.fcg", req.toString(), REFERER_QQ))
            .optJSONObject("req") ?: return null
        if (root.optInt("code") != 0) return null
        return root.optJSONObject("data")
    }

    private suspend fun neteaseResult(keyword: String, page: Int, type: Int): JSONObject? {
        val offset = (page - 1) * PAGE
        val body = "s=${urlEncode(keyword)}&type=$type&offset=$offset&limit=$PAGE"
        val text = http.postForm("https://music.163.com/api/search/get", body, REFERER_WY)
        return JSONObject(text).optJSONObject("result")
    }

    private fun <T> slice(items: List<T>, total: Int, page: Int, pageSize: Int = PAGE): SearchSlice<T> {
        val safeTotal = total.coerceAtLeast(items.size)
        val hasMore = if (total > 0) page * pageSize < total else items.size >= pageSize
        return SearchSlice(items, safeTotal, hasMore)
    }

    private fun joinSingers(singers: JSONArray?): String =
        (0 until (singers?.length() ?: 0))
            .mapNotNull { singers?.optJSONObject(it)?.optString("name") }
            .filter { it.isNotEmpty() }
            .joinToString(" / ")

    private fun kuwoPic(raw: String, base: String): String? {
        val pic = raw.trim()
        if (pic.isEmpty()) return null
        if (pic.startsWith("http")) return pic
        val prefix = base.ifEmpty { return null }
        return prefix.trimEnd('/') + "/" + pic.trimStart('/')
    }

    companion object {
        private const val PAGE = 30
        private val UA = mapOf("User-Agent" to MOBILE_UA)
        private val REFERER_KW = mapOf("User-Agent" to MOBILE_UA, "Referer" to "http://www.kuwo.cn/")
        private val REFERER_QQ = mapOf("Referer" to "https://y.qq.com/")
        private val REFERER_WY = mapOf("Referer" to "https://music.163.com/")
    }
}
