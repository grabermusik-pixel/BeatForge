package app.beatforge.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

private const val TWO_PI = 2.0 * PI

internal fun decayMul(seconds: Double, sr: Double): Double = exp(-1.0 / (seconds * sr))

/** Zustandsvariables Filter (stabil bis zur halben Abtastrate). */
internal class Svf(private val sr: Double) {
    private var a1 = 0.0
    private var a2 = 0.0
    private var a3 = 0.0
    private var k = 1.0
    private var ic1 = 0.0
    private var ic2 = 0.0
    private var v1 = 0.0
    private var v2 = 0.0
    private var g = 0.0
    private var gStep = 0.0
    private var ramp = 0

    fun set(fc: Double, q: Double) {
        g = tan(PI * min(fc, sr * 0.45) / sr)
        k = 1.0 / q
        ramp = 0
        coeffs()
    }

    /** Wie set, aber die Grenzfrequenz gleitet über n Abtastwerte zum neuen Wert. */
    fun glide(fc: Double, q: Double, n: Int) {
        val target = tan(PI * min(fc, sr * 0.45) / sr)
        k = 1.0 / q
        gStep = (target - g) / n
        ramp = n
    }

    private fun coeffs() {
        a1 = 1.0 / (1.0 + g * (g + k))
        a2 = g * a1
        a3 = g * a2
    }

    private fun tick(x: Double) {
        if (ramp > 0) { g += gStep; ramp--; coeffs() }
        val v3 = x - ic2
        v1 = a1 * ic1 + a2 * v3
        v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = 2.0 * v1 - ic1
        ic2 = 2.0 * v2 - ic2
    }

    fun lp(x: Double): Double { tick(x); return v2 }
    fun bp(x: Double): Double { tick(x); return v1 }
    fun hp(x: Double): Double { tick(x); return x - k * v1 - v2 }
}

internal class Noise {
    private var seed = 22222
    fun next(): Double {
        seed = seed * 1664525 + 1013904223
        return (seed ushr 9) / 4194304.0 - 1.0
    }
}

/** Schnelle Sättigung (Näherung von tanh) für Filter und Verzerrung. */
internal fun sat(x: Double): Double {
    val c = if (x > 3.0) 3.0 else if (x < -3.0) -3.0 else x
    return c * (27.0 + c * c) / (27.0 + 9.0 * c * c)
}

/** 4-Pol-Kaskadenfilter mit Resonanz und Sättigung (2-fach überabgetastet). */
internal class Ladder(private val sr: Double) {
    private var g = 0.1
    private var k = 0.0
    private var comp = 1.0
    private var s1 = 0.0
    private var s2 = 0.0
    private var s3 = 0.0
    private var s4 = 0.0

    private var gStep = 0.0
    private var ramp = 0

    fun set(fc: Double, res: Double) {
        g = 1.0 - exp(-PI * min(fc, sr * 0.42) / sr)
        k = res * 3.8
        comp = 1.0 + k * 0.6
        ramp = 0
    }

    fun glide(fc: Double, res: Double, n: Int) {
        val target = 1.0 - exp(-PI * min(fc, sr * 0.42) / sr)
        k = res * 3.8
        comp = 1.0 + k * 0.6
        gStep = (target - g) / n
        ramp = n
    }

    fun lp(x: Double, drive: Double): Double {
        if (ramp > 0) { g += gStep; ramp-- }
        val xin = x * drive
        for (n in 0 until 2) {
            val u = sat(xin - k * s4)
            s1 += g * (u - s1)
            s2 += g * (s1 - s2)
            s3 += g * (s2 - s3)
            s4 += g * (s3 - s4)
        }
        return s4 * comp / drive
    }
}

/** Kick: Sinus-Körper mit zwei Tonhöhen-Hüllkurven, Klick-Anteil und Sättigung. */
internal class Kick(private val sr: Double, private val noise: Noise) {
    private var amp = 0.0
    private var pEnv = 0.0
    private var pEnv2 = 0.0
    private var phase = 0.0
    private var fEnd = 48.0
    private var fAmt = 110.0
    private var fPunch = 300.0
    private var aMul = 0.0
    private var pMul = 0.0
    private var p2Mul = 0.0
    private var drive = 1.5
    private var level = 1.0
    private var click = 0.0
    private var clickAmt = 0.0
    private var clickMul = 0.0
    private var lastN = 0.0
    private var hold = 0

    fun trig(kit: Int, vel: Int) {
        when (kit) {
            0 -> { fEnd = 49.0; fAmt = 95.0; fPunch = 260.0; pMul = decayMul(0.045, sr); aMul = decayMul(0.19, sr); drive = 1.5; level = 0.82; clickAmt = 0.25; hold = (sr * 0.03).toInt() }
            1 -> { fEnd = 46.0; fAmt = 130.0; fPunch = 420.0; pMul = decayMul(0.035, sr); aMul = decayMul(0.24, sr); drive = 3.2; level = 0.72; clickAmt = 0.4; hold = (sr * 0.05).toInt() }
            3 -> { fEnd = 52.0; fAmt = 85.0; fPunch = 520.0; pMul = decayMul(0.03, sr); aMul = decayMul(0.15, sr); drive = 2.2; level = 0.78; clickAmt = 0.6; hold = (sr * 0.04).toInt() }     // 909: kurz und knackig
            4 -> { fEnd = 44.0; fAmt = 35.0; fPunch = 90.0; pMul = decayMul(0.05, sr); aMul = decayMul(0.55, sr); drive = 1.2; level = 0.8; clickAmt = 0.1; hold = 0 }                           // 808: langer, tiefer Bauch
            5 -> { fEnd = 47.0; fAmt = 190.0; fPunch = 650.0; pMul = decayMul(0.04, sr); aMul = decayMul(0.30, sr); drive = 6.0; level = 0.62; clickAmt = 0.5; hold = (sr * 0.07).toInt() }   // hart verzerrt
            6 -> { fEnd = 50.0; fAmt = 70.0; fPunch = 200.0; pMul = decayMul(0.025, sr); aMul = decayMul(0.11, sr); drive = 1.4; level = 0.8; clickAmt = 0.2; hold = (sr * 0.02).toInt() }     // minimal: sehr kurz
            else -> { fEnd = 42.0; fAmt = 55.0; fPunch = 60.0; pMul = decayMul(0.06, sr); aMul = decayMul(0.30, sr); drive = 1.0; level = 0.65; clickAmt = 0.05; hold = 0 }
        }
        p2Mul = decayMul(0.006, sr)
        clickMul = decayMul(0.0015, sr)
        if (vel < 2) level *= 0.7
        phase = 0.0; amp = 1.0; pEnv = 1.0; pEnv2 = 1.0; click = 1.0
    }

    fun next(): Double {
        if (amp < 1e-4) return 0.0
        phase += (fEnd + fAmt * pEnv + fPunch * pEnv2) / sr
        if (phase >= 1.0) phase -= 1.0
        var s = sin(TWO_PI * phase) * amp
        if (click > 1e-3) {
            val n = noise.next()
            s += (n - lastN) * click * clickAmt
            lastN = n
            click *= clickMul
        }
        pEnv *= pMul; pEnv2 *= p2Mul
        if (hold > 0) hold-- else amp *= aMul
        return sat(s * drive) * level
    }
}

/** Clap: Rauschen durch zwei Bandpässe mit mehreren kurzen Schlägen und Ausklang. */
internal class Clap(private val sr: Double, private val noise: Noise) {
    private val f1 = Svf(sr).also { it.set(1150.0, 1.6) }
    private val f2 = Svf(sr).also { it.set(2600.0, 1.2) }
    private var t = 0
    private var active = false
    private var level = 0.0
    private var tau = 0.11

    private var gap = 0.0107

    fun trig(kit: Int, vel: Int, gain: Double = 1.0, vary: Double = 0.0) {
        t = 0; active = true
        level = (if (vel >= 2) 1.0 else 0.65) * gain
        gap = 0.0107 * (1.0 + noise.next() * 0.07 * vary)       // mehrere Hände treffen nie exakt gleich
        tau = when (kit) { 1 -> 0.08; 3 -> 0.10; 4 -> 0.17; 5 -> 0.06; 6 -> 0.05; else -> 0.13 }
    }

    fun next(): Double {
        if (!active) return 0.0
        val ts = t / sr
        val env = if (ts < 0.032) exp(-(ts % gap) / 0.0035) else exp(-(ts - 0.032) / tau)
        t++
        if (ts > 0.032 + 7 * tau) active = false
        val n = noise.next()
        return (f1.bp(n) + f2.bp(n) * 0.6) * env * level
    }
}

/** Hi-Hat: sechs verstimmte Rechteck-Oszillatoren (metallisch) plus Rauschen, hochpassgefiltert. */
internal class Hat(private val sr: Double, private val noise: Noise, private val open: Boolean) {
    private val hp = Svf(sr).also { it.set(7200.0, 0.9) }
    private val bp = Svf(sr).also { it.set(10500.0, 1.2) }
    private val freqs = doubleArrayOf(263.0, 400.0, 421.0, 474.0, 587.0, 845.0)
    private val ph = DoubleArray(6)
    private var env = 0.0
    private var mul = 0.0
    private var level = 0.0
    private var tune = 1.0

    fun trig(kit: Int, vel: Int, gain: Double = 1.0, vary: Double = 0.0) {
        val tau0 = if (open) (when (kit) { 2 -> 0.45; 3 -> 0.26; 4 -> 0.32; 5 -> 0.14; 6 -> 0.10; else -> 0.20 })
        else (when (kit) { 1, 5 -> 0.024; 4 -> 0.045; 6 -> 0.018; else -> 0.034 })
        val tau = tau0 * (1.0 + noise.next() * 0.18 * vary)
        mul = decayMul(tau, sr)
        env = 1.0
        tune = (when (kit) { 1 -> 1.9; 2 -> 1.4; 3 -> 1.75; 4 -> 1.3; 5 -> 2.1; 6 -> 2.0; else -> 1.65 }) * (1.0 + noise.next() * 0.012 * vary)
        level = (if (vel >= 2) 0.55 else 0.33) * (if (kit == 2) 0.6 else 1.0) * gain
    }

