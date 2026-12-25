package com.walkman.tv.playback.imports

import com.walkman.tv.data.model.SourceID
import com.walkman.tv.data.model.Track
import java.text.Collator
import java.util.Locale

/** View-only sort for a playlist. The stored order stays unchanged. */
enum class PlaylistSort(val label: String) {
    Original("原顺序"),
    NameAsc("歌名 A→Z"),
    NameDesc("歌名 Z→A"),
    SingerAsc("歌手 A→Z"),
    SingerDesc("歌手 Z→A"),
}

/**
 * Sorts and filters a playlist for display. Chinese order follows the device's
 * Simplified Chinese collator.
 */
object PlaylistOrganizer {
    private val collator: Collator = Collator.getInstance(Locale.CHINA).apply {
        strength = Collator.PRIMARY
    }

    private val byName = compareBy(collator) { track: Track -> track.name }
    // Comparator.reversed() is a Java 8 default method (API 24). This TV is API 23, and D8
    // rewrites the Kotlin call to that missing method, so descending order is built directly.
    private val byNameDesc = compareByDescending(collator) { track: Track -> track.name }
    private val bySingerThenName = compareBy(collator) { track: Track -> track.singer }
        .thenBy(collator) { track -> track.name }
    private val bySingerThenNameDesc = compareByDescending(collator) { track: Track -> track.singer }
        .thenByDescending(collator) { track -> track.name }

    fun visible(
        tracks: List<Track>,
        sort: PlaylistSort,
        singer: String?,
        source: SourceID?,
    ): List<Track> {
        val filtered = tracks.filter { track ->
            (singer == null || track.singer.ifBlank { "未知歌手" } == singer) &&
                (source == null || track.source == source)
        }
        return when (sort) {
            PlaylistSort.Original -> filtered
            PlaylistSort.NameAsc -> filtered.sortedWith(byName)
            PlaylistSort.NameDesc -> filtered.sortedWith(byNameDesc)
            PlaylistSort.SingerAsc -> filtered.sortedWith(bySingerThenName)
            PlaylistSort.SingerDesc -> filtered.sortedWith(bySingerThenNameDesc)
        }
    }

    fun singers(tracks: List<Track>): List<Pair<String, Int>> =
        tracks.groupingBy { it.singer.ifBlank { "未知歌手" } }
            .eachCount()
            .entries
            .sortedWith { a, b -> collator.compare(a.key, b.key) }
            .map { it.key to it.value }

    fun sources(tracks: List<Track>): List<SourceID> =
        tracks.map { it.source }.distinct()
}
