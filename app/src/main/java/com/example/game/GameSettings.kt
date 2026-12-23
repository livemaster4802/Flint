package com.example.game

import android.content.Context
import androidx.compose.runtime.Immutable

enum class TouchControlMode(val label: String) {
    AUTO("AUTO"),
    ALWAYS_ON("ON"),
    ALWAYS_OFF("OFF")
}

enum class FilterMode(val label: String) {
    CRISP("PIXEL"),
    SMOOTH("SMOOTH")
}

enum class ResolutionMode(val label: String, val shortLabel: String, val targetHeightPx: Int) {
    LOW_480P("LOW (480p)", "480p", 480),
    MEDIUM_720P("MED (720p)", "720p", 720),
    HIGH_1080P("HIGH (1080p)", "1080p", 1080),
    ULTRA_1440P("ULTRA (1440p)", "1440p", 1440)
}

enum class ColorMappingMode(val label: String, val swatchHex: Long) {
    REMASTERED("REMASTER", 0xFFFC9838),
    CLASSIC_NES("CLASSIC", 0xFF5C94FC),
    VIVID_HDR("VIVID", 0xFFFF3824),
    SUNSET("SUNSET", 0xFFFF7A2E),
    COOL_ARCADE("COOL", 0xFF28C8F0),
    MONO_DMG("DMG", 0xFF8BAC0F)
}

@Immutable
data class TouchLayout(
    val dpadOffsetX: Float = 0f,
    val dpadOffsetY: Float = 0f,
    val buttonsOffsetX: Float = 0f,
    val buttonsOffsetY: Float = 0f,
    val scale: Float = 1.0f,
    val opacity: Float = 0.78f
)

@Immutable
data class GameSettings(
    // Graphics & Display
    val resolutionMode: ResolutionMode = ResolutionMode.HIGH_1080P,
    val colorMappingMode: ColorMappingMode = ColorMappingMode.REMASTERED,
    val lowLatencyMode: Boolean = false,
    val bloomEnabled: Boolean = true,
    val bloomIntensity: Float = 0.9f,
    val uiBlurEnabled: Boolean = true,
    val postProcessingEnabled: Boolean = true,
    val scanlinesEnabled: Boolean = false,
    val filterMode: FilterMode = FilterMode.CRISP,
    val highParticles: Boolean = true,
    val showFps: Boolean = false,
    // Audio
    val musicEnabled: Boolean = true,
    val musicVolume: Float = 0.7f,
    val sfxEnabled: Boolean = true,
    val sfxVolume: Float = 0.9f,
    val pitchCombos: Boolean = true,
    val bassBoostEnabled: Boolean = true,
    // Controls
    val touchMode: TouchControlMode = TouchControlMode.AUTO,
    val hapticsEnabled: Boolean = true,
    val touchLayout: TouchLayout = TouchLayout()
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("smb_prefs", Context.MODE_PRIVATE)

    fun load(): GameSettings = GameSettings(
        resolutionMode = runCatching {
            ResolutionMode.valueOf(prefs.getString("resolution_mode", ResolutionMode.HIGH_1080P.name)!!)
        }.getOrDefault(ResolutionMode.HIGH_1080P),
        colorMappingMode = runCatching {
            ColorMappingMode.valueOf(prefs.getString("color_mapping_mode", ColorMappingMode.REMASTERED.name)!!)
        }.getOrDefault(ColorMappingMode.REMASTERED),
        lowLatencyMode = prefs.getBoolean("low_latency_mode", false),
        bloomEnabled = prefs.getBoolean("bloom_enabled", true),
        bloomIntensity = prefs.getFloat("bloom_intensity", 0.9f).coerceIn(0f, 1f),
        uiBlurEnabled = prefs.getBoolean("ui_blur_enabled", true),
        postProcessingEnabled = prefs.getBoolean("post_fx_enabled", true),
        scanlinesEnabled = prefs.getBoolean("scanlines_enabled", false),
        filterMode = runCatching {
            FilterMode.valueOf(prefs.getString("filter_mode", FilterMode.CRISP.name)!!)
        }.getOrDefault(FilterMode.CRISP),
        highParticles = prefs.getBoolean("high_particles", true),
        showFps = prefs.getBoolean("show_fps", false),
        musicEnabled = prefs.getBoolean("music_enabled", true),
        musicVolume = prefs.getFloat("music_volume", 0.7f).coerceIn(0f, 1f),
        sfxEnabled = prefs.getBoolean("sound_enabled", true),
        sfxVolume = prefs.getFloat("sfx_volume", 0.9f).coerceIn(0f, 1f),
        pitchCombos = prefs.getBoolean("pitch_combos", true),
        bassBoostEnabled = prefs.getBoolean("bass_boost_enabled", true),
        touchMode = runCatching {
            TouchControlMode.valueOf(prefs.getString("touch_mode", TouchControlMode.AUTO.name)!!)
        }.getOrDefault(TouchControlMode.AUTO),
        hapticsEnabled = prefs.getBoolean("haptics_enabled", true),
        touchLayout = TouchLayout(
            dpadOffsetX = prefs.getFloat("dpad_ox", 0f),
            dpadOffsetY = prefs.getFloat("dpad_oy", 0f),
            buttonsOffsetX = prefs.getFloat("btns_ox", 0f),
            buttonsOffsetY = prefs.getFloat("btns_oy", 0f),
            scale = prefs.getFloat("touch_scale", 1.0f).coerceIn(0.7f, 1.45f),
            opacity = prefs.getFloat("touch_opacity", 0.78f).coerceIn(0.25f, 1.0f)
        )
    )

    fun save(s: GameSettings) {
        prefs.edit()
            .putString("resolution_mode", s.resolutionMode.name)
            .putString("color_mapping_mode", s.colorMappingMode.name)
            .putBoolean("low_latency_mode", s.lowLatencyMode)
            .putBoolean("bloom_enabled", s.bloomEnabled)
            .putFloat("bloom_intensity", s.bloomIntensity)
            .putBoolean("ui_blur_enabled", s.uiBlurEnabled)
            .putBoolean("post_fx_enabled", s.postProcessingEnabled)
            .putBoolean("scanlines_enabled", s.scanlinesEnabled)
            .putString("filter_mode", s.filterMode.name)
            .putBoolean("high_particles", s.highParticles)
            .putBoolean("show_fps", s.showFps)
            .putBoolean("music_enabled", s.musicEnabled)
            .putFloat("music_volume", s.musicVolume)
            .putBoolean("sound_enabled", s.sfxEnabled)
            .putFloat("sfx_volume", s.sfxVolume)
            .putBoolean("pitch_combos", s.pitchCombos)
            .putBoolean("bass_boost_enabled", s.bassBoostEnabled)
            .putString("touch_mode", s.touchMode.name)
            .putBoolean("haptics_enabled", s.hapticsEnabled)
            .putFloat("dpad_ox", s.touchLayout.dpadOffsetX)
            .putFloat("dpad_oy", s.touchLayout.dpadOffsetY)
            .putFloat("btns_ox", s.touchLayout.buttonsOffsetX)
            .putFloat("btns_oy", s.touchLayout.buttonsOffsetY)
            .putFloat("touch_scale", s.touchLayout.scale)
            .putFloat("touch_opacity", s.touchLayout.opacity)
            .apply()
    }

    fun getHighScore(): Int = prefs.getInt("high_score", 0)
    fun saveHighScore(score: Int) {
        prefs.edit().putInt("high_score", score).apply()
    }
}
