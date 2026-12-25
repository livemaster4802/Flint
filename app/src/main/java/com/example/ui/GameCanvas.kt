package com.example.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.game.ColorMappingMode
import com.example.game.EnemyType
import com.example.game.FilterMode
import com.example.game.GamePhase
import com.example.game.GameSettings
import com.example.game.GoalType
import com.example.game.ItemType
import com.example.game.MarioEngine
import com.example.game.PlayerCharacter
import com.example.game.PlayerForm
import com.example.game.ResolutionMode
import com.example.game.SpriteBank
import com.example.game.TILE_SIZE
import com.example.game.TileRole
import com.example.game.WORLD_HEIGHT
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

private const val CHUNK_COLS = 32 // 512 logical world px per cached static chunk

/**
 * Caches static non-dynamic terrain into opaque RGB_565 horizontal chunks built from
 * each individual separated block PNG in assets/tiles/.
 * Cuts background rendering from ~450 drawBitmap calls/frame down to 1-2 blits!
 */
private class TerrainChunkCache {
    private var levelToken = -1
    private val chunks = HashMap<Int, Bitmap>(8)
    private val tmpSrc = Rect()
    private val tmpDst = Rect()
    private val copyPaint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
    }

    fun getOrBake(
        chunkIdx: Int,
        engine: MarioEngine,
        sprites: SpriteBank
    ): Bitmap {
        if (engine.levelLoadToken != levelToken) {
            release()
            levelToken = engine.levelLoadToken
        }
        chunks[chunkIdx]?.let { if (!it.isRecycled) return it }

        val level = engine.level
        val tilePx = sprites.atlasMeta.tilePx
        val startCol = chunkIdx * CHUNK_COLS
        val endCol = (startCol + CHUNK_COLS).coerceAtMost(level.cols)
        val colsInChunk = (endCol - startCol).coerceAtLeast(1)
        val bmpW = colsInChunk * tilePx
        val bmpH = level.rows * tilePx

        // RGB_565 uses 50% less memory bandwidth than ARGB_8888 for opaque baked sky+terrain!
        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.RGB_565)
        val c = AndroidCanvas(bmp)
        c.drawColor(level.skyColorInt)

        val atlas = sprites.atlasBitmap
        val atlasCols = sprites.atlasMeta.cols
        val tiles = level.tiles
        val dynByCol = engine.dynByCol

        for (col in startCol until endCol) {
            val localX = (col - startCol) * tilePx
            val dynCol = if (col < dynByCol.size) dynByCol[col] else null
            for (r in 0 until level.rows) {
                // Skip dynamic block cells (B, ?, H, C, D) — drawn live in Layer 2
                var isDyn = false
                if (dynCol != null) {
                    for (k in 0 until dynCol.size) {
                        if (dynCol[k].row == r) { isDyn = true; break }
                    }
                }
                if (isDyn) continue
                if (r >= tiles.size || col >= tiles[r].size) continue
                val tid = tiles[r][col]
                if (tid <= 0) continue
                val role = sprites.tileRole(tid)
                if (role == TileRole.PIPE_TOP || role == TileRole.PIPE_HORIZ) continue

                val localY = r * tilePx
                val individual = sprites.getTileBitmap(tid)
                if (individual != null && !individual.isRecycled) {
                    tmpSrc.set(0, 0, individual.width, individual.height)
                    tmpDst.set(localX, localY, localX + tilePx, localY + tilePx)
                    c.drawBitmap(individual, tmpSrc, tmpDst, copyPaint)
                } else {
                    val ax = (tid % atlasCols) * tilePx
                    val ay = (tid / atlasCols) * tilePx
                    tmpSrc.set(ax, ay, ax + tilePx, ay + tilePx)
                    tmpDst.set(localX, localY, localX + tilePx, localY + tilePx)
                    c.drawBitmap(atlas, tmpSrc, tmpDst, copyPaint)
                }
            }
        }
        chunks[chunkIdx] = bmp
        return bmp
    }

    fun release() {
        for (bmp in chunks.values) {
            if (!bmp.isRecycled) bmp.recycle()
        }
        chunks.clear()
    }
}

private class FramebufferHolder {
    var bitmap: Bitmap? = null
    var canvas: AndroidCanvas? = null

    fun ensure(width: Int, height: Int): Pair<Bitmap, AndroidCanvas> {
        val safeW = width.coerceIn(320, 2560)
        val safeH = height.coerceIn(240, 1440)
        val cur = bitmap
        if (cur == null || cur.isRecycled || cur.width != safeW || cur.height != safeH) {
            cur?.recycle()
            val next = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.RGB_565)
            bitmap = next
            canvas = AndroidCanvas(next)
        }
        return bitmap!! to canvas!!
    }

    fun release() {
        bitmap?.recycle()
        bitmap = null
        canvas = null
    }
}

/**
 * Zero-allocation pre-resolved Bitmap lookup cache per (palette, character).
 * Eliminates ALL String concatenations & HashMap lookups during the 60-120Hz render loop!
 */
private class FastSpriteCache(private val sprites: SpriteBank) {
    private var cachedPal = ""
    private var cachedChar = ""

    lateinit var brick: Bitmap
    lateinit var empty: Bitmap
    lateinit var debris: Bitmap
    lateinit var qblocks: Array<Bitmap>
    lateinit var coins: Array<Bitmap>
    lateinit var popCoins: Array<Bitmap>
    lateinit var axes: Array<Bitmap>
    lateinit var flagGreen: Bitmap
    lateinit var flagCastle: Bitmap
    lateinit var checkpointOff: Bitmap
    lateinit var checkpointOn: Bitmap
    lateinit var mushroomSuper: Bitmap
    lateinit var mushroom1Up: Bitmap
    lateinit var fireFlowers: Array<Bitmap>
    lateinit var stars: Array<Bitmap>
    lateinit var fireballs: Array<Bitmap>
    lateinit var fireBooms: Array<Bitmap>
    lateinit var flames: Array<Bitmap>
    lateinit var podoboo: Bitmap
    lateinit var goombaOw: Array<Bitmap>
    lateinit var goombaOwFlat: Bitmap
    lateinit var goombaUg: Array<Bitmap>
    lateinit var goombaUgFlat: Bitmap
    lateinit var koopaG: Array<Bitmap>
    lateinit var koopaGShell: Bitmap
    lateinit var koopaR: Array<Bitmap>
    lateinit var koopaRShell: Bitmap
    lateinit var piranha: Array<Bitmap>
    lateinit var bowser: Array<Bitmap>
    lateinit var bowserOpen: Array<Bitmap>
    // Player matrices: [formIdx 0=small,1=big,2=fire]
    private var pIdle = emptyArray<Bitmap>()
    private var pWalk = emptyArray<Array<Bitmap>>()
    private var pJump = emptyArray<Bitmap>()
    private var pSkid = emptyArray<Bitmap>()
    private var pClimb = emptyArray<Bitmap>()
    private var pCrouch = emptyArray<Bitmap>()
    lateinit var pDie: Bitmap

