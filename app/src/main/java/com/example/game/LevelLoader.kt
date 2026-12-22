package com.example.game

import android.content.Context
import org.json.JSONObject

object LevelLoader {
    val WORLD_FILES = listOf(
        "levels/level_1_1.json",
        "levels/level_1_2.json",
        "levels/level_1_3.json",
        "levels/level_1_4.json"
    )

    fun loadLevel(context: Context, index: Int): LevelData {
        val safeIdx = index.coerceIn(0, WORLD_FILES.lastIndex)
        val raw = context.assets.open(WORLD_FILES[safeIdx]).bufferedReader().use { it.readText() }
        val json = JSONObject(raw)

        val gridJson = json.getJSONArray("grid")
        val grid = List(gridJson.length()) { i -> gridJson.getString(i) }

        val blockItems = mutableMapOf<String, String>()
        val itemsObj = json.optJSONObject("blockItems")
        if (itemsObj != null) {
            val keys = itemsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                blockItems[k] = itemsObj.getString(k)
            }
        }

        val enemies = mutableListOf<EnemySpawn>()
        val enemiesArr = json.optJSONArray("enemies")
        if (enemiesArr != null) {
            for (i in 0 until enemiesArr.length()) {
                val e = enemiesArr.getJSONObject(i)
                val type = when (e.getString("type")) {
                    "goomba" -> EnemyType.GOOMBA
                    "goomba_ug" -> EnemyType.GOOMBA_UG
                    "koopa_g" -> EnemyType.KOOPA_GREEN
                    "koopa_r" -> EnemyType.KOOPA_RED
                    "piranha" -> EnemyType.PIRANHA
                    "bowser" -> EnemyType.BOWSER
                    else -> EnemyType.GOOMBA
                }
                enemies.add(
                    EnemySpawn(
                        type = type,
                        col = e.getDouble("col").toFloat(),
                        row = e.getDouble("row").toFloat()
                    )
                )
            }
        }

        val platforms = mutableListOf<PlatformSpawn>()
        val platArr = json.optJSONArray("platforms")
        if (platArr != null) {
            for (i in 0 until platArr.length()) {
                val p = platArr.getJSONObject(i)
                val xCol = p.getDouble("x").toFloat()
                val yRow = p.getDouble("y").toFloat()
                platforms.add(
                    PlatformSpawn(
                        xCol = xCol,
                        yRow = yRow,
                        widthTiles = p.optInt("w", 3),
                        minXCol = p.optDouble("minX", xCol.toDouble()).toFloat(),
                        maxXCol = p.optDouble("maxX", xCol.toDouble()).toFloat(),
                        minYRow = p.optDouble("minY", yRow.toDouble()).toFloat(),
                        maxYRow = p.optDouble("maxY", yRow.toDouble()).toFloat(),
                        vxTiles = p.optDouble("vx", 0.0).toFloat(),
                        vyTiles = p.optDouble("vy", 0.0).toFloat()
                    )
                )
            }
        }

        val firebars = mutableListOf<FirebarSpawn>()
        val fbArr = json.optJSONArray("firebars")
        if (fbArr != null) {
            for (i in 0 until fbArr.length()) {
                val fb = fbArr.getJSONObject(i)
                firebars.add(
                    FirebarSpawn(
                        col = fb.getInt("col"),
                        row = fb.getInt("row"),
                        length = fb.optInt("length", 6),
                        speed = fb.optDouble("speed", 1.6).toFloat()
                    )
                )
            }
        }

        val podoboos = mutableListOf<PodobooSpawn>()
        val podArr = json.optJSONArray("podoboos")
        if (podArr != null) {
            for (i in 0 until podArr.length()) {
                val pd = podArr.getJSONObject(i)
                podoboos.add(
                    PodobooSpawn(
                        col = pd.getInt("col"),
                        baseRow = pd.getInt("baseRow"),
                        jumpHeightTiles = pd.optDouble("jumpHeight", 7.0).toFloat()
                    )
                )
            }
        }

        val goalType = when (json.optString("goalType", "flag")) {
            "pipe" -> GoalType.PIPE
            "axe" -> GoalType.AXE
            else -> GoalType.FLAG
        }

        return LevelData(
            id = json.getString("id"),
            title = json.getString("title"),
            palette = json.getString("palette"),
            bgImagePath = json.getString("bgImage"),
            skyColorHex = json.getString("skyColor"),
            cols = json.getInt("cols"),
            rows = json.getInt("rows"),
            timeLimit = json.getInt("timeLimit"),
            spawnCol = json.getInt("spawnCol"),
            spawnRow = json.getInt("spawnRow"),
            flagCol = json.optInt("flagCol", -1),
            castleCol = json.optInt("castleCol", -1),
            axeCol = json.optInt("axeCol", -1),
            axeRow = json.optInt("axeRow", -1),
            bridgeColStart = json.optInt("bridgeColStart", -1),
            bridgeColEnd = json.optInt("bridgeColEnd", -1),
            bridgeRow = json.optInt("bridgeRow", -1),
            goalType = goalType,
            grid = grid,
            blockItems = blockItems,
            enemies = enemies,
            platforms = platforms,
            firebars = firebars,
            podoboos = podoboos
        )
    }
}
