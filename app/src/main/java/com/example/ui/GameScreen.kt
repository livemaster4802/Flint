package com.example.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.example.game.ExternalInputType
import com.example.game.GamePhase
import com.example.game.GameSettings
import com.example.game.GameViewModel
import com.example.game.HudSnapshot
import com.example.game.PlayerCharacter
import com.example.game.PlayerForm
import com.example.game.TouchControlMode
import com.example.ui.theme.NesBlack
import com.example.ui.theme.NesCoinYellow
import com.example.ui.theme.NesHudWhite
import com.example.ui.theme.NesLuigiGreen
import com.example.ui.theme.NesMarioRed
import com.example.ui.theme.NesQuestionGold

@Composable
fun GameScreen(viewModel: GameViewModel) {
    val hud by viewModel.hud.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val loadProgress by viewModel.loadProgress.collectAsStateWithLifecycle()
    val loadStatus by viewModel.loadStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showSettings by remember { mutableStateOf(false) }
    var showTouchEditor by remember { mutableStateOf(false) }
    var selectedChar by remember { mutableStateOf(PlayerCharacter.MARIO) }
    var selectedStage by remember { mutableIntStateOf(0) }

    // Apply toggleable low-latency high-refresh display mode
    LaunchedEffect(settings.lowLatencyMode) {
        (context as? MainActivity)?.applyLowLatencyMode(settings.lowLatencyMode)
    }

    // Frame-rate-independent native Kotlin loop tied cleanly to display VSync
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 1f / 60f else (frameNanos - lastNanos) / 1_000_000_000f
                lastNanos = frameNanos
                viewModel.onFrame(dt)
            }
        }
    }

    BackHandler(
        enabled = !isLoading && (
            showTouchEditor ||
                showSettings ||
                hud.phase == GamePhase.PLAYING ||
                hud.phase == GamePhase.PAUSED ||
                hud.phase == GamePhase.OVERWORLD_MAP
            )
    ) {
        when {
            showTouchEditor -> showTouchEditor = false
            showSettings -> showSettings = false
            hud.phase == GamePhase.PLAYING -> viewModel.togglePause()
            hud.phase == GamePhase.PAUSED -> viewModel.returnToTitle()
            hud.phase == GamePhase.OVERWORLD_MAP -> viewModel.returnToTitle()
        }
    }

    val showTouchUi = when (settings.touchMode) {
        TouchControlMode.ALWAYS_ON -> true
        TouchControlMode.ALWAYS_OFF -> false
        TouchControlMode.AUTO -> hud.externalInput == ExternalInputType.NONE
    } && hud.phase == GamePhase.PLAYING && !showSettings && !showTouchEditor && !isLoading

    val blurActive = settings.uiBlurEnabled && (
        hud.phase == GamePhase.TITLE ||
            hud.phase == GamePhase.PAUSED ||
            hud.phase == GamePhase.GAME_OVER ||
            hud.phase == GamePhase.TIME_UP ||
            hud.phase == GamePhase.WORLD_CLEAR ||
            showSettings ||
            showTouchEditor
        )
    val targetBlur = when {
        !blurActive -> 0.dp
        hud.phase == GamePhase.TITLE && !showSettings && !showTouchEditor -> 8.dp
        else -> 16.dp
    }
    val animatedBlur by animateDpAsState(
        targetValue = targetBlur,
        animationSpec = tween(durationMillis = 260),
        label = "bg_frosted_blur"
    )
    val canvasBlurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && animatedBlur > 0.dp) {
        Modifier.blur(animatedBlur)
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NesBlack)
    ) {
        // Decoupled zero-recomposition live Canvas guarded until async asset loading completes
        if (!isLoading) {
            GameCanvas(
                engine = viewModel.engine,
                sprites = viewModel.sprites,
                settings = settings,
                readTick = { viewModel.renderTick.longValue },
                modifier = Modifier
                    .fillMaxSize()
                    .then(canvasBlurModifier)
            )
        }

        // Authentic animated top HUD with dynamic coin & player form sprites
        if (!isLoading &&
            hud.phase != GamePhase.INTRO &&
            hud.phase != GamePhase.TITLE &&
            hud.phase != GamePhase.OVERWORLD_MAP
        ) {
            ArcadeHud(
                hud = hud,
                settings = settings,
                viewModel = viewModel,
                onPauseClick = { viewModel.togglePause() },
                onSoundClick = { viewModel.toggleQuickMute() },
                onSettingsClick = {
                    if (hud.phase == GamePhase.PLAYING) viewModel.togglePause()
                    showSettings = true
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        // Toggleable FPS + frame time badge
        if (!isLoading && settings.showFps && hud.phase != GamePhase.INTRO && hud.phase != GamePhase.OVERWORLD_MAP) {
            Text(
                text = "${hud.fps} FPS  ${"%.1f".format(hud.frameTimeMs)}ms",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                color = NesCoinYellow,
                modifier = Modifier
                    .align(if (hud.phase == GamePhase.TITLE) Alignment.TopEnd else Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(
                        start = if (hud.phase == GamePhase.TITLE) 0.dp else 16.dp,
                        end = if (hud.phase == GamePhase.TITLE) 18.dp else 0.dp,
                        top = if (hud.phase == GamePhase.TITLE) 14.dp else 46.dp
                    )
                    .background(Color(0xAA101014), RoundedCornerShape(8.dp))
                    .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // Toast indicator (Gamepad/Keyboard detected, Warp Zone destination)
        AnimatedVisibility(
            visible = !isLoading && hud.bannerToast.isNotEmpty() && !showSettings && !showTouchEditor,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.92f),
            exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 48.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .background(Color(0xCC16161B), RoundedCornerShape(20.dp))
                    .border(1.5.dp, NesCoinYellow, RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                if (hud.externalInput == ExternalInputType.GAMEPAD) {
                    Icon(Icons.Filled.Gamepad, null, tint = NesCoinYellow, modifier = Modifier.size(16.dp))
                } else if (hud.externalInput == ExternalInputType.KEYBOARD) {
                    Icon(Icons.Filled.Keyboard, null, tint = NesCoinYellow, modifier = Modifier.size(16.dp))
                } else {
                    Icon(Icons.Filled.Star, null, tint = NesCoinYellow, modifier = Modifier.size(15.dp))
                }
                Text(hud.bannerToast, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesCoinYellow)
            }
        }

        // Auto-hidden customizable Touch Controls
        if (showTouchUi) {
            TouchControls(
                form = hud.form,
                layout = settings.touchLayout,
                hapticsEnabled = settings.hapticsEnabled,
                onLeftChanged = { viewModel.touchLeft = it },
                onRightChanged = { viewModel.touchRight = it },
                onDownChanged = { viewModel.touchDown = it },
                onJumpDown = { viewModel.onTouchJumpDown() },
                onJumpUp = { viewModel.onTouchJumpUp() },
                onRunDown = { viewModel.onTouchRunDown() },
                onRunUp = { viewModel.onTouchRunUp() }
            )
        }

        // Animated Left-Aligned Main Menu
        AnimatedVisibility(
            visible = !isLoading && hud.phase == GamePhase.TITLE,
            enter = fadeIn(tween(300)) + slideInHorizontally(initialOffsetX = { -it / 10 }),
            exit = fadeOut(tween(200))
        ) {
            RemadeMainMenu(
                viewModel = viewModel,
                highScore = hud.highScore,
                externalInput = hud.externalInput,
                selectedChar = selectedChar,
                selectedStage = selectedStage,
                blurFallback = settings.uiBlurEnabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.S,
                onSelectChar = { selectedChar = it },
                onSelectStage = { selectedStage = it },
                onStart = { viewModel.startGame(selectedChar, selectedStage) },
                onOpenWorldMap = { viewModel.openWorldMap() },
                onOpenSettings = { showSettings = true }
            )
        }

        // Interactive World 1 Overworld Map transition screen
        AnimatedVisibility(
            visible = !isLoading && hud.phase == GamePhase.OVERWORLD_MAP && !showSettings && !showTouchEditor,
            enter = fadeIn(tween(280)) + scaleIn(initialScale = 1.03f, animationSpec = tween(320)),
            exit = fadeOut(tween(220))
        ) {
            OverworldMapScreen(
                hud = hud,
                sprites = viewModel.sprites,
                onSelectStage = { viewModel.selectOverworldStage(it) }
            )
        }

        AnimatedVisibility(
            visible = !isLoading && hud.phase == GamePhase.INTRO,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(240))
        ) {
            IntroCard(hud = hud, viewModel = viewModel)
        }

        AnimatedVisibility(
            visible = !isLoading && hud.phase == GamePhase.PAUSED && !showSettings && !showTouchEditor,
            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.92f, animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.95f)
        ) {
            PauseOverlay(
                blurFallback = settings.uiBlurEnabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.S,
                onResume = { viewModel.togglePause() },
                onWorldMap = { viewModel.openWorldMap() },
                onSettings = { showSettings = true },
                onCustomizeTouch = { showTouchEditor = true },
                onRestart = { viewModel.restartStage() },
                onTitle = { viewModel.returnToTitle() }
            )
        }

        if (!isLoading && hud.phase == GamePhase.GAME_OVER) {
            EndOverlay(
                title = stringResource(R.string.game_over_title),
                subtitle = "SCORE %06d".format(hud.score),
                buttonLabel = stringResource(R.string.action_try_again),
                onPrimary = { viewModel.startGame(hud.character, 0) },
                onTitle = { viewModel.returnToTitle() }
            )
        } else if (!isLoading && hud.phase == GamePhase.TIME_UP) {
            EndOverlay(
                title = stringResource(R.string.time_up_title),
                subtitle = "SCORE %06d".format(hud.score),
                buttonLabel = stringResource(R.string.action_try_again),
                onPrimary = { viewModel.startGame(hud.character, hud.levelIndex.coerceAtMost(3)) },
                onTitle = { viewModel.returnToTitle() }
            )
        } else if (!isLoading && hud.phase == GamePhase.WORLD_CLEAR) {
            WorldClearOverlay(
                score = hud.score,
                highScore = hud.highScore,
                character = hud.character,
                onPlayAgain = { viewModel.startGame(hud.character, 0) },
                onTitle = { viewModel.returnToTitle() }
            )
        }

        // Frosted Glass Settings Modal
        AnimatedVisibility(
            visible = !isLoading && showSettings && !showTouchEditor,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.78f)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.95f)
        ) {
            SettingsDialog(
                settings = settings,
                externalInput = hud.externalInput,
                onUpdate = { viewModel.updateSettings(it) },
                onOpenTouchEditor = { showTouchEditor = true },
                onClose = { showSettings = false }
            )
        }

        // Interactive Touch Layout Editor
        AnimatedVisibility(
            visible = !isLoading && showTouchEditor,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140))
        ) {
            TouchLayoutEditor(
                initialLayout = settings.touchLayout,
                onSave = { newLayout ->
                    viewModel.updateSettings { it.copy(touchLayout = newLayout) }
                    showTouchEditor = false
                },
                onCancel = { showTouchEditor = false }
            )
        }

        // Animated Pre-game Loading Screen (fades smoothly out once IO preload finishes)
        AnimatedVisibility(
            visible = isLoading,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(380))
        ) {
            LoadingScreen(progress = loadProgress, statusText = loadStatus)
        }
    }
}