    fun choke() { mul = decayMul(0.004, sr) }

    fun next(): Double {
        if (env < 1e-4) return 0.0
        var m = 0.0
        for (i in 0 until 6) {
            ph[i] += freqs[i] * tune * 8.0 / sr
            if (ph[i] >= 1.0) ph[i] -= 1.0
            m += if (ph[i] < 0.5) 1.0 else -1.0
        }
        val x = m * 0.12 + noise.next() * 0.55
        val s = (hp.hp(x) + bp.bp(x) * 0.5) * env * level
        env *= mul
        return s
    }
}

/** Percussion: wählbares Instrument aus Ton, Oberton und Rauschanteil. */
internal class Perc(private val sr: Double, private val noise: Noise) {
    private val nf = Svf(sr)
    private var env = 0.0
    private var mul = 0.0
    private var phase = 0.0
    private var phase2 = 0.0
    private var freq = 500.0
    private var ratio = 1.51
    private var bend = 0.0
    private var bMul = 0.0
    private var level = 0.0
    private var tone = 1.0
    private var over = 0.35
    private var square = false
    private var nEnv = 0.0
    private var nAmt = 0.0
    private var nMul = 0.0

    private fun set(f: Double, r: Double, decay: Double, b: Double, toneAmt: Double, overAmt: Double, sq: Boolean, noiseAmt: Double, noiseDecay: Double, noiseHz: Double) {
        freq = f; ratio = r; mul = decayMul(decay, sr); bend = b; tone = toneAmt; over = overAmt; square = sq
        nAmt = noiseAmt; nMul = decayMul(noiseDecay, sr); nf.set(noiseHz, 0.8)
    }

    fun trig(type: Int, vel: Int, gain: Double = 1.0, vary: Double = 0.0) {
        when (type) {
            0 -> set(330.0, 1.48, 0.09, 0.35, 1.0, 0.35, false, 0.5, 0.004, 3000.0)     // Conga
            1 -> set(760.0, 1.72, 0.035, 0.15, 1.0, 0.35, false, 0.5, 0.004, 4000.0)    // Rimshot
            2 -> set(660.0, 2.76, 0.4, 0.0, 1.0, 0.35, false, 0.1, 0.004, 4000.0)       // Glocke
            3 -> set(130.0, 1.5, 0.22, 0.9, 1.0, 0.15, false, 0.2, 0.006, 1500.0)       // Tom
            4 -> set(545.0, 1.48, 0.12, 0.0, 0.7, 0.9, true, 0.0, 0.004, 4000.0)        // Cowbell
            5 -> set(2450.0, 2.0, 0.03, 0.0, 1.0, 0.1, false, 0.1, 0.002, 5000.0)       // Clave
            6 -> set(400.0, 1.0, 0.05, 0.0, 0.0, 0.0, false, 1.0, 0.045, 7500.0)        // Shaker
            7 -> set(190.0, 1.6, 0.09, 0.4, 0.8, 0.3, false, 0.8, 0.11, 3500.0)         // Snare
            8 -> set(5200.0, 1.34, 0.5, 0.0, 0.25, 0.25, true, 0.5, 0.45, 9000.0)       // Ride-Becken
            else -> set(1200.0, 1.9, 0.02, 2.0, 1.0, 0.2, false, 0.0, 0.004, 4000.0)    // Zap
        }
        bMul = decayMul(if (type == 9) 0.03 else 0.012, sr)
        nEnv = 1.0
        env = 1.0; phase = 0.0; phase2 = 0.0
        freq *= 1.0 + noise.next() * 0.008 * vary
        level = (if (vel >= 2) 0.6 else 0.4) * gain
    }

    fun next(): Double {
        if (env < 1e-4 && nEnv < 1e-4) return 0.0
        val f = freq * (1.0 + bend) / sr
        phase += f; if (phase >= 1.0) phase -= 1.0
        phase2 += f * ratio; if (phase2 >= 1.0) phase2 -= 1.0
        val a = if (square) (if (phase < 0.5) 0.6 else -0.6) else sin(TWO_PI * phase)
        val b = if (square) (if (phase2 < 0.5) 0.6 else -0.6) else sin(TWO_PI * phase2)
        var s = (a * tone + b * over * (if (square) 1.0 else env)) * env
        if (nAmt > 0.0 && nEnv > 1e-4) s += nf.hp(noise.next()) * nEnv * nAmt
        env *= mul; bend *= bMul; nEnv *= nMul
        return s * level
    }
}

/** Klang-Voreinstellung einer Synth-Stimme. */
internal class Preset(
    val name: String,
    val wave: Int = 0,            // 0 Sägezahn, 1 Rechteck, 2 Sinus, 3 FM, 4 gezupfte Saite, 5 Klavier, 6 Rauschen, 7 Morph
    val unison: Int = 1,          // Anzahl verstimmter Oszillatoren (1..7)
    val detune: Double = 0.0,     // Verstimmung der äußeren Oszillatoren (Verhältnis)
    val width: Double = 0.0,      // Stereobreite 0..1
    val sub: Double = 0.0,        // Sub-Oszillator eine Oktave tiefer
    val attack: Double = 0.003,
    val sustain: Double = 0.8,
    val decay: Double = 0.2,
    val release: Double = 0.1,
    val fBase: Double = 800.0,
    val fAmt: Double = 0.0,
    val fDecay: Double = 0.2,
    val res: Double = 0.2,        // Resonanz 0..1
    val ladder: Boolean = false,  // 4-Pol-Filter mit Sättigung statt 2-Pol
    val drive: Double = 1.0,
    val fmRatio: Double = 2.0,
    val fmIndex: Double = 0.0,
    val fmDecay: Double = 0.3,
    val pitchAmt: Double = 0.0,   // Tonhöhen-Hüllkurve: Start in Halbtönen über dem Ton
    val pitchDecay: Double = 0.05,
    val post: Double = 1.0,       // Verzerrung nach dem Filter (1 = aus)
    val ksDecay: Double = 0.996,  // Saite: Ausklingen je Schwingung
    val ksBright: Double = 0.5,   // Saite: Helligkeit des Anschlags 0..1
    val gateSteps: Double = 0.7,
    var level: Double = 0.3,
    // ---- Synth-Baukasten (alles Folgende ist bei den Werksklängen aus) ----
    val morph: Double = 0.0,      // Wellenform-Position bei wave 7: 0 Sinus … 0,5 Sägezahn … 1 Rechteck
    val o2Wave: Int = 0, val o2Semi: Double = 0.0, val o2Fine: Double = 0.0, val o2Level: Double = 0.0,
    val o3Wave: Int = 0, val o3Semi: Double = 0.0, val o3Fine: Double = 0.0, val o3Level: Double = 0.0,
    val noise: Double = 0.0,
    val fType: Int = 0,           // 0 Tiefpass, 1 Bandpass, 2 Hochpass
    val l1Rate: Double = 2.0, val l1Shape: Int = 0, val l1Target: Int = 0, val l1Amt: Double = 0.0,
    val l2Rate: Double = 0.5, val l2Shape: Int = 0, val l2Target: Int = 0, val l2Amt: Double = 0.0,
    val mAttack: Double = 0.01, val mDecay: Double = 0.3, val mTarget: Int = 0, val mAmt: Double = 0.0
)

object SoundNames {
    val KITS = arrayOf("House", "Techno", "Soft", "909", "808", "Hart", "Minimal")
    val PERCS = arrayOf("Conga", "Rimshot", "Glocke", "Tom", "Cowbell", "Clave", "Shaker", "Snare", "Ride-Becken", "Zap")
    const val PERC_I = 4
    val BASS get() = Presets.BASS.map { it.name }
    val LEAD get() = Presets.LEAD.map { it.name }
    val PAD get() = Presets.PAD.map { it.name }
    const val KIT = 0
    const val BASS_I = 1
    const val LEAD_I = 2
    const val PAD_I = 3
}

