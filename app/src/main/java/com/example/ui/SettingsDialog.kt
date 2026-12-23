package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.ColorMappingMode
import com.example.game.ExternalInputType
import com.example.game.FilterMode
import com.example.game.GameSettings
import com.example.game.ResolutionMode
import com.example.game.TouchControlMode
import com.example.ui.theme.NesCoinYellow
import com.example.ui.theme.NesHudWhite
import com.example.ui.theme.NesLuigiGreen
import com.example.ui.theme.NesMarioRed
import com.example.ui.theme.NesQuestionGold

@Composable
fun SettingsDialog(
    settings: GameSettings,
    externalInput: ExternalInputType,
    onUpdate: ((GameSettings) -> GameSettings) -> Unit,
    onOpenTouchEditor: () -> Unit,
    onClose: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0=GRAPHICS, 1=AUDIO, 2=CONTROLS

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99101014))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .background(Color(0xDC16161B), RoundedCornerShape(18.dp))
                .border(1.5.dp, Color(0x55FFFFFF), RoundedCornerShape(18.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Tune, null, tint = NesCoinYellow, modifier = Modifier.size(20.dp))
                    Text("SETTINGS", style = MaterialTheme.typography.titleLarge, color = NesCoinYellow)
                }
                OutlinedButton(
                    onClick = onClose,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("settings_close_button")
                ) {
                    Icon(Icons.Filled.Check, null, tint = NesLuigiGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("DONE", style = MaterialTheme.typography.labelSmall, color = NesHudWhite)
                }
            }

            // Tab row with icons
            val tabs = listOf(
                Triple("GRAPHICS", Icons.Filled.Tune, 0),
                Triple("AUDIO", Icons.Filled.GraphicEq, 1),
                Triple("CONTROLS", Icons.Filled.Gamepad, 2)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                tabs.forEach { (label, icon, idx) ->
                    val active = tab == idx
                    Button(
                        onClick = { tab = idx },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (active) NesMarioRed else Color(0xFF26262E)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(icon, null, tint = if (active) NesCoinYellow else NesHudWhite, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesHudWhite)
                    }
                }
            }

            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "settings_tab_content",
                modifier = Modifier.weight(1f, fill = false)
            ) { currentTab ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (currentTab) {
                        0 -> {
                            SectionHeader(Icons.Filled.HighQuality, "RESOLUTION")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ResolutionMode.entries.forEach { mode ->
                                    val sel = settings.resolutionMode == mode
                                    Button(
                                        onClick = { onUpdate { it.copy(resolutionMode = mode) } },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (sel) NesQuestionGold else Color(0xFF26262E)
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("res_${mode.shortLabel}")
                                    ) {
                                        Text(
                                            mode.shortLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
                                            color = if (sel) Color.Black else NesHudWhite
                                        )
                                    }
                                }
                            }

                            SectionHeader(Icons.Filled.Palette, "COLOR MAPPING")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ColorMappingMode.entries.forEach { mode ->
                                    val sel = settings.colorMappingMode == mode
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (sel) Color(0xFF333340) else Color(0xFF22222A))
                                            .border(
                                                width = if (sel) 2.dp else 1.dp,
                                                color = if (sel) NesCoinYellow else Color(0x44FFFFFF),
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .clickable { onUpdate { it.copy(colorMappingMode = mode) } }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                            .testTag("color_map_${mode.name.lowercase()}")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .background(Color(mode.swatchHex), CircleShape)
                                                .border(1.dp, Color.White, CircleShape)
                                        )
                                        Text(
                                            mode.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
                                            color = if (sel) NesCoinYellow else NesHudWhite
                                        )
                                    }
                                }
                            }

                            ToggleRow(Icons.Filled.Speed, "LOW-LATENCY DISPLAY", settings.lowLatencyMode) { v ->
                                onUpdate { it.copy(lowLatencyMode = v) }
                            }
                            ToggleRow(Icons.Filled.AutoAwesome, "RTX GLOW & BLOOM", settings.bloomEnabled) { v ->
                                onUpdate { it.copy(bloomEnabled = v) }
                            }
                            if (settings.bloomEnabled) {
                                SliderRow(Icons.Filled.AutoAwesome, "GLOW POWER", settings.bloomIntensity) { v ->
                                    onUpdate { it.copy(bloomIntensity = v) }
                                }
                            }
                            ToggleRow(Icons.Filled.BlurOn, "BACKDROP BLUR", settings.uiBlurEnabled) { v ->
                                onUpdate { it.copy(uiBlurEnabled = v) }
                            }
                            ToggleRow(Icons.Filled.Palette, "POST-FX & VIGNETTE", settings.postProcessingEnabled) { v ->
                                onUpdate { it.copy(postProcessingEnabled = v) }
                            }
                            ToggleRow(Icons.Filled.Tv, "CRT SCANLINES", settings.scanlinesEnabled) { v ->
                                onUpdate { it.copy(scanlinesEnabled = v) }
                            }
                            ToggleRow(Icons.Filled.Grain, "DYNAMIC PARTICLES", settings.highParticles) { v ->
                                onUpdate { it.copy(highParticles = v) }
                            }
                            ToggleRow(Icons.Filled.ShowChart, "SHOW FPS COUNTER", settings.showFps) { v ->
                                onUpdate { it.copy(showFps = v) }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.HighQuality, null, tint = NesQuestionGold, modifier = Modifier.size(16.dp))
                                    Text("FILTER", style = MaterialTheme.typography.labelSmall, color = NesHudWhite)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterMode.entries.forEach { mode ->
                                        val sel = settings.filterMode == mode
                                        Button(
                                            onClick = { onUpdate { it.copy(filterMode = mode) } },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (sel) NesLuigiGreen else Color(0xFF26262E)
                                            ),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(mode.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp))
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            ToggleRow(Icons.Filled.MusicNote, "STEREO SYNTH MUSIC", settings.musicEnabled) { v ->
                                onUpdate { it.copy(musicEnabled = v) }
                            }
                            SliderRow(Icons.Filled.MusicNote, "MUSIC VOL", settings.musicVolume) { v ->
                                onUpdate { it.copy(musicVolume = v) }
                            }
                            ToggleRow(Icons.Filled.GraphicEq, "BASS BOOST & BEATS", settings.bassBoostEnabled) { v ->
                                onUpdate { it.copy(bassBoostEnabled = v) }
                            }
                            ToggleRow(Icons.AutoMirrored.Filled.VolumeUp, "SOUND EFFECTS", settings.sfxEnabled) { v ->
                                onUpdate { it.copy(sfxEnabled = v) }
                            }
                            SliderRow(Icons.AutoMirrored.Filled.VolumeUp, "SFX VOL", settings.sfxVolume) { v ->
                                onUpdate { it.copy(sfxVolume = v) }
                            }
                            ToggleRow(Icons.Filled.AutoAwesome, "COMBO PITCH", settings.pitchCombos) { v ->
                                onUpdate { it.copy(pitchCombos = v) }
                            }
                        }
                        2 -> {
                            val statusText = when (externalInput) {
                                ExternalInputType.GAMEPAD -> "CONNECTED: GAMEPAD (TOUCH AUTO-HIDDEN)"
                                ExternalInputType.KEYBOARD -> "CONNECTED: KEYBOARD (TOUCH AUTO-HIDDEN)"
                                ExternalInputType.NONE -> "INPUT: TOUCH SCREEN"
                            }
                            Text(statusText, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesCoinYellow)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Filled.TouchApp, null, tint = NesQuestionGold, modifier = Modifier.size(16.dp))
                                    Text("TOUCH UI", style = MaterialTheme.typography.labelSmall, color = NesHudWhite)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TouchControlMode.entries.forEach { mode ->
                                        val sel = settings.touchMode == mode
                                        Button(
                                            onClick = { onUpdate { it.copy(touchMode = mode) } },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (sel) NesLuigiGreen else Color(0xFF26262E)
                                            ),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(mode.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp))
                                        }
                                    }
                                }
                            }
                            ToggleRow(Icons.Filled.Vibration, "HAPTIC FEEDBACK", settings.hapticsEnabled) { v ->
                                onUpdate { it.copy(hapticsEnabled = v) }
                            }
                            Spacer(Modifier.height(2.dp))
                            Button(
                                onClick = onOpenTouchEditor,
                                colors = ButtonDefaults.buttonColors(containerColor = NesQuestionGold),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("customize_touch_button")
                            ) {
                                Icon(Icons.Filled.TouchApp, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("CUSTOMIZE TOUCH LAYOUT", style = MaterialTheme.typography.labelSmall, color = Color.Black)
                            }
                            Text(
                                "KEYS: ARROWS/WASD MOVE  SPACE/Z JUMP  SHIFT/X RUN-FIRE  P PAUSE  M MUTE",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp, lineHeight = 12.sp),
                                color = Color(0xFFCCCCCC)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = NesQuestionGold, modifier = Modifier.size(15.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesQuestionGold)
    }
}

@Composable
private fun ToggleRow(icon: ImageVector, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = if (checked) NesCoinYellow else Color(0xFF888894), modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp), color = NesHudWhite)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(icon: ImageVector, label: String, value: Float, onChange: (Float) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = NesQuestionGold, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesHudWhite)
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f)
        )
        Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = NesCoinYellow)
    }
}
