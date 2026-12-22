package com.example.game

import androidx.compose.runtime.Immutable

const val TILE_SIZE = 16f
const val WORLD_ROWS = 15
const val WORLD_HEIGHT = WORLD_ROWS * TILE_SIZE // 240f NES logical height

enum class GamePhase {
    TITLE,
    INTRO,
    PLAYING,
    PAUSED,
    DYING,
    STAGE_CLEAR,
    WORLD_CLEAR,
    GAME_OVER,
    TIME_UP
}

enum class PlayerForm {
    SMALL,
    SUPER,
    FIRE
}

enum class PlayerCharacter(val prefix: String, val displayName: String) {
    MARIO("mario", "MARIO"),
    LUIGI("luigi", "LUIGI")
}

enum class EnemyType {
    GOOMBA,
    GOOMBA_UG,
    KOOPA_GREEN,
    KOOPA_RED,
    PIRANHA,
    BOWSER
}

enum class ItemType {
    MUSHROOM,
    ONE_UP,
    FIRE_FLOWER,
    STAR
}

enum class GoalType {
    FLAG,
    PIPE,
    AXE
}

@Immutable
data class InputState(
    val left: Boolean = false,
    val right: Boolean = false,
    val down: Boolean = false,
    val jumpHeld: Boolean = false,
    val runHeld: Boolean = false,
    val jumpJustPressed: Boolean = false,
    val runJustPressed: Boolean = false
)

data class Player(
    var x: Float = 32f,
    var y: Float = 192f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var facingRight: Boolean = true,
    var onGround: Boolean = false,
    var crouching: Boolean = false,
    var form: PlayerForm = PlayerForm.SMALL,
    var invulnTimer: Float = 0f,
    var starTimer: Float = 0f,
    var growTimer: Float = 0f,
    var animTime: Float = 0f,
    var fireCooldown: Float = 0f,
    var coyoteTimer: Float = 0f,
    var jumpBufferTimer: Float = 0f,
    var stompCombo: Int = 0,
    var climbingFlag: Boolean = false,
    var walkingToCastle: Boolean = false,
    var castleEntered: Boolean = false,
    var skidding: Boolean = false,
    var ridingPlatformIndex: Int = -1
) {
    val width: Float get() = 12f
    val height: Float
        get() = when {
            form == PlayerForm.SMALL -> 15f
            crouching -> 16f
            else -> 28f
        }
    val spriteWidth: Float get() = 16f
    val spriteHeight: Float get() = if (form == PlayerForm.SMALL) 16f else 32f
}

data class DynamicBlock(
    val col: Int,
    val row: Int,
    val initialType: Char, // 'B', '?', 'H', 'C', 'D'
    var used: Boolean = false,
    var broken: Boolean = false,
    var hiddenRevealed: Boolean = false,
    var itemContent: String = "coin", // "coin", "multicoin", "mushroom", "1up", "star"
    var remainingCoins: Int = 10,
    var bounceOffset: Float = 0f,
    var bounceTimer: Float = 0f
)

data class Enemy(
    val type: EnemyType,
    var x: Float,
    var y: Float,
    var vx: Float = -36f,
    var vy: Float = 0f,
    var active: Boolean = false,
    var alive: Boolean = true,
    var squished: Boolean = false,
    var squishTimer: Float = 0f,
    var inShell: Boolean = false,
    var shellMoving: Boolean = false,
    var flipped: Boolean = false,
    var facingRight: Boolean = false,
    var animTime: Float = 0f,
    // Piranha state
    val baseY: Float = y,
    var piranhaPhase: Float = 0f,
    // Bowser state
    var hp: Int = 5,
    var fireTimer: Float = 2.0f,
    var jumpTimer: Float = 1.6f,
    var patrolMinX: Float = 0f,
    var patrolMaxX: Float = 0f
) {
    val width: Float
        get() = when (type) {
            EnemyType.BOWSER -> 28f
            EnemyType.PIRANHA -> 14f
            else -> 14f
        }
    val height: Float
        get() = when (type) {
            EnemyType.BOWSER -> 28f
            EnemyType.PIRANHA -> 22f
            EnemyType.KOOPA_GREEN, EnemyType.KOOPA_RED -> if (inShell) 14f else 22f
            else -> 14f
        }
}