internal object Presets {
    val BASS = arrayOf(
        Preset("House-Bass", wave = 0, sub = 0.6, sustain = 0.75, decay = 0.15, release = 0.05, fBase = 180.0, fAmt = 1500.0, fDecay = 0.13, res = 0.25, ladder = true, drive = 1.6, gateSteps = 0.7, level = 0.85),
        Preset("Techno-Rumble", wave = 0, sub = 0.4, attack = 0.002, sustain = 0.65, decay = 0.09, release = 0.03, fBase = 110.0, fAmt = 800.0, fDecay = 0.06, res = 0.45, ladder = true, drive = 2.4, gateSteps = 0.5, level = 0.85),
        Preset("Sub", wave = 2, sub = 0.0, attack = 0.02, sustain = 1.0, decay = 1.0, release = 0.6, fBase = 900.0, res = 0.1, gateSteps = 7.0, level = 0.4),
        Preset("Acid", wave = 0, attack = 0.002, sustain = 0.5, decay = 0.12, release = 0.04, fBase = 220.0, fAmt = 2600.0, fDecay = 0.11, res = 0.78, ladder = true, drive = 2.2, gateSteps = 0.6, level = 0.7),
        Preset("Reese", wave = 0, unison = 3, detune = 0.011, sub = 0.35, attack = 0.01, sustain = 0.9, decay = 0.3, release = 0.08, fBase = 320.0, fAmt = 500.0, fDecay = 0.3, res = 0.3, ladder = true, drive = 2.0, gateSteps = 0.9, level = 0.8),
        Preset("Pluck-Bass", wave = 1, sub = 0.5, sustain = 0.3, decay = 0.1, release = 0.05, fBase = 200.0, fAmt = 2200.0, fDecay = 0.07, res = 0.3, ladder = true, drive = 1.4, gateSteps = 0.5, level = 0.75),
        Preset("E-Bass (gezupft)", wave = 4, sub = 0.25, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.08, fBase = 1800.0, res = 0.1, ksDecay = 0.997, ksBright = 0.25, gateSteps = 0.9, level = 0.8),
        Preset("FM-Bass", wave = 3, sub = 0.3, attack = 0.002, sustain = 0.6, decay = 0.2, release = 0.06, fBase = 3000.0, res = 0.1, fmRatio = 1.0, fmIndex = 2.6, fmDecay = 0.09, gateSteps = 0.7, level = 0.5),
        Preset("808-Sub", wave = 2, attack = 0.002, sustain = 0.0, decay = 0.9, release = 0.3, fBase = 1200.0, res = 0.1, ladder = true, drive = 2.5, gateSteps = 3.0, level = 0.5),
        Preset("Moog-Bass", wave = 0, sub = 0.4, sustain = 0.6, decay = 0.2, release = 0.06, fBase = 160.0, fAmt = 1300.0, fDecay = 0.18, res = 0.55, ladder = true, drive = 1.8, gateSteps = 0.8, level = 0.8),
        Preset("Rechteck-Bass", wave = 1, sub = 0.3, sustain = 0.8, decay = 0.2, release = 0.05, fBase = 400.0, fAmt = 900.0, fDecay = 0.1, res = 0.2, ladder = true, drive = 1.5, gateSteps = 0.7, level = 0.6),
        Preset("Breiter Sägezahn", wave = 0, unison = 5, detune = 0.014, sub = 0.5, sustain = 0.9, decay = 0.3, release = 0.08, fBase = 500.0, fAmt = 1200.0, fDecay = 0.2, res = 0.2, ladder = true, drive = 1.6, gateSteps = 0.9, level = 0.75),
        Preset("Kontrabass", wave = 4, sub = 0.35, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.15, fBase = 900.0, res = 0.1, ksDecay = 0.9985, ksBright = 0.15, gateSteps = 1.5, level = 0.9),
        Preset("Rumble (Kick-Bass)", wave = 2, attack = 0.004, sustain = 0.5, decay = 0.12, release = 0.08, fBase = 140.0, fAmt = 200.0, fDecay = 0.1, res = 0.2, ladder = true, drive = 3.0, pitchAmt = 12.0, pitchDecay = 0.03, post = 2.5, gateSteps = 0.8, level = 0.5),
        Preset("Hard-Bass", wave = 0, sub = 0.4, sustain = 0.8, decay = 0.1, release = 0.04, fBase = 300.0, fAmt = 1800.0, fDecay = 0.08, res = 0.35, ladder = true, drive = 3.0, post = 4.0, gateSteps = 0.6, level = 0.42),
        Preset("Donk", wave = 3, attack = 0.001, sustain = 0.0, decay = 0.16, release = 0.05, fBase = 5000.0, res = 0.1, fmRatio = 1.0, fmIndex = 6.0, fmDecay = 0.035, pitchAmt = 7.0, pitchDecay = 0.02, gateSteps = 0.6, level = 0.6),
        Preset("FM-Growl", wave = 3, sub = 0.3, attack = 0.005, sustain = 0.8, decay = 0.3, release = 0.06, fBase = 1600.0, res = 0.3, ladder = true, drive = 2.0, fmRatio = 0.5, fmIndex = 4.5, fmDecay = 0.4, post = 2.0, gateSteps = 0.9, level = 0.45),
        Preset("Zap-Bass", wave = 2, attack = 0.001, sustain = 0.4, decay = 0.1, release = 0.05, fBase = 2500.0, res = 0.1, pitchAmt = 36.0, pitchDecay = 0.018, post = 1.8, gateSteps = 0.6, level = 0.5),
        Preset("Acid verzerrt", wave = 1, attack = 0.002, sustain = 0.5, decay = 0.12, release = 0.04, fBase = 200.0, fAmt = 3000.0, fDecay = 0.1, res = 0.85, ladder = true, drive = 2.5, post = 3.5, gateSteps = 0.6, level = 0.36),
        Preset("Dub-Sub", wave = 2, sub = 0.5, attack = 0.01, sustain = 1.0, decay = 1.0, release = 0.2, fBase = 500.0, res = 0.1, post = 1.6, gateSteps = 1.8, level = 0.4),
        Preset("Wobble-Bass", wave = 7, morph = 0.6, sub = 0.5, o2Wave = 1, o2Semi = 12.0, o2Level = 0.3, sustain = 0.9, decay = 0.3, release = 0.06, fBase = 350.0, res = 0.45, ladder = true, drive = 2.2, post = 2.0, l1Target = 1, l1Amt = 0.7, l1Rate = 4.2, gateSteps = 3.5, level = 0.5),
        Preset("Neuro-Bass", wave = 3, sub = 0.4, o2Wave = 0, o2Semi = 0.0, o2Fine = 12.0, o2Level = 0.5, sustain = 0.85, decay = 0.3, release = 0.05, fBase = 900.0, res = 0.5, fType = 1, fmRatio = 1.0, fmIndex = 3.5, fmDecay = 0.6, post = 3.0, l1Target = 1, l1Amt = 0.5, l1Rate = 6.0, l1Shape = 1, gateSteps = 0.9, level = 0.45),
        Preset("Oktav-Bass", wave = 0, sub = 0.4, o2Wave = 1, o2Semi = 12.0, o2Level = 0.45, sustain = 0.6, decay = 0.14, release = 0.05, fBase = 260.0, fAmt = 1700.0, fDecay = 0.12, res = 0.3, ladder = true, drive = 1.6, gateSteps = 0.6, level = 0.7),
        Preset("Gleit-Bass", wave = 0, sub = 0.5, sustain = 0.8, decay = 0.2, release = 0.08, fBase = 300.0, fAmt = 900.0, fDecay = 0.2, res = 0.35, ladder = true, drive = 1.8, pitchAmt = -5.0, pitchDecay = 0.06, gateSteps = 0.9, level = 0.75),
        Preset("Stakkato-Bass", wave = 1, sub = 0.3, sustain = 0.0, decay = 0.09, release = 0.03, fBase = 500.0, fAmt = 1400.0, fDecay = 0.06, res = 0.25, ladder = true, drive = 1.5, gateSteps = 0.35, level = 0.7),
        Preset("Warmer Analog-Bass", wave = 7, morph = 0.4, unison = 2, detune = 0.005, sub = 0.5, sustain = 0.85, decay = 0.25, release = 0.1, fBase = 380.0, fAmt = 600.0, fDecay = 0.25, res = 0.25, ladder = true, drive = 1.4, gateSteps = 0.9, level = 0.75)
    )
    val LEAD = arrayOf(
        Preset("Pluck", wave = 0, unison = 3, detune = 0.006, width = 0.6, attack = 0.002, sustain = 0.2, decay = 0.13, release = 0.18, fBase = 600.0, fAmt = 4200.0, fDecay = 0.11, res = 0.3, ladder = true, drive = 1.3, gateSteps = 0.6, level = 0.55),
        Preset("Techno-Stab", wave = 1, unison = 2, detune = 0.004, width = 0.4, sustain = 0.12, decay = 0.06, release = 0.07, fBase = 450.0, fAmt = 3000.0, fDecay = 0.05, res = 0.6, ladder = true, drive = 1.8, gateSteps = 0.4, level = 0.5),
        Preset("Glocke", wave = 3, attack = 0.002, sustain = 0.0, decay = 1.3, release = 1.6, fBase = 9000.0, res = 0.1, fmRatio = 3.5, fmIndex = 2.2, fmDecay = 0.5, gateSteps = 3.0, level = 0.28),
        Preset("Supersaw", wave = 0, unison = 7, detune = 0.012, width = 1.0, attack = 0.008, sustain = 0.7, decay = 0.3, release = 0.25, fBase = 1500.0, fAmt = 3500.0, fDecay = 0.3, res = 0.15, gateSteps = 0.9, level = 0.45),
        Preset("E-Piano", wave = 3, attack = 0.002, sustain = 0.25, decay = 0.6, release = 0.4, fBase = 7000.0, res = 0.1, fmRatio = 1.0, fmIndex = 1.6, fmDecay = 0.25, gateSteps = 1.5, level = 0.36),
        Preset("Acid-Lead", wave = 0, sustain = 0.4, decay = 0.1, release = 0.06, fBase = 500.0, fAmt = 3800.0, fDecay = 0.09, res = 0.8, ladder = true, drive = 2.2, gateSteps = 0.6, level = 0.36),
        Preset("Klavier", wave = 5, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.3, fBase = 9000.0, res = 0.05, gateSteps = 2.5, level = 0.4),
        Preset("Gitarre", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.25, fBase = 5200.0, res = 0.1, ksDecay = 0.996, ksBright = 0.55, gateSteps = 3.0, level = 0.75),
        Preset("Harfe", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.8, fBase = 9000.0, res = 0.05, ksDecay = 0.9985, ksBright = 0.85, gateSteps = 4.0, level = 0.6),
        Preset("Streicher", wave = 0, unison = 5, detune = 0.006, width = 0.8, attack = 0.12, sustain = 0.95, decay = 0.6, release = 0.45, fBase = 2400.0, res = 0.1, gateSteps = 1.6, level = 0.34),
        Preset("Marimba", wave = 3, attack = 0.001, sustain = 0.0, decay = 0.35, release = 0.3, fBase = 8000.0, res = 0.05, fmRatio = 4.0, fmIndex = 1.3, fmDecay = 0.04, gateSteps = 1.5, level = 0.42),
        Preset("Orgel", wave = 1, unison = 2, detune = 0.002, width = 0.4, attack = 0.005, sustain = 0.95, decay = 0.3, release = 0.08, fBase = 1800.0, res = 0.1, gateSteps = 0.9, level = 0.2),
        Preset("Sinus-Lead", wave = 2, attack = 0.01, sustain = 0.9, decay = 0.4, release = 0.2, fBase = 6000.0, res = 0.05, gateSteps = 0.9, level = 0.32),
        Preset("Trance-Pluck", wave = 0, unison = 5, detune = 0.009, width = 0.9, attack = 0.002, sustain = 0.1, decay = 0.16, release = 0.25, fBase = 900.0, fAmt = 5000.0, fDecay = 0.14, res = 0.2, gateSteps = 0.7, level = 0.5),
        Preset("Hoover", wave = 0, unison = 7, detune = 0.022, width = 1.0, attack = 0.02, sustain = 0.9, decay = 0.3, release = 0.2, fBase = 1800.0, fAmt = 1500.0, fDecay = 0.3, res = 0.3, ladder = true, drive = 1.8, gateSteps = 0.9, level = 0.5),
        Preset("Chiptune", wave = 1, attack = 0.001, sustain = 0.8, decay = 0.1, release = 0.03, fBase = 9000.0, res = 0.05, gateSteps = 0.6, level = 0.16),
        Preset("Flöte", wave = 3, attack = 0.06, sustain = 0.9, decay = 0.4, release = 0.15, fBase = 5000.0, res = 0.05, fmRatio = 1.0, fmIndex = 0.35, fmDecay = 2.0, gateSteps = 0.95, level = 0.34),
        Preset("Bläser", wave = 0, unison = 3, detune = 0.004, width = 0.5, attack = 0.05, sustain = 0.85, decay = 0.4, release = 0.15, fBase = 700.0, fAmt = 2200.0, fDecay = 0.6, res = 0.2, ladder = true, drive = 1.5, gateSteps = 0.9, level = 0.5),
        Preset("Kalimba", wave = 3, attack = 0.001, sustain = 0.0, decay = 0.7, release = 0.5, fBase = 8000.0, res = 0.05, fmRatio = 3.0, fmIndex = 0.9, fmDecay = 0.06, gateSteps = 2.0, level = 0.4),
        Preset("Vibraphon", wave = 3, attack = 0.002, sustain = 0.0, decay = 1.8, release = 1.2, fBase = 8000.0, res = 0.05, fmRatio = 4.0, fmIndex = 0.6, fmDecay = 0.5, gateSteps = 3.0, level = 0.35),
        Preset("Röhrenglocke", wave = 3, attack = 0.002, sustain = 0.0, decay = 2.5, release = 2.0, fBase = 9000.0, res = 0.05, fmRatio = 1.41, fmIndex = 2.8, fmDecay = 1.2, gateSteps = 4.0, level = 0.28),
        Preset("Cembalo", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.12, fBase = 9000.0, res = 0.05, ksDecay = 0.997, ksBright = 0.95, gateSteps = 1.5, level = 0.7),
        Preset("Banjo", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.1, fBase = 7000.0, res = 0.3, ksDecay = 0.990, ksBright = 0.9, gateSteps = 1.5, level = 0.7),
        Preset("Nylon-Gitarre", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.3, fBase = 3200.0, res = 0.1, ksDecay = 0.9965, ksBright = 0.3, gateSteps = 3.0, level = 0.7),
        Preset("Weicher Sägezahn", wave = 0, unison = 2, detune = 0.005, width = 0.5, attack = 0.02, sustain = 0.8, decay = 0.3, release = 0.25, fBase = 1500.0, fAmt = 800.0, fDecay = 0.4, res = 0.15, gateSteps = 0.9, level = 0.4),
        Preset("Rave-Stab", wave = 0, unison = 5, detune = 0.016, width = 0.9, attack = 0.002, sustain = 0.5, decay = 0.1, release = 0.1, fBase = 1200.0, fAmt = 4000.0, fDecay = 0.12, res = 0.25, post = 2.2, gateSteps = 0.5, level = 0.36),
        Preset("Detroit-Stab", wave = 1, unison = 3, detune = 0.005, width = 0.6, attack = 0.002, sustain = 0.0, decay = 0.2, release = 0.15, fBase = 400.0, fAmt = 2200.0, fDecay = 0.12, res = 0.35, ladder = true, drive = 1.4, gateSteps = 0.6, level = 0.6),
        Preset("Laser", wave = 2, attack = 0.001, sustain = 0.0, decay = 0.18, release = 0.1, fBase = 9000.0, res = 0.05, pitchAmt = 30.0, pitchDecay = 0.05, gateSteps = 0.6, level = 0.36),
        Preset("Metall (FM)", wave = 3, attack = 0.001, sustain = 0.1, decay = 0.25, release = 0.2, fBase = 9000.0, res = 0.05, fmRatio = 2.71, fmIndex = 4.0, fmDecay = 0.2, gateSteps = 0.6, level = 0.24),
        Preset("Verzerrtes Lead", wave = 0, unison = 2, detune = 0.006, width = 0.4, attack = 0.004, sustain = 0.9, decay = 0.3, release = 0.1, fBase = 1400.0, fAmt = 2500.0, fDecay = 0.25, res = 0.4, ladder = true, drive = 2.5, post = 5.0, gateSteps = 0.9, level = 0.22),
        Preset("Sirene", wave = 0, attack = 0.03, sustain = 1.0, decay = 1.0, release = 0.2, fBase = 2500.0, res = 0.3, ladder = true, drive = 1.5, pitchAmt = -12.0, pitchDecay = 0.5, gateSteps = 3.5, level = 0.3),
        Preset("Rausch-Hit", wave = 6, attack = 0.001, sustain = 0.0, decay = 0.12, release = 0.1, fBase = 800.0, fAmt = 6000.0, fDecay = 0.08, res = 0.6, gateSteps = 0.5, level = 0.4),
        Preset("Blip", wave = 1, attack = 0.001, sustain = 0.0, decay = 0.05, release = 0.03, fBase = 6000.0, res = 0.1, pitchAmt = 12.0, pitchDecay = 0.01, gateSteps = 0.3, level = 0.3),
        Preset("FM-Pluck", wave = 3, attack = 0.001, sustain = 0.0, decay = 0.3, release = 0.2, fBase = 9000.0, res = 0.05, fmRatio = 2.0, fmIndex = 3.0, fmDecay = 0.07, gateSteps = 0.8, level = 0.36),
        Preset("Dunkles Arp", wave = 0, attack = 0.002, sustain = 0.1, decay = 0.14, release = 0.2, fBase = 300.0, fAmt = 1500.0, fDecay = 0.12, res = 0.5, ladder = true, drive = 1.8, gateSteps = 0.6, level = 0.7),
        Preset("Sync-Lead", wave = 3, attack = 0.003, sustain = 0.8, decay = 0.3, release = 0.1, fBase = 6000.0, res = 0.2, fmRatio = 1.0, fmIndex = 5.0, fmDecay = 0.25, post = 1.8, gateSteps = 0.8, level = 0.24),
        Preset("Vibrato-Lead", wave = 0, unison = 2, detune = 0.004, width = 0.4, o2Wave = 2, o2Semi = 12.0, o2Level = 0.25, attack = 0.02, sustain = 0.85, decay = 0.3, release = 0.2, fBase = 2200.0, res = 0.2, l1Target = 2, l1Amt = 0.4, l1Rate = 5.5, gateSteps = 0.9, level = 0.3),
        Preset("PWM-Lead", wave = 7, morph = 0.8, unison = 3, detune = 0.006, width = 0.7, attack = 0.005, sustain = 0.8, decay = 0.3, release = 0.15, fBase = 2600.0, res = 0.2, l1Target = 4, l1Amt = 0.5, l1Rate = 0.7, gateSteps = 0.9, level = 0.3),
        Preset("Quint-Lead", wave = 0, unison = 3, detune = 0.007, width = 0.7, o2Wave = 0, o2Semi = 7.0, o2Level = 0.5, attack = 0.004, sustain = 0.6, decay = 0.2, release = 0.2, fBase = 1400.0, fAmt = 3000.0, fDecay = 0.2, res = 0.2, gateSteps = 0.8, level = 0.3),
        Preset("Pfeifen", wave = 2, attack = 0.05, sustain = 0.9, decay = 0.4, release = 0.15, fBase = 6000.0, res = 0.05, noise = 0.03, l1Target = 2, l1Amt = 0.3, l1Rate = 5.0, gateSteps = 0.95, level = 0.36),
        Preset("Wah-Lead", wave = 0, attack = 0.004, sustain = 0.8, decay = 0.3, release = 0.1, fBase = 900.0, res = 0.6, fType = 1, mTarget = 1, mAmt = 0.7, mAttack = 0.03, mDecay = 0.25, gateSteps = 0.8, level = 0.7),
        Preset("Glas-Pluck", wave = 3, o2Wave = 2, o2Semi = 12.0, o2Level = 0.2, attack = 0.001, sustain = 0.0, decay = 0.5, release = 0.4, fBase = 9000.0, res = 0.05, fmRatio = 5.0, fmIndex = 1.4, fmDecay = 0.08, gateSteps = 1.2, level = 0.36),
        Preset("Stutter-Lead", wave = 0, unison = 3, detune = 0.008, width = 0.8, sustain = 0.9, decay = 0.3, release = 0.1, fBase = 2500.0, res = 0.2, l1Target = 3, l1Amt = 1.0, l1Rate = 12.0, l1Shape = 3, gateSteps = 0.95, level = 0.36),
        Preset("Weltraum-Glocke", wave = 3, attack = 0.002, sustain = 0.0, decay = 2.0, release = 2.0, fBase = 9000.0, res = 0.05, fmRatio = 2.4, fmIndex = 2.0, fmDecay = 0.9, l1Target = 5, l1Amt = 0.6, l1Rate = 0.8, gateSteps = 3.0, level = 0.28)
    )
    val PAD = arrayOf(
        Preset("Warm", wave = 0, unison = 4, detune = 0.008, width = 0.9, attack = 0.05, sustain = 0.8, decay = 0.5, release = 0.35, fBase = 800.0, fAmt = 1100.0, fDecay = 0.4, res = 0.15, gateSteps = 16.0, level = 0.13),
        Preset("Dunkel", wave = 0, unison = 4, detune = 0.010, width = 0.8, attack = 0.3, sustain = 1.0, decay = 1.0, release = 0.5, fBase = 480.0, res = 0.3, gateSteps = 16.0, level = 0.14),
        Preset("Weit", wave = 0, unison = 5, detune = 0.007, width = 1.0, attack = 1.2, sustain = 1.0, decay = 1.0, release = 2.5, fBase = 1100.0, res = 0.1, gateSteps = 16.0, level = 0.13),
        Preset("Strings", wave = 0, unison = 7, detune = 0.009, width = 1.0, attack = 0.25, sustain = 1.0, decay = 1.0, release = 0.9, fBase = 2600.0, res = 0.1, gateSteps = 16.0, level = 0.13),
        Preset("Glas", wave = 3, unison = 1, attack = 0.4, sustain = 0.8, decay = 1.5, release = 2.0, fBase = 8000.0, res = 0.1, fmRatio = 2.0, fmIndex = 0.9, fmDecay = 1.5, gateSteps = 16.0, level = 0.14),
        Preset("Orgel", wave = 1, unison = 2, detune = 0.003, width = 0.5, attack = 0.01, sustain = 0.9, decay = 0.3, release = 0.15, fBase = 1400.0, res = 0.1, gateSteps = 16.0, level = 0.08),
        Preset("Klavier", wave = 5, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.4, fBase = 9000.0, res = 0.05, gateSteps = 16.0, level = 0.32),
        Preset("Gitarre", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.4, fBase = 5200.0, res = 0.1, ksDecay = 0.997, ksBright = 0.55, gateSteps = 16.0, level = 0.5),
        Preset("E-Piano", wave = 3, attack = 0.002, sustain = 0.3, decay = 1.2, release = 0.5, fBase = 7000.0, res = 0.1, fmRatio = 1.0, fmIndex = 1.5, fmDecay = 0.3, gateSteps = 16.0, level = 0.2),
        Preset("Sanfte Streicher", wave = 0, unison = 5, detune = 0.007, width = 1.0, attack = 0.6, sustain = 1.0, decay = 1.0, release = 1.2, fBase = 1700.0, res = 0.1, gateSteps = 16.0, level = 0.12),
        Preset("Supersaw-Fläche", wave = 0, unison = 7, detune = 0.013, width = 1.0, attack = 0.08, sustain = 1.0, decay = 1.0, release = 0.6, fBase = 3500.0, res = 0.1, gateSteps = 16.0, level = 0.11),
        Preset("Chor (Aah)", wave = 0, unison = 5, detune = 0.008, width = 1.0, attack = 0.45, sustain = 1.0, decay = 1.0, release = 1.0, fBase = 850.0, res = 0.55, gateSteps = 16.0, level = 0.1),
        Preset("Hohlfläche", wave = 1, unison = 4, detune = 0.006, width = 0.9, attack = 0.5, sustain = 1.0, decay = 1.0, release = 1.0, fBase = 1100.0, res = 0.15, gateSteps = 16.0, level = 0.09),
        Preset("Schimmer", wave = 3, attack = 0.8, sustain = 0.9, decay = 2.0, release = 2.5, fBase = 9000.0, res = 0.05, fmRatio = 3.0, fmIndex = 0.5, fmDecay = 2.5, gateSteps = 16.0, level = 0.12),
        Preset("Bläsersatz", wave = 0, unison = 3, detune = 0.005, width = 0.7, attack = 0.06, sustain = 0.85, decay = 0.5, release = 0.25, fBase = 600.0, fAmt = 1800.0, fDecay = 0.7, res = 0.2, gateSteps = 16.0, level = 0.14),
        Preset("Sinus-Drone", wave = 2, attack = 1.0, sustain = 1.0, decay = 1.0, release = 2.0, fBase = 4000.0, res = 0.05, gateSteps = 16.0, level = 0.12),
        Preset("Harfen-Akkord", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 1.0, fBase = 9000.0, res = 0.05, ksDecay = 0.9985, ksBright = 0.85, gateSteps = 16.0, level = 0.7),
        Preset("Dub-Techno-Akkord", wave = 0, unison = 3, detune = 0.006, width = 0.8, attack = 0.003, sustain = 0.0, decay = 0.25, release = 0.3, fBase = 350.0, fAmt = 1400.0, fDecay = 0.18, res = 0.35, gateSteps = 2.0, level = 0.3),
        Preset("Rave-Akkord", wave = 0, unison = 7, detune = 0.018, width = 1.0, attack = 0.002, sustain = 0.6, decay = 0.2, release = 0.15, fBase = 1500.0, fAmt = 3500.0, fDecay = 0.15, res = 0.2, post = 2.0, gateSteps = 3.0, level = 0.12),
        Preset("Detroit-Strings", wave = 0, unison = 5, detune = 0.011, width = 1.0, attack = 0.35, sustain = 1.0, decay = 1.0, release = 0.9, fBase = 1300.0, res = 0.2, gateSteps = 16.0, level = 0.12),
        Preset("Dunkle Drone", wave = 0, unison = 3, detune = 0.004, width = 0.7, attack = 1.5, sustain = 1.0, decay = 1.0, release = 2.5, fBase = 260.0, res = 0.5, ladder = true, drive = 2.0, gateSteps = 16.0, level = 0.3),
        Preset("Rauschfläche", wave = 6, attack = 1.0, sustain = 1.0, decay = 1.0, release = 2.0, fBase = 900.0, res = 0.85, gateSteps = 16.0, level = 0.07),
        Preset("Metallfläche", wave = 3, attack = 0.6, sustain = 0.9, decay = 2.0, release = 2.0, fBase = 7000.0, res = 0.05, fmRatio = 3.53, fmIndex = 1.6, fmDecay = 3.0, gateSteps = 16.0, level = 0.09),
        Preset("Akkord-Stab kurz", wave = 1, unison = 3, detune = 0.005, width = 0.8, attack = 0.002, sustain = 0.0, decay = 0.14, release = 0.12, fBase = 500.0, fAmt = 2600.0, fDecay = 0.09, res = 0.3, gateSteps = 1.0, level = 0.26),
        Preset("Wandernde Fläche", wave = 7, morph = 0.3, unison = 5, detune = 0.009, width = 1.0, o2Wave = 3, o2Semi = 12.0, o2Level = 0.3, noise = 0.03, attack = 0.8, sustain = 1.0, decay = 1.0, release = 2.0, fBase = 1000.0, res = 0.25, l1Target = 4, l1Amt = 0.6, l1Rate = 0.12, l2Target = 1, l2Amt = 0.35, l2Rate = 0.07, l2Shape = 1, gateSteps = 16.0, level = 0.11),
        Preset("Analog-Chor-Fläche", wave = 0, unison = 5, detune = 0.012, width = 1.0, o2Wave = 1, o2Semi = -12.0, o2Level = 0.3, attack = 0.25, sustain = 1.0, decay = 1.0, release = 0.9, fBase = 1300.0, res = 0.15, l1Target = 1, l1Amt = 0.15, l1Rate = 0.3, gateSteps = 16.0, level = 0.11),
        Preset("Trance-Gate", wave = 0, unison = 5, detune = 0.01, width = 1.0, sustain = 1.0, decay = 1.0, release = 0.3, fBase = 2500.0, res = 0.15, l1Target = 3, l1Amt = 1.0, l1Rate = 8.0, l1Shape = 3, l2Target = 5, l2Amt = 0.6, l2Rate = 0.5, gateSteps = 16.0, level = 0.14),
        Preset("Atem-Fläche", wave = 6, o2Wave = 2, o2Level = 0.5, attack = 0.9, sustain = 1.0, decay = 1.0, release = 2.0, fBase = 1400.0, res = 0.7, fType = 1, l1Target = 1, l1Amt = 0.3, l1Rate = 0.1, gateSteps = 16.0, level = 0.16),
        Preset("Filter-Schwung", wave = 0, unison = 4, detune = 0.008, width = 0.9, attack = 0.05, sustain = 1.0, decay = 1.0, release = 0.6, fBase = 500.0, res = 0.45, mTarget = 1, mAmt = 0.8, mAttack = 1.2, mDecay = 2.0, gateSteps = 16.0, level = 0.14),
        Preset("Quint-Fläche", wave = 0, unison = 4, detune = 0.008, width = 1.0, o2Wave = 0, o2Semi = 7.0, o2Level = 0.5, attack = 0.4, sustain = 1.0, decay = 1.0, release = 1.2, fBase = 1500.0, res = 0.15, gateSteps = 16.0, level = 0.1),
        Preset("E-Orgel mit Leslie", wave = 1, unison = 2, detune = 0.003, width = 0.6, o2Wave = 2, o2Semi = 12.0, o2Level = 0.4, o3Wave = 2, o3Semi = 19.0, o3Level = 0.2, attack = 0.01, sustain = 0.9, decay = 0.3, release = 0.15, fBase = 2200.0, res = 0.1, l1Target = 5, l1Amt = 0.5, l1Rate = 5.5, l2Target = 3, l2Amt = 0.25, l2Rate = 5.5, gateSteps = 16.0, level = 0.08)
    )