@Composable
private fun ArcadeHud(
    hud: HudSnapshot,
    settings: GameSettings,
    viewModel: GameViewModel,
    onPauseClick: () -> Unit,
    onSoundClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "hud_anim")
    val coinTick by inf.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(640, easing = LinearEasing), RepeatMode.Restart),
        label = "hud_coin_spin"
    )
    val warnPulse by inf.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(320, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "hud_warn_pulse"
    )

    val formSuffix = when (hud.form) {
        PlayerForm.SMALL -> "small"
        PlayerForm.SUPER -> "big"
        PlayerForm.FIRE -> "fire"
    }
    val coinIdx = (coinTick.toInt() % 4) + 1

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        // Dynamic character form icon + score
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Image(
                bitmap = viewModel.sprites.sprite("${hud.character.prefix}_${formSuffix}_idle"),
                contentDescription = hud.character.displayName,
                modifier = Modifier.size(if (hud.form == PlayerForm.SMALL) 20.dp else 24.dp)
            )
            HudColumn(hud.character.displayName, "%06d".format(hud.score))
        }

        // Animated spinning coin texture + count
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Image(
                bitmap = viewModel.sprites.sprite("coin_$coinIdx"),
                contentDescription = stringResource(R.string.label_coins),
                modifier = Modifier.size(16.dp)
            )
            HudColumn(stringResource(R.string.label_coins), "x%02d".format(hud.coins), valueColor = NesCoinYellow)
        }

        HudColumn(stringResource(R.string.label_world), hud.worldId)

        Box(modifier = if (hud.warningActive) Modifier.scale(warnPulse) else Modifier) {
            HudColumn(
                stringResource(R.string.label_time),
                "%03d".format(hud.timeLeft),
                valueColor = if (hud.warningActive) NesMarioRed else NesHudWhite
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            val isMuted = !settings.musicEnabled && !settings.sfxEnabled
            IconButton(onClick = onSoundClick, modifier = Modifier.testTag("sound_toggle_button")) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(R.string.cd_sound_toggle),
                    tint = NesHudWhite,
                    modifier = Modifier.size(21.dp)
                )
            }
            IconButton(onClick = onSettingsClick, modifier = Modifier.testTag("hud_settings_button")) {
                Icon(Icons.Filled.Settings, "Settings", tint = NesHudWhite, modifier = Modifier.size(21.dp))
            }
            IconButton(onClick = onPauseClick, modifier = Modifier.testTag("pause_button")) {
                Icon(
                    Icons.Filled.Pause,
                    contentDescription = stringResource(R.string.cd_pause),
                    tint = NesHudWhite,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
    }
}

