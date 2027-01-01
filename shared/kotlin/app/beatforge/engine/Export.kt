package app.beatforge.engine

import app.beatforge.song.BAR
import app.beatforge.song.BEAT
import app.beatforge.song.Song
import java.io.OutputStream

/** Messergebnis: Lautheit (LUFS, nach ITU-R BS.1770) und wahre Spitze (dBTP). */
class Loudness(val lufs: Double, val truePeak: Double)

/** Rechnet den Song in voller Qualität (doppelte Abtastrate) in eine WAV-Datei. */
object Export {
    /** Ziel: gewünschte Lautheit und wie weit der Limiter dafür höchstens eingreifen darf. */
    enum class Target(val label: String, val info: String, val lufs: Double, val maxLimitDb: Double) {
        STREAM("Streaming", "Spotify und Co.: −14 LUFS, die Dynamik bleibt erhalten", -14.0, 3.0),
        LOUD("Laut für DJ-Sets", "so laut wie ohne Pumpen möglich, etwa −11 bis −9 LUFS", -9.0, 6.0),
        RAW("Roh zum Weitermischen", "ohne Limiter, Spitze bei −3 dB", 0.0, 0.0)
    }
    const val MAX_TRUE_PEAK = -1.0
    /** Ausklang nach dem letzten Takt in Sekunden. */
    const val TAIL = 4

    class Range(val from: Int, val to: Int, val tail: Boolean)

    fun whole(s: Song) = Range(0, s.bars, true)
    fun frames(s: Song, r: Range, sr: Int): Long = Math.round((r.to - r.from) * sr * 240.0 / s.bpm) + (if (r.tail) TAIL.toLong() * sr else 0L)

    fun measure(src: Song, r: Range, audio: (String) -> Audio?, sr: Int = 44100, onProgress: (Float) -> Unit): Loudness {
        val m = LoudnessMeter(sr)
        pass(src, r, audio, sr, 1f, 16, null, false, false, 1.0, m, onProgress)
        return m.result()
    }

    /** @return gemessene Werte der fertigen Datei */
    fun write(src: Song, r: Range, audio: (String) -> Audio?, target: Target, bits: Int, out: OutputStream, sr: Int = 44100, hq: Boolean = true, onProgress: (Float) -> Unit): Loudness {
        fun db(x: Double) = Math.pow(10.0, x / 20.0)
        // 1) schnelle Messung ohne Limiter
        val m0 = LoudnessMeter(sr)
        pass(src, r, audio, sr, 1f, bits, null, false, false, 1.0, m0) { onProgress(it * 0.12f) }
        val raw = m0.result()
        if (target == Target.RAW) {
            val g = -3.0 - raw.truePeak
            writeHeader(out, frames(src, r, sr), sr, bits)
            pass(src, r, audio, sr, db(g).toFloat(), bits, out, hq, false, 1.0, null) { onProgress(0.12f + it * 0.88f) }
            out.flush()
            return Loudness(raw.lufs + g, raw.truePeak + g)
        }
        // 2) Pegel vor dem Limiter bestimmen: so viel wie nötig, höchstens maxLimitDb Absenkung an der lautesten Stelle
        val ceil = 20 * Math.log10(Engine.CEIL)
        val maxPre = ceil - raw.truePeak + target.maxLimitDb
        var pre = Math.min(maxPre, target.lufs - raw.lufs + (ceil - MAX_TRUE_PEAK))
        val mq = LoudnessMeter(sr)
        pass(src, r, audio, sr, 1f, bits, null, false, true, db(pre), mq) { onProgress(0.12f + it * 0.12f) }
        val q = mq.result()
        val reached = q.lufs + Math.min(0.0, MAX_TRUE_PEAK - q.truePeak)
        pre = Math.min(maxPre, pre + (target.lufs - reached) * (if (reached < target.lufs) 1.25 else 1.0))
        // 3) in voller Qualität messen, 4) als Ganzes unter -1 dBTP einpegeln und schreiben
        val m1 = LoudnessMeter(sr)
        pass(src, r, audio, sr, 1f, bits, null, hq, true, db(pre), m1) { onProgress(0.24f + it * 0.38f) }
        val m = m1.result()
        val g = Math.min(target.lufs - m.lufs, MAX_TRUE_PEAK - m.truePeak)
        writeHeader(out, frames(src, r, sr), sr, bits)
        pass(src, r, audio, sr, db(g).toFloat(), bits, out, hq, true, db(pre), null) { onProgress(0.62f + it * 0.38f) }
        out.flush()
        return Loudness(m.lufs + g, m.truePeak + g)
    }