    // Lautheits-Abgleich: jeder Klang wurde im Zusammenspiel gemessen und so eingestellt, dass alle
    // Klänge einer Spur etwa gleich laut sind. Ein Klangwechsel verschiebt die Mischung dadurch nicht.
    private val TRIM_BASS = doubleArrayOf(0.89, 1.33, 0.64, 1.54, 0.99, 0.90, 0.98, 1.21, 1.12, 1.00, 0.89, 0.94, 0.78, 1.33, 1.15, 1.12, 0.94, 1.09, 1.19, 0.76, 0.81, 1.05, 1.13, 0.94, 1.24, 1.19)
    private val TRIM_LEAD = doubleArrayOf(1.34, 1.38, 0.51, 0.73, 0.88, 2.00, 1.37, 1.00, 1.59, 0.87, 0.72, 1.10, 0.98, 0.87, 1.13, 1.76, 1.08, 1.30, 0.61, 0.50, 0.50, 1.80, 1.48, 0.97, 0.82, 1.11, 0.89, 1.06, 1.17, 1.18, 0.97, 0.88, 1.59, 0.87, 1.17, 1.04, 1.00, 1.04, 1.02, 0.98, 0.61, 0.73, 1.11, 0.62)
    private val TRIM_PAD = doubleArrayOf(1.04, 0.71, 1.10, 0.94, 0.70, 0.97, 1.18, 1.04, 0.80, 1.08, 1.09, 0.97, 0.81, 0.97, 0.90, 1.01, 1.00, 0.90, 1.28, 0.97, 1.23, 2.00, 1.21, 0.76, 1.35, 0.98, 1.38, 0.75, 0.71, 1.07, 1.21)

