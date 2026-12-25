package com.walkman.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.walkman.tv.data.model.Playlist
import com.walkman.tv.data.model.SourceID
import com.walkman.tv.data.model.Track
import com.walkman.tv.playback.imports.PlaylistOrganizer
import com.walkman.tv.playback.imports.PlaylistSort
import com.walkman.tv.ui.appContainer
import com.walkman.tv.ui.theme.AppColors

/** Sort and filter controls for the playlist currently on screen. Changes apply immediately. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlaylistOrganizeDialog(
    tracks: List<Track>,
    sort: PlaylistSort,
    singer: String?,
    source: SourceID?,
    onSort: (PlaylistSort) -> Unit,
    onSinger: (String?) -> Unit,
    onSource: (SourceID?) -> Unit,
    onStartSelect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val actionFocus = remember { FocusRequester() }
    val sortFocus = remember { FocusRequester() }
    val sourceFocus = remember { FocusRequester() }
    val singerFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { sortFocus.requestFocus() } }
    val singers = remember(tracks) { PlaylistOrganizer.singers(tracks) }
    val sources = remember(tracks) { PlaylistOrganizer.sources(tracks) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(640.dp)
                .heightIn(max = 500.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.BgPanel)
                .padding(horizontal = 22.dp, vertical = 16.dp),
        ) {
            Text("整理歌单", color = AppColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(4.dp))
            Text(
                "排序和筛选只改变当前显示，不会改动原歌单。",
                color = AppColors.TextMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.size(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvPill(
                    onClick = {
                        onSort(PlaylistSort.Original)
                        onSinger(null)
                        onSource(null)
                    },
                    modifier = Modifier
                        .focusRequester(actionFocus)
                        .focusProperties {
                            up = FocusRequester.Cancel
                            down = sortFocus
                            left = FocusRequester.Cancel
                        },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) { Text("清除", fontSize = 13.sp) }
                TvPill(
                    onClick = {
                        onDismiss()
                        onStartSelect()
                    },
                    modifier = Modifier.focusProperties {
                        up = FocusRequester.Cancel
                        down = sortFocus
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) { Text("多选歌曲", fontSize = 13.sp) }
                TvPill(
                    onClick = onDismiss,
                    selected = true,
                    modifier = Modifier.focusProperties {
                        up = FocusRequester.Cancel
                        down = sortFocus
                        right = FocusRequester.Cancel
                    },
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                ) { Text("完成", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.size(12.dp))
            Text("排序", color = AppColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.size(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlaylistSort.entries.forEachIndexed { index, option ->
                    val last = index == PlaylistSort.entries.lastIndex
                    TvPill(
                        onClick = { onSort(option) },
                        selected = sort == option,
                        modifier = Modifier
                            .then(if (index == 0) Modifier.focusRequester(sortFocus) else Modifier)
                            .focusProperties {
                                up = actionFocus
                                down = sourceFocus
                                if (index == 0) left = FocusRequester.Cancel
                                if (last) right = FocusRequester.Cancel
                            },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(option.label, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.size(12.dp))
            Text("音源", color = AppColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.size(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TvPill(
                    onClick = { onSource(null) },
                    selected = source == null,
                    modifier = Modifier
                        .focusRequester(sourceFocus)
                        .focusProperties {
                            up = sortFocus
                            down = singerFocus
                            left = FocusRequester.Cancel
                            if (sources.isEmpty()) right = FocusRequester.Cancel
                        },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                ) { Text("全部", fontSize = 12.sp) }
                sources.forEachIndexed { index, item ->
                    TvPill(
                        onClick = { onSource(item) },
                        selected = source == item,
                        modifier = Modifier.focusProperties {
                            up = sortFocus
                            down = singerFocus
                            if (index == sources.lastIndex) right = FocusRequester.Cancel
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    ) { Text(item.displayName, fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.size(12.dp))
            Text("歌手", color = AppColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.size(6.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 168.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    TvPill(
                        onClick = { onSinger(null) },
                        selected = singer == null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(singerFocus)
                            .focusProperties {
                                up = sourceFocus
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                                if (singers.isEmpty()) down = FocusRequester.Cancel
                            },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) { Text("全部歌手", fontSize = 13.sp) }
                }
                items(singers, key = { it.first }) { (name, count) ->
                    TvPill(
                        onClick = { onSinger(name) },
                        selected = singer == name,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusProperties {
                                left = FocusRequester.Cancel
                                right = FocusRequester.Cancel
                                if (name == singers.last().first) down = FocusRequester.Cancel
                            },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            "$name（$count）",
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Pick one existing playlist. The caller appends the selected tracks. */
@Composable
fun PlaylistBatchAddDialog(
    selectedCount: Int,
    excludeListId: String?,
    onDismiss: () -> Unit,
    onPick: (Playlist) -> Unit,
) {
    val love by appContainer.libraryStore.love.collectAsState()
    val userLists by appContainer.libraryStore.userLists.collectAsState()
    val targets = (listOf(love) + userLists).filter { it.id != excludeListId }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(targets.firstOrNull()?.id) { runCatching { firstFocus.requestFocus() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(420.dp)
                .heightIn(max = 500.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.BgPanel)
                .padding(horizontal = 22.dp, vertical = 20.dp),
        ) {
            Text("加入歌单", color = AppColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(4.dp))
            Text("已选 $selectedCount 首", color = AppColors.TextSecondary, fontSize = 13.sp)
            Spacer(Modifier.size(12.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(targets, key = { it.id }) { playlist ->
                    TvPill(
                        onClick = { onPick(playlist) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (playlist.id == targets.firstOrNull()?.id) {
                                    Modifier.focusRequester(firstFocus)
                                } else {
                                    Modifier
                                },
                            ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            "${playlist.name}（${playlist.tracks.size}）",
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.size(12.dp))
            TvPill(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
                Text("取消", fontSize = 13.sp)
            }
        }
    }
}
