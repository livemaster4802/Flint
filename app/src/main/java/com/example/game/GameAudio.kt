package com.example.game

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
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

class GameAudio(context: Context) {
    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val loadedIds = mutableMapOf<Sfx, Int>()
    private val readySet = mutableSetOf<Int>()

    @Volatile
    var enabled: Boolean = true

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                synchronized(readySet) { readySet.add(sampleId) }
            }
        }
        Sfx.entries.forEach { sfx ->
            val id = soundPool.load(context, sfx.resId, 1)
            loadedIds[sfx] = id
        }
    }

    fun play(sfx: Sfx, volume: Float = 0.9f, rate: Float = 1.0f) {
        if (!enabled) return
        val id = loadedIds[sfx] ?: return
        val isReady = synchronized(readySet) { readySet.contains(id) }
        if (isReady) {
            soundPool.play(id, volume, volume, 1, 0, rate)
        }
    }

    fun pauseAll() {
        soundPool.autoPause()
    }

    fun resumeAll() {
        if (enabled) soundPool.autoResume()
    }

    fun release() {
        soundPool.release()
    }
}
