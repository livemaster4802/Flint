package com.example.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

internal fun MarioEngine.updateItems(dt: Float, engine: MarioEngine) {
    val it = items.iterator()
    while (it.hasNext()) {
        val item = it.next()
        item.animTime += dt
        if (item.emerging) {
            item.y -= 28f * dt
            if (item.y <= item.targetY) {
                item.y = item.targetY
                item.emerging = false
                if (item.type == ItemType.STAR) item.vy = -170f
            }
            continue
        }

        if (item.type != ItemType.FIRE_FLOWER) {
            item.vy = (item.vy + 680f * dt).coerceAtMost(280f)
            item.x += item.vx * dt
            // Wall bounce
            val midRow = floor((item.y + 8f) / TILE_SIZE).toInt()
            if (item.vx > 0f) {
                val rc = floor((item.x + 15f) / TILE_SIZE).toInt()
                if (isSolid(rc, midRow)) {
                    item.x = rc * TILE_SIZE - 16f
                    item.vx = -abs(item.vx)
                }
            } else if (item.vx < 0f) {
                val lc = floor(item.x / TILE_SIZE).toInt()
                if (isSolid(lc, midRow)) {
                    item.x = (lc + 1) * TILE_SIZE
                    item.vx = abs(item.vx)
                }
            }
            // Floor landing (or bounce for Star)
            item.y += item.vy * dt
            val footRow = floor((item.y + 16f) / TILE_SIZE).toInt()
            val lc = floor((item.x + 2f) / TILE_SIZE).toInt()
            val rc = floor((item.x + 13f) / TILE_SIZE).toInt()
            if (item.vy >= 0f && (isSolid(lc, footRow) || isSolid(rc, footRow))) {
                item.y = footRow * TILE_SIZE - 16f
                item.vy = if (item.type == ItemType.STAR) -195f else 0f
            }
        }

        if (item.y > WORLD_HEIGHT + 32f) {
            it.remove()
            continue
        }

        if (rectsOverlap(player.x, player.y, player.width, player.height, item.x, item.y, 16f, 16f)) {
            when (item.type) {
                ItemType.MUSHROOM -> {
                    if (player.form == PlayerForm.SMALL) {
                        player.y -= 13f
                        player.form = PlayerForm.SUPER
                        player.growTimer = 0.25f
                    }
                    playSfxSafe(Sfx.POWERUP)
                    addScore(1000, item.x, item.y)
                }
                ItemType.FIRE_FLOWER -> {
                    if (player.form == PlayerForm.SMALL) {
                        player.y -= 13f
                    }
                    player.form = PlayerForm.FIRE
                    player.growTimer = 0.22f
                    playSfxSafe(Sfx.POWERUP)
                    addScore(1000, item.x, item.y)
                }
                ItemType.STAR -> {
                    player.starTimer = 10f
                    playSfxSafe(Sfx.POWERUP)
                    addScore(1000, item.x, item.y)
                }
                ItemType.ONE_UP -> {
                    lives++
                    playSfxSafe(Sfx.ONE_UP)
                    floatingTexts.add(FloatingText(item.x, item.y, "1UP"))
                }
            }
            it.remove()
        }
    }
}