    init {
        for (i in BASS.indices) BASS[i].level *= TRIM_BASS.getOrElse(i) { 1.0 }
        for (i in LEAD.indices) LEAD[i].level *= TRIM_LEAD.getOrElse(i) { 1.0 }
        for (i in PAD.indices) PAD[i].level *= TRIM_PAD.getOrElse(i) { 1.0 }
    }

    fun bass(i: Int) = BASS[i.coerceIn(0, BASS.size - 1)]
    fun lead(i: Int) = LEAD[i.coerceIn(0, LEAD.size - 1)]
    fun pad(i: Int) = PAD[i.coerceIn(0, PAD.size - 1)]
}

/**
 * Eine Synth-Stimme: bis zu 7 verstimmte, im Stereobild verteilte Oszillatoren
 * (bandbegrenzt), FM-Modus, Sub-Oszillator, 2- oder 4-Pol-Filter mit Hüllkurve.
 * Ergebnis steht nach next() in outL / outR.
 */
internal class Voice(private val sr: Double, id: Int = 0) {
    /** Bezugston für die Filter-Mitführung: höhere Töne klingen etwas heller, tiefere etwas dunkler. */
    var keyRef = 60
    private var snap = true
    var active = false
        private set
    var note = -1
    var outL = 0.0
    var outR = 0.0
    private val svfL = Svf(sr)
    private val svfR = Svf(sr)
    private val ladL = Ladder(sr)
    private val ladR = Ladder(sr)
    private val ph = DoubleArray(7)
    private val dt = DoubleArray(7)
    private val pl = DoubleArray(7)
    private val pr = DoubleArray(7)
    private var n = 1
    private var norm = 1.0
    private var stereo = false
    private var wave = 0
    private var phS = 0.0
    private var dtS = 0.0
    private var sub = 0.0
    private var phM = 0.0
    private var dtM = 0.0
    private var fmIndex = 0.0
    private var fmEnv = 0.0
    private var fmMul = 0.0
    private var env = 0.0
    private var stage = 0
    private var aInc = 0.0
    private var sus = 0.0
    private var dMul = 0.0
    private var rMul = 0.0
    private var gate = 0L
    private var fBase = 0.0
    private var fAmt = 0.0
    private var fEnv = 0.0
    private var fMul = 0.0
    private var res = 0.2
    private var ladder = false
    private var drive = 1.0
    private var ctr = 0
    private var level = 0.0
    // Synth-Baukasten: Oszillator 2/3, Rauschen, LFOs, Mod-Hüllkurve
    private var morph = 0.0
    private var morphCur = 0.0
    private var o2W = 0; private var o2L = 0.0; private var o2Dt = 0.0; private var o2Ph = 0.0
    private var o3W = 0; private var o3L = 0.0; private var o3Dt = 0.0; private var o3Ph = 0.0
    private var nz = 0.0
    private var fType = 0
    private var hasMod = false
    private val lRate = DoubleArray(2); private val lPh = DoubleArray(2); private val lVal = DoubleArray(2)
    private val lShape = IntArray(2); private val lTarget = IntArray(2); private val lAmt = DoubleArray(2)
    private var mEnv = 0.0; private var mUp = true; private var mAInc = 0.0; private var mDMul = 0.0
    private var mTarget = 0; private var mAmt = 0.0
    private var cutMul = 1.0
    private var fmDepth = 1.0
    private var ampT = 1.0; private var ampCur = 1.0
    private var panT = 0.0; private var panCur = 0.0
    private var pEnv = 0.0
    private var pAmt = 0.0
    private var pMulV = 1.0
    private var pRatio = 1.0
    private var post = 1.0
    // gezupfte Saite (Verzögerungsschleife)
    private val ks = DoubleArray(4096)
    private var ksW = 0
    private var ksLen = 100.0
    private var ksPrev = 0.0
    private var ksDecay = 0.996
    private var seed = 12345 + id * 7919
    // Klavier (Obertöne mit eigenem Ausklingen)
    private val pAmp = DoubleArray(7)
    private val pMul = DoubleArray(7)
    private var hammer = 0.0

