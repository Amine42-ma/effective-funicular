package com.blockworld.game

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** How one kind of surface sounds: a low thump, filtered noise, an optional ringing tone and tiny grains. */
private class SfxMat(
    val body: Float, val bodyGain: Float,
    val bright: Float, val band: Boolean, val nDecay: Float, val nGain: Float,
    val ring: Float, val ringGain: Float, val ringDecay: Float,
    val grains: Int, val grainBright: Float
)

private val SFX_MATS = arrayOf(
    SfxMat(150f, 0.60f, 0.30f, false, 12f, 0.90f, 0f, 0f, 0f, 3, 0.55f),        // 0 stone
    SfxMat(95f, 0.80f, 0.14f, false, 10f, 0.80f, 0f, 0f, 0f, 0, 0.30f),         // 1 dirt
    SfxMat(110f, 0.25f, 0.22f, true, 7f, 0.90f, 0f, 0f, 0f, 2, 0.40f),          // 2 grass
    SfxMat(190f, 0.90f, 0.22f, false, 16f, 0.35f, 430f, 0.35f, 22f, 0, 0.30f),  // 3 wood
    SfxMat(80f, 0.20f, 0.45f, true, 6f, 0.90f, 0f, 0f, 0f, 4, 0.60f),           // 4 sand
    SfxMat(100f, 0.30f, 0.40f, false, 9f, 0.60f, 0f, 0f, 0f, 12, 0.60f),        // 5 gravel
    SfxMat(0f, 0f, 0.65f, false, 10f, 0.25f, 2600f, 0.55f, 8f, 8, 0.80f),       // 6 glass / ice
    SfxMat(0f, 0f, 0.50f, true, 6f, 0.90f, 0f, 0f, 0f, 6, 0.50f),               // 7 leaves
    SfxMat(70f, 0.30f, 0.16f, false, 9f, 0.80f, 0f, 0f, 0f, 8, 0.30f),          // 8 snow
    SfxMat(160f, 0.50f, 0.30f, false, 12f, 0.50f, 980f, 0.45f, 10f, 1, 0.60f),  // 9 ore / metal
    SfxMat(85f, 0.50f, 0.10f, false, 13f, 0.50f, 0f, 0f, 0f, 0, 0.20f),         // 10 cloth
    SfxMat(150f, 0.60f, 0.30f, false, 12f, 0.90f, 0f, 0f, 0f, 3, 0.55f)         // 11 water (made separately)
)

/**
 * Generated sound effects (no audio files). Block sounds depend on the material, there are footsteps,
 * landings, splashes and a little ambience (birds, crickets, wind, cave drips). Sounds are made the
 * first time they are needed, on a background thread, and kept for later.
 */
class Sfx {
    @Volatile var enabled = true
    private val rate = 44100
    private val rnd = java.util.Random(11)
    private val cache = ConcurrentHashMap<Int, ShortArray>()
    private val busy = AtomicInteger(0)
    private val pool = Executors.newFixedThreadPool(2) { r ->
        val t = Thread(r)
        t.isDaemon = true
        t
    }
    private val releaser = Executors.newSingleThreadScheduledExecutor { r ->
        val t = Thread(r)
        t.isDaemon = true
        t
    }

    companion object {
        const val M_STONE = 0
        const val M_DIRT = 1
        const val M_GRASS = 2
        const val M_WOOD = 3
        const val M_SAND = 4
        const val M_GRAVEL = 5
        const val M_GLASS = 6
        const val M_LEAVES = 7
        const val M_SNOW = 8
        const val M_METAL = 9
        const val M_CLOTH = 10
        const val M_WATER = 11

        const val AMB_BIRD = 0
        const val AMB_CRICKET = 1
        const val AMB_WIND = 2
        const val AMB_DRIP = 3

        private const val VARIANTS = 3
        private const val MODE_BREAK = 0
        private const val MODE_PLACE = 1
        private const val MODE_STEP = 2
        private const val MODE_LAND = 3
    }

    // ---------- public sounds ----------

    fun playBreak(block: Int = -1) {
        playMat(materialOf(block), MODE_BREAK, 0.85f)
    }

    fun playPlace(block: Int = -1) {
        playMat(materialOf(block), MODE_PLACE, 0.7f)
    }

