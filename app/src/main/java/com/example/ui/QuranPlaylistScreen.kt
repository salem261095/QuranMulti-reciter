package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.player.PlayerUiState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.example.R
import com.example.data.Reciter
import com.example.data.ReciterCatalog
import com.example.data.Surah
import com.example.data.SurahCatalog
import com.example.download.SurahDownloadState
import com.example.ui.components.FullPlayerBottomSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.SurahRow
import com.example.ui.components.formatDuration
import com.example.ui.theme.AccentGold
import com.example.ui.theme.CreamSurface
import com.example.ui.theme.PrimaryNavy
import com.example.ui.theme.SoftSelection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuranPlaylistScreen(
    viewModel: QuranPlaylistViewModel,
    onRequestNotificationPermissionIfNeeded: () -> Unit
) {
    val surahItems by viewModel.surahItems.collectAsStateWithLifecycle()
    val selectedReciter by viewModel.selectedReciter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val onlyLocalFilter by viewModel.onlyLocalFilter.collectAsStateWithLifecycle()
    val activeSurahNumber by remember(viewModel) {
        viewModel.playerState.map { it.currentSurahNumber }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 1)
    val isPlaying by remember(viewModel) {
        viewModel.playerState.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val batchState by viewModel.batchDownloadState.collectAsStateWithLifecycle()
    val localCount by viewModel.localAvailableCount.collectAsStateWithLifecycle()
    val remainingCount by viewModel.remainingToDownloadCount.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current
    var isPlayerExpanded by rememberSaveable { mutableStateOf(false) }
    var showDownloadAllDialog by rememberSaveable { mutableStateOf(false) }
    var surahPendingDelete by remember { mutableStateOf<Surah?>(null) }

    LaunchedEffect(Unit) {
        viewModel.uiMessages.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    if (isPlayerExpanded) {
        BackHandler {
            isPlayerExpanded = false
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            MiniPlayerHost(
                playerStateFlow = viewModel.playerState,
                onExpandClick = { isPlayerExpanded = true },
                onTogglePlayPause = {
                    viewModel.togglePlayPause()
                    onRequestNotificationPermissionIfNeeded()
                },
                onNextClick = { viewModel.seekToNext() },
                onPreviousClick = { viewModel.seekToPrevious() },
                onBack10sClick = { viewModel.seekBack10s() },
                onForward10sClick = { viewModel.seekForward10s() },
                onSeekTo = { viewModel.seekToPosition(it) },
                onCycleRepeatMode = { viewModel.cycleRepeatMode() },
                onCycleSpeed = { viewModel.cyclePlaybackSpeed() },
                onDevLinkClick = {
                    runCatching { uriHandler.openUri("https://bysalem.me") }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.header_image),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        PrimaryNavy.copy(alpha = 0.84f),
                                        PrimaryNavy.copy(alpha = 0.92f)
                                    )
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        if (batchState.isRunning) {
                            IconButton(
                                onClick = { viewModel.cancelAllDownloads() },
                                modifier = Modifier.testTag("cancel_all_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cancel_all_downloads),
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else {
                            val canDownloadAll = !selectedReciter.isComingSoon && remainingCount > 0
                            IconButton(
                                onClick = {
                                    if (remainingCount == 0) {
                                        viewModel.startDownloadAll()
                                    } else {
                                        showDownloadAllDialog = true
                                    }
                                },
                                enabled = canDownloadAll,
                                modifier = Modifier.testTag("download_all_button")
                            ) {
                                Icon(
                                    imageVector = if (remainingCount == 0 && !selectedReciter.isComingSoon) {
                                        Icons.Rounded.CloudDone
                                    } else {
                                        Icons.Rounded.CloudDownload
                                    },
                                    contentDescription = stringResource(R.string.download_all),
                                    tint = when {
                                        selectedReciter.isComingSoon -> Color.White.copy(alpha = 0.4f)
                                        remainingCount == 0 -> AccentGold
                                        else -> Color.White
                                    },
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }

                ReciterDropdown(
                    selectedReciter = selectedReciter,
                    reciters = ReciterCatalog.reciters,
                    onReciterSelected = viewModel::selectReciter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )

                // "آخر استماع" Card with cream-to-gold gradient, surah name, saved position, play button, and mosque silhouette
                LastListenedHost(
                    playerStateFlow = viewModel.playerState,
                    onPlayClick = {
                        viewModel.togglePlayPause()
                        onRequestNotificationPermissionIfNeeded()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp)
                )

                // Batch Download Progress Banner (only visible during active Download All)
                AnimatedVisibility(visible = batchState.isRunning) {
                    val currentName = batchState.currentSurahNumber?.let {
                        SurahCatalog.getSurah(it).name
                    } ?: ""
                    val overallProgress = if (batchState.totalCount > 0) {
                        ((batchState.completedCount * 100f + batchState.currentSurahProgress) /
                            (batchState.totalCount * 100f)).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 6.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "جاري تحميل ${(batchState.completedCount + 1).coerceAtMost(batchState.totalCount)} من ${batchState.totalCount}: $currentName",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${batchState.currentSurahProgress}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { overallProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        }
                    }
                }

                // Slim Rounded Search Field
                SlimSearchField(
                    query = searchQuery,
                    onQueryChange = viewModel::onSearchQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Single Segmented Control for the two filters
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    val segmentColors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primary,
                        activeContentColor = MaterialTheme.colorScheme.onPrimary,
                        activeBorderColor = MaterialTheme.colorScheme.primary,
                        inactiveContainerColor = MaterialTheme.colorScheme.surface,
                        inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        inactiveBorderColor = MaterialTheme.colorScheme.outline
                    )

                    SegmentedButton(
                        selected = !onlyLocalFilter,
                        onClick = { viewModel.setOnlyLocalFilter(false) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        colors = segmentColors,
                        modifier = Modifier.testTag("filter_all_chip")
                    ) {
                        Text(
                            text = "${stringResource(R.string.filter_all)} (114)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    SegmentedButton(
                        selected = onlyLocalFilter,
                        onClick = { viewModel.setOnlyLocalFilter(true) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        colors = segmentColors,
                        modifier = Modifier.testTag("filter_offline_chip")
                    ) {
                        Text(
                            text = "${stringResource(R.string.filter_offline)} ($localCount)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Flat List or Empty State
                if (surahItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.SearchOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.empty_search_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.empty_search_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("surah_list"),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 6.dp,
                            bottom = 8.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = surahItems,
                            key = { it.surah.number }
                        ) { item ->
                            val isCurrent = activeSurahNumber == item.surah.number
                            SurahRow(
                                item = item,
                                isCurrentSurah = isCurrent,
                                isPlaying = isCurrent && isPlaying,
                                downloadsEnabled = !selectedReciter.isComingSoon,
                                onPlayClick = {
                                    viewModel.onSurahClick(item.surah.number)
                                    onRequestNotificationPermissionIfNeeded()
                                },
                                onDownloadClick = {
                                    onRequestNotificationPermissionIfNeeded()
                                    viewModel.downloadSurah(item.surah.number)
                                },
                                onCancelDownloadClick = {
                                    viewModel.cancelSurahDownload(item.surah.number)
                                },
                                onRetryDownloadClick = {
                                    onRequestNotificationPermissionIfNeeded()
                                    viewModel.retrySurahDownload(item.surah.number)
                                },
                                onDeleteDownloadClick = {
                                    surahPendingDelete = item.surah
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (isPlayerExpanded) {
        FullPlayerHost(
            playerStateFlow = viewModel.playerState,
            surahItems = surahItems,
            onDismiss = { isPlayerExpanded = false },
            onTogglePlayPause = {
                viewModel.togglePlayPause()
                onRequestNotificationPermissionIfNeeded()
            },
            onNextClick = { viewModel.seekToNext() },
            onPreviousClick = { viewModel.seekToPrevious() },
            onSeekTo = { viewModel.seekToPosition(it) },
            onSpeedSelected = { viewModel.setPlaybackSpeed(it) },
            onCycleRepeatMode = { viewModel.cycleRepeatMode() }
        )
    }

    if (showDownloadAllDialog) {
        AlertDialog(
            onDismissRequest = { showDownloadAllDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.download_all_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.download_all_dialog_message, remainingCount),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDownloadAllDialog = false
                        onRequestNotificationPermissionIfNeeded()
                        viewModel.startDownloadAll()
                    },
                    modifier = Modifier.testTag("confirm_download_all_button")
                ) {
                    Text(stringResource(R.string.confirm_download_all))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDownloadAllDialog = false },
                    modifier = Modifier.testTag("cancel_download_all_dialog_button")
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    surahPendingDelete?.let { targetSurah ->
        AlertDialog(
            onDismissRequest = { surahPendingDelete = null },
            title = {
                Text(
                    text = stringResource(R.string.delete_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.delete_dialog_message, targetSurah.name),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteDownloadedSurah(targetSurah.number)
                        surahPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text(stringResource(R.string.confirm_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { surahPendingDelete = null },
                    modifier = Modifier.testTag("cancel_delete_button")
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun MiniPlayerHost(
    playerStateFlow: StateFlow<PlayerUiState>,
    onExpandClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onBack10sClick: () -> Unit,
    onForward10sClick: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onCycleRepeatMode: () -> Unit,
    onCycleSpeed: () -> Unit,
    onDevLinkClick: () -> Unit
) {
    val playerState by playerStateFlow.collectAsStateWithLifecycle()
    MiniPlayerBar(
        playerState = playerState,
        onExpandClick = onExpandClick,
        onTogglePlayPause = onTogglePlayPause,
        onNextClick = onNextClick,
        onPreviousClick = onPreviousClick,
        onBack10sClick = onBack10sClick,
        onForward10sClick = onForward10sClick,
        onSeekTo = onSeekTo,
        onCycleRepeatMode = onCycleRepeatMode,
        onCycleSpeed = onCycleSpeed,
        onDevLinkClick = onDevLinkClick
    )
}

@Composable
private fun FullPlayerHost(
    playerStateFlow: StateFlow<PlayerUiState>,
    surahItems: List<SurahListItemUi>,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onCycleRepeatMode: () -> Unit
) {
    val playerState by playerStateFlow.collectAsStateWithLifecycle()
    val currentItem = surahItems.find { it.surah.number == playerState.currentSurahNumber }
    val isLocal = currentItem?.downloadState.let {
        it is SurahDownloadState.Bundled || it is SurahDownloadState.Downloaded
    }
    FullPlayerBottomSheet(
        playerState = playerState,
        isCurrentSurahLocal = isLocal,
        onDismiss = onDismiss,
        onTogglePlayPause = onTogglePlayPause,
        onNextClick = onNextClick,
        onPreviousClick = onPreviousClick,
        onSeekTo = onSeekTo,
        onSpeedSelected = onSpeedSelected,
        onCycleRepeatMode = onCycleRepeatMode
    )
}

@Composable
private fun LastListenedHost(
    playerStateFlow: StateFlow<PlayerUiState>,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playerState by playerStateFlow.collectAsStateWithLifecycle()
    val lastSurah = SurahCatalog.getSurah(playerState.currentSurahNumber)
    LastListenedCard(
        surahName = lastSurah.name,
        positionMs = playerState.positionMs,
        isPlaying = playerState.isPlaying,
        onPlayClick = onPlayClick,
        modifier = modifier
    )
}

@Composable
private fun LastListenedCard(
    surahName: String,
    positionMs: Long,
    isPlaying: Boolean,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.testTag("last_listened_card"),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 2.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(SoftSelection, CreamSurface)
                    )
                )
        ) {
            // Simple original mosque silhouette on the trailing (left in RTL) side
            MosqueSilhouette(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(width = 132.dp, height = 84.dp)
                    .padding(end = 8.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.last_listened_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "سورة $surahName",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatDuration(positionMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 2.dp,
                    modifier = Modifier.testTag("last_listened_play_button")
                ) {
                    IconButton(onClick = onPlayClick) {
                        Icon(
                            imageVector = if (isPlaying) {
                                Icons.Rounded.Pause
                            } else {
                                Icons.Rounded.PlayArrow
                            },
                            contentDescription = stringResource(
                                if (isPlaying) R.string.action_pause else R.string.action_play
                            ),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MosqueSilhouette(modifier: Modifier = Modifier) {
    val silhouetteColor = PrimaryNavy.copy(alpha = 0.11f)
    val accentColor = AccentGold.copy(alpha = 0.25f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Base roofline
        val baseTop = h * 0.68f
        drawRect(
            color = silhouetteColor,
            topLeft = Offset(w * 0.08f, baseTop),
            size = Size(w * 0.84f, h - baseTop)
        )

        // Central dome
        val domePath = Path().apply {
            moveTo(w * 0.24f, baseTop)
            cubicTo(
                w * 0.24f, h * 0.34f,
                w * 0.42f, h * 0.24f,
                w * 0.47f, h * 0.18f
            )
            cubicTo(
                w * 0.52f, h * 0.24f,
                w * 0.70f, h * 0.34f,
                w * 0.70f, baseTop
            )
            close()
        }
        drawPath(path = domePath, color = silhouetteColor)

        // Side small dome
        val smallDome = Path().apply {
            moveTo(w * 0.08f, baseTop)
            cubicTo(
                w * 0.08f, h * 0.50f,
                w * 0.22f, h * 0.50f,
                w * 0.22f, baseTop
            )
            close()
        }
        drawPath(path = smallDome, color = silhouetteColor)

        // Dome spire & crescent finial
        drawLine(
            color = accentColor,
            start = Offset(w * 0.47f, h * 0.18f),
            end = Offset(w * 0.47f, h * 0.09f),
            strokeWidth = 1.6.dp.toPx()
        )
        drawCircle(
            color = accentColor,
            radius = 3.2.dp.toPx(),
            center = Offset(w * 0.47f, h * 0.07f)
        )

        // Slender minaret
        val minaretLeft = w * 0.77f
        val minaretWidth = w * 0.09f
        drawRect(
            color = silhouetteColor,
            topLeft = Offset(minaretLeft, h * 0.26f),
            size = Size(minaretWidth, h * 0.74f)
        )
        // Minaret balcony
        drawRect(
            color = accentColor,
            topLeft = Offset(minaretLeft - w * 0.02f, h * 0.38f),
            size = Size(minaretWidth + w * 0.04f, h * 0.05f)
        )
        // Minaret conical cap
        val capPath = Path().apply {
            moveTo(minaretLeft - w * 0.01f, h * 0.26f)
            lineTo(minaretLeft + minaretWidth / 2f, h * 0.11f)
            lineTo(minaretLeft + minaretWidth + w * 0.01f, h * 0.26f)
            close()
        }
        drawPath(path = capPath, color = silhouetteColor)
    }
}

@Composable
private fun ReciterDropdown(
    selectedReciter: Reciter,
    reciters: List<Reciter>,
    onReciterSelected: (Reciter) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { expanded = true }
                .testTag("reciter_dropdown"),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = selectedReciter.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selectedReciter.isComingSoon) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SoftSelection
                        ) {
                            Text(
                                text = stringResource(R.string.reciter_coming_soon),
                                style = MaterialTheme.typography.labelSmall,
                                color = PrimaryNavy,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.select_reciter),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(MaterialTheme.colorScheme.surface)
        ) {
            reciters.forEach { reciter ->
                val isSelected = reciter.id == selectedReciter.id
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = reciter.name,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            if (reciter.isComingSoon) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = SoftSelection
                                ) {
                                    Text(
                                        text = stringResource(R.string.reciter_coming_soon),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrimaryNavy,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    },
                    onClick = {
                        expanded = false
                        onReciterSelected(reciter)
                    },
                    modifier = Modifier.background(
                        if (isSelected) SoftSelection else Color.Transparent
                    )
                )
            }
        }
    }
}

@Composable
private fun SlimSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag("search_input"),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.testTag("clear_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.clear_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(10.dp))
            }
        }
    }
}
