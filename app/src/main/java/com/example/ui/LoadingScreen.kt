package com.example.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NesCoinYellow
import com.example.ui.theme.NesHudWhite
import com.example.ui.theme.NesLuigiGreen
import com.example.ui.theme.NesMarioRed
import com.example.ui.theme.NesQuestionGold
import kotlin.math.sin

/**
 * Animated pre-game Loading Screen fed by real IO preload progress
 * (individual world block PNGs, sprites, audio, and stage data).
 */
@Composable
fun LoadingScreen(
    progress: Float,
    statusText: String
) {
    val smoothProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "load_progress"
    )
    val inf = rememberInfiniteTransition(label = "loading_anim")
    val bob by inf.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "coin_bob"
    )
    val spin by inf.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "spark_orbit"
    )
    val shimmer by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "bar_shimmer"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF1F1C18), Color(0xFF0E0E12), Color(0xFF070709))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        // Subtle floating ambient stars behind the loader
        Canvas(modifier = Modifier.fillMaxSize()) {
            for (i in 0 until 14) {
                val x = (((i * 0.173f + 0.05f) % 1f) + 1f) % 1f * size.width
                val y = (((i * 0.291f + sin(spin + i) * 0.02f) % 1f) + 1f) % 1f * size.height
                val a = 0.15f + 0.25f * (sin(spin * 2f + i * 1.3f) * 0.5f + 0.5f)
                drawCircle(
                    color = NesQuestionGold.copy(alpha = a),
                    radius = (2f + (i % 3)) * density,
                    center = Offset(x, y)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
        ) {
            // Animated emblem badge (Question Block + golden coin spark)
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(76.dp)) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .background(
                            Brush.radialGradient(listOf(NesQuestionGold.copy(alpha = 0.42f), Color.Transparent)),
                            CircleShape
                        )
                )
                Canvas(modifier = Modifier.size(56.dp)) {
                    val yOff = bob * 0.5f * density
                    val s = size.width
                    // Rounded golden block
                    drawRoundRect(
                        color = NesQuestionGold,
                        topLeft = Offset(s * 0.1f, s * 0.1f + yOff),
                        size = androidx.compose.ui.geometry.Size(s * 0.8f, s * 0.8f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f)
                    )
                    drawRoundRect(
                        color = Color(0xFFB86A08),
                        topLeft = Offset(s * 0.14f, s * 0.14f + yOff),
                        size = androidx.compose.ui.geometry.Size(s * 0.72f, s * 0.72f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f * density)
                    )
                    // Crisp white-gold '?' silhouette
                    val p = Path().apply {
                        moveTo(s * 0.36f, s * 0.36f + yOff)
                        lineTo(s * 0.62f, s * 0.36f + yOff)
                        lineTo(s * 0.62f, s * 0.50f + yOff)
                        lineTo(s * 0.50f, s * 0.54f + yOff)
                        lineTo(s * 0.50f, s * 0.62f + yOff)
                    }
                    drawPath(
                        p,
                        color = Color.White,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f * density, cap = StrokeCap.Round)
                    )
                    drawCircle(Color.White, radius = 3f * density, center = Offset(s * 0.50f, s * 0.72f + yOff))
                }
            }

            Text(
                text = "SUPER MARIO BROS",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp),
                color = NesHudWhite
            )

            // Sleek animated progress bar with golden shimmer
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF202026))
                    .border(1.5.dp, Color(0x55FFFFFF), RoundedCornerShape(10.dp))
            ) {
                val barWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(smoothProgress.coerceAtLeast(0.03f))
                        .background(
                            Brush.horizontalGradient(
                                listOf(NesMarioRed, NesQuestionGold, NesCoinYellow)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.28f)
                        .graphicsLayer {
                            translationX = (shimmer * 1.35f - 0.30f) * barWidthPx
                        }
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, Color.White.copy(alpha = 0.38f), Color.Transparent)
                            )
                        )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                    color = Color(0xFFD0D0D8)
                )
                Text(
                    text = "${(smoothProgress * 100f).toInt()}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = NesCoinYellow
                )
            }

            Spacer(Modifier.height(4.dp))

            // Compact feature chips with crisp icons
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LoadBadge(Icons.Filled.GridView, "SEPARATE TILES")
                LoadBadge(Icons.Filled.Bolt, "TURBO ENGINE")
                LoadBadge(Icons.Filled.AutoAwesome, "RTX GLOW")
                LoadBadge(Icons.Filled.MusicNote, "STEREO")
            }
        }
    }
}

@Composable
private fun LoadBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .background(Color(0x881A1A22), RoundedCornerShape(8.dp))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(icon, null, tint = NesLuigiGreen, modifier = Modifier.size(12.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.sp), color = Color(0xFFCCCCCC))
    }
}
