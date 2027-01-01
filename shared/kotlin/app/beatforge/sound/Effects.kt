package app.beatforge.sound

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/**
 * Plugin-Kette einer Spur (Stereo). Jedes Plugin hat eine Stärke 0..1 und ist bei 0 ausgeschaltet.
 * Reihenfolge und Namen stehen in [Plugins].
 */
internal class TrackFx(private val sr: Double) {
    var outL = 0.0
    var outR = 0.0
    private var lowCut = 0.0; private var comp = 0.0; private var chorus = 0.0; private var phaser = 0.0
    private var crush = 0.0; private var gate = 0.0; private var width = 0.0; private var trem = 0.0
    // Low-Cut (zwei Stufen je Kanal)
    private var hpA = 0.0
    private val hp = DoubleArray(4)
    // Kompressor
    private var env = 0.0
    private val attack = 1.0 - decayMul(0.005, sr)
    private val release = 1.0 - decayMul(0.12, sr)
    // Chorus / Breite
    private val n = 4096
    private val bl = DoubleArray(n)
    private val br = DoubleArray(n)
    private var w = 0
    private var lfo = 0.0
    // Phaser
    private val ap = DoubleArray(8)
    private var phLfo = 0.0
    private var fbL = 0.0
    private var fbR = 0.0
    // Bitcrusher
    private var holdL = 0.0
    private var holdR = 0.0
    private var holdCnt = 0
    // Gate / Tremolo
    private var gateG = 1.0
    private var trLfo = 0.0

    // Punch (Anschläge betonen) und Glanz (Obertöne ergänzen)
    private var punch = 0.0; private var shine = 0.0
    private var pf = 0.0; private var ps = 0.0
    private val pfA = 1.0 - decayMul(0.0008, sr); private val pfR = 1.0 - decayMul(0.03, sr)
    private val psA = 1.0 - decayMul(0.018, sr); private val psR = 1.0 - decayMul(0.09, sr)
    private val shA = 1.0 - exp(-TWO_PI * 4200.0 / sr)
    private var shL = 0.0; private var shR = 0.0

    fun setup(v: FloatArray) {
        punch = v[8].toDouble(); shine = v[9].toDouble()
        lowCut = v[0].toDouble(); comp = v[1].toDouble(); chorus = v[2].toDouble(); phaser = v[3].toDouble()
        crush = v[4].toDouble(); gate = v[5].toDouble(); width = v[6].toDouble(); trem = v[7].toDouble()
        if (lowCut > 0.0) hpA = 1.0 - exp(-TWO_PI * (30.0 * Math.pow(2.0, lowCut * 5.0)) / sr)     // 30 Hz .. 960 Hz
    }

    private fun tap(buf: DoubleArray, delay: Double): Double {
        var pos = w - delay
        if (pos < 0) pos += n
        val i = pos.toInt()
        val fr = pos - i
        val a = buf[i and (n - 1)]
        return a + (buf[(i + 1) and (n - 1)] - a) * fr
    }

