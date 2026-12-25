package com.example.game

import android.content.Context
import org.json.JSONObject

object LevelLoader {
    val WORLD_FILES = listOf(
        "levels/level_1_1.json",       // 0: World 1-1
        "levels/level_1_2.json",       // 1: World 1-2 (+ Warp Zone!)
        "levels/level_1_3.json",       // 2: World 1-3
        "levels/level_1_4.json",       // 3: World 1-4 (Bowser Castle)
        "levels/level_1_1_bonus.json", // 4: 1-1 Bonus Underground Room
        "levels/level_1_2_bonus.json"  // 5: 1-2 Bonus Underground Room
    )

    fun loadLevel(context: Context, index: Int): LevelData {
        val safeIdx = index.coerceIn(0, WORLD_FILES.lastIndex)
        val raw = context.assets.open(WORLD_FILES[safeIdx]).bufferedReader().use { it.readText() }
        val json = JSONObject(raw)

        val gridJson = json.getJSONArray("grid")
        val grid = List(gridJson.length()) { i -> gridJson.getString(i) }

        val tilesJson = json.getJSONArray("tiles")
        val tiles = List(tilesJson.length()) { r ->
            val rowArr = tilesJson.getJSONArray(r)
            IntArray(rowArr.length()) { c -> rowArr.getInt(c) }
        }

        val blockItems = mutableMapOf<String, String>()
        json.optJSONObject("blockItems")?.let { obj ->
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                blockItems[k] = obj.getString(k)
            }
        }

        val enemies = mutableListOf<EnemySpawn>()
        json.optJSONArray("enemies")?.let { arr ->
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                val type = when (e.getString("type")) {
                    "goomba" -> EnemyType.GOOMBA
                    "goomba_ug" -> EnemyType.GOOMBA_UG
                    "koopa_g" -> EnemyType.KOOPA_GREEN
                    "koopa_r" -> EnemyType.KOOPA_RED
                    "piranha" -> EnemyType.PIRANHA
                    "bowser" -> EnemyType.BOWSER
                    else -> EnemyType.GOOMBA
                }
                enemies.add(EnemySpawn(type, e.getDouble("col").toFloat(), e.getDouble("row").toFloat()))
            }
        }

        val platforms = mutableListOf<PlatformSpawn>()
        json.optJSONArray("platforms")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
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
        json.optJSONArray("firebars")?.let { arr ->
            for (i in 0 until arr.length()) {
                val fb = arr.getJSONObject(i)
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
        json.optJSONArray("podoboos")?.let { arr ->
            for (i in 0 until arr.length()) {
                val pd = arr.getJSONObject(i)
                podoboos.add(
                    PodobooSpawn(
                        col = pd.getInt("col"),
                        baseRow = pd.getInt("baseRow"),
                        jumpHeightTiles = pd.optDouble("jumpHeight", 7.0).toFloat()
                    )
                )
            }
        }

        val pipes = mutableListOf<PipePortal>()
        json.optJSONArray("pipes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val pp = arr.getJSONObject(i)
                pipes.add(
                    PipePortal(
                        col = pp.getInt("col"),
                        row = pp.getInt("row"),
                        widthCols = pp.optInt("widthCols", 2),
                        dir = pp.optString("dir", "down"),
                        targetLevel = pp.getInt("targetLevel"),
                        spawnCol = pp.getInt("spawnCol"),
                        spawnRow = pp.getInt("spawnRow"),
                        exitFromPipe = pp.optBoolean("exitFromPipe", false),
                        label = if (pp.has("label")) pp.getString("label") else null
                    )
                )
            }
        }

        val goalType = when (json.optString("goalType", "flag")) {
            "pipe" -> GoalType.PIPE
            "axe" -> GoalType.AXE
            "none" -> GoalType.NONE
            else -> GoalType.FLAG
        }

        val skyHex = json.getString("skyColor")
        val skyInt = runCatching { android.graphics.Color.parseColor(skyHex) }.getOrDefault(0xFF5C94FC.toInt())

        return LevelData(
            id = json.getString("id"),
            title = json.getString("title"),
            palette = json.getString("palette"),
            skyColorHex = skyHex,
            skyColorInt = skyInt,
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
            tiles = tiles,
            blockItems = blockItems,
            enemies = enemies,
            platforms = platforms,
            firebars = firebars,
            podoboos = podoboos,
            pipes = pipes,
            checkpointCol = json.optInt("checkpointCol", -1),
            checkpointRow = json.optInt("checkpointRow", -1)
        )
    }
}