    /** Eine einzelne Spur mit ihren Effekten, ohne Summen-Bearbeitung (zum Weitermischen in einem anderen Programm). */
    fun stem(src: Song, trackId: Int, r: Range, audio: (String) -> Audio?, bits: Int, out: OutputStream, sr: Int = 44100, hq: Boolean = true, onProgress: (Float) -> Unit) {
        val s = src.copy()
        for (t in s.tracks) { t.strip.solo = t.id == trackId; if (t.id == trackId) t.strip.mute = false }
        s.masterComp = 0f
        writeHeader(out, frames(s, r, sr), sr, bits)
        pass(s, r, audio, sr, 0.7f, bits, out, hq, false, 1.0, null, onProgress)
        out.flush()
    }

    private fun pass(
        src: Song, r: Range, audio: (String) -> Audio?, sr: Int, gain: Float, bits: Int, out: OutputStream?, hq: Boolean,
        limiter: Boolean, pre: Double, meter: LoudnessMeter?, onProgress: (Float) -> Unit
    ) {
        val os = if (hq) 2 else 1
        val s = src.copy().also { it.loopOn = false; it.metronome = false }
        val eng = Engine(sr * os)
        eng.limiterOn = limiter; eng.outGain = pre; eng.stopAtEnd = true
        eng.publish(s, -1, audio)
        val tps = s.bpm * BEAT / 60.0 / (sr * os)
        val total = frames(s, r, sr)
        val block = 1024
        val dec = if (hq) Decimator(os) else null
        val big = if (hq) FloatArray(block * os * 2) else FloatArray(0)
        val buf = FloatArray(block * 2)
        val dither = java.util.Random(1)
        fun renderBlock(n: Int) { if (dec == null) eng.render(buf, n) else { eng.render(big, n * os); dec.process(big, buf, n) } }
        if (!r.tail) {
            // Loop: vier Takte Vorlauf, damit Hall und Echo nahtlos in den Anfang reichen
            s.loopFrom = r.from; s.loopTo = r.to; s.loopOn = true
            val len = (r.to - r.from) * BAR.toDouble(); val lead = Math.min(4.0 * BAR, len)
            eng.start(r.to * BAR - lead, 0)
            var p = Math.round(lead / tps / os)
            while (p > 0) { val n = Math.min(block.toLong(), p).toInt(); renderBlock(n); p -= n }
        } else eng.start(r.from * BAR.toDouble(), 0)
        // der Limiter verzögert um 3 ms: am Anfang überspringen, damit die Datei genau auf der Eins beginnt
        if (r.tail) { val skip = (if (limiter) (sr * 0.003).toInt() else 0) + (if (hq) 47 / os else 0); if (skip > 0) renderBlock(skip) }
        val bytesPer = bits / 8
        val bytes = ByteArray(block * 2 * bytesPer)
        var done = 0L
        val fadeStart = if (r.tail) total - sr else Long.MAX_VALUE
        while (done < total) {
            val n = Math.min(block.toLong(), total - done).toInt()
            renderBlock(n)
            if (done + n > fadeStart) for (i in 0 until n * 2) { val fr = done + i / 2; if (fr >= fadeStart) buf[i] *= (total - fr).toFloat() / sr }
            meter?.add(buf, n)
            if (out != null) {
                var bi = 0
                for (i in 0 until n * 2) {
                    val c = (buf[i] * gain).coerceIn(-1f, 1f)
                    if (bits == 24) {
                        val v = (c * 8388607f).toInt()
                        bytes[bi++] = v.toByte(); bytes[bi++] = (v shr 8).toByte(); bytes[bi++] = (v shr 16).toByte()
                    } else {
                        val d = (dither.nextFloat() + dither.nextFloat() - 1f) / 32768f
                        val v = Math.round((c + d).coerceIn(-1f, 1f) * 32767f)
                        bytes[bi++] = v.toByte(); bytes[bi++] = (v shr 8).toByte()
                    }
                }
                out.write(bytes, 0, bi)
            }
            done += n
            onProgress(done.toFloat() / total)
        }
    }