@Composable
private fun HudColumn(label: String, value: String, valueColor: Color = NesHudWhite) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesHudWhite)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontSize = 11.sp), color = valueColor)
    }
}

/**
 * Left-aligned modern main menu sweeping neutral frosted blur across the left panel
 * with animated floating title, breathing halo, pulsing CTA glow, and World Map launcher.
 */
@Composable
private fun RemadeMainMenu(
    viewModel: GameViewModel,
    highScore: Int,
    externalInput: ExternalInputType,
    selectedChar: PlayerCharacter,
    selectedStage: Int,
    blurFallback: Boolean,
    onSelectChar: (PlayerCharacter) -> Unit,
    onSelectStage: (Int) -> Unit,
    onStart: () -> Unit,
    onOpenWorldMap: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val leftAlpha = if (blurFallback) 0xE2 else 0xB8
    val midAlpha = if (blurFallback) 0xAA else 0x58
    val rightAlpha = if (blurFallback) 0x44 else 0x12

    val inf = rememberInfiniteTransition(label = "menu_anim")
    val logoBob by inf.animateFloat(
        initialValue = -3.5f,
        targetValue = 3.5f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "logo_bob"
    )
    val haloAlpha by inf.animateFloat(
        initialValue = 0.24f,
        targetValue = 0.48f,
        animationSpec = infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "logo_halo"
    )
    val ctaPulse by inf.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "cta_pulse"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    0.0f to Color(leftAlpha shl 24 or 0x101014),
                    0.52f to Color(midAlpha shl 24 or 0x101014),
                    1.0f to Color(rightAlpha shl 24 or 0x101014)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 10.dp)
    ) {
        val compact = maxHeight < 420.dp
        val logoW = if (compact) 192.dp else 244.dp
        val logoH = if (compact) 80.dp else 108.dp
        val vGap = if (compact) 6.dp else 10.dp

        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .widthIn(max = 392.dp)
        ) {
            // High score & active input indicator
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .background(Color(0xB818181D), RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Icon(Icons.Filled.EmojiEvents, null, tint = NesCoinYellow, modifier = Modifier.size(14.dp))
                    Text("TOP", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesCoinYellow)
                    Text("%06d".format(highScore), style = MaterialTheme.typography.labelLarge.copy(fontSize = 9.sp), color = NesHudWhite)
                }

                if (externalInput != ExternalInputType.NONE) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .background(Color(0xAA102A14), RoundedCornerShape(10.dp))
                            .border(1.dp, NesLuigiGreen, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Icon(
                            if (externalInput == ExternalInputType.GAMEPAD) Icons.Filled.Gamepad else Icons.Filled.Keyboard,
                            null, tint = NesLuigiGreen, modifier = Modifier.size(14.dp)
                        )
                        Text(externalInput.name, style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp), color = NesHudWhite)
                    }
                }
            }

            Spacer(Modifier.height(vGap))

            // Animated floating Title Logo with breathing warm halo
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.graphicsLayer { translationY = logoBob * density }
            ) {
                Box(
                    Modifier
                        .width(logoW + 24.dp)
                        .height(logoH)
                        .background(Brush.radialGradient(listOf(NesQuestionGold.copy(alpha = haloAlpha), Color.Transparent)))
                )
                Image(
                    bitmap = viewModel.sprites.sprite("title_logo"),
                    contentDescription = stringResource(R.string.cd_title_logo),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    modifier = Modifier.width(logoW).height(logoH)
                )
            }

            Spacer(Modifier.height(vGap))

            // Mario & Luigi refreshed palette selector cards with soft spring bounce
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlayerCharacter.entries.forEach { ch ->
                    val sel = selectedChar == ch
                    val cardScale by animateFloatAsState(
                        targetValue = if (sel) 1.05f else 0.97f,
                        animationSpec = spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMedium),
                        label = "char_scale_${ch.prefix}"
                    )
                    val accent = if (ch == PlayerCharacter.MARIO) NesMarioRed else NesLuigiGreen
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .scale(cardScale)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) accent else Color(0xBB1C1C22))
                            .border(
                                width = if (sel) 2.dp else 1.dp,
                                color = if (sel) NesCoinYellow else Color(0x44FFFFFF),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectChar(ch) }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("select_${ch.prefix}_button")
                    ) {
                        Image(
                            bitmap = viewModel.sprites.sprite("${ch.prefix}_small_idle"),
                            contentDescription = ch.displayName,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(ch.displayName, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = NesHudWhite)
                    }
                }
            }

            Spacer(Modifier.height(vGap))

            // Stage Selector Pills (1-1 to 1-4)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("1-1", "1-2", "1-3", "1-4").forEachIndexed { idx, label ->
                    val sel = selectedStage == idx
                    val pillScale by animateFloatAsState(
                        targetValue = if (sel) 1.06f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                        label = "stage_scale_$label"
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .scale(pillScale)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) NesQuestionGold else Color(0xAA18181F))
                            .border(1.5.dp, if (sel) NesHudWhite else Color(0x44FFFFFF), RoundedCornerShape(10.dp))
                            .clickable { onSelectStage(idx) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        if (idx == 3) {
                            Icon(
                                Icons.Filled.LocalFireDepartment,
                                null,
                                tint = if (sel) NesMarioRed else NesQuestionGold,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                            color = if (sel) Color.Black else NesHudWhite
                        )
                    }
                }
            }

            Spacer(Modifier.height(vGap + 2.dp))

            // Primary Actions Row: START GAME + WORLD MAP + SETTINGS
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onStart,
                    colors = ButtonDefaults.buttonColors(containerColor = NesMarioRed),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .border(2.dp, NesCoinYellow.copy(alpha = ctaPulse), RoundedCornerShape(12.dp))
                        .testTag("start_game_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, null, tint = NesCoinYellow, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("START", style = MaterialTheme.typography.titleMedium.copy(fontSize = 10.sp), color = NesHudWhite)
                }

                Button(
                    onClick = onOpenWorldMap,
                    colors = ButtonDefaults.buttonColors(containerColor = NesLuigiGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .border(1.5.dp, Color(0x66FFFFFF), RoundedCornerShape(12.dp))
                        .testTag("menu_world_map_button")
                ) {
                    Icon(Icons.Filled.Map, "World map", tint = NesHudWhite, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("MAP", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesHudWhite)
                }

                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xCC1E1E24)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .border(1.5.dp, Color(0x66FFFFFF), RoundedCornerShape(12.dp))
                        .testTag("menu_settings_button")
                ) {
                    Icon(Icons.Filled.Settings, "Settings", tint = NesQuestionGold, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CFG", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesHudWhite)
                }
            }
        }
    }
}

