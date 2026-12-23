package com.example.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

enum class MusicTrack {
    NONE,
    OVERWORLD,
    OVERWORLD_MAP,
    UNDERGROUND,
    CASTLE,
    STARMAN
}

/**
 * Ultra-optimized real-time 44.1 kHz STEREO synth engine.
 * Uses precomputed MIDI frequency & 1024-sample sine LUTs, hoisted per-step note decoding,
 * and single-multiply exponential drum envelopes (zero pow/sin/exp calls per audio sample!).
 */
class ChiptuneMusic {
    private val sampleRate = 44100
    private val invSr = 1.0 / sampleRate
    private val sinTableSize = 1024
    private val sinTableMask = sinTableSize - 1
    private val sinLut = DoubleArray(sinTableSize) { i -> sin((i.toDouble() / sinTableSize) * (2.0 * PI)) }
    private val midiFreqLut = DoubleArray(128) { m -> if (m <= 0) 0.0 else 440.0 * 2.0.pow((m - 69) / 12.0) }

    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile var enabled: Boolean = true
    @Volatile var volume: Float = 0.7f
    @Volatile var bassBoost: Boolean = true
    @Volatile var track: MusicTrack = MusicTrack.NONE
        set(value) {
            if (field != value) {
                field = value
                stepIndex = 0
            }
        }
    @Volatile var hurryUp: Boolean = false
    @Volatile private var stepIndex: Int = 0
    private var worker: Thread? = null
    private var audioTrack: AudioTrack? = null

    private val overworldLead = intArrayOf(
        76, 76, 0, 76, 0, 72, 76, 0, 79, 0, 0, 0, 67, 0, 0, 0,
        72, 0, 0, 67, 0, 0, 64, 0, 0, 69, 0, 71, 0, 70, 69, 0,
        67, 76, 79, 81, 0, 77, 79, 0, 76, 0, 72, 74, 71, 0, 0, 0,
        72, 0, 0, 67, 0, 0, 64, 0, 0, 69, 0, 71, 0, 70, 69, 0,
        67, 76, 79, 81, 0, 77, 79, 0, 76, 0, 72, 74, 71, 0, 0, 0,
        0, 0, 79, 78, 77, 75, 0, 76, 0, 68, 69, 72, 0, 69, 72, 74,
        0, 0, 79, 78, 77, 75, 0, 76, 0, 84, 0, 84, 84, 0, 0, 0
    )
    private val overworldHarmony = intArrayOf(
        64, 64, 0, 64, 0, 60, 64, 0, 67, 0, 0, 0, 55, 0, 0, 0,
        60, 0, 0, 55, 0, 0, 52, 0, 0, 57, 0, 59, 0, 58, 57, 0,
        55, 64, 67, 69, 0, 65, 67, 0, 64, 0, 60, 62, 59, 0, 0, 0,
        60, 0, 0, 55, 0, 0, 52, 0, 0, 57, 0, 59, 0, 58, 57, 0,
        55, 64, 67, 69, 0, 65, 67, 0, 64, 0, 60, 62, 59, 0, 0, 0,
        0, 0, 67, 66, 65, 63, 0, 64, 0, 56, 57, 60, 0, 57, 60, 62,
        0, 0, 67, 66, 65, 63, 0, 64, 0, 72, 0, 72, 72, 0, 0, 0
    )
    private val overworldBass = intArrayOf(
        50, 50, 0, 50, 0, 50, 50, 0, 55, 0, 0, 0, 43, 0, 0, 0,
        48, 0, 0, 43, 0, 0, 40, 0, 0, 45, 0, 47, 0, 46, 45, 0,
        43, 52, 55, 57, 0, 53, 55, 0, 52, 0, 48, 50, 47, 0, 0, 0,
        48, 0, 0, 43, 0, 0, 40, 0, 0, 45, 0, 47, 0, 46, 45, 0,
        43, 52, 55, 57, 0, 53, 55, 0, 52, 0, 48, 50, 47, 0, 0, 0,
        48, 0, 55, 0, 52, 0, 48, 0, 41, 0, 48, 0, 48, 0, 45, 0,
        48, 0, 55, 0, 52, 0, 48, 0, 43, 0, 55, 0, 55, 0, 43, 0
    )

