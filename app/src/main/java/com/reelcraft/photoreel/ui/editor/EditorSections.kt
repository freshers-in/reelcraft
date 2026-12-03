package com.reelcraft.photoreel.ui.editor

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.reelcraft.photoreel.data.model.AspectRatio
import com.reelcraft.photoreel.data.model.BundledTrack
import com.reelcraft.photoreel.data.model.CaptionMode
import com.reelcraft.photoreel.data.model.CaptionStyle
import com.reelcraft.photoreel.data.model.MusicSource
import com.reelcraft.photoreel.data.model.NumberFormat
import com.reelcraft.photoreel.data.model.NumberPosition
import com.reelcraft.photoreel.data.model.NumberStyle
import com.reelcraft.photoreel.data.model.ReelColors
import com.reelcraft.photoreel.data.model.ScaleMode
import com.reelcraft.photoreel.data.model.SlideItem
import com.reelcraft.photoreel.data.model.SlideMotion
import com.reelcraft.photoreel.data.model.VideoConfig
import com.reelcraft.photoreel.data.model.VideoQuality
import com.reelcraft.photoreel.domain.Durations
import com.reelcraft.photoreel.engine.MusicSynthesizer
import com.reelcraft.photoreel.engine.PreviewRenderer
import com.reelcraft.photoreel.ui.components.ColorSwatchRow
import com.reelcraft.photoreel.ui.components.ControlLabel
import com.reelcraft.photoreel.ui.components.FramePreview
import com.reelcraft.photoreel.ui.components.LabeledSlider
import com.reelcraft.photoreel.ui.components.LabeledSwitch
import com.reelcraft.photoreel.ui.components.OptionChips
import com.reelcraft.photoreel.ui.components.SettingsSection
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// region Format

@Composable
fun FormatSection(config: VideoConfig, viewModel: ReelViewModel) {
    SettingsSection(
        title = "Video format",
        icon = Icons.Filled.AspectRatio,
        summary = "${config.aspectRatio.label} ${config.aspectRatio.description} · ${config.resolution}",
        initiallyExpanded = true,
    ) {
        ControlLabel("Aspect ratio")
        OptionChips(
            options = AspectRatio.entries,
            selected = config.aspectRatio,
            label = { "${it.label} ${it.description}" },
            onSelect = viewModel::setAspectRatio,
        )
        ControlLabel("Photo framing", trailing = config.scaleMode.description)
        OptionChips(
            options = ScaleMode.entries,
            selected = config.scaleMode,
            label = { it.label },
            onSelect = viewModel::setScaleMode,
        )
        if (config.scaleMode == ScaleMode.FIT) {
            ControlLabel("Bar colour")
            ColorSwatchRow(
                colors = ReelColors.backgroundPalette,
                selected = config.backgroundColor,
                onSelect = viewModel::setBackgroundColor,
            )
        }
        ControlLabel("Quality")
        OptionChips(
            options = VideoQuality.entries,
            selected = config.quality,
            label = { it.label },
            onSelect = viewModel::setQuality,
        )
        ControlLabel("Photo motion")
        OptionChips(
            options = SlideMotion.entries,
            selected = config.motion,
            label = { it.label },
            onSelect = viewModel::setMotion,
        )
        LabeledSwitch(
            label = "Fade between photos",
            supportingText = "Short dip to black at each change",
            checked = config.fadeTransitions,
            onCheckedChange = viewModel::setFadeTransitions,
        )
    }
}

// endregion

// region Duration

