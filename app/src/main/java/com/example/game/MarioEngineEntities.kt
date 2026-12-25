package com.example.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal fun MarioEngine.updateItems(dt: Float) {
    var i = items.size - 1
    while (i >= 0) {
        val item = items[i]
        item.animTime += dt
        if (item.emerging) {
            item.y -= 28f * dt
            if (item.y <= item.targetY) {
                item.y = item.targetY
                item.emerging = false
                if (item.type == ItemType.STAR) item.vy = -175f
            }
            i--
            continue
        }

        if (item.type != ItemType.FIRE_FLOWER) {
            item.vy = (item.vy + 680f * dt).coerceAtMost(280f)
            item.x += item.vx * dt
            val midRow = fastFloor((item.y + 8f) * INV_TILE_SIZE)
            if (item.vx > 0f) {
                val rc = fastFloor((item.x + 15f) * INV_TILE_SIZE)
                if (isSolid(rc, midRow)) {
                    item.x = rc * TILE_SIZE - 16f
                    item.vx = -abs(item.vx)
                }
            } else if (item.vx < 0f) {
                val lc = fastFloor(item.x * INV_TILE_SIZE)
                if (isSolid(lc, midRow)) {
                    item.x = (lc + 1) * TILE_SIZE
                    item.vx = abs(item.vx)
                }
            }
            item.y += item.vy * dt
            val footRow = fastFloor((item.y + 16f) * INV_TILE_SIZE)
            val lc = fastFloor((item.x + 2f) * INV_TILE_SIZE)
            val rc = fastFloor((item.x + 13f) * INV_TILE_SIZE)
            if (item.vy >= 0f && (isSolid(lc, footRow) || isSolid(rc, footRow))) {
                item.y = footRow * TILE_SIZE - 16f
                item.vy = if (item.type == ItemType.STAR) -168f else 0f
            }
        }

        if (item.y > WORLD_HEIGHT + 32f) {
            items.swapRemoveAt(i)
            i--
            continue
        }

        if (rectsOverlap(player.x, player.y, player.width, player.height, item.x, item.y, 16f, 16f)) {
            when (item.type) {
                ItemType.MUSHROOM -> {
                    if (player.form == PlayerForm.SMALL) {
                        player.y -= 13f
                        player.form = PlayerForm.SUPER
                        player.growTimer = 0.24f
                    }
                    audio.play(Sfx.POWERUP)
                    if (highParticles) spawnSparkBurst(item.x + 8f, item.y + 8f, 0xFFFF5533, 8)
                    addScore(1000, item.x, item.y)
                }
                ItemType.FIRE_FLOWER -> {
                    if (player.form == PlayerForm.SMALL) player.y -= 13f
                    player.form = PlayerForm.FIRE
                    player.growTimer = 0.22f
                    audio.play(Sfx.POWERUP)
                    if (highParticles) spawnSparkBurst(item.x + 8f, item.y + 8f, 0xFFFCD820, 8)
                    addScore(1000, item.x, item.y)
                }
                ItemType.STAR -> {
                    player.starTimer = 10f
                    audio.play(Sfx.POWERUP)
                    if (highParticles) spawnSparkBurst(item.x + 8f, item.y + 8f, 0xFFFFFF88, 12)
                    addScore(1000, item.x, item.y)
                    syncMusic()
                }
                ItemType.ONE_UP -> {
                    lives++
                    audio.play(Sfx.ONE_UP)
                    if (highParticles) spawnSparkBurst(item.x + 8f, item.y + 8f, 0xFF00E800, 8)
                    floatingTexts.add(FloatingText(item.x, item.y, "1UP"))
                }
            }
            items.swapRemoveAt(i)
        }
        i--
    }
}