internal fun MarioEngine.updateEnemies(dt: Float, engine: MarioEngine) {
    val activeRight = cameraX + viewportWidth + 64f
    val activeLeft = cameraX - 120f

    enemies.forEach { e ->
        if (!e.alive) return@forEach
        if (!e.active) {
            if (e.x <= activeRight && e.x >= activeLeft) e.active = true else return@forEach
        }
        e.animTime += dt

        if (e.squished) {
            e.squishTimer += dt
            if (e.squishTimer > 0.55f) e.alive = false
            return@forEach
        }

        if (e.flipped) {
            e.vy += 600f * dt
            e.x += e.vx * dt
            e.y += e.vy * dt
            if (e.y > WORLD_HEIGHT + 48f) e.alive = false
            return@forEach
        }

        when (e.type) {
            EnemyType.PIRANHA -> {
                val playerNearPipe = abs((player.x + player.width / 2f) - (e.x + 8f)) < 24f
                e.piranhaPhase += dt * 1.15f
                val wave = sin(e.piranhaPhase)
                val targetOffset = if (wave > 0f) -wave * 24f else 0f
                if (!(playerNearPipe && e.y >= e.baseY - 2f)) {
                    e.y = e.baseY + targetOffset
                }
                if (e.y < e.baseY - 6f && rectsOverlap(player.x + 2f, player.y + 2f, player.width - 4f, player.height - 2f, e.x + 2f, e.y + 2f, e.width - 4f, e.height - 2f)) {
                    if (player.starTimer > 0f) {
                        e.flipped = true; e.vy = -150f; addScore(200, e.x, e.y); playSfxSafe(Sfx.KICK)
                    } else {
                        hurtPlayer()
                    }
                }
            }
            EnemyType.BOWSER -> {
                e.vy = (e.vy + 540f * dt).coerceAtMost(260f)
                e.x += e.vx * dt
                if (e.x <= e.patrolMinX) {
                    e.x = e.patrolMinX; e.vx = 24f
                } else if (e.x >= e.patrolMaxX) {
                    e.x = e.patrolMaxX; e.vx = -24f
                }
                e.facingRight = player.x > e.x
                e.jumpTimer -= dt
                if (e.jumpTimer <= 0f) {
                    e.jumpTimer = 2.1f
                    e.vy = -175f
                }
                e.y += e.vy * dt
                val footRow = floor((e.y + e.height) / TILE_SIZE).toInt()
                val mc = floor((e.x + e.width / 2f) / TILE_SIZE).toInt()
                if (e.vy >= 0f && isSolid(mc, footRow)) {
                    e.y = footRow * TILE_SIZE - e.height
                    e.vy = 0f
                }
                e.fireTimer -= dt
                if (e.fireTimer <= 0f && abs(player.x - e.x) < 280f) {
                    e.fireTimer = 2.2f
                    val dir = if (player.x < e.x) -1f else 1f
                    bowserFlames.add(
                        BowserFlame(
                            x = if (dir < 0) e.x - 18f else e.x + e.width,
                            y = e.y + 8f + (if ((e.animTime * 10).toInt() % 2 == 0) 0f else 10f),
                            vx = dir * 105f
                        )
                    )
                    playSfxSafe(Sfx.BOWSER_FIRE)
                }
                if (rectsOverlap(player.x + 2f, player.y + 2f, player.width - 4f, player.height - 4f, e.x + 4f, e.y + 4f, e.width - 8f, e.height - 6f)) {
                    hurtPlayer()
                }
            }
            else -> {
                // Goomba & Koopa physics
                e.vy = (e.vy + 680f * dt).coerceAtMost(290f)
                val moveVx = if (e.inShell && !e.shellMoving) 0f else e.vx
                e.x += moveVx * dt
                e.facingRight = moveVx > 0f

                // Red Koopa smart edge turnaround when walking
                if (e.type == EnemyType.KOOPA_RED && !e.inShell) {
                    val frontX = if (moveVx > 0) e.x + e.width + 2f else e.x - 2f
                    val frontCol = floor(frontX / TILE_SIZE).toInt()
                    val belowRow = floor((e.y + e.height + 4f) / TILE_SIZE).toInt()
                    if (!isSolid(frontCol, belowRow) && getTileChar(frontCol, belowRow) != '=') {
                        e.vx = -e.vx
                    }
                }

                // Wall bounce
                val midRow = floor((e.y + e.height * 0.5f) / TILE_SIZE).toInt()
                if (moveVx > 0f) {
                    val rc = floor((e.x + e.width) / TILE_SIZE).toInt()
                    if (isSolid(rc, midRow)) {
                        e.x = rc * TILE_SIZE - e.width
                        e.vx = -abs(e.vx)
                    }
                } else if (moveVx < 0f) {
                    val lc = floor(e.x / TILE_SIZE).toInt()
                    if (isSolid(lc, midRow)) {
                        e.x = (lc + 1) * TILE_SIZE
                        e.vx = abs(e.vx)
                    }
                }

                // Floor collision
                e.y += e.vy * dt
                val footRow = floor((e.y + e.height) / TILE_SIZE).toInt()
                val lc = floor((e.x + 2f) / TILE_SIZE).toInt()
                val rc = floor((e.x + e.width - 2f) / TILE_SIZE).toInt()
                if (e.vy >= 0f && (isSolid(lc, footRow) || isSolid(rc, footRow) || getTileChar(lc, footRow) == '=' || getTileChar(rc, footRow) == '=')) {
                    e.y = footRow * TILE_SIZE - e.height
                    e.vy = 0f
                }

                if (e.y > WORLD_HEIGHT + 36f || e.x < cameraX - 240f) {
                    e.alive = false
                    return@forEach
                }

                // Moving shell kills other enemies
                if (e.inShell && e.shellMoving) {
                    enemies.forEach { other ->
                        if (other !== e && other.alive && !other.flipped && !other.squished && other.type != EnemyType.BOWSER) {
                            if (rectsOverlap(e.x, e.y, e.width, e.height, other.x, other.y, other.width, other.height)) {
                                other.flipped = true
                                other.vy = -170f
                                other.vx = if (e.vx > 0) 60f else -60f
                                playSfxSafe(Sfx.KICK)
                                addScore(200, other.x, other.y)
                            }
                        }
                    }
                }

                // Player vs Enemy
                if (rectsOverlap(player.x + 1f, player.y + 1f, player.width - 2f, player.height - 1f, e.x + 1f, e.y + 1f, e.width - 2f, e.height - 1f)) {
                    if (player.starTimer > 0f) {
                        e.flipped = true
                        e.vy = -180f
                        e.vx = if (player.x < e.x) 70f else -70f
                        playSfxSafe(Sfx.KICK)
                        addScore(200, e.x, e.y)
                        return@forEach
                    }

                    val playerFalling = player.vy > 0f
                    val stomping = playerFalling && (player.y + player.height - player.vy * dt) <= (e.y + e.height * 0.58f)

                    if (stomping) {
                        player.vy = -215f
                        player.stompCombo++
                        val pts = when (player.stompCombo) {
                            1 -> 100
                            2 -> 200
                            3 -> 400
                            4 -> 800
                            else -> 1000
                        }
                        if (e.type == EnemyType.GOOMBA || e.type == EnemyType.GOOMBA_UG) {
                            e.squished = true
                            e.squishTimer = 0f
                            playSfxSafe(Sfx.STOMP)
                            addScore(pts, e.x, e.y)
                        } else {
                            if (!e.inShell) {
                                e.inShell = true
                                e.shellMoving = false
                                e.y += 8f
                                playSfxSafe(Sfx.STOMP)
                                addScore(pts, e.x, e.y)
                            } else if (e.shellMoving) {
                                e.shellMoving = false
                                e.vx = 0f
                                playSfxSafe(Sfx.STOMP)
                            } else {
                                e.shellMoving = true
                                e.vx = if (player.x + player.width / 2f < e.x + e.width / 2f) 185f else -185f
                                playSfxSafe(Sfx.KICK)
                                addScore(400, e.x, e.y)
                            }
                        }
                    } else if (e.inShell && !e.shellMoving) {
                        e.shellMoving = true
                        val kickRight = player.x + player.width / 2f < e.x + e.width / 2f
                        e.vx = if (kickRight) 185f else -185f
                        e.x += if (kickRight) 4f else -4f
                        playSfxSafe(Sfx.KICK)
                        addScore(400, e.x, e.y)
                    } else {
                        hurtPlayer()
                    }
                }
            }
        }
    }
}

