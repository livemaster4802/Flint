package com.example.game

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("smb_prefs", Context.MODE_PRIVATE)
    val audio = GameAudio(application)
    val sprites = SpriteBank(application)
    private val levels = mutableMapOf<Int, LevelData>()

    val engine: MarioEngine = MarioEngine(audio) { newHigh ->
        prefs.edit().putInt("high_score", newHigh).apply()
    }

    private val _hud = MutableStateFlow(
        HudSnapshot(
            highScore = prefs.getInt("high_score", 0),
            soundEnabled = prefs.getBoolean("sound_enabled", true)
        )
    )
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    // Live mutable touch input state (read every frame with zero allocation)
    @Volatile var leftHeld: Boolean = false
    @Volatile var rightHeld: Boolean = false
    @Volatile var downHeld: Boolean = false
    @Volatile var jumpHeld: Boolean = false
    @Volatile var runHeld: Boolean = false
    @Volatile private var jumpQueued: Boolean = false
    @Volatile private var runQueued: Boolean = false

    private var frameCounter: Long = 0L

    init {
        audio.enabled = _hud.value.soundEnabled
        sprites.preloadCore()
        // Preload World 1-1 for instant title background preview!
        val first = getOrLoadLevel(0)
        if (first != null) {
            engine.loadLevel(first, keepForm = false)
            sprites.get(first.bgImagePath)
        }
        publishHud()
    }

    private fun getOrLoadLevel(index: Int): LevelData? {
        if (index < 0 || index >= LevelLoader.WORLD_FILES.size) return null
        return levels.getOrPut(index) {
            val data = LevelLoader.loadLevel(getApplication(), index)
            sprites.get(data.bgImagePath)
            data
        }
    }

    fun onJumpPressed() {
        jumpHeld = true
        jumpQueued = true
    }

    fun onJumpReleased() {
        jumpHeld = false
    }

    fun onRunPressed() {
        runHeld = true
        runQueued = true
    }

    fun onRunReleased() {
        runHeld = false
    }

    fun startGame(character: PlayerCharacter) {
        val first = getOrLoadLevel(0) ?: return
        engine.startNewGame(character, first, prefs.getInt("high_score", 0))
        audio.play(Sfx.JUMP_SMALL)
        publishHud()
    }

    fun togglePause() {
        when (engine.phase) {
            GamePhase.PLAYING -> {
                engine.phase = GamePhase.PAUSED
                audio.play(Sfx.PAUSE)
            }
            GamePhase.PAUSED -> {
                engine.phase = GamePhase.PLAYING
                audio.play(Sfx.PAUSE)
            }
            else -> Unit
        }
        publishHud()
    }

    fun restartStage() {
        val cur = getOrLoadLevel(engine.levelIndex) ?: return
        engine.loadLevel(cur, keepForm = false)
        engine.phase = GamePhase.INTRO
        engine.introTimer = 1.4f
        publishHud()
    }

    fun returnToTitle() {
        leftHeld = false; rightHeld = false; downHeld = false
        jumpHeld = false; runHeld = false
        jumpQueued = false; runQueued = false
        val first = getOrLoadLevel(0)
        if (first != null) {
            engine.levelIndex = 0
            engine.loadLevel(first, keepForm = false)
        }
        engine.phase = GamePhase.TITLE
        publishHud()
    }

    fun toggleSound() {
        val next = !audio.enabled
        audio.enabled = next
        prefs.edit().putBoolean("sound_enabled", next).apply()
        publishHud()
    }

    fun onFrame(dt: Float) {
        val input = InputState(
            left = leftHeld,
            right = rightHeld,
            down = downHeld,
            jumpHeld = jumpHeld,
            runHeld = runHeld,
            jumpJustPressed = jumpQueued,
            runJustPressed = runQueued
        )
        jumpQueued = false
        runQueued = false

        engine.step(dt, input) { nextIdx -> getOrLoadLevel(nextIdx) }
        frameCounter++
        publishHud()
    }

    private fun publishHud() {
        _hud.value = HudSnapshot(
            phase = engine.phase,
            character = engine.character,
            levelIndex = engine.levelIndex,
            worldId = engine.level.id,
            score = engine.score,
            highScore = engine.highScore,
            coins = engine.coins,
            lives = engine.lives,
            timeLeft = engine.timeLeft.toInt().coerceAtLeast(0),
            form = engine.player.form,
            soundEnabled = audio.enabled,
            warningActive = engine.warningPlayed && engine.phase == GamePhase.PLAYING,
            stageBannerText = engine.level.title,
            renderTick = frameCounter
        )
    }

    fun onAppPause() {
        audio.pauseAll()
        if (engine.phase == GamePhase.PLAYING) {
            engine.phase = GamePhase.PAUSED
            publishHud()
        }
    }

    fun onAppResume() {
        audio.resumeAll()
    }

    override fun onCleared() {
        audio.release()
        super.onCleared()
    }
}