@Composable
private fun IntroCard(hud: HudSnapshot, viewModel: GameViewModel) {
    Box(
        modifier = Modifier.fillMaxSize().background(NesBlack),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(hud.stageBannerText, style = MaterialTheme.typography.titleLarge, color = NesHudWhite)
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Image(
                    bitmap = viewModel.sprites.sprite("${hud.character.prefix}_small_idle"),
                    contentDescription = null,
                    modifier = Modifier.size(34.dp)
                )
                Text("x  ${hud.lives}", style = MaterialTheme.typography.titleLarge, color = NesHudWhite)
            }
        }
    }
}

@Composable
private fun PauseOverlay(
    blurFallback: Boolean,
    onResume: () -> Unit,
    onWorldMap: () -> Unit,
    onSettings: () -> Unit,
    onCustomizeTouch: () -> Unit,
    onRestart: () -> Unit,
    onTitle: () -> Unit
) {
    val scrim = if (blurFallback) Color(0xC8101014) else Color(0x88101014)
    Box(
        modifier = Modifier.fillMaxSize().background(scrim),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .background(Color(0xD218181E), RoundedCornerShape(18.dp))
                .border(1.5.dp, Color(0x55FFFFFF), RoundedCornerShape(18.dp))
                .padding(horizontal = 26.dp, vertical = 18.dp)
        ) {
            Text("PAUSED", style = MaterialTheme.typography.displayLarge.copy(fontSize = 18.sp), color = NesQuestionGold)
            Spacer(Modifier.height(2.dp))
            Button(
                onClick = onResume,
                colors = ButtonDefaults.buttonColors(containerColor = NesMarioRed),
                modifier = Modifier.width(248.dp).heightIn(min = 48.dp).testTag("resume_button")
            ) {
                Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("RESUME", style = MaterialTheme.typography.labelLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(248.dp)) {
                Button(
                    onClick = onWorldMap,
                    colors = ButtonDefaults.buttonColors(containerColor = NesLuigiGreen),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pause_world_map_button")
                ) {
                    Icon(Icons.Filled.Map, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("MAP", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp))
                }
                Button(
                    onClick = onSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF282832)),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pause_settings_button")
                ) {
                    Icon(Icons.Filled.Settings, null, tint = NesQuestionGold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CFG", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesHudWhite)
                }
            }
            OutlinedButton(
                onClick = onCustomizeTouch,
                modifier = Modifier.width(248.dp).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Filled.TouchApp, null, tint = NesCoinYellow, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("CUSTOMIZE CONTROLS", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesHudWhite)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(248.dp)) {
                OutlinedButton(
                    onClick = onRestart,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("restart_stage_button")
                ) {
                    Icon(Icons.Filled.Refresh, null, tint = NesHudWhite, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("RETRY", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesHudWhite)
                }
                OutlinedButton(
                    onClick = onTitle,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("title_screen_button")
                ) {
                    Icon(Icons.Filled.Home, null, tint = NesHudWhite, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("MENU", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesHudWhite)
                }
            }
        }
    }
}

@Composable
private fun EndOverlay(
    title: String,
    subtitle: String,
    buttonLabel: String,
    onPrimary: () -> Unit,
    onTitle: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0x99101014)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.displayLarge.copy(fontSize = 22.sp), color = NesHudWhite)
            Text(subtitle, style = MaterialTheme.typography.titleMedium, color = NesCoinYellow)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Button(
                    onClick = onPrimary,
                    colors = ButtonDefaults.buttonColors(containerColor = NesMarioRed),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("retry_button")
                ) {
                    Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(buttonLabel, style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onTitle,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("end_title_button")
                ) {
                    Icon(Icons.Filled.Home, null, tint = NesHudWhite, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("MAIN MENU", style = MaterialTheme.typography.labelLarge, color = NesHudWhite)
                }
            }
        }
    }
}