    // Breezy, cheerful Overworld Map travel theme!
    private val mapLead = intArrayOf(
        72, 0, 76, 0, 79, 0, 76, 0, 74, 0, 77, 0, 81, 0, 77, 0,
        72, 0, 76, 0, 79, 0, 84, 0, 79, 0, 76, 0, 72, 0, 0, 0
    )
    private val mapHarmony = intArrayOf(
        60, 0, 64, 0, 67, 0, 64, 0, 62, 0, 65, 0, 69, 0, 65, 0,
        60, 0, 64, 0, 67, 0, 72, 0, 67, 0, 64, 0, 60, 0, 0, 0
    )
    private val mapBass = intArrayOf(
        48, 0, 55, 0, 48, 0, 55, 0, 50, 0, 57, 0, 50, 0, 57, 0,
        48, 0, 55, 0, 48, 0, 55, 0, 43, 0, 55, 0, 48, 0, 0, 0
    )

    private val undergroundBass = intArrayOf(
        48, 60, 45, 57, 46, 58, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        48, 60, 45, 57, 46, 58, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        41, 53, 38, 50, 39, 51, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        41, 53, 38, 50, 39, 51, 0, 0, 51, 50, 49, 48, 0, 47, 46, 45
    )

    private val castleLead = intArrayOf(
        62, 68, 69, 68, 62, 68, 69, 68, 62, 68, 69, 68, 62, 68, 69, 68,
        61, 67, 68, 67, 61, 67, 68, 67, 61, 67, 68, 67, 61, 67, 68, 67,
        60, 66, 67, 66, 60, 66, 67, 66, 60, 66, 67, 66, 60, 66, 67, 66,
        62, 68, 69, 68, 63, 69, 70, 69, 64, 70, 71, 70, 62, 67, 69, 64
    )
    private val castleBass = intArrayOf(
        46, 0, 46, 0, 46, 0, 46, 0, 45, 0, 45, 0, 45, 0, 45, 0,
        44, 0, 44, 0, 44, 0, 44, 0, 43, 0, 43, 0, 43, 0, 43, 0
    )

    private val starLead = intArrayOf(
        72, 76, 79, 84, 79, 76, 72, 76, 74, 77, 81, 86, 81, 77, 74, 77,
        71, 74, 79, 83, 79, 74, 71, 74, 72, 76, 79, 84, 79, 76, 72, 0
    )
    private val starHarmony = intArrayOf(
        60, 64, 67, 72, 67, 64, 60, 64, 62, 65, 69, 74, 69, 65, 62, 65,
        59, 62, 67, 71, 67, 62, 59, 62, 60, 64, 67, 72, 67, 64, 60, 0
    )
    private val starBass = intArrayOf(
        48, 0, 55, 0, 48, 0, 55, 0, 50, 0, 57, 0, 50, 0, 57, 0,
        47, 0, 55, 0, 47, 0, 55, 0, 48, 0, 55, 0, 48, 0, 55, 0
    )

    private fun fastSin(phase01: Double): Double = sinLut[(phase01 * sinTableSize).toInt() and sinTableMask]

    private fun softClip(x: Double): Double = x / (1.0 + 0.52 * abs(x))

    fun start() {
        if (running) return
        running = true
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(8192)

        audioTrack = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes((minBuf * 3).coerceAtLeast(32768))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .apply { play() }
        }.getOrNull() ?: run {
            running = false
            return
        }

        // Precomputed per-sample exponential decay multipliers (zero exp() in hot loop!)
        val kickPitchDecay = Math.exp(-34.0 * invSr)
        val kickAmpDecay = Math.exp(-21.0 * invSr)
        val snareAmpDecay = Math.exp(-28.0 * invSr)
        val snareBodyDecay = Math.exp(-42.0 * invSr)
        val hatAmpDecay = Math.exp(-95.0 * invSr)
        val snareToneInc = 188.0 * invSr