    /** A footstep on the block under the feet. */
    fun playStep(block: Int) {
        playMat(materialOf(block), MODE_STEP, 0.45f)
    }

    /** Landing after a jump or fall; power 0..1. */
    fun playLand(block: Int, power: Float) {
        playMat(materialOf(block), MODE_LAND, 0.3f + 0.6f * power)
    }

    /** Falling into water; power 0..1. */
    fun playSplash(power: Float) {
        playMat(M_WATER, MODE_LAND, 0.35f + 0.6f * power)
    }

    /** One swimming stroke. */
    fun playSwim() {
        playMat(M_WATER, MODE_STEP, 0.45f)
    }

    fun playHurt() {
        playFixed(3000, 0.9f) { makeHurt() }
    }

    fun playHit() {
        playFixed(3001, 0.7f) { makeHit() }
    }

    fun playEat() {
        playFixed(3002, 0.6f) { makeChime() }
    }

    fun playDeath() {
        playFixed(3003, 0.9f) { makeDeath() }
    }

    /** Quiet sounds of the world (AMB_*); vol is 0..1. */
    fun playAmbient(kind: Int, vol: Float) {
        if (!enabled || vol <= 0.03f) return
        val key = 2000 + kind * VARIANTS + rnd.nextInt(VARIANTS)
        val pitch = 0.94f + rnd.nextFloat() * 0.12f
        play(vol, pitch) {
            cached(key) { makeAmbient(kind, key.toLong()) }
        }
    }

    /** Creatures have no voices any more (their models were removed). Kept so old code still compiles. */
    @Suppress("UNUSED_PARAMETER")
    fun playVoice(voice: Int, vol: Float) {
    }

    /** The whoosh of a weapon swing; kind 0..4 changes the pitch. */
    fun playSwing(kind: Int) {
        playFixed(3010 + kind, 0.42f) { makeSwing(kind) }
    }

    /** A critical hit: a bright ping. */
    fun playCrit() {
        playFixed(3020, 0.85f) { makeCrit() }
    }

    // ---------- materials ----------

    private fun materialOf(b: Int): Int = when (b) {
        Blk.STONE, Blk.COBBLE, Blk.BRICKS, Blk.BEDROCK, Blk.SANDSTONE, Blk.BASALT, Blk.OBSIDIAN,
        Blk.MOSSCOBBLE, Blk.STONEBRICKS, Blk.FOSSIL, Blk.MARBLE, Blk.SANDBRICK, Blk.COAL, Blk.REDSTONE,
        Blk.TERRA_RED, Blk.TERRA_ORANGE, Blk.TERRA_YELLOW, Blk.TERRA_WHITE, Blk.TERRA_BROWN, Blk.AMBER -> M_STONE
        Blk.IRON, Blk.GOLD, Blk.DIAMOND, Blk.EMERALD, Blk.GLOW -> M_METAL
        Blk.DIRT, Blk.CLAY, Blk.MUD -> M_DIRT
        Blk.GRASS, Blk.TALLGRASS, Blk.ROSE, Blk.DAISY, Blk.FERN, Blk.DRYGRASS, Blk.MUSHROOM -> M_GRASS
        Blk.WOOD, Blk.PLANKS, Blk.DARKPLANKS, Blk.JUNGLELOG, Blk.CACTUS -> M_WOOD
        Blk.LEAVES, Blk.SPRUCE, Blk.JUNGLELEAVES -> M_LEAVES
        Blk.SAND, Blk.REDSAND -> M_SAND
        Blk.GRAVEL -> M_GRAVEL
        Blk.GLASS, Blk.ICE -> M_GLASS
        Blk.SNOW, Blk.SNOWGRASS -> M_SNOW
        Blk.WOOL_WHITE, Blk.WOOL_RED, Blk.WOOL_BLUE, Blk.WOOL_YELLOW, Blk.WOOL_GREEN, Blk.WOOL_BLACK -> M_CLOTH
        Blk.WATER, Blk.LAVA -> M_WATER
        else -> M_STONE
    }