data class ActiveItem(
    val type: ItemType,
    var x: Float,
    var y: Float,
    var vx: Float = 50f,
    var vy: Float = 0f,
    var emerging: Boolean = true,
    var targetY: Float = y - 16f,
    var collected: Boolean = false,
    var animTime: Float = 0f
)

data class Fireball(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var active: Boolean = true,
    var life: Float = 3.0f,
    var exploding: Boolean = false,
    var explodeTimer: Float = 0f
)

data class BowserFlame(
    var x: Float,
    var y: Float,
    var vx: Float = -95f,
    var active: Boolean = true,
    var animTime: Float = 0f
)

data class MovingPlatform(
    var x: Float,
    var y: Float,
    val widthTiles: Int,
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
    var vx: Float,
    var vy: Float,
    var prevX: Float = x,
    var prevY: Float = y
) {
    val width: Float get() = widthTiles * TILE_SIZE
    val height: Float get() = 8f
}

data class Firebar(
    val centerX: Float,
    val centerY: Float,
    val length: Int,
    val angularSpeed: Float,
    var angle: Float = 0f
)

data class Podoboo(
    val x: Float,
    val baseY: Float,
    val jumpHeightPx: Float,
    var y: Float = baseY,
    var vy: Float = 0f,
    var waitTimer: Float = 0.8f
)

data class BrickDebris(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var rot: Float = 0f,
    var life: Float = 1.2f
)

data class PopCoin(
    var x: Float,
    var y: Float,
    var vy: Float = -210f,
    var life: Float = 0.55f,
    var animTime: Float = 0f
)

data class FloatingText(
    var x: Float,
    var y: Float,
    val text: String,
    var life: Float = 0.85f
)

data class EnemySpawn(
    val type: EnemyType,
    val col: Float,
    val row: Float
)

data class PlatformSpawn(
    val xCol: Float,
    val yRow: Float,
    val widthTiles: Int,
    val minXCol: Float,
    val maxXCol: Float,
    val minYRow: Float,
    val maxYRow: Float,
    val vxTiles: Float,
    val vyTiles: Float
)

data class FirebarSpawn(
    val col: Int,
    val row: Int,
    val length: Int,
    val speed: Float
)

data class PodobooSpawn(
    val col: Int,
    val baseRow: Int,
    val jumpHeightTiles: Float
)

data class LevelData(
    val id: String,
    val title: String,
    val palette: String, // "ow", "ug", "cs"
    val bgImagePath: String,
    val skyColorHex: String,
    val cols: Int,
    val rows: Int,
    val timeLimit: Int,
    val spawnCol: Int,
    val spawnRow: Int,
    val flagCol: Int,
    val castleCol: Int,
    val axeCol: Int,
    val axeRow: Int,
    val bridgeColStart: Int,
    val bridgeColEnd: Int,
    val bridgeRow: Int,
    val goalType: GoalType,
    val grid: List<String>,
    val blockItems: Map<String, String>,
    val enemies: List<EnemySpawn>,
    val platforms: List<PlatformSpawn>,
    val firebars: List<FirebarSpawn>,
    val podoboos: List<PodobooSpawn>
)

@Immutable
data class HudSnapshot(
    val phase: GamePhase = GamePhase.TITLE,
    val character: PlayerCharacter = PlayerCharacter.MARIO,
    val levelIndex: Int = 0,
    val worldId: String = "1-1",
    val score: Int = 0,
    val highScore: Int = 0,
    val coins: Int = 0,
    val lives: Int = 3,
    val timeLeft: Int = 400,
    val form: PlayerForm = PlayerForm.SMALL,
    val soundEnabled: Boolean = true,
    val warningActive: Boolean = false,
    val stageBannerText: String = "",
    val renderTick: Long = 0L
)
