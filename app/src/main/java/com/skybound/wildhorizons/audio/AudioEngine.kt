package com.skybound.wildhorizons.audio

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.skybound.wildhorizons.core.AudioSettings
import com.skybound.wildhorizons.core.Sound
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// 100% procedural native audio: synthesised wingbeats, whooshes, calls, warning
// cues, impacts, biome music beds and wind — no sampled assets, AudioTrack only.
// ---------------------------------------------------------------------------

private const val SAMPLE_RATE = 44100
private const val BLOCK = 512

private class Voice(val kind: Int, val seed: Float) {
    var t = 0f
    var alive = true
}

private class NoiseGen(seed: Int) {
    private var a = seed

    fun next(): Float {
        a += 0x6D2B79F5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        return (((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0).toFloat() * 2f - 1f
    }
}

class AudioEngine {

    private var track: AudioTrack? = null
    private var thread: Thread? = null

    @Volatile private var running = false

    private val requests = ConcurrentLinkedQueue<Int>()
    private val voices = ArrayList<Voice>(24)
    private var noise = NoiseGen(1337)

    @Volatile private var master = 0.85f
    @Volatile private var musicLevel = 0.65f
    @Volatile private var environmentLevel = 0.75f
    @Volatile private var birdLevel = 0.85f
    @Volatile private var predatorLevel = 0.9f
    @Volatile private var uiLevel = 0.7f
    @Volatile private var muted = false

    @Volatile private var speedFactor = 0f
    @Volatile private var biomeMood = "serene"
    @Volatile private var windLevel = 0.5f
    @Volatile private var dangerLevel = 0f

    private var musicPhase = 0.0
    private var musicStep = 0
    private var pluckEnv = 0f
    private var pluckFreq = 220f
    private var melodyIndex = 0

    fun configure(settings: AudioSettings) {
        master = settings.master
        musicLevel = settings.music
        environmentLevel = settings.environment
        birdLevel = settings.bird
        predatorLevel = settings.predator
        uiLevel = settings.ui
        muted = settings.muted
    }

    fun setFlightState(speed: Float, mood: String, danger: Float) {
        speedFactor = ((speed - 20f) / 60f).coerceIn(0f, 1f)
        biomeMood = mood
        dangerLevel = danger.coerceIn(0f, 1f)
        windLevel = 0.35f + speedFactor * 0.65f
    }

    fun start() {
        if (running) return
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = if (minBuf > 0) minBuf * 2 else 8192
        val t = AudioTrack(
            AudioManager.STREAM_MUSIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize,
            AudioTrack.MODE_STREAM
        )
        track = t
        try {
            t.play()
        } catch (_: Throwable) {
            return
        }
        running = true
        thread = Thread { runLoop() }.also { it.priority = Thread.NORM_PRIORITY + 1; it.start() }
    }

    fun stop() {
        running = false
        try {
            thread?.join(400)
        } catch (_: Throwable) {
        }
        try {
            track?.pause()
            track?.flush()
            track?.release()
        } catch (_: Throwable) {
        }
        track = null
        thread = null
        voices.clear()
    }

    fun drain(queue: MutableList<Sound>) {
        if (queue.isEmpty()) return
        for (s in queue) requests.add(s.ordinal)
        queue.clear()
    }

    private fun runLoop() {
        val samples = FloatArray(BLOCK)
        val pcm = ShortArray(BLOCK)
        while (running) {
            while (requests.isNotEmpty()) {
                val ordinal = requests.poll() ?: break
                val kind = ordinal
                if (voices.size < 20) {
                    voices.add(Voice(kind, noise.next()))
                }
            }
            fill(samples)
            var peak = 0f
            for (i in 0 until BLOCK) {
                val v = samples[i]
                val a = abs(v)
                if (a > peak) peak = a
                pcm[i] = (v.coerceIn(-1f, 1f) * 32000f).toInt().toShort()
            }
            try {
                track?.write(pcm, 0, BLOCK)
            } catch (_: Throwable) {
                break
            }
            if (peak < 0f) break
        }
    }

    private fun fill(out: FloatArray) {
        java.util.Arrays.fill(out, 0f)
        if (muted) {
            // still advance the clock so restarting is seamless
            musicPhase += BLOCK / SAMPLE_RATE.toDouble()
            return
        }

        // ---- ambient wind ---------------------------------------------------
        val windGain = environmentLevel * (0.05f + windLevel * 0.14f)
        var brown = 0f
        for (i in 0 until BLOCK) {
            val w = noise.next()
            brown = (brown + w * 0.02f) * 0.995f
            out[i] += brown * windGain * 6f
        }

        // ---- procedural music bed ------------------------------------------
        val scale = moodScale(biomeMood)
        val stepDur = 0.42
        val step = (musicPhase / stepDur).toInt()
        if (step != musicStep) {
            musicStep = step
            melodyIndex = (melodyIndex + 1) % scale.size
            pluckFreq = scale[(melodyIndex * 3) % scale.size]
            pluckEnv = 1f
        }
        musicPhase += BLOCK / SAMPLE_RATE.toDouble()

        val padGain = musicLevel * 0.10f
        val rootFreq = scale[0] / 2f
        for (i in 0 until BLOCK) {
            val t = (musicPhase - (BLOCK - i) / SAMPLE_RATE.toDouble()).toFloat()
            val pad = sin(2f * PI.toFloat() * rootFreq * t) * 0.5f +
                sin(2f * PI.toFloat() * rootFreq * 1.5f * t) * 0.32f +
                sin(2f * PI.toFloat() * rootFreq * 2f * t) * 0.22f
            out[i] += pad * padGain
        }

        if (pluckEnv > 0.0005f) {
            val decay = exp(-3.2f * (BLOCK / SAMPLE_RATE.toFloat()))
            for (i in 0 until BLOCK) {
                val t = (BLOCK - i) / SAMPLE_RATE.toFloat()
                val tone = sin(2f * PI.toFloat() * pluckFreq * t) +
                    0.4f * sin(2f * PI.toFloat() * pluckFreq * 2f * t)
                out[i] += tone * pluckEnv * musicLevel * 0.07f
            }
            pluckEnv *= decay
        }

        // ---- one-shot voices ----------------------------------------------
        var i = 0
        while (i < voices.size) {
            val voice = voices[i]
            if (!renderVoice(voice, out)) {
                voices.removeAt(i)
            } else i++
        }

        // soft limiter
        for (i2 in 0 until BLOCK) {
            val v = out[i2] * master
            out[i2] = if (v > 0.95f) 0.95f else if (v < -0.95f) -0.95f else v
        }
    }

    /** Mixes one voice block; returns false when the voice finished. */
    private fun renderVoice(voice: Voice, out: FloatArray): Boolean {
        val dt = 1f / SAMPLE_RATE
        val dur = voiceDuration(voice.kind)
        if (voice.t >= dur) return false

        val uid = voice.kind
        for (n in 0 until BLOCK) {
            val t = voice.t + n * dt
            if (t >= dur) break
            val v = sampleVoice(uid, t, dur, voice.seed)
            out[n] += v
        }
        voice.t += BLOCK * dt
        return voice.t < dur
    }

    private fun voiceDuration(kind: Int): Float = when (kind) {
        Sound.FLAP.ordinal -> 0.18f
        Sound.WHOOSH.ordinal -> 0.4f
        Sound.BOOST.ordinal -> 0.55f
        Sound.DAMAGE.ordinal -> 0.5f
        Sound.COLLECT.ordinal -> 0.45f
        Sound.RING_CHAIN.ordinal -> 0.5f
        Sound.WARNING.ordinal -> 0.45f
        Sound.UI_CLICK.ordinal -> 0.09f
        Sound.BOSS_ROAR.ordinal -> 1.2f
        Sound.DEFENSIVE.ordinal -> 0.6f
        Sound.OFFENSIVE.ordinal -> 0.5f
        Sound.SURGE.ordinal -> 0.9f
        Sound.LAND.ordinal -> 0.35f
        Sound.TAKEOFF.ordinal -> 0.4f
        Sound.GAME_OVER.ordinal -> 1.6f
        else -> 0.3f
    }

    private fun sampleVoice(kind: Int, t: Float, dur: Float, seed: Float): Float {
        val k = (t / dur).coerceIn(0f, 1f)
        val env = when {
            k < 0.08f -> k / 0.08f
            else -> (1f - (k - 0.08f) / 0.92f).coerceAtLeast(0f)
        }

        return when (kind) {
            Sound.FLAP.ordinal -> {
                // soft feathery wingbeat: filtered noise rising then damped
                val n = noise.next() * (0.6f + seed * 0.2f)
                val low = sin(2f * PI.toFloat() * 130f * t) * 0.35f
                (n * 0.5f + low) * env * birdLevel * 0.5f
            }
            Sound.WHOOSH.ordinal -> {
                val n = noise.next()
                val cutoff = 0.25f + (1f - k) * 0.5f
                n * cutoff * env * 0.6f * birdLevel
            }
            Sound.BOOST.ordinal -> {
                val freq = 220f + k * 620f
                val s = sin(2f * PI.toFloat() * freq * t)
                val n = noise.next() * 0.25f
                (s * 0.4f + n) * env * 0.4f * birdLevel
            }
            Sound.DAMAGE.ordinal -> {
                val thud = sin(2f * PI.toFloat() * (120f - k * 60f) * t)
                val n = noise.next()
                (thud * 0.6f + n * 0.6f) * env * 0.55f * predatorLevel
            }
            Sound.COLLECT.ordinal -> {
                val freq = 880f + k * 520f
                val s = sin(2f * PI.toFloat() * freq * t) * 0.5f +
                    0.3f * sin(2f * PI.toFloat() * freq * 2f * t)
                s * env * 0.4f * birdLevel
            }
            Sound.RING_CHAIN.ordinal -> {
                val freq = 660f + ((t * 6f) % 1f) * 440f
                sin(2f * PI.toFloat() * freq * t) * env * 0.35f * birdLevel
            }
            Sound.WARNING.ordinal -> {
                val pulse = if ((t * 8f).toInt() % 2 == 0) 1f else 0.2f
                sin(2f * PI.toFloat() * 1240f * t) * pulse * env * 0.3f * predatorLevel
            }
            Sound.UI_CLICK.ordinal -> {
                sin(2f * PI.toFloat() * 1500f * t) * env * 0.25f * uiLevel
            }
            Sound.BOSS_ROAR.ordinal -> {
                val growl = sin(2f * PI.toFloat() * (90f - k * 40f) * t) +
                    0.5f * sin(2f * PI.toFloat() * 135f * t + seed)
                val n = noise.next() * 0.4f
                (growl * 0.5f + n) * env * 0.5f * predatorLevel
            }
            Sound.DEFENSIVE.ordinal -> {
                val freq = 300f + k * 300f
                sin(2f * PI.toFloat() * freq * t) * env * 0.32f * birdLevel
            }
            Sound.OFFENSIVE.ordinal -> {
                val freq = 900f - k * 500f
                sin(2f * PI.toFloat() * freq * t) * env * 0.3f * birdLevel
            }
            Sound.SURGE.ordinal -> {
                val freq = 160f + k * 900f
                val s = sin(2f * PI.toFloat() * freq * t)
                (s + noise.next() * 0.2f) * env * 0.42f * birdLevel
            }
            Sound.LAND.ordinal -> {
                noise.next() * env * 0.4f * environmentLevel
            }
            Sound.TAKEOFF.ordinal -> {
                val freq = 180f + k * 380f
                (sin(2f * PI.toFloat() * freq * t) + noise.next() * 0.3f) * env * 0.35f
            }
            Sound.GAME_OVER.ordinal -> {
                val freq = 420f - k * 300f
                val s = sin(2f * PI.toFloat() * freq * t) * 0.6f +
                    sin(2f * PI.toFloat() * freq * 1.5f * t) * 0.3f
                s * env * 0.4f * musicLevel
            }
            else -> 0f
        }
    }

    private fun moodScale(mood: String): FloatArray = when (mood) {
        "icy" -> floatArrayOf(196f, 233f, 262f, 311f, 349f)
        "canyon" -> floatArrayOf(174f, 207f, 233f, 262f, 311f)
        "tropical" -> floatArrayOf(220f, 262f, 294f, 330f, 392f)
        "warm" -> floatArrayOf(185f, 220f, 247f, 277f, 330f)
        "intense" -> floatArrayOf(146f, 174f, 196f, 233f, 262f)
        "ethereal" -> floatArrayOf(233f, 277f, 311f, 370f, 415f)
        else -> floatArrayOf(196f, 247f, 294f, 330f, 392f)
    }

    fun dangerFromPredators(count: Int): Float = min(1f, count * 0.3f)

    fun mixLevel(): Float = max(0f, min(1f, master * (1f - dangerLevel * 0.1f)))

    fun sanitize(): Float = sqrt(abs(master))
}