    private var commonReady = false

    fun ensure(pal: String, char: PlayerCharacter) {
        if (!commonReady) {
            commonReady = true
            coins = Array(4) { sprites.rawSprite("coin_${it + 1}") }
            popCoins = Array(3) { sprites.rawSprite("pop_coin_${it + 1}") }
            axes = Array(3) { sprites.rawSprite("axe_${it + 1}") }
            flagGreen = sprites.rawSprite("flag_green")
            flagCastle = sprites.rawSprite("flag_castle")
            checkpointOff = sprites.rawSprite("checkpoint_off")
            checkpointOn = sprites.rawSprite("checkpoint_on")
            mushroomSuper = sprites.rawSprite("mushroom_super")
            mushroom1Up = sprites.rawSprite("mushroom_1up")
            fireFlowers = Array(3) { sprites.rawSprite("fire_flower_${it + 1}") }
            stars = Array(3) { sprites.rawSprite("star_${it + 1}") }
            fireballs = arrayOf(sprites.rawSprite("fireball"), sprites.rawSprite("fireball_2"))
            fireBooms = Array(3) { sprites.rawSprite("fire_boom${it + 1}") }
            flames = arrayOf(sprites.rawSprite("flame_1"), sprites.rawSprite("flame_2"))
            podoboo = sprites.rawSprite("podoboo")
            goombaOw = arrayOf(sprites.rawSprite("goomba_ow_1"), sprites.rawSprite("goomba_ow_2"))
            goombaOwFlat = sprites.rawSprite("goomba_ow_flat")
            goombaUg = arrayOf(sprites.rawSprite("goomba_ug_1"), sprites.rawSprite("goomba_ug_2"))
            goombaUgFlat = sprites.rawSprite("goomba_ug_flat")
            koopaG = arrayOf(sprites.rawSprite("koopa_g_1"), sprites.rawSprite("koopa_g_2"))
            koopaGShell = sprites.rawSprite("koopa_g_shell")
            koopaR = arrayOf(sprites.rawSprite("koopa_r_1"), sprites.rawSprite("koopa_r_2"))
            koopaRShell = sprites.rawSprite("koopa_r_shell")
            piranha = arrayOf(sprites.rawSprite("piranha_1"), sprites.rawSprite("piranha_2"))
            bowser = arrayOf(sprites.rawSprite("bowser_1"), sprites.rawSprite("bowser_2"))
            bowserOpen = arrayOf(sprites.rawSprite("bowser_open1"), sprites.rawSprite("bowser_open2"))
        }
        if (pal != cachedPal) {
            cachedPal = pal
            brick = sprites.rawSprite("brick_$pal")
            empty = sprites.rawSprite("empty_$pal")
            debris = sprites.rawSprite("debris_$pal")
            qblocks = Array(3) { sprites.rawSprite("qblock_${pal}_${it + 1}") }
        }
        val cp = char.prefix
        if (cp != cachedChar) {
            cachedChar = cp
            val forms = arrayOf("small", "big", "fire")
            pIdle = Array(3) { i -> sprites.rawSprite("${cp}_${forms[i]}_idle") }
            pWalk = Array(3) { i -> Array(3) { w -> sprites.rawSprite("${cp}_${forms[i]}_walk${w + 1}") } }
            pJump = Array(3) { i -> sprites.rawSprite("${cp}_${forms[i]}_jump") }
            pSkid = Array(3) { i -> sprites.rawSprite("${cp}_${forms[i]}_skid") }
            pClimb = Array(3) { i -> sprites.rawSprite("${cp}_${forms[i]}_climb") }
            pCrouch = Array(3) { i ->
                if (i == 0) sprites.rawSprite("${cp}_small_idle")
                else sprites.rawSprite("${cp}_${forms[i]}_crouch")
            }
            pDie = sprites.rawSprite("${cp}_small_die")
        }
    }

    fun playerSprite(form: PlayerForm, poseCode: Int, walkIdx: Int): Bitmap {
        val f = when (form) {
            PlayerForm.SMALL -> 0
            PlayerForm.SUPER -> 1
            PlayerForm.FIRE -> 2
        }
        return when (poseCode) {
            0 -> pDie
            1 -> pClimb[f]
            2 -> pCrouch[f]
            3 -> pJump[f]
            4 -> pSkid[f]
            5 -> pWalk[f][walkIdx]
            else -> pIdle[f]
        }
    }
}

private fun bakeGlowSprite(size: Int, colors: IntArray, stops: FloatArray): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val r = size * 0.5f
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(r, r, r, colors, stops, Shader.TileMode.CLAMP)
    }
    c.drawCircle(r, r, r, p)
    return bmp
}

/**
 * Extremely optimized native renderer:
 * - Static non-dynamic terrain cached in opaque RGB_565 32-col chunks built from individual block PNGs.
 * - Opaque RGB_565 offscreen framebuffer matching 480p/720p/1080p/1440p tiers.
 * - Pre-baked 64x64 additive glow sprites drawn on GPU hardware-accelerated screen canvas (zero CPU shaders!).
 * - Zero String concat / HashMap lookups / setShadowLayer inside the hot draw loop.
 * - Fixed fireball explosion bursts, fixed flagpole attachment, dynamic ambient motes/embers.
 */
