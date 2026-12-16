package com.example.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.GlassHairline
import com.example.ui.theme.GlassPanel
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StatusUnavailableColor
import com.example.ui.theme.SurfaceCard
import com.example.util.CapturedMediaItem
import com.example.util.PhotoExifMetadata
import java.util.Locale

@Composable
fun GalleryScreen(
    mediaItems: List<CapturedMediaItem>,
    selectedItem: CapturedMediaItem?,
    exifMetadata: PhotoExifMetadata?,
    onSelectItem: (CapturedMediaItem?) -> Unit,
    onEditItem: (CapturedMediaItem) -> Unit = {},
    onUseAsOverlay: (CapturedMediaItem) -> Unit,
    onDeleteItem: (CapturedMediaItem) -> Unit,
    onClose: () -> Unit
) {
    BackHandler {
        if (selectedItem != null) {
            onSelectItem(null)
        } else {
            onClose()
        }
    }

    if (selectedItem != null) {
        GalleryDetailView(
            item = selectedItem,
            exif = exifMetadata,
            onBack = { onSelectItem(null) },
            onEdit = { onEditItem(selectedItem) },
            onUseAsOverlay = { onUseAsOverlay(selectedItem) },
            onDelete = { onDeleteItem(selectedItem) }
        )
    } else {
        GalleryGridView(
            mediaItems = mediaItems,
            onSelectItem = { onSelectItem(it) },
            onClose = onClose
        )
    }
}

@Composable
private fun GalleryGridView(
    mediaItems: List<CapturedMediaItem>,
    onSelectItem: (CapturedMediaItem) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("gallery_grid_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("gallery_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = InkPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = stringResource(R.string.gallery_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                color = InkPrimary
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "${mediaItems.size} items",
                style = MaterialTheme.typography.labelMedium,
                color = InkMuted,
                modifier = Modifier.padding(end = 12.dp)
            )
        }

        HorizontalDivider(color = GlassHairline, thickness = 0.75.dp)

        if (mediaItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = stringResource(R.string.gallery_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary
                    )
                    Text(
                        text = stringResource(R.string.gallery_empty_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                contentPadding = PaddingValues(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(mediaItems, key = { it.id }) { item ->
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(SurfaceCard)
                            .clickable { onSelectItem(item) }
                            .testTag("gallery_item_${item.id}")
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(item.uri)
                                .size(360)
                                .crossfade(150)
                                .build(),
                            contentDescription = item.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (item.isRawDng) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(GlassPanel)
                                    .border(0.5.dp, AmberAccent, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "DNG",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = AmberAccent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryDetailView(
    item: CapturedMediaItem,
    exif: PhotoExifMetadata?,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onUseAsOverlay: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("gallery_detail_screen")
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(item.uri)
                .crossfade(160)
                .build(),
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 64.dp)
        )

        // Top Bar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(GlassPanel)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("detail_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = InkPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = InkPrimary,
                    maxLines = 1
                )
                val sizeMb = item.sizeBytes / (1024.0 * 1024.0)
                Text(
                    text = "${if (item.isRawDng) "RAW DNG" else "JPEG"} · ${String.format(Locale.US, "%.2f MB", sizeMb)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.isRawDng) AmberAccent else InkMuted
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.testTag("detail_edit_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoFixHigh,
                    contentDescription = "Develop non-destructive copy",
                    tint = AmberAccent,
                    modifier = Modifier.size(21.dp)
                )
            }
            if (!item.isRawDng) {
                IconButton(
                    onClick = onUseAsOverlay,
                    modifier = Modifier.testTag("detail_use_overlay_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Layers,
                        contentDescription = stringResource(R.string.cd_use_as_overlay),
                        tint = InkPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
            IconButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = item.mimeType
                        putExtra(Intent.EXTRA_STREAM, item.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(intent, "Share capture"))
                    }
                },
                modifier = Modifier.testTag("detail_share_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = stringResource(R.string.cd_share_photo),
                    tint = InkPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
            IconButton(
                onClick = { showDeleteConfirm = true },
                modifier = Modifier.testTag("detail_delete_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete_photo),
                    tint = InkPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Bottom EXIF Metadata Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(GlassPanel)
                .border(0.75.dp, GlassHairline)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val metrics = listOfNotNull(
                exif?.iso,
                exif?.shutterSpeed,
                exif?.aperture,
                exif?.focalLength
            )
            if (metrics.isNotEmpty()) {
                Text(
                    text = metrics.joinToString("  ·  "),
                    style = MaterialTheme.typography.titleSmall,
                    color = AmberAccent
                )
            }
            val dims = exif?.dimensions ?: if (item.width > 0 && item.height > 0) "${item.width} × ${item.height}" else null
            val subtitle = listOfNotNull(dims, exif?.deviceModel, exif?.dateTaken).joinToString("  ·  ")
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSecondary
                )
            } else {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Pictures/VijaysView",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = SurfaceCard,
            titleContentColor = InkPrimary,
            textContentColor = InkSecondary,
            title = { Text("Delete capture?") },
            text = { Text("Remove ${item.displayName} from Pictures/VijaysView?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    }
                ) {
                    Text("Delete", color = StatusUnavailableColor)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = InkPrimary)
                }
            }
        )
    }
}
