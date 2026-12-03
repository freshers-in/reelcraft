package com.reelcraft.photoreel.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Where rendered videos live: a private working copy for sharing, and the public Movies copy. */
class VideoStorage(private val context: Context) {

    private val appContext = context.applicationContext

    /** Folder for in-progress renders (FileProvider path "exports"). */
    val exportsDir: File get() = File(appContext.cacheDir, "exports").apply { mkdirs() }

    /** Finished videos kept for sharing and the in-app player (FileProvider path "videos"). */
    val videosDir: File get() = File(appContext.filesDir, "videos").apply { mkdirs() }

    /** Scratch folder for prepared frames of one render. */
    fun newWorkDir(): File = File(appContext.cacheDir, "render/${System.currentTimeMillis()}").apply { mkdirs() }

    fun newDisplayName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "PhotoReel_$stamp.mp4"
    }

    /** content:// URI for [file] that other apps can read through the FileProvider. */
    fun shareUriFor(file: File): Uri = FileProvider.getUriForFile(appContext, authority, file)

    val authority: String get() = "${appContext.packageName}.fileprovider"

    /**
     * Copies [source] into the public Movies/PhotoReelMaker folder and returns its MediaStore URI.
     * On Android 9 and lower this needs WRITE_EXTERNAL_STORAGE, which the UI requests first.
     */
    @Throws(IOException::class)
    suspend fun publishToMovies(source: File, displayName: String): Uri =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            publishScoped(source, displayName)
        } else {
            publishLegacy(source, displayName)
        }

    private fun publishScoped(source: File, displayName: String): Uri {
        val resolver = appContext.contentResolver
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, MIME_TYPE)
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$FOLDER_NAME")
            put(MediaStore.Video.Media.DATE_TAKEN, System.currentTimeMillis())
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore refused the new video")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: throw IOException("Cannot write to MediaStore")
            val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return uri
        } catch (error: IOException) {
            resolver.delete(uri, null, null)
            throw error
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun publishLegacy(source: File, displayName: String): Uri {
        val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val folder = File(moviesDir, FOLDER_NAME)
        if (!folder.exists() && !folder.mkdirs()) throw IOException("Cannot create ${folder.absolutePath}")
        val target = File(folder, displayName)
        source.copyTo(target, overwrite = true)
        return suspendCancellableCoroutine { continuation ->
            MediaScannerConnection.scanFile(appContext, arrayOf(target.absolutePath), arrayOf(MIME_TYPE)) { _, uri ->
                if (continuation.isActive) continuation.resume(uri ?: Uri.fromFile(target))
            }
        }
    }

    /** Keeps only the newest [keep] private copies so storage does not grow without limit. */
    fun pruneOldVideos(keep: Int = MAX_KEPT_VIDEOS) {
        videosDir.listFiles { file -> file.isFile && file.extension == "mp4" }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(keep)
            ?.forEach { it.delete() }
    }

    /** Deletes leftover scratch files from earlier renders. */
    fun clearScratch() {
        File(appContext.cacheDir, "render").deleteRecursively()
        exportsDir.listFiles()?.forEach { it.delete() }
    }

    companion object {
        const val FOLDER_NAME = "PhotoReelMaker"
        const val MIME_TYPE = "video/mp4"
        private const val MAX_KEPT_VIDEOS = 5
    }
}