    /** Tiefpass + Herunterteilen von der internen auf die Ausgabe-Abtastrate. */
    private class Decimator(private val os: Int) {
        private val taps = 95
        private val h = DoubleArray(taps)
        private val hl = DoubleArray(taps)
        private val hr = DoubleArray(taps)
        private var w = 0

        init {
            val fc = 0.45 / os                       // Grenzfrequenz knapp unter der neuen halben Abtastrate
            val m = (taps - 1) / 2.0
            var sum = 0.0
            for (i in 0 until taps) {
                val x = i - m
                val sinc = if (x == 0.0) 2 * fc else Math.sin(2 * Math.PI * fc * x) / (Math.PI * x)
                val win = 0.42 - 0.5 * Math.cos(2 * Math.PI * i / (taps - 1)) + 0.08 * Math.cos(4 * Math.PI * i / (taps - 1))
                h[i] = sinc * win; sum += h[i]
            }
            for (i in 0 until taps) h[i] /= sum
        }

        fun process(src: FloatArray, dst: FloatArray, outFrames: Int) {
            for (f in 0 until outFrames) {
                for (k in 0 until os) {
                    val i = (f * os + k) * 2
                    hl[w] = src[i].toDouble(); hr[w] = src[i + 1].toDouble()
                    if (++w >= taps) w = 0
                }
                var l = 0.0
                var r = 0.0
                var j = w
                for (t in 0 until taps) {
                    l += h[t] * hl[j]; r += h[t] * hr[j]
                    if (++j >= taps) j = 0
                }
                dst[f * 2] = l.toFloat(); dst[f * 2 + 1] = r.toFloat()
            }
        }
    }

    private fun writeHeader(out: OutputStream, frames: Long, sr: Int, bits: Int) {
        val bytesPer = bits / 8
        val dataSize = (frames * 2 * bytesPer).toInt()
        val h = ByteArray(44)
        fun str(o: Int, s: String) { for (i in s.indices) h[o + i] = s[i].code.toByte() }
        fun i32(o: Int, v: Int) { h[o] = v.toByte(); h[o + 1] = (v shr 8).toByte(); h[o + 2] = (v shr 16).toByte(); h[o + 3] = (v shr 24).toByte() }
        fun i16(o: Int, v: Int) { h[o] = v.toByte(); h[o + 1] = (v shr 8).toByte() }
        str(0, "RIFF"); i32(4, 36 + dataSize); str(8, "WAVE")
        str(12, "fmt "); i32(16, 16); i16(20, 1); i16(22, 2)
        i32(24, sr); i32(28, sr * 2 * bytesPer); i16(32, 2 * bytesPer); i16(34, bits)
        str(36, "data"); i32(40, dataSize)
        out.write(h)
    }
}

/**
 * Lautheitsmessung nach ITU-R BS.1770: K-Bewertung, 400-ms-Blöcke mit 75 % Überlappung,
 * absolute (-70 LUFS) und relative (-10 LU) Schwelle. Dazu die wahre Spitze (4-fach interpoliert).
 */
class LoudnessMeter(private val sr: Int) {
    private val c1 = DoubleArray(5)
    private val c2 = DoubleArray(5)
    private val z = DoubleArray(8)
    private val hop = sr / 10
    private var hopCount = 0
    private var hopSum = 0.0
    private val hops = ArrayList<Double>()
    private val taps = 12
    private val coef = Array(3) { DoubleArray(taps) }
    private val hl = DoubleArray(taps)
    private val hr = DoubleArray(taps)
    private var hi = 0
    private var peak = 0.0

