package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.game.GamePhase
import com.example.game.GameViewModel
import com.example.game.HudSnapshot
import com.example.game.PlayerCharacter
import com.example.ui.theme.NesBlack
import com.example.ui.theme.NesCoinYellow
import com.example.ui.theme.NesHudWhite
import com.example.ui.theme.NesLuigiGreen
import com.example.ui.theme.NesMarioRed
import com.example.ui.theme.NesQuestionGold
import com.example.ui.theme.OverlayScrim

@Composable
fun GameScreen(viewModel: GameViewModel) {
    val hud by viewModel.hud.collectAsStateWithLifecycle()

    // Drive native Kotlin game loop tied cleanly to display refresh rate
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

    // Back button pauses gameplay or returns to title cleanly
    BackHandler(enabled = hud.phase == GamePhase.PLAYING || hud.phase == GamePhase.PAUSED) {
        if (hud.phase == GamePhase.PLAYING) viewModel.togglePause()
        else viewModel.returnToTitle()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NesBlack)
    ) {
        // Live game world Canvas (visible on title, gameplay, dying, clear, pause!)
        GameCanvas(
            engine = viewModel.engine,
            sprites = viewModel.sprites,
            renderTick = hud.renderTick,
            modifier = Modifier.fillMaxSize()
        )

        // Authentic NES HUD bar across top
        if (hud.phase != GamePhase.INTRO) {
            ArcadeHud(
                hud = hud,
                onPauseClick = { viewModel.togglePause() },
                onSoundClick = { viewModel.toggleSound() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        // Touch controls during active gameplay
        if (hud.phase == GamePhase.PLAYING) {
            TouchControls(
                form = hud.form,
                onLeftChanged = { viewModel.leftHeld = it },
                onRightChanged = { viewModel.rightHeld = it },
                onDownChanged = { viewModel.downHeld = it },
                onJumpDown = { viewModel.onJumpPressed() },
                onJumpUp = { viewModel.onJumpReleased() },
                onRunDown = { viewModel.onRunPressed() },
                onRunUp = { viewModel.onRunReleased() }
            )
        }

        // Overlays by phase
        when (hud.phase) {
            GamePhase.TITLE -> TitleOverlay(
                viewModel = viewModel,
                highScore = hud.highScore
            )
            GamePhase.INTRO -> IntroCard(
                hud = hud,
                viewModel = viewModel
            )
            GamePhase.PAUSED -> PauseOverlay(
                onResume = { viewModel.togglePause() },
                onRestart = { viewModel.restartStage() },
                onTitle = { viewModel.returnToTitle() }
            )
            GamePhase.GAME_OVER -> EndOverlay(
                title = stringResource(R.string.game_over_title),
                subtitle = "SCORE %06d".format(hud.score),
                buttonLabel = stringResource(R.string.action_try_again),
                onPrimary = { viewModel.startGame(hud.character) },
                onTitle = { viewModel.returnToTitle() }
            )
            GamePhase.TIME_UP -> EndOverlay(
                title = stringResource(R.string.time_up_title),
                subtitle = "SCORE %06d".format(hud.score),
                buttonLabel = stringResource(R.string.action_try_again),
                onPrimary = { viewModel.startGame(hud.character) },
                onTitle = { viewModel.returnToTitle() }
            )
            GamePhase.WORLD_CLEAR -> WorldClearOverlay(
                score = hud.score,
                highScore = hud.highScore,
                character = hud.character,
                onPlayAgain = { viewModel.startGame(hud.character) },
                onTitle = { viewModel.returnToTitle() }
            )
            else -> Unit
        }
    }
}

@Composable
private fun ArcadeHud(
    hud: HudSnapshot,
    onPauseClick: () -> Unit,
    onSoundClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        HudColumn(hud.character.displayName, "%06d".format(hud.score))
        HudColumn(stringResource(R.string.label_coins), "x%02d".format(hud.coins), valueColor = NesCoinYellow)
        HudColumn(stringResource(R.string.label_world), hud.worldId)
        HudColumn(
            stringResource(R.string.label_time),
            "%03d".format(hud.timeLeft),
            valueColor = if (hud.warningActive) NesMarioRed else NesHudWhite
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onSoundClick,
                modifier = Modifier.testTag("sound_toggle_button")
            ) {
                Icon(
                    imageVector = if (hud.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = stringResource(R.string.cd_sound_toggle),
                    tint = NesHudWhite,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (hud.phase == GamePhase.PLAYING || hud.phase == GamePhase.PAUSED) {
                IconButton(
                    onClick = onPauseClick,
                    modifier = Modifier.testTag("pause_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Pause,
                        contentDescription = stringResource(R.string.cd_pause),
                        tint = NesHudWhite,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HudColumn(label: String, value: String, valueColor: Color = NesHudWhite) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = NesHudWhite
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 11.sp),
            color = valueColor
        )
    }
}

@Composable
private fun TitleOverlay(viewModel: GameViewModel, highScore: Int) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x28000000)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 24.dp)
        ) {
            Image(
                bitmap = viewModel.sprites.sprite("title_logo"),
                contentDescription = stringResource(R.string.cd_title_logo),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .width(300.dp)
                    .height(150.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "${stringResource(R.string.label_top)}- %06d".format(highScore),
                style = MaterialTheme.typography.labelLarge,
                color = NesHudWhite
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(
                    onClick = { viewModel.startGame(PlayerCharacter.MARIO) },
                    colors = ButtonDefaults.buttonColors(containerColor = NesMarioRed),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .border(2.dp, NesHudWhite, RoundedCornerShape(8.dp))
                        .testTag("play_mario_button")
                ) {
                    Image(
                        bitmap = viewModel.sprites.sprite("mario_small_idle"),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_play_mario),
                        style = MaterialTheme.typography.labelLarge,
                        color = NesHudWhite
                    )
                }
                Button(
                    onClick = { viewModel.startGame(PlayerCharacter.LUIGI) },
                    colors = ButtonDefaults.buttonColors(containerColor = NesLuigiGreen),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .border(2.dp, NesHudWhite, RoundedCornerShape(8.dp))
                        .testTag("play_luigi_button")
                ) {
                    Image(
                        bitmap = viewModel.sprites.sprite("luigi_small_idle"),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_play_luigi),
                        style = MaterialTheme.typography.labelLarge,
                        color = NesHudWhite
                    )
                }
            }
        }
    }
}

