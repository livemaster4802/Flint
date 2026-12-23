package com.example.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Castle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.HudSnapshot
import com.example.game.SpriteBank
import com.example.ui.theme.NesCoinYellow
import com.example.ui.theme.NesHudWhite
import com.example.ui.theme.NesLuigiGreen
import com.example.ui.theme.NesMarioRed
import com.example.ui.theme.NesQuestionGold
import kotlin.math.roundToInt
import kotlin.math.sin

private data class MapNode(val idx: Int, val label: String, val name: String, val nx: Float, val ny: Float)

private val WORLD1_NODES = listOf(
    MapNode(0, "1-1", "GRASS PLAINS", 0.16f, 0.62f),
    MapNode(1, "1-2", "UNDERGROUND", 0.39f, 0.38f),
    MapNode(2, "1-3", "SKY BRIDGES", 0.63f, 0.56f),
    MapNode(3, "1-4", "BOWSER CASTLE", 0.85f, 0.34f)
)

/**
 * Interactive, animated World 1 Overworld Map transition screen between stages!
 * Features lush rolling hills, swaying trees, sparkling lake, drifting clouds,
 * glowing castle tower, winding dotted path, cleared victory flags, and walking Mario/Luigi.
 */
@Composable
fun OverworldMapScreen(
    hud: HudSnapshot,
    sprites: SpriteBank,
    onSelectStage: (Int) -> Unit
) {
    val inf = rememberInfiniteTransition(label = "ow_map")
    val cloudShift by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart),
        label = "cloud_drift"
    )
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "node_pulse"
    )
    val walkFrame by inf.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(340, easing = LinearEasing), RepeatMode.Restart),
        label = "map_walk"
    )

    val fromNode = WORLD1_NODES[hud.overworldFromStage.coerceIn(0, 3)]
    val toNode = WORLD1_NODES[hud.overworldToStage.coerceIn(0, 3)]
    val prog = hud.overworldProgress.coerceIn(0f, 1f)
    // Smooth eased travel interpolation along quadratic arc between stages
    val eased = prog * prog * (3f - 2f * prog)
    val midNx = (fromNode.nx + toNode.nx) * 0.5f
    val midNy = minOf(fromNode.ny, toNode.ny) - 0.12f
    val curNx = (1f - eased) * (1f - eased) * fromNode.nx + 2f * (1f - eased) * eased * midNx + eased * eased * toNode.nx
    val curNy = (1f - eased) * (1f - eased) * fromNode.ny + 2f * (1f - eased) * eased * midNy + eased * eased * toNode.ny

    val walking = prog < 0.99f && fromNode.idx != toNode.idx
    val spriteName = if (walking) {
        "${hud.character.prefix}_small_walk${(walkFrame.toInt() % 3) + 1}"
    } else {
        "${hud.character.prefix}_small_idle"
    }
    val walkBob = if (walking) -kotlin.math.abs(sin(walkFrame * 3.1415f)) * 5f else -pulse * 3f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color(0xFF4288F5),
                    0.42f to Color(0xFF68B6FF),
                    1.0f to Color(0xFF3E9C48)
                )
            )
    ) {
        val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // Scenic animated world canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Soft sky clouds drifting across
            for (i in 0 until 5) {
                val cx = ((i * 0.24f + cloudShift) % 1.2f - 0.1f) * w
                val cy = h * (0.10f + (i % 3) * 0.06f)
                drawRoundRect(
                    Color.White.copy(alpha = 0.72f),
                    Offset(cx, cy),
                    Size(74f + (i % 2) * 28f, 24f),
                    CornerRadius(16f, 16f)
                )
                drawCircle(Color.White.copy(alpha = 0.72f), radius = 18f, center = Offset(cx + 26f, cy + 2f))
                drawCircle(Color.White.copy(alpha = 0.72f), radius = 14f, center = Offset(cx + 50f, cy + 5f))
            }

            // Lush green rolling island terrain
            val island = Path().apply {
                moveTo(0f, h * 0.38f)
                quadraticTo(w * 0.22f, h * 0.22f, w * 0.45f, h * 0.30f)
                quadraticTo(w * 0.68f, h * 0.20f, w, h * 0.26f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                island,
                Brush.verticalGradient(listOf(Color(0xFF42C448), Color(0xFF1F7A30)))
            )

            // Dark lava moat around Bowser Castle (1-4)
            val moatCenter = Offset(w * 0.85f, h * 0.38f)
            drawOval(
                Brush.radialGradient(listOf(Color(0xFFFF7A18), Color(0xFFB81E00), Color(0xFF3A0C00))),
                topLeft = Offset(moatCenter.x - 86f, moatCenter.y - 34f),
                size = Size(172f, 76f)
            )
            // Sparkling lake in center
            drawOval(
                Brush.radialGradient(listOf(Color(0xFF56D8FF), Color(0xFF1882DC))),
                topLeft = Offset(w * 0.24f, h * 0.56f),
                size = Size(168f, 64f)
            )
            // Animated water sparkles
            for (s in 0 until 3) {
                val sx = w * (0.28f + s * 0.035f) + sin(pulse * 3.14f + s) * 8f
                val sy = h * (0.60f + (s % 2) * 0.04f)
                drawLine(Color.White.copy(alpha = 0.65f), Offset(sx, sy), Offset(sx + 14f, sy), strokeWidth = 2.5f, cap = StrokeCap.Round)
            }

            // Little stylized trees & hills across World 1
            val treeCoords = listOf(0.08f to 0.48f, 0.27f to 0.38f, 0.51f to 0.32f, 0.57f to 0.72f, 0.72f to 0.66f, 0.92f to 0.60f)
            for ((idx, pt) in treeCoords.withIndex()) {
                val tx = w * pt.first
                val ty = h * pt.second
                val sway = sin(pulse * 3.14f + idx) * 2.5f
                drawRect(Color(0xFF6B421E), Offset(tx - 4f, ty + 6f), Size(8f, 14f))
                drawCircle(Color(0xFF145E22), radius = 15f, center = Offset(tx + sway, ty))
                drawCircle(Color(0xFF34B83C), radius = 12f, center = Offset(tx + sway - 2f, ty - 3f))
            }

            // Winding dotted golden road connecting 1-1 -> 1-2 -> 1-3 -> 1-4
            val dashPath = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
            for (i in 0 until WORLD1_NODES.size - 1) {
                val a = WORLD1_NODES[i]
                val b = WORLD1_NODES[i + 1]
                val ax = a.nx * w; val ay = a.ny * h
                val bx = b.nx * w; val by = b.ny * h
                val mx = (ax + bx) * 0.5f
                val my = minOf(ay, by) - h * 0.12f
                val seg = Path().apply {
                    moveTo(ax, ay)
                    quadraticTo(mx, my, bx, by)
                }
                val unlocked = i < hud.unlockedMaxStage
                drawPath(seg, color = Color(0x55000000), style = Stroke(width = 12f, cap = StrokeCap.Round))
                drawPath(
                    seg,
                    color = if (unlocked) NesCoinYellow else Color(0xFFE6D0A0),
                    style = Stroke(width = 6f, cap = StrokeCap.Round, pathEffect = if (unlocked) null else dashPath)
                )
            }

            // Glowing beacon under active target stage
            val bx = toNode.nx * w
            val by = toNode.ny * h
            drawCircle(
                Brush.radialGradient(listOf(NesCoinYellow.copy(alpha = 0.55f + pulse * 0.25f), Color.Transparent)),
                radius = 48f + pulse * 14f,
                center = Offset(bx, by)
            )
        }

        // Interactive Stage Nodes (1-1, 1-2, 1-3, 1-4)
        WORLD1_NODES.forEach { node ->
            val unlocked = node.idx <= hud.unlockedMaxStage || node.idx == hud.overworldToStage
            val cleared = node.idx < hud.overworldToStage
            val isTarget = node.idx == hud.overworldToStage

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (node.nx * wPx - 52f).roundToInt(),
                            (node.ny * hPx - 30f).roundToInt()
                        )
                    }
                    .clickable(enabled = unlocked) { onSelectStage(node.idx) }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(if (isTarget) 54.dp else 48.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isTarget -> NesMarioRed
                                cleared -> NesLuigiGreen
                                unlocked -> NesQuestionGold
                                else -> Color(0xFF424248)
                            }
                        )
                        .border(
                            width = if (isTarget) 3.dp else 2.dp,
                            color = if (isTarget) NesCoinYellow else Color.White,
                            shape = CircleShape
                        )
                ) {
                    if (node.idx == 3) {
                        Icon(Icons.Filled.Castle, node.name, tint = Color.White, modifier = Modifier.size(26.dp))
                    } else if (cleared) {
                        Icon(Icons.Filled.Flag, "Cleared", tint = Color.White, modifier = Modifier.size(22.dp))
                    } else {
                        Text(node.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = Color.White)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    node.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
                    color = NesHudWhite,
                    modifier = Modifier
                        .background(Color(0xAA101014), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        // Animated Mario/Luigi sprite walking smoothly along the winding path!
        Image(
            bitmap = sprites.sprite(spriteName),
            contentDescription = hud.character.displayName,
            modifier = Modifier
                .size(40.dp)
                .offset {
                    IntOffset(
                        (curNx * wPx - 20f).roundToInt(),
                        (curNy * hPx - 58f + walkBob).roundToInt()
                    )
                }
        )

        // Top HUD Banner
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .background(Color(0xC0121218), RoundedCornerShape(12.dp))
                    .border(1.5.dp, NesQuestionGold, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Filled.Map, null, tint = NesCoinYellow, modifier = Modifier.size(18.dp))
                Text("WORLD 1 MAP", style = MaterialTheme.typography.labelLarge.copy(fontSize = 10.sp), color = NesHudWhite)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .background(Color(0xC0121218), RoundedCornerShape(12.dp))
                    .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Image(sprites.sprite("${hud.character.prefix}_small_idle"), null, Modifier.size(18.dp))
                Text("x${hud.lives}", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = NesHudWhite)
                Spacer(Modifier.width(6.dp))
                Image(sprites.sprite("coin_${((walkFrame.toInt()) % 4) + 1}"), null, Modifier.size(16.dp))
                Text("x%02d".format(hud.coins), style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = NesCoinYellow)
            }
        }

        // Bottom Arrival Card + Instant Play CTA
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 14.dp)
                .background(Color(0xCC121218), RoundedCornerShape(14.dp))
                .border(1.5.dp, Color(0x55FFFFFF), RoundedCornerShape(14.dp))
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column {
                Text(
                    "NEXT: ${toNode.label}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                    color = NesCoinYellow
                )
                Text(
                    toNode.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 11.sp),
                    color = NesHudWhite
                )
            }
            Button(
                onClick = { onSelectStage(toNode.idx) },
                colors = ButtonDefaults.buttonColors(containerColor = NesMarioRed),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp).testTag("overworld_play_button")
            ) {
                Icon(Icons.Filled.PlayArrow, "Play stage", tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("PLAY", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp))
            }
        }
    }
}

private fun densityFactor(wPx: Float): Float = (wPx / 1280f).coerceIn(0.6f, 1.5f)
