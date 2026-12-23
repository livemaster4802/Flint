package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.TouchLayout
import com.example.ui.theme.ControlBg
import com.example.ui.theme.ControlBorder
import com.example.ui.theme.NesHudWhite
import com.example.ui.theme.NesLuigiGreen
import com.example.ui.theme.NesQuestionGold
import kotlin.math.roundToInt

@Composable
fun TouchLayoutEditor(
    initialLayout: TouchLayout,
    onSave: (TouchLayout) -> Unit,
    onCancel: () -> Unit
) {
    var draft by remember(initialLayout) { mutableStateOf(initialLayout) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x88101014))
    ) {
        // Top toolbar: scale + opacity + reset/save
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(12.dp)
                .background(Color(0xDC16161B), RoundedCornerShape(16.dp))
                .border(1.5.dp, Color(0x55FFFFFF), RoundedCornerShape(16.dp))
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Text("DRAG D-PAD OR BUTTONS TO REPOSITION", style = MaterialTheme.typography.labelSmall, color = NesQuestionGold)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("SIZE", style = MaterialTheme.typography.labelSmall, color = NesHudWhite)
                    Slider(
                        value = draft.scale,
                        onValueChange = { draft = draft.copy(scale = it) },
                        valueRange = 0.7f..1.45f,
                        modifier = Modifier.width(120.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ALPHA", style = MaterialTheme.typography.labelSmall, color = NesHudWhite)
                    Slider(
                        value = draft.opacity,
                        onValueChange = { draft = draft.copy(opacity = it) },
                        valueRange = 0.25f..1.0f,
                        modifier = Modifier.width(120.dp)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { draft = TouchLayout() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("RESET", style = MaterialTheme.typography.labelSmall, color = NesHudWhite)
                }
                OutlinedButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("CANCEL", style = MaterialTheme.typography.labelSmall, color = NesHudWhite)
                }
                Button(
                    onClick = { onSave(draft) },
                    colors = ButtonDefaults.buttonColors(containerColor = NesLuigiGreen),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("SAVE", style = MaterialTheme.typography.labelSmall, color = NesHudWhite)
                }
            }
        }

        // Draggable D-Pad & A/B buttons preview bounded to actual available screen dimensions
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .alpha(draft.opacity)
        ) {
            val maxDragX = (constraints.maxWidth * 0.45f).coerceAtLeast(120f)
            val maxDragY = (constraints.maxHeight * 0.55f).coerceAtLeast(100f)

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset { IntOffset(draft.dpadOffsetX.roundToInt(), draft.dpadOffsetY.roundToInt()) }
                    .scale(draft.scale)
                    .border(2.dp, NesQuestionGold, RoundedCornerShape(16.dp))
                    .padding(4.dp)
                    .pointerInput(maxDragX, maxDragY) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            draft = draft.copy(
                                dpadOffsetX = (draft.dpadOffsetX + dragAmount.x).coerceIn(-30f, maxDragX),
                                dpadOffsetY = (draft.dpadOffsetY + dragAmount.y).coerceIn(-maxDragY, 30f)
                            )
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(ControlBg).border(2.dp, ControlBorder, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = NesHudWhite, modifier = Modifier.size(38.dp))
                }
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(ControlBg).border(1.5.dp, ControlBorder, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.KeyboardArrowDown, null, tint = NesHudWhite, modifier = Modifier.size(34.dp))
                }
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(ControlBg).border(2.dp, ControlBorder, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = NesHudWhite, modifier = Modifier.size(38.dp))
                }
            }

            // Draggable A/B buttons preview
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset { IntOffset(draft.buttonsOffsetX.roundToInt(), draft.buttonsOffsetY.roundToInt()) }
                    .scale(draft.scale)
                    .border(2.dp, NesQuestionGold, RoundedCornerShape(44.dp))
                    .padding(6.dp)
                    .pointerInput(maxDragX, maxDragY) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            draft = draft.copy(
                                buttonsOffsetX = (draft.buttonsOffsetX + dragAmount.x).coerceIn(-maxDragX, 30f),
                                buttonsOffsetY = (draft.buttonsOffsetY + dragAmount.y).coerceIn(-maxDragY, 30f)
                            )
                        }
                    },
                verticalAlignment = Alignment.Bottom
            ) {
                Box(Modifier.padding(bottom = 8.dp).size(64.dp).clip(CircleShape).background(ControlBg).border(2.dp, ControlBorder, CircleShape), contentAlignment = Alignment.Center) {
                    Text("B", style = MaterialTheme.typography.titleLarge.copy(fontSize = 16.sp), color = NesHudWhite)
                }
                Spacer(Modifier.width(16.dp))
                Box(Modifier.size(76.dp).clip(CircleShape).background(ControlBg).border(2.5.dp, ControlBorder, CircleShape), contentAlignment = Alignment.Center) {
                    Text("A", style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp), color = NesHudWhite)
                }
            }
        }
    }
}