@Composable
private fun IntroCard(hud: HudSnapshot, viewModel: GameViewModel) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NesBlack),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = hud.stageBannerText,
                style = MaterialTheme.typography.titleLarge,
                color = NesHudWhite
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Image(
                    bitmap = viewModel.sprites.sprite("${hud.character.prefix}_small_idle"),
                    contentDescription = null,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = "${stringResource(R.string.label_lives)}  ${hud.lives}",
                    style = MaterialTheme.typography.titleLarge,
                    color = NesHudWhite
                )
            }
        }
    }
}

@Composable
private fun PauseOverlay(
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onTitle: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OverlayScrim),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.paused_title),
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 22.sp),
                color = NesQuestionGold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onResume,
                colors = ButtonDefaults.buttonColors(containerColor = NesMarioRed),
                modifier = Modifier
                    .width(220.dp)
                    .height(48.dp)
                    .testTag("resume_button")
            ) {
                Text(stringResource(R.string.action_resume), style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = onRestart,
                modifier = Modifier
                    .width(220.dp)
                    .height(48.dp)
                    .testTag("restart_stage_button")
            ) {
                Text(stringResource(R.string.action_restart), style = MaterialTheme.typography.labelLarge, color = NesHudWhite)
            }
            OutlinedButton(
                onClick = onTitle,
                modifier = Modifier
                    .width(220.dp)
                    .height(48.dp)
                    .testTag("title_screen_button")
            ) {
                Text(stringResource(R.string.action_title), style = MaterialTheme.typography.labelLarge, color = NesHudWhite)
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
        modifier = Modifier
            .fillMaxSize()
            .background(OverlayScrim),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 22.sp),
                color = NesHudWhite
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.titleMedium,
                color = NesCoinYellow
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Button(
                    onClick = onPrimary,
                    colors = ButtonDefaults.buttonColors(containerColor = NesMarioRed),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("retry_button")
                ) {
                    Text(buttonLabel, style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onTitle,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("end_title_button")
                ) {
                    Text(stringResource(R.string.action_title), style = MaterialTheme.typography.labelLarge, color = NesHudWhite)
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
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x55000000)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .border(2.dp, NesQuestionGold, RoundedCornerShape(12.dp))
                .background(OverlayScrim, RoundedCornerShape(12.dp))
                .padding(horizontal = 28.dp, vertical = 20.dp)
        ) {
            Text(
                text = stringResource(R.string.world_clear_title),
                style = MaterialTheme.typography.titleLarge,
                color = NesCoinYellow
            )
            Text(
                text = "THANK YOU ${character.displayName}! BOWSER IS DEFEATED",
                style = MaterialTheme.typography.bodyMedium,
                color = NesHudWhite,
                textAlign = TextAlign.Center
            )
            Text(
                text = "SCORE %06d   TOP %06d".format(score, highScore),
                style = MaterialTheme.typography.labelLarge,
                color = NesQuestionGold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onPlayAgain,
                    colors = ButtonDefaults.buttonColors(containerColor = NesLuigiGreen),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("play_again_button")
                ) {
                    Text(stringResource(R.string.action_play_again), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onTitle,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("clear_title_button")
                ) {
                    Text(stringResource(R.string.action_title), style = MaterialTheme.typography.labelLarge, color = NesHudWhite)
                }
            }
        }
    }
}
