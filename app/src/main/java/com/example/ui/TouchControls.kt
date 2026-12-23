package com.example.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.PlayerForm
import com.example.game.TouchLayout
import com.example.ui.theme.ControlActive
import com.example.ui.theme.ControlBg
import com.example.ui.theme.ControlBorder
import com.example.ui.theme.JumpButtonColor
import com.example.ui.theme.NesHudWhite
import com.example.ui.theme.RunButtonColor
import kotlin.math.roundToInt

@Composable
fun TouchControls(
    form: PlayerForm,
    layout: TouchLayout,
    hapticsEnabled: Boolean,
    onLeftChanged: (Boolean) -> Unit,
    onRightChanged: (Boolean) -> Unit,
    onDownChanged: (Boolean) -> Unit,
    onJumpDown: () -> Unit,
    onJumpUp: () -> Unit,
    onRunDown: () -> Unit,
    onRunUp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var leftActive by remember { mutableStateOf(false) }
    var rightActive by remember { mutableStateOf(false) }
    var downActive by remember { mutableStateOf(false) }
    var jumpActive by remember { mutableStateOf(false) }
    var runActive by remember { mutableStateOf(false) }

    val jumpScale by animateFloatAsState(if (jumpActive) 0.90f else 1f, label = "jumpScale")
    val runScale by animateFloatAsState(if (runActive) 0.90f else 1f, label = "runScale")

    val cdLeft = stringResource(R.string.cd_move_left)
    val cdRight = stringResource(R.string.cd_move_right)
    val cdDown = stringResource(R.string.cd_crouch)
    val cdJump = stringResource(R.string.cd_jump)
    val cdRun = stringResource(R.string.cd_run_fire)

    DisposableEffect(Unit) {
        onDispose {
            onLeftChanged(false)
            onRightChanged(false)
            onDownChanged(false)
            onJumpUp()
            onRunUp()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .alpha(layout.opacity)
    ) {
        // Left: ultra-responsive sliding D-pad with custom offset & scale
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset { IntOffset(layout.dpadOffsetX.roundToInt(), layout.dpadOffsetY.roundToInt()) }
                .scale(layout.scale)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            var l = false
                            var r = false
                            var d = false
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            event.changes.forEach { change ->
                                if (change.pressed) {
                                    val nx = (change.position.x / w).coerceIn(0f, 1f)
                                    val ny = (change.position.y / h).coerceIn(0f, 1f)
                                    // Exact button geometry: 64dp (0..0.34) | 56dp (0.34..0.66) | 64dp (0.66..1.0)
                                    when {
                                        nx < 0.34f -> l = true
                                        nx > 0.66f -> r = true
                                        else -> d = true
                                    }
                                    if (ny > 0.74f && nx in 0.28f..0.72f) d = true
                                    change.consume()
                                }
                            }
                            if (l != leftActive) { leftActive = l; onLeftChanged(l) }
                            if (r != rightActive) { rightActive = r; onRightChanged(r) }
                            if (d != downActive) { downActive = d; onDownChanged(d) }
                        }
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (leftActive) ControlActive else ControlBg)
                    .border(2.dp, ControlBorder, RoundedCornerShape(14.dp))
                    .testTag("control_left")
                    .semantics { contentDescription = cdLeft },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = NesHudWhite, modifier = Modifier.size(38.dp))
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (downActive) ControlActive else ControlBg)
                    .border(1.5.dp, ControlBorder.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                    .testTag("control_down")
                    .semantics { contentDescription = cdDown },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = NesHudWhite, modifier = Modifier.size(34.dp))
            }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (rightActive) ControlActive else ControlBg)
                    .border(2.dp, ControlBorder, RoundedCornerShape(14.dp))
                    .testTag("control_right")
                    .semantics { contentDescription = cdRight },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = NesHudWhite, modifier = Modifier.size(38.dp))
            }
        }

        // Right: B (Run / Fire) and A (Jump) with independent multi-touch & spring press feedback
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset { IntOffset(layout.buttonsOffsetX.roundToInt(), layout.buttonsOffsetY.roundToInt()) }
                .scale(layout.scale),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .scale(runScale)
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(if (runActive) RunButtonColor else ControlBg)
                    .border(2.dp, ControlBorder, CircleShape)
                    .testTag("control_run_fire")
                    .semantics { contentDescription = cdRun }
                    .pointerInput(hapticsEnabled) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.any { it.pressed }
                                event.changes.forEach { if (it.pressed) it.consume() }
                                if (pressed && !runActive) {
                                    runActive = true
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRunDown()
                                } else if (!pressed && runActive) {
                                    runActive = false
                                    onRunUp()
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (form == PlayerForm.FIRE) "FIRE" else "B",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = if (form == PlayerForm.FIRE) 9.sp else 16.sp),
                    color = NesHudWhite
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Box(
                modifier = Modifier
                    .scale(jumpScale)
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(if (jumpActive) JumpButtonColor else ControlBg)
                    .border(2.5.dp, ControlBorder, CircleShape)
                    .testTag("control_jump")
                    .semantics { contentDescription = cdJump }
                    .pointerInput(hapticsEnabled) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.any { it.pressed }
                                event.changes.forEach { if (it.pressed) it.consume() }
                                if (pressed && !jumpActive) {
                                    jumpActive = true
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onJumpDown()
                                } else if (!pressed && jumpActive) {
                                    jumpActive = false
                                    onJumpUp()
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "A",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp),
                    color = NesHudWhite
                )
            }
        }
    }
}