    init {
        // Stufe 1: Höhenanhebung (Kopf-Modell), Stufe 2: Hochpass
        var k = Math.tan(Math.PI * 1681.974450955533 / sr)
        var q = 0.7071752369554196
        val vh = Math.pow(10.0, 3.999843853973347 / 20.0)
        val vb = Math.pow(vh, 0.4996667741545416)
        var a0 = 1.0 + k / q + k * k
        c1[0] = (vh + vb * k / q + k * k) / a0; c1[1] = 2.0 * (k * k - vh) / a0; c1[2] = (vh - vb * k / q + k * k) / a0
        c1[3] = 2.0 * (k * k - 1.0) / a0; c1[4] = (1.0 - k / q + k * k) / a0
        k = Math.tan(Math.PI * 38.13547087602444 / sr)
        q = 0.5003270373238773
        a0 = 1.0 + k / q + k * k
        c2[0] = 1.0; c2[1] = -2.0; c2[2] = 1.0
        c2[3] = 2.0 * (k * k - 1.0) / a0; c2[4] = (1.0 - k / q + k * k) / a0
        for (ph in 0 until 3) {
            val pos = 5.0 + (ph + 1) * 0.25
            for (i in 0 until taps) {
                val x = pos - i
                val sinc = if (Math.abs(x) < 1e-9) 1.0 else Math.sin(Math.PI * x) / (Math.PI * x)
                coef[ph][i] = sinc * (0.5 + 0.5 * Math.cos(Math.PI * x / 6.5))
            }
        }
    }

    private fun biquad(c: DoubleArray, s: Int, x: Double): Double {
        val y = c[0] * x + z[s]
        z[s] = c[1] * x - c[3] * y + z[s + 1]
        z[s + 1] = c[2] * x - c[4] * y
        return y
    }

    fun add(buf: FloatArray, frames: Int) {
        for (f in 0 until frames) {
            val l = buf[f * 2].toDouble()
            val r = buf[f * 2 + 1].toDouble()
            val kl = biquad(c2, 2, biquad(c1, 0, l))
            val kr = biquad(c2, 6, biquad(c1, 4, r))
            hopSum += kl * kl + kr * kr
            if (++hopCount >= hop) { hops.add(hopSum / hop); hopSum = 0.0; hopCount = 0 }
            // wahre Spitze: auch die Werte zwischen den Abtastpunkten schätzen
            hl[hi] = l; hr[hi] = r
            hi = (hi + 1) % taps
            var a = Math.max(Math.abs(l), Math.abs(r))
            for (ph in 0 until 3) {
                var sl = 0.0
                var sR = 0.0
                var j = hi
                val cf = coef[ph]
                for (t in 0 until taps) { sl += cf[t] * hl[j]; sR += cf[t] * hr[j]; if (++j >= taps) j = 0 }
                a = Math.max(a, Math.max(Math.abs(sl), Math.abs(sR)))
            }
            if (a > peak) peak = a
        }
    }

    fun result(): Loudness {
        val blocks = ArrayList<Double>()
        for (i in 3 until hops.size) blocks.add((hops[i] + hops[i - 1] + hops[i - 2] + hops[i - 3]) / 4.0)
        fun lufs(e: Double) = -0.691 + 10.0 * Math.log10(Math.max(e, 1e-12))
        val abs = blocks.filter { lufs(it) > -70.0 }
        var integrated = -70.0
        if (abs.isNotEmpty()) {
            val rel = lufs(abs.average()) - 10.0
            val gated = abs.filter { lufs(it) > rel }
            if (gated.isNotEmpty()) integrated = lufs(gated.average())
        }
        return Loudness(integrated, 20.0 * Math.log10(Math.max(peak, 1e-9)))
    }
}