    /** stepFrac = Position innerhalb der laufenden Sechzehntel (0..1), für das Gate. */
    fun process(inL: Double, inR: Double, stepFrac: Double) {
        var l = inL
        var r = inR
        if (lowCut > 0.0) {
            hp[0] += hpA * (l - hp[0]); l -= hp[0]
            hp[1] += hpA * (l - hp[1]); l -= hp[1]
            hp[2] += hpA * (r - hp[2]); r -= hp[2]
            hp[3] += hpA * (r - hp[3]); r -= hp[3]
        }
        if (crush > 0.0) {
            // weniger Abtastpunkte und weniger Stufen
            if (--holdCnt <= 0) {
                holdCnt = 1 + (crush * 24.0).toInt()
                val q = Math.pow(2.0, 14.0 - crush * 11.0)
                holdL = Math.round(l * q) / q
                holdR = Math.round(r * q) / q
            }
            l = holdL; r = holdR
        }
        if (punch > 0.0) {
            val pk = Math.max(Math.abs(l), Math.abs(r))
            pf += (pk - pf) * (if (pk > pf) pfA else pfR)
            ps += (pk - ps) * (if (pk > ps) psA else psR)
            val g = 1.0 + punch * 1.6 * ((pf - ps) / (ps + 0.02)).coerceIn(0.0, 1.0)
            l *= g; r *= g
        }
        if (comp > 0.0) {
            val pk = Math.max(Math.abs(l), Math.abs(r))
            env += (pk - env) * (if (pk > env) attack else release)
            val thr = 0.25 - comp * 0.17
            var g = 1.0 + comp * 1.4
            if (env > thr) g *= (thr + (env - thr) / (1.0 + comp * 7.0)) / env
            l *= g; r *= g
        }
        if (shine > 0.0) {
            shL += shA * (l - shL); shR += shA * (r - shR)
            l += sat((l - shL) * 4.0) * shine * 0.22
            r += sat((r - shR) * 4.0) * shine * 0.22
        }
        if (phaser > 0.0) {
            phLfo += 0.35 / sr
            if (phLfo >= 1.0) phLfo -= 1.0
            val a = 0.5 + 0.38 * sin(TWO_PI * phLfo)
            var x = l + fbL * 0.35 * phaser
            for (k in 0 until 4) { val y = -a * x + ap[k]; ap[k] = x + a * y; x = y }
            fbL = x
            l += x * phaser * 0.8
            x = r + fbR * 0.35 * phaser
            for (k in 4 until 8) { val y = -a * x + ap[k]; ap[k] = x + a * y; x = y }
            fbR = x
            r += x * phaser * 0.8
            val pg = 1.0 / (1.0 + phaser * 0.55)      // Pegel ausgleichen
            l *= pg; r *= pg
        }
        if (chorus > 0.0 || width > 0.0) {
            bl[w] = l; br[w] = r
            if (chorus > 0.0) {
                lfo += 0.6 / sr
                if (lfo >= 1.0) lfo -= 1.0
                val base = 0.013 * sr
                val depth = 0.004 * sr
                val cl = tap(bl, base + depth * sin(TWO_PI * lfo))
                val cr = tap(br, base + depth * sin(TWO_PI * lfo + 1.6))
                l = l * (1.0 - chorus * 0.25) + cl * chorus * 0.7
                r = r * (1.0 - chorus * 0.25) + cr * chorus * 0.7
            }
            if (width > 0.0) {
                // Seitenanteil aus einer kurzen Verzögerung: wirkt breit, bleibt in Mono vollständig
                val side = (tap(bl, 0.011 * sr) + tap(br, 0.011 * sr)) * 0.5 * width * 0.7
                l += side; r -= side
            }
            w = (w + 1) and (n - 1)
        }
        if (gate > 0.0) {
            val target = if (stepFrac < 0.5) 1.0 else 1.0 - gate
            gateG += (target - gateG) * 0.01
            l *= gateG; r *= gateG
        }
        if (trem > 0.0) {
            trLfo += 5.0 / sr
            if (trLfo >= 1.0) trLfo -= 1.0
            val g = 1.0 - trem * (0.5 - 0.5 * sin(TWO_PI * trLfo))
            l *= g; r *= g
        }
        outL = l; outR = r
    }
}

/** Ping-Pong-Delay im Songtempo. */
internal class PingPong(sr: Int) {
    private val n = sr * 2
    private val bl = DoubleArray(n)
    private val br = DoubleArray(n)
    private var w = 0
    private var d = sr / 3
    private var lpL = 0.0
    private var lpR = 0.0
    var outL = 0.0
    var outR = 0.0

    var feedback = 0.45

    fun setTime(samples: Int) { d = samples.coerceIn(64, n - 1) }

    fun process(x: Double) {
        var r = w - d
        if (r < 0) r += n
        val a = bl[r]
        val b = br[r]
        lpL += (a - lpL) * 0.45
        lpR += (b - lpR) * 0.45
        bl[w] = x + lpR * feedback
        br[w] = lpL * feedback
        if (++w >= n) w = 0
        outL = a; outR = b
    }
}

/** Tonhöhen-Verschieber für die Stimme: zwei überblendete Lesezeiger auf einer Verzögerung. */
internal class PitchShifter(srScale: Double = 1.0) {
    private val n = if (srScale > 1.5) 16384 else 8192
    private val buf = DoubleArray(n)
    private var w = 0
    private var phase = 0.0
    private val win = 2048.0 * srScale

    private fun tap(delay: Double): Double {
        var pos = w - delay
        if (pos < 0) pos += n
        val i = pos.toInt()
        val fr = pos - i
        val a = buf[i and (n - 1)]
        val b = buf[(i + 1) and (n - 1)]
        return a + (b - a) * fr
    }

    fun process(x: Double, ratio: Double): Double {
        buf[w] = x
        phase += (1.0 - ratio) / win
        phase -= floor(phase)
        var p2 = phase + 0.5
        if (p2 >= 1.0) p2 -= 1.0
        val g = 1.0 - abs(2.0 * phase - 1.0)
        val y = tap(phase * win + 1.0) * g + tap(p2 * win + 1.0) * (1.0 - g)
        w = (w + 1) and (n - 1)
        return y
    }
}

