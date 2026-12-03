package com.reelcraft.photoreel.ui.editor

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.reelcraft.photoreel.data.model.AspectRatio
import com.reelcraft.photoreel.data.model.AudioSettings
import com.reelcraft.photoreel.data.model.BundledTrack
import com.reelcraft.photoreel.data.model.CaptionMode
import com.reelcraft.photoreel.data.model.CaptionStyle
import com.reelcraft.photoreel.data.model.ExportStage
import com.reelcraft.photoreel.data.model.ExportState
import com.reelcraft.photoreel.data.model.MusicSource
import com.reelcraft.photoreel.data.model.NumberFormat
import com.reelcraft.photoreel.data.model.NumberPosition
import com.reelcraft.photoreel.data.model.NumberStyle
import com.reelcraft.photoreel.data.model.ScaleMode
import com.reelcraft.photoreel.data.model.SlideItem
import com.reelcraft.photoreel.data.model.SlideMotion
import com.reelcraft.photoreel.data.model.VideoConfig
import com.reelcraft.photoreel.data.model.VideoQuality
import com.reelcraft.photoreel.domain.Durations
import com.reelcraft.photoreel.domain.ExportEvent
import com.reelcraft.photoreel.domain.VideoExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Everything the editor and export screens render. */
data class EditorUiState(
    val slides: List<SlideItem> = emptyList(),
    val config: VideoConfig = VideoConfig(),
    /** Value of the global duration control, applied to every slide with "Apply to All". */
    val globalDurationMs: Long = Durations.DEFAULT_SLIDE_MS,
    val exportState: ExportState = ExportState.Idle,
    /** True while a removed slide can still be restored with [ReelViewModel.undoRemove]. */
    val canUndoRemove: Boolean = false,
) {
    val totalDurationMs: Long get() = slides.sumOf { it.durationMs }
    val isExporting: Boolean get() = exportState is ExportState.Rendering
    val canExport: Boolean get() = slides.isNotEmpty() && !isExporting

    /** True when every slide already uses [globalDurationMs]. */
    val allSlidesMatchGlobal: Boolean get() = slides.all { it.durationMs == globalDurationMs }
}

/** One-off messages for a snackbar. The UI turns them into localised text. */
sealed interface UserMessage {
    data class PhotosAdded(val added: Int, val skipped: Int) : UserMessage

    data class PhotoLimitReached(val max: Int) : UserMessage

    data object SlideRemoved : UserMessage

    data class DurationAppliedToAll(val durationMs: Long, val slideCount: Int) : UserMessage

    data object NoPhotosToExport : UserMessage

    data class ExportFailed(val reason: String) : UserMessage
}

/**
 * Shared state holder for the editor and export screens.
 *
 * The slide list and the main settings are written to [SavedStateHandle] so a project survives
 * the app process being killed while the Photo Picker or another app is in front.
 */
class ReelViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val exporter: VideoExporter,
) : ViewModel() {

    private val _uiState = MutableStateFlow(restoreState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val messageChannel = Channel<UserMessage>(Channel.BUFFERED)
    val messages: Flow<UserMessage> = messageChannel.receiveAsFlow()

    private var nextSlideId: Long = (_uiState.value.slides.maxOfOrNull { it.id } ?: 0L) + 1L
    private var lastRemoved: RemovedSlide? = null
    private var exportJob: Job? = null

    private data class RemovedSlide(val slide: SlideItem, val index: Int)

    // region Photos

    /** Appends picked photos, keeping their picker order and using the current global duration. */
    fun addPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val current = _uiState.value
        val room = (MAX_SLIDES - current.slides.size).coerceAtLeast(0)
        val accepted = uris.take(room)
        val skipped = uris.size - accepted.size
        if (accepted.isNotEmpty()) {
            val newSlides = accepted.map { uri ->
                SlideItem(id = nextSlideId++, uri = uri, durationMs = current.globalDurationMs)
            }
            updateState { it.copy(slides = it.slides + newSlides) }
        }
        if (skipped > 0) {
            sendMessage(UserMessage.PhotoLimitReached(MAX_SLIDES))
        }
        if (accepted.isNotEmpty()) {
            sendMessage(UserMessage.PhotosAdded(added = accepted.size, skipped = skipped))
        }
    }

    fun removeSlide(id: Long) {
        val index = _uiState.value.slides.indexOfFirst { it.id == id }
        if (index < 0) return
        lastRemoved = RemovedSlide(_uiState.value.slides[index], index)
        updateState { state ->
            state.copy(slides = state.slides.filterNot { it.id == id }, canUndoRemove = true)
        }
        sendMessage(UserMessage.SlideRemoved)
    }

    fun undoRemove() {
        val removed = lastRemoved ?: return
        lastRemoved = null
        updateState { state ->
            val list = state.slides.toMutableList()
            list.add(removed.index.coerceIn(0, list.size), removed.slide)
            state.copy(slides = list, canUndoRemove = false)
        }
    }

    /** Clears the undo buffer, e.g. when the "Removed" snackbar times out. */
    fun dismissUndo() {
        lastRemoved = null
        updateState { it.copy(canUndoRemove = false) }
    }

    fun clearSlides() {
        lastRemoved = null
        updateState { it.copy(slides = emptyList(), canUndoRemove = false) }
    }

    /** Moves a slide from one list position to another (used by drag-to-reorder). */
    fun moveSlide(fromIndex: Int, toIndex: Int) {
        updateState { state ->
            val slides = state.slides
            if (fromIndex !in slides.indices || toIndex !in slides.indices || fromIndex == toIndex) {
                return@updateState state
            }
            val list = slides.toMutableList()
            list.add(toIndex, list.removeAt(fromIndex))
            state.copy(slides = list)
        }
    }

    fun moveSlideUp(id: Long) {
        val index = _uiState.value.slides.indexOfFirst { it.id == id }
        if (index > 0) moveSlide(index, index - 1)
    }

    fun moveSlideDown(id: Long) {
        val slides = _uiState.value.slides
        val index = slides.indexOfFirst { it.id == id }
        if (index >= 0 && index < slides.lastIndex) moveSlide(index, index + 1)
    }

    /** Inserts a copy of the slide right after the original. */
    fun duplicateSlide(id: Long) {
        val state = _uiState.value
        if (state.slides.size >= MAX_SLIDES) {
            sendMessage(UserMessage.PhotoLimitReached(MAX_SLIDES))
            return
        }
        val index = state.slides.indexOfFirst { it.id == id }
        if (index < 0) return
        val copy = state.slides[index].copy(id = nextSlideId++)
        updateState { s ->
            val list = s.slides.toMutableList()
            list.add((index + 1).coerceAtMost(list.size), copy)
            s.copy(slides = list)
        }
    }

    fun reverseOrder() {
        updateState { it.copy(slides = it.slides.reversed()) }
    }

    fun shuffleOrder() {
        updateState { it.copy(slides = it.slides.shuffled()) }
    }

    // endregion

    // region Durations

    fun setSlideDuration(id: Long, durationMs: Long) {
        val snapped = Durations.snap(durationMs)
        updateSlide(id) { it.copy(durationMs = snapped) }
    }

    fun increaseSlideDuration(id: Long) {
        updateSlide(id) { it.copy(durationMs = Durations.increase(it.durationMs)) }
    }

    fun decreaseSlideDuration(id: Long) {
        updateSlide(id) { it.copy(durationMs = Durations.decrease(it.durationMs)) }
    }

    /** Sets the global duration value without changing existing slides. */
    fun setGlobalDuration(durationMs: Long) {
        val snapped = Durations.snap(durationMs)
        updateState { it.copy(globalDurationMs = snapped) }
    }

    /** Parses typed seconds ("2.5") into the global duration. Returns false for invalid input. */
    fun setGlobalDurationFromText(text: String): Boolean {
        val parsed = Durations.parseSeconds(text) ?: return false
        setGlobalDuration(parsed)
        return true
    }

    /** "Apply to All": gives every slide the global duration. */
    fun applyGlobalDurationToAll() {
        val state = _uiState.value
        if (state.slides.isEmpty()) return
        val duration = state.globalDurationMs
        updateState { s -> s.copy(slides = s.slides.map { it.copy(durationMs = duration) }) }
        sendMessage(UserMessage.DurationAppliedToAll(durationMs = duration, slideCount = state.slides.size))
    }

    // endregion

    // region Captions

    fun setSlideCaption(id: Long, caption: String) {
        val trimmed = caption.take(CaptionStyle.MAX_LENGTH)
        updateSlide(id) { it.copy(caption = trimmed) }
    }

    fun setCaptionMode(mode: CaptionMode) = updateCaption { it.copy(mode = mode) }

    fun setGlobalCaption(text: String) = updateCaption { it.copy(globalText = text.take(CaptionStyle.MAX_LENGTH)) }

    fun setCaptionSize(sizeSp: Float) = updateCaption {
        it.copy(sizeSp = sizeSp.coerceIn(CaptionStyle.MIN_SIZE_SP, CaptionStyle.MAX_SIZE_SP))
    }

    fun setCaptionColor(color: Int) = updateCaption { it.copy(textColor = color) }

    fun setCaptionBackdrop(enabled: Boolean) = updateCaption { it.copy(showBackdrop = enabled) }

    fun setCaptionBackdropOpacity(opacity: Float) = updateCaption {
        it.copy(backdropOpacity = opacity.coerceIn(0f, 1f))
    }

    // endregion

    // region Numbering

    fun setNumberingEnabled(enabled: Boolean) = updateNumbering { it.copy(enabled = enabled) }

    fun setNumberSize(sizeSp: Float) = updateNumbering {
        it.copy(sizeSp = sizeSp.coerceIn(NumberStyle.MIN_SIZE_SP, NumberStyle.MAX_SIZE_SP))
    }

    fun setNumberPosition(position: NumberPosition) = updateNumbering { it.copy(position = position) }

    fun setNumberColor(color: Int) = updateNumbering { it.copy(textColor = color) }

    fun setNumberBadge(enabled: Boolean) = updateNumbering { it.copy(showBadge = enabled) }

    fun setNumberBadgeColor(color: Int) = updateNumbering { it.copy(badgeColor = color) }

    fun setNumberFormat(format: NumberFormat) = updateNumbering { it.copy(format = format) }

    // endregion

    // region Frame and motion

    fun setAspectRatio(aspectRatio: AspectRatio) = updateConfig { it.copy(aspectRatio = aspectRatio) }

    fun setQuality(quality: VideoQuality) = updateConfig { it.copy(quality = quality) }

    fun setScaleMode(scaleMode: ScaleMode) = updateConfig { it.copy(scaleMode = scaleMode) }

    fun setBackgroundColor(color: Int) = updateConfig { it.copy(backgroundColor = color) }

    fun setMotion(motion: SlideMotion) = updateConfig { it.copy(motion = motion) }

    fun setFadeTransitions(enabled: Boolean) = updateConfig { it.copy(fadeTransitions = enabled) }

    // endregion

    // region Music

    fun setMusicSource(source: MusicSource) = updateAudio { it.copy(source = source) }

    fun setMusicVolume(volume: Float) = updateAudio { it.copy(volume = volume.coerceIn(0f, 1f)) }

    fun setMusicFadeOut(enabled: Boolean) = updateAudio { it.copy(fadeOut = enabled) }

    // endregion

    // region Export

    /** Renders the current slides with a snapshot of the current settings. */
    fun startExport() {
        val snapshot = _uiState.value
        if (snapshot.slides.isEmpty()) {
            sendMessage(UserMessage.NoPhotosToExport)
            return
        }
        if (exportJob?.isActive == true) return

        updateState { it.copy(exportState = ExportState.Rendering(ExportStage.PREPARING, 0f)) }
        exportJob = viewModelScope.launch {
            var completed = false
            try {
                exporter.export(snapshot.slides, snapshot.config).collect { event ->
                    when (event) {
                        is ExportEvent.Progress -> updateState {
                            it.copy(
                                exportState = ExportState.Rendering(
                                    stage = event.stage,
                                    progress = event.fraction.coerceIn(0f, 1f),
                                ),
                            )
                        }

                        is ExportEvent.Completed -> {
                            completed = true
                            updateState { it.copy(exportState = ExportState.Success(event.result)) }
                        }
                    }
                }
                if (!completed) {
                    failExport(EXPORT_ENDED_UNEXPECTEDLY)
                }
            } catch (cancelled: CancellationException) {
                updateState { it.copy(exportState = ExportState.Idle) }
                throw cancelled
            } catch (error: Throwable) {
                failExport(error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName)
            }
        }
    }

    /** Stops a running export. The exporter deletes any partial file. */
    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        updateState { it.copy(exportState = ExportState.Idle) }
    }

    /** Returns to the editor state after a finished or failed export. */
    fun resetExport() {
        if (exportJob?.isActive == true) return
        updateState { it.copy(exportState = ExportState.Idle) }
    }

    private fun failExport(reason: String) {
        updateState { it.copy(exportState = ExportState.Failed(reason)) }
        sendMessage(UserMessage.ExportFailed(reason))
    }

    // endregion

    // region State helpers

    private fun updateSlide(id: Long, transform: (SlideItem) -> SlideItem) {
        updateState { state ->
            state.copy(slides = state.slides.map { if (it.id == id) transform(it) else it })
        }
    }

    private fun updateConfig(transform: (VideoConfig) -> VideoConfig) {
        updateState { it.copy(config = transform(it.config)) }
    }

    private fun updateNumbering(transform: (NumberStyle) -> NumberStyle) {
        updateConfig { it.copy(numbering = transform(it.numbering)) }
    }

    private fun updateCaption(transform: (CaptionStyle) -> CaptionStyle) {
        updateConfig { it.copy(caption = transform(it.caption)) }
    }

    private fun updateAudio(transform: (AudioSettings) -> AudioSettings) {
        updateConfig { it.copy(audio = transform(it.audio)) }
    }

    private fun updateState(transform: (EditorUiState) -> EditorUiState) {
        val before = _uiState.value
        _uiState.update(transform)
        val after = _uiState.value
        if (before.slides !== after.slides ||
            before.config !== after.config ||
            before.globalDurationMs != after.globalDurationMs
        ) {
            persist(after)
        }
    }

    private fun sendMessage(message: UserMessage) {
        messageChannel.trySend(message)
    }

    // endregion

    // region Saved state

    private fun persist(state: EditorUiState) {
        val slides = state.slides
        savedStateHandle[KEY_SLIDE_IDS] = slides.map { it.id }.toLongArray()
        savedStateHandle[KEY_SLIDE_URIS] = ArrayList(slides.map { it.uri.toString() })
        savedStateHandle[KEY_SLIDE_DURATIONS] = slides.map { it.durationMs }.toLongArray()
        savedStateHandle[KEY_SLIDE_CAPTIONS] = ArrayList(slides.map { it.caption })
        savedStateHandle[KEY_GLOBAL_DURATION] = state.globalDurationMs

        val config = state.config
        savedStateHandle[KEY_ASPECT] = config.aspectRatio.name
        savedStateHandle[KEY_QUALITY] = config.quality.name
        savedStateHandle[KEY_SCALE] = config.scaleMode.name
        savedStateHandle[KEY_BACKGROUND] = config.backgroundColor
        savedStateHandle[KEY_MOTION] = config.motion.name
        savedStateHandle[KEY_FADE] = config.fadeTransitions

        val numbering = config.numbering
        savedStateHandle[KEY_NUM_ENABLED] = numbering.enabled
        savedStateHandle[KEY_NUM_SIZE] = numbering.sizeSp
        savedStateHandle[KEY_NUM_POSITION] = numbering.position.name
        savedStateHandle[KEY_NUM_COLOR] = numbering.textColor
        savedStateHandle[KEY_NUM_BADGE] = numbering.showBadge
        savedStateHandle[KEY_NUM_BADGE_COLOR] = numbering.badgeColor
        savedStateHandle[KEY_NUM_FORMAT] = numbering.format.name

        val caption = config.caption
        savedStateHandle[KEY_CAP_MODE] = caption.mode.name
        savedStateHandle[KEY_CAP_TEXT] = caption.globalText
        savedStateHandle[KEY_CAP_SIZE] = caption.sizeSp
        savedStateHandle[KEY_CAP_COLOR] = caption.textColor
        savedStateHandle[KEY_CAP_BACKDROP] = caption.showBackdrop
        savedStateHandle[KEY_CAP_OPACITY] = caption.backdropOpacity

        val audio = config.audio
        savedStateHandle[KEY_AUDIO_VOLUME] = audio.volume
        savedStateHandle[KEY_AUDIO_FADE] = audio.fadeOut
        when (val source = audio.source) {
            MusicSource.None -> {
                savedStateHandle[KEY_AUDIO_KIND] = AUDIO_NONE
                savedStateHandle[KEY_AUDIO_VALUE] = ""
                savedStateHandle[KEY_AUDIO_NAME] = ""
            }

            is MusicSource.Bundled -> {
                savedStateHandle[KEY_AUDIO_KIND] = AUDIO_BUNDLED
                savedStateHandle[KEY_AUDIO_VALUE] = source.track.name
                savedStateHandle[KEY_AUDIO_NAME] = source.track.title
            }

            is MusicSource.Custom -> {
                savedStateHandle[KEY_AUDIO_KIND] = AUDIO_CUSTOM
                savedStateHandle[KEY_AUDIO_VALUE] = source.uri.toString()
                savedStateHandle[KEY_AUDIO_NAME] = source.displayName
            }
        }
    }

    private fun restoreState(): EditorUiState {
        val defaults = VideoConfig()
        val handle = savedStateHandle

        val ids = handle.get<LongArray>(KEY_SLIDE_IDS)
        val uris = handle.get<ArrayList<String>>(KEY_SLIDE_URIS)
        val durations = handle.get<LongArray>(KEY_SLIDE_DURATIONS)
        val captions = handle.get<ArrayList<String>>(KEY_SLIDE_CAPTIONS)
        val slides = if (ids != null && uris != null && durations != null && captions != null &&
            ids.size == uris.size && ids.size == durations.size && ids.size == captions.size
        ) {
            ids.indices.map { i ->
                SlideItem(
                    id = ids[i],
                    uri = Uri.parse(uris[i]),
                    durationMs = Durations.snap(durations[i]),
                    caption = captions[i],
                )
            }
        } else {
            emptyList()
        }

        val numbering = NumberStyle(
            enabled = handle[KEY_NUM_ENABLED] ?: defaults.numbering.enabled,
            sizeSp = (handle.get<Float>(KEY_NUM_SIZE) ?: defaults.numbering.sizeSp)
                .coerceIn(NumberStyle.MIN_SIZE_SP, NumberStyle.MAX_SIZE_SP),
            position = enumOrDefault(handle[KEY_NUM_POSITION], defaults.numbering.position),
            textColor = handle[KEY_NUM_COLOR] ?: defaults.numbering.textColor,
            showBadge = handle[KEY_NUM_BADGE] ?: defaults.numbering.showBadge,
            badgeColor = handle[KEY_NUM_BADGE_COLOR] ?: defaults.numbering.badgeColor,
            format = enumOrDefault(handle[KEY_NUM_FORMAT], defaults.numbering.format),
        )

        val caption = CaptionStyle(
            mode = enumOrDefault(handle[KEY_CAP_MODE], defaults.caption.mode),
            globalText = handle[KEY_CAP_TEXT] ?: defaults.caption.globalText,
            sizeSp = (handle.get<Float>(KEY_CAP_SIZE) ?: defaults.caption.sizeSp)
                .coerceIn(CaptionStyle.MIN_SIZE_SP, CaptionStyle.MAX_SIZE_SP),
            textColor = handle[KEY_CAP_COLOR] ?: defaults.caption.textColor,
            showBackdrop = handle[KEY_CAP_BACKDROP] ?: defaults.caption.showBackdrop,
            backdropOpacity = (handle.get<Float>(KEY_CAP_OPACITY) ?: defaults.caption.backdropOpacity)
                .coerceIn(0f, 1f),
        )

        val audioValue = handle.get<String>(KEY_AUDIO_VALUE).orEmpty()
        val source: MusicSource = when (handle.get<String>(KEY_AUDIO_KIND)) {
            AUDIO_BUNDLED -> enumOrNull<BundledTrack>(audioValue)
                ?.let { MusicSource.Bundled(it) } ?: MusicSource.None

            AUDIO_CUSTOM -> if (audioValue.isNotEmpty()) {
                MusicSource.Custom(Uri.parse(audioValue), handle.get<String>(KEY_AUDIO_NAME).orEmpty())
            } else {
                MusicSource.None
            }

            else -> MusicSource.None
        }
        val audio = AudioSettings(
            source = source,
            volume = (handle.get<Float>(KEY_AUDIO_VOLUME) ?: defaults.audio.volume).coerceIn(0f, 1f),
            fadeOut = handle[KEY_AUDIO_FADE] ?: defaults.audio.fadeOut,
        )

        val config = VideoConfig(
            aspectRatio = enumOrDefault(handle[KEY_ASPECT], defaults.aspectRatio),
            quality = enumOrDefault(handle[KEY_QUALITY], defaults.quality),
            scaleMode = enumOrDefault(handle[KEY_SCALE], defaults.scaleMode),
            backgroundColor = handle[KEY_BACKGROUND] ?: defaults.backgroundColor,
            motion = enumOrDefault(handle[KEY_MOTION], defaults.motion),
            fadeTransitions = handle[KEY_FADE] ?: defaults.fadeTransitions,
            numbering = numbering,
            caption = caption,
            audio = audio,
        )

        return EditorUiState(
            slides = slides,
            config = config,
            globalDurationMs = Durations.snap(handle[KEY_GLOBAL_DURATION] ?: Durations.DEFAULT_SLIDE_MS),
        )
    }

    // endregion

    override fun onCleared() {
        exportJob?.cancel()
        messageChannel.close()
        super.onCleared()
    }

    companion object {
        /** Upper bound that keeps memory use and encode time reasonable on low-end phones. */
        const val MAX_SLIDES: Int = 200

        internal const val EXPORT_ENDED_UNEXPECTEDLY = "Export ended before the video was saved."

        private const val KEY_SLIDE_IDS = "slide_ids"
        private const val KEY_SLIDE_URIS = "slide_uris"
        private const val KEY_SLIDE_DURATIONS = "slide_durations"
        private const val KEY_SLIDE_CAPTIONS = "slide_captions"
        private const val KEY_GLOBAL_DURATION = "global_duration"
        private const val KEY_ASPECT = "aspect"
        private const val KEY_QUALITY = "quality"
        private const val KEY_SCALE = "scale"
        private const val KEY_BACKGROUND = "background"
        private const val KEY_MOTION = "motion"
        private const val KEY_FADE = "fade"
        private const val KEY_NUM_ENABLED = "num_enabled"
        private const val KEY_NUM_SIZE = "num_size"
        private const val KEY_NUM_POSITION = "num_position"
        private const val KEY_NUM_COLOR = "num_color"
        private const val KEY_NUM_BADGE = "num_badge"
        private const val KEY_NUM_BADGE_COLOR = "num_badge_color"
        private const val KEY_NUM_FORMAT = "num_format"
        private const val KEY_CAP_MODE = "cap_mode"
        private const val KEY_CAP_TEXT = "cap_text"
        private const val KEY_CAP_SIZE = "cap_size"
        private const val KEY_CAP_COLOR = "cap_color"
        private const val KEY_CAP_BACKDROP = "cap_backdrop"
        private const val KEY_CAP_OPACITY = "cap_opacity"
        private const val KEY_AUDIO_KIND = "audio_kind"
        private const val KEY_AUDIO_VALUE = "audio_value"
        private const val KEY_AUDIO_NAME = "audio_name"
        private const val KEY_AUDIO_VOLUME = "audio_volume"
        private const val KEY_AUDIO_FADE = "audio_fade"

        private const val AUDIO_NONE = "none"
        private const val AUDIO_BUNDLED = "bundled"
        private const val AUDIO_CUSTOM = "custom"

        private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
            name?.let { value -> enumValues<T>().firstOrNull { it.name == value } }

        private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
            enumOrNull<T>(name) ?: default

        /** Builds the ViewModel with the given rendering engine. */
        fun factory(exporter: VideoExporter): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ReelViewModel(
                    savedStateHandle = createSavedStateHandle(),
                    exporter = exporter,
                )
            }
        }
    }
}