    private fun rnd(): Double {
        seed = seed * 1664525 + 1013904223
        return (seed ushr 9) / 4194304.0 - 1.0
    }

    fun trigger(midi: Int, p: Preset, gateSamples: Double, tone: Double, vel: Double = 1.0) {
        // jede Note minimal verstimmt (wie bei analogen Oszillatoren) – macht Akkorde und Flächen lebendig
        val drift = if (p.wave == 5) 0.0 else rnd() * 2.5
        val f = 440.0 * Math.pow(2.0, (midi - 69 + drift / 100.0) / 12.0)
        val track = Math.pow(2.0, (midi - keyRef) / 12.0 * 0.33).coerceIn(0.5, 2.0)
        val bright = (0.7 + 0.3 * vel).coerceIn(0.6, 1.1)
        note = midi
        wave = p.wave
        n = if (p.wave == 4 || p.wave == 5) 1 else p.unison.coerceIn(1, 7)
        stereo = n > 1 && p.width > 0.0
        norm = 1.0 / Math.sqrt(n.toDouble())
        val fresh = !active
        for (u in 0 until n) {
            val x = if (n == 1) 0.0 else (u.toDouble() / (n - 1) - 0.5) * 2.0   // -1 .. 1
            dt[u] = f * (1.0 + x * p.detune) / sr
            // abwechselnd links/rechts verteilen
            val pan = if (n == 1) 0.0 else (if (u and 1 == 0) -1.0 else 1.0) * Math.abs(x) * p.width
            pl[u] = Math.sqrt(0.5 * (1.0 - pan))
            pr[u] = Math.sqrt(0.5 * (1.0 + pan))
            if (fresh) ph[u] = if (n == 1) 0.0 else 0.5 + rnd() * 0.5
        }
        if (wave == 4) {
            // Saite mit gefiltertem Rauschen "anzupfen"
            ksLen = (sr / f - 0.5).coerceIn(4.0, 4000.0)
            ksDecay = p.ksDecay
            val len = ksLen.toInt() + 2
            var lp = 0.0
            for (i in 0 until len) {
                lp += (rnd() - lp) * p.ksBright
                ks[(ksW - 1 - i) and 4095] = lp * (1.0 + (1.0 - p.ksBright) * 2.0)
            }
            ksPrev = 0.0
        }
        if (wave == 5) {
            // tiefe Töne klingen länger, hohe Obertöne verklingen schneller
            val base = 2.2 * Math.pow(2.0, (60 - midi) / 24.0)
            for (k in 0 until 7) {
                val h = k + 1
                val fk = f * h * Math.sqrt(1.0 + 0.0004 * h * h)
                dt[k] = fk / sr
                pAmp[k] = if (fk < sr * 0.45) Math.pow(h.toDouble(), -1.15) * (if (h == 2) 0.7 else 1.0) else 0.0
                pMul[k] = decayMul(base / (1.0 + 0.7 * k), sr)
                if (fresh) ph[k] = 0.0
            }
            hammer = 1.0
        }
        morph = p.morph; morphCur = p.morph
        o2W = p.o2Wave; o2L = p.o2Level; o2Dt = f * Math.pow(2.0, (p.o2Semi + p.o2Fine / 100.0) / 12.0) / sr
        o3W = p.o3Wave; o3L = p.o3Level; o3Dt = f * Math.pow(2.0, (p.o3Semi + p.o3Fine / 100.0) / 12.0) / sr
        nz = p.noise
        fType = p.fType
        lRate[0] = p.l1Rate; lShape[0] = p.l1Shape; lTarget[0] = p.l1Target; lAmt[0] = p.l1Amt
        lRate[1] = p.l2Rate; lShape[1] = p.l2Shape; lTarget[1] = p.l2Target; lAmt[1] = p.l2Amt
        mTarget = p.mTarget; mAmt = p.mAmt
        mAInc = 16.0 / (Math.max(p.mAttack, 0.001) * sr)
        mDMul = Math.pow(decayMul(Math.max(p.mDecay, 0.01), sr), 16.0)
        mEnv = 0.0; mUp = true
        hasMod = (lTarget[0] != 0 && lAmt[0] != 0.0) || (lTarget[1] != 0 && lAmt[1] != 0.0) || (mTarget != 0 && mAmt != 0.0)
        if (fresh) { lPh[0] = 0.0; lPh[1] = 0.25; lVal[0] = 0.0; lVal[1] = 0.0; o2Ph = 0.21; o3Ph = 0.63; ampCur = 1.0; panCur = 0.0 }
        cutMul = 1.0; fmDepth = 1.0; ampT = 1.0; panT = 0.0
        pAmt = p.pitchAmt
        pEnv = 1.0
        pMulV = Math.pow(decayMul(p.pitchDecay, sr), 16.0)
        pRatio = if (pAmt != 0.0) Math.pow(2.0, pAmt / 12.0) else 1.0
        post = p.post
        sub = p.sub
        dtS = f * 0.5 / sr
        dtM = f * p.fmRatio / sr
        fmIndex = p.fmIndex
        fmEnv = 1.0
        fmMul = decayMul(p.fmDecay, sr)
        if (fresh) { phS = 0.0; phM = 0.0; env = 0.0 }
        aInc = 1.0 / (p.attack * sr)
        sus = p.sustain
        dMul = decayMul(p.decay, sr)
        rMul = decayMul(p.release / 4.0, sr)
        gate = gateSamples.toLong()
        fBase = p.fBase * tone * track * (0.85 + 0.15 * bright)
        fAmt = p.fAmt * tone * track * bright
        snap = fresh
        fEnv = 1.0
        fMul = Math.pow(decayMul(p.fDecay, sr), 16.0)
        res = p.res
        ladder = p.ladder
        drive = p.drive
        ctr = 0
        level = p.level * vel
        stage = 1
        active = true
    }

