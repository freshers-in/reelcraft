package com.reelcraft.photoreel.ui.export

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Facebook
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.reelcraft.photoreel.data.model.CaptionMode
import com.reelcraft.photoreel.data.model.ExportResult
import com.reelcraft.photoreel.data.model.ExportState
import com.reelcraft.photoreel.domain.Durations
import com.reelcraft.photoreel.engine.VideoStorage
import com.reelcraft.photoreel.share.ShareTarget
import com.reelcraft.photoreel.share.ShareTargets
import com.reelcraft.photoreel.ui.editor.EditorUiState
import com.reelcraft.photoreel.ui.editor.ReelViewModel
import com.reelcraft.photoreel.ui.theme.ShareBrandColors
import kotlin.math.roundToInt

/**
 * Shows render progress, then the finished video in an inline player with share buttons for
 * Instagram, YouTube, Facebook and the system share sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewAndExportScreen(
    viewModel: ReelViewModel,
    snackbarHostState: SnackbarHostState,
    onBackToEditor: () -> Unit,
    onStartNewReel: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmCancel by remember { mutableStateOf(false) }
    val exportState = state.exportState

    val leave = {
        if (exportState is ExportState.Rendering) {
            confirmCancel = true
        } else {
            viewModel.resetExport()
            onBackToEditor()
        }
    }
    BackHandler(onBack = leave)

    // Keep the display on while encoding so the phone does not sleep mid-export.
    val view = LocalView.current
    val rendering = exportState is ExportState.Rendering
    DisposableEffect(rendering) {
        view.keepScreenOn = rendering
        onDispose { view.keepScreenOn = false }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (exportState) {
                            is ExportState.Rendering -> "Creating video"
                            is ExportState.Success -> "Your video is ready"
                            is ExportState.Failed -> "Export failed"
                            ExportState.Idle -> "Preview & export"
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to editor")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (exportState) {
                ExportState.Idle -> IdleContent(state, onCreate = viewModel::startExport)
                is ExportState.Rendering -> RenderingContent(
                    stageLabel = exportState.stage.label,
                    progress = exportState.progress,
                    totalDurationMs = state.totalDurationMs,
                    onCancel = { confirmCancel = true },
                )

                is ExportState.Success -> SuccessContent(
                    result = exportState.result,
                    aspectRatio = state.config.aspectRatio.ratio,
                    shareCaption = state.config.caption.takeIf { it.mode == CaptionMode.GLOBAL }?.globalText.orEmpty(),
                    onEditAgain = {
                        viewModel.resetExport()
                        onBackToEditor()
                    },
                    onNewReel = onStartNewReel,
                )

                is ExportState.Failed -> FailedContent(
                    message = exportState.message,
                    onRetry = viewModel::startExport,
                    onBack = {
                        viewModel.resetExport()
                        onBackToEditor()
                    },
                )
            }
        }
    }

    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text("Stop creating the video?") },
            text = { Text("The partly made video will be discarded.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmCancel = false
                    viewModel.cancelExport()
                    onBackToEditor()
                }) { Text("Stop") }
            },
            dismissButton = {
                TextButton(onClick = { confirmCancel = false }) { Text("Keep going") }
            },
        )
    }
}

@Composable
private fun IdleContent(state: EditorUiState, onCreate: () -> Unit) {
    val config = state.config
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Summary", style = MaterialTheme.typography.titleMedium)
            SummaryLine("Photos", state.slides.size.toString())
            SummaryLine("Length", Durations.formatClock(state.totalDurationMs))
            SummaryLine("Format", "${config.aspectRatio.label} · ${config.resolution} · ${config.quality.label}")
            SummaryLine("Numbers", if (config.numbering.enabled) config.numbering.position.label else "Off")
            SummaryLine("Bottom text", config.caption.mode.label)
            SummaryLine("Music", if (config.audio.hasMusic) "${(config.audio.volume * 100).roundToInt()}% volume" else "None")
        }
    }
    Button(
        onClick = onCreate,
        enabled = state.canExport,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Icon(Icons.Filled.Movie, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text("Create video")
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RenderingContent(stageLabel: String, progress: Float, totalDurationMs: Long, onCancel: () -> Unit) {
    val percent = (progress * 100).roundToInt().coerceIn(0, 100)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            Icons.Filled.Movie,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text("$percent%", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp),
        )
        Text(stageLabel, style = MaterialTheme.typography.titleMedium)
        Text(
            "Making a ${Durations.formatClock(totalDurationMs)} video on your phone. " +
                "Keep the app open until it finishes.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = onCancel) { Text("Cancel") }
    }
}

@Composable
private fun SuccessContent(
    result: ExportResult,
    aspectRatio: Float,
    shareCaption: String,
    onEditAgain: () -> Unit,
    onNewReel: () -> Unit,
) {
    val context = LocalContext.current

    VideoPlayer(videoUri = result.shareUri, aspectRatio = aspectRatio, modifier = Modifier.fillMaxWidth())

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text("Saved to Movies/${VideoStorage.FOLDER_NAME}", fontWeight = FontWeight.SemiBold)
                Text(
                    "${result.displayName} · ${Durations.formatClock(result.durationMs)} · " +
                        "${result.resolution} · ${Formatter.formatShortFileSize(context, result.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    Text("Share", style = MaterialTheme.typography.titleMedium)
    ShareButton(
        label = "Share to Instagram",
        icon = Icons.Filled.CameraAlt,
        color = ShareBrandColors.Instagram,
        onClick = { ShareTargets.share(context, result.shareUri, ShareTarget.INSTAGRAM, shareCaption) },
    )
    ShareButton(
        label = "Share to YouTube",
        icon = Icons.Filled.SmartDisplay,
        color = ShareBrandColors.YouTube,
        onClick = { ShareTargets.share(context, result.shareUri, ShareTarget.YOUTUBE, shareCaption) },
    )
    ShareButton(
        label = "Share to Facebook",
        icon = Icons.Filled.Facebook,
        color = ShareBrandColors.Facebook,
        onClick = { ShareTargets.share(context, result.shareUri, ShareTarget.FACEBOOK, shareCaption) },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { ShareTargets.share(context, result.shareUri, ShareTarget.MORE, shareCaption) },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Filled.Share, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("More / Save")
        }
        OutlinedButton(
            onClick = { ShareTargets.openInPlayer(context, result.shareUri) },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Open")
        }
    }

    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = onEditAgain, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Edit, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Edit again")
        }
        TextButton(onClick = onNewReel, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("New reel")
        }
    }
}

@Composable
private fun ShareButton(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.size(12.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun FailedContent(message: String, onRetry: () -> Unit, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            Icons.Filled.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.error,
        )
        Text("The video could not be created", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRetry) {
            Icon(Icons.Filled.Refresh, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Try again")
        }
        TextButton(onClick = onBack) { Text("Back to editor") }
    }
}