@Composable
fun DurationSection(state: EditorUiState, viewModel: ReelViewModel) {
    val focusManager = LocalFocusManager.current
    var customText by rememberSaveable { mutableStateOf("") }
    var customError by rememberSaveable { mutableStateOf(false) }

    SettingsSection(
        title = "Duration",
        icon = Icons.Filled.Timer,
        summary = "Default ${Durations.formatSeconds(state.globalDurationMs)} per photo · " +
            "total ${Durations.formatClock(state.totalDurationMs)}",
        initiallyExpanded = true,
    ) {
        ControlLabel("Quick select")
        OptionChips(
            options = Durations.presetsMs,
            selected = state.globalDurationMs,
            label = { Durations.formatSeconds(it) },
            onSelect = viewModel::setGlobalDuration,
        )
        LabeledSlider(
            label = "Seconds per photo",
            valueText = Durations.formatSeconds(state.globalDurationMs),
            value = state.globalDurationMs / 1000f,
            onValueChange = { seconds -> viewModel.setGlobalDuration((seconds * 1000f).roundToLong()) },
            valueRange = 0.5f..10f,
            steps = 18,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = customText,
                onValueChange = {
                    customText = it.take(6)
                    customError = false
                },
                modifier = Modifier.weight(1f),
                label = { Text("Custom (seconds)") },
                placeholder = { Text("e.g. 2.5") },
                isError = customError,
                supportingText = if (customError) {
                    { Text("Enter 0.5 to 60") }
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        customError = !viewModel.setGlobalDurationFromText(customText)
                        if (!customError) focusManager.clearFocus()
                    },
                ),
            )
            TextButton(
                onClick = {
                    customError = !viewModel.setGlobalDurationFromText(customText)
                    if (!customError) focusManager.clearFocus()
                },
                modifier = Modifier.padding(start = 8.dp),
            ) {
                Text("Set")
            }
        }
        Button(
            onClick = viewModel::applyGlobalDurationToAll,
            enabled = state.slides.isNotEmpty() && !state.allSlidesMatchGlobal,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Apply ${Durations.formatSeconds(state.globalDurationMs)} to all ${state.slides.size} photos")
        }
        Text(
            "New photos use this duration. Fine-tune each photo below with - and +.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// endregion

// region Numbering

@Composable
fun NumberingSection(
    state: EditorUiState,
    previewSlide: SlideItem?,
    previewIndex: Int,
    renderer: PreviewRenderer,
    viewModel: ReelViewModel,
) {
    val numbering = state.config.numbering
    SettingsSection(
        title = "Auto-number photos",
        icon = Icons.Filled.FormatListNumbered,
        summary = if (numbering.enabled) {
            "On · ${numbering.position.label} · ${numbering.sizeSp.roundToInt()}sp"
        } else {
            "Off"
        },
    ) {
        LabeledSwitch(
            label = "Auto-Number Photos",
            supportingText = "Shows 1, 2, 3... in the order of your list",
            checked = numbering.enabled,
            onCheckedChange = viewModel::setNumberingEnabled,
        )
        if (numbering.enabled) {
            if (previewSlide != null) {
                FramePreview(
                    renderer = renderer,
                    slide = previewSlide,
                    index = previewIndex,
                    total = state.slides.size,
                    config = state.config,
                    modifier = Modifier.fillMaxWidth(),
                    maxPreviewHeight = 220.dp,
                )
            }
            LabeledSlider(
                label = "Number size",
                valueText = "${numbering.sizeSp.roundToInt()}sp",
                value = numbering.sizeSp,
                onValueChange = { viewModel.setNumberSize(it.roundToInt().toFloat()) },
                valueRange = NumberStyle.MIN_SIZE_SP..NumberStyle.MAX_SIZE_SP,
            )
            ControlLabel("Position")
            OptionChips(
                options = NumberPosition.entries,
                selected = numbering.position,
                label = { it.label },
                onSelect = viewModel::setNumberPosition,
            )
            ControlLabel("Style")
            OptionChips(
                options = NumberFormat.entries,
                selected = numbering.format,
                label = { it.label },
                onSelect = viewModel::setNumberFormat,
            )
            ControlLabel("Number colour")
            ColorSwatchRow(
                colors = ReelColors.textPalette,
                selected = numbering.textColor,
                onSelect = viewModel::setNumberColor,
            )
            LabeledSwitch(
                label = "Background badge",
                supportingText = "Pill behind the number keeps it readable on bright photos",
                checked = numbering.showBadge,
                onCheckedChange = viewModel::setNumberBadge,
            )
            if (numbering.showBadge) {
                ControlLabel("Badge colour")
                ColorSwatchRow(
                    colors = listOf(ReelColors.TRANSLUCENT_BLACK) + ReelColors.backgroundPalette,
                    selected = numbering.badgeColor,
                    onSelect = viewModel::setNumberBadgeColor,
                )
            }
        }
    }
}

// endregion

// region Captions

@Composable
fun CaptionSection(
    state: EditorUiState,
    previewSlide: SlideItem?,
    previewIndex: Int,
    renderer: PreviewRenderer,
    viewModel: ReelViewModel,
) {
    val caption = state.config.caption
    var globalText by rememberSaveable { mutableStateOf(caption.globalText) }
    LaunchedEffect(caption.globalText) {
        if (caption.globalText != globalText) globalText = caption.globalText
    }

    SettingsSection(
        title = "Bottom text",
        icon = Icons.Filled.Subtitles,
        summary = when (caption.mode) {
            CaptionMode.OFF -> "Off"
            CaptionMode.GLOBAL -> "Same text on every photo"
            CaptionMode.PER_PHOTO -> "Own text for each photo"
        },
    ) {
        OptionChips(
            options = CaptionMode.entries,
            selected = caption.mode,
            label = { it.label },
            onSelect = viewModel::setCaptionMode,
        )
        if (caption.mode != CaptionMode.OFF) {
            OutlinedTextField(
                value = globalText,
                onValueChange = {
                    val limited = it.take(CaptionStyle.MAX_LENGTH)
                    globalText = limited
                    viewModel.setGlobalCaption(limited)
                },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(if (caption.mode == CaptionMode.GLOBAL) "Caption" else "Default caption (optional)")
                },
                supportingText = if (caption.mode == CaptionMode.PER_PHOTO) {
                    { Text("Type each photo's text in the list below") }
                } else {
                    null
                },
                maxLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            if (previewSlide != null) {
                FramePreview(
                    renderer = renderer,
                    slide = previewSlide,
                    index = previewIndex,
                    total = state.slides.size,
                    config = state.config,
                    modifier = Modifier.fillMaxWidth(),
                    maxPreviewHeight = 220.dp,
                )
            }
            LabeledSlider(
                label = "Text size",
                valueText = "${caption.sizeSp.roundToInt()}sp",
                value = caption.sizeSp,
                onValueChange = { viewModel.setCaptionSize(it.roundToInt().toFloat()) },
                valueRange = CaptionStyle.MIN_SIZE_SP..CaptionStyle.MAX_SIZE_SP,
            )
            ControlLabel("Text colour")
            ColorSwatchRow(
                colors = ReelColors.textPalette,
                selected = caption.textColor,
                onSelect = viewModel::setCaptionColor,
            )
            LabeledSwitch(
                label = "Dark backdrop bar",
                supportingText = "Semi-transparent bar behind the text",
                checked = caption.showBackdrop,
                onCheckedChange = viewModel::setCaptionBackdrop,
            )
            if (caption.showBackdrop) {
                LabeledSlider(
                    label = "Backdrop opacity",
                    valueText = "${(caption.backdropOpacity * 100).roundToInt()}%",
                    value = caption.backdropOpacity,
                    onValueChange = viewModel::setCaptionBackdropOpacity,
                    valueRange = 0.1f..0.9f,
                )
            }
        }
    }
}

// endregion

// region Music

@Composable
fun MusicSection(state: EditorUiState, viewModel: ReelViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audio = state.config.audio
    val controller = remember { MusicPreviewController(context) }
    var preparingKey by remember { mutableStateOf<String?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    LaunchedEffect(audio.volume) { controller.setVolume(audio.volume) }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            controller.stop()
            viewModel.setMusicSource(MusicSource.Custom(uri, queryDisplayName(context, uri)))
        }
    }

    fun previewBundled(track: BundledTrack) {
        val key = track.name
        if (controller.playingKey == key) {
            controller.stop()
            return
        }
        preparingKey = key
        previewError = null
        scope.launch {
            try {
                val file = withContext(Dispatchers.Default) { MusicSynthesizer.trackFile(context, track) }
                controller.toggle(key, Uri.fromFile(file), audio.volume)
            } catch (error: IOException) {
                previewError = "Could not prepare ${track.title}: ${error.message}"
            } finally {
                preparingKey = null
            }
        }
    }

    SettingsSection(
        title = "Background music",
        icon = Icons.Filled.MusicNote,
        summary = when (val source = audio.source) {
            MusicSource.None -> "No music"
            is MusicSource.Bundled -> "${source.track.title} · ${(audio.volume * 100).roundToInt()}%"
            is MusicSource.Custom -> "${source.displayName} · ${(audio.volume * 100).roundToInt()}%"
        },
    ) {
        MusicOptionRow(
            title = "No music",
            subtitle = "Silent video",
            selected = audio.source == MusicSource.None,
            onSelect = {
                controller.stop()
                viewModel.setMusicSource(MusicSource.None)
            },
        )
        HorizontalDivider()
        Text(
            "Built-in tracks (made on your phone, royalty-free)",
            style = MaterialTheme.typography.labelLarge,
        )
        BundledTrack.entries.forEach { track ->
            val selected = (audio.source as? MusicSource.Bundled)?.track == track
            MusicOptionRow(
                title = track.title,
                subtitle = "${track.description} · ${track.bpm} BPM",
                selected = selected,
                onSelect = { viewModel.setMusicSource(MusicSource.Bundled(track)) },
                trailing = {
                    when {
                        preparingKey == track.name -> CircularProgressIndicator(
                            modifier = Modifier
                                .padding(12.dp)
                                .size(24.dp),
                            strokeWidth = 2.dp,
                        )

                        else -> IconButton(onClick = { previewBundled(track) }) {
                            val playing = controller.playingKey == track.name
                            Icon(
                                if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = if (playing) "Stop ${track.title}" else "Play ${track.title}",
                            )
                        }
                    }
                },
            )
        }
        HorizontalDivider()
        val custom = audio.source as? MusicSource.Custom
        if (custom != null) {
            MusicOptionRow(
                title = custom.displayName,
                subtitle = "From your phone",
                selected = true,
                onSelect = {},
                trailing = {
                    IconButton(onClick = { controller.toggle("custom", custom.uri, audio.volume) }) {
                        val playing = controller.playingKey == "custom"
                        Icon(
                            if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = if (playing) "Stop preview" else "Play preview",
                        )
                    }
                },
            )
        }
        OutlinedButton(
            onClick = { audioPicker.launch("audio/*") },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.AudioFile, contentDescription = null)
            Text(
                if (custom == null) "Pick audio from phone (MP3, AAC, WAV)" else "Pick a different audio file",
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        previewError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (audio.hasMusic) {
            LabeledSlider(
                label = "Music volume",
                valueText = "${(audio.volume * 100).roundToInt()}%",
                value = audio.volume,
                onValueChange = viewModel::setMusicVolume,
                valueRange = 0f..1f,
            )
            LabeledSwitch(
                label = "Fade out at the end",
                supportingText = "Smooth 2-second fade as the video finishes",
                checked = audio.fadeOut,
                onCheckedChange = viewModel::setMusicFadeOut,
            )
            Text(
                "Short music loops to fill the video; long music is trimmed at the last photo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MusicOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

// endregion