        worker = thread(isDaemon = true, name = "ChiptuneMusicFast", priority = Thread.NORM_PRIORITY + 1) {
            val buf = ShortArray(8192) // 4096 stereo frames
            var leadPhaseA = 0.0
            var leadPhaseB = 0.0
            var harmPhase = 0.0
            var bassPhase = 0.0
            var subPhase = 0.0
            var kickPhase = 0.0
            var snareTonePhase = 0.0

            var kickAmp = 0.0
            var kickPitchEnv = 0.0
            var snareAmp = 0.0
            var snareBodyAmp = 0.0
            var hatAmp = 0.0

            var lpLeft = 0.0
            var lpRight = 0.0
            var hpNoisePrev = 0.0
            var samplesInStep = 0
            var noiseSeed = 9187

            // Hoisted per-step increments (computed ONCE per ~130ms step, NOT 44,100x/sec!)
            var leadIncA = 0.0
            var leadIncB = 0.0
            var harmInc = 0.0
            var bassInc = 0.0
            var subInc = 0.0
            var lastTrack = MusicTrack.NONE

            while (running) {
                val activeTrack = track
                if (paused || !enabled || volume <= 0.01f || activeTrack == MusicTrack.NONE) {
                    if (lastTrack != MusicTrack.NONE) {
                        buf.fill(0)
                        lastTrack = MusicTrack.NONE
                    }
                    runCatching { audioTrack?.write(buf, 0, buf.size) }
                    Thread.sleep(28)
                    continue
                }
                if (activeTrack != lastTrack) {
                    lastTrack = activeTrack
                    samplesInStep = 0
                }

                val stepDurMs = when (activeTrack) {
                    MusicTrack.STARMAN -> 94
                    MusicTrack.OVERWORLD_MAP -> 128
                    MusicTrack.CASTLE -> if (hurryUp) 96 else 124
                    MusicTrack.UNDERGROUND -> if (hurryUp) 114 else 144
                    else -> if (hurryUp) 108 else 138
                }
                val samplesPerStep = (sampleRate * stepDurMs) / 1000
                val invSamplesPerStep = 1.0 / samplesPerStep
                val masterVol = (volume.coerceIn(0f, 1f) * 0.34) * Short.MAX_VALUE
                val subGain = if (bassBoost) 0.56 else 0.24
                val kickGain = if (bassBoost) 0.72 else 0.44

                val frames = buf.size shr 1
                for (f in 0 until frames) {
                    if (samplesInStep == 0) {
                        val idx = stepIndex
                        val leadMidi: Int
                        val harmMidi: Int
                        val bassMidi: Int
                        val triggerKick: Boolean
                        val triggerSnare: Boolean
                        val triggerHat: Boolean

                        when (activeTrack) {
                            MusicTrack.OVERWORLD -> {
                                leadMidi = overworldLead[idx % overworldLead.size]
                                harmMidi = overworldHarmony[idx % overworldHarmony.size]
                                bassMidi = overworldBass[idx % overworldBass.size]
                                triggerKick = (idx and 3) == 0 || (idx and 15) == 10
                                triggerSnare = (idx and 7) == 4
                                triggerHat = (idx and 1) == 1
                            }
                            MusicTrack.OVERWORLD_MAP -> {
                                leadMidi = mapLead[idx % mapLead.size]
                                harmMidi = mapHarmony[idx % mapHarmony.size]
                                bassMidi = mapBass[idx % mapBass.size]
                                triggerKick = (idx and 3) == 0
                                triggerSnare = (idx and 7) == 4
                                triggerHat = (idx and 1) == 1
                            }
                            MusicTrack.UNDERGROUND -> {
                                leadMidi = 0
                                harmMidi = 0
                                bassMidi = undergroundBass[idx % undergroundBass.size]
                                triggerKick = (idx and 7) == 0 || (idx and 15) == 6
                                triggerSnare = (idx and 7) == 4
                                triggerHat = (idx and 3) == 2
                            }
                            MusicTrack.CASTLE -> {
                                leadMidi = castleLead[idx % castleLead.size]
                                harmMidi = if (leadMidi > 0) leadMidi - 12 else 0
                                bassMidi = castleBass[idx % castleBass.size]
                                triggerKick = (idx and 3) == 0 || (idx and 7) == 6
                                triggerSnare = (idx and 7) == 4 || (idx and 15) == 14
                                triggerHat = (idx and 1) == 1
                            }
                            MusicTrack.STARMAN -> {
                                leadMidi = starLead[idx % starLead.size]
                                harmMidi = starHarmony[idx % starHarmony.size]
                                bassMidi = starBass[idx % starBass.size]
                                triggerKick = (idx and 1) == 0
                                triggerSnare = (idx and 3) == 2
                                triggerHat = true
                            }
                            MusicTrack.NONE -> {
                                leadMidi = 0; harmMidi = 0; bassMidi = 0
                                triggerKick = false; triggerSnare = false; triggerHat = false
                            }
                        }

                        val lFreq = if (leadMidi in 1..127) midiFreqLut[leadMidi] else 0.0
                        leadIncA = lFreq * invSr
                        leadIncB = lFreq * 1.004 * invSr
                        harmInc = if (harmMidi in 1..127) midiFreqLut[harmMidi] * invSr else 0.0
                        val bFreq = if (bassMidi in 1..127) midiFreqLut[bassMidi] else 0.0
                        bassInc = bFreq * invSr
                        subInc = bFreq * 0.5 * invSr

                        if (triggerKick) { kickAmp = 1.0; kickPitchEnv = 1.0; kickPhase = 0.0 }
                        if (triggerSnare) { snareAmp = 1.0; snareBodyAmp = 1.0; snareTonePhase = 0.0 }
                        if (triggerHat) { hatAmp = 1.0 }
                    }

                    val stepProgress = samplesInStep * invSamplesPerStep
                    val noteEnv = when {
                        stepProgress < 0.03 -> stepProgress * 33.3333
                        stepProgress < 0.80 -> 1.0 - (stepProgress - 0.03) * 0.30
                        stepProgress < 0.88 -> (1.0 - (stepProgress - 0.80) * 12.5) * 0.77
                        else -> 0.0
                    }

                    var left = 0.0
                    var right = 0.0

                    if (leadIncA > 0.0 && noteEnv > 0.0) {
                        leadPhaseA += leadIncA
                        if (leadPhaseA >= 1.0) leadPhaseA -= 1.0
                        leadPhaseB += leadIncB
                        if (leadPhaseB >= 1.0) leadPhaseB -= 1.0
                        val oscA = if (leadPhaseA < 0.25) 0.52 else -0.52
                        val oscB = if (leadPhaseB < 0.5) (leadPhaseB * 2.0 - 0.5) else (1.5 - leadPhaseB * 2.0)
                        val e = noteEnv * 0.42
                        left += (oscA * 0.72 + oscB * 0.28) * e
                        right += (oscA * 0.62 + oscB * 0.38) * e
                    }

                    if (harmInc > 0.0 && noteEnv > 0.0) {
                        harmPhase += harmInc
                        if (harmPhase >= 1.0) harmPhase -= 1.0
                        val hVal = (if (harmPhase < 0.18) 0.40 else -0.40) * noteEnv * 0.24
                        left += hVal * 0.45
                        right += hVal * 0.95
                    }

                    if (bassInc > 0.0 && stepProgress < 0.88) {
                        bassPhase += bassInc
                        if (bassPhase >= 1.0) bassPhase -= 1.0
                        subPhase += subInc
                        if (subPhase >= 1.0) subPhase -= 1.0
                        val bEnv = 1.0 - stepProgress * 0.22
                        val tri = if (bassPhase < 0.5) (bassPhase * 4.0 - 1.0) else (3.0 - bassPhase * 4.0)
                        val bassMix = (tri * 0.44 + fastSin(subPhase) * subGain) * bEnv
                        left += bassMix
                        right += bassMix
                    }

                    if (kickAmp > 0.008) {
                        kickPhase += (42.0 + 106.0 * kickPitchEnv) * invSr
                        if (kickPhase >= 1.0) kickPhase -= 1.0
                        val kick = fastSin(kickPhase) * kickAmp * kickGain
                        left += kick
                        right += kick
                        kickAmp *= kickAmpDecay
                        kickPitchEnv *= kickPitchDecay
                    }

                    if (snareAmp > 0.01 || hatAmp > 0.01) {
                        noiseSeed = noiseSeed * 1103515245 + 12345
                        val rawNoise = ((noiseSeed shr 16) and 0xFF) * 0.0078125 - 1.0
                        val hpNoise = rawNoise - hpNoisePrev * 0.85
                        hpNoisePrev = rawNoise

                        if (snareAmp > 0.01) {
                            snareTonePhase += snareToneInc
                            if (snareTonePhase >= 1.0) snareTonePhase -= 1.0
                            val sn = fastSin(snareTonePhase) * snareBodyAmp * 0.16 + hpNoise * snareAmp * 0.22
                            left += sn * 0.92
                            right += sn * 1.05
                            snareAmp *= snareAmpDecay
                            snareBodyAmp *= snareBodyDecay
                        }
                        if (hatAmp > 0.01) {
                            val hat = hpNoise * hatAmp * 0.10
                            left += hat * 1.08
                            right += hat * 0.86
                            hatAmp *= hatAmpDecay
                        }
                    }

                    val satL = softClip(left)
                    val satR = softClip(right)
                    lpLeft += (satL - lpLeft) * 0.56
                    lpRight += (satR - lpRight) * 0.56

                    val o = f shl 1
                    buf[o] = (lpLeft * masterVol).toInt().coerceIn(-32767, 32767).toShort()
                    buf[o + 1] = (lpRight * masterVol).toInt().coerceIn(-32767, 32767).toShort()

                    samplesInStep++
                    if (samplesInStep >= samplesPerStep) {
                        samplesInStep = 0
                        stepIndex = (stepIndex + 1) and 255
                    }
                }
                runCatching { audioTrack?.write(buf, 0, buf.size) }
            }
        }
    }

    fun pause() {
        paused = true
        runCatching { audioTrack?.pause() }
    }

    fun resume() {
        paused = false
        runCatching { audioTrack?.play() }
    }

    fun release() {
        running = false
        runCatching { worker?.join(300) }
        worker = null
        runCatching {
            audioTrack?.stop()
            audioTrack?.release()
        }
        audioTrack = null
    }
}
