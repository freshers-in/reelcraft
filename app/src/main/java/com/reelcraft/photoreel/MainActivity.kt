package com.reelcraft.photoreel

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import com.reelcraft.photoreel.engine.ReelVideoExporter
import com.reelcraft.photoreel.ui.PhotoReelApp
import com.reelcraft.photoreel.ui.editor.ReelViewModel
import com.reelcraft.photoreel.ui.theme.PhotoReelTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ReelViewModel by viewModels {
        ReelViewModel.factory(ReelVideoExporter(applicationContext))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            handleSharedImages(intent)
        }
        setContent {
            PhotoReelTheme {
                PhotoReelApp(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSharedImages(intent)
    }

    /** Adds images shared from another app (e.g. Gallery > Share > PhotoReel Maker). */
    private fun handleSharedImages(intent: Intent?) {
        if (intent == null) return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
            )

            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()

            else -> emptyList()
        }
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return
        val fromClip = intent.clipData?.let { clip -> (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } }
        val all = (uris + fromClip.orEmpty()).distinct()
        if (all.isNotEmpty()) {
            viewModel.addPhotos(all)
            // Consume the intent so a configuration change does not add the photos twice.
            intent.action = Intent.ACTION_MAIN
        }
    }
}