/** Die zuschaltbaren Plugins jeder Spur und jedes Pads. */
object Plugins {
    val NAMES = arrayOf("Low-Cut", "Kompressor", "Chorus", "Phaser", "Bitcrusher", "Gate", "Breite", "Tremolo", "Punch", "Glanz")
    val HINTS = arrayOf(
        "nimmt Tiefen weg, macht Platz für Kick und Bass",
        "gleicht laute und leise Stellen an",
        "verdoppelt und verstimmt leicht",
        "wandernde Kerben im Klang",
        "rauer Digital-Klang",
        "zerhackt im Sechzehntel-Takt",
        "zieht die Spur im Stereobild auseinander",
        "lässt die Lautstärke schwanken",
        "betont den Anschlag",
        "ergänzt feine Obertöne"
    )
    val COUNT get() = NAMES.size
}

/** Equalizer mit acht Bändern: außen Kuhschwanz, innen Glocken, je ±15 dB. */
class Eq8(private val sr: Double) {
    private val b0 = DoubleArray(8); private val b1 = DoubleArray(8); private val b2 = DoubleArray(8)
    private val a1 = DoubleArray(8); private val a2 = DoubleArray(8)
    private val z = DoubleArray(32)
    private val last = FloatArray(8)
    private val on = BooleanArray(8)
    var active = false; private set

    fun setup(g: FloatArray) {
        var any = false
        for (i in 0 until 8) {
            if (g[i] != last[i]) { last[i] = g[i]; coef(i, g[i] * RANGE_DB) }
            on[i] = Math.abs(g[i]) > 0.005f
            any = any || on[i]
        }
        active = any
    }

    private fun coef(i: Int, db: Double) {
        val a = Math.pow(10.0, db / 40.0)
        val w = TWO_PI * Math.min(FREQS[i], sr * 0.45) / sr
        val cs = Math.cos(w); val sn = sin(w)
        val n0: Double; val n1: Double; val n2: Double; val d0: Double; val d1: Double; val d2: Double
        if (i == 0 || i == 7) {
            val al = sn / 2.0 * Math.sqrt(2.0); val sq = 2.0 * Math.sqrt(a) * al
            val c = if (i == 0) 1.0 else -1.0
            n0 = a * ((a + 1) - c * (a - 1) * cs + sq); n1 = c * 2 * a * ((a - 1) - c * (a + 1) * cs); n2 = a * ((a + 1) - c * (a - 1) * cs - sq)
            d0 = (a + 1) + c * (a - 1) * cs + sq; d1 = -c * 2 * ((a - 1) + c * (a + 1) * cs); d2 = (a + 1) + c * (a - 1) * cs - sq
        } else {
            val al = sn / (2.0 * 0.95)
            n0 = 1 + al * a; n1 = -2 * cs; n2 = 1 - al * a; d0 = 1 + al / a; d1 = -2 * cs; d2 = 1 - al / a
        }
        b0[i] = n0 / d0; b1[i] = n1 / d0; b2[i] = n2 / d0; a1[i] = d1 / d0; a2[i] = d2 / d0
    }

    /** @param ch 0 = links, 1 = rechts */
    fun process(ch: Int, x0: Double): Double {
        var x = x0
        for (i in 0 until 8) {
            if (!on[i]) continue
            val k = ch * 16 + i * 2
            val y = b0[i] * x + z[k]
            z[k] = b1[i] * x - a1[i] * y + z[k + 1]
            z[k + 1] = b2[i] * x - a2[i] * y
            x = y
        }
        return x
    }

    companion object {
        const val RANGE_DB = 15.0
        val FREQS = doubleArrayOf(60.0, 150.0, 400.0, 1000.0, 2400.0, 5000.0, 9000.0, 14000.0)
        val LABELS = arrayOf("60", "150", "400", "1k", "2,4k", "5k", "9k", "14k")

        /** Gesamtkurve in dB an einer Frequenz (für die Anzeige). */
        fun curveDb(g: FloatArray, hz: Double): Double {
            var sum = 0.0
            for (i in 0 until 8) {
                val oct = Math.log(hz / FREQS[i]) / Math.log(2.0)
                val w = when {
                    i == 0 && oct < 0 || i == 7 && oct > 0 -> 1.0
                    else -> 1.0 / (1.0 + oct * oct * 2.2)
                }
                sum += g[i] * RANGE_DB * w
            }
            return sum
        }
    }
}

