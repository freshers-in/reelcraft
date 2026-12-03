package com.reelcraft.photoreel.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.reelcraft.photoreel.data.model.CaptionStyle
import com.reelcraft.photoreel.data.model.SlideItem
import com.reelcraft.photoreel.ui.components.DurationStepper

/** Callbacks for one photo row. */
class SlideRowActions(
    val onSelect: (Long) -> Unit,
    val onIncrease: (Long) -> Unit,
    val onDecrease: (Long) -> Unit,
    val onMoveUp: (Long) -> Unit,
    val onMoveDown: (Long) -> Unit,
    val onDuplicate: (Long) -> Unit,
    val onRemove: (Long) -> Unit,
    val onCaptionChange: (Long, String) -> Unit,
)

/**
 * One photo in the list: drag handle, thumbnail with its slide number, duration stepper,
 * optional caption field and move / duplicate / remove buttons.
 *
 * Dragging the handle calls [onDragMove] with -1 or +1 each time the row passes half of its
 * own height, so the list reorders live while the finger moves.
 */
@Composable
fun SlideListItem(
    slide: SlideItem,
    position: Int,
    total: Int,
    isSelected: Boolean,
    showCaptionField: Boolean,
    actions: SlideRowActions,
    dragOffsetY: Float,
    isDragging: Boolean,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayerTranslation(if (isDragging) dragOffsetY else 0f),
        colors = CardDefaults.cardColors(
            containerColor = if (isDragging) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDragging) 8.dp else 1.dp),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .pointerInput(slide.id) {
                            detectDragGestures(
                                onDragStart = { currentOnDragStart() },
                                onDragEnd = { currentOnDragEnd() },
                                onDragCancel = { currentOnDragEnd() },
                                onDrag = { change, amount ->
                                    change.consume()
                                    currentOnDrag(amount.y)
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.DragHandle, contentDescription = "Drag to reorder photo $position")
                }

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black)
                        .clickable { actions.onSelect(slide.id) },
                ) {
                    AsyncImage(
                        model = slide.uri,
                        contentDescription = "Photo $position",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    Text(
                        text = position.toString(),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .background(Color(0x99000000), RoundedCornerShape(50))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "Photo $position of $total",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    DurationStepper(
                        durationMs = slide.durationMs,
                        onDecrease = { actions.onDecrease(slide.id) },
                        onIncrease = { actions.onIncrease(slide.id) },
                    )
                }

                Column {
                    IconButton(onClick = { actions.onMoveUp(slide.id) }, enabled = position > 1) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move photo $position up")
                    }
                    IconButton(onClick = { actions.onMoveDown(slide.id) }, enabled = position < total) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move photo $position down")
                    }
                }
            }

            if (showCaptionField) {
                var caption by remember(slide.id) { mutableStateOf(slide.caption) }
                OutlinedTextField(
                    value = caption,
                    onValueChange = {
                        val limited = it.take(CaptionStyle.MAX_LENGTH)
                        caption = limited
                        actions.onCaptionChange(slide.id, limited)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    label = { Text("Caption for photo $position") },
                    placeholder = { Text("Uses the global caption when empty") },
                    singleLine = false,
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                IconButton(onClick = { actions.onDuplicate(slide.id) }) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate photo $position")
                }
                IconButton(onClick = { actions.onRemove(slide.id) }) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Remove photo $position",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private fun Modifier.graphicsLayerTranslation(offsetY: Float): Modifier =
    this.graphicsLayer { translationY = offsetY }