internal fun MarioEngine.updateEnemies(dt: Float) {
    val activeRight = cameraX + viewportWidth + 64f
    val activeLeft = cameraX - 120f
    val n = enemies.size

    var idx = 0
    while (idx < n) {
        val e = enemies[idx]
        idx++
        if (!e.alive) continue
        if (!e.active) {
            if (e.x <= activeRight && e.x >= activeLeft) e.active = true else continue
        }
        e.animTime += dt
        if (e.kickGraceTimer > 0f) e.kickGraceTimer = (e.kickGraceTimer - dt).coerceAtLeast(0f)

        if (e.squished) {
            e.squishTimer += dt
            if (e.squishTimer > 0.55f) e.alive = false
            continue
        }

        if (e.flipped) {
            e.vy += 600f * dt
            e.x += e.vx * dt
            e.y += e.vy * dt
            if (e.y > WORLD_HEIGHT + 48f) e.alive = false
            continue
        }

        when (e.type) {
            EnemyType.PIRANHA -> {
                val playerNearPipe = abs((player.x + player.width * 0.5f) - (e.x + 8f)) < 24f
                e.piranhaPhase += dt * 1.15f
                val wave = sin(e.piranhaPhase)
                val targetOffset = if (wave > 0f) -wave * 24f else 0f
                if (!(playerNearPipe && e.y >= e.baseY - 2f)) {
                    e.y = e.baseY + targetOffset
                }
                if (e.y < e.baseY - 6f && rectsOverlap(player.x + 2f, player.y + 2f, player.width - 4f, player.height - 2f, e.x + 2f, e.y + 2f, e.width - 4f, e.height - 2f)) {
                    if (player.starTimer > 0f) {
                        e.flipped = true; e.vy = -150f; addScore(200, e.x, e.y); audio.play(Sfx.KICK)
                    } else {
                        hurtPlayer()
                    }
                }
            }
            EnemyType.BOWSER -> {
                e.vy = (e.vy + 540f * dt).coerceAtMost(260f)
                e.x += e.vx * dt
                if (e.x <= e.patrolMinX) {
                    e.x = e.patrolMinX; e.vx = 20f
                } else if (e.x >= e.patrolMaxX) {
                    e.x = e.patrolMaxX; e.vx = -20f
                }
                e.facingRight = player.x > e.x
                e.jumpTimer -= dt
                if (e.jumpTimer <= 0f) {
                    e.jumpTimer = 2.4f
                    e.vy = -155f
                }
                e.y += e.vy * dt
                val footRow = fastFloor((e.y + e.height) * INV_TILE_SIZE)
                val mc = fastFloor((e.x + e.width * 0.5f) * INV_TILE_SIZE)
                if (e.vy >= 0f && isSolid(mc, footRow)) {
                    e.y = footRow * TILE_SIZE - e.height
                    e.vy = 0f
                }
                e.fireTimer -= dt
                if (e.fireTimer <= 0f && abs(player.x - e.x) < 290f) {
                    e.fireTimer = 2.6f
                    val dir = if (player.x < e.x) -1f else 1f
                    bowserFlames.add(
                        BowserFlame(
                            x = if (dir < 0) e.x - 18f else e.x + e.width,
                            y = e.y + 8f + (if ((e.animTime * 10).toInt() and 1 == 0) 0f else 10f),
                            vx = dir * 86f
                        )
                    )
                    audio.play(Sfx.BOWSER_FIRE)
                }
                if (rectsOverlap(player.x + 2f, player.y + 2f, player.width - 4f, player.height - 4f, e.x + 4f, e.y + 4f, e.width - 8f, e.height - 6f)) {
                    hurtPlayer()
                }
            }
            else -> {
                e.vy = (e.vy + 680f * dt).coerceAtMost(290f)
                val moveVx = if (e.inShell && !e.shellMoving) 0f else e.vx
                e.x += moveVx * dt
                e.facingRight = moveVx > 0f

                if (e.type == EnemyType.KOOPA_RED && !e.inShell) {
                    val frontX = if (moveVx > 0) e.x + e.width + 2f else e.x - 2f
                    val frontCol = fastFloor(frontX * INV_TILE_SIZE)
                    val belowRow = fastFloor((e.y + e.height + 4f) * INV_TILE_SIZE)
                    if (!isSolid(frontCol, belowRow) && getTileChar(frontCol, belowRow) != '=') {
                        e.vx = -e.vx
                    }
                }

                val midRow = fastFloor((e.y + e.height * 0.5f) * INV_TILE_SIZE)
                if (moveVx > 0f) {
                    val rc = fastFloor((e.x + e.width) * INV_TILE_SIZE)
                    if (isSolid(rc, midRow)) {
                        e.x = rc * TILE_SIZE - e.width
                        e.vx = -abs(e.vx)
                    }
                } else if (moveVx < 0f) {
                    val lc = fastFloor(e.x * INV_TILE_SIZE)
                    if (isSolid(lc, midRow)) {
                        e.x = (lc + 1) * TILE_SIZE
                        e.vx = abs(e.vx)
                    }
                }

                e.y += e.vy * dt
                val footRow = fastFloor((e.y + e.height) * INV_TILE_SIZE)
                val lc = fastFloor((e.x + 2f) * INV_TILE_SIZE)
                val rc = fastFloor((e.x + e.width - 2f) * INV_TILE_SIZE)
                if (e.vy >= 0f && (isSolid(lc, footRow) || isSolid(rc, footRow) || getTileChar(lc, footRow) == '=' || getTileChar(rc, footRow) == '=')) {
                    e.y = footRow * TILE_SIZE - e.height
                    e.vy = 0f
                }

                if (e.y > WORLD_HEIGHT + 36f) {
                    e.alive = false
                    continue
                }

                if (e.inShell && e.shellMoving) {
                    for (j in 0 until n) {
                        val other = enemies[j]
                        if (other !== e && other.alive && !other.flipped && !other.squished && other.type != EnemyType.BOWSER) {
                            if (rectsOverlap(e.x, e.y, e.width, e.height, other.x, other.y, other.width, other.height)) {
                                other.flipped = true
                                other.vy = -170f
                                other.vx = if (e.vx > 0) 60f else -60f
                                audio.play(Sfx.KICK)
                                if (highParticles) spawnSparkBurst(other.x + 7f, other.y + 7f, 0xFFFCD820, 5)
                                addScore(200, other.x, other.y)
                            }
                        }
                    }
                }

                if (rectsOverlap(player.x + 1f, player.y + 1f, player.width - 2f, player.height - 1f, e.x + 1f, e.y + 1f, e.width - 2f, e.height - 1f)) {
                    if (player.starTimer > 0f) {
                        e.flipped = true
                        e.vy = -180f
                        e.vx = if (player.x < e.x) 70f else -70f
                        audio.play(Sfx.KICK)
                        if (highParticles) spawnSparkBurst(e.x + 7f, e.y + 7f, 0xFFFFFF88, 6)
                        addScore(200, e.x, e.y)
                        continue
                    }

                    val playerFalling = player.vy > 0f
                    val stomping = playerFalling && (player.y + player.height - player.vy * dt) <= (e.y + e.height * 0.6f)

                    if (stomping) {
                        player.vy = -238f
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
                            audio.playStomp(player.stompCombo)
                            if (highParticles) spawnDustPuff(e.x + 7f, e.y + 12f, 4)
                            addScore(pts, e.x, e.y)
                        } else {
                            if (!e.inShell) {
                                e.inShell = true
                                e.shellMoving = false
                                e.y += 8f
                                audio.playStomp(player.stompCombo)
                                addScore(pts, e.x, e.y)
                            } else if (e.shellMoving) {
                                e.shellMoving = false
                                e.vx = 0f
                                audio.playStomp(1)
                            } else {
                                e.shellMoving = true
                                e.vx = if (player.x + player.width * 0.5f < e.x + e.width * 0.5f) 158f else -158f
                                audio.play(Sfx.KICK)
                                addScore(400, e.x, e.y)
                            }
                        }
                    } else if (e.inShell && !e.shellMoving) {
                        e.shellMoving = true
                        e.kickGraceTimer = 0.18f
                        val kickRight = player.x + player.width * 0.5f < e.x + e.width * 0.5f
                        e.vx = if (kickRight) 158f else -158f
                        e.x += if (kickRight) 4f else -4f
                        audio.play(Sfx.KICK)
                        addScore(400, e.x, e.y)
                    } else if (e.kickGraceTimer <= 0f) {
                        hurtPlayer()
                    }
                }
            }
        }
    }
}

