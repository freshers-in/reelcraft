package com.reelcraft.photoreel.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reelcraft.photoreel.data.model.SlideItem
import com.reelcraft.photoreel.data.model.VideoConfig
import com.reelcraft.photoreel.engine.PreviewRenderer
import kotlinx.coroutines.delay

/**
 * Live preview of one slide exactly as it will appear in the video: framing, number badge and
 * caption are drawn by the same code as the export.
 */
@Composable
fun FramePreview(
    renderer: PreviewRenderer,
    slide: SlideItem,
    index: Int,
    total: Int,
    config: VideoConfig,
    modifier: Modifier = Modifier,
    maxPreviewHeight: Dp = 420.dp,
) {
    val ratio = config.aspectRatio.ratio
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            modifier = Modifier
                .heightIn(max = maxPreviewHeight)
                .aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val density = LocalDensity.current
            val shortSidePx = with(density) { minOf(maxWidth, maxHeight).roundToPx() }
            val frame by produceState<PreviewFrame>(PreviewFrame.Loading, slide, index, total, config, shortSidePx) {
                // Small debounce so dragging a slider does not queue dozens of renders.
                delay(40)
                value = renderer.render(slide, index, total, config, shortSidePx)
                    ?.let { PreviewFrame.Ready(it) }
                    ?: PreviewFrame.Unavailable
            }
            when (val current = frame) {
                is PreviewFrame.Ready -> Image(
                    bitmap = current.bitmap.asImageBitmap(),
                    contentDescription = "Preview of photo ${index + 1}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )

                PreviewFrame.Loading -> CircularProgressIndicator(color = Color.White)

                PreviewFrame.Unavailable -> Text(
                    "This photo can't be opened",
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private sealed interface PreviewFrame {
    data object Loading : PreviewFrame

    data object Unavailable : PreviewFrame

    class Ready(val bitmap: Bitmap) : PreviewFrame
}