    fun release() { if (active && stage != 3) stage = 3 }

    private fun blep(t: Double, d: Double): Double = when {
        t < d -> { val x = t / d; x + x - x * x - 1.0 }
        t > 1.0 - d -> { val x = (t - 1.0) / d; x * x + x + x + 1.0 }
        else -> 0.0
    }

    /** Einfache Wellenformen für Oszillator 2 und 3: Sägezahn, Rechteck, Sinus, Dreieck. */
    private fun oscW(w: Int, t: Double, d: Double): Double = when (w) {
        0 -> 2.0 * t - 1.0 - blep(t, d)
        1 -> {
            var t2 = t + 0.5
            if (t2 >= 1.0) t2 -= 1.0
            (if (t < 0.5) 1.0 else -1.0) + blep(t, d) - blep(t2, d)
        }
        2 -> sin(TWO_PI * t)
        else -> 1.0 - 4.0 * abs(t - 0.5)
    }

    fun next(): Double {
        if (!active) { outL = 0.0; outR = 0.0; return 0.0 }
        when (stage) {
            1 -> { env += aInc; if (env >= 1.0) { env = 1.0; stage = 2 } }
            2 -> env = sus + (env - sus) * dMul
            else -> { env *= rMul; if (env < 0.0004) { active = false; note = -1; outL = 0.0; outR = 0.0; return 0.0 } }
        }
        if (stage != 3 && --gate <= 0) stage = 3

        var l = 0.0
        var r = 0.0
        var mod = 0.0
        if (wave == 3) {
            mod = sin(TWO_PI * phM) * fmIndex * fmEnv * fmDepth
            phM += dtM * pRatio; if (phM >= 1.0) phM -= 1.0
            fmEnv *= fmMul
        }
        if (wave == 4) {
            var rp = ksW - ksLen
            if (rp < 0) rp += 4096.0
            val i = rp.toInt()
            val fr = rp - i
            val a = ks[i and 4095]
            val y = a + (ks[(i + 1) and 4095] - a) * fr
            ks[ksW] = (y + ksPrev) * 0.5 * ksDecay
            ksPrev = y
            ksW = (ksW + 1) and 4095
            l = y * 0.7; r = y * 0.7
        } else if (wave == 5) {
            var s = 0.0
            for (k in 0 until 7) {
                s += sin(TWO_PI * ph[k]) * pAmp[k]
                pAmp[k] *= pMul[k]
                var nt = ph[k] + dt[k]
                if (nt >= 1.0) nt -= 1.0
                ph[k] = nt
            }
            if (hammer > 1e-3) { s += rnd() * hammer * 0.25; hammer *= 0.997 }
            l = s * 0.35; r = s * 0.35
        } else for (u in 0 until n) {
            val t = ph[u]
            val d = dt[u] * pRatio
            val s = when (wave) {
                0 -> 2.0 * t - 1.0 - blep(t, d)
                1 -> {
                    var t2 = t + 0.5
                    if (t2 >= 1.0) t2 -= 1.0
                    (if (t < 0.5) 1.0 else -1.0) + blep(t, d) - blep(t2, d)
                }
                2 -> sin(TWO_PI * t)
                3 -> sin(TWO_PI * t + mod)
                7 -> {
                    // Morph: stufenlos von Sinus über Sägezahn zu Rechteck (wie eine Wavetable-Position)
                    val saw = 2.0 * t - 1.0 - blep(t, d)
                    if (morphCur < 0.5) { val a = morphCur * 2.0; sin(TWO_PI * t) * (1.0 - a) + saw * a }
                    else {
                        var t2 = t + 0.5
                        if (t2 >= 1.0) t2 -= 1.0
                        val sq = (if (t < 0.5) 1.0 else -1.0) + blep(t, d) - blep(t2, d)
                        val a = (morphCur - 0.5) * 2.0
                        saw * (1.0 - a) + sq * a
                    }
                }
                else -> rnd()
            }
            l += s * pl[u]; r += s * pr[u]
            var nt = t + d
            if (nt >= 1.0) nt -= 1.0
            ph[u] = nt
        }
        if (wave < 4 || wave >= 6) { l *= norm * 1.414; r *= norm * 1.414 }
        if (wave != 4 && wave != 5) {
            if (o2L > 0.0) {
                val d = o2Dt * pRatio
                val s = oscW(o2W, o2Ph, d) * o2L
                l += s; r += s
                o2Ph += d; if (o2Ph >= 1.0) o2Ph -= 1.0
            }
            if (o3L > 0.0) {
                val d = o3Dt * pRatio
                val s = oscW(o3W, o3Ph, d) * o3L
                l += s; r += s
                o3Ph += d; if (o3Ph >= 1.0) o3Ph -= 1.0
            }
            if (nz > 0.0) { val s = rnd() * nz; l += s; r += s }
        }
        if (sub > 0.0) {
            val s = sin(TWO_PI * phS) * sub
            l += s; r += s
            phS += dtS * pRatio; if (phS >= 1.0) phS -= 1.0
        }
        if (--ctr <= 0) {
            ctr = 16
            var modSemi = 0.0
            if (hasMod) {
                // LFOs und Mod-Hüllkurve auswerten und auf ihre Ziele verteilen
                var cutOct = 0.0
                var amp = 1.0
                var mo = morph
                var pan = 0.0
                var fm = 1.0
                for (k in 0 until 3) {
                    val target: Int
                    val amt: Double
                    val bi: Double          // Wert -1 .. 1
                    if (k < 2) {
                        lPh[k] += lRate[k] * 16.0 / sr
                        if (lPh[k] >= 1.0) { lPh[k] -= Math.floor(lPh[k]); if (lShape[k] == 4) lVal[k] = rnd() }
                        val x = lPh[k]
                        bi = when (lShape[k]) {
                            0 -> sin(TWO_PI * x)
                            1 -> 1.0 - 4.0 * abs(x - 0.5)
                            2 -> 2.0 * x - 1.0
                            3 -> if (x < 0.5) 1.0 else -1.0
                            else -> lVal[k]
                        }
                        target = lTarget[k]; amt = lAmt[k]
                    } else {
                        if (mUp) { mEnv += mAInc; if (mEnv >= 1.0) { mEnv = 1.0; mUp = false } } else mEnv *= mDMul
                        bi = mEnv; target = mTarget; amt = mAmt
                    }
                    if (target == 0 || amt == 0.0) continue
                    when (target) {
                        1 -> cutOct += amt * bi * 4.0
                        2 -> modSemi += amt * amt * amt * bi * 12.0
                        3 -> amp *= 1.0 - abs(amt) * (1.0 - (if (k < 2) 0.5 + 0.5 * bi else bi))
                        4 -> mo += amt * bi * 0.5
                        5 -> pan += amt * bi
                        else -> fm *= Math.max(0.0, 1.0 + amt * bi)
                    }
                }
                cutMul = Math.pow(2.0, cutOct)
                ampT = amp
                morphCur = mo.coerceIn(0.0, 1.0)
                panT = pan.coerceIn(-1.0, 1.0)
                fmDepth = fm
            }
            val fc = ((fBase + fAmt * fEnv) * cutMul).coerceIn(30.0, 18000.0)
            if (snap) {
                snap = false
                if (ladder && fType == 0) { ladL.set(fc, res); ladR.set(fc, res) }
                else { val q = 0.6 + res * 6.0; svfL.set(fc, q); svfR.set(fc, q) }
            } else if (ladder && fType == 0) { ladL.glide(fc, res, 16); if (stereo) ladR.glide(fc, res, 16) }
            else { val q = 0.6 + res * 6.0; svfL.glide(fc, q, 16); if (stereo) svfR.glide(fc, q, 16) }
            fEnv *= fMul
            if (pAmt != 0.0) pEnv *= pMulV
            val semis = pAmt * pEnv + modSemi
            pRatio = if (semis != 0.0) Math.pow(2.0, semis / 12.0) else 1.0
        }
        ampCur += (ampT - ampCur) * 0.02
        panCur += (panT - panCur) * 0.02
        val g = env * level * ampCur
        val gL = if (panCur > 0.0) 1.0 - panCur else 1.0
        val gR = if (panCur < 0.0) 1.0 + panCur else 1.0
        if (stereo) {
            if (ladder && fType == 0) { l = ladL.lp(l, drive); r = ladR.lp(r, drive) }
            else when (fType) { 1 -> { l = svfL.bp(l); r = svfR.bp(r) }; 2 -> { l = svfL.hp(l); r = svfR.hp(r) }; else -> { l = svfL.lp(l); r = svfR.lp(r) } }
            if (post > 1.0) { l = sat(l * post); r = sat(r * post) }
            outL = l * g * gL; outR = r * g * gR
        } else {
            val m = (l + r) * 0.5
            var y = if (ladder && fType == 0) ladL.lp(m, drive) else when (fType) { 1 -> svfL.bp(m); 2 -> svfL.hp(m); else -> svfL.lp(m) }
            if (post > 1.0) y = sat(y * post)
            y *= g
            outL = y * gL; outR = y * gR
        }
        return (outL + outR) * 0.5
    }
}

/** Stereo-Chorus: macht Flächen breiter und lebendiger. */
internal class Chorus(private val sr: Double) {
    private val n = 4096
    private val bl = DoubleArray(n)
    private val br = DoubleArray(n)
    private var w = 0
    private var ph = 0.0
    var outL = 0.0
    var outR = 0.0

    private fun tap(buf: DoubleArray, delay: Double): Double {
        var pos = w - delay
        if (pos < 0) pos += n
        val i = pos.toInt()
        val fr = pos - i
        val a = buf[i and (n - 1)]
        val b = buf[(i + 1) and (n - 1)]
        return a + (b - a) * fr
    }

    fun process(l: Double, r: Double) {
        bl[w] = l; br[w] = r
        ph += 0.55 / sr
        if (ph >= 1.0) ph -= 1.0
        val m1 = sin(TWO_PI * ph)
        val m2 = sin(TWO_PI * ph + 2.1)
        val base = 0.014 * sr
        val depth = 0.004 * sr
        outL = l * 0.75 + tap(bl, base + depth * m1) * 0.55
        outR = r * 0.75 + tap(br, base + depth * m2) * 0.55
        w = (w + 1) and (n - 1)
    }
}