internal fun MarioEngine.updateFireballs(dt: Float) {
    var i = fireballs.size - 1
    while (i >= 0) {
        val fb = fireballs[i]
        if (fb.exploding) {
            fb.explodeTimer += dt
            if (fb.explodeTimer >= 0.21f) fireballs.swapRemoveAt(i)
            i--
            continue
        }
        fb.life -= dt

        // 1. Horizontal move + strict wall collision check
        fb.x += fb.vx * dt
        val midRow = fastFloor((fb.y + 4f) * INV_TILE_SIZE)
        val hitWall = if (fb.vx > 0f) {
            isSolid(fastFloor((fb.x + 8f) * INV_TILE_SIZE), midRow)
        } else {
            isSolid(fastFloor(fb.x * INV_TILE_SIZE), midRow)
        }
        if (hitWall) {
            fb.active = false
            fb.exploding = true
            fb.vx = 0f
            fb.vy = 0f
            audio.play(Sfx.BUMP, gain = 0.55f)
            if (highParticles) spawnSparkBurst(fb.x + 4f, fb.y + 4f, 0xFFFC9838, 6)
            i--
            continue
        }

        // 2. Vertical move + floor bounce / ceiling impact
        fb.vy = (fb.vy + 640f * dt).coerceAtMost(245f)
        fb.y += fb.vy * dt
        val lc = fastFloor((fb.x + 1f) * INV_TILE_SIZE)
        val rc = fastFloor((fb.x + 7f) * INV_TILE_SIZE)
        if (fb.vy > 0f) {
            val footRow = fastFloor((fb.y + 8f) * INV_TILE_SIZE)
            if (isSolid(lc, footRow) || isSolid(rc, footRow)) {
                fb.y = footRow * TILE_SIZE - 8f
                fb.vy = -168f
                if (highParticles) spawnSparkBurst(fb.x + 4f, fb.y + 8f, 0xFFFFB830, 3)
            }
        } else {
            val topRow = fastFloor(fb.y * INV_TILE_SIZE)
            if (isSolid(lc, topRow) || isSolid(rc, topRow)) {
                fb.y = (topRow + 1) * TILE_SIZE
                fb.vy = 45f
            }
        }

        // Pooled ember trail particle (zero alloc!)
        if (highParticles && Random.nextFloat() < 0.45f) {
            spawnParticle(
                fb.x + 4f,
                fb.y + 4f,
                -fb.vx * 0.08f,
                -18f + Random.nextFloat() * 36f,
                if (Random.nextBoolean()) 0xFFFFA020L else 0xFFFF5010L,
                2.0f,
                0.22f
            )
        }

        if (fb.life <= 0f || fb.y > WORLD_HEIGHT + 16f || fb.x < cameraX - 24f || fb.x > cameraX + viewportWidth + 32f) {
            fireballs.swapRemoveAt(i)
            i--
            continue
        }

        // 3. Enemy hit check
        for (j in 0 until enemies.size) {
            val e = enemies[j]
            if (!e.alive || e.flipped || e.squished) continue
            if (rectsOverlap(fb.x, fb.y, 8f, 8f, e.x, e.y, e.width, e.height)) {
                fb.active = false
                fb.exploding = true
                fb.vx = 0f
                fb.vy = 0f
                if (highParticles) spawnSparkBurst(fb.x + 4f, fb.y + 4f, 0xFFFF5533, 8)
                if (e.type == EnemyType.BOWSER) {
                    e.hp--
                    if (highParticles) spawnSparkBurst(e.x + 14f, e.y + 12f, 0xFFFFB830, 6)
                    if (e.hp <= 0) {
                        e.flipped = true
                        e.vy = -145f
                        audio.play(Sfx.BOWSER_FALLS)
                        addScore(5000, e.x, e.y)
                    } else {
                        audio.play(Sfx.BUMP, gain = 0.9f, rate = 0.8f)
                    }
                } else {
                    e.flipped = true
                    e.vy = -145f
                    e.vx = if (e.x >= fb.x) 48f else -48f
                    audio.play(Sfx.KICK)
                    addScore(200, e.x, e.y)
                }
                break
            }
        }
        i--
    }
}