    private fun playMat(m: Int, mode: Int, vol: Float) {
        if (!enabled || vol <= 0.03f) return
        val key = (m * 4 + mode) * VARIANTS + rnd.nextInt(VARIANTS)
        val pitch = 0.92f + rnd.nextFloat() * 0.16f
        play(vol, pitch) {
            cached(key) {
                if (m == M_WATER) makeSplash(mode, key.toLong()) else makeMat(SFX_MATS[m], mode, key.toLong())
            }
        }
    }

    private fun playFixed(key: Int, vol: Float, make: () -> ShortArray) {
        if (!enabled || vol <= 0.03f) return
        val pitch = 0.96f + rnd.nextFloat() * 0.08f
        play(vol, pitch) {
            cached(key, make)
        }
    }

    private fun cached(key: Int, make: () -> ShortArray): ShortArray {
        val c = cache[key]
        if (c != null) return c
        val n = make()
        cache[key] = n
        return n
    }

    // ---------- synthesis ----------

    private fun newBuf(sec: Float): FloatArray = FloatArray(Math.max(1, (rate * sec).toInt()))

    /** Low-passed (or band-passed) noise with an exponential decay, added into out from time start. */
    private fun addNoise(
        out: FloatArray, start: Float, len: Float, bright: Float, band: Boolean,
        decay: Float, gain: Float, r: java.util.Random
    ) {
        val s0 = (start * rate).toInt()
        val n = Math.min((len * rate).toInt(), out.size - s0)
        if (n <= 0) return
        val comp = 0.5f / Math.sqrt(bright.toDouble()).toFloat()
        val inv = 1f / n
        var lo = 0f
        var lo2 = 0f
        for (i in 0 until n) {
            val t = i * inv
            val att = if (i < 40) i / 40f else 1f
            val env = Math.exp((-decay * t).toDouble()).toFloat() * att
            val w = r.nextFloat() * 2f - 1f
            lo += (w - lo) * bright
            lo2 += (lo - lo2) * bright
            val v = if (band) (lo - lo2) * 3f else lo2
            out[s0 + i] += v * env * gain * comp
        }
    }

    /** A sine tone gliding from f0 to f1 with an exponential decay (harm adds the second harmonic). */
    private fun addTone(
        out: FloatArray, start: Float, len: Float, f0: Float, f1: Float,
        decay: Float, gain: Float, harm: Float
    ) {
        val s0 = (start * rate).toInt()
        val n = Math.min((len * rate).toInt(), out.size - s0)
        if (n <= 0) return
        val inv = 1f / n
        var ph = 0.0
        for (i in 0 until n) {
            val t = i * inv
            val f = f0 + (f1 - f0) * t
            ph += 6.283185307179586 * f / rate
            val att = if (i < 30) i / 30f else 1f
            val env = Math.exp((-decay * t).toDouble()).toFloat() * att
            val s = Math.sin(ph).toFloat() + harm * Math.sin(2.0 * ph).toFloat()
            out[s0 + i] += s * env * gain
        }
    }

