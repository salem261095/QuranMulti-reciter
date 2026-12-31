package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SurahCatalog
import com.example.download.SurahDownloadState
import com.example.ui.SurahListItemUi
import com.example.ui.theme.AccentGold
import com.example.ui.theme.PlayingRowNavy

@Composable
fun SurahRow(
    item: SurahListItemUi,
    isCurrentSurah: Boolean,
    isPlaying: Boolean,
    downloadsEnabled: Boolean = true,
    onPlayClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onCancelDownloadClick: () -> Unit,
    onRetryDownloadClick: () -> Unit,
    onDeleteDownloadClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surah = item.surah
    val rowBackground by animateColorAsState(
        targetValue = if (isCurrentSurah) PlayingRowNavy else MaterialTheme.colorScheme.surface,
        label = "surah_row_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isCurrentSurah) AccentGold else MaterialTheme.colorScheme.outlineVariant,
        label = "surah_row_border"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPlayClick)
            .testTag("surah_item_${surah.number}"),
        shape = RoundedCornerShape(14.dp),
        color = rowBackground,
        border = BorderStroke(if (isCurrentSurah) 1.25.dp else 0.75.dp, borderColor),
        shadowElevation = 0.5.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EightPointStarNumber(
                number = surah.number,
                isActive = isCurrentSurah
            )

            Spacer(modifier = Modifier.width(6.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = surah.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isCurrentSurah) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (isCurrentSurah) {
                        SmallEqualizerBars(isPlaying = isPlaying)
                    }
                }

                DownloadStateText(state = item.downloadState)
            }

            SingleRowActionIcon(
                surahNumber = surah.number,
                state = item.downloadState,
                downloadsEnabled = downloadsEnabled,
                onDownloadClick = onDownloadClick,
                onCancelClick = onCancelDownloadClick,
                onRetryClick = onRetryDownloadClick,
                onDeleteClick = onDeleteDownloadClick
            )
        }
    }
}

@Composable
private fun EightPointStarNumber(
    number: Int,
    isActive: Boolean
) {
    val fillColor = if (isActive) {
        AccentGold.copy(alpha = 0.24f)
    } else {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    }
    val strokeColor = if (isActive) {
        AccentGold
    } else {
        AccentGold.copy(alpha = 0.85f)
    }
    val numberColor = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = Modifier.size(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(32.dp)) {
            val side = size.minDimension * 0.68f
            val topLeft = Offset((size.width - side) / 2f, (size.height - side) / 2f)
            val squareSize = Size(side, side)
            val stroke = Stroke(width = 1.25.dp.toPx())

            drawRect(
                color = fillColor,
                topLeft = topLeft,
                size = squareSize
            )
            rotate(degrees = 45f) {
                drawRect(
                    color = fillColor,
                    topLeft = topLeft,
                    size = squareSize
                )
            }
            drawRect(
                color = strokeColor,
                topLeft = topLeft,
                size = squareSize,
                style = stroke
            )
            rotate(degrees = 45f) {
                drawRect(
                    color = strokeColor,
                    topLeft = topLeft,
                    size = squareSize,
                    style = stroke
                )
            }
        }

        Text(
            text = SurahCatalog.toArabicDigits(number),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = numberColor
        )
    }
}

@Composable
private fun SmallEqualizerBars(isPlaying: Boolean) {
    if (!isPlaying) {
        EqualizerBarsCanvas(heights = listOf(0.45f, 0.7f, 0.45f))
        return
    }
    val transition = rememberInfiniteTransition(label = "eq_bars")
    val bar1 by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(340, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar3"
    )
    EqualizerBarsCanvas(heights = listOf(bar1, bar2, bar3))
}

@Composable
private fun EqualizerBarsCanvas(heights: List<Float>) {
    val barColor = MaterialTheme.colorScheme.primary

    Canvas(modifier = Modifier.size(width = 12.dp, height = 12.dp)) {
        val barWidth = 2.5.dp.toPx()
        val gap = (size.width - barWidth * 3f) / 2f
        heights.forEachIndexed { index, fraction ->
            val h = (size.height * fraction).coerceAtLeast(3.dp.toPx())
            val x = index * (barWidth + gap)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
private fun DownloadStateText(state: SurahDownloadState) {
    val (label, textColor) = when (state) {
        is SurahDownloadState.Queued ->
            stringResource(R.string.status_queued) to MaterialTheme.colorScheme.primary
        is SurahDownloadState.Downloading ->
            "${stringResource(R.string.status_downloading)} ${state.progressPercent}%" to MaterialTheme.colorScheme.primary
        is SurahDownloadState.Failed ->
            state.reason.ifBlank { stringResource(R.string.status_failed) } to MaterialTheme.colorScheme.error
        is SurahDownloadState.Bundled,
        is SurahDownloadState.Downloaded,
        is SurahDownloadState.NotDownloaded -> return
    }

    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = textColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun SingleRowActionIcon(
    surahNumber: Int,
    state: SurahDownloadState,
    downloadsEnabled: Boolean,
    onDownloadClick: () -> Unit,
    onCancelClick: () -> Unit,
    onRetryClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    when (state) {
        is SurahDownloadState.Bundled -> {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = stringResource(R.string.status_bundled),
                    tint = AccentGold,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        is SurahDownloadState.Downloaded -> {
            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier.testTag("delete_surah_${surahNumber}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = stringResource(R.string.action_delete_download),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        is SurahDownloadState.NotDownloaded -> {
            IconButton(
                onClick = onDownloadClick,
                enabled = downloadsEnabled,
                modifier = Modifier.testTag("download_surah_${surahNumber}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudDownload,
                    contentDescription = stringResource(R.string.action_download),
                    tint = if (downloadsEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    },
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        is SurahDownloadState.Queued -> {
            IconButton(
                onClick = onCancelClick,
                modifier = Modifier.testTag("cancel_surah_${surahNumber}")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_cancel_download),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
        is SurahDownloadState.Downloading -> {
            IconButton(
                onClick = onCancelClick,
                modifier = Modifier.testTag("cancel_surah_${surahNumber}")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.outlineVariant
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_cancel_download),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
        is SurahDownloadState.Failed -> {
            IconButton(
                onClick = onRetryClick,
                modifier = Modifier.testTag("retry_surah_${surahNumber}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.action_retry_download),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}
