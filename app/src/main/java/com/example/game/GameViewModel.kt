package com.example.game

import android.app.Application
import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsStore = SettingsStore(application)
    val audio = GameAudio(application)
    val music = ChiptuneMusic()
    val sprites = SpriteBank(application)
    private val levels = HashMap<Int, LevelData>(8)

    private val _settings = MutableStateFlow(settingsStore.load())
    val settings: StateFlow<GameSettings> = _settings.asStateFlow()

    // Real asynchronous Loading Screen state
    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    private val _loadProgress = MutableStateFlow(0.02f)
    val loadProgress: StateFlow<Float> = _loadProgress.asStateFlow()
    private val _loadStatus = MutableStateFlow("INITIALIZING ENGINE...")
    val loadStatus: StateFlow<String> = _loadStatus.asStateFlow()

    val engine: MarioEngine = MarioEngine(audio, music) { newHigh ->
        settingsStore.saveHighScore(newHigh)
    }

    val renderTick = mutableLongStateOf(0L)

    private val _hud = MutableStateFlow(HudSnapshot(highScore = settingsStore.getHighScore()))
    val hud: StateFlow<HudSnapshot> = _hud.asStateFlow()

    // Touch & External Inputs (zero-allocation primitive flags)
    @Volatile var touchLeft = false
    @Volatile var touchRight = false
    @Volatile var touchDown = false
    @Volatile var touchJumpHeld = false
    @Volatile var touchRunHeld = false
    @Volatile private var touchJumpQueued = false
    @Volatile private var touchRunQueued = false

    @Volatile var extLeft = false
    @Volatile var extRight = false
    @Volatile var extDown = false
    @Volatile var extUp = false
    @Volatile var extJumpHeld = false
    @Volatile var extRunHeld = false
    @Volatile private var extJumpQueued = false
    @Volatile private var extRunQueued = false

    @Volatile var externalInputType: ExternalInputType = ExternalInputType.NONE
        private set

    private var physicsAccumulator = 0f
    private val fixedDt = 1f / 60f
    private var fpsSamples = 0
    private var fpsTimer = 0f
    private var currentFps = 60
    private var currentFrameTimeMs = 16.7f

    private val inputManager = application.getSystemService(Context.INPUT_SERVICE) as InputManager
    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refreshConnectedGamepads()
        override fun onInputDeviceRemoved(deviceId: Int) = refreshConnectedGamepads()
        override fun onInputDeviceChanged(deviceId: Int) = refreshConnectedGamepads()
    }

    init {
        applySettingsToSubsystems(_settings.value)
        inputManager.registerInputDeviceListener(deviceListener, null)

        // True background asset loading feeding the animated Loading Screen!
        viewModelScope.launch {
            val loadedLevels = HashMap<Int, LevelData>(6)
            withContext(Dispatchers.IO) {
                sprites.preloadAll { progress, label ->
                    _loadProgress.value = progress
                    _loadStatus.value = label
                }
                val total = LevelLoader.WORLD_FILES.size
                for (i in 0 until total) {
                    loadedLevels[i] = LevelLoader.loadLevel(getApplication(), i)
                    val p = 0.80f + 0.18f * ((i + 1).toFloat() / total)
                    _loadProgress.value = p
                    _loadStatus.value = "LOADING STAGES (${i + 1}/$total)..."
                }
            }
            levels.putAll(loadedLevels)
            loadedLevels[0]?.let {
                engine.loadLevel(it, keepForm = false)
                engine.indexPipeRims(sprites)
            }
            _loadProgress.value = 1f
            _loadStatus.value = "READY!"
            refreshConnectedGamepads()
            music.start()
            publishHudIfChanged(force = true)
            _isLoading.value = false
        }
    }

    private fun refreshConnectedGamepads() {
        val ids = InputDevice.getDeviceIds()
        var hasGamepad = false
        for (i in ids.indices) {
            val dev = InputDevice.getDevice(ids[i]) ?: continue
            val src = dev.sources
            if ((src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            ) {
                hasGamepad = true
                break
            }
        }
        if (hasGamepad && externalInputType != ExternalInputType.GAMEPAD) {
            externalInputType = ExternalInputType.GAMEPAD
            clearTouchInputs()
            engine.showToast("GAMEPAD CONNECTED")
            publishHudIfChanged(force = true)
        } else if (!hasGamepad && externalInputType == ExternalInputType.GAMEPAD) {
            externalInputType = ExternalInputType.NONE
            publishHudIfChanged(force = true)
        }
    }

    fun clearTouchInputs() {
        touchLeft = false
        touchRight = false
        touchDown = false
        touchJumpHeld = false
        touchRunHeld = false
    }

    fun markExternalInput(type: ExternalInputType) {
        if (externalInputType != type) {
            externalInputType = type
            if (type != ExternalInputType.NONE) clearTouchInputs()
            val label = when (type) {
                ExternalInputType.GAMEPAD -> "GAMEPAD ACTIVE"
                ExternalInputType.KEYBOARD -> "KEYBOARD ACTIVE"
                ExternalInputType.NONE -> ""
            }
            if (label.isNotEmpty()) engine.showToast(label)
            publishHudIfChanged(force = true)
        }
    }

    private fun getOrLoadLevel(index: Int): LevelData? {
        if (index < 0 || index >= LevelLoader.WORLD_FILES.size) return null
        return levels.getOrPut(index) {
            LevelLoader.loadLevel(getApplication(), index)
        }
    }

    fun updateSettings(transform: (GameSettings) -> GameSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        settingsStore.save(next)
        applySettingsToSubsystems(next)
        publishHudIfChanged(force = true)
    }

    private fun applySettingsToSubsystems(s: GameSettings) {
        audio.enabled = s.sfxEnabled
        audio.volume = s.sfxVolume
        audio.pitchCombos = s.pitchCombos
        music.enabled = s.musicEnabled
        music.volume = s.musicVolume
        music.bassBoost = s.bassBoostEnabled
        engine.highParticles = s.highParticles
    }

    fun onTouchJumpDown() {
        if (externalInputType == ExternalInputType.KEYBOARD) {
            externalInputType = ExternalInputType.NONE
            publishHudIfChanged(force = true)
        }
        touchJumpHeld = true
        touchJumpQueued = true
    }

    fun onTouchJumpUp() { touchJumpHeld = false }

    fun onTouchRunDown() {
        touchRunHeld = true
        touchRunQueued = true
    }

    fun onTouchRunUp() { touchRunHeld = false }

    fun onExtJumpDown() {
        if (!extJumpHeld) extJumpQueued = true
        extJumpHeld = true
    }

    fun onExtJumpUp() { extJumpHeld = false }

    fun onExtRunDown() {
        if (!extRunHeld) extRunQueued = true
        extRunHeld = true
    }

    fun onExtRunUp() { extRunHeld = false }

    fun startGame(character: PlayerCharacter, stageIndex: Int = 0) {
        val first = getOrLoadLevel(stageIndex) ?: return
        engine.startNewGame(character, stageIndex, first, settingsStore.getHighScore())
        engine.indexPipeRims(sprites)
        audio.play(Sfx.JUMP_SMALL)
        publishHudIfChanged(force = true)
    }

    fun openWorldMap() {
        val cur = engine.levelIndex.coerceIn(0, 3)
        engine.beginOverworldTransition(fromStage = cur, toStage = cur, skipWalk = true)
        publishHudIfChanged(force = true)
    }

    fun selectOverworldStage(stageIdx: Int) {
        val safe = stageIdx.coerceIn(0, 3)
        engine.enterOverworldStage(safe) { idx ->
            getOrLoadLevel(idx)
        }
        engine.indexPipeRims(sprites)
        publishHudIfChanged(force = true)
    }

    fun warpToLevel(stageIndex: Int) {
        val target = getOrLoadLevel(stageIndex) ?: return
        engine.beginOverworldTransition(engine.levelIndex.coerceIn(0, 3), target.id.last().digitToIntOrNull()?.minus(1) ?: stageIndex)
        audio.play(Sfx.PIPE)
        publishHudIfChanged(force = true)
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
        engine.syncMusic()
        publishHudIfChanged(force = true)
    }

    fun restartStage() {
        val cur = getOrLoadLevel(engine.levelIndex) ?: return
        engine.clearCheckpoint()
        engine.loadLevel(cur, keepForm = false, preserveTimer = false)
        engine.indexPipeRims(sprites)
        engine.phase = GamePhase.INTRO
        engine.introTimer = 1.25f
        engine.syncMusic()
        publishHudIfChanged(force = true)
    }

    fun returnToTitle() {
        touchLeft = false; touchRight = false; touchDown = false
        touchJumpHeld = false; touchRunHeld = false
        extLeft = false; extRight = false; extDown = false
        extUp = false; extJumpHeld = false; extRunHeld = false
        val first = getOrLoadLevel(0)
        if (first != null) {
            engine.levelIndex = 0
            engine.clearCheckpoint()
            engine.loadLevel(first, keepForm = false, preserveTimer = false)
            engine.indexPipeRims(sprites)
        }
        engine.phase = GamePhase.TITLE
        engine.syncMusic()
        publishHudIfChanged(force = true)
    }

    fun toggleQuickMute() {
        updateSettings { s ->
            val muteAll = s.musicEnabled || s.sfxEnabled
            s.copy(musicEnabled = !muteAll, sfxEnabled = !muteAll)
        }
    }

    fun onFrame(rawDt: Float) {
        if (_isLoading.value) return
        val clamped = rawDt.coerceIn(0f, 0.04f)
        physicsAccumulator = (physicsAccumulator + clamped).coerceAtMost(fixedDt * 3f)

        fpsSamples++
        fpsTimer += clamped
        if (fpsTimer >= 0.45f) {
            currentFps = (fpsSamples / fpsTimer).toInt().coerceIn(1, 240)
            currentFrameTimeMs = ((fpsTimer / fpsSamples) * 1000f).coerceIn(1f, 99f)
            fpsSamples = 0
            fpsTimer = 0f
        }

        val baseLeft = touchLeft || extLeft
        val baseRight = touchRight || extRight
        val baseDown = touchDown || extDown
        val baseJumpHeld = touchJumpHeld || extJumpHeld
        val baseRunHeld = touchRunHeld || extRunHeld

        val prevLevelToken = engine.levelLoadToken
        var stepped = false
        var steps = 0
        while (physicsAccumulator >= fixedDt && steps < 2) {
            val jumpTap = if (steps == 0) (touchJumpQueued || extJumpQueued) else false
            val runTap = if (steps == 0) (touchRunQueued || extRunQueued) else false
            if (steps == 0) {
                touchJumpQueued = false
                touchRunQueued = false
                extJumpQueued = false
                extRunQueued = false
            }
            // Zero InputState heap allocation per physics step!
            engine.step(
                dt = fixedDt,
                left = baseLeft,
                right = baseRight,
                down = baseDown,
                jumpHeld = baseJumpHeld,
                runHeld = baseRunHeld,
                jumpJustPressed = jumpTap,
                runJustPressed = runTap
            ) { idx -> getOrLoadLevel(idx) }
            physicsAccumulator -= fixedDt
            steps++
            stepped = true
        }
        if (engine.levelLoadToken != prevLevelToken) {
            engine.indexPipeRims(sprites)
        }
        if (stepped || engine.phase == GamePhase.TITLE || engine.phase == GamePhase.OVERWORLD_MAP) {
            renderTick.longValue = renderTick.longValue + 1L
        }
        publishHudIfChanged(force = false)
    }

    private fun publishHudIfChanged(force: Boolean) {
        if (!engine.hasLevel) return
        val cur = _hud.value
        val nextTime = engine.timeLeft.toInt().coerceAtLeast(0)
        val nextWarn = engine.warningPlayed && engine.phase == GamePhase.PLAYING
        val owProgChanged = engine.phase == GamePhase.OVERWORLD_MAP &&
            kotlin.math.abs(cur.overworldProgress - engine.overworldProgress) > 0.01f
        if (force ||
            cur.phase != engine.phase ||
            cur.character != engine.character ||
            cur.levelIndex != engine.levelIndex ||
            cur.worldId != engine.level.id ||
            cur.score != engine.score ||
            cur.highScore != engine.highScore ||
            cur.coins != engine.coins ||
            cur.lives != engine.lives ||
            cur.timeLeft != nextTime ||
            cur.form != engine.player.form ||
            cur.warningActive != nextWarn ||
            cur.externalInput != externalInputType ||
            cur.bannerToast != engine.toastText ||
            cur.overworldFromStage != engine.overworldFromStage ||
            cur.overworldToStage != engine.overworldToStage ||
            owProgChanged ||
            (_settings.value.showFps && cur.fps != currentFps)
        ) {
            _hud.value = HudSnapshot(
                phase = engine.phase,
                character = engine.character,
                levelIndex = engine.levelIndex,
                worldId = engine.level.id,
                score = engine.score,
                highScore = engine.highScore,
                coins = engine.coins,
                lives = engine.lives,
                timeLeft = nextTime,
                form = engine.player.form,
                warningActive = nextWarn,
                stageBannerText = engine.level.title,
                externalInput = externalInputType,
                fps = currentFps,
                frameTimeMs = currentFrameTimeMs,
                bannerToast = engine.toastText,
                overworldFromStage = engine.overworldFromStage,
                overworldToStage = engine.overworldToStage,
                overworldProgress = engine.overworldProgress,
                unlockedMaxStage = engine.unlockedMaxStage
            )
        }
    }

    fun onAppPause() {
        audio.pauseAll()
        music.pause()
        if (engine.phase == GamePhase.PLAYING) {
            engine.phase = GamePhase.PAUSED
            engine.syncMusic()
            publishHudIfChanged(force = true)
        }
    }

    fun onAppResume() {
        audio.resumeAll()
        music.resume()
    }

    override fun onCleared() {
        inputManager.unregisterInputDeviceListener(deviceListener)
        music.release()
        audio.release()
        super.onCleared()
    }
}
