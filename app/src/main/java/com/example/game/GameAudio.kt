package com.example.game

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import com.example.R

enum class Sfx(val resId: Int) {
    JUMP_SMALL(R.raw.smb_jump_small),
    JUMP_SUPER(R.raw.smb_jump_super),
    COIN(R.raw.smb_coin),
    STOMP(R.raw.smb_stomp),
    BUMP(R.raw.smb_bump),
    BREAK_BLOCK(R.raw.smb_breakblock),
    POWERUP_APPEARS(R.raw.smb_powerup_appears),
    POWERUP(R.raw.smb_powerup),
    FIREBALL(R.raw.smb_fireball),
    KICK(R.raw.smb_kick),
    FLAGPOLE(R.raw.smb_flagpole),
    STAGE_CLEAR(R.raw.smb_stage_clear),
    WORLD_CLEAR(R.raw.smb_world_clear),
    MARIO_DIE(R.raw.smb_mariodie),
    GAME_OVER(R.raw.smb_gameover),
    PAUSE(R.raw.smb_pause),
    PIPE(R.raw.smb_pipe),
    ONE_UP(R.raw.smb_1_up),
    BOWSER_FALLS(R.raw.smb_bowserfalls),
    BOWSER_FIRE(R.raw.smb_bowserfire),
    FIREWORKS(R.raw.smb_fireworks),
    VINE(R.raw.smb_vine),
    WARNING(R.raw.smb_warning)
}

/**
 * Lock-free, zero-boxing SFX engine backed by flat primitive arrays for sub-ms playback latency.
 */
class GameAudio(context: Context) {
    private val sfxCount = Sfx.entries.size
    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(12)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val loadedIds = IntArray(sfxCount)
    private val lastPlayedMs = LongArray(sfxCount)
    // Sample IDs are small monotonic ints starting at 1; BooleanArray gives O(1) lock-free lookup
    @Volatile private var readyFlags = BooleanArray(64)

    @Volatile var enabled: Boolean = true
    @Volatile var volume: Float = 0.9f
    @Volatile var pitchCombos: Boolean = true

    private var coinStreak = 0
    private var lastCoinMs = 0L

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0 && sampleId >= 0) {
                var flags = readyFlags
                if (sampleId >= flags.size) {
                    flags = flags.copyOf(sampleId + 32)
                    readyFlags = flags
                }
                flags[sampleId] = true
            }
        }
        val entries = Sfx.entries
        for (i in 0 until sfxCount) {
            loadedIds[i] = soundPool.load(context, entries[i].resId, 1)
        }
    }

    fun play(sfx: Sfx, gain: Float = 1.0f, rate: Float = 1.0f) {
        if (!enabled || volume <= 0.01f) return
        val ord = sfx.ordinal
        val now = SystemClock.uptimeMillis()
        val minGap = when (sfx) {
            Sfx.BUMP -> 70L
            Sfx.COIN -> 35L
            else -> 25L
        }
        if (now - lastPlayedMs[ord] < minGap) return
        lastPlayedMs[ord] = now

        val id = loadedIds[ord]
        val flags = readyFlags
        if (id <= 0 || id >= flags.size || !flags[id]) return

        val finalRate = if (pitchCombos && sfx == Sfx.COIN) {
            coinStreak = if (now - lastCoinMs < 650L) (coinStreak + 1).coerceAtMost(7) else 0
            lastCoinMs = now
            (1.0f + coinStreak * 0.045f).coerceIn(0.85f, 1.45f)
        } else {
            rate.coerceIn(0.5f, 2.0f)
        }

        val finalVol = (volume * gain).coerceIn(0f, 1f)
        soundPool.play(id, finalVol, finalVol, 1, 0, finalRate)
    }

    fun playStomp(combo: Int) {
        val pitch = if (pitchCombos) (0.98f + (combo - 1).coerceAtLeast(0) * 0.08f).coerceAtMost(1.5f) else 1.0f
        play(Sfx.STOMP, gain = 1.0f, rate = pitch)
    }

    fun pauseAll() = soundPool.autoPause()
    fun resumeAll() { if (enabled) soundPool.autoResume() }
    fun release() = soundPool.release()
}
