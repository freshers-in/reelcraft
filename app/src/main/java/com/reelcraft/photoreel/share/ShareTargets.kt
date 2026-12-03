package com.reelcraft.photoreel.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Apps that get a dedicated share button. */
enum class ShareTarget(val label: String, val packageName: String?) {
    INSTAGRAM(label = "Instagram", packageName = "com.instagram.android"),
    YOUTUBE(label = "YouTube", packageName = "com.google.android.youtube"),
    FACEBOOK(label = "Facebook", packageName = "com.facebook.katana"),

    /** The standard Android share sheet. */
    MORE(label = "More", packageName = null),
}

/**
 * Sends a video to a specific app with ACTION_SEND (video/mp4). If the app is not installed or
 * refuses the intent, the system share sheet opens instead, so sharing never dead-ends.
 */
object ShareTargets {

    private const val MIME_MP4 = "video/mp4"

    fun isInstalled(context: Context, target: ShareTarget): Boolean {
        val pkg = target.packageName ?: return true
        return context.packageManager.getLaunchIntentForPackage(pkg) != null
    }

    /** Returns true when the targeted app opened, false when the share sheet was used instead. */
    fun share(context: Context, videoUri: Uri, target: ShareTarget, caption: String = ""): Boolean {
        val send = buildSendIntent(videoUri, caption)
        val pkg = target.packageName
        if (pkg != null && isInstalled(context, target)) {
            val direct = Intent(send).setPackage(pkg)
            try {
                context.startActivity(direct)
                return true
            } catch (_: ActivityNotFoundException) {
                // Fall through to the chooser below.
            } catch (_: SecurityException) {
                // Some builds of these apps do not export their share activity; use the chooser.
            }
        }
        openChooser(context, send, if (pkg == null) "Share video" else "Share to ${target.label}")
        return false
    }

    /** Opens the video in the user's preferred video player or gallery app. */
    fun openInPlayer(context: Context, videoUri: Uri) {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(videoUri, MIME_MP4)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(view)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app found to play videos", Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildSendIntent(videoUri: Uri, caption: String): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = MIME_MP4
            putExtra(Intent.EXTRA_STREAM, videoUri)
            if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
            // ClipData makes the read grant reach the receiving app on every Android version.
            clipData = ClipData.newRawUri("video", videoUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    private fun openChooser(context: Context, send: Intent, title: String) {
        val chooser = Intent.createChooser(send, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app available to share videos", Toast.LENGTH_SHORT).show()
        }
    }
}
