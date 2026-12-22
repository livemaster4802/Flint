package com.example.ui

import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.game.EnemyType
import com.example.game.GamePhase
import com.example.game.ItemType
import com.example.game.MarioEngine
import com.example.game.PlayerForm
import com.example.game.SpriteBank
import com.example.game.TILE_SIZE
import com.example.game.WORLD_HEIGHT
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun GameCanvas(
    engine: MarioEngine,
    sprites: SpriteBank,
    renderTick: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scorePaint = remember {
        val tf = runCatching {
            ResourcesCompat.getFont(context, R.font.press_start_2p)
        }.getOrNull() ?: Typeface.MONOSPACE
        Paint().apply {
            color = AndroidColor.WHITE
            textSize = 7f
            typeface = tf
            isAntiAlias = false
            setShadowLayer(0.8f, 0.8f, 0.8f, AndroidColor.BLACK)
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // Touch renderTick so Compose redraws every simulation frame
        val tick = renderTick
        if (tick < 0L) return@Canvas

        val level = engine.level
        val skyColor = Color(AndroidColor.parseColor(level.skyColorHex))
        drawRect(color = skyColor)

        val scale = size.height / WORLD_HEIGHT
        if (scale <= 0f) return@Canvas
        val viewWorldW = size.width / scale
        engine.viewportWidth = viewWorldW

        val camX = engine.cameraX
        val bgImg = sprites.get(level.bgImagePath)
        val pal = level.palette
        val t = engine.worldTime

        withTransform({
            scale(scale, scale, pivot = Offset.Zero)
            translate(left = -camX, top = 0f)
        }) {
            // 1. Static authentic NES level background strip
            drawImage(
                image = bgImg,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(bgImg.width, bgImg.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(bgImg.width, bgImg.height),
                filterQuality = FilterQuality.None
            )

            // 2. Dynamic blocks, coins, bridge, flagpole flag, axe
            val visLeft = camX - 32f
            val visRight = camX + viewWorldW + 32f

            val qFrame = when ((t * 6f).toInt() % 4) {
                0, 1 -> 1
                2 -> 2
                else -> 3
            }
            val coinFrame = ((t * 8f).toInt() % 4) + 1

            engine.dynamicBlocks.values.forEach { b ->
                val wx = b.col * TILE_SIZE
                val wy = b.row * TILE_SIZE + b.bounceOffset
                if (wx < visLeft || wx > visRight) return@forEach

                when (b.initialType) {
                    'B' -> {
                        if (b.broken) return@forEach
                        val img = sprites.sprite(if (b.used) "empty_$pal" else "brick_$pal")
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(wx.roundToInt(), wy.roundToInt()),
                            dstSize = IntSize(16, 16),
                            filterQuality = FilterQuality.None
                        )
                    }
                    '?' -> {
                        val img = sprites.sprite(if (b.used) "empty_$pal" else "qblock_${pal}_$qFrame")
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(wx.roundToInt(), wy.roundToInt()),
                            dstSize = IntSize(16, 16),
                            filterQuality = FilterQuality.None
                        )
                    }
                    'H' -> {
                        if (!b.hiddenRevealed) return@forEach
                        val img = sprites.sprite("empty_$pal")
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(wx.roundToInt(), wy.roundToInt()),
                            dstSize = IntSize(16, 16),
                            filterQuality = FilterQuality.None
                        )
                    }
                    'C' -> {
                        if (b.broken) return@forEach
                        val img = sprites.sprite("coin_$coinFrame")
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(wx.roundToInt(), wy.roundToInt()),
                            dstSize = IntSize(16, 16),
                            filterQuality = FilterQuality.None
                        )
                    }
                    'D' -> {
                        if (b.broken) return@forEach
                        // Bowser bridge plank segment
                        drawRect(Color(0xFF747474), Offset(wx, wy), Size(16f, 6f))
                        drawRect(Color(0xFFD82800), Offset(wx, wy + 6f), Size(16f, 3f))
                        drawRect(Color(0xFFFCFCFC), Offset(wx + 2f, wy + 1f), Size(4f, 4f))
                        drawRect(Color(0xFFFCFCFC), Offset(wx + 10f, wy + 1f), Size(4f, 4f))
                    }
                }
            }

            // Flagpole green flag (sliding)
            if (level.flagCol >= 0 && level.goalType == com.example.game.GoalType.FLAG) {
                val fx = (level.flagCol - 1) * TILE_SIZE
                drawImage(
                    image = sprites.sprite("flag_green"),
                    dstOffset = IntOffset(fx.roundToInt(), engine.flagY.roundToInt()),
                    dstSize = IntSize(16, 16),
                    filterQuality = FilterQuality.None
                )
            }

            // Exit pipe arrow shimmer on World 1-2
            if (level.goalType == com.example.game.GoalType.PIPE && level.flagCol >= 0) {
                val pulse = ((sin(t * 7f) + 1f) * 0.5f)
                val px = (level.flagCol + 0.5f) * TILE_SIZE
                val py = 9.0f * TILE_SIZE
                drawCircle(
                    color = Color(0xFFFCD820).copy(alpha = 0.28f + pulse * 0.35f),
                    radius = 11f + pulse * 3f,
                    center = Offset(px, py)
                )
            }

            // Castle Axe
            if (level.axeCol >= 0 && !engine.axeCollected) {
                val axeFrame = ((t * 6f).toInt() % 3) + 1
                val ax = level.axeCol * TILE_SIZE
                val ay = level.axeRow * TILE_SIZE
                drawImage(
                    image = sprites.sprite("axe_$axeFrame"),
                    dstOffset = IntOffset(ax.roundToInt(), ay.roundToInt()),
                    dstSize = IntSize(16, 16),
                    filterQuality = FilterQuality.None
                )
            }

            // 3. Moving Platforms
            engine.platforms.forEach { p ->
                if (p.x + p.width < visLeft || p.x > visRight) return@forEach
                drawRect(Color(0xFF000000), Offset(p.x, p.y), Size(p.width, p.height))
                drawRect(Color(0xFFD82800), Offset(p.x + 1f, p.y + 1f), Size(p.width - 2f, p.height - 2f))
                drawRect(Color(0xFFFC9838), Offset(p.x + 1f, p.y + 1f), Size(p.width - 2f, 2f))
                var sx = p.x + 4f
                while (sx < p.x + p.width - 4f) {
                    drawRect(Color(0xFFFCFCFC), Offset(sx, p.y + 3f), Size(3f, 2f))
                    sx += 8f
                }
            }

            // 4. Active items (mushrooms, fire flowers, stars, 1-ups)
            engine.items.forEach { item ->
                val img = when (item.type) {
                    ItemType.MUSHROOM -> sprites.sprite("mushroom_super")
                    ItemType.ONE_UP -> sprites.sprite("mushroom_1up")
                    ItemType.FIRE_FLOWER -> sprites.sprite("fire_flower_${((item.animTime * 10f).toInt() % 3) + 1}")
                    ItemType.STAR -> sprites.sprite("star_${((item.animTime * 10f).toInt() % 3) + 1}")
                }
                drawImage(
                    image = img,
                    dstOffset = IntOffset(item.x.roundToInt(), item.y.roundToInt()),
                    dstSize = IntSize(16, 16),
                    filterQuality = FilterQuality.None
                )
            }

            // 5. Hazards: Firebars & Podoboos
            engine.firebars.forEach { fb ->
                if (fb.centerX < visLeft - 64f || fb.centerX > visRight + 64f) return@forEach
                for (i in 0 until fb.length) {
                    val fx = fb.centerX + cos(fb.angle) * (i * 8f) - 4f
                    val fy = fb.centerY + sin(fb.angle) * (i * 8f) - 4f
                    val name = if (((t * 14f).toInt() + i) % 2 == 0) "fireball" else "fireball_2"
                    drawImage(
                        image = sprites.sprite(name),
                        dstOffset = IntOffset(fx.roundToInt(), fy.roundToInt()),
                        dstSize = IntSize(8, 8),
                        filterQuality = FilterQuality.None
                    )
                }
            }
            engine.podoboos.forEach { pd ->
                if (pd.waitTimer > 0f) return@forEach
                withTransform({
                    if (pd.vy > 0f) {
                        scale(1f, -1f, pivot = Offset(pd.x + 8f, pd.y + 8f))
                    }
                }) {
                    drawImage(
                        image = sprites.sprite("podoboo"),
                        dstOffset = IntOffset(pd.x.roundToInt(), pd.y.roundToInt()),
                        dstSize = IntSize(16, 16),
                        filterQuality = FilterQuality.None
                    )
                }
            }

            // 6. Enemies
            engine.enemies.forEach { e ->
                if (!e.alive || e.x < visLeft - 40f || e.x > visRight + 40f) return@forEach
                val frame = ((e.animTime * 6f).toInt() % 2) + 1
                val (spriteName, sw, sh, offY) = when (e.type) {
                    EnemyType.GOOMBA -> {
                        val s = if (e.squished) "goomba_ow_flat" else "goomba_ow_$frame"
                        SpriteDraw(s, 16, 16, -2)
                    }
                    EnemyType.GOOMBA_UG -> {
                        val s = if (e.squished) "goomba_ug_flat" else "goomba_ug_$frame"
                        SpriteDraw(s, 16, 16, -2)
                    }
                    EnemyType.KOOPA_GREEN -> {
                        if (e.inShell) SpriteDraw("koopa_g_shell", 16, 16, -2)
                        else SpriteDraw("koopa_g_$frame", 16, 24, -2)
                    }
                    EnemyType.KOOPA_RED -> {
                        if (e.inShell) SpriteDraw("koopa_r_shell", 16, 16, -2)
                        else SpriteDraw("koopa_r_$frame", 16, 24, -2)
                    }
                    EnemyType.PIRANHA -> SpriteDraw("piranha_$frame", 16, 24, 0)
                    EnemyType.BOWSER -> {
                        val s = if (e.fireTimer < 0.45f) "bowser_open$frame" else "bowser_$frame"
                        SpriteDraw(s, 32, 32, -4)
                    }
                }
                val img = sprites.sprite(spriteName)
                val dx = e.x.roundToInt() - (sw - e.width.roundToInt()) / 2
                val dy = e.y.roundToInt() + offY
                withTransform({
                    val flipX = if (e.facingRight) -1f else 1f
                    val flipY = if (e.flipped) -1f else 1f
                    scale(flipX, flipY, pivot = Offset(dx + sw / 2f, dy + sh / 2f))
                }) {
                    drawImage(
                        image = img,
                        dstOffset = IntOffset(dx, dy),
                        dstSize = IntSize(sw, sh),
                        filterQuality = FilterQuality.None
                    )
                }
            }

            // 7. Player (Mario / Luigi)
            val p = engine.player
            if (!p.castleEntered) {
                val blinkHide = p.invulnTimer > 0f && ((t * 20f).toInt() % 2 == 0)
                if (!blinkHide) {
                    val prefix = engine.character.prefix
                    val sz = when (p.form) {
                        PlayerForm.SMALL -> "small"
                        PlayerForm.SUPER -> "big"
                        PlayerForm.FIRE -> "fire"
                    }
                    val pose = when {
                        engine.phase == GamePhase.DYING -> "die"
                        p.climbingFlag -> "climb"
                        p.crouching && p.form != PlayerForm.SMALL -> "crouch"
                        !p.onGround -> "jump"
                        p.skidding -> "skid"
                        abs(p.vx) > 8f || p.walkingToCastle -> "walk${((p.animTime * 9f).toInt() % 3) + 1}"
                        else -> "idle"
                    }
                    val key = if (pose == "die") "${prefix}_small_die" else "${prefix}_${sz}_$pose"
                    val img = sprites.sprite(key)
                    val sw = if (pose == "die") 16 else p.spriteWidth.toInt()
                    val sh = if (pose == "die") 16 else p.spriteHeight.toInt()
                    val dx = (p.x - (sw - p.width) / 2f).roundToInt()
                    val dy = (p.y + p.height - sh).roundToInt()

                    val starFilter = if (p.starTimer > 0f) {
                        val tint = when ((t * 16f).toInt() % 4) {
                            0 -> Color(0x88FCFC54)
                            1 -> Color(0x8854FC54)
                            2 -> Color(0x88FC5454)
                            else -> Color(0x8854FCFC)
                        }
                        ColorFilter.tint(tint)
                    } else null

                    withTransform({
                        if (!p.facingRight) {
                            scale(-1f, 1f, pivot = Offset(dx + sw / 2f, dy + sh / 2f))
                        }
                    }) {
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(dx, dy),
                            dstSize = IntSize(sw, sh),
                            colorFilter = starFilter,
                            filterQuality = FilterQuality.None
                        )
                    }
                }
            }

            // 8. Fireballs & Bowser Flames
            engine.fireballs.forEach { fb ->
                if (fb.exploding) {
                    val idx = ((fb.explodeTimer / 0.16f) * 3f).toInt().coerceIn(1, 3)
                    drawImage(
                        image = sprites.sprite("fire_boom$idx"),
                        dstOffset = IntOffset((fb.x - 4f).roundToInt(), (fb.y - 4f).roundToInt()),
                        dstSize = IntSize(16, 16),
                        filterQuality = FilterQuality.None
                    )
                } else {
                    val name = if ((t * 18f).toInt() % 2 == 0) "fireball" else "fireball_2"
                    drawImage(
                        image = sprites.sprite(name),
                        dstOffset = IntOffset(fb.x.roundToInt(), fb.y.roundToInt()),
                        dstSize = IntSize(8, 8),
                        filterQuality = FilterQuality.None
                    )
                }
            }
            engine.bowserFlames.forEach { bf ->
                val fIdx = ((bf.animTime * 10f).toInt() % 2) + 1
                withTransform({
                    if (bf.vx > 0f) {
                        scale(-1f, 1f, pivot = Offset(bf.x + 12f, bf.y + 4f))
                    }
                }) {
                    drawImage(
                        image = sprites.sprite("flame_$fIdx"),
                        dstOffset = IntOffset(bf.x.roundToInt(), bf.y.roundToInt()),
                        dstSize = IntSize(24, 8),
                        filterQuality = FilterQuality.None
                    )
                }
            }

            // 9. Pop coins, brick debris & floating score texts
            engine.popCoins.forEach { pc ->
                val f = ((pc.animTime * 12f).toInt() % 3) + 1
                drawImage(
                    image = sprites.sprite("pop_coin_$f"),
                    dstOffset = IntOffset(pc.x.roundToInt(), pc.y.roundToInt()),
                    dstSize = IntSize(16, 16),
                    filterQuality = FilterQuality.None
                )
            }
            engine.debris.forEach { d ->
                withTransform({
                    rotate(d.rot, pivot = Offset(d.x + 4f, d.y + 4f))
                }) {
                    drawImage(
                        image = sprites.sprite("debris_$pal"),
                        dstOffset = IntOffset(d.x.roundToInt(), d.y.roundToInt()),
                        dstSize = IntSize(8, 8),
                        filterQuality = FilterQuality.None
                    )
                }
            }
            engine.floatingTexts.forEach { ft ->
                drawContext.canvas.nativeCanvas.drawText(ft.text, ft.x, ft.y, scorePaint)
            }

            // Celebratory fireworks on World Clear
            if (engine.phase == GamePhase.WORLD_CLEAR && engine.stageClearTimer > 2.2f) {
                drawFireworks(camX + viewWorldW * 0.5f, engine.stageClearTimer)
            }
        }
    }
}

private fun DrawScope.drawFireworks(centerX: Float, timer: Float) {
    val bursts = listOf(
        Offset(centerX - 65f, 52f) to 0.0f,
        Offset(centerX + 70f, 44f) to 0.45f,
        Offset(centerX, 34f) to 0.9f
    )
    val colors = listOf(Color(0xFFFCD820), Color(0xFFD82800), Color(0xFFFCFCFC))
    bursts.forEachIndexed { idx, (origin, delay) ->
        val cycle = ((timer - 2.2f - delay) % 1.4f + 1.4f) % 1.4f
        if (cycle < 0.7f) {
            val radius = cycle * 44f
            val alpha = (1f - cycle / 0.7f).coerceIn(0f, 1f)
            val col = colors[idx % colors.size].copy(alpha = alpha)
            for (k in 0 until 8) {
                val ang = k * (Math.PI / 4.0)
                val px = origin.x + (cos(ang) * radius).toFloat()
                val py = origin.y + (sin(ang) * radius).toFloat()
                drawRect(col, Offset(px - 2f, py - 2f), Size(4f, 4f))
            }
        }
    }
}

private data class SpriteDraw(
    val name: String,
    val w: Int,
    val h: Int,
    val offY: Int
)
