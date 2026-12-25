package com.example.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

internal const val INV_TILE_SIZE = 1f / TILE_SIZE
internal const val MAX_PARTICLES = 160

internal fun fastFloor(v: Float): Int {
    val i = v.toInt()
    return if (v < i.toFloat()) i - 1 else i
}

internal fun <T> MutableList<T>.swapRemoveAt(index: Int) {
    val last = size - 1
    if (index != last) {
        set(index, get(last))
    }
    removeAt(last)
}

class MarioEngine(
    internal val audio: GameAudio,
    val music: ChiptuneMusic,
    private val onScoreChanged: (Int) -> Unit
) {
    var phase: GamePhase = GamePhase.TITLE
    var character: PlayerCharacter = PlayerCharacter.MARIO
    var levelIndex: Int = 0
    lateinit var level: LevelData
        private set
    val hasLevel: Boolean get() = ::level.isInitialized

    // Cached flat spatial structures (zero Long boxing, zero HashMap lookups!)
    var levelCols: Int = 0
        private set
    var levelRows: Int = 0
        private set
    var levelPxWidth: Float = 0f
        private set
    private var tileChars = ByteArray(0)
    private var solidMap = BooleanArray(0)
    private var dynGrid: Array<DynamicBlock?> = emptyArray()
    val dynList = ArrayList<DynamicBlock>(128)
    var dynByCol: Array<ArrayList<DynamicBlock>?> = emptyArray()
        private set
    // Packed (col shl 8) or row arrays so render passes skip 95%+ of empty tiles
    var pipeRimPacked = IntArray(0)
        private set
    var lavaPacked = IntArray(0)
        private set
    // Incremented whenever a static tile chunk needs invalidation (e.g. level reload)
    var levelLoadToken: Int = 0
        private set

    val player = Player()
    var cameraX: Float = 0f
    var viewportWidth: Float = 426f

    var score: Int = 0
    var highScore: Int = 0
    var coins: Int = 0
    var lives: Int = 3
    var timeLeft: Float = 400f
    var warningPlayed: Boolean = false
    var worldTime: Float = 0f
    var highParticles: Boolean = true

    // Dynamic world state (contiguous ArrayLists with swap-remove)
    val enemies = ArrayList<Enemy>(48)
    val items = ArrayList<ActiveItem>(16)
    val fireballs = ArrayList<Fireball>(8)
    val bowserFlames = ArrayList<BowserFlame>(8)
    val platforms = ArrayList<MovingPlatform>(16)
    val firebars = ArrayList<Firebar>(16)
    val podoboos = ArrayList<Podoboo>(16)
    val debris = ArrayList<BrickDebris>(32)
    val popCoins = ArrayList<PopCoin>(16)
    val floatingTexts = ArrayList<FloatingText>(24)

    // Pre-allocated zero-allocation particle object pool
    val particlePool = Array(MAX_PARTICLES) { Particle() }
    var particleCount: Int = 0

    // Pipe & Warp Zone transition
    var pipeTransition: PipeTransition? = null
    private var lastParentLevelIndex: Int = 0

    // Overworld Map transition between levels!
    var overworldFromStage: Int = 0
    var overworldToStage: Int = 0
    var overworldProgress: Float = 0f
    var overworldHoldTimer: Float = 0f
    var overworldFadeOut: Boolean = false
    var unlockedMaxStage: Int = 0
    private var pendingSpawnCol: Int? = null
    private var pendingSpawnRow: Int? = null

    // Mid-level checkpoint state
    var checkpointActive: Boolean = false
        private set
    var checkpointLevelIdx: Int = -1
        private set
    var checkpointCol: Int = -1
        private set
    var checkpointRow: Int = -1
        private set
    var checkpointAnimTimer: Float = 0f
        private set

    fun clearCheckpoint() {
        checkpointActive = false
        checkpointLevelIdx = -1
        checkpointCol = -1
        checkpointRow = -1
        checkpointAnimTimer = 0f
    }

    fun isCheckpointReached(): Boolean =
        checkpointActive && checkpointLevelIdx == levelIndex && level.checkpointCol >= 0

    // Goal animations
    var flagY: Float = 48f
    var castleFlagRaise: Float = 0f
    var fireworksRemaining: Int = 0
    var fireworkTimer: Float = 0f
    var axeCollected: Boolean = false
    var bridgeCollapseTimer: Float = 0f
    var bridgeCollapseCol: Int = 0
    var stageClearTimer: Float = 0f
    var flagBottomPauseTimer: Float = 0f
    var clearPostFireworkTimer: Float = 0f
    var screenFadeAlpha: Float = 0f
    var deathTimer: Float = 0f
    var introTimer: Float = 0f
    var bannerText: String = ""
    var toastText: String = ""
    var toastTimer: Float = 0f
    private var wasOnGroundLastFrame: Boolean = false

    fun spawnParticle(x: Float, y: Float, vx: Float, vy: Float, colorArgb: Long, size: Float, life: Float) {
        if (particleCount >= MAX_PARTICLES) return
        val pt = particlePool[particleCount++]
        pt.x = x
        pt.y = y
        pt.vx = vx
        pt.vy = vy
        pt.colorArgb = colorArgb
        pt.size = size
        pt.life = life
        pt.maxLife = life
    }

    fun getDynamicBlock(col: Int, row: Int): DynamicBlock? {
        if (col < 0 || col >= levelCols || row < 0 || row >= levelRows) return null
        return dynGrid[row * levelCols + col]
    }

    fun startNewGame(
        selectedChar: PlayerCharacter,
        startLevelIdx: Int,
        firstLevel: LevelData,
        savedHighScore: Int
    ) {
        character = selectedChar
        levelIndex = startLevelIdx
        lastParentLevelIndex = startLevelIdx
        unlockedMaxStage = max(unlockedMaxStage, startLevelIdx.coerceIn(0, 3))
        score = 0
        coins = 0
        lives = 3
        highScore = savedHighScore
        clearCheckpoint()
        player.form = PlayerForm.SMALL
        loadLevel(firstLevel, keepForm = false, preserveTimer = false)
        // Brief scenic World 1 Overworld opening showing starting node before launching stage!
        beginOverworldTransition(
            fromStage = startLevelIdx.coerceIn(0, 3),
            toStage = startLevelIdx.coerceIn(0, 3),
            skipWalk = true
        )
    }

    fun beginOverworldTransition(
        fromStage: Int,
        toStage: Int,
        spawnCol: Int? = null,
        spawnRow: Int? = null,
        skipWalk: Boolean = false
    ) {
        val safeFrom = fromStage.coerceIn(0, 3)
        val safeTo = toStage.coerceIn(0, 3)
        overworldFromStage = safeFrom
        overworldToStage = safeTo
        overworldProgress = if (skipWalk || safeFrom == safeTo) 1f else 0f
        overworldHoldTimer = if (skipWalk) 0.15f else 0f
        overworldFadeOut = false
        screenFadeAlpha = 0f
        pendingSpawnCol = spawnCol
        pendingSpawnRow = spawnRow
        unlockedMaxStage = max(unlockedMaxStage, safeTo)
        phase = GamePhase.OVERWORLD_MAP
        syncMusic()
    }

    fun enterOverworldStage(stageIdx: Int, loadLevelByIndex: (Int) -> LevelData?) {
        val target = stageIdx.coerceIn(0, 3)
        val lvl = loadLevelByIndex(target) ?: return
        levelIndex = target
        lastParentLevelIndex = target
        clearCheckpoint()
        loadLevel(
            data = lvl,
            keepForm = true,
            preserveTimer = false,
            overrideSpawnCol = if (target == overworldToStage) pendingSpawnCol else null,
            overrideSpawnRow = if (target == overworldToStage) pendingSpawnRow else null
        )
        pendingSpawnCol = null
        pendingSpawnRow = null
        screenFadeAlpha = 0f
        phase = GamePhase.INTRO
        introTimer = 1.25f
        audio.play(Sfx.COIN, gain = 0.65f, rate = 1.15f)
        syncMusic()
    }

    fun loadLevel(
        data: LevelData,
        keepForm: Boolean = true,
        preserveTimer: Boolean = false,
        overrideSpawnCol: Int? = null,
        overrideSpawnRow: Int? = null,
        exitFromPipe: Boolean = false
    ) {
        level = data
        levelCols = data.cols
        levelRows = data.rows
        levelPxWidth = data.cols * TILE_SIZE
        levelLoadToken++

        val totalCells = data.cols * data.rows
        if (tileChars.size != totalCells) tileChars = ByteArray(totalCells)
        if (solidMap.size != totalCells) solidMap = BooleanArray(totalCells)
        dynGrid = arrayOfNulls(totalCells)
        dynList.clear()
        dynByCol = arrayOfNulls(data.cols)

        val preservedForm = if (keepForm) player.form else PlayerForm.SMALL
        val sc = overrideSpawnCol ?: data.spawnCol
        val sr = overrideSpawnRow ?: data.spawnRow

        player.apply {
            x = sc * TILE_SIZE + 2f
            y = (sr + 1) * TILE_SIZE - if (preservedForm == PlayerForm.SMALL) 15f else 28f
            vx = 0f
            vy = 0f
            facingRight = true
            onGround = false
            crouching = false
            form = preservedForm
            invulnTimer = 0f
            starTimer = 0f
            growTimer = 0f
            fireCooldown = 0f
            fireBufferTimer = 0f
            fireFlashTimer = 0f
            coyoteTimer = 0f
            jumpBufferTimer = 0f
            scaleX = 1f
            scaleY = 1f
            stompCombo = 0
            climbingFlag = false
            hoppingOffFlag = false
            walkingToCastle = false
            castleEntered = false
            skidding = false
            ridingPlatformIndex = -1
        }
        val maxScroll = max(0f, levelPxWidth - viewportWidth)
        cameraX = (player.x - viewportWidth * 0.36f).coerceIn(0f, maxScroll)

        if (!preserveTimer) {
            timeLeft = data.timeLimit.toFloat()
            warningPlayed = false
        }

        flagY = 3.0f * TILE_SIZE
        castleFlagRaise = 0f
        fireworksRemaining = 0
        fireworkTimer = 0f
        axeCollected = false
        bridgeCollapseTimer = 0f
        bridgeCollapseCol = data.bridgeColEnd
        stageClearTimer = 0f
        flagBottomPauseTimer = 0f
        clearPostFireworkTimer = 0f
        screenFadeAlpha = 0f
        deathTimer = 0f
        bannerText = ""

        if (exitFromPipe) {
            val pipeCenterX = (sc + 1) * TILE_SIZE - player.width * 0.5f
            val pipeTopY = sr * TILE_SIZE
            player.x = pipeCenterX
            player.y = pipeTopY + 4f
            pipeTransition = PipeTransition(
                portal = PipePortal(sc, sr, 2, "up", levelIndex, sc, sr, true),
                timer = 0f,
                entering = false,
                startX = pipeCenterX,
                startY = pipeTopY + 4f
            )
            phase = GamePhase.PIPE_TRANSITION
            audio.play(Sfx.PIPE)
        } else {
            pipeTransition = null
        }

        val lavaTemp = ArrayList<Int>(64)

        for (r in 0 until data.rows) {
            val rowStr = data.grid[r]
            val rowOff = r * data.cols
            for (c in 0 until data.cols) {
                val ch = rowStr[c]
                val cell = rowOff + c
                tileChars[cell] = ch.code.toByte()
                val solid = ch == '#' || ch == 'B' || ch == '?' || ch == 'D'
                solidMap[cell] = solid
                if (ch == 'B' || ch == '?' || ch == 'H' || ch == 'C' || ch == 'D') {
                    val content = data.blockItems["$c,$r"] ?: "coin"
                    val dyn = DynamicBlock(
                        col = c,
                        row = r,
                        initialType = ch,
                        itemContent = content
                    )
                    dynGrid[cell] = dyn
                    dynList.add(dyn)
                    var colList = dynByCol[c]
                    if (colList == null) {
                        colList = ArrayList(4)
                        dynByCol[c] = colList
                    }
                    colList.add(dyn)
                }
                if (ch == 'L') {
                    lavaTemp.add((c shl 8) or r)
                }
            }
        }
        lavaPacked = IntArray(lavaTemp.size) { lavaTemp[it] }
        pipeRimPacked = IntArray(0)

        enemies.clear()
        for (i in 0 until data.enemies.size) {
            val sp = data.enemies[i]
            val ex = sp.col * TILE_SIZE
            val ey = when (sp.type) {
                EnemyType.BOWSER -> sp.row * TILE_SIZE - 12f
                EnemyType.KOOPA_GREEN, EnemyType.KOOPA_RED -> (sp.row + 1) * TILE_SIZE - 22f
                EnemyType.PIRANHA -> sp.row * TILE_SIZE
                else -> (sp.row + 1) * TILE_SIZE - 14f
            }
            val speed = when (sp.type) {
                EnemyType.BOWSER -> -20f
                EnemyType.PIRANHA -> 0f
                else -> -29f
            }
            enemies.add(
                Enemy(
                    type = sp.type,
                    x = ex,
                    y = ey,
                    vx = speed,
                    baseY = ey,
                    piranhaPhase = (sp.col % 4f) * 1.1f,
                    patrolMinX = max(0f, ex - 56f),
                    patrolMaxX = min(levelPxWidth - 32f, ex + 48f)
                )
            )
        }

        platforms.clear()
        for (i in 0 until data.platforms.size) {
            val p = data.platforms[i]
            platforms.add(
                MovingPlatform(
                    x = p.xCol * TILE_SIZE,
                    y = p.yRow * TILE_SIZE,
                    widthTiles = p.widthTiles,
                    minX = p.minXCol * TILE_SIZE,
                    maxX = p.maxXCol * TILE_SIZE,
                    minY = p.minYRow * TILE_SIZE,
                    maxY = p.maxYRow * TILE_SIZE,
                    vx = p.vxTiles * TILE_SIZE,
                    vy = p.vyTiles * TILE_SIZE
                )
            )
        }

        firebars.clear()
        for (i in 0 until data.firebars.size) {
            val fb = data.firebars[i]
            firebars.add(Firebar(fb.col * TILE_SIZE + 8f, fb.row * TILE_SIZE + 8f, fb.length, fb.speed))
        }

        podoboos.clear()
        for (i in 0 until data.podoboos.size) {
            val pd = data.podoboos[i]
            podoboos.add(Podoboo(pd.col * TILE_SIZE, pd.baseRow * TILE_SIZE, pd.jumpHeightTiles * TILE_SIZE, waitTimer = 0.6f + i * 0.9f))
        }

        items.clear()
        fireballs.clear()
        bowserFlames.clear()
        debris.clear()
        particleCount = 0
        popCoins.clear()
        floatingTexts.clear()
        syncMusic()
    }

    fun indexPipeRims(sprites: SpriteBank) {
        val tiles = level.tiles
        val temp = ArrayList<Int>(48)
        for (r in 0 until levelRows) {
            if (r >= tiles.size) continue
            val row = tiles[r]
            for (c in 0 until min(levelCols, row.size)) {
                val tid = row[c]
                if (tid <= 0) continue
                val role = sprites.tileRole(tid)
                if (role == TileRole.PIPE_TOP || role == TileRole.PIPE_HORIZ) {
                    temp.add((c shl 8) or r)
                }
            }
        }
        pipeRimPacked = IntArray(temp.size) { temp[it] }
    }

    fun syncMusic() {
        val nextTrack = when (phase) {
            GamePhase.OVERWORLD_MAP -> MusicTrack.OVERWORLD_MAP
            GamePhase.TITLE, GamePhase.PAUSED, GamePhase.DYING, GamePhase.GAME_OVER,
            GamePhase.TIME_UP, GamePhase.STAGE_CLEAR, GamePhase.WORLD_CLEAR, GamePhase.INTRO -> {
                MusicTrack.NONE
            }
            GamePhase.PLAYING, GamePhase.PIPE_TRANSITION -> {
                when {
                    player.starTimer > 0f -> MusicTrack.STARMAN
                    level.palette == "cs" -> MusicTrack.CASTLE
                    level.palette == "ug" -> MusicTrack.UNDERGROUND
                    else -> MusicTrack.OVERWORLD
                }
            }
        }
        if (music.hurryUp != warningPlayed) music.hurryUp = warningPlayed
        if (music.track != nextTrack) music.track = nextTrack
    }

    fun showToast(msg: String) {
        toastText = msg
        toastTimer = 2.0f
    }

    fun step(
        dt: Float,
        left: Boolean,
        right: Boolean,
        down: Boolean,
        jumpHeld: Boolean,
        runHeld: Boolean,
        jumpJustPressed: Boolean,
        runJustPressed: Boolean,
        loadLevelByIndex: (Int) -> LevelData?
    ) {
        worldTime += dt
        if (toastTimer > 0f) {
            toastTimer = max(0f, toastTimer - dt)
            if (toastTimer == 0f) toastText = ""
        }

        when (phase) {
            GamePhase.TITLE -> {
                val maxScroll = max(0f, levelPxWidth - viewportWidth)
                if (maxScroll > 0f) {
                    val pan = (sin(worldTime * 0.085f) * 0.5f + 0.5f) * min(maxScroll, 960f)
                    cameraX = pan
                }
                screenFadeAlpha = max(0f, screenFadeAlpha - dt * 2.5f)
                return
            }
            GamePhase.OVERWORLD_MAP -> {
                if (overworldProgress < 1f) {
                    overworldProgress = (overworldProgress + dt * 0.72f).coerceAtMost(1f)
                    if (overworldProgress >= 1f) {
                        audio.play(Sfx.COIN, gain = 0.45f, rate = 1.25f)
                    }
                } else {
                    overworldHoldTimer += dt
                    if (overworldHoldTimer > 1.35f) {
                        overworldFadeOut = true
                        screenFadeAlpha = ((overworldHoldTimer - 1.35f) / 0.35f).coerceIn(0f, 1f)
                    }
                    if (overworldHoldTimer >= 1.75f || jumpJustPressed) {
                        enterOverworldStage(overworldToStage, loadLevelByIndex)
                    }
                }
                return
            }
            GamePhase.PAUSED, GamePhase.GAME_OVER, GamePhase.TIME_UP -> return
            GamePhase.INTRO -> {
                introTimer -= dt
                screenFadeAlpha = max(0f, screenFadeAlpha - dt * 3.0f)
                if (introTimer <= 0f) {
                    phase = GamePhase.PLAYING
                    screenFadeAlpha = 0f
                    syncMusic()
                }
                return
            }
            GamePhase.PIPE_TRANSITION -> {
                updatePipeTransition(dt, loadLevelByIndex)
                return
            }
            GamePhase.DYING -> {
                updateDying(dt, loadLevelByIndex)
                return
            }
            GamePhase.STAGE_CLEAR -> {
                updateStageClear(dt, loadLevelByIndex)
                return
            }
            GamePhase.WORLD_CLEAR -> {
                updateWorldClear(dt)
                return
            }
            GamePhase.PLAYING -> {
                if (screenFadeAlpha > 0f) screenFadeAlpha = max(0f, screenFadeAlpha - dt * 2.8f)
            }
        }

        if (level.goalType != GoalType.NONE) {
            timeLeft -= dt * 1.45f
            if (!warningPlayed && timeLeft <= 100f && timeLeft > 0f) {
                warningPlayed = true
                audio.play(Sfx.WARNING)
                music.hurryUp = true
            }
            if (timeLeft <= 0f) {
                timeLeft = 0f
                triggerDeath(isTimeUp = true)
                return
            }
        }

        if (player.growTimer > 0f) {
            player.growTimer = max(0f, player.growTimer - dt)
            updateVisualEffects(dt)
            return
        }

        updatePlatforms(dt)
        updatePlayer(dt, left, right, down, jumpHeld, runHeld, jumpJustPressed, runJustPressed)
        if (phase != GamePhase.PLAYING) return

        updateBlocks(dt)
        updateItems(dt)
        updateEnemies(dt)
        updateFireballs(dt)
        updateBowserFlames(dt)
        updateHazards(dt)
        updateVisualEffects(dt)
        updateCamera()
        checkPipeEntry(right, down)
        checkGoal()
        syncMusic()
    }

    private fun updatePlatforms(dt: Float) {
        for (i in 0 until platforms.size) {
            val p = platforms[i]
            p.prevX = p.x
            p.prevY = p.y
            p.x += p.vx * dt
            p.y += p.vy * dt
            if (p.vx != 0f) {
                if (p.x <= p.minX) {
                    p.x = p.minX; p.vx = abs(p.vx)
                } else if (p.x >= p.maxX) {
                    p.x = p.maxX; p.vx = -abs(p.vx)
                }
            }
            if (p.vy != 0f) {
                if (p.y <= p.minY) {
                    p.y = p.minY; p.vy = abs(p.vy)
                } else if (p.y >= p.maxY) {
                    p.y = p.maxY; p.vy = -abs(p.vy)
                }
            }
        }
    }

    private fun countActiveFireballs(): Int {
        var cnt = 0
        for (i in 0 until fireballs.size) {
            val f = fireballs[i]
            if (!f.exploding && f.active) cnt++
        }
        return cnt
    }

    private fun updatePlayer(
        dt: Float,
        left: Boolean,
        right: Boolean,
        down: Boolean,
        jumpHeld: Boolean,
        runHeld: Boolean,
        jumpJustPressed: Boolean,
        runJustPressed: Boolean
    ) {
        if (player.invulnTimer > 0f) player.invulnTimer = max(0f, player.invulnTimer - dt)
        if (player.starTimer > 0f) player.starTimer = max(0f, player.starTimer - dt)
        if (player.fireCooldown > 0f) player.fireCooldown = max(0f, player.fireCooldown - dt)
        if (player.fireBufferTimer > 0f) player.fireBufferTimer = max(0f, player.fireBufferTimer - dt)
        if (player.fireFlashTimer > 0f) player.fireFlashTimer = max(0f, player.fireFlashTimer - dt)

        val sqLerp = (dt * 12f).coerceAtMost(1f)
        player.scaleX += (1f - player.scaleX) * sqLerp
        player.scaleY += (1f - player.scaleY) * sqLerp

        if (player.ridingPlatformIndex >= 0 && player.ridingPlatformIndex < platforms.size) {
            val plat = platforms[player.ridingPlatformIndex]
            player.x += (plat.x - plat.prevX)
            player.y += (plat.y - plat.prevY)
        }
        player.ridingPlatformIndex = -1

        val wantCrouch = down && player.onGround && player.form != PlayerForm.SMALL
        if (wantCrouch != player.crouching) {
            var canSwitch = true
            if (!wantCrouch && player.form != PlayerForm.SMALL) {
                // Prevent standing up directly into a solid ceiling block
                val newTopY = player.y - (28f - 16f)
                val checkRow = fastFloor((newTopY + 1f) * INV_TILE_SIZE)
                val lc = fastFloor((player.x + 1f) * INV_TILE_SIZE)
                val rc = fastFloor((player.x + player.width - 1f) * INV_TILE_SIZE)
                if (isSolid(lc, checkRow) || isSolid(rc, checkRow)) canSwitch = false
            }
            if (canSwitch) {
                val oldH = player.height
                player.crouching = wantCrouch
                player.y += (oldH - player.height)
                if (wantCrouch) {
                    player.scaleX = 1.12f
                    player.scaleY = 0.88f
                }
            }
        }

        if (runJustPressed) player.fireBufferTimer = 0.14f
        if (player.fireBufferTimer > 0f && player.form == PlayerForm.FIRE && player.fireCooldown <= 0f && !player.crouching) {
            if (countActiveFireballs() < 3) {
                player.fireBufferTimer = 0f
                val facing = if (player.facingRight) 1f else -1f
                val spawnX = if (player.facingRight) player.x + player.width - 1f else player.x - 7f
                val spawnY = player.y + 8f
                val muzzleCol = fastFloor((spawnX + 4f) * INV_TILE_SIZE)
                val muzzleRow = fastFloor((spawnY + 4f) * INV_TILE_SIZE)
                val blockedAtMuzzle = isSolid(muzzleCol, muzzleRow)
                fireballs.add(
                    Fireball(
                        x = if (blockedAtMuzzle) player.x + player.width * 0.5f - 4f else spawnX,
                        y = spawnY,
                        vx = if (blockedAtMuzzle) 0f else facing * 195f,
                        vy = if (blockedAtMuzzle) 0f else 22f,
                        active = !blockedAtMuzzle,
                        exploding = blockedAtMuzzle
                    )
                )
                player.fireCooldown = 0.16f
                player.fireFlashTimer = 0.09f
                player.scaleX = 1.10f
                player.scaleY = 0.92f
                audio.play(if (blockedAtMuzzle) Sfx.BUMP else Sfx.FIREBALL)
                spawnSparkBurst(spawnX + 4f, spawnY + 4f, 0xFFFFB830, 5)
            }
        }

        val maxSpeed = if (runHeld) 144f else 92f
        val accel = if (player.onGround) {
            if (runHeld) 305f else 230f
        } else {
            195f
        }
        val decel = if (player.onGround) 215f else 48f
        val skidDecel = 450f

        var moveDir = 0
        if (!player.crouching) {
            if (left && !right) moveDir = -1
            if (right && !left) moveDir = 1
        }

        player.skidding = false
        if (moveDir != 0) {
            val turning = (moveDir > 0 && player.vx < -22f) || (moveDir < 0 && player.vx > 22f)
            if (turning && player.onGround) {
                player.skidding = true
                player.vx += moveDir * skidDecel * dt
                if (highParticles && Random.nextFloat() < 0.45f) {
                    spawnParticle(player.x + player.width * 0.5f, player.y + player.height, -moveDir * 16f, -20f, 0xCCEEEEEE, 2.2f, 0.25f)
                }
            } else {
                player.vx += moveDir * accel * dt
            }
            player.vx = player.vx.coerceIn(-maxSpeed, maxSpeed)
            player.facingRight = moveDir > 0
        } else {
            if (abs(player.vx) <= decel * dt) player.vx = 0f
            else player.vx -= if (player.vx > 0) decel * dt else -decel * dt
        }

        if (player.onGround) {
            player.coyoteTimer = 0.11f
            player.stompCombo = 0
        } else {
            player.coyoteTimer = max(0f, player.coyoteTimer - dt)
        }
        if (jumpJustPressed) player.jumpBufferTimer = 0.13f
        else player.jumpBufferTimer = max(0f, player.jumpBufferTimer - dt)

        if (player.jumpBufferTimer > 0f && player.coyoteTimer > 0f) {
            val speedBonus = (abs(player.vx) / 144f) * 38f
            player.vy = -(288f + speedBonus)
            player.onGround = false
            player.coyoteTimer = 0f
            player.jumpBufferTimer = 0f
            player.scaleX = 0.85f
            player.scaleY = 1.18f
            audio.play(if (player.form == PlayerForm.SMALL) Sfx.JUMP_SMALL else Sfx.JUMP_SUPER)
            if (highParticles) spawnDustPuff(player.x + player.width * 0.5f, player.y + player.height, 4)
        }

        val gravity = when {
            player.vy < 0f && jumpHeld -> 455f
            player.vy < 0f -> 960f
            else -> 880f
        }
        player.vy = (player.vy + gravity * dt).coerceAtMost(310f)

        player.x += player.vx * dt
        val maxAllowedX = levelPxWidth - player.width
        if (player.x < 0f) {
            player.x = 0f
            if (player.vx < 0f) player.vx = 0f
        } else if (player.x > maxAllowedX) {
            player.x = maxAllowedX
            if (player.vx > 0f) player.vx = 0f
        }
        resolvePlayerHorizontalCollisions()

        val prevBottom = player.y + player.height
        player.y += player.vy * dt
        player.onGround = false
        resolvePlayerVerticalCollisions(prevBottom)

        if (player.onGround && !wasOnGroundLastFrame) {
            player.scaleX = 1.16f
            player.scaleY = 0.85f
            if (highParticles) spawnDustPuff(player.x + player.width * 0.5f, player.y + player.height, 3)
        }
        wasOnGroundLastFrame = player.onGround

        checkPlayerCoins()
        checkCheckpoint(dt)

        if (player.y > WORLD_HEIGHT + 16f) {
            triggerDeath(isTimeUp = false)
            return
        }
        val footRow = fastFloor((player.y + player.height - 2f) * INV_TILE_SIZE)
        val midCol = fastFloor((player.x + player.width * 0.5f) * INV_TILE_SIZE)
        if (getTileChar(midCol, footRow) == 'L') {
            triggerDeath(isTimeUp = false)
            return
        }

        if (abs(player.vx) > 8f && player.onGround) {
            player.animTime += dt * (0.80f + abs(player.vx) / 72f)
        } else {
            player.animTime += dt
        }
    }

    private fun checkCheckpoint(dt: Float) {
        val cpCol = level.checkpointCol
        if (cpCol < 0) return
        if (isCheckpointReached()) {
            checkpointAnimTimer += dt
            return
        }
        val cpX = cpCol * TILE_SIZE
        val pyBottom = player.y + player.height
        // Guard ceiling row (r <= 3) so 1-2 Warp Zone ceiling-runners don't grab underground checkpoint
        if (pyBottom > 3.5f * TILE_SIZE && player.x + player.width >= cpX + 4f) {
            checkpointActive = true
            checkpointLevelIdx = levelIndex
            checkpointCol = cpCol
            checkpointRow = level.checkpointRow
            checkpointAnimTimer = 0f
            audio.play(Sfx.COIN, gain = 0.9f, rate = 1.25f)
            showToast("CHECKPOINT!")
            val fx = cpX + 6f
            val fy = (level.checkpointRow + 1) * TILE_SIZE - 22f
            floatingTexts.add(FloatingText(fx - 18f, fy - 12f, "CHECKPOINT"))
            spawnSparkBurst(fx, fy, 0xFFFFD430, 12)
            spawnSparkBurst(fx, fy, 0xFFE52521, 8)
        }
    }

    private fun checkPipeEntry(right: Boolean, down: Boolean) {
        val pipes = level.pipes
        if (pipes.isEmpty()) return
        val pxCenter = player.x + player.width * 0.5f
        val pyBottom = player.y + player.height

        for (i in 0 until pipes.size) {
            val pp = pipes[i]
            val pipeLeft = pp.col * TILE_SIZE
            val pipeRight = (pp.col + pp.widthCols) * TILE_SIZE
            val pipeTop = pp.row * TILE_SIZE

            if (pp.dir == "down" && down && player.onGround) {
                if (pxCenter >= pipeLeft + 1f && pxCenter <= pipeRight - 1f && abs(pyBottom - pipeTop) <= 8f) {
                    beginPipeTransition(pp)
                    return
                }
            } else if (pp.dir == "right" && right && player.onGround) {
                if (player.x + player.width >= pipeLeft - 4f && player.x <= pipeLeft + 8f && pyBottom >= pipeTop + 8f && player.y <= pipeTop + 32f) {
                    beginPipeTransition(pp)
                    return
                }
            }
        }
    }

    private fun beginPipeTransition(portal: PipePortal) {
        if (level.goalType != GoalType.NONE) {
            lastParentLevelIndex = levelIndex
        }
        val centeredX = if (portal.dir == "down") {
            (portal.col + portal.widthCols * 0.5f) * TILE_SIZE - player.width * 0.5f
        } else {
            player.x
        }
        player.x = centeredX
        player.crouching = false
        pipeTransition = PipeTransition(
            portal = portal,
            timer = 0f,
            entering = true,
            startX = centeredX,
            startY = player.y
        )
        player.vx = 0f
        player.vy = 0f
        phase = GamePhase.PIPE_TRANSITION
        audio.play(Sfx.PIPE)
        if (!portal.label.isNullOrBlank()) {
            showToast("WARP TO ${portal.label}!")
        }
    }

    private fun updatePipeTransition(dt: Float, loadLevelByIndex: (Int) -> LevelData?) {
        val tr = pipeTransition ?: run {
            phase = GamePhase.PLAYING
            return
        }
        tr.timer += dt
        val dur = 0.62f
        val prog = (tr.timer / dur).coerceIn(0f, 1f)

        if (tr.entering) {
            if (tr.portal.dir == "down") {
                player.y = tr.startY + prog * (player.height + 12f)
            } else {
                player.x = tr.startX + prog * 28f
            }
            if (tr.timer >= dur) {
                val targetIdx = tr.portal.targetLevel
                val next = loadLevelByIndex(targetIdx)
                if (next != null) {
                    val enteringBonus = next.goalType == GoalType.NONE
                    val exitingBonus = level.goalType == GoalType.NONE
                    // Going from one main stage to another (1-2 exit pipe or Warp Zone!) -> show animated Overworld Map!
                    if (!enteringBonus && !exitingBonus && targetIdx in 0..3 && targetIdx != levelIndex) {
                        val fromStage = levelIndex.coerceIn(0, 3)
                        pipeTransition = null
                        beginOverworldTransition(
                            fromStage = fromStage,
                            toStage = targetIdx,
                            spawnCol = tr.portal.spawnCol,
                            spawnRow = tr.portal.spawnRow
                        )
                        return
                    }
                    levelIndex = targetIdx
                    loadLevel(
                        data = next,
                        keepForm = true,
                        preserveTimer = enteringBonus || exitingBonus,
                        overrideSpawnCol = tr.portal.spawnCol,
                        overrideSpawnRow = tr.portal.spawnRow,
                        exitFromPipe = tr.portal.exitFromPipe
                    )
                    if (!tr.portal.exitFromPipe) {
                        phase = GamePhase.PLAYING
                    }
                    syncMusic()
                } else {
                    phase = GamePhase.PLAYING
                }
            }
        } else {
            val riseDist = player.height + 4f
            player.y = tr.startY - prog * riseDist
            if (tr.timer >= dur) {
                player.y = tr.portal.row * TILE_SIZE - player.height
                player.onGround = true
                pipeTransition = null
                phase = GamePhase.PLAYING
                syncMusic()
            }
        }
    }

    private fun resolvePlayerHorizontalCollisions() {
        val topRow = fastFloor((player.y + 1f) * INV_TILE_SIZE)
        val botRow = fastFloor((player.y + player.height - 1f) * INV_TILE_SIZE)
        if (player.vx > 0f) {
            val rightCol = fastFloor((player.x + player.width) * INV_TILE_SIZE)
            for (r in topRow..botRow) {
                if (isSolid(rightCol, r)) {
                    player.x = rightCol * TILE_SIZE - player.width
                    player.vx = 0f
                    return
                }
            }
        } else if (player.vx < 0f) {
            val leftCol = fastFloor(player.x * INV_TILE_SIZE)
            for (r in topRow..botRow) {
                if (isSolid(leftCol, r)) {
                    player.x = (leftCol + 1) * TILE_SIZE
                    player.vx = 0f
                    return
                }
            }
        }
    }

    private fun resolvePlayerVerticalCollisions(prevBottom: Float) {
        val leftCol = fastFloor((player.x + 1f) * INV_TILE_SIZE)
        val rightCol = fastFloor((player.x + player.width - 1f) * INV_TILE_SIZE)

        if (player.vy >= 0f) {
            val botRow = fastFloor((player.y + player.height) * INV_TILE_SIZE)
            for (c in leftCol..rightCol) {
                if (isSolid(c, botRow)) {
                    player.y = botRow * TILE_SIZE - player.height
                    player.vy = 0f
                    player.onGround = true
                    return
                }
            }
            for (c in leftCol..rightCol) {
                if (getTileChar(c, botRow) == '=') {
                    val tileTop = botRow * TILE_SIZE
                    if (prevBottom <= tileTop + 6f) {
                        player.y = tileTop - player.height
                        player.vy = 0f
                        player.onGround = true
                        return
                    }
                }
            }
            val newBottom = player.y + player.height
            for (idx in 0 until platforms.size) {
                val plat = platforms[idx]
                if (player.x + player.width - 1f > plat.x && player.x + 1f < plat.x + plat.width &&
                    prevBottom <= plat.y + 7f && newBottom >= plat.y
                ) {
                    player.y = plat.y - player.height
                    player.vy = 0f
                    player.onGround = true
                    player.ridingPlatformIndex = idx
                    return
                }
            }
        } else {
            val topRow = fastFloor(player.y * INV_TILE_SIZE)
            val centerX = player.x + player.width * 0.5f
            val firstCol = if (leftCol == rightCol || abs((leftCol + 0.5f) * TILE_SIZE - centerX) <= abs((rightCol + 0.5f) * TILE_SIZE - centerX)) leftCol else rightCol
            val secondCol = if (firstCol == leftCol) rightCol else leftCol

            // Zero-allocation center-first ceiling check
            val dyn1 = getDynamicBlock(firstCol, topRow)
            if (isSolid(firstCol, topRow) || (dyn1 != null && dyn1.initialType == 'H' && !dyn1.hiddenRevealed)) {
                player.y = (topRow + 1) * TILE_SIZE
                player.vy = 20f
                hitBlockFromBelow(firstCol, topRow)
                return
            }
            if (secondCol != firstCol) {
                val dyn2 = getDynamicBlock(secondCol, topRow)
                if (isSolid(secondCol, topRow) || (dyn2 != null && dyn2.initialType == 'H' && !dyn2.hiddenRevealed)) {
                    player.y = (topRow + 1) * TILE_SIZE
                    player.vy = 20f
                    hitBlockFromBelow(secondCol, topRow)
                    return
                }
            }
        }
    }

    private fun hitBlockFromBelow(col: Int, row: Int) {
        val dyn = getDynamicBlock(col, row)
        if (dyn == null || dyn.broken) {
            audio.play(Sfx.BUMP)
            return
        }
        if (dyn.initialType == 'H' && !dyn.hiddenRevealed) {
            dyn.hiddenRevealed = true
            dyn.used = true
            dyn.bounceTimer = 0.16f
            solidMap[row * levelCols + col] = true
            bumpEnemiesAbove(col, row)
            spawnBlockReward(dyn)
            return
        }
        if (dyn.used) {
            audio.play(Sfx.BUMP)
            return
        }
        dyn.bounceTimer = 0.16f
        bumpEnemiesAbove(col, row)

        when (dyn.initialType) {
            '?' -> {
                dyn.used = true
                spawnBlockReward(dyn)
            }
            'B' -> {
                when {
                    dyn.itemContent == "multicoin" -> {
                        dyn.remainingCoins--
                        addCoin(col * TILE_SIZE, row * TILE_SIZE)
                        if (dyn.remainingCoins <= 0) dyn.used = true
                    }
                    dyn.itemContent != "coin" -> {
                        dyn.used = true
                        spawnBlockReward(dyn)
                    }
                    player.form != PlayerForm.SMALL -> {
                        dyn.broken = true
                        solidMap[row * levelCols + col] = false
                        audio.play(Sfx.BREAK_BLOCK)
                        addScore(50, null, null)
                        val bx = col * TILE_SIZE
                        val by = row * TILE_SIZE
                        debris.add(BrickDebris(bx, by, -80f, -220f))
                        debris.add(BrickDebris(bx + 8f, by, 80f, -220f))
                        debris.add(BrickDebris(bx, by + 8f, -55f, -150f))
                        debris.add(BrickDebris(bx + 8f, by + 8f, 55f, -150f))
                        if (highParticles) spawnSparkBurst(bx + 8f, by + 8f, 0xFFFC9838, 6)
                    }
                    else -> audio.play(Sfx.BUMP)
                }
            }
        }
    }

    private fun spawnBlockReward(dyn: DynamicBlock) {
        val wx = dyn.col * TILE_SIZE
        val wy = dyn.row * TILE_SIZE
        when (dyn.itemContent) {
            "mushroom" -> {
                val type = if (player.form == PlayerForm.SMALL) ItemType.MUSHROOM else ItemType.FIRE_FLOWER
                items.add(ActiveItem(type, wx, wy, if (type == ItemType.FIRE_FLOWER) 0f else 56f, targetY = wy - TILE_SIZE))
                audio.play(Sfx.POWERUP_APPEARS)
                if (highParticles) spawnSparkBurst(wx + 8f, wy, 0xFFFCD820, 6)
            }
            "1up" -> {
                items.add(ActiveItem(ItemType.ONE_UP, wx, wy, 56f, targetY = wy - TILE_SIZE))
                audio.play(Sfx.POWERUP_APPEARS)
                if (highParticles) spawnSparkBurst(wx + 8f, wy, 0xFF00D800, 6)
            }
            "star" -> {
                items.add(ActiveItem(ItemType.STAR, wx, wy, 70f, -120f, targetY = wy - TILE_SIZE))
                audio.play(Sfx.POWERUP_APPEARS)
                if (highParticles) spawnSparkBurst(wx + 8f, wy, 0xFFFFFF88, 8)
            }
            else -> addCoin(wx, wy)
        }
    }

    private fun bumpEnemiesAbove(col: Int, row: Int) {
        val bx = col * TILE_SIZE
        val by = row * TILE_SIZE
        for (i in 0 until enemies.size) {
            val e = enemies[i]
            if (e.alive && !e.flipped && !e.squished && e.type != EnemyType.BOWSER && e.type != EnemyType.PIRANHA) {
                if (e.x + e.width > bx - 2f && e.x < bx + TILE_SIZE + 2f && abs((e.y + e.height) - by) < 8f) {
                    e.flipped = true
                    e.vy = -170f
                    e.vx = if (e.x < bx) -40f else 40f
                    audio.play(Sfx.KICK)
                    addScore(100, e.x, e.y)
                }
            }
        }
    }

    private fun checkPlayerCoins() {
        val leftCol = fastFloor(player.x * INV_TILE_SIZE)
        val rightCol = fastFloor((player.x + player.width) * INV_TILE_SIZE)
        val topRow = fastFloor(player.y * INV_TILE_SIZE)
        val botRow = fastFloor((player.y + player.height) * INV_TILE_SIZE)
        for (r in topRow..botRow) {
            for (c in leftCol..rightCol) {
                val dyn = getDynamicBlock(c, r)
                if (dyn != null && dyn.initialType == 'C' && !dyn.broken) {
                    dyn.broken = true
                    audio.play(Sfx.COIN)
                    if (highParticles) spawnSparkBurst(c * TILE_SIZE + 8f, r * TILE_SIZE + 8f, 0xFFFCD820, 5)
                    coins++
                    if (coins >= 100) {
                        coins -= 100
                        lives++
                        audio.play(Sfx.ONE_UP)
                        floatingTexts.add(FloatingText(player.x, player.y - 10f, "1UP"))
                    }
                    addScore(200, null, null)
                }
            }
        }
    }

    fun addCoin(wx: Float, wy: Float) {
        audio.play(Sfx.COIN)
        coins++
        if (coins >= 100) {
            coins -= 100
            lives++
            audio.play(Sfx.ONE_UP)
            floatingTexts.add(FloatingText(wx, wy - 20f, "1UP"))
        }
        popCoins.add(PopCoin(wx, wy - 10f))
        if (highParticles) spawnSparkBurst(wx + 8f, wy - 6f, 0xFFFCD820, 5)
        addScore(200, wx, wy - 16f)
    }

    private fun internedScoreText(points: Int): String = when (points) {
        50 -> "50"
        100 -> "100"
        200 -> "200"
        400 -> "400"
        500 -> "500"
        800 -> "800"
        1000 -> "1000"
        2000 -> "2000"
        5000 -> "5000"
        else -> points.toString()
    }

    fun addScore(points: Int, wx: Float?, wy: Float?) {
        score += points
        if (score > highScore) {
            highScore = score
            onScoreChanged(highScore)
        }
        if (wx != null && wy != null) {
            floatingTexts.add(FloatingText(wx, wy, internedScoreText(points)))
        }
    }

    fun spawnDustPuff(cx: Float, by: Float, count: Int) {
        for (i in 0 until count) {
            val spread = (Random.nextFloat() - 0.5f) * 65f
            spawnParticle(cx, by - 1f, spread, -Random.nextFloat() * 28f - 8f, 0xCCFFFFFFL, 2.4f, 0.28f)
        }
    }

    fun spawnSparkBurst(cx: Float, cy: Float, colorArgb: Long, count: Int) {
        val inv = (Math.PI.toFloat() * 2f) / count.coerceAtLeast(1)
        for (i in 0 until count) {
            val ang = i * inv + Random.nextFloat() * 0.4f
            val spd = 38f + Random.nextFloat() * 54f
            spawnParticle(cx, cy, cos(ang) * spd, sin(ang) * spd, colorArgb, 2.5f, 0.36f)
        }
    }

    private fun updateBlocks(dt: Float) {
        for (i in 0 until dynList.size) {
            val b = dynList[i]
            if (b.bounceTimer > 0f) {
                b.bounceTimer = max(0f, b.bounceTimer - dt)
                val progress = 1f - b.bounceTimer / 0.16f
                b.bounceOffset = -sin(progress * Math.PI).toFloat() * 6f
            } else if (b.bounceOffset != 0f) {
                b.bounceOffset = 0f
            }
        }
    }

    private fun updateVisualEffects(dt: Float) {
        var i = debris.size - 1
        while (i >= 0) {
            val d = debris[i]
            d.vy += 680f * dt
            d.x += d.vx * dt
            d.y += d.vy * dt
            d.rot += 540f * dt
            d.life -= dt
            if (d.life <= 0f || d.y > WORLD_HEIGHT + 40f) debris.swapRemoveAt(i)
            i--
        }

        // O(1) swap-with-last removal inside pre-allocated particle pool (zero GC!)
        var p = particleCount - 1
        while (p >= 0) {
            val pt = particlePool[p]
            pt.x += pt.vx * dt
            pt.y += pt.vy * dt
            pt.vy += 120f * dt
            pt.life -= dt
            if (pt.life <= 0f) {
                val last = --particleCount
                if (p != last) {
                    val tmp = particlePool[p]
                    particlePool[p] = particlePool[last]
                    particlePool[last] = tmp
                }
            }
            p--
        }

        i = popCoins.size - 1
        while (i >= 0) {
            val pc = popCoins[i]
            pc.vy += 580f * dt
            pc.y += pc.vy * dt
            pc.animTime += dt
            pc.life -= dt
            if (pc.life <= 0f) popCoins.swapRemoveAt(i)
            i--
        }

        i = floatingTexts.size - 1
        while (i >= 0) {
            val ft = floatingTexts[i]
            ft.y -= 28f * dt
            ft.life -= dt
            if (ft.life <= 0f) floatingTexts.swapRemoveAt(i)
            i--
        }
    }

    private fun updateCamera() {
        val maxScroll = max(0f, levelPxWidth - viewportWidth)
        val targetX = (player.x - viewportWidth * 0.36f).coerceIn(0f, maxScroll)
        cameraX += (targetX - cameraX) * 0.18f
        cameraX = cameraX.coerceIn(0f, maxScroll)
    }

    private fun checkGoal() {
        when (level.goalType) {
            GoalType.FLAG -> {
                if (level.flagCol >= 0) {
                    val flagX = level.flagCol * TILE_SIZE + 4f
                    if (player.x + player.width >= flagX) {
                        val heightRatio = ((12f * TILE_SIZE - player.y) / (9f * TILE_SIZE)).coerceIn(0f, 1f)
                        val bonus = when {
                            heightRatio > 0.85f -> 5000
                            heightRatio > 0.65f -> 2000
                            heightRatio > 0.45f -> 800
                            heightRatio > 0.25f -> 400
                            else -> 100
                        }
                        addScore(bonus, flagX, player.y)
                        val lastDigit = timeLeft.toInt() % 10
                        fireworksRemaining = when (lastDigit) {
                            1 -> 1; 3 -> 3; 6 -> 6; else -> 3
                        }
                        player.x = flagX - 10f
                        player.y = max(player.y, 2.0f * TILE_SIZE)
                        player.vx = 0f
                        player.vy = 0f
                        player.facingRight = true
                        player.climbingFlag = true
                        player.hoppingOffFlag = false
                        player.walkingToCastle = false
                        player.castleEntered = false
                        stageClearTimer = 0f
                        phase = GamePhase.STAGE_CLEAR
                        audio.play(Sfx.FLAGPOLE)
                        syncMusic()
                    }
                }
            }
            GoalType.PIPE -> {
                if (level.flagCol >= 0 && player.x + player.width >= level.flagCol * TILE_SIZE && player.y <= 10.2f * TILE_SIZE) {
                    stageClearTimer = 0f
                    phase = GamePhase.STAGE_CLEAR
                    audio.play(Sfx.PIPE)
                    syncMusic()
                }
            }
            GoalType.AXE -> {
                if (!axeCollected && level.axeCol >= 0) {
                    val ax = level.axeCol * TILE_SIZE
                    val ay = level.axeRow * TILE_SIZE
                    if (rectsOverlap(player.x, player.y, player.width, player.height, ax, ay, 16f, 16f)) {
                        axeCollected = true
                        bridgeCollapseCol = level.bridgeColEnd
                        bridgeCollapseTimer = 0f
                        bowserFlames.clear()
                        addScore(5000, ax, ay - 16f)
                        spawnSparkBurst(ax + 8f, ay + 8f, 0xFFFCD820, 12)
                        audio.play(Sfx.BOWSER_FALLS)
                        phase = GamePhase.WORLD_CLEAR
                        stageClearTimer = 0f
                        syncMusic()
                    }
                }
            }
            GoalType.NONE -> Unit
        }
    }

    private fun updateStageClear(dt: Float, loadLevelByIndex: (Int) -> LevelData?) {
        stageClearTimer += dt
        updateVisualEffects(dt)

        if (level.goalType == GoalType.FLAG) {
            val poleBottomY = 12f * TILE_SIZE
            if (flagY < poleBottomY - 24f) {
                flagY += 108f * dt
            }
            if (player.climbingFlag) {
                if (player.y + player.height < poleBottomY) {
                    player.y += 108f * dt
                } else {
                    player.y = poleBottomY - player.height
                    flagBottomPauseTimer += dt
                    if (flagBottomPauseTimer >= 0.45f) {
                        player.climbingFlag = false
                        player.hoppingOffFlag = true
                        player.facingRight = false
                        player.x += 15f
                        player.vy = -115f
                        audio.play(Sfx.STAGE_CLEAR)
                    }
                }
            } else if (player.hoppingOffFlag) {
                player.vy += 520f * dt
                player.y += player.vy * dt
                player.x += 32f * dt
                val midCol = fastFloor((player.x + player.width * 0.5f) * INV_TILE_SIZE)
                val botRow = fastFloor((player.y + player.height) * INV_TILE_SIZE)
                if (player.vy >= 0f && isSolid(midCol, botRow)) {
                    player.y = botRow * TILE_SIZE - player.height
                    player.vy = 0f
                    player.onGround = true
                    player.facingRight = true
                    player.hoppingOffFlag = false
                    player.walkingToCastle = true
                    player.scaleX = 1.15f
                    player.scaleY = 0.86f
                }
            } else if (player.walkingToCastle) {
                val sqLerp = (dt * 10f).coerceAtMost(1f)
                player.scaleX += (1f - player.scaleX) * sqLerp
                player.scaleY += (1f - player.scaleY) * sqLerp
                val castleDoorX = (level.castleCol + 2) * TILE_SIZE + 2f
                if (player.x < castleDoorX) {
                    player.x += 52f * dt
                    player.animTime += dt * 1.25f
                    val midCol = fastFloor((player.x + player.width * 0.5f) * INV_TILE_SIZE)
                    val groundRow = fastFloor((player.y + player.height + 2f) * INV_TILE_SIZE)
                    if (!isSolid(midCol, groundRow)) {
                        player.vy = (player.vy + 520f * dt).coerceAtMost(260f)
                        player.y += player.vy * dt
                        val nextBotRow = fastFloor((player.y + player.height) * INV_TILE_SIZE)
                        if (isSolid(midCol, nextBotRow)) {
                            player.y = nextBotRow * TILE_SIZE - player.height
                            player.vy = 0f
                        }
                    }
                } else {
                    player.walkingToCastle = false
                    player.castleEntered = true
                }
            } else if (player.castleEntered) {
                if (castleFlagRaise < 22f) {
                    castleFlagRaise = min(22f, castleFlagRaise + 22f * dt)
                }
                if (timeLeft > 0f) {
                    val dec = min(timeLeft, dt * 155f)
                    timeLeft -= dec
                    score += (dec * 50f).toInt()
                    if (score > highScore) {
                        highScore = score; onScoreChanged(highScore)
                    }
                    if ((stageClearTimer * 20f).toInt() % 3 == 0) {
                        audio.play(Sfx.COIN, gain = 0.32f, rate = 1.3f)
                    }
                } else if (fireworksRemaining > 0) {
                    fireworkTimer -= dt
                    if (fireworkTimer <= 0f) {
                        fireworkTimer = 0.70f
                        fireworksRemaining--
                        val fx = (level.castleCol + 1.5f) * TILE_SIZE + (Random.nextFloat() - 0.5f) * 90f
                        val fy = 34f + Random.nextFloat() * 40f
                        spawnSparkBurst(fx, fy, if (fireworksRemaining and 1 == 0) 0xFFFCD820 else 0xFFFF5533, 16)
                        addScore(500, fx, fy)
                        audio.play(Sfx.FIREWORKS)
                    }
                } else {
                    clearPostFireworkTimer += dt
                    if (clearPostFireworkTimer > 0.9f) {
                        screenFadeAlpha = ((clearPostFireworkTimer - 0.9f) / 0.55f).coerceIn(0f, 1f)
                    }
                    if (clearPostFireworkTimer >= 1.55f) {
                        advanceToNextStage(loadLevelByIndex)
                    }
                }
            }
        } else {
            player.x += 20f * dt
            if (stageClearTimer > 0.65f && stageClearTimer < 0.74f) {
                audio.play(Sfx.STAGE_CLEAR)
            }
            if (stageClearTimer > 1.9f) {
                screenFadeAlpha = ((stageClearTimer - 1.9f) / 0.55f).coerceIn(0f, 1f)
            }
            if (stageClearTimer > 2.55f) {
                advanceToNextStage(loadLevelByIndex)
            }
        }
    }

    private fun advanceToNextStage(loadLevelByIndex: (Int) -> LevelData?) {
        val nextIdx = levelIndex + 1
        if (nextIdx <= 3 && loadLevelByIndex(nextIdx) != null) {
            beginOverworldTransition(fromStage = levelIndex, toStage = nextIdx)
        } else {
            phase = GamePhase.WORLD_CLEAR
            stageClearTimer = 0f
            syncMusic()
        }
    }

    private fun updateWorldClear(dt: Float) {
        stageClearTimer += dt
        updateVisualEffects(dt)

        // Gently settle player onto the solid pillar if they jumped into the Axe
        if (!player.onGround) {
            player.vy = (player.vy + 680f * dt).coerceAtMost(280f)
            player.y += player.vy * dt
            val mc = fastFloor((player.x + player.width * 0.5f) * INV_TILE_SIZE)
            val botRow = fastFloor((player.y + player.height) * INV_TILE_SIZE)
            if (player.vy >= 0f && isSolid(mc, botRow)) {
                player.y = botRow * TILE_SIZE - player.height
                player.vy = 0f
                player.onGround = true
            }
        }

        if (level.axeCol >= 0 && bridgeCollapseCol >= level.bridgeColStart) {
            bridgeCollapseTimer += dt
            if (bridgeCollapseTimer >= 0.08f) {
                bridgeCollapseTimer = 0f
                val dyn = getDynamicBlock(bridgeCollapseCol, level.bridgeRow)
                if (dyn != null) {
                    dyn.broken = true
                    solidMap[level.bridgeRow * levelCols + bridgeCollapseCol] = false
                }
                spawnSparkBurst(bridgeCollapseCol * TILE_SIZE + 8f, level.bridgeRow * TILE_SIZE + 4f, 0xFFFC9838, 4)
                bridgeCollapseCol--
                if (bridgeCollapseCol < level.bridgeColStart) {
                    for (i in 0 until enemies.size) {
                        val e = enemies[i]
                        if (e.type == EnemyType.BOWSER && e.alive && !e.flipped) {
                            e.flipped = true
                            e.vy = 20f
                        }
                    }
                    audio.play(Sfx.WORLD_CLEAR)
                }
            }
        }
        for (i in 0 until enemies.size) {
            val e = enemies[i]
            if (e.type == EnemyType.BOWSER && e.flipped) {
                e.vy += 460f * dt
                e.y += e.vy * dt
            }
        }
        if (stageClearTimer > 2.4f && timeLeft > 0f) {
            val dec = min(timeLeft, dt * 160f)
            timeLeft -= dec
            score += (dec * 50f).toInt()
            if (score > highScore) {
                highScore = score; onScoreChanged(highScore)
            }
        }
        if (stageClearTimer > 2.2f) {
            fireworkTimer -= dt
            if (fireworkTimer <= 0f) {
                fireworkTimer = 0.7f
                val fx = cameraX + viewportWidth * (0.25f + Random.nextFloat() * 0.5f)
                val fy = 36f + Random.nextFloat() * 44f
                spawnSparkBurst(fx, fy, if (Random.nextBoolean()) 0xFFFCD820 else 0xFFFF5533, 14)
                audio.play(Sfx.FIREWORKS, gain = 0.7f)
            }
        }
    }

    fun hurtPlayer() {
        if (player.invulnTimer > 0f || player.starTimer > 0f || phase != GamePhase.PLAYING) return
        if (player.form != PlayerForm.SMALL) {
            val oldH = player.height
            player.form = PlayerForm.SMALL
            player.crouching = false
            player.y += (oldH - player.height)
            player.invulnTimer = 2.0f
            player.growTimer = 0.24f
            audio.play(Sfx.PIPE)
            spawnSparkBurst(player.x + 6f, player.y + 8f, 0xCCFFFFFF, 6)
        } else {
            triggerDeath(isTimeUp = false)
        }
    }

    fun triggerDeath(isTimeUp: Boolean) {
        if (phase == GamePhase.DYING) return
        phase = GamePhase.DYING
        deathTimer = 0f
        player.vx = 0f
        player.vy = -255f
        bannerText = if (isTimeUp) "TIME UP" else ""
        audio.play(Sfx.MARIO_DIE)
        syncMusic()
    }

    private fun updateDying(dt: Float, loadLevelByIndex: (Int) -> LevelData?) {
        deathTimer += dt
        if (deathTimer > 0.35f) {
            player.vy += 580f * dt
            player.y += player.vy * dt
        }
        if (deathTimer > 2.4f) {
            lives--
            if (lives <= 0) {
                audio.play(Sfx.GAME_OVER)
                phase = if (bannerText == "TIME UP") GamePhase.TIME_UP else GamePhase.GAME_OVER
            } else {
                val targetIdx = if (level.goalType == GoalType.NONE) lastParentLevelIndex else levelIndex
                levelIndex = targetIdx
                val reload = loadLevelByIndex(targetIdx) ?: level
                val useCheckpoint = checkpointActive && checkpointLevelIdx == targetIdx && checkpointCol >= 0
                loadLevel(
                    data = reload,
                    keepForm = false,
                    preserveTimer = false,
                    overrideSpawnCol = if (useCheckpoint) checkpointCol else null,
                    overrideSpawnRow = if (useCheckpoint) checkpointRow else null
                )
                if (useCheckpoint) {
                    player.invulnTimer = 1.25f
                    showToast("CHECKPOINT!")
                }
                phase = GamePhase.INTRO
                introTimer = 1.45f
            }
            syncMusic()
        }
    }

    fun getTileChar(col: Int, row: Int): Char {
        if (col < 0 || col >= levelCols || row < 0 || row >= levelRows) return '.'
        val idx = row * levelCols + col
        val ch = tileChars[idx].toInt().toChar()
        if (ch == 'B' || ch == 'C' || ch == 'D') {
            val dyn = dynGrid[idx]
            if (dyn != null && dyn.broken) return '.'
        }
        return ch
    }

    fun isSolid(col: Int, row: Int): Boolean {
        if (row < 0 || col < 0 || col >= levelCols || row >= levelRows) return false
        return solidMap[row * levelCols + col]
    }

    fun rectsOverlap(
        ax: Float, ay: Float, aw: Float, ah: Float,
        bx: Float, by: Float, bw: Float, bh: Float
    ): Boolean = ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by
}
