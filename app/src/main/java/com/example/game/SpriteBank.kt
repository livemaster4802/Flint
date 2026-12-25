package com.example.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONObject

class SpriteBank(private val context: Context) {
    private val bmpCache = HashMap<String, Bitmap>(160)
    private val imgCache = HashMap<String, ImageBitmap>(32)

    private val opts = BitmapFactory.Options().apply {
        inScaled = false
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inPremultiplied = true
    }

    lateinit var atlasBitmap: Bitmap
        private set
    lateinit var atlasMeta: TileAtlasMeta
        private set
    private var fastTileRoles: Array<TileRole> = emptyArray()
    private var tileBitmaps: Array<Bitmap?> = emptyArray()

    // Direct O(1) cached bitmap lookups for zero String allocation in GameCanvas
    @Volatile var loaded: Boolean = false
        private set

    fun raw(path: String): Bitmap {
        return synchronized(bmpCache) {
            bmpCache.getOrPut(path) {
                context.assets.open(path).use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                        ?: error("Missing sprite asset: $path")
                }
            }
        }
    }

    fun rawSprite(name: String): Bitmap = raw("sprites/$name.png")

    fun getTileBitmap(tileId: Int): Bitmap? {
        val arr = tileBitmaps
        if (tileId <= 0 || tileId >= arr.size) return null
        return arr[tileId]
    }

    fun get(path: String): ImageBitmap {
        return imgCache.getOrPut(path) { raw(path).asImageBitmap() }
    }

    fun sprite(name: String): ImageBitmap = get("sprites/$name.png")

    fun tileRole(tileId: Int): TileRole {
        val arr = fastTileRoles
        if (tileId <= 0 || tileId >= arr.size) return TileRole.AIR
        return arr[tileId]
    }

    /**
     * Loads individual per-block tile PNGs from assets/tiles/, unified fallback atlas,
     * and all sprite sheets while reporting real progress to the Loading Screen.
     */
    fun preloadAll(onProgress: (progress: Float, label: String) -> Unit = { _, _ -> }) {
        onProgress(0.05f, "LOADING TILE INDEX...")
        atlasBitmap = raw("atlas/tiles_atlas.png")
        val metaRaw = context.assets.open("atlas/tiles_meta.json").bufferedReader().use { it.readText() }
        val metaJson = JSONObject(metaRaw)
        val rolesJson = metaJson.getJSONArray("roles")
        val roles = Array(rolesJson.length()) { i -> TileRole.fromString(rolesJson.getString(i)) }
        fastTileRoles = roles
        val count = metaJson.getInt("count")
        atlasMeta = TileAtlasMeta(
            cols = metaJson.getInt("cols"),
            count = count,
            roles = roles.toList(),
            tilePx = metaJson.optInt("tilePx", 32)
        )

        // Load every separated individual per-block PNG extracted from the world images
        val tilesArr = arrayOfNulls<Bitmap>(count)
        runCatching {
            val idxRaw = context.assets.open("tiles/tiles_index.json").bufferedReader().use { it.readText() }
            val idxJson = JSONObject(idxRaw).getJSONObject("tiles")
            val keys = idxJson.keys()
            var done = 0
            val total = idxJson.length().coerceAtLeast(1)
            while (keys.hasNext()) {
                val key = keys.next()
                val tid = key.toIntOrNull() ?: continue
                if (tid in 1 until count) {
                    val file = idxJson.getJSONObject(key).getString("file")
                    tilesArr[tid] = raw("tiles/$file")
                }
                done++
                if (done % 12 == 0 || done == total) {
                    onProgress(0.08f + 0.34f * (done.toFloat() / total), "LOADING WORLD BLOCKS ($done/$total)...")
                }
            }
        }
        tileBitmaps = tilesArr

        onProgress(0.45f, "LOADING OBJECT SPRITES...")
        val core = listOf(
            "title_logo",
            "flag_green", "flag_castle",
            "checkpoint_off", "checkpoint_on",
            "mushroom_super", "mushroom_1up",
            "fire_flower_1", "fire_flower_2", "fire_flower_3",
            "star_1", "star_2", "star_3",
            "coin_1", "coin_2", "coin_3", "coin_4",
            "pop_coin_1", "pop_coin_2", "pop_coin_3",
            "axe_1", "axe_2", "axe_3",
            "goomba_ow_1", "goomba_ow_2", "goomba_ow_flat",
            "goomba_ug_1", "goomba_ug_2", "goomba_ug_flat",
            "koopa_g_1", "koopa_g_2", "koopa_g_shell",
            "koopa_r_1", "koopa_r_2", "koopa_r_shell",
            "piranha_1", "piranha_2",
            "bowser_1", "bowser_2", "bowser_open1", "bowser_open2",
            "flame_1", "flame_2", "podoboo",
            "fireball", "fireball_2",
            "fire_boom1", "fire_boom2", "fire_boom3"
        )
        for (i in core.indices) {
            rawSprite(core[i])
        }

        onProgress(0.60f, "LOADING BLOCK TEXTURES...")
        for (pal in listOf("ow", "ug", "cs")) {
            for (n in listOf("qblock_${pal}_1", "qblock_${pal}_2", "qblock_${pal}_3", "empty_$pal", "brick_$pal", "debris_$pal")) {
                rawSprite(n)
            }
        }

        onProgress(0.72f, "LOADING CHARACTERS...")
        for (char in listOf("mario", "luigi")) {
            for (sz in listOf("small", "big", "fire")) {
                val poses = if (sz == "small") {
                    listOf("idle", "walk1", "walk2", "walk3", "skid", "jump", "die", "climb")
                } else {
                    listOf("idle", "walk1", "walk2", "walk3", "skid", "jump", "crouch", "climb")
                }
                for (pose in poses) rawSprite("${char}_${sz}_$pose")
            }
        }
        loaded = true
        onProgress(0.80f, "PREPARING WORLD MAP...")
    }
}