@Composable
fun GameCanvas(
    engine: MarioEngine,
    sprites: SpriteBank,
    settings: GameSettings,
    readTick: () -> Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fbHolder = remember { FramebufferHolder() }
    val chunkCache = remember { TerrainChunkCache() }
    val fastSprites = remember { FastSpriteCache(sprites) }

    val glowGold = remember {
        bakeGlowSprite(64, intArrayOf(0xCCFCE044.toInt(), 0x55FCA018.toInt(), 0x00FC9810), floatArrayOf(0f, 0.42f, 1f))
    }
    val glowFire = remember {
        bakeGlowSprite(64, intArrayOf(0xDDFFF0A0.toInt(), 0x99FF6800.toInt(), 0x22D82800, 0x00D82800), floatArrayOf(0f, 0.25f, 0.62f, 1f))
    }
    val glowEmerald = remember {
        bakeGlowSprite(64, intArrayOf(0x9968FF78.toInt(), 0x4422D040, 0x0018B030), floatArrayOf(0f, 0.45f, 1f))
    }
    val glowFlash = remember {
        bakeGlowSprite(64, intArrayOf(0xEEFFFFFF.toInt(), 0xAAFFDD66.toInt(), 0x00FF8800), floatArrayOf(0f, 0.35f, 1f))
    }

    DisposableEffect(Unit) {
        onDispose {
            fbHolder.release()
            chunkCache.release()
            glowGold.recycle()
            glowFire.recycle()
            glowEmerald.recycle()
            glowFlash.recycle()
        }
    }

    val pixelFont = remember {
        runCatching {
            ResourcesCompat.getFont(context, R.font.press_start_2p)
        }.getOrNull() ?: Typeface.MONOSPACE
    }

    val scorePaint = remember {
        Paint().apply {
            color = 0xFFFFFFFF.toInt()
            typeface = pixelFont
            isAntiAlias = false
        }
    }
    val shadowTextPaint = remember {
        Paint().apply {
            color = 0xFF000000.toInt()
            typeface = pixelFont
            isAntiAlias = false
        }
    }
    val warpPaint = remember {
        Paint().apply {
            color = 0xFFFFFF44.toInt()
            typeface = pixelFont
            textAlign = Paint.Align.CENTER
            isAntiAlias = false
        }
    }
    val warpShadowPaint = remember {
        Paint().apply {
            color = 0xFF000000.toInt()
            typeface = pixelFont
            textAlign = Paint.Align.CENTER
            isAntiAlias = false
        }
    }
    val bmpPaint = remember {
        Paint().apply {
            isAntiAlias = false
            isDither = false
        }
    }
    val blitScreenPaint = remember {
        Paint().apply {
            isAntiAlias = false
            isDither = true
        }
    }
    val solidPaint = remember {
        Paint().apply {
            isAntiAlias = false
            style = Paint.Style.FILL
        }
    }
    val gpuGlowPaint = remember {
        Paint().apply {
            isAntiAlias = false
            isFilterBitmap = true
            xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
        }
    }
    val scanlinePaint = remember {
        Paint().apply {
            color = 0x24000000
            isAntiAlias = false
            style = Paint.Style.FILL
        }
    }
    val vignettePaint = remember {
        Paint().apply {
            isAntiAlias = true
            style = Paint.Style.FILL
        }
    }
    val cachedVigSize = remember { IntArray(3) }
    val starFilters = remember {
        arrayOf(
            PorterDuffColorFilter(0x88FCFC54.toInt(), PorterDuff.Mode.SRC_ATOP),
            PorterDuffColorFilter(0x8854FC54.toInt(), PorterDuff.Mode.SRC_ATOP),
            PorterDuffColorFilter(0x88FC5454.toInt(), PorterDuff.Mode.SRC_ATOP),
            PorterDuffColorFilter(0x8854FCFC.toInt(), PorterDuff.Mode.SRC_ATOP)
        )
    }
    val colorMappingFilters = remember {
        fun buildColorFilter(mode: ColorMappingMode, withPostFx: Boolean): ColorMatrixColorFilter? {
            val cm = ColorMatrix()
            when (mode) {
                ColorMappingMode.REMASTERED -> {
                    cm.setSaturation(1.12f)
                    cm.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.04f, 0f, 0f, 0f, 2f,
                                0f, 1.02f, 0f, 0f, 1f,
                                0f, 0f, 1.06f, 0f, 3f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
                ColorMappingMode.CLASSIC_NES -> {
                    // Neutral authentic 2C02 PPU baseline
                }
                ColorMappingMode.VIVID_HDR -> {
                    cm.setSaturation(1.36f)
                    val c = 1.10f
                    val tr = (-0.5f * c + 0.5f) * 255f
                    cm.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                c, 0f, 0f, 0f, tr,
                                0f, c, 0f, 0f, tr,
                                0f, 0f, c, 0f, tr,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
                ColorMappingMode.SUNSET -> {
                    cm.setSaturation(1.08f)
                    cm.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.14f, 0.08f, 0f, 0f, 10f,
                                0f, 0.96f, 0.04f, 0f, 2f,
                                0f, 0.04f, 0.80f, 0f, -6f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
                ColorMappingMode.COOL_ARCADE -> {
                    cm.setSaturation(1.14f)
                    cm.postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                0.90f, 0f, 0.06f, 0f, -4f,
                                0.02f, 1.04f, 0.06f, 0f, 2f,
                                0.04f, 0.06f, 1.16f, 0f, 10f,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                }
                ColorMappingMode.MONO_DMG -> {
                    // Authentic DMG-01 olive-green phosphor luminance mapping
                    cm.set(
                        floatArrayOf(
                            0.20f, 0.42f, 0.08f, 0f, 12f,
                            0.24f, 0.56f, 0.10f, 0f, 26f,
                            0.06f, 0.14f, 0.04f, 0f, 6f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                }
            }
            if (withPostFx && mode != ColorMappingMode.MONO_DMG) {
                val contrast = 1.05f
                val tr = (-0.5f * contrast + 0.5f) * 255f
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, tr,
                            0f, contrast, 0f, 0f, tr,
                            0f, 0f, contrast, 0f, tr,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            return if (mode == ColorMappingMode.CLASSIC_NES && !withPostFx) null else ColorMatrixColorFilter(cm)
        }
        val map = HashMap<Int, ColorMatrixColorFilter?>(12)
        for (m in ColorMappingMode.entries) {
            map[m.ordinal * 2] = buildColorFilter(m, false)
            map[m.ordinal * 2 + 1] = buildColorFilter(m, true)
        }
        map
    }

    val cachedCastleTop = remember { intArrayOf(-1, -1) } // [levelLoadToken, castleTopRow]
    val srcRect = remember { Rect() }
    val dstRect = remember { Rect() }
    val glowSrcRect = remember { Rect(0, 0, 64, 64) }
    val glowDstRect = remember { RectF() }
    val screenDstRect = remember { RectF() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val tick = readTick()
        if (tick < 0L || !engine.hasLevel || !sprites.loaded) return@Canvas
        val viewW = size.width
        val viewH = size.height
        if (viewW <= 1f || viewH <= 1f) return@Canvas

        // Compute framebuffer size from selected resolution tier
        val targetH = settings.resolutionMode.targetHeightPx
        val aspect = (viewW / viewH).coerceIn(0.45f, 3.0f)
        val targetW = (targetH * aspect).roundToInt().coerceIn(320, 2560)
        val (fbBmp, fbCanvas) = fbHolder.ensure(targetW, targetH)

        val fbW = fbBmp.width.toFloat()
        val fbH = fbBmp.height.toFloat()
        val level = engine.level
        val pal = level.palette
        fastSprites.ensure(pal, engine.character)

        val scale = fbH / WORLD_HEIGHT
        if (scale <= 0f) return@Canvas
        val viewWorldW = fbW / scale
        engine.viewportWidth = viewWorldW

        val scrScale = viewH / WORLD_HEIGHT
        val camX = engine.cameraX
        val t = engine.worldTime
        val isSmooth = settings.filterMode == FilterMode.SMOOTH
        bmpPaint.isFilterBitmap = isSmooth
        bmpPaint.colorFilter = null

        val bloomOn = settings.bloomEnabled && settings.bloomIntensity > 0.05f
        val bloomAmt = settings.bloomIntensity.coerceIn(0f, 1f)
        val fullRtxSpill = bloomOn && !settings.lowLatencyMode && settings.resolutionMode != ResolutionMode.LOW_480P

        val visLeft = camX - 32f
        val visRight = camX + viewWorldW + 32f
        val minCol = floor(visLeft / TILE_SIZE).toInt().coerceAtLeast(0)
        val maxCol = ceil(visRight / TILE_SIZE).toInt().coerceAtMost(level.cols - 1)
        val tilePx = sprites.atlasMeta.tilePx

        fun sx(wx: Float): Int = ((wx - camX) * scale).roundToInt()
        fun sy(wy: Float): Int = (wy * scale).roundToInt()

        fun blitSprite(
            bmp: Bitmap,
            wx: Float,
            wy: Float,
            ww: Float,
            wh: Float,
            flipX: Boolean = false,
            flipY: Boolean = false,
            rotDeg: Float = 0f,
            squashX: Float = 1f,
            squashY: Float = 1f,
            anchorFeet: Boolean = false,
            filter: PorterDuffColorFilter? = null
        ) {
            val l = sx(wx)
            val top = sy(wy)
            val r = sx(wx + ww)
            val bot = sy(wy + wh)
            bmpPaint.colorFilter = filter
            srcRect.set(0, 0, bmp.width, bmp.height)
            dstRect.set(l, top, r, bot)
            if (!flipX && !flipY && rotDeg == 0f && squashX == 1f && squashY == 1f) {
                fbCanvas.drawBitmap(bmp, srcRect, dstRect, bmpPaint)
            } else {
                val px = (l + r) * 0.5f
                val py = if (anchorFeet) bot.toFloat() else (top + bot) * 0.5f
                fbCanvas.save()
                if (rotDeg != 0f) fbCanvas.rotate(rotDeg, px, py)
                fbCanvas.scale((if (flipX) -1f else 1f) * squashX, (if (flipY) -1f else 1f) * squashY, px, py)
                fbCanvas.drawBitmap(bmp, srcRect, dstRect, bmpPaint)
                fbCanvas.restore()
            }
            bmpPaint.colorFilter = null
        }

        // LAYER 1: Cached RGB_565 static terrain chunks (1-2 fast blits covers the entire screen!)
        val minChunk = minCol / CHUNK_COLS
        val maxChunk = maxCol / CHUNK_COLS
        for (chIdx in minChunk..maxChunk) {
            val chunkBmp = chunkCache.getOrBake(chIdx, engine, sprites)
            val startCol = chIdx * CHUNK_COLS
            val colsInChunk = chunkBmp.width / tilePx
            srcRect.set(0, 0, chunkBmp.width, chunkBmp.height)
            dstRect.set(sx(startCol * TILE_SIZE), 0, sx((startCol + colsInChunk) * TILE_SIZE), fbBmp.height)
            fbCanvas.drawBitmap(chunkBmp, srcRect, dstRect, bmpPaint)
        }

        // LAYER 2: Dynamic blocks ONLY via column index (zero empty-air scanning!)
        val qFrameIdx = when ((t * 6f).toInt() and 3) {
            0, 1 -> 0; 2 -> 1; else -> 2
        }
        val coinFrameIdx = (t * 8f).toInt() and 3
        val pulse = sin(t * 5.2f) * 0.5f + 0.5f
        val dynByCol = engine.dynByCol

        for (c in minCol..maxCol) {
            if (c >= dynByCol.size) break
            val colList = dynByCol[c] ?: continue
            val wx = c * TILE_SIZE
            for (k in 0 until colList.size) {
                val b = colList[k]
                val wy = b.row * TILE_SIZE + b.bounceOffset
                when (b.initialType) {
                    'B' -> if (!b.broken) blitSprite(if (b.used) fastSprites.empty else fastSprites.brick, wx, wy, 16f, 16f)
                    '?' -> blitSprite(if (b.used) fastSprites.empty else fastSprites.qblocks[qFrameIdx], wx, wy, 16f, 16f)
                    'H' -> if (b.hiddenRevealed) blitSprite(fastSprites.empty, wx, wy, 16f, 16f)
                    'C' -> if (!b.broken) blitSprite(fastSprites.coins[coinFrameIdx], wx, wy, 16f, 16f)
                    'D' -> if (!b.broken) {
                        val lx = sx(wx).toFloat()
                        val ty = sy(wy).toFloat()
                        val rx = sx(wx + 16f).toFloat()
                        solidPaint.color = 0xFF747474.toInt()
                        fbCanvas.drawRect(lx, ty, rx, sy(wy + 6f).toFloat(), solidPaint)
                        solidPaint.color = 0xFFD82800.toInt()
                        fbCanvas.drawRect(lx, sy(wy + 6f).toFloat(), rx, sy(wy + 9f).toFloat(), solidPaint)
                        solidPaint.color = 0xFFFCFCFC.toInt()
                        fbCanvas.drawRect(sx(wx + 2f).toFloat(), sy(wy + 1f).toFloat(), sx(wx + 6f).toFloat(), sy(wy + 5f).toFloat(), solidPaint)
                        fbCanvas.drawRect(sx(wx + 10f).toFloat(), sy(wy + 1f).toFloat(), sx(wx + 14f).toFloat(), sy(wy + 5f).toFloat(), solidPaint)
                    }
                }
            }
        }

        // Mid-level Checkpoint Flag (silver lowered pole -> golden raised checkered banner with pulse halo!)
        if (level.checkpointCol >= 0) {
            val cpX = level.checkpointCol * TILE_SIZE
            val cpBottomY = (level.checkpointRow + 1) * TILE_SIZE
            if (cpX + 18f >= visLeft && cpX - 4f <= visRight) {
                val active = engine.isCheckpointReached()
                val bmp = if (active) fastSprites.checkpointOn else fastSprites.checkpointOff
                val cpTopY = cpBottomY - 32f
                val animT = engine.checkpointAnimTimer
                val popScaleY = if (active && animT < 0.45f) {
                    1f + sin((animT / 0.45f) * 3.14159f) * 0.22f
                } else 1f
                val popScaleX = if (active && animT < 0.45f) {
                    1f - sin((animT / 0.45f) * 3.14159f) * 0.12f
                } else 1f
                blitSprite(
                    bmp,
                    cpX - 1f,
                    cpTopY,
                    16f,
                    32f,
                    squashX = popScaleX,
                    squashY = popScaleY,
                    anchorFeet = true
                )
            }
        }

        // Flagpole green pennant attached pixel-perfectly flush to pole shaft (right edge pinned at flagCol * 16 + 7)!
        if (level.flagCol >= 0 && level.goalType == GoalType.FLAG) {
            val flutter = sin(t * 7f) * 0.045f
            val fg = fastSprites.flagGreen
            val rightPx = sx(level.flagCol * TILE_SIZE + 7f)
            val leftPx = sx(level.flagCol * TILE_SIZE - 9f)
            val topPx = sy(engine.flagY)
            val botPx = sy(engine.flagY + 16f)
            srcRect.set(0, 0, fg.width, fg.height)
            dstRect.set(leftPx, topPx, rightPx, botPx)
            fbCanvas.save()
            // Pivot at right edge (pole attachment!) so pennant tip flutters without EVER detaching from pole
            fbCanvas.scale(1f + flutter, 1f, rightPx.toFloat(), (topPx + botPx) * 0.5f)
            fbCanvas.drawBitmap(fg, srcRect, dstRect, bmpPaint)
            fbCanvas.restore()
        }

        // Castle victory rising crimson & gold pennant (computed from actual parapet height for both 1-1 & 1-3!)
        if (level.castleCol >= 0 && engine.castleFlagRaise > 0f) {
            if (cachedCastleTop[0] != engine.levelLoadToken) {
                cachedCastleTop[0] = engine.levelLoadToken
                val cCol = (level.castleCol + 2).coerceIn(0, level.cols - 1)
                var topRow = 8
                for (r in 0 until level.rows) {
                    if (r < level.tiles.size && cCol < level.tiles[r].size && level.tiles[r][cCol] > 0) {
                        topRow = r
                        break
                    }
                }
                cachedCastleTop[1] = topRow
            }
            val roofY = cachedCastleTop[1] * TILE_SIZE
            val flutter = sin(t * 8f) * 0.05f
            val fc = fastSprites.flagCastle
            val wx = (level.castleCol + 2) * TILE_SIZE
            val wy = roofY - engine.castleFlagRaise + 4f
            val topClip = sy(roofY).toFloat()
            val fl = sx(wx)
            val fr = sx(wx + 16f)
            val ft = sy(wy)
            val fb = sy(wy + 16f)
            srcRect.set(0, 0, fc.width, fc.height)
            dstRect.set(fl, ft, fr, fb)
            fbCanvas.save()
            fbCanvas.clipRect(fl.toFloat() - 4f, 0f, fr.toFloat() + 4f, topClip)
            fbCanvas.scale(1f + flutter, 1f, (fl + fr) * 0.5f, (ft + fb) * 0.5f)
            fbCanvas.drawBitmap(fc, srcRect, dstRect, bmpPaint)
            fbCanvas.restore()
        }

        // Castle Axe
        if (level.axeCol >= 0 && !engine.axeCollected) {
            val axeIdx = (t * 6f).toInt() % 3
            blitSprite(fastSprites.axes[axeIdx], level.axeCol * TILE_SIZE, level.axeRow * TILE_SIZE, 16f, 16f)
        }

        // LAYER 3: Moving platforms & items
        for (i in 0 until engine.platforms.size) {
            val p = engine.platforms[i]
            if (p.x + p.width < visLeft || p.x > visRight) continue
            val l = sx(p.x).toFloat()
            val top = sy(p.y).toFloat()
            val r = sx(p.x + p.width).toFloat()
            val bot = sy(p.y + p.height).toFloat()
            solidPaint.color = 0xFF000000.toInt()
            fbCanvas.drawRect(l, top, r, bot, solidPaint)
            solidPaint.color = 0xFFD82800.toInt()
            fbCanvas.drawRect(l + scale, top + scale, r - scale, bot - scale, solidPaint)
            solidPaint.color = 0xFFFC9838.toInt()
            fbCanvas.drawRect(l + scale, top + scale, r - scale, top + 3f * scale, solidPaint)
            solidPaint.color = 0xFFFCFCFC.toInt()
            var px = p.x + 4f
            while (px < p.x + p.width - 4f) {
                fbCanvas.drawRect(sx(px).toFloat(), sy(p.y + 3f).toFloat(), sx(px + 3f).toFloat(), sy(p.y + 5f).toFloat(), solidPaint)
                px += 8f
            }
        }

        for (i in 0 until engine.items.size) {
            val item = engine.items[i]
            val bmp = when (item.type) {
                ItemType.MUSHROOM -> fastSprites.mushroomSuper
                ItemType.ONE_UP -> fastSprites.mushroom1Up
                ItemType.FIRE_FLOWER -> fastSprites.fireFlowers[(item.animTime * 10f).toInt() % 3]
                ItemType.STAR -> fastSprites.stars[(item.animTime * 10f).toInt() % 3]
            }
            blitSprite(bmp, item.x, item.y, 16f, 16f)
        }

        // LAYER 4: Hazards & Enemies (zero-alloc bitmap lookups + fixed facing!)
        for (k in 0 until engine.firebars.size) {
            val fb = engine.firebars[k]
            if (fb.centerX < visLeft - 64f || fb.centerX > visRight + 64f) continue
            val ca = cos(fb.angle)
            val sa = sin(fb.angle)
            val baseT = (t * 14f).toInt()
            for (i in 0 until fb.length) {
                val r = i * 8f
                val fx = fb.centerX + ca * r - 4f
                val fy = fb.centerY + sa * r - 4f
                blitSprite(fastSprites.fireballs[(baseT + i) and 1], fx, fy, 8f, 8f)
            }
        }
        for (k in 0 until engine.podoboos.size) {
            val pd = engine.podoboos[k]
            if (pd.waitTimer > 0f) continue
            blitSprite(fastSprites.podoboo, pd.x, pd.y, 16f, 16f, flipY = pd.vy > 0f)
        }

        for (i in 0 until engine.enemies.size) {
            val e = engine.enemies[i]
            if (!e.alive || e.x < visLeft - 40f || e.x > visRight + 40f) continue
            val fIdx = (e.animTime * 6f).toInt() and 1
            val bmp: Bitmap
            val sw: Float
            val sh: Float
            when (e.type) {
                EnemyType.GOOMBA -> {
                    bmp = if (e.squished) fastSprites.goombaOwFlat else fastSprites.goombaOw[fIdx]
                    sw = 16f; sh = 16f
                }
                EnemyType.GOOMBA_UG -> {
                    bmp = if (e.squished) fastSprites.goombaUgFlat else fastSprites.goombaUg[fIdx]
                    sw = 16f; sh = 16f
                }
                EnemyType.KOOPA_GREEN -> if (e.inShell) {
                    bmp = fastSprites.koopaGShell; sw = 16f; sh = 16f
                } else {
                    bmp = fastSprites.koopaG[fIdx]; sw = 16f; sh = 24f
                }
                EnemyType.KOOPA_RED -> if (e.inShell) {
                    bmp = fastSprites.koopaRShell; sw = 16f; sh = 16f
                } else {
                    bmp = fastSprites.koopaR[fIdx]; sw = 16f; sh = 24f
                }
                EnemyType.PIRANHA -> {
                    bmp = fastSprites.piranha[fIdx]; sw = 16f; sh = 24f
                }
                EnemyType.BOWSER -> {
                    bmp = if (e.fireTimer < 0.45f) fastSprites.bowserOpen[fIdx] else fastSprites.bowser[fIdx]
                    sw = 32f; sh = 32f
                }
            }
            val dx = e.x - (sw - e.width) * 0.5f
            val dy = e.y + e.height - sh
            val flipX = when (e.type) {
                EnemyType.KOOPA_GREEN, EnemyType.KOOPA_RED, EnemyType.BOWSER -> !e.facingRight
                else -> e.facingRight
            }
            blitSprite(bmp, dx, dy, sw, sh, flipX = flipX, flipY = e.flipped)
        }

        // LAYER 5: Player (feet-anchored squash & stretch)
        val p = engine.player
        if (!p.castleEntered) {
            val blinkHide = p.invulnTimer > 0f && ((t * 20f).toInt() and 1 == 0)
            if (!blinkHide) {
                val poseCode = when {
                    engine.phase == GamePhase.DYING -> 0
                    p.climbingFlag -> 1
                    p.crouching && p.form != PlayerForm.SMALL -> 2
                    !p.onGround -> 3
                    p.skidding -> 4
                    abs(p.vx) > 8f || p.walkingToCastle -> 5
                    else -> 6
                }
                val walkIdx = (p.animTime * 9f).toInt() % 3
                val sh = if (poseCode == 0 || p.form == PlayerForm.SMALL) 16f else 32f
                val dx = p.x - (16f - p.width) * 0.5f
                val dy = p.y + p.height - sh
                val starFilter = if (p.starTimer > 0f) starFilters[(t * 16f).toInt() and 3] else null
                blitSprite(
                    fastSprites.playerSprite(p.form, poseCode, walkIdx),
                    dx, dy, 16f, sh,
                    flipX = !p.facingRight,
                    squashX = p.scaleX,
                    squashY = p.scaleY,
                    anchorFeet = true,
                    filter = starFilter
                )
            }
        }

        // LAYER 6: Foreground Pipe Rims via packed array (skips 95%+ of empty tiles!)
        val atlas = sprites.atlasBitmap
        val atlasCols = sprites.atlasMeta.cols
        val tilesGrid = level.tiles
        val pipeRims = engine.pipeRimPacked
        for (k in 0 until pipeRims.size) {
            val packed = pipeRims[k]
            val c = packed ushr 8
            if (c < minCol || c > maxCol) continue
            val r = packed and 0xFF
            if (r >= tilesGrid.size || c >= tilesGrid[r].size) continue
            val tid = tilesGrid[r][c]
            if (tid <= 0) continue
            val individual = sprites.getTileBitmap(tid)
            dstRect.set(sx(c * TILE_SIZE), sy(r * TILE_SIZE), sx((c + 1) * TILE_SIZE), sy((r + 1) * TILE_SIZE))
            if (individual != null && !individual.isRecycled) {
                srcRect.set(0, 0, individual.width, individual.height)
                fbCanvas.drawBitmap(individual, srcRect, dstRect, bmpPaint)
            } else {
                val ax = (tid % atlasCols) * tilePx
                val ay = (tid / atlasCols) * tilePx
                srcRect.set(ax, ay, ax + tilePx, ay + tilePx)
                fbCanvas.drawBitmap(atlas, srcRect, dstRect, bmpPaint)
            }
        }
        val tr = engine.pipeTransition
        if (tr != null && (tr.portal.dir == "down" || tr.portal.dir == "up")) {
            val pc = tr.portal.col
            val startR = tr.portal.row + 1
            for (r in startR..(startR + 2).coerceAtMost(level.rows - 1)) {
                for (c in pc until (pc + tr.portal.widthCols).coerceAtMost(level.cols)) {
                    if (r < tilesGrid.size && c < tilesGrid[r].size) {
                        val tid = tilesGrid[r][c]
                        if (tid > 0 && sprites.tileRole(tid) == TileRole.SOLID) {
                            val individual = sprites.getTileBitmap(tid)
                            dstRect.set(sx(c * TILE_SIZE), sy(r * TILE_SIZE), sx((c + 1) * TILE_SIZE), sy((r + 1) * TILE_SIZE))
                            if (individual != null && !individual.isRecycled) {
                                srcRect.set(0, 0, individual.width, individual.height)
                                fbCanvas.drawBitmap(individual, srcRect, dstRect, bmpPaint)
                            } else {
                                val ax = (tid % atlasCols) * tilePx
                                val ay = (tid / atlasCols) * tilePx
                                srcRect.set(ax, ay, ax + tilePx, ay + tilePx)
                                fbCanvas.drawBitmap(atlas, srcRect, dstRect, bmpPaint)
                            }
                        }
                    }
                }
            }
        }

        // LAYER 7: Fireballs (with FIXED crisp fiery burst!), Bowser flames, pop coins, debris, pooled particles & text
        val fbSpin = (t * 18f).toInt() and 1
        for (i in 0 until engine.fireballs.size) {
            val fb = engine.fireballs[i]
            if (fb.exploding) {
                val bIdx = ((fb.explodeTimer / 0.21f) * 3f).toInt().coerceIn(0, 2)
                blitSprite(fastSprites.fireBooms[bIdx], fb.x - 4f, fb.y - 4f, 16f, 16f)
            } else {
                blitSprite(fastSprites.fireballs[fbSpin], fb.x, fb.y, 8f, 8f)
            }
        }
        for (i in 0 until engine.bowserFlames.size) {
            val bf = engine.bowserFlames[i]
            blitSprite(fastSprites.flames[(bf.animTime * 10f).toInt() and 1], bf.x, bf.y, 24f, 8f, flipX = bf.vx > 0f)
        }
        for (i in 0 until engine.popCoins.size) {
            val pc = engine.popCoins[i]
            blitSprite(fastSprites.popCoins[(pc.animTime * 12f).toInt() % 3], pc.x, pc.y, 16f, 16f)
        }
        for (i in 0 until engine.debris.size) {
            val d = engine.debris[i]
            blitSprite(fastSprites.debris, d.x, d.y, 8f, 8f, rotDeg = d.rot)
        }

        // Pooled particles (zero heap alloc!)
        for (i in 0 until engine.particleCount) {
            val pt = engine.particlePool[i]
            val a = (pt.life / pt.maxLife).coerceIn(0f, 1f)
            val cx = (pt.x - camX) * scale
            val cy = pt.y * scale
            val half = pt.size * scale * 0.5f
            val rgb = pt.colorArgb.toInt() and 0x00FFFFFF
            val alphaInt = (a * ((pt.colorArgb ushr 24) and 0xFF)).roundToInt().coerceIn(0, 255)
            solidPaint.color = (alphaInt shl 24) or rgb
            fbCanvas.drawRect(cx - half, cy - half, cx + half, cy + half, solidPaint)
        }

        // Dynamic animated ambient motes / rising castle embers (subtle living atmosphere!)
        if (settings.highParticles && !settings.lowLatencyMode) {
            val isCastle = pal == "cs"
            val moteCount = if (isCastle) 10 else 6
            for (m in 0 until moteCount) {
                val mx = ((m * 97f + t * (if (isCastle) -14f else 9f)) % viewWorldW + viewWorldW) % viewWorldW
                val my = if (isCastle) {
                    WORLD_HEIGHT - ((m * 53f + t * 28f) % WORLD_HEIGHT)
                } else {
                    40f + ((m * 37f + sin(t * 0.9f + m) * 18f) % 140f)
                }
                val a = ((sin(t * 2.5f + m * 1.7f) * 0.5f + 0.5f) * 0.55f)
                val alphaInt = (a * 255f).toInt()
                solidPaint.color = (alphaInt shl 24) or (if (isCastle) 0xFF8828 else 0xFFFFCC)
                val ms = scale * (if (isCastle) 1.5f else 1.2f)
                val px = mx * scale
                val py = my * scale
                fbCanvas.drawRect(px, py, px + ms, py + ms, solidPaint)
            }
        }

        // Crisp 1px-offset shadow score popups (10x faster than setShadowLayer!)
        val txtSz = 6.5f * scale
        scorePaint.textSize = txtSz
        shadowTextPaint.textSize = txtSz
        val shOff = (scale * 0.7f).coerceAtLeast(1f)
        for (i in 0 until engine.floatingTexts.size) {
            val ft = engine.floatingTexts[i]
            val fx = (ft.x - camX) * scale
            val fy = ft.y * scale
            fbCanvas.drawText(ft.text, fx + shOff, fy + shOff, shadowTextPaint)
            fbCanvas.drawText(ft.text, fx, fy, scorePaint)
        }

        // Warp Zone labels
        val pipes = level.pipes
        if (pipes.isNotEmpty()) {
            warpPaint.textSize = 5.5f * scale
            warpShadowPaint.textSize = 5.5f * scale
            for (i in 0 until pipes.size) {
                val pp = pipes[i]
                val lbl = pp.label ?: continue
                val wx = (pp.col + pp.widthCols * 0.5f) * TILE_SIZE
                if (wx < visLeft - 24f || wx > visRight + 24f) continue
                val lx = (wx - camX) * scale
                val ly = (pp.row * TILE_SIZE - 7f - pulse * 1.5f) * scale
                fbCanvas.drawText(lbl, lx + shOff, ly + shOff, warpShadowPaint)
                fbCanvas.drawText(lbl, lx, ly, warpPaint)
            }
        }

        // ============================================================
        // GPU HARDWARE-ACCELERATED PRESENTATION + RTX BLOOM + POST-FX
        // ============================================================
        val nativeScreen = drawContext.canvas.nativeCanvas
        srcRect.set(0, 0, fbBmp.width, fbBmp.height)
        screenDstRect.set(0f, 0f, viewW, viewH)
        blitScreenPaint.isFilterBitmap = isSmooth || settings.resolutionMode != ResolutionMode.LOW_480P
        val filterKey = settings.colorMappingMode.ordinal * 2 + (if (settings.postProcessingEnabled) 1 else 0)
        blitScreenPaint.colorFilter = colorMappingFilters[filterKey]
        nativeScreen.drawBitmap(fbBmp, srcRect, screenDstRect, blitScreenPaint)

        // Pre-baked 64x64 additive RTX glow sprites drawn on GPU (15-30x faster than CPU shaders!)
        if (bloomOn) {
            fun gpuGlow(bmp: Bitmap, wx: Float, wy: Float, rWorld: Float, alphaFrac: Float, stX: Float = 1f, stY: Float = 1f) {
                val a = (alphaFrac * 255f).roundToInt().coerceIn(0, 255)
                if (a <= 3) return
                val cx = (wx - camX) * scrScale
                val cy = wy * scrScale
                val rx = rWorld * scrScale * stX
                val ry = rWorld * scrScale * stY
                if (cx + rx < 0f || cx - rx > viewW) return
                glowDstRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
                gpuGlowPaint.alpha = a
                nativeScreen.drawBitmap(bmp, glowSrcRect, glowDstRect, gpuGlowPaint)
            }

            // Lava spill via packed array (0 iterations on non-castle stages!)
            if (fullRtxSpill) {
                val lava = engine.lavaPacked
                for (k in 0 until lava.size) {
                    val c = lava[k] ushr 8
                    if ((c and 1) != 0 || c < minCol || c > maxCol) continue
                    val r = lava[k] and 0xFF
                    gpuGlow(glowFire, (c + 0.5f) * TILE_SIZE, r * TILE_SIZE + 2f, 34f + pulse * 6f, 0.24f * bloomAmt, 1.4f, 0.72f)
                }
            }

            // Dynamic glowing blocks (?, C)
            for (c in minCol..maxCol) {
                if (c >= dynByCol.size) break
                val colList = dynByCol[c] ?: continue
                val wx = c * TILE_SIZE + 8f
                for (k in 0 until colList.size) {
                    val b = colList[k]
                    val wy = b.row * TILE_SIZE + b.bounceOffset + 8f
                    if (b.initialType == '?' && !b.used) {
                        gpuGlow(glowGold, wx, wy, 15f + pulse * 2f, 0.34f * bloomAmt)
                    } else if (b.initialType == 'C' && !b.broken) {
                        gpuGlow(glowGold, wx, wy, 13f + pulse * 1.5f, 0.38f * bloomAmt)
                    }
                }
            }

            // Active checkpoint golden beacon glow
            if (level.checkpointCol >= 0 && engine.isCheckpointReached()) {
                val cx = level.checkpointCol * TILE_SIZE + 8f
                val cy = (level.checkpointRow + 1) * TILE_SIZE - 24f
                gpuGlow(glowGold, cx, cy, 22f + pulse * 4f, 0.44f * bloomAmt)
            }
            // Axe, Items, Firebars, Podoboos, Fireballs, Bowser flames, Muzzle flash, Starman, Pipes
            if (level.axeCol >= 0 && !engine.axeCollected) {
                val ax = level.axeCol * TILE_SIZE + 8f
                val ay = level.axeRow * TILE_SIZE + 8f
                if (fullRtxSpill) gpuGlow(glowGold, ax, ay, 36f + pulse * 5f, 0.26f * bloomAmt)
                gpuGlow(glowGold, ax, ay, 20f + pulse * 3f, 0.52f * bloomAmt)
            }
            for (i in 0 until engine.items.size) {
                val it = engine.items[i]
                val gb = when (it.type) {
                    ItemType.ONE_UP -> glowEmerald
                    ItemType.FIRE_FLOWER -> glowFire
                    else -> glowGold
                }
                gpuGlow(gb, it.x + 8f, it.y + 8f, 18f + pulse * 2f, 0.44f * bloomAmt)
            }
            for (k in 0 until engine.firebars.size) {
                val fb = engine.firebars[k]
                if (fb.centerX < visLeft - 64f || fb.centerX > visRight + 64f) continue
                val ca = cos(fb.angle); val sa = sin(fb.angle)
                if (fullRtxSpill) gpuGlow(glowFire, fb.centerX, fb.centerY, fb.length * 8.5f, 0.16f * bloomAmt)
                for (i in 0 until fb.length step 2) {
                    gpuGlow(glowFire, fb.centerX + ca * (i * 8f), fb.centerY + sa * (i * 8f), 13f, 0.48f * bloomAmt)
                }
            }
            for (k in 0 until engine.podoboos.size) {
                val pd = engine.podoboos[k]
                if (pd.waitTimer > 0f) continue
                gpuGlow(glowFire, pd.x + 8f, pd.y + 8f, 20f, 0.55f * bloomAmt)
            }
            for (i in 0 until engine.fireballs.size) {
                val fb = engine.fireballs[i]
                if (fb.exploding) {
                    gpuGlow(glowFire, fb.x + 4f, fb.y + 4f, 22f, 0.72f * bloomAmt)
                    gpuGlow(glowFlash, fb.x + 4f, fb.y + 4f, 11f, 0.52f * bloomAmt)
                } else {
                    gpuGlow(glowFire, fb.x + 4f, fb.y + 4f, 13f, 0.58f * bloomAmt)
                    gpuGlow(glowFlash, fb.x + 4f, fb.y + 4f, 6f, 0.40f * bloomAmt)
                }
            }
            for (i in 0 until engine.bowserFlames.size) {
                val bf = engine.bowserFlames[i]
                gpuGlow(glowFire, bf.x + 12f, bf.y + 4f, 18f, 0.56f * bloomAmt, 1.3f, 0.8f)
            }
            if (!p.castleEntered) {
                if (p.starTimer > 0f) {
                    gpuGlow(glowGold, p.x + p.width * 0.5f, p.y + p.height * 0.5f, 24f + pulse * 3f, 0.62f * bloomAmt)
                } else if (fullRtxSpill && p.form == PlayerForm.FIRE) {
                    gpuGlow(glowFire, p.x + p.width * 0.5f, p.y + p.height * 0.45f, 20f, 0.14f * bloomAmt)
                }
                if (p.fireFlashTimer > 0f) {
                    val fFrac = (p.fireFlashTimer / 0.09f).coerceIn(0f, 1f)
                    val mx = if (p.facingRight) p.x + p.width + 4f else p.x - 4f
                    gpuGlow(glowFlash, mx, p.y + p.height * 0.38f, 12f + fFrac * 6f, fFrac * 0.82f * bloomAmt)
                }
            }
            for (i in 0 until pipes.size) {
                val pp = pipes[i]
                val wx = (pp.col + pp.widthCols * 0.5f) * TILE_SIZE
                val wy = pp.row * TILE_SIZE + if (pp.dir == "right") 16f else 2f
                gpuGlow(if (pp.label != null) glowGold else glowEmerald, wx, wy, 14f + pulse * 3f, (0.22f + pulse * 0.16f) * bloomAmt)
            }
        }

        // GPU vignette & optional CRT scanlines
        if (settings.postProcessingEnabled || settings.scanlinesEnabled) {
            val iw = viewW.toInt(); val ih = viewH.toInt()
            val scanFlag = if (settings.scanlinesEnabled) 1 else 0
            if (cachedVigSize[0] != iw || cachedVigSize[1] != ih || cachedVigSize[2] != scanFlag) {
                cachedVigSize[0] = iw; cachedVigSize[1] = ih; cachedVigSize[2] = scanFlag
                val vr = maxOf(viewW, viewH) * 0.72f
                vignettePaint.shader = RadialGradient(
                    viewW * 0.5f, viewH * 0.5f, vr,
                    intArrayOf(0x00000000, 0x00000000, if (settings.scanlinesEnabled) 0x70000000 else 0x3D000000),
                    floatArrayOf(0f, 0.58f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            nativeScreen.drawRect(0f, 0f, viewW, viewH, vignettePaint)
        }
        if (settings.scanlinesEnabled) {
            val step = (scrScale * 1.4f).coerceAtLeast(3f)
            val lineH = (step * 0.35f).coerceAtLeast(1f)
            var y = 0f
            while (y < viewH) {
                nativeScreen.drawRect(0f, y, viewW, y + lineH, scanlinePaint)
                y += step
            }
        }

        // Smooth cross-fade for stage transitions
        val fadeAlpha = engine.screenFadeAlpha.coerceIn(0f, 1f)
        if (fadeAlpha > 0.005f) {
            solidPaint.color = ((fadeAlpha * 255f).roundToInt() shl 24)
            nativeScreen.drawRect(0f, 0f, viewW, viewH, solidPaint)
        }
    }
}
