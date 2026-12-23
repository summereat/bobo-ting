package com.walkman.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.walkman.tv.data.model.Quality
import com.walkman.tv.playback.AudioSpec
import com.walkman.tv.ui.theme.AppColors
import kotlinx.coroutines.delay

/**
 * 播放页音质弹窗：点击 HQ/SQ 角标弹出，直接切换播放音质档位。
 *
 * 选档后会立即按新档位重新解析当前曲目（由调用方触发，保留播放进度）。
 * 波点会员实际可用的最高档为无损 FLAC / Hi-Res 24bit（视歌曲源规格而定）。
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun QualityPickerDialog(
    current: Quality,
    audioSpec: AudioSpec?,
    onPick: (Quality) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedFocus = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .width(680.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.BgPanel)
                .padding(horizontal = 22.dp, vertical = 18.dp),
        ) {
            LaunchedEffect(Unit) {
                repeat(20) {
                    if (runCatching { selectedFocus.requestFocus() }.isSuccess) return@LaunchedEffect
                    delay(50)
                }
            }
            Column {
                Text(
                    "播放音质",
                    color = AppColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                audioSpec?.let {
                    Text(
                        "当前播放规格：${it.displayText}",
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    "波点会员可用：标准 128k · 高品 320k · 无损 FLAC · Hi-Res 24bit（视歌曲源规格）",
                    color = AppColors.TextMuted,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Quality.orderedHighToLow.reversed().forEach { q ->
                        TvPill(
                            onClick = { onPick(q) },
                            selected = current == q,
                            focusRequester = if (q == current) selectedFocus else null,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 14.dp,
                                vertical = 9.dp,
                            ),
                        ) {
                            Text(q.displayName, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "选择后，当前歌曲会立即按新音质重新加载并保留播放进度（按返回键取消）。",
                    color = AppColors.TextMuted,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
