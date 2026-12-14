package com.pocofiles.app.ui.components

import android.graphics.drawable.Drawable
import android.os.Build
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import com.pocofiles.app.data.model.FileCategory
import com.pocofiles.app.data.model.FileItem
import com.pocofiles.app.data.model.StorageBreakdown
import com.pocofiles.app.ui.theme.LocalHyperColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

fun formatFileSize(context: android.content.Context, bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    return Formatter.formatShortFileSize(context, bytes)
}

fun formatShortDate(ms: Long): String {
    if (ms <= 0L) return ""
    return SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(ms))
}

/**
 * Kompakter Donut-/Ring-Chart (Canvas, ca. 72.dp) mit Kategorie-Legende.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactStorageRingCard(
    breakdown: StorageBreakdown?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hyperColors = LocalHyperColors.current

    val total = breakdown?.totalBytes?.coerceAtLeast(1L) ?: 1L
    val used = breakdown?.usedBytes ?: 0L
    val usedFraction = (used.toFloat() / total.toFloat()).coerceIn(0f, 1f)

    val animatedFraction by animateFloatAsState(
        targetValue = usedFraction,
        animationSpec = tween(durationMillis = 550),
        label = "storageRingFraction"
    )

    val segments = remember(breakdown, hyperColors) {
        if (breakdown == null) emptyList() else listOf(
            "Fotos" to breakdown.photosBytes to hyperColors.photosColor,
            "Videos" to breakdown.videosBytes to hyperColors.videosColor,
            "Apps" to breakdown.apksBytes to hyperColors.apksColor,
            "Sonstiges" to (breakdown.otherBytes + breakdown.docsBytes + breakdown.audioBytes + breakdown.archivesBytes) to hyperColors.otherColor
        )
    }

    Surface(
        color = hyperColors.cardBackground,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(72.dp)
            ) {
                val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                Canvas(modifier = Modifier.size(72.dp)) {
                    val strokeWidth = 9.dp.toPx()
                    val inset = strokeWidth / 2f
                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    val topLeft = Offset(inset, inset)

                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )

                    var startAngle = -90f
                    for ((pair, color) in segments) {
                        val (_, bytes) = pair
                        if (bytes > 0L) {
                            val sweep = (bytes.toFloat() / total.toFloat()) * 360f * animatedFraction
                            if (sweep > 0.5f) {
                            drawArc(
                                color = color,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                            )
                            startAngle += sweep
                        }
                    }
                    }
                }
                Text(
                    text = "${(usedFraction * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                    color = hyperColors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Belegt: ${formatFileSize(context, used)} / ${formatFileSize(context, total)}",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                    color = hyperColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))

                // 2x2 kompakte Farblegende
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (rowIdx in 0..1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (colIdx in 0..1) {
                                val idx = rowIdx * 2 + colIdx
                                val entry = segments.getOrNull(idx)
                                if (entry != null) {
                                    val (labelPair, color) = entry
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(color)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "${labelPair.first} ${formatFileSize(context, labelPair.second)}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                            color = hyperColors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Echte Thumbnail- und APK-Icon-Vorschau (8.dp abgerundet) mit Coil.
 */
