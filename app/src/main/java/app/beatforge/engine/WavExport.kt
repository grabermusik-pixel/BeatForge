package app.beatforge.engine

import java.io.OutputStream

/** Rendert Loop oder ganzen Song offline in eine WAV-Datei. */
object WavExport {
    const val LOOP = 0
    const val SONG = 1

    /** Länge in Frames für die Anzeige/den Header. */
    fun frames(p: Project, mode: Int, loops: Int, sr: Int): Long {
        val barSamples = sr * 240.0 / p.bpm
        return if (mode == LOOP) Math.round(4 * loops * barSamples)
        else Math.round(p.totalBars() * barSamples) + 4L * sr
    }

    const val NORM_NONE = 0
    const val NORM_PEAK = 1
    const val NORM_SPOTIFY = 2
    /** Laut für DJ-Sets: der Limiter verdichtet den Titel auf etwa -10 LUFS. */
    const val NORM_LOUD = 3
    const val LOUD_LUFS = -10.0
    const val MAX_LIMIT_DB = 5.0
    /** Spotify: Ziel -14 LUFS, Spitzen höchstens -1 dBTP. */
    const val TARGET_LUFS = -14.0
    const val MAX_TRUE_PEAK = -1.0

    /** Messergebnis: Lautheit (LUFS, integriert nach ITU-R BS.1770) und wahre Spitze (dBTP). */
    class Loudness(val lufs: Double, val truePeak: Double)

    /** Um wie viel dB der Export den Titel als Ganzes anhebt oder absenkt. */
    fun gainDb(norm: Int, m: Loudness): Double = when (norm) {
        NORM_PEAK -> MAX_TRUE_PEAK - m.truePeak
        NORM_SPOTIFY -> Math.min(TARGET_LUFS - m.lufs, MAX_TRUE_PEAK - m.truePeak)   // nie über -1 dBTP
        else -> 0.0
    }

    /** Misst Lautheit und Spitze, ohne eine Datei zu schreiben. */
    fun analyze(
        src: Project, vocal: Engine.VocalClip?, mode: Int, loops: Int, hq: Boolean, limiter: Boolean,
        onProgress: (Float) -> Unit
    ): Loudness {
        val sr = 44100
        val meter = LoudnessMeter(sr)
        pass(src, vocal, mode, frames(src, mode, loops, sr), sr, 1f, 16, null, hq, limiter, meter, 1.0, onProgress)
        return meter.result()
    }

    /**
     * @param mode LOOP = aktuelles Pattern nahtlos (4 Takte × loops), SONG = Arrangement mit Ausklang
     * @param bits 16 oder 24
     * @param norm NORM_SPOTIFY / NORM_PEAK: erst messen, dann den ganzen Titel gleichmäßig anpassen
     * @param limiter false = verlustfrei (kein Limiter, nur gleichmäßige Pegelanpassung)
     * @return Lautheit und Spitze der fertigen Datei (null bei NORM_NONE)
     */
    fun export(
        src: Project, vocal: Engine.VocalClip?, mode: Int, loops: Int, bits: Int,
        norm: Int, out: OutputStream, hq: Boolean = true, limiter: Boolean = false, onProgress: (Float) -> Unit
    ): Loudness? {
        val sr = 44100
        val total = frames(src, mode, loops, sr)
        var gain = 1f
        var result: Loudness? = null
        // ohne Pegelanpassung muss der Limiter an bleiben, sonst könnte die Datei übersteuern
        val useLimiter = limiter || norm == NORM_NONE
        if (norm == NORM_LOUD) {
            // 1) schnelle Messung ohne Limiter: Lautheit und höchste Spitze des Titels
            val m0 = LoudnessMeter(sr)
            pass(src, vocal, mode, total, sr, 1f, bits, null, false, false, m0) { onProgress(it * 0.1f) }
            val raw = m0.result()
            // Der Limiter darf die lauteste Stelle um höchstens MAX_LIMIT_DB absenken – mehr würde hörbar pumpen
            val maxPre = -0.3 - raw.truePeak + MAX_LIMIT_DB
            var preDb = Math.min(maxPre, LOUD_LUFS - raw.lufs + 1.5).coerceIn(-12.0, 24.0)
            // 2) mit Limiter schnell nachmessen und einmal nachstellen
            val mq = LoudnessMeter(sr)
            pass(src, vocal, mode, total, sr, 1f, bits, null, false, true, mq, Math.pow(10.0, preDb / 20.0)) { onProgress(0.1f + it * 0.1f) }
            val q = mq.result()
            val f1 = q.lufs + Math.min(0.0, MAX_TRUE_PEAK - q.truePeak)
            if (f1 < LOUD_LUFS - 0.4) preDb = Math.min(maxPre, preDb + (LOUD_LUFS - f1) * 1.3)
            else if (f1 > LOUD_LUFS + 0.4) preDb -= f1 - LOUD_LUFS
            val pre = Math.pow(10.0, preDb.coerceIn(-12.0, 24.0) / 20.0)
            // 3) in voller Qualität messen, 4) als Ganzes so einpegeln, dass die Spitzen unter -1 dBTP bleiben
            val m1 = LoudnessMeter(sr)
            pass(src, vocal, mode, total, sr, 1f, bits, null, hq, true, m1, pre) { onProgress(0.2f + it * 0.4f) }
            val m = m1.result()
            val g = Math.min(LOUD_LUFS - m.lufs, MAX_TRUE_PEAK - m.truePeak)
            writeHeader(out, total, sr, bits)
            pass(src, vocal, mode, total, sr, Math.pow(10.0, g / 20.0).toFloat(), bits, out, hq, true, null, pre) { onProgress(0.6f + it * 0.4f) }
            out.flush()
            return Loudness(m.lufs + g, m.truePeak + g)
        }
        if (norm != NORM_NONE) {
            val meter = LoudnessMeter(sr)
            pass(src, vocal, mode, total, sr, 1f, bits, null, hq, useLimiter, meter) { onProgress(it * 0.5f) }
            val m = meter.result()
            val g = gainDb(norm, m)
            gain = Math.pow(10.0, g / 20.0).toFloat()
            result = Loudness(m.lufs + g, m.truePeak + g)
        }
        writeHeader(out, total, sr, bits)
        pass(src, vocal, mode, total, sr, gain, bits, out, hq, useLimiter, null) { onProgress(if (norm != NORM_NONE) 0.5f + it * 0.5f else it) }
        out.flush()
        return result
    }

