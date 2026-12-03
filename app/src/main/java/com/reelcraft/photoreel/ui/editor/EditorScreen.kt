package com.reelcraft.photoreel.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelcraft.photoreel.data.model.CaptionMode
import com.reelcraft.photoreel.data.model.SlideItem
import com.reelcraft.photoreel.domain.Durations
import com.reelcraft.photoreel.engine.PreviewRenderer
import com.reelcraft.photoreel.ui.components.FramePreview

/**
 * Main editing screen: pick and order photos, set durations, numbering, captions, music and
 * output format, then start the export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: ReelViewModel,
    previewRenderer: PreviewRenderer,
    snackbarHostState: SnackbarHostState,
    onCreateVideo: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var selectedSlideId by rememberSaveable { mutableStateOf<Long?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        viewModel.addPhotos(uris)
    }
    val launchPicker = {
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    // Android 8-9 need storage permission to save into Movies; newer versions do not.
    val needsLegacyPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
    var permissionDenied by remember { mutableStateOf(false) }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onCreateVideo() else permissionDenied = true
    }
    val startExport = {
        val granted = !needsLegacyPermission || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) onCreateVideo() else storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    val slides = state.slides
    val previewIndex = slides.indexOfFirst { it.id == selectedSlideId }.takeIf { it >= 0 } ?: 0
    val previewSlide: SlideItem? = slides.getOrNull(previewIndex)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("PhotoReel Maker", fontWeight = FontWeight.SemiBold)
                        if (slides.isNotEmpty()) {
                            Text(
                                "${slides.size} photos · ${Durations.formatClock(state.totalDurationMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = launchPicker) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Add photos")
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }, enabled = slides.isNotEmpty()) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Reverse order") },
                                leadingIcon = { Icon(Icons.Filled.SwapVert, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    viewModel.reverseOrder()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Shuffle") },
                                leadingIcon = { Icon(Icons.Filled.Shuffle, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    viewModel.shuffleOrder()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Remove all photos") },
                                leadingIcon = { Icon(Icons.Filled.DeleteSweep, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    confirmClear = true
                                },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (slides.isNotEmpty()) {
                Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                    Button(
                        onClick = startExport,
                        enabled = state.canExport,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .height(52.dp),
                    ) {
                        Icon(Icons.Filled.Movie, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "Create video (${Durations.formatClock(state.totalDurationMs)})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        if (slides.isEmpty()) {
            EmptyState(onAddPhotos = launchPicker, modifier = Modifier.padding(padding))
        } else {
            EditorContent(
                state = state,
                viewModel = viewModel,
                previewRenderer = previewRenderer,
                previewSlide = previewSlide,
                previewIndex = previewIndex,
                selectedSlideId = previewSlide?.id,
                onSelectSlide = { selectedSlideId = it },
                onAddPhotos = launchPicker,
                contentPadding = padding,
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Remove all photos?") },
            text = { Text("Your settings stay the same. Photos in your gallery are not deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearSlides()
                }) { Text("Remove all") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }

    if (permissionDenied) {
        AlertDialog(
            onDismissRequest = { permissionDenied = false },
            title = { Text("Storage permission needed") },
            text = { Text("On this Android version the app needs storage access to save videos into Movies/PhotoReelMaker.") },
            confirmButton = { TextButton(onClick = { permissionDenied = false }) { Text("OK") } },
        )
    }
}

@Composable
private fun EmptyState(onAddPhotos: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.AddPhotoAlternate,
            contentDescription = null,
            modifier = Modifier.size(96.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(16.dp))
        Text("Turn photos into a video", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            "Pick photos, set how long each one shows, add numbers, captions and music, " +
                "then share to Instagram, YouTube or Facebook. Works offline.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAddPhotos, modifier = Modifier.height(52.dp)) {
            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Choose photos")
        }
    }
}

@Composable
private fun EditorContent(
    state: EditorUiState,
    viewModel: ReelViewModel,
    previewRenderer: PreviewRenderer,
    previewSlide: SlideItem?,
    previewIndex: Int,
    selectedSlideId: Long?,
    onSelectSlide: (Long) -> Unit,
    onAddPhotos: () -> Unit,
    contentPadding: PaddingValues,
) {
    val slides = state.slides
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val spacingPx = with(density) { 12.dp.toPx() }
    // Distance between two rows; measured from the dragged row itself.
    var rowStepPx by remember { mutableFloatStateOf(with(density) { 150.dp.toPx() }) }

    // Drag-to-reorder state. The dragged row follows the finger; every time it passes half a
    // row, it swaps with its neighbour and the offset is rebased.
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val currentSlides by rememberUpdatedState(slides)

    val rowActions = remember(viewModel) {
        SlideRowActions(
            onSelect = onSelectSlide,
            onIncrease = viewModel::increaseSlideDuration,
            onDecrease = viewModel::decreaseSlideDuration,
            onMoveUp = viewModel::moveSlideUp,
            onMoveDown = viewModel::moveSlideDown,
            onDuplicate = viewModel::duplicateSlide,
            onRemove = viewModel::removeSlide,
            onCaptionChange = viewModel::setSlideCaption,
        )
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (previewSlide != null) {
            item(key = "preview") {
                PreviewCard(
                    renderer = previewRenderer,
                    slide = previewSlide,
                    index = previewIndex,
                    total = slides.size,
                    state = state,
                    onPrevious = { slides.getOrNull(previewIndex - 1)?.let { onSelectSlide(it.id) } },
                    onNext = { slides.getOrNull(previewIndex + 1)?.let { onSelectSlide(it.id) } },
                )
            }
        }
        item(key = "format") { FormatSection(state.config, viewModel) }
        item(key = "duration") { DurationSection(state, viewModel) }
        item(key = "numbering") { NumberingSection(state, previewSlide, previewIndex, previewRenderer, viewModel) }
        item(key = "captions") { CaptionSection(state, previewSlide, previewIndex, previewRenderer, viewModel) }
        item(key = "music") { MusicSection(state, viewModel) }
        item(key = "photos_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Photos (${slides.size})", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Drag the handle or use the arrows to reorder",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(onClick = onAddPhotos) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("Add")
                }
            }
        }
        itemsIndexed(slides, key = { _, slide -> slide.id }) { index, slide ->
            val isDragging = draggingId == slide.id
            SlideListItem(
                slide = slide,
                position = index + 1,
                total = slides.size,
                isSelected = slide.id == selectedSlideId,
                showCaptionField = state.config.caption.mode == CaptionMode.PER_PHOTO,
                actions = rowActions,
                dragOffsetY = dragOffset,
                isDragging = isDragging,
                onDragStart = {
                    draggingId = slide.id
                    dragOffset = 0f
                },
                onDrag = { deltaY ->
                    dragOffset += deltaY
                    val list = currentSlides
                    val from = list.indexOfFirst { it.id == slide.id }
                    if (from >= 0) {
                        if (dragOffset > rowStepPx / 2 && from < list.lastIndex) {
                            viewModel.moveSlide(from, from + 1)
                            dragOffset -= rowStepPx
                        } else if (dragOffset < -rowStepPx / 2 && from > 0) {
                            viewModel.moveSlide(from, from - 1)
                            dragOffset += rowStepPx
                        }
                    }
                },
                onDragEnd = {
                    draggingId = null
                    dragOffset = 0f
                },
                modifier = if (isDragging) {
                    Modifier
                        .zIndex(1f)
                        .onSizeChanged { rowStepPx = it.height + spacingPx }
                } else {
                    Modifier.animateItem()
                },
            )
        }
    }
}

@Composable
private fun PreviewCard(
    renderer: PreviewRenderer,
    slide: SlideItem,
    index: Int,
    total: Int,
    state: EditorUiState,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            FramePreview(
                renderer = renderer,
                slide = slide,
                index = index,
                total = total,
                config = state.config,
                modifier = Modifier.fillMaxWidth(),
                maxPreviewHeight = 360.dp,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrevious, enabled = index > 0) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous photo")
                }
                Text(
                    "Photo ${index + 1} of $total · ${Durations.formatSeconds(slide.durationMs)}",
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onNext, enabled = index < total - 1) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next photo")
                }
            }
        }
    }
}