@Composable
fun FileThumbnailBadge(
    item: FileItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hyperColors = LocalHyperColors.current
    val shape = RoundedCornerShape(8.dp)

    if (item.isDirectory) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(42.dp)
                .clip(shape)
                .background(hyperColors.folderYellow.copy(alpha = 0.16f))
        ) {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = hyperColors.folderYellow,
                modifier = Modifier.size(24.dp)
            )
        }
        return
    }

    if (item.extension.equals("apk", ignoreCase = true)) {
        var apkIcon by remember(item.path) { mutableStateOf<Drawable?>(null) }
        LaunchedEffect(item.path) {
            val pm = context.packageManager
            val info = runCatching {
                pm.getPackageArchiveInfo(item.path, 0)?.apply {
                    applicationInfo?.sourceDir = item.path
                    applicationInfo?.publicSourceDir = item.path
                }
            }.getOrNull()
            apkIcon = info?.applicationInfo?.loadIcon(pm)
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(42.dp)
                .clip(shape)
                .background(hyperColors.apksColor.copy(alpha = 0.15f))
        ) {
            if (apkIcon != null) {
                Image(
                    painter = rememberDrawablePainter(drawable = apkIcon),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(7.dp))
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Android,
                    contentDescription = null,
                    tint = hyperColors.apksColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        return
    }

    val supportsVisualThumb = item.category == FileCategory.IMAGES ||
        item.category == FileCategory.VIDEOS ||
        item.extension.equals("pdf", ignoreCase = true)

    if (supportsVisualThumb) {
        val model = remember(item.path) {
            ImageRequest.Builder(context)
                .data(File(item.path))
                .size(160, 160)
                .crossfade(100)
                .build()
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(42.dp)
                .clip(shape)
                .background(hyperColors.cardElevated)
        ) {
            AsyncImage(
                model = model,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val (icon, tint) = when (item.category) {
        FileCategory.AUDIO -> Icons.Rounded.AudioFile to hyperColors.audioColor
        FileCategory.DOCUMENTS -> Icons.Rounded.Description to hyperColors.docsColor
        FileCategory.ARCHIVES -> Icons.Rounded.FolderZip to hyperColors.archivesColor
        FileCategory.VIDEOS -> Icons.Rounded.VideoFile to hyperColors.videosColor
        FileCategory.IMAGES -> Icons.Rounded.Image to hyperColors.photosColor
        FileCategory.APKS -> Icons.Rounded.Android to hyperColors.apksColor
        else -> Icons.Rounded.InsertDriveFile to hyperColors.textSecondary
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(42.dp)
            .clip(shape)
            .background(tint.copy(alpha = 0.14f))
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

/**
 * Datei-/Ordnerzeile mit iOS-inspiriertem 0.97f Spring-Scale, HapticFeedbackType.LongPress
 * sowie optionalem Drag-and-Drop-Griff.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRowCard(
    item: FileItem,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    isDragMode: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSelect: () -> Unit,
    onDragStart: () -> Unit = {},
    onDragDelta: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hyperColors = LocalHyperColors.current
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    var isLongHolding by remember { mutableStateOf(false) }

    val targetScale = when {
        isLongHolding -> 0.97f
        isPressed -> 0.985f
        else -> 1.0f
    }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f),
        label = "rowScaleSpring"
    )

    val rowBg = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    } else {
        hyperColors.cardBackground
    }

    Surface(
        color = rowBg,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    if (isSelectionMode) onToggleSelect() else onClick()
                },
                onLongClick = {
                    isLongHolding = true
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPress()
                    isLongHolding = false
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileThumbnailBadge(item = item)

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                    color = hyperColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val subtitle = if (item.isDirectory) {
                    "${item.childCount} Elemente • ${formatShortDate(item.lastModifiedMs)}"
                } else {
                    "${formatFileSize(context, item.sizeBytes)} • ${formatShortDate(item.lastModifiedMs)}"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = hyperColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isDragMode) {
                var dragAccum by remember { mutableFloatStateOf(0f) }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .pointerInput(item.path) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    dragAccum = 0f
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDragStart()
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragAccum += dragAmount.y
                                    val rowThresholdPx = 56f
                                    if (kotlin.math.abs(dragAccum) >= rowThresholdPx) {
                                        val steps = (dragAccum / rowThresholdPx).toInt()
                                        if (steps != 0) {
                                            onDragDelta(steps.toFloat())
                                            dragAccum -= steps * rowThresholdPx
                                        }
                                    }
                                },
                                onDragEnd = { onDragEnd() },
                                onDragCancel = { onDragEnd() }
                            )
                        }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = "Verschieben",
                        tint = hyperColors.textSecondary
                    )
                }
            }

            if (isSelectionMode || isSelected) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else Color.Transparent
                        )
                        .border(
                            width = 1.5.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else hyperColors.textSecondary,
                            shape = CircleShape
                        )
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Transparente TopAppBar (alpha = 0.88f + Blur ab Android 12) für Ordner-Modus & Suche.
 */
@Composable
fun HyperTopBar(
    title: String,
    canNavigateUp: Boolean,
    isSearchActive: Boolean,
    searchQuery: String,
    selectedCount: Int,
    onNavigateUp: () -> Unit,
    onSearchToggle: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onOpenOverflowMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hyperColors = LocalHyperColors.current
    val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(18.dp)
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .alpha(0.88f)
                .then(blurMod)
                .background(hyperColors.translucentBar)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            if (selectedCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClearSelection) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Auswahl beenden",
                            tint = hyperColors.textPrimary
                        )
                    }
                    Text(
                        text = "$selectedCount ausgewählt",
                        style = MaterialTheme.typography.titleMedium,
                        color = hyperColors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.TextButton(onClick = onSelectAll) {
                        Text("Alle")
                    }
                }
            } else if (isSearchActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        placeholder = { Text("Suchen...") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            IconButton(onClick = { onSearchToggle(false) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Suche schließen")
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canNavigateUp) {
                        IconButton(onClick = onNavigateUp) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Zurück",
                                tint = hyperColors.textPrimary
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(10.dp))
                    }

                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = hyperColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(onClick = { onSearchToggle(true) }) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Suchen",
                            tint = hyperColors.textPrimary
                        )
                    }
                    IconButton(onClick = onOpenOverflowMenu) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Menü",
                            tint = hyperColors.textPrimary
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = hyperColors.divider)
        }
    }
}

/**
 * Fixe HyperOS-Aktionsleiste (alpha = 0.88f, slideInVertically + fadeIn in <= 180ms).
 */
@Composable
fun HyperBottomActionBar(
    visible: Boolean,
    selectedCount: Int,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hyperColors = LocalHyperColors.current
    val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(18.dp)
    } else {
        Modifier
    }

    AnimatedVisibility(
        visible = visible && selectedCount > 0,
        enter = slideInVertically(animationSpec = tween(160)) { it } + fadeIn(animationSpec = tween(160)),
        exit = slideOutVertically(animationSpec = tween(140)) { it } + fadeOut(animationSpec = tween(140)),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .alpha(0.88f)
                    .then(blurMod)
                    .background(hyperColors.translucentBar)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                HorizontalDivider(thickness = 0.5.dp, color = hyperColors.divider)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ActionBarItem(Icons.Rounded.Share, "Teilen", onShare)
                    ActionBarItem(Icons.AutoMirrored.Rounded.DriveFileMove, "Verschieben", onMove)
                    ActionBarItem(Icons.Rounded.ContentCopy, "Kopieren", onCopy)
                    ActionBarItem(Icons.Rounded.DriveFileRenameOutline, "Umbenennen", onRename)
                    ActionBarItem(Icons.Rounded.DeleteOutline, "Löschen", onDelete, tint = hyperColors.textPrimary)
                    ActionBarItem(Icons.Rounded.MoreHoriz, "Mehr", onMore)
                }
            }
        }
    }
}

@Composable
private fun ActionBarItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    val hyperColors = LocalHyperColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = hyperColors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
