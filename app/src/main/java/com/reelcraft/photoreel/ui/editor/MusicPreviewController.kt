package com.reelcraft.photoreel.ui.editor

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/** Plays a short preview of a music choice inside the editor. */
class MusicPreviewController(context: Context) {

    private val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build().apply {
        repeatMode = Player.REPEAT_MODE_ONE
    }

    /** Key of the track that is currently playing, or null. */
    var playingKey: String? by mutableStateOf(null)
        private set

    fun toggle(key: String, uri: Uri, volume: Float) {
        if (playingKey == key) {
            stop()
            return
        }
        player.setMediaItem(MediaItem.fromUri(uri))
        player.volume = volume.coerceIn(0f, 1f)
        player.prepare()
        player.play()
        playingKey = key
    }

    fun setVolume(volume: Float) {
        player.volume = volume.coerceIn(0f, 1f)
    }

    fun stop() {
        player.stop()
        player.clearMediaItems()
        playingKey = null
    }

    fun release() {
        player.release()
        playingKey = null
    }
}

/** Human-readable file name of a picked audio file. */
fun queryDisplayName(context: Context, uri: Uri): String {
    val fromProvider = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
        }
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
    return fromProvider?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Selected audio"
}