/**
 * Plugin-Kette einer Spur (Stereo): Low-Cut, Kompressor, Chorus, Phaser, Bitcrusher, Gate,
 * Stereo-Breite, Tremolo. Jedes Plugin hat eine Stärke 0..1 und ist bei 0 ausgeschaltet.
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

    fun setup(v: FloatArray) {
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
        if (comp > 0.0) {
            val pk = Math.max(Math.abs(l), Math.abs(r))
            env += (pk - env) * (if (pk > env) attack else release)
            val thr = 0.25 - comp * 0.17
            var g = 1.0 + comp * 1.4
            if (env > thr) g *= (thr + (env - thr) / (1.0 + comp * 7.0)) / env
            l *= g; r *= g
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

/** Namen der One-Shots (Index 0 = keiner). */
object OneShots {
    val NAMES = arrayOf(
        "Kein", "Einschlag", "Crash-Becken", "Downlifter", "Rausch-Riser", "Sub-Drop",
        "Laser", "Rückwärts-Becken", "Rave-Horn", "Tom-Wirbel", "Hall-Clap", "Rausch-Stoß"
    )
}

/** Ein einmalig abgefeuerter Effekt-Klang (One-Shot), komplett berechnet. */
internal class OneShot(private val sr: Double, private val noise: Noise) {
    var active = false
        private set
    /** Wie viel davon in den Hall geht. */
    var rev = 0.25
        private set
    private val f = Svf(sr)
    private var type = 0
    private var t = 0
    private var len = 1
    private var ph = 0.0
    private var ph2 = 0.0

    /** barSamples = Länge eines Takts, damit Riser und Wirbel zum Tempo passen. */
    fun trig(kind: Int, barSamples: Double) {
        type = kind
        t = 0; ph = 0.0; ph2 = 0.0
        len = when (kind) {
            1 -> (sr * 2.5).toInt()
            2 -> (sr * 3.0).toInt()
            3, 4 -> barSamples.toInt()
            5 -> (sr * 1.2).toInt()
            6 -> (sr * 0.25).toInt()
            7 -> (barSamples / 2).toInt()
            8 -> (sr * 0.6).toInt()
            9 -> (barSamples / 4).toInt()
            10 -> (sr * 0.5).toInt()
            else -> (sr * 0.35).toInt()
        }.coerceAtLeast(64)
        rev = when (kind) { 10 -> 0.9; 2, 7 -> 0.35; 6, 9 -> 0.3; else -> 0.25 }
        when (kind) {
            1, 2, 7 -> f.set(6000.0, 0.8)
            8 -> f.set(2600.0, 1.0)
            10 -> f.set(1400.0, 1.5)
            11 -> f.set(2000.0, 1.2)
        }
        active = true
    }

    fun next(): Double {
        if (!active) return 0.0
        val x = t.toDouble() / len            // 0 .. 1
        val ts = t / sr                       // Sekunden
        val s: Double = when (type) {
            1 -> {
                val e = exp(-ts / 0.35)
                ph += (38.0 + 30.0 * e) / sr; if (ph >= 1.0) ph -= 1.0
                sin(TWO_PI * ph) * e * 0.55 + f.hp(noise.next()) * exp(-ts / 0.7) * 0.18
            }
            2 -> f.hp(noise.next()) * exp(-ts / 0.9) * 0.3
            3 -> {
                if (t and 31 == 0) f.set(8000.0 * Math.pow(2.0, -x * 4.5), 2.0)
                f.bp(noise.next()) * Math.pow(1.0 - x, 1.5) * 0.4
            }
            4 -> {
                if (t and 31 == 0) f.set(300.0 * Math.pow(2.0, x * 4.5), 2.0)
                f.bp(noise.next()) * x * x * 0.35
            }
            5 -> {
                ph += 120.0 * Math.pow(2.0, -x * 2.0) / sr; if (ph >= 1.0) ph -= 1.0
                sin(TWO_PI * ph) * (1.0 - x) * 0.6
            }
            6 -> {
                ph += 3000.0 * Math.pow(2.0, -x * 4.0) / sr; if (ph >= 1.0) ph -= 1.0
                sin(TWO_PI * ph) * (1.0 - x) * 0.3
            }
            7 -> f.hp(noise.next()) * exp((x - 1.0) * 5.0) * 0.32
            8 -> {
                val bend = 1.0 - 0.06 * x
                ph += 220.0 * bend / sr; if (ph >= 1.0) ph -= 1.0
                ph2 += 330.0 * bend / sr; if (ph2 >= 1.0) ph2 -= 1.0
                f.lp((2.0 * ph - 1.0) + (2.0 * ph2 - 1.0)) * Math.sqrt(1.0 - x) * 0.22
            }
            9 -> {
                val seg = (x * 4.0).toInt().coerceIn(0, 3)
                val tl = (x * 4.0 - seg) * len / 4.0 / sr
                val fr = doubleArrayOf(200.0, 160.0, 130.0, 100.0)[seg] * (1.0 + 0.5 * exp(-tl / 0.01))
                ph += fr / sr; if (ph >= 1.0) ph -= 1.0
                sin(TWO_PI * ph) * exp(-tl / 0.09) * 0.6
            }
            10 -> {
                val env = if (ts < 0.032) exp(-(ts % 0.0107) / 0.0035) else exp(-(ts - 0.032) / 0.12)
                f.bp(noise.next()) * env * 0.9
            }
            else -> f.bp(noise.next()) * exp(-ts / 0.07) * 0.8
        }
        if (++t >= len) active = false
        // kurzes Ausblenden am Ende gegen Knackser
        val tail = len - t
        return if (tail < 200) s * tail / 200.0 else s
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

    fun setTime(samples: Int) { d = samples.coerceIn(64, n - 1) }

    fun process(x: Double) {
        var r = w - d
        if (r < 0) r += n
        val a = bl[r]
        val b = br[r]
        lpL += (a - lpL) * 0.45
        lpR += (b - lpR) * 0.45
        bl[w] = x + lpR * 0.45
        br[w] = lpL * 0.45
        if (++w >= n) w = 0
        outL = a; outR = b
    }
}

/** Hall nach dem Freeverb-Prinzip (8 Kammfilter + 4 Allpässe je Seite). */
internal class Reverb(sr: Int = 44100) {
    private val k = sr / 44100.0
    private val combLen = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617).map { (it * k).toInt() }
    private val apLen = intArrayOf(556, 441, 341, 225).map { (it * k).toInt() }
    private val spread = (23 * k).toInt()
    private val cL = Array(8) { DoubleArray(combLen[it]) }
    private val cR = Array(8) { DoubleArray(combLen[it] + spread) }
    private val aL = Array(4) { DoubleArray(apLen[it]) }
    private val aR = Array(4) { DoubleArray(apLen[it] + spread) }
    // Vorverzögerung und Tiefensperre: der Hall bleibt klar und matscht nicht im Bass
    private val pre = DoubleArray((sr * 0.018).toInt())
    private var preI = 0
    private var hpState = 0.0
    private val hpA = 1.0 - exp(-TWO_PI * 180.0 / sr)
    private val ciL = IntArray(8)
    private val ciR = IntArray(8)
    private val aiL = IntArray(4)
    private val aiR = IntArray(4)
    private val stL = DoubleArray(8)
    private val stR = DoubleArray(8)
    var feedback = 0.84
    private var dampK = Math.pow(0.3, 1.0 / k)
    var damp = 0.3
        set(v) { if (v == field) return; field = v; dampK = Math.pow(v.coerceIn(0.01, 0.95), 1.0 / k) }
    var outL = 0.0
    var outR = 0.0
    private val d1 = DoubleArray((142 * k).toInt())
    private val d2 = DoubleArray((107 * k).toInt())
    private var d1i = 0
    private var d2i = 0

    fun process(x: Double) {
        hpState += hpA * (x - hpState)
        val delayed = pre[preI]
        pre[preI] = (x - hpState) * 0.03
        if (++preI >= pre.size) preI = 0
        // zwei kurze Allpässe verwischen den Einsatz, bevor er in die Hallschleifen geht
        var inp = delayed
        var o1 = d1[d1i]
        var w1 = inp + o1 * 0.55
        d1[d1i] = w1; inp = o1 - w1 * 0.55
        if (++d1i >= d1.size) d1i = 0
        o1 = d2[d2i]
        w1 = inp + o1 * 0.55
        d2[d2i] = w1; inp = o1 - w1 * 0.55
        if (++d2i >= d2.size) d2i = 0
        var l = 0.0
        var r = 0.0
        for (i in 0 until 8) {
            val bl = cL[i]; var j = ciL[i]
            val o = bl[j]
            stL[i] = o * (1.0 - dampK) + stL[i] * dampK
            bl[j] = inp + stL[i] * feedback
            if (++j >= bl.size) j = 0
            ciL[i] = j
            l += o

            val br = cR[i]; var m = ciR[i]
            val o2 = br[m]
            stR[i] = o2 * (1.0 - dampK) + stR[i] * dampK
            br[m] = inp + stR[i] * feedback
            if (++m >= br.size) m = 0
            ciR[i] = m
            r += o2
        }
        for (i in 0 until 4) {
            val bl = aL[i]; var j = aiL[i]
            val o = bl[j]
            bl[j] = l + o * 0.5
            l = o - l
            if (++j >= bl.size) j = 0
            aiL[i] = j

            val br = aR[i]; var m = aiR[i]
            val o2 = br[m]
            br[m] = r + o2 * 0.5
            r = o2 - r
            if (++m >= br.size) m = 0
            aiR[i] = m
        }
        outL = l; outR = r
    }
}

/** Tonhöhen-Verschieber für die Stimme: zwei überblendete Lesezeiger auf einer Verzögerung. */
internal class PitchShifter {
    private val n = 8192
    private val buf = DoubleArray(n)
    private var w = 0
    private var phase = 0.0
    private val win = 2048.0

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