    private fun pass(
        src: Project, vocal: Engine.VocalClip?, mode: Int, total: Long, sr: Int,
        gain: Float, bits: Int, out: OutputStream?, hq: Boolean, limiter: Boolean, meter: LoudnessMeter?, pre: Double = 1.0, onProgress: (Float) -> Unit
    ): Float {
        val p = Project.parse(src.serialize()) ?: return 0f
        p.metronome = false
        // Hohe Qualität: intern mit doppelter Abtastrate rechnen und sauber herunterfiltern (weniger Aliasing)
        val os = if (hq) 2 else 1
        val eng = Engine(sr * os)
        eng.project = p
        eng.limiterOn = limiter
        eng.outGain = pre
        eng.vocal = vocal
        eng.songMode = mode == SONG
        eng.startNow(0)
        val block = 1024
        val buf = FloatArray(block * 2)
        val big = FloatArray(block * 2 * os)
        val dec = if (os > 1) Decimator(os) else null
        val dither = java.util.Random(12345)
        fun renderBlock(n: Int) {
            if (dec == null) eng.render(buf, n) else { eng.render(big, n * os); dec.process(big, buf, n) }
        }
        if (mode == LOOP) {
            // Ein Vorlauf, damit Hall und Delay nahtlos in den Loop-Anfang reichen
            var pre = Math.round(4 * sr * 240.0 / p.bpm)
            while (pre > 0) { val n = Math.min(block.toLong(), pre).toInt(); renderBlock(n); pre -= n }
        }
        val bytesPer = bits / 8
        val bytes = ByteArray(block * 2 * bytesPer)
        var peak = 0f
        var done = 0L
        val fadeStart = if (mode == SONG) total - sr else Long.MAX_VALUE
        while (done < total) {
            val n = Math.min(block.toLong(), total - done).toInt()
            renderBlock(n)
            if (mode == SONG) {
                // Ausblenden des Ausklangs vor der Messung anwenden
                for (i in 0 until n * 2) { val fr = done + i / 2; if (fr >= fadeStart) buf[i] *= (total - fr).toFloat() / sr }
            }
            meter?.add(buf, n)
            var bi = 0
            for (i in 0 until n * 2) {
                val s = buf[i] * gain
                val a = Math.abs(s)
                if (a > peak) peak = a
                if (out != null) {
                    val c = s.coerceIn(-1f, 1f)
                    if (bits == 24) {
                        val v = (c * 8388607f).toInt()
                        bytes[bi++] = v.toByte(); bytes[bi++] = (v shr 8).toByte(); bytes[bi++] = (v shr 16).toByte()
                    } else {
                        // Dither: feines Rauschen statt Quantisierungs-Verzerrung in leisen Passagen
                        val d = (dither.nextFloat() + dither.nextFloat() - 1f) / 32768f
                        val v = Math.round((c + d).coerceIn(-1f, 1f) * 32767f)
                        bytes[bi++] = v.toByte(); bytes[bi++] = (v shr 8).toByte()
                    }
                }
            }
            out?.write(bytes, 0, bi)
            done += n
            onProgress(done.toFloat() / total)
        }
        return peak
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

    fun result(): WavExport.Loudness {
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
        return WavExport.Loudness(integrated, 20.0 * Math.log10(Math.max(peak, 1e-9)))
    }
}
