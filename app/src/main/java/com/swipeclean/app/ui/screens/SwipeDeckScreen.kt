package com.swipeclean.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.swipeclean.app.data.model.PhotoItem
import com.swipeclean.app.data.model.SortOrder
import com.swipeclean.app.data.model.SwipeDecision
import com.swipeclean.app.data.model.formatBytes
import com.swipeclean.app.ui.GalleryUiState
import kotlinx.coroutines.launch
import kotlin.math.abs

private val KeepGreen = Color(0xFF16A34A)
private val DeleteRed = Color(0xFFDC2626)

@Composable
fun SwipeDeckScreen(
    monthKey: String,
    bucketName: String,
    uiState: GalleryUiState,
    onSortOrderChange: (SortOrder) -> Unit,
    onSwipe: (PhotoItem, SwipeDecision) -> Unit,
    onUndo: () -> Unit,
    onResetFolder: () -> Unit,
    onOpenReview: () -> Unit,
    onBackToFolders: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allSorted = uiState.photosInFolderSorted(monthKey, bucketName)
    val remaining = uiState.remainingPhotosInFolder(monthKey, bucketName)
    val inspectedCount = (allSorted.size - remaining.size).coerceAtLeast(0)
    val folderQueuedDeletes = allSorted.filter { uiState.decisions[it.id] == SwipeDecision.DELETE }
    val progress = if (allSorted.isEmpty()) 1f else inspectedCount.toFloat() / allSorted.size.toFloat()
    val canUndo = uiState.canUndoInFolder(monthKey, bucketName)

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val swipeThresholdPx = screenWidthPx * 0.28f

    var programmaticSwipe by remember { mutableStateOf<SwipeDecision?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Sort Order Toggle + Progress + Quick Review Shortcut
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SortOrder.entries.forEach { order ->
                    FilterChip(
                        selected = uiState.sortOrder == order,
                        onClick = { onSortOrderChange(order) },
                        label = {
                            Text(
                                text = order.label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
            }

            if (folderQueuedDeletes.isNotEmpty()) {
                TextButton(
                    onClick = onOpenReview,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Review (${folderQueuedDeletes.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$inspectedCount of ${allSorted.size} inspected",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Swipe left = delete · right = keep",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
            )
        }

        if (remaining.isEmpty()) {
            // Folder inspection complete state
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            tint = if (folderQueuedDeletes.isNotEmpty()) MaterialTheme.colorScheme.error else KeepGreen
                        )
                        Text(
                            text = "$bucketName inspected!",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (folderQueuedDeletes.isNotEmpty()) {
                                val bytes = folderQueuedDeletes.sumOf { it.sizeBytes }
                                "${folderQueuedDeletes.size} photos (${formatBytes(bytes)}) are held safely in memory. Open the folder-grouped review list to inspect or permanently delete them."
                            } else {
                                "You kept every photo in this folder."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(Modifier.height(4.dp))

                        if (folderQueuedDeletes.isNotEmpty()) {
                            Button(
                                onClick = onOpenReview,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Review Deletion Queue (${folderQueuedDeletes.size})")
                            }
                        }

                        OutlinedButton(
                            onClick = onResetFolder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Re-inspect this folder")
                        }

                        TextButton(onClick = onBackToFolders) {
                            Text("Back to folders")
                        }
                    }
                }
            }
        } else {
            // Card Deck Stage
            val visibleCards = remaining.take(3).reversed()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                visibleCards.forEachIndexed { indexFromBack, photo ->
                    val isTop = indexFromBack == visibleCards.lastIndex
                    val depth = visibleCards.lastIndex - indexFromBack

                    key(photo.id) {
                        SwipeablePhotoCard(
                            photo = photo,
                            isTop = isTop,
                            depth = depth,
                            swipeThresholdPx = swipeThresholdPx,
                            screenWidthPx = screenWidthPx,
                            programmaticSwipe = if (isTop) programmaticSwipe else null,
                            onProgrammaticSwipeConsumed = { programmaticSwipe = null },
                            onSwiped = { decision ->
                                onSwipe(photo, decision)
                            }
                        )
                    }
                }
            }

            // Bottom Tinder-style Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp, top = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = {
                        if (programmaticSwipe == null) {
                            scope.launch { programmaticSwipe = SwipeDecision.DELETE }
                        }
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(64.dp)
                        .border(2.dp, DeleteRed, CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Mark for deletion",
                            tint = DeleteRed,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Spacer(Modifier.width(24.dp))

                Surface(
                    onClick = onUndo,
                    enabled = canUndo,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shadowElevation = if (canUndo) 3.dp else 0.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .alpha(if (canUndo) 1f else 0.4f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Undo,
                            contentDescription = "Undo last swipe",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(Modifier.width(24.dp))

                Surface(
                    onClick = {
                        if (programmaticSwipe == null) {
                            scope.launch { programmaticSwipe = SwipeDecision.KEEP }
                        }
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(64.dp)
                        .border(2.dp, KeepGreen, CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "Keep photo",
                            tint = KeepGreen,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipeablePhotoCard(
    photo: PhotoItem,
    isTop: Boolean,
    depth: Int,
    swipeThresholdPx: Float,
    screenWidthPx: Float,
    programmaticSwipe: SwipeDecision?,
    onProgrammaticSwipeConsumed: () -> Unit,
    onSwiped: (SwipeDecision) -> Unit
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }

    LaunchedEffect(programmaticSwipe) {
        if (programmaticSwipe != null && isTop) {
            val targetX = if (programmaticSwipe == SwipeDecision.KEEP) screenWidthPx * 1.4f else -screenWidthPx * 1.4f
            offsetX.animateTo(targetX, animationSpec = tween(durationMillis = 260))
            onProgrammaticSwipeConsumed()
            onSwiped(programmaticSwipe)
        }
    }

    val rotationDeg = (offsetX.value / screenWidthPx) * 20f
    val keepAlpha = (offsetX.value / swipeThresholdPx).coerceIn(0f, 1f)
    val deleteAlpha = (-offsetX.value / swipeThresholdPx).coerceIn(0f, 1f)
    val scale = 1f - (depth * 0.045f)
    val stackTranslateY = depth * 22f

    Card(
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isTop) 8.dp else 2.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = if (isTop) offsetX.value else 0f
                translationY = if (isTop) offsetY.value * 0.35f else stackTranslateY
                rotationZ = if (isTop) rotationDeg else 0f
                alpha = 1f - (depth * 0.14f)
            }
            .then(
                if (isTop) {
                    Modifier.pointerInput(photo.id) {
                        detectDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    when {
                                        offsetX.value > swipeThresholdPx -> {
                                            offsetX.animateTo(screenWidthPx * 1.4f, tween(220))
                                            onSwiped(SwipeDecision.KEEP)
                                        }
                                        offsetX.value < -swipeThresholdPx -> {
                                            offsetX.animateTo(-screenWidthPx * 1.4f, tween(220))
                                            onSwiped(SwipeDecision.DELETE)
                                        }
                                        else -> {
                                            launch { offsetX.animateTo(0f, spring()) }
                                            launch { offsetY.animateTo(0f, spring()) }
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    launch { offsetX.animateTo(0f, spring()) }
                                    launch { offsetY.animateTo(0f, spring()) }
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                scope.launch {
                                    offsetX.snapTo(offsetX.value + dragAmount.x)
                                    offsetY.snapTo(offsetY.value + dragAmount.y)
                                }
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                model = photo.contentUri,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Bottom Metadata Scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = photo.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${photo.formattedDate} · ${photo.resolutionLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.22f)
                ) {
                    Text(
                        text = formatBytes(photo.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // KEEP stamp overlay
            if (isTop && keepAlpha > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(24.dp)
                        .rotate(-14f)
                        .alpha(keepAlpha)
                        .border(3.dp, KeepGreen, RoundedCornerShape(10.dp))
                        .background(KeepGreen.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "KEEP",
                        color = KeepGreen,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        letterSpacing = 2.sp
                    )
                }
            }

            // DELETE stamp overlay
            if (isTop && deleteAlpha > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(24.dp)
                        .rotate(14f)
                        .alpha(deleteAlpha)
                        .border(3.dp, DeleteRed, RoundedCornerShape(10.dp))
                        .background(DeleteRed.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "DELETE",
                        color = DeleteRed,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        letterSpacing = 2.sp
                    )
                }
            }

            // Subtle hint bar when dragging vertically isn't decisive
            if (isTop && abs(offsetX.value) < 8f) {
                Box(modifier = Modifier.size(0.dp))
            }
        }
    }
}
