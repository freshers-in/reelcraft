package com.reelcraft.photoreel.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.reelcraft.photoreel.domain.Durations
import com.reelcraft.photoreel.engine.PreviewRenderer
import com.reelcraft.photoreel.ui.editor.EditorScreen
import com.reelcraft.photoreel.ui.editor.ReelViewModel
import com.reelcraft.photoreel.ui.editor.UserMessage
import com.reelcraft.photoreel.ui.export.PreviewAndExportScreen

private object Routes {
    const val EDITOR = "editor"
    const val EXPORT = "export"
}

/** Root composable: editor and export screens sharing one [ReelViewModel]. */
@Composable
fun PhotoReelApp(viewModel: ReelViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val previewRenderer = remember { PreviewRenderer(context) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = message.toText()
            if (message is UserMessage.SlideRemoved) {
                val result = snackbarHostState.showSnackbar(
                    message = text,
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove() else viewModel.dismissUndo()
            } else {
                snackbarHostState.showSnackbar(text, duration = SnackbarDuration.Short)
            }
        }
    }

    NavHost(navController = navController, startDestination = Routes.EDITOR) {
        composable(Routes.EDITOR) {
            EditorScreen(
                viewModel = viewModel,
                previewRenderer = previewRenderer,
                snackbarHostState = snackbarHostState,
                onCreateVideo = {
                    viewModel.startExport()
                    navController.navigate(Routes.EXPORT) { launchSingleTop = true }
                },
            )
        }
        composable(Routes.EXPORT) {
            PreviewAndExportScreen(
                viewModel = viewModel,
                snackbarHostState = snackbarHostState,
                onBackToEditor = { navController.popBackStack(Routes.EDITOR, inclusive = false) },
                onStartNewReel = {
                    viewModel.resetExport()
                    viewModel.clearSlides()
                    navController.popBackStack(Routes.EDITOR, inclusive = false)
                },
            )
        }
    }
}

private fun UserMessage.toText(): String = when (this) {
    is UserMessage.PhotosAdded ->
        if (added == 1) "Added 1 photo" else "Added $added photos"
    is UserMessage.PhotoLimitReached -> "You can add up to $max photos"
    UserMessage.SlideRemoved -> "Photo removed"
    is UserMessage.DurationAppliedToAll ->
        "All $slideCount photos now last ${Durations.formatSeconds(durationMs)}"
    UserMessage.NoPhotosToExport -> "Add at least one photo first"
    is UserMessage.ExportFailed -> "Export failed: $reason"
}