/**
 * Hall als Rückkopplungs-Netz mit acht Verzögerungen (FDN): dichter und weicher als ein einfacher Kammfilter-Hall.
 * Zwei der Leitungen sind leicht moduliert, damit lange Ausklänge nicht metallisch klingen.
 */
internal class Hall(private val sr: Double) {
    private val base = doubleArrayOf(0.0297, 0.0371, 0.0411, 0.0437, 0.0533, 0.0613, 0.0677, 0.0743)
    private val size = 1 shl (32 - Integer.numberOfLeadingZeros((sr * 0.0743 * 1.9).toInt() + 64))
    private val mask = size - 1
    private val buf = Array(8) { DoubleArray(size) }
    private val len = DoubleArray(8)
    private val gain = DoubleArray(8)
    private val lp = DoubleArray(8)
    private val y = DoubleArray(8)
    private var w = 0
    private var dampK = 0.3
    private var ph = 0.0
    private val diffLen = intArrayOf(142, 107, 379, 277).map { Math.max(8, (it * sr / 44100.0).toInt()) }
    private val dl = Array(4) { DoubleArray(diffLen[it]) }
    private val dr = Array(4) { DoubleArray(diffLen[it] + 7) }
    private val di = IntArray(4); private val drI = IntArray(4)
    private val preMax = (sr * 0.12).toInt()
    private val preL = DoubleArray(preMax); private val preR = DoubleArray(preMax)
    private var pi = 0
    private var preLen = 1
    private var hl = 0.0; private var hr = 0.0
    private val hpA = 1.0 - exp(-TWO_PI * 190.0 / sr)
    private var lastSize = -1.0; private var lastDamp = -1.0
    var outL = 0.0
    var outR = 0.0

    /** @param room 0 kleiner Raum … 1 Kathedrale, @param damp 0 hell … 1 dunkel */
    fun setup(room: Double, damp: Double) {
        if (room == lastSize && damp == lastDamp) return
        lastSize = room; lastDamp = damp
        val scale = 0.55 + 1.25 * room
        val rt = 0.5 * Math.pow(14.0, room)          // 0,5 s .. 7 s
        for (i in 0 until 8) {
            len[i] = base[i] * scale * sr
            gain[i] = Math.pow(10.0, -3.0 * (len[i] / sr) / rt)
        }
        dampK = exp(-TWO_PI * (9500.0 * Math.pow(0.16, damp)) / sr)
        preLen = ((0.004 + 0.026 * room) * sr).toInt().coerceIn(1, preMax - 1)
    }

    private fun diffuse(b: Array<DoubleArray>, idx: IntArray, x0: Double): Double {
        var x = x0
        for (i in 0 until 4) {
            val a = b[i]; var j = idx[i]
            val o = a[j]
            val g = if (i < 2) 0.72 else 0.6
            val v = x + o * g
            a[j] = v; x = o - v * g
            if (++j >= a.size) j = 0
            idx[i] = j
        }
        return x
    }

    fun process(inL: Double, inR: Double) {
        hl += hpA * (inL - hl); hr += hpA * (inR - hr)
        var r = pi - preLen; if (r < 0) r += preMax
        val pl = preL[r]; val pr = preR[r]
        preL[pi] = inL - hl; preR[pi] = inR - hr
        if (++pi >= preMax) pi = 0
        val a = diffuse(dl, di, pl)
        val b = diffuse(dr, drI, pr)
        ph += 0.71 / sr; if (ph >= 1.0) ph -= 1.0
        val m = sin(TWO_PI * ph) * 0.00035 * sr
        var sum = 0.0
        for (i in 0 until 8) {
            var d = len[i]
            if (i == 2) d += m else if (i == 5) d -= m
            var p = w - d; if (p < 0) p += size
            val k = p.toInt(); val fr = p - k
            val u = buf[i][k and mask]
            val o = u + (buf[i][(k + 1) and mask] - u) * fr
            lp[i] = o + (lp[i] - o) * dampK
            y[i] = lp[i] * gain[i]
            sum += y[i]
        }
        // Householder-Mischung: jede Leitung speist alle anderen
        val h = sum * 0.25
        for (i in 0 until 8) buf[i][w] = y[i] - h + (if (i and 1 == 0) a else b) * 0.5
        w = (w + 1) and mask
        outL = (y[0] + y[2] - y[4] + y[6]) * 0.62
        outR = (y[1] - y[3] + y[5] + y[7]) * 0.62
    }
}