@Composable
private fun WorldClearOverlay(
    score: Int,
    highScore: Int,
    character: PlayerCharacter,
    onPlayAgain: () -> Unit,
    onTitle: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0x77101014)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .border(1.5.dp, NesQuestionGold, RoundedCornerShape(16.dp))
                .background(Color(0xD816161C), RoundedCornerShape(16.dp))
                .padding(horizontal = 28.dp, vertical = 20.dp)
        ) {
            Icon(Icons.Filled.EmojiEvents, null, tint = NesCoinYellow, modifier = Modifier.size(34.dp))
            Text("WORLD 1 CLEAR!", style = MaterialTheme.typography.titleLarge, color = NesCoinYellow)
            Text(
                "THANK YOU ${character.displayName}! BOWSER IS DEFEATED",
                style = MaterialTheme.typography.bodyMedium,
                color = NesHudWhite,
                textAlign = TextAlign.Center
            )
            Text("SCORE %06d   TOP %06d".format(score, highScore), style = MaterialTheme.typography.labelLarge, color = NesQuestionGold)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onPlayAgain,
                    colors = ButtonDefaults.buttonColors(containerColor = NesLuigiGreen),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("play_again_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("PLAY AGAIN", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onTitle,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("clear_title_button")
                ) {
                    Icon(Icons.Filled.Home, null, tint = NesHudWhite, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("MAIN MENU", style = MaterialTheme.typography.labelLarge, color = NesHudWhite)
                }
            }
        }
    }
}
