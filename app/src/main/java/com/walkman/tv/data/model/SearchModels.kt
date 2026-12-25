package com.walkman.tv.data.model

/** QQ 音乐搜索页上的结果分类。 */
enum class SearchKind(val label: String) {
    Song("歌曲"),
    Mv("视频"),
    Album("专辑"),
    Playlist("歌单"),
    Lyric("歌词"),
    Artist("歌手"),
    User("用户"),
}

data class SearchAlbum(
    val id: String,
    val source: SourceID,
    val name: String,
    val artist: String,
    val picURL: String? = null,
    val songCount: Int? = null,
    val publishTime: String? = null,
)

data class SearchArtist(
    val id: String,
    val source: SourceID,
    val name: String,
    val picURL: String? = null,
    val songCount: Int? = null,
    val albumCount: Int? = null,
)

data class SearchMv(
    val id: String,
    val source: SourceID,
    val name: String,
    val artist: String,
    val picURL: String? = null,
)

data class SearchUser(
    val id: String,
    val source: SourceID,
    val name: String,
    val picURL: String? = null,
    val subtitle: String? = null,
)

data class SearchSlice<T>(
    val items: List<T>,
    val total: Int,
    val hasMore: Boolean,
)