internal fun MarioEngine.updateBowserFlames(dt: Float) {
    var i = bowserFlames.size - 1
    while (i >= 0) {
        val bf = bowserFlames[i]
        bf.x += bf.vx * dt
        bf.animTime += dt
        if (bf.x < cameraX - 60f || bf.x > cameraX + viewportWidth + 60f) {
            bowserFlames.swapRemoveAt(i)
            i--
            continue
        }
        if (rectsOverlap(player.x + 2f, player.y + 2f, player.width - 4f, player.height - 4f, bf.x + 2f, bf.y + 1f, 20f, 6f)) {
            hurtPlayer()
        }
        i--
    }
}

internal fun MarioEngine.updateHazards(dt: Float) {
    val px = player.x + 2f
    val py = player.y + 2f
    val pw = player.width - 4f
    val ph = player.height - 4f

    for (k in 0 until firebars.size) {
        val fb = firebars[k]
        fb.angle += fb.angularSpeed * 0.78f * dt
        val ca = cos(fb.angle)
        val sa = sin(fb.angle)
        for (i in 1 until fb.length) {
            val r = i * 8f
            val fx = fb.centerX + ca * r
            val fy = fb.centerY + sa * r
            if (rectsOverlap(px, py, pw, ph, fx - 3f, fy - 3f, 6f, 6f)) {
                hurtPlayer()
            }
        }
    }
    for (k in 0 until podoboos.size) {
        val pd = podoboos[k]
        if (pd.waitTimer > 0f) {
            pd.waitTimer -= dt
            if (pd.waitTimer <= 0f) {
                pd.y = pd.baseY
                pd.vy = -275f
            }
        } else {
            pd.vy += 350f * dt
            pd.y += pd.vy * dt
            if (pd.y >= pd.baseY && pd.vy > 0f) {
                pd.y = pd.baseY
                pd.waitTimer = 1.85f
            }
            if (rectsOverlap(px, py, pw, ph, pd.x + 3f, pd.y + 3f, 10f, 10f)) {
                hurtPlayer()
            }
        }
    }
}