internal fun MarioEngine.updateFireballs(dt: Float, engine: MarioEngine) {
    val it = fireballs.iterator()
    while (it.hasNext()) {
        val fb = it.next()
        if (fb.exploding) {
            fb.explodeTimer += dt
            if (fb.explodeTimer >= 0.16f) it.remove()
            continue
        }
        fb.life -= dt
        fb.vy = (fb.vy + 760f * dt).coerceAtMost(280f)
        fb.x += fb.vx * dt
        fb.y += fb.vy * dt

        val col = floor((fb.x + 4f) / TILE_SIZE).toInt()
        val row = floor((fb.y + 4f) / TILE_SIZE).toInt()
        val footRow = floor((fb.y + 8f) / TILE_SIZE).toInt()

        if (isSolid(col, row) && fb.vy <= 40f) {
            fb.exploding = true
            playSfxSafe(Sfx.BUMP)
            continue
        }
        if (fb.vy > 0f && isSolid(col, footRow)) {
            fb.y = footRow * TILE_SIZE - 8f
            fb.vy = -175f
        }
        if (fb.life <= 0f || fb.y > WORLD_HEIGHT + 16f || fb.x < cameraX - 24f || fb.x > cameraX + viewportWidth + 32f) {
            it.remove()
            continue
        }

        // Hit enemies
        for (e in enemies) {
            if (!e.alive || e.flipped || e.squished) continue
            if (rectsOverlap(fb.x, fb.y, 8f, 8f, e.x, e.y, e.width, e.height)) {
                fb.exploding = true
                if (e.type == EnemyType.BOWSER) {
                    e.hp--
                    playSfxSafe(Sfx.KICK)
                    if (e.hp <= 0) {
                        e.flipped = true
                        e.vy = -160f
                        playSfxSafe(Sfx.BOWSER_FALLS)
                        addScore(5000, e.x, e.y)
                    }
                } else {
                    e.flipped = true
                    e.vy = -160f
                    e.vx = if (fb.vx > 0) 55f else -55f
                    playSfxSafe(Sfx.KICK)
                    addScore(200, e.x, e.y)
                }
                break
            }
        }
    }
}