    /** Slowly rising and falling noise (wind). Fills the whole buffer. */
    private fun addSwell(out: FloatArray, bright: Float, gain: Float, r: java.util.Random) {
        val n = out.size
        val comp = 0.5f / Math.sqrt(bright.toDouble()).toFloat()
        var lo = 0f
        var lo2 = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val s = Math.sin(Math.PI * t).toFloat()
            val env = s * s
            val w = r.nextFloat() * 2f - 1f
            lo += (w - lo) * bright
            lo2 += (lo - lo2) * bright
            out[i] += lo2 * env * gain * comp
        }
    }

    /** Scales the mix so its loudest point is peak (0..1) and fades the last few samples out. */
    private fun finish(b: FloatArray, peak: Float): ShortArray {
        var mx = 0.0001f
        for (v in b) {
            val a = Math.abs(v)
            if (a > mx) mx = a
        }
        val k = peak * 30000f / mx
        val out = ShortArray(b.size)
        val fade = Math.min(200, b.size / 4)
        for (i in b.indices) {
            var v = b[i] * k
            if (fade > 0 && i >= b.size - fade) v *= (b.size - 1 - i).toFloat() / fade
            out[i] = v.toInt().coerceIn(-32000, 32000).toShort()
        }
        return out
    }

    private fun makeMat(m: SfxMat, mode: Int, seed: Long): ShortArray {
        val r = java.util.Random(seed)
        val len = when (mode) {
            MODE_BREAK -> 0.26f
            MODE_PLACE -> 0.15f
            MODE_STEP -> 0.12f
            else -> 0.22f
        }
        val g = when (mode) {
            MODE_BREAK -> 1f
            MODE_PLACE -> 0.7f
            MODE_STEP -> 0.4f
            else -> 0.85f
        }
        val tail = if (m.ringGain > 0f) len * 2.6f else len
        val out = newBuf(tail + 0.03f)
        val v = 0.88f + r.nextFloat() * 0.24f
        if (m.bodyGain > 0f) {
            addTone(out, 0f, len, m.body * v * 1.15f, m.body * v * 0.6f, 16f, m.bodyGain * g, 0.3f)
        }
        val nd = if (mode == MODE_STEP) m.nDecay * 1.3f else m.nDecay
        addNoise(out, 0f, len, Math.min(0.95f, m.bright * v), m.band, nd, m.nGain * g, r)
        if (m.ringGain > 0f && mode != MODE_STEP) {
            addTone(out, 0f, tail, m.ring * v, m.ring * v, m.ringDecay, m.ringGain * g, 0f)
            addTone(out, 0.004f, tail, m.ring * v * 1.51f, m.ring * v * 1.51f, m.ringDecay * 1.3f, m.ringGain * g * 0.6f, 0f)
        }
        val ng = when (mode) {
            MODE_BREAK -> m.grains
            MODE_STEP -> m.grains / 3
            else -> m.grains / 2
        }
        for (k in 0 until ng) {
            val st = r.nextFloat() * len * 0.9f
            addNoise(out, st, 0.014f, m.grainBright, false, 4f, 0.5f * g, r)
        }
        return finish(out, 0.9f)
    }

    private fun makeSplash(mode: Int, seed: Long): ShortArray {
        val r = java.util.Random(seed)
        val big = mode == MODE_LAND || mode == MODE_BREAK
        val len = if (big) 0.5f else 0.28f
        val out = newBuf(len + 0.08f)
        addNoise(out, 0f, len, 0.32f, true, if (big) 5f else 8f, 0.9f, r)
        addNoise(out, 0f, len, 0.12f, false, 6f, 0.5f, r)
        val bubbles = if (big) 4 else 2
        for (k in 0 until bubbles) {
            val st = 0.02f + r.nextFloat() * len * 0.6f
            val f0 = 350f + r.nextFloat() * 300f
            addTone(out, st, 0.07f, f0, f0 * 2.2f, 7f, 0.35f, 0f)
        }
        return finish(out, 0.9f)
    }

    private fun makeHurt(): ShortArray {
        val r = java.util.Random(3)
        val out = newBuf(0.34f)
        addTone(out, 0f, 0.3f, 300f, 120f, 5f, 0.9f, 0.7f)
        addTone(out, 0f, 0.3f, 150f, 70f, 6f, 0.6f, 0.3f)
        addNoise(out, 0f, 0.12f, 0.35f, false, 8f, 0.5f, r)
        return finish(out, 0.95f)
    }

    private fun makeHit(): ShortArray {
        val r = java.util.Random(5)
        val out = newBuf(0.16f)
        addNoise(out, 0f, 0.1f, 0.5f, true, 6f, 0.6f, r)
        addTone(out, 0f, 0.14f, 220f, 80f, 12f, 0.9f, 0.2f)
        return finish(out, 0.9f)
    }

    private fun makeChime(): ShortArray {
        val out = newBuf(0.45f)
        addTone(out, 0f, 0.22f, 660f, 660f, 5f, 0.8f, 0.2f)
        addTone(out, 0.11f, 0.3f, 880f, 880f, 5f, 0.7f, 0.2f)
        return finish(out, 0.7f)
    }

    private fun makeDeath(): ShortArray {
        val r = java.util.Random(9)
        val out = newBuf(0.9f)
        addTone(out, 0f, 0.85f, 420f, 90f, 3.5f, 0.9f, 0.6f)
        addTone(out, 0f, 0.85f, 210f, 45f, 3.5f, 0.6f, 0.3f)
        addNoise(out, 0f, 0.25f, 0.3f, false, 6f, 0.4f, r)
        return finish(out, 0.95f)
    }

    private fun makeAmbient(kind: Int, seed: Long): ShortArray {
        val r = java.util.Random(seed)
        return when (kind) {
            AMB_BIRD -> {
                val out = newBuf(0.9f)
                val chirps = 3 + r.nextInt(3)
                val base = 2600f + r.nextFloat() * 900f
                var st = 0.02f
                for (k in 0 until chirps) {
                    val f0 = base * (0.9f + r.nextFloat() * 0.25f)
                    addTone(out, st, 0.06f, f0, f0 * (1.3f + r.nextFloat() * 0.5f), 3f, 0.6f, 0f)
                    st += 0.07f + r.nextFloat() * 0.05f
                }
                finish(out, 0.5f)
            }
            AMB_CRICKET -> {
                val out = newBuf(1.0f)
                for (rep in 0 until 3) {
                    for (k in 0 until 5) {
                        addTone(out, rep * 0.3f + k * 0.045f, 0.03f, 4300f, 4300f, 3f, 0.5f, 0f)
                    }
                }
                finish(out, 0.4f)
            }
            AMB_WIND -> {
                val out = newBuf(3.0f)
                addSwell(out, 0.035f, 1f, r)
                addSwell(out, 0.09f, 0.4f, r)
                finish(out, 0.55f)
            }
            else -> {
                val out = newBuf(0.6f)
                addTone(out, 0f, 0.1f, 1900f, 1100f, 12f, 0.8f, 0f)
                addTone(out, 0.17f, 0.1f, 1700f, 1000f, 12f, 0.3f, 0f)
                addTone(out, 0.31f, 0.1f, 1500f, 900f, 12f, 0.12f, 0f)
                addNoise(out, 0f, 0.01f, 0.7f, false, 3f, 0.3f, r)
                finish(out, 0.5f)
            }
        }
    }

    private fun makeSwing(kind: Int): ShortArray {
        val r = java.util.Random(31L + kind)
        val out = newBuf(0.24f)
        val f0 = 520f + kind * 40f
        addNoise(out, 0f, 0.22f, 0.22f, true, 9f, 0.9f, r)
        addTone(out, 0f, 0.2f, f0 * 1.8f, f0 * 0.7f, 10f, 0.25f, 0.2f)
        return finish(out, 0.8f)
    }

    private fun makeCrit(): ShortArray {
        val r = java.util.Random(41L)
        val out = newBuf(0.3f)
        addTone(out, 0f, 0.26f, 880f, 1660f, 9f, 0.7f, 0.4f)
        addNoise(out, 0f, 0.08f, 0.5f, true, 12f, 0.5f, r)
        return finish(out, 0.9f)
    }

    // ---------- playback ----------

    /** Makes the sound on a worker thread (if needed) and plays it; pitch changes the speed a little. */
    private fun play(vol: Float, pitch: Float, gen: () -> ShortArray) {
        if (!enabled || vol <= 0.03f) return
        if (busy.get() >= 8) return
        busy.incrementAndGet()
        pool.execute {
            var track: AudioTrack? = null
            var ms = 0L
            try {
                val pcm = gen()
                @Suppress("DEPRECATION")
                val t = AudioTrack(
                    AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, pcm.size * 2, AudioTrack.MODE_STATIC
                )
                track = t
                t.write(pcm, 0, pcm.size)
                t.setVolume(if (vol > 1f) 1f else vol)
                try {
                    t.setPlaybackRate((rate * pitch).toInt())
                } catch (e: Throwable) {
                    // the pitch change is optional
                }
                t.play()
                ms = (pcm.size * 1000L / rate / pitch).toLong() + 150L
            } catch (e: Throwable) {
                // sound is optional
            }
            val tr = track
            if (tr == null) {
                busy.decrementAndGet()
            } else {
                releaser.schedule(Runnable {
                    try {
                        tr.release()
                    } catch (e: Throwable) {
                        // already gone
                    }
                    busy.decrementAndGet()
                }, ms, TimeUnit.MILLISECONDS)
            }
        }
    }
}
