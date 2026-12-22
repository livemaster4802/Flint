package com.example.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

class SpriteBank(private val context: Context) {
    private val cache = mutableMapOf<String, ImageBitmap>()
    private val opts = BitmapFactory.Options().apply {
        inScaled = false
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }

    fun get(path: String): ImageBitmap {
        return cache.getOrPut(path) {
            context.assets.open(path).use { stream ->
                val bmp = BitmapFactory.decodeStream(stream, null, opts)
                    ?: error("Missing sprite asset: $path")
                bmp.asImageBitmap()
            }
        }
    }

    fun sprite(name: String): ImageBitmap = get("sprites/$name.png")

    fun preloadCore() {
        val core = listOf(
            "title_logo",
            "flag_green",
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
        core.forEach { sprite(it) }
        for (pal in listOf("ow", "ug", "cs")) {
            for (n in listOf("qblock_${pal}_1", "qblock_${pal}_2", "qblock_${pal}_3", "empty_$pal", "brick_$pal", "debris_$pal")) {
                sprite(n)
            }
        }
        for (char in listOf("mario", "luigi")) {
            for (sz in listOf("small", "big", "fire")) {
                val poses = if (sz == "small") {
                    listOf("idle", "walk1", "walk2", "walk3", "skid", "jump", "die", "climb")
                } else {
                    listOf("idle", "walk1", "walk2", "walk3", "skid", "jump", "crouch", "climb")
                }
                poses.forEach { sprite("${char}_${sz}_${it}") }
            }
        }
    }

    fun clearLevels() {
        cache.keys.removeAll { it.startsWith("levels/") }
    }
}