internal fun MarioEngine.updateBowserFlames(dt: Float, engine: MarioEngine) {
    val it = bowserFlames.iterator()
    while (it.hasNext()) {
        val bf = it.next()
        bf.x += bf.vx * dt
        bf.animTime += dt
        if (bf.x < cameraX - 60f || bf.x > cameraX + viewportWidth + 60f) {
            it.remove()
            continue
        }
        if (rectsOverlap(player.x + 2f, player.y + 2f, player.width - 4f, player.height - 4f, bf.x + 2f, bf.y + 1f, 20f, 6f)) {
            hurtPlayer()
        }
    }
}

internal fun MarioEngine.updateHazards(dt: Float, engine: MarioEngine) {
    firebars.forEach { fb ->
        fb.angle += fb.angularSpeed * dt
        for (i in 1 until fb.length) {
            val fx = fb.centerX + cos(fb.angle) * (i * 8f)
            val fy = fb.centerY + sin(fb.angle) * (i * 8f)
            if (rectsOverlap(player.x + 2f, player.y + 2f, player.width - 4f, player.height - 4f, fx - 3f, fy - 3f, 6f, 6f)) {
                hurtPlayer()
            }
        }
    }
    podoboos.forEach { pd ->
        if (pd.waitTimer > 0f) {
            pd.waitTimer -= dt
            if (pd.waitTimer <= 0f) {
                pd.y = pd.baseY
                pd.vy = -310f
            }
        } else {
            pd.vy += 410f * dt
            pd.y += pd.vy * dt
            if (pd.y >= pd.baseY && pd.vy > 0f) {
                pd.y = pd.baseY
                pd.waitTimer = 1.6f
            }
            if (rectsOverlap(player.x + 2f, player.y + 2f, player.width - 4f, player.height - 4f, pd.x + 3f, pd.y + 3f, 10f, 10f)) {
                hurtPlayer()
            }
        }
    }
}

private fun MarioEngine.playSfxSafe(sfx: Sfx) {
    audio.play(sfx)
}
