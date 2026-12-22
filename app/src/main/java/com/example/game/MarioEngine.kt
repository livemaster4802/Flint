package com.example.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class MarioEngine(
    internal val audio: GameAudio,
    private val onScoreChanged: (Int) -> Unit
) {
    // Public state read by GameCanvas
    var phase: GamePhase = GamePhase.TITLE
    var character: PlayerCharacter = PlayerCharacter.MARIO
    var levelIndex: Int = 0
    lateinit var level: LevelData
        private set

    val player = Player()
    var cameraX: Float = 0f
    var maxCameraX: Float = 0f
    var viewportWidth: Float = 426f // updated dynamically by Canvas aspect ratio

    var score: Int = 0
    var highScore: Int = 0
    var coins: Int = 0
    var lives: Int = 3
    var timeLeft: Float = 400f
    var warningPlayed: Boolean = false
    var worldTime: Float = 0f

    // Dynamic world state
    val dynamicBlocks = mutableMapOf<Long, DynamicBlock>()
    val enemies = mutableListOf<Enemy>()
    val items = mutableListOf<ActiveItem>()
    val fireballs = mutableListOf<Fireball>()
    val bowserFlames = mutableListOf<BowserFlame>()
    val platforms = mutableListOf<MovingPlatform>()
    val firebars = mutableListOf<Firebar>()
    val podoboos = mutableListOf<Podoboo>()
    val debris = mutableListOf<BrickDebris>()
    val popCoins = mutableListOf<PopCoin>()
    val floatingTexts = mutableListOf<FloatingText>()

    // Goal animations
    var flagY: Float = 48f
    var axeCollected: Boolean = false
    var bridgeCollapseTimer: Float = 0f
    var bridgeCollapseCol: Int = 0
    var stageClearTimer: Float = 0f
    var deathTimer: Float = 0f
    var introTimer: Float = 0f
    var bannerText: String = ""
    private var previousForm: PlayerForm = PlayerForm.SMALL

    private fun blockKey(col: Int, row: Int): Long = (col.toLong() shl 16) or (row.toLong() and 0xFFFF)

    fun startNewGame(
        selectedChar: PlayerCharacter,
        firstLevel: LevelData,
        savedHighScore: Int
    ) {
        character = selectedChar
        levelIndex = 0
        score = 0
        coins = 0
        lives = 3
        highScore = savedHighScore
        player.form = PlayerForm.SMALL
        loadLevel(firstLevel, keepForm = false)
        phase = GamePhase.INTRO
        introTimer = 1.65f
    }

    fun loadLevel(data: LevelData, keepForm: Boolean = true) {
        level = data
        val preservedForm = if (keepForm) player.form else PlayerForm.SMALL
        player.apply {
            x = data.spawnCol * TILE_SIZE + 2f
            y = (data.spawnRow + 1) * TILE_SIZE - if (preservedForm == PlayerForm.SMALL) 15f else 28f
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
            coyoteTimer = 0f
            jumpBufferTimer = 0f
            stompCombo = 0
            climbingFlag = false
            walkingToCastle = false
            castleEntered = false
            skidding = false
            ridingPlatformIndex = -1
        }
        cameraX = 0f
        maxCameraX = 0f
        timeLeft = data.timeLimit.toFloat()
        warningPlayed = false
        flagY = 3.0f * TILE_SIZE
        axeCollected = false
        bridgeCollapseTimer = 0f
        bridgeCollapseCol = data.bridgeColEnd
        stageClearTimer = 0f
        deathTimer = 0f
        bannerText = ""

        dynamicBlocks.clear()
        for (r in 0 until data.rows) {
            val rowStr = data.grid[r]
            for (c in 0 until data.cols) {
                val ch = rowStr[c]
                if (ch == 'B' || ch == '?' || ch == 'H' || ch == 'C' || ch == 'D') {
                    val content = data.blockItems["$c,$r"] ?: "coin"
                    dynamicBlocks[blockKey(c, r)] = DynamicBlock(
                        col = c,
                        row = r,
                        initialType = ch,
                        itemContent = content
                    )
                }
            }
        }

        enemies.clear()
        data.enemies.forEach { sp ->
            val ex = sp.col * TILE_SIZE
            val ey = when (sp.type) {
                EnemyType.BOWSER -> sp.row * TILE_SIZE - 12f
                EnemyType.KOOPA_GREEN, EnemyType.KOOPA_RED -> (sp.row + 1) * TILE_SIZE - 22f
                EnemyType.PIRANHA -> sp.row * TILE_SIZE
                else -> (sp.row + 1) * TILE_SIZE - 14f
            }
            val speed = when (sp.type) {
                EnemyType.BOWSER -> -22f
                EnemyType.PIRANHA -> 0f
                else -> -36f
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
                    patrolMaxX = min(data.cols * TILE_SIZE - 32f, ex + 48f)
                )
            )
        }

        platforms.clear()
        data.platforms.forEach { p ->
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
        data.firebars.forEach { fb ->
            firebars.add(
                Firebar(
                    centerX = fb.col * TILE_SIZE + 8f,
                    centerY = fb.row * TILE_SIZE + 8f,
                    length = fb.length,
                    angularSpeed = fb.speed
                )
            )
        }

        podoboos.clear()
        data.podoboos.forEachIndexed { idx, pd ->
            podoboos.add(
                Podoboo(
                    x = pd.col * TILE_SIZE,
                    baseY = pd.baseRow * TILE_SIZE,
                    jumpHeightPx = pd.jumpHeightTiles * TILE_SIZE,
                    waitTimer = 0.6f + idx * 0.9f
                )
            )
        }

        items.clear()
        fireballs.clear()
        bowserFlames.clear()
        debris.clear()
        popCoins.clear()
        floatingTexts.clear()
    }

    fun step(rawDt: Float, input: InputState, loadNextLevel: (Int) -> LevelData?) {
        val dt = rawDt.coerceIn(0f, 0.05f)
        worldTime += dt

        when (phase) {
            GamePhase.TITLE, GamePhase.PAUSED, GamePhase.GAME_OVER, GamePhase.TIME_UP -> return
            GamePhase.INTRO -> {
                introTimer -= dt
                if (introTimer <= 0f) {
                    phase = GamePhase.PLAYING
                }
                return
            }
            GamePhase.DYING -> {
                updateDying(dt)
                return
            }
            GamePhase.STAGE_CLEAR -> {
                updateStageClear(dt, loadNextLevel)
                return
            }
            GamePhase.WORLD_CLEAR -> {
                updateWorldClear(dt)
                return
            }
            GamePhase.PLAYING -> Unit
        }

        // Timer countdown
        timeLeft -= dt * 2.1f
        if (!warningPlayed && timeLeft <= 100f && timeLeft > 0f) {
            warningPlayed = true
            audio.play(Sfx.WARNING)
        }
        if (timeLeft <= 0f) {
            timeLeft = 0f
            triggerDeath(isTimeUp = true)
            return
        }

        // Grow/shrink freeze frame animation
        if (player.growTimer > 0f) {
            player.growTimer = max(0f, player.growTimer - dt)
            updateVisualEffects(dt)
            return
        }

        updatePlatforms(dt)
        updatePlayer(dt, input)
        updateBlocks(dt)
        updateItems(dt, this)
        updateEnemies(dt, this)
        updateFireballs(dt, this)
        updateBowserFlames(dt, this)
        updateHazards(dt, this)
        updateVisualEffects(dt)
        updateCamera()
        checkGoal()
    }

    private fun updatePlatforms(dt: Float) {
        platforms.forEach { p ->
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

    private fun updatePlayer(dt: Float, input: InputState) {
        if (player.invulnTimer > 0f) player.invulnTimer = max(0f, player.invulnTimer - dt)
        if (player.starTimer > 0f) player.starTimer = max(0f, player.starTimer - dt)
        if (player.fireCooldown > 0f) player.fireCooldown = max(0f, player.fireCooldown - dt)

        // Carry player with moving platform
        if (player.ridingPlatformIndex in platforms.indices) {
            val plat = platforms[player.ridingPlatformIndex]
            player.x += (plat.x - plat.prevX)
            player.y += (plat.y - plat.prevY)
        }
        player.ridingPlatformIndex = -1

        // Crouch toggle (Super/Fire Mario on ground)
        val wantCrouch = input.down && player.onGround && player.form != PlayerForm.SMALL
        if (wantCrouch != player.crouching) {
            val oldH = player.height
            player.crouching = wantCrouch
            player.y += (oldH - player.height)
        }

        // Fireball throw (Fire Mario)
        if (input.runJustPressed && player.form == PlayerForm.FIRE && player.fireCooldown <= 0f && !player.crouching) {
            if (fireballs.count { !it.exploding && it.active } < 2) {
                val fx = if (player.facingRight) player.x + player.width else player.x - 6f
                val fy = player.y + 8f
                fireballs.add(
                    Fireball(
                        x = fx,
                        y = fy,
                        vx = if (player.facingRight) 215f else -215f,
                        vy = 30f
                    )
                )
                player.fireCooldown = 0.16f
                audio.play(Sfx.FIREBALL)
            }
        }

        // Horizontal movement with NES momentum, run speed, and skid
        val maxSpeed = if (input.runHeld) 168f else 108f
        val accel = if (player.onGround) {
            if (input.runHeld) 340f else 260f
        } else {
            210f
        }
        val decel = if (player.onGround) 240f else 55f
        val skidDecel = 510f

        var moveDir = 0
        if (!player.crouching) {
            if (input.left && !input.right) moveDir = -1
            if (input.right && !input.left) moveDir = 1
        }

        player.skidding = false
        if (moveDir != 0) {
            val turning = (moveDir > 0 && player.vx < -25f) || (moveDir < 0 && player.vx > 25f)
            if (turning && player.onGround) {
                player.skidding = true
                player.vx += moveDir * skidDecel * dt
            } else {
                player.vx += moveDir * accel * dt
            }
            player.vx = player.vx.coerceIn(-maxSpeed, maxSpeed)
            player.facingRight = moveDir > 0
        } else {
            if (abs(player.vx) <= decel * dt) {
                player.vx = 0f
            } else {
                player.vx -= if (player.vx > 0) decel * dt else -decel * dt
            }
        }

        // Coyote time + jump buffer
        if (player.onGround) {
            player.coyoteTimer = 0.09f
            player.stompCombo = 0
        } else {
            player.coyoteTimer = max(0f, player.coyoteTimer - dt)
        }
        if (input.jumpJustPressed) {
            player.jumpBufferTimer = 0.11f
        } else {
            player.jumpBufferTimer = max(0f, player.jumpBufferTimer - dt)
        }

        if (player.jumpBufferTimer > 0f && player.coyoteTimer > 0f) {
            val speedBonus = (abs(player.vx) / 168f) * 34f
            player.vy = -(282f + speedBonus)
            player.onGround = false
            player.coyoteTimer = 0f
            player.jumpBufferTimer = 0f
            audio.play(if (player.form == PlayerForm.SMALL) Sfx.JUMP_SMALL else Sfx.JUMP_SUPER)
        }

        // Variable jump gravity
        val gravity = when {
            player.vy < 0f && input.jumpHeld -> 590f
            player.vy < 0f -> 1240f
            else -> 1120f
        }
        player.vy = (player.vy + gravity * dt).coerceAtMost(355f)

        // Move X & resolve solid tiles
        player.x += player.vx * dt
        val minAllowedX = max(0f, maxCameraX - 64f)
        val maxAllowedX = level.cols * TILE_SIZE - player.width
        if (player.x < minAllowedX) {
            player.x = minAllowedX
            if (player.vx < 0f) player.vx = 0f
        } else if (player.x > maxAllowedX) {
            player.x = maxAllowedX
            if (player.vx > 0f) player.vx = 0f
        }
        resolvePlayerHorizontalCollisions()

        // Move Y & resolve solid / one-way / moving platforms
        val prevBottom = player.y + player.height
        player.y += player.vy * dt
        player.onGround = false
        resolvePlayerVerticalCollisions(prevBottom)

        // Check floating coin pickup
        checkPlayerCoins()

        // Pit / Lava check
        if (player.y > WORLD_HEIGHT + 16f) {
            triggerDeath(isTimeUp = false)
            return
        }
        val footRow = floor((player.y + player.height - 2f) / TILE_SIZE).toInt()
        val midCol = floor((player.x + player.width / 2f) / TILE_SIZE).toInt()
        if (getTileChar(midCol, footRow) == 'L') {
            triggerDeath(isTimeUp = false)
            return
        }

        // Animation clock
        if (abs(player.vx) > 8f && player.onGround) {
            player.animTime += dt * (0.8f + abs(player.vx) / 72f)
        } else {
            player.animTime += dt
        }
    }

    private fun resolvePlayerHorizontalCollisions() {
        val topRow = floor((player.y + 1f) / TILE_SIZE).toInt()
        val botRow = floor((player.y + player.height - 1f) / TILE_SIZE).toInt()
        if (player.vx > 0f) {
            val rightCol = floor((player.x + player.width) / TILE_SIZE).toInt()
            for (r in topRow..botRow) {
                if (isSolid(rightCol, r)) {
                    player.x = rightCol * TILE_SIZE - player.width
                    player.vx = 0f
                    return
                }
            }
        } else if (player.vx < 0f) {
            val leftCol = floor(player.x / TILE_SIZE).toInt()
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
        val leftCol = floor((player.x + 1f) / TILE_SIZE).toInt()
        val rightCol = floor((player.x + player.width - 1f) / TILE_SIZE).toInt()

        if (player.vy >= 0f) {
            val botRow = floor((player.y + player.height) / TILE_SIZE).toInt()
            // Solid tiles
            for (c in leftCol..rightCol) {
                if (isSolid(c, botRow)) {
                    player.y = botRow * TILE_SIZE - player.height
                    player.vy = 0f
                    player.onGround = true
                    return
                }
            }
            // One-way treetop platforms ('=')
            for (c in leftCol..rightCol) {
                if (getTileChar(c, botRow) == '=') {
                    val tileTop = botRow * TILE_SIZE
                    if (prevBottom <= tileTop + 5f) {
                        player.y = tileTop - player.height
                        player.vy = 0f
                        player.onGround = true
                        return
                    }
                }
            }
            // Moving platforms
            val newBottom = player.y + player.height
            platforms.forEachIndexed { idx, plat ->
                val horizOverlap = player.x + player.width - 1f > plat.x && player.x + 1f < plat.x + plat.width
                if (horizOverlap && prevBottom <= plat.y + 6f && newBottom >= plat.y) {
                    player.y = plat.y - player.height
                    player.vy = 0f
                    player.onGround = true
                    player.ridingPlatformIndex = idx
                    return
                }
            }
        } else {
            val topRow = floor(player.y / TILE_SIZE).toInt()
            // Prefer block closest to player's horizontal center
            val centerCol = floor((player.x + player.width / 2f) / TILE_SIZE).toInt()
            val colsToCheck = (leftCol..rightCol).sortedBy { abs(it - centerCol) }
            for (c in colsToCheck) {
                val dyn = dynamicBlocks[blockKey(c, topRow)]
                val isHiddenBlock = dyn != null && dyn.initialType == 'H' && !dyn.hiddenRevealed
                if (isSolid(c, topRow) || isHiddenBlock) {
                    player.y = (topRow + 1) * TILE_SIZE
                    player.vy = 20f
                    hitBlockFromBelow(c, topRow)
                    return
                }
            }
        }
    }

    private fun hitBlockFromBelow(col: Int, row: Int) {
        val dyn = dynamicBlocks[blockKey(col, row)]
        if (dyn == null || dyn.broken) {
            audio.play(Sfx.BUMP)
            return
        }
        if (dyn.initialType == 'H' && !dyn.hiddenRevealed) {
            dyn.hiddenRevealed = true
            dyn.used = true
            dyn.bounceTimer = 0.16f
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
                        audio.play(Sfx.BREAK_BLOCK)
                        addScore(50, null, null)
                        val bx = col * TILE_SIZE
                        val by = row * TILE_SIZE
                        debris.add(BrickDebris(bx, by, -75f, -210f))
                        debris.add(BrickDebris(bx + 8f, by, 75f, -210f))
                        debris.add(BrickDebris(bx, by + 8f, -55f, -150f))
                        debris.add(BrickDebris(bx + 8f, by + 8f, 55f, -150f))
                    }
                    else -> {
                        audio.play(Sfx.BUMP)
                    }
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
                items.add(
                    ActiveItem(
                        type = type,
                        x = wx,
                        y = wy,
                        vx = if (type == ItemType.FIRE_FLOWER) 0f else 54f,
                        targetY = wy - TILE_SIZE
                    )
                )
                audio.play(Sfx.POWERUP_APPEARS)
            }
            "1up" -> {
                items.add(ActiveItem(type = ItemType.ONE_UP, x = wx, y = wy, vx = 54f, targetY = wy - TILE_SIZE))
                audio.play(Sfx.POWERUP_APPEARS)
            }
            "star" -> {
                items.add(ActiveItem(type = ItemType.STAR, x = wx, y = wy, vx = 68f, vy = -120f, targetY = wy - TILE_SIZE))
                audio.play(Sfx.POWERUP_APPEARS)
            }
            else -> addCoin(wx, wy)
        }
    }

    private fun bumpEnemiesAbove(col: Int, row: Int) {
        val bx = col * TILE_SIZE
        val by = row * TILE_SIZE
        enemies.forEach { e ->
            if (e.alive && !e.flipped && !e.squished) {
                val horiz = e.x + e.width > bx - 2f && e.x < bx + TILE_SIZE + 2f
                val onTop = abs((e.y + e.height) - by) < 8f
                if (horiz && onTop && e.type != EnemyType.BOWSER && e.type != EnemyType.PIRANHA) {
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
        val leftCol = floor(player.x / TILE_SIZE).toInt()
        val rightCol = floor((player.x + player.width) / TILE_SIZE).toInt()
        val topRow = floor(player.y / TILE_SIZE).toInt()
        val botRow = floor((player.y + player.height) / TILE_SIZE).toInt()
        for (r in topRow..botRow) {
            for (c in leftCol..rightCol) {
                val dyn = dynamicBlocks[blockKey(c, r)]
                if (dyn != null && dyn.initialType == 'C' && !dyn.broken) {
                    dyn.broken = true
                    audio.play(Sfx.COIN)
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
        addScore(200, wx, wy - 16f)
    }

    fun addScore(points: Int, wx: Float?, wy: Float?) {
        score += points
        if (score > highScore) {
            highScore = score
            onScoreChanged(highScore)
        }
        if (wx != null && wy != null) {
            floatingTexts.add(FloatingText(wx, wy, points.toString()))
        }
    }

    private fun updateBlocks(dt: Float) {
        dynamicBlocks.values.forEach { b ->
            if (b.bounceTimer > 0f) {
                b.bounceTimer = max(0f, b.bounceTimer - dt)
                val progress = 1f - b.bounceTimer / 0.16f
                b.bounceOffset = -sin(progress * Math.PI).toFloat() * 6f
            } else {
                b.bounceOffset = 0f
            }
        }
    }

    private fun updateVisualEffects(dt: Float) {
        val debIt = debris.iterator()
        while (debIt.hasNext()) {
            val d = debIt.next()
            d.vy += 680f * dt
            d.x += d.vx * dt
            d.y += d.vy * dt
            d.rot += 540f * dt
            d.life -= dt
            if (d.life <= 0f || d.y > WORLD_HEIGHT + 40f) debIt.remove()
        }
        val pcIt = popCoins.iterator()
        while (pcIt.hasNext()) {
            val pc = pcIt.next()
            pc.vy += 580f * dt
            pc.y += pc.vy * dt
            pc.animTime += dt
            pc.life -= dt
            if (pc.life <= 0f) pcIt.remove()
        }
        val ftIt = floatingTexts.iterator()
        while (ftIt.hasNext()) {
            val ft = ftIt.next()
            ft.y -= 28f * dt
            ft.life -= dt
            if (ft.life <= 0f) ftIt.remove()
        }
    }

    private fun updateCamera() {
        val levelPxWidth = level.cols * TILE_SIZE
        val targetX = player.x - viewportWidth * 0.36f
        val maxScroll = max(0f, levelPxWidth - viewportWidth)
        if (targetX > maxCameraX) {
            maxCameraX = min(targetX, maxScroll)
        }
        cameraX = targetX.coerceIn(max(0f, maxCameraX - 48f), maxScroll)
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
                        player.x = flagX - 10f
                        player.vx = 0f
                        player.vy = 0f
                        player.climbingFlag = true
                        stageClearTimer = 0f
                        phase = GamePhase.STAGE_CLEAR
                        audio.play(Sfx.FLAGPOLE)
                    }
                }
            }
            GoalType.PIPE -> {
                if (level.flagCol >= 0 && player.x + player.width >= level.flagCol * TILE_SIZE && player.y <= 10.2f * TILE_SIZE) {
                    stageClearTimer = 0f
                    phase = GamePhase.STAGE_CLEAR
                    audio.play(Sfx.PIPE)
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
                        audio.play(Sfx.BOWSER_FALLS)
                        phase = GamePhase.WORLD_CLEAR
                        stageClearTimer = 0f
                    }
                }
            }
        }
    }

    private fun updateStageClear(dt: Float, loadNextLevel: (Int) -> LevelData?) {
        stageClearTimer += dt
        updateVisualEffects(dt)

        if (level.goalType == GoalType.FLAG) {
            val poleBottomY = 12f * TILE_SIZE
            if (flagY < poleBottomY - 24f) {
                flagY += 110f * dt
            }
            if (player.climbingFlag) {
                if (player.y + player.height < poleBottomY) {
                    player.y += 110f * dt
                } else {
                    player.y = poleBottomY - player.height
                    player.climbingFlag = false
                    player.walkingToCastle = true
                    audio.play(Sfx.STAGE_CLEAR)
                }
            } else if (player.walkingToCastle) {
                val castleDoorX = (level.castleCol + 2) * TILE_SIZE
                if (player.x < castleDoorX) {
                    player.x += 58f * dt
                    player.animTime += dt * 1.4f
                } else {
                    player.walkingToCastle = false
                    player.castleEntered = true
                }
            }
            // Tally remaining time
            if (player.castleEntered && timeLeft > 0f) {
                val dec = min(timeLeft, dt * 180f)
                timeLeft -= dec
                score += (dec * 50f).toInt()
                if (score > highScore) {
                    highScore = score; onScoreChanged(highScore)
                }
            }
            if (stageClearTimer > 4.6f) {
                advanceToNextStage(loadNextLevel)
            }
        } else {
            // Pipe exit (1-2)
            if (stageClearTimer > 1.0f && stageClearTimer < 1.1f) {
                audio.play(Sfx.STAGE_CLEAR)
            }
            if (stageClearTimer > 2.4f) {
                advanceToNextStage(loadNextLevel)
            }
        }
    }

    private fun advanceToNextStage(loadNextLevel: (Int) -> LevelData?) {
        val next = loadNextLevel(levelIndex + 1)
        if (next != null) {
            levelIndex++
            loadLevel(next, keepForm = true)
            phase = GamePhase.INTRO
            introTimer = 1.6f
        } else {
            phase = GamePhase.WORLD_CLEAR
            stageClearTimer = 0f
        }
    }

    private fun updateWorldClear(dt: Float) {
        stageClearTimer += dt
        updateVisualEffects(dt)

        if (level.axeCol >= 0 && bridgeCollapseCol >= level.bridgeColStart) {
            bridgeCollapseTimer += dt
            if (bridgeCollapseTimer >= 0.08f) {
                bridgeCollapseTimer = 0f
                dynamicBlocks[blockKey(bridgeCollapseCol, level.bridgeRow)]?.broken = true
                bridgeCollapseCol--
                if (bridgeCollapseCol < level.bridgeColStart) {
                    enemies.filter { it.type == EnemyType.BOWSER }.forEach {
                        it.flipped = true
                        it.vy = 20f
                    }
                    audio.play(Sfx.WORLD_CLEAR)
                }
            }
        }
        enemies.filter { it.type == EnemyType.BOWSER && it.flipped }.forEach {
            it.vy += 460f * dt
            it.y += it.vy * dt
        }
        if (stageClearTimer > 2.6f && timeLeft > 0f) {
            val dec = min(timeLeft, dt * 150f)
            timeLeft -= dec
            score += (dec * 50f).toInt()
            if (score > highScore) {
                highScore = score; onScoreChanged(highScore)
            }
        }
    }

    fun hurtPlayer() {
        if (player.invulnTimer > 0f || player.starTimer > 0f || phase != GamePhase.PLAYING) return
        if (player.form != PlayerForm.SMALL) {
            val oldH = player.height
            previousForm = player.form
            player.form = PlayerForm.SMALL
            player.crouching = false
            player.y += (oldH - player.height)
            player.invulnTimer = 2.0f
            player.growTimer = 0.25f
            audio.play(Sfx.PIPE)
        } else {
            triggerDeath(isTimeUp = false)
        }
    }

    fun triggerDeath(isTimeUp: Boolean) {
        if (phase == GamePhase.DYING) return
        phase = GamePhase.DYING
        deathTimer = 0f
        player.vx = 0f
        player.vy = -240f
        bannerText = if (isTimeUp) "TIME UP" else ""
        audio.play(Sfx.MARIO_DIE)
    }

    private fun updateDying(dt: Float) {
        deathTimer += dt
        if (deathTimer > 0.35f) {
            player.vy += 580f * dt
            player.y += player.vy * dt
        }
        if (deathTimer > 2.5f) {
            lives--
            if (lives <= 0) {
                audio.play(Sfx.GAME_OVER)
                phase = if (bannerText == "TIME UP") GamePhase.TIME_UP else GamePhase.GAME_OVER
            } else {
                loadLevel(level, keepForm = false)
                phase = GamePhase.INTRO
                introTimer = 1.5f
            }
        }
    }

    fun getTileChar(col: Int, row: Int): Char {
        if (col < 0 || col >= level.cols || row < 0 || row >= level.rows) return '.'
        val ch = level.grid[row][col]
        if (ch == 'B' || ch == 'C' || ch == 'D') {
            val dyn = dynamicBlocks[blockKey(col, row)]
            if (dyn != null && dyn.broken) return '.'
        }
        return ch
    }

    fun isSolid(col: Int, row: Int): Boolean {
        if (row < 0) return false
        if (col < 0 || col >= level.cols || row >= level.rows) return false
        val ch = getTileChar(col, row)
        return when (ch) {
            '#', 'B', '?', 'D' -> true
            'H' -> dynamicBlocks[blockKey(col, row)]?.hiddenRevealed == true
            else -> false
        }
    }

    fun rectsOverlap(
        ax: Float, ay: Float, aw: Float, ah: Float,
        bx: Float, by: Float, bw: Float, bh: Float
    ): Boolean = ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by
}
