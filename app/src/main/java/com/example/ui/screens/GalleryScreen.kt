package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.VideoClipEntity
import com.example.data.model.CameraInputType
import com.example.data.model.CameraRole
import com.example.data.model.GalleryFilter
import com.example.data.storage.StorageManager
import com.example.ui.DashcamUiState
import com.example.ui.components.EventBadgeChip
import com.example.ui.components.StorageUsageBar
import com.example.ui.theme.LocalDashcamAccents
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GalleryScreen(
    uiState: DashcamUiState,
    onFilterSelected: (GalleryFilter) -> Unit,
    onPlayClip: (VideoClipEntity) -> Unit,
    onToggleProtect: (VideoClipEntity) -> Unit,
    onShareClip: (VideoClipEntity) -> Unit,
    onDeleteClip: (VideoClipEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalDashcamAccents.current
    var pendingDeleteClip by remember { mutableStateOf<VideoClipEntity?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = stringResource(R.string.gallery_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "${uiState.storageStats.totalClips} vídeos • ${uiState.storageStats.criticalClips} críticos",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    StorageUsageBar(stats = uiState.storageStats)
                    if (uiState.storageStats.isProtectedNearLimit) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ReportProblem,
                                contentDescription = null,
                                tint = accents.amber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.storage_warning_full),
                                style = MaterialTheme.typography.bodySmall,
                                color = accents.amber,
                            )
                        }
                    }
                }
            }

            // Scrollable filter chips row (event status + camera role)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GalleryFilterChip(
                    label = stringResource(R.string.filter_all),
                    selected = uiState.galleryFilter == GalleryFilter.ALL,
                    onClick = { onFilterSelected(GalleryFilter.ALL) },
                    modifier = Modifier.testTag("filter_all_chip")
                )
                GalleryFilterChip(
                    label = stringResource(R.string.filter_critical),
                    selected = uiState.galleryFilter == GalleryFilter.CRITICAL,
                    accentColor = accents.amber,
                    onClick = { onFilterSelected(GalleryFilter.CRITICAL) },
                    modifier = Modifier.testTag("filter_critical_chip")
                )
                GalleryFilterChip(
                    label = stringResource(R.string.filter_loop),
                    selected = uiState.galleryFilter == GalleryFilter.LOOP,
                    onClick = { onFilterSelected(GalleryFilter.LOOP) },
                    modifier = Modifier.testTag("filter_loop_chip")
                )
                GalleryFilterChip(
                    label = stringResource(R.string.filter_primary),
                    selected = uiState.galleryFilter == GalleryFilter.PRIMARY,
                    onClick = { onFilterSelected(GalleryFilter.PRIMARY) },
                    modifier = Modifier.testTag("filter_primary_chip")
                )
                GalleryFilterChip(
                    label = stringResource(R.string.filter_rear),
                    selected = uiState.galleryFilter == GalleryFilter.REAR,
                    onClick = { onFilterSelected(GalleryFilter.REAR) },
                    modifier = Modifier.testTag("filter_rear_chip")
                )
            }
        }

        if (uiState.groupedClips.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.widthIn(max = 420.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val previewPainter = if (LocalInspectionMode.current) {
                            painterResource(R.drawable.img_gallery_empty)
                        } else null

                        AsyncImage(
                            model = R.drawable.img_gallery_empty,
                            contentDescription = stringResource(R.string.gallery_empty_title),
                            placeholder = previewPainter,
                            error = previewPainter,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Text(
                            text = if (uiState.galleryFilter == GalleryFilter.CRITICAL) {
                                stringResource(R.string.gallery_critical_empty_title)
                            } else {
                                stringResource(R.string.gallery_empty_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (uiState.galleryFilter == GalleryFilter.CRITICAL) {
                                stringResource(R.string.gallery_critical_empty_desc)
                            } else {
                                stringResource(R.string.gallery_empty_desc)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.CenterHorizontally),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                uiState.groupedClips.forEach { group ->
                    item(key = "header_${group.dateKey}") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = group.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${group.clips.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    items(items = group.clips, key = { it.id }) { clip ->
                        VideoClipCard(
                            clip = clip,
                            onPlay = { onPlayClip(clip) },
                            onToggleProtect = { onToggleProtect(clip) },
                            onShare = { onShareClip(clip) },
                            onRequestDelete = { pendingDeleteClip = clip },
                        )
                    }
                }
            }
        }
    }

    pendingDeleteClip?.let { clip ->
        AlertDialog(
            onDismissRequest = { pendingDeleteClip = null },
            title = { Text(stringResource(R.string.delete_dialog_title)) },
            text = { Text(stringResource(R.string.delete_dialog_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteClip(clip)
                        pendingDeleteClip = null
                    },
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm_delete),
                        color = accents.recRed,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteClip = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun GalleryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = LocalDashcamAccents.current.cyan,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) },
        modifier = modifier.height(48.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = accentColor.copy(alpha = 0.2f),
            selectedLabelColor = accentColor,
        ),
    )
}

@Composable
private fun VideoClipCard(
    clip: VideoClipEntity,
    onPlay: () -> Unit,
    onToggleProtect: () -> Unit,
    onShare: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val accents = LocalDashcamAccents.current
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val thumbFile = remember(clip.thumbnailPath) {
        clip.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
    }
    val roleLabel = if (clip.parsedRole == CameraRole.REAR) "Traseira" else "Principal"
    val srcLabel = when (clip.parsedInputType) {
        CameraInputType.ESP_CAM -> "ESP-CAM"
        CameraInputType.PHONE_FRONT -> "Cel. Frontal"
        CameraInputType.PHONE_BACK -> "Cel. Traseira"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onPlay)
            .testTag("clip_card_${clip.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(124.dp)
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbFile != null) {
                        AsyncImage(
                            model = thumbFile,
                            contentDescription = clip.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.action_play),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp)
                    ) {
                        Text(
                            text = StorageManager.formatDuration(clip.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EventBadgeChip(eventType = clip.parsedEventType)
                        if (clip.peakGForce > 0.4f) {
                            Text(
                                text = String.format(Locale.US, "%.1fG", clip.peakGForce),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (clip.isProtected) accents.amber else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Text(
                        text = timeFormatter.format(Date(clip.startedAtMs)),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (clip.parsedInputType == CameraInputType.ESP_CAM) Icons.Rounded.Wifi else Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = if (clip.parsedInputType == CameraInputType.ESP_CAM) accents.cyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "$roleLabel • $srcLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    Text(
                        text = StorageManager.formatBytes(clip.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onToggleProtect,
                    modifier = Modifier.testTag("toggle_protect_${clip.id}")
                ) {
                    Icon(
                        imageVector = if (clip.isProtected) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = if (clip.isProtected) stringResource(R.string.action_unprotect) else stringResource(R.string.action_protect),
                        tint = if (clip.isProtected) accents.amber else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.testTag("share_clip_${clip.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.action_share),
                        tint = accents.cyan,
                        modifier = Modifier.size(21.dp)
                    )
                }
                IconButton(
                    onClick = onRequestDelete,
                    modifier = Modifier.testTag("delete_clip_${clip.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}
