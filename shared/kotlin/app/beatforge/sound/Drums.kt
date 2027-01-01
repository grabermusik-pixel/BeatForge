package app.beatforge.sound

import kotlin.math.exp
import kotlin.math.sin

/** Ein Klang für ein Drum-Pad. Gespeichert wird der Name, damit die Liste später wachsen kann. */
class DrumSound internal constructor(val name: String, val cat: Int, internal val type: Int, internal val a: Int)

object DrumSounds {
    const val KICK = 0
    const val CLAP = 1
    const val SNARE = 2
    const val HAT = 3
    const val OPEN = 4
    const val PERC = 5
    const val CYMBAL = 6
    const val FX = 7
    val CATS = arrayOf("Kick", "Clap", "Snare", "Hi-Hat", "Open Hat", "Percussion", "Becken", "Übergang")

    val ALL: List<DrumSound> = buildList {
        fun group(cat: Int, type: Int, vararg names: String) = names.forEachIndexed { i, n -> add(DrumSound(n, cat, type, i)) }
        group(KICK, KICK, "Kick House", "Kick Techno", "Kick Weich", "Kick 909", "Kick 808", "Kick Hart", "Kick Minimal", "Kick Deep", "Kick Trance", "Kick Rumble")
        group(CLAP, CLAP, "Clap House", "Clap Techno", "Clap Weit", "Clap 909", "Clap 808", "Clap Kurz", "Snap")
        group(SNARE, SNARE, "Snare 909", "Snare 808", "Snare Akustisch", "Snare Trance", "Snare Trocken", "Rimshot")
        group(HAT, HAT, "Hat House", "Hat Techno", "Hat Weich", "Hat 909", "Hat 808", "Hat Hart", "Hat Minimal")
        group(OPEN, OPEN, "Open House", "Open Techno", "Open Weich", "Open 909", "Open 808", "Open Hart", "Open Minimal")
        group(PERC, PERC, "Conga", "Bongo", "Glocke", "Tom", "Cowbell", "Clave", "Shaker", "Tamburin", "Woodblock", "Zap", "Kick-Echo")
        group(CYMBAL, CYMBAL, "Ride", "Ride Hell", "Crash", "Crash Dunkel")
        group(FX, FX, "Riser Rauschen", "Riser Ton", "Einschlag", "Crash-Einsatz", "Downlifter", "Sub-Drop", "Rückwärts-Becken", "Tom-Wirbel", "Snare-Wirbel", "Laser", "Rave-Horn", "Hall-Clap", "Rausch-Stoß")
    }
    private val byName = ALL.associateBy { it.name }
    fun index(name: String): Int = ALL.indexOf(byName[name] ?: ALL[0])
    fun get(i: Int): DrumSound = ALL[i.coerceIn(0, ALL.size - 1)]
    fun inCat(cat: Int): List<DrumSound> = ALL.filter { it.cat == cat }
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
    private var tail = 0.0        // Nachhall-Grollen (Rumble)
    private var tailEnv = 0.0
    private var tailMul = 0.0
    private var lp = 0.0
    private var lp2 = 0.0
    val active: Boolean get() = amp >= 1e-4 || tailEnv >= 1e-3

    private fun set(end: Double, amt: Double, punch: Double, pd: Double, ad: Double, dr: Double, lv: Double, ck: Double, hd: Double) {
        fEnd = end; fAmt = amt; fPunch = punch; pMul = decayMul(pd, sr); aTau = ad; drive = dr; level = lv; clickAmt = ck; hold = (sr * hd).toInt()
    }
    private var aTau = 0.2

    fun trig(kit: Int, vel: Double, tune: Double, decay: Double) {
        tail = 0.0
        when (kit) {
            0 -> set(49.0, 95.0, 260.0, 0.045, 0.19, 1.5, 0.82, 0.25, 0.03)
            1 -> set(46.0, 130.0, 420.0, 0.035, 0.24, 3.2, 0.72, 0.4, 0.05)
            2 -> set(42.0, 55.0, 60.0, 0.06, 0.30, 1.0, 0.65, 0.05, 0.0)
            3 -> set(52.0, 85.0, 520.0, 0.03, 0.15, 2.2, 0.78, 0.6, 0.04)
            4 -> set(44.0, 35.0, 90.0, 0.05, 0.55, 1.2, 0.8, 0.1, 0.0)
            5 -> set(47.0, 190.0, 650.0, 0.04, 0.30, 6.0, 0.62, 0.5, 0.07)
            6 -> set(50.0, 70.0, 200.0, 0.025, 0.11, 1.4, 0.8, 0.2, 0.02)
            7 -> set(44.0, 62.0, 140.0, 0.055, 0.26, 1.3, 0.84, 0.1, 0.03)
            8 -> set(50.0, 150.0, 800.0, 0.028, 0.20, 2.6, 0.74, 0.7, 0.045)
            else -> { set(45.0, 120.0, 380.0, 0.035, 0.20, 2.8, 0.7, 0.35, 0.045); tail = 0.42 }
        }
        val tm = Math.pow(2.0, tune / 12.0)
        fEnd *= tm; fAmt *= tm; fPunch *= tm
        aMul = decayMul(aTau * decay, sr); hold = (hold * decay.coerceAtMost(1.5)).toInt()
        p2Mul = decayMul(0.006, sr)
        clickMul = decayMul(0.0015, sr)
        // leiser Anschlag ist auch weicher: weniger Klick und weniger Sättigung
        level *= 0.35 + 0.65 * vel
        clickAmt *= 0.4 + 0.6 * vel
        phase = 0.0; amp = 1.0; pEnv = 1.0; pEnv2 = 1.0; click = 1.0
        if (tail > 0.0) { tailEnv = 1.0; tailMul = decayMul(0.16 * decay, sr) }
    }

    fun next(): Double {
        var out = 0.0
        if (amp >= 1e-4) {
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
            out = sat(s * drive) * level
        }
        if (tailEnv >= 1e-3) {
            lp += (noise.next() - lp) * 0.012
            lp2 += (lp - lp2) * 0.012
            out += sat(lp2 * 14.0) * tailEnv * (1.0 - amp) * tail * level
            tailEnv *= tailMul
        }
        return out
    }
}

/** Clap: Rauschen durch zwei Bandpässe mit mehreren kurzen Schlägen und Ausklang. */
internal class Clap(private val sr: Double, private val noise: Noise) {
    private val f1 = Svf(sr)
    private val f2 = Svf(sr)
    private var t = 0
    var active = false; private set
    private var level = 0.0
    private var tau = 0.11
    private var gap = 0.0107
    private var hands = 0.032

    fun trig(kit: Int, vel: Double, tune: Double, decay: Double, vary: Double) {
        t = 0; active = true
        level = vel
        val tm = Math.pow(2.0, tune / 12.0)
        gap = 0.0107 * (1.0 + noise.next() * 0.07 * vary)       // mehrere Hände treffen nie exakt gleich
        hands = if (kit == 6) 0.008 else 0.032
        if (kit == 6) { f1.set(1900.0 * tm, 2.6); f2.set(3400.0 * tm, 2.0); level *= 1.2 } else { f1.set(1150.0 * tm, 1.6); f2.set(2600.0 * tm, 1.2) }
        tau = decay * when (kit) { 0 -> 0.13; 1 -> 0.08; 2 -> 0.22; 3 -> 0.10; 4 -> 0.17; 5 -> 0.05; else -> 0.045 }
    }

    fun next(): Double {
        if (!active) return 0.0
        val ts = t / sr
        val env = if (ts < hands) exp(-(ts % gap) / 0.0035) else exp(-(ts - hands) / tau)
        t++
        if (ts > hands + 7 * tau) active = false
        val n = noise.next()
        return (f1.bp(n) + f2.bp(n) * 0.6) * env * level
    }
}

/** Snare: zwei Fell-Töne mit Tonhöhen-Abfall, dazu Teppich-Rauschen in zwei Bändern. */
internal class Snare(private val sr: Double, private val noise: Noise) {
    private val hp = Svf(sr)
    private val bp = Svf(sr)
    private var p1 = 0.0; private var p2 = 0.0
    private var f = 190.0; private var ratio = 1.6
    private var body = 0.0; private var bMul = 0.0
    private var wire = 0.0; private var wMul = 0.0
    private var bend = 0.0; private var bendMul = 0.0
    private var bAmt = 0.5; private var wAmt = 0.5
    private var snap = 0.0; private var snapMul = 0.0
    private var level = 0.0; private var drive = 1.0
    val active: Boolean get() = body > 1e-4 || wire > 1e-4

    private fun set(freq: Double, r: Double, bd: Double, wd: Double, ba: Double, wa: Double, hpHz: Double, bpHz: Double, dr: Double) {
        f = freq; ratio = r; bTau = bd; wTau = wd; bAmt = ba; wAmt = wa; hpF = hpHz; bpF = bpHz; drive = dr
    }
    private var bTau = 0.1; private var wTau = 0.1; private var hpF = 2000.0; private var bpF = 4000.0

    fun trig(kit: Int, vel: Double, tune: Double, decay: Double, vary: Double) {
        when (kit) {
            0 -> set(185.0, 1.78, 0.085, 0.13, 0.55, 0.62, 1800.0, 5200.0, 1.6)
            1 -> set(168.0, 1.98, 0.12, 0.09, 0.6, 0.42, 2400.0, 6000.0, 1.1)
            2 -> set(205.0, 1.59, 0.07, 0.19, 0.42, 0.6, 1400.0, 3800.0, 1.3)
            3 -> set(215.0, 1.5, 0.09, 0.24, 0.45, 0.75, 1500.0, 4600.0, 2.2)
            4 -> set(230.0, 1.62, 0.045, 0.055, 0.6, 0.5, 2200.0, 5200.0, 1.8)
            else -> set(760.0, 1.72, 0.028, 0.012, 0.75, 0.25, 3500.0, 5000.0, 1.4)
        }
        val tm = Math.pow(2.0, tune / 12.0) * (1.0 + noise.next() * 0.008 * vary)
        f *= tm
        hp.set(hpF * Math.sqrt(tm), 0.8); bp.set(bpF * Math.sqrt(tm), 1.0)
        bMul = decayMul(bTau * decay, sr); wMul = decayMul(wTau * decay, sr)
        bend = 0.9; bendMul = decayMul(0.009, sr); snap = 1.0; snapMul = decayMul(0.002, sr)
        body = 1.0; wire = 1.0; p1 = 0.0; p2 = 0.0
        level = 0.75 * vel
    }

    fun next(): Double {
        if (!active) return 0.0
        val w = f * (1.0 + bend) / sr
        p1 += w; if (p1 >= 1.0) p1 -= 1.0
        p2 += w * ratio; if (p2 >= 1.0) p2 -= 1.0
        val n = noise.next()
        val tone = (sin(TWO_PI * p1) + sin(TWO_PI * p2) * 0.55 * body) * body * bAmt
        val rattle = (hp.hp(n) * 0.55 + bp.bp(n) * 0.9) * wire * wAmt
        val y = sat((tone + rattle + n * snap * 0.25) * drive) * level
        body *= bMul; wire *= wMul; bend *= bendMul; snap *= snapMul
        return y
    }
}

/** Hi-Hat und Becken: sechs verstimmte Rechteck-Oszillatoren (metallisch) plus Rauschen, hochpassgefiltert. */
internal class Hat(private val sr: Double, private val noise: Noise) {
    private val hp = Svf(sr)
    private val bp = Svf(sr)
    private val ph = DoubleArray(6)
    private var env = 0.0
    private var mul = 0.0
    private var env2 = 0.0
    private var mul2 = 0.0
    private var level = 0.0
    private var tune = 1.0
    private var metal = 0.12
    private var hiss = 0.55
    private var mix2 = 0.0
    val active: Boolean get() = env >= 1e-4

    fun trig(kind: Int, kit: Int, vel: Double, tuneSt: Double, decay: Double, vary: Double) {
        val tm = Math.pow(2.0, tuneSt / 12.0) * (1.0 + noise.next() * 0.012 * vary)
        var tau: Double
        mix2 = 0.0; env2 = 0.0
        when (kind) {
            DrumSounds.CYMBAL -> {
                // Becken: kurzer heller Anschlag und langer Ausklang
                tau = when (kit) { 0 -> 0.55; 1 -> 0.4; 2 -> 1.1; else -> 1.5 }
                tune = when (kit) { 0 -> 1.25; 1 -> 1.6; 2 -> 1.05; else -> 0.8 }
                metal = if (kit < 2) 0.2 else 0.11; hiss = if (kit < 2) 0.22 else 0.7
                hp.set((if (kit == 3) 3800.0 else if (kit == 2) 5200.0 else 6400.0) * tm, 0.8); bp.set(8500.0 * tm, 1.0)
                level = (if (kit < 2) 0.34 else 0.5)
                mix2 = 0.6; env2 = 1.0; mul2 = decayMul(0.03, sr)
            }
            else -> {
                val open = kind == DrumSounds.OPEN
                tau = if (open) (when (kit) { 2 -> 0.45; 3 -> 0.26; 4 -> 0.32; 5 -> 0.14; 6 -> 0.10; else -> 0.20 })
                else (when (kit) { 1, 5 -> 0.024; 4 -> 0.045; 6 -> 0.018; else -> 0.034 })
                tune = when (kit) { 1 -> 1.9; 2 -> 1.4; 3 -> 1.75; 4 -> 1.3; 5 -> 2.1; 6 -> 2.0; else -> 1.65 }
                metal = 0.12; hiss = 0.55
                hp.set(7200.0 * tm, 0.9); bp.set(10500.0 * tm, 1.2)
                level = 0.55 * (if (kit == 2) 0.6 else 1.0)
            }
        }
        tune *= tm
        tau *= decay * (1.0 + noise.next() * 0.18 * vary) * (0.75 + 0.25 * vel)      // leise Schläge sind auch kürzer
        mul = decayMul(tau, sr)
        env = 1.0
        level *= vel
    }

    fun choke() { mul = decayMul(0.004, sr) }

    fun next(): Double {
        if (env < 1e-4) return 0.0
        var m = 0.0
        for (i in 0 until 6) {
            ph[i] += FREQS[i] * tune * 8.0 / sr
            if (ph[i] >= 1.0) ph[i] -= 1.0
            m += if (ph[i] < 0.5) 1.0 else -1.0
        }
        val x = m * metal + noise.next() * hiss
        val s = (hp.hp(x) + bp.bp(x) * 0.5) * (env + env2 * mix2) * level
        env *= mul; env2 *= mul2
        return s
    }

    private companion object { val FREQS = doubleArrayOf(263.0, 400.0, 421.0, 474.0, 587.0, 845.0) }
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
    private var dec = 1.0
    val active: Boolean get() = env >= 1e-4 || nEnv >= 1e-4 && nAmt > 0.0

    private fun set(f: Double, r: Double, decay: Double, b: Double, toneAmt: Double, overAmt: Double, sq: Boolean, noiseAmt: Double, noiseDecay: Double, noiseHz: Double) {
        freq = f; ratio = r; mul = decayMul(decay * dec, sr); bend = b; tone = toneAmt; over = overAmt; square = sq
        nAmt = noiseAmt; nMul = decayMul(noiseDecay * dec, sr); nf.set(noiseHz, 0.8)
    }

    fun trig(type: Int, vel: Double, tune: Double, decay: Double, vary: Double) {
        dec = decay
        when (type) {
            0 -> set(330.0, 1.48, 0.09, 0.35, 1.0, 0.35, false, 0.5, 0.004, 3000.0)     // Conga
            1 -> set(520.0, 1.52, 0.055, 0.3, 1.0, 0.3, false, 0.45, 0.003, 3600.0)     // Bongo
            2 -> set(660.0, 2.76, 0.4, 0.0, 1.0, 0.35, false, 0.1, 0.004, 4000.0)       // Glocke
            3 -> set(130.0, 1.5, 0.22, 0.9, 1.0, 0.15, false, 0.2, 0.006, 1500.0)       // Tom
            4 -> set(545.0, 1.48, 0.12, 0.0, 0.7, 0.9, true, 0.0, 0.004, 4000.0)        // Cowbell
            5 -> set(2450.0, 2.0, 0.03, 0.0, 1.0, 0.1, false, 0.1, 0.002, 5000.0)       // Clave
            6 -> set(400.0, 1.0, 0.05, 0.0, 0.0, 0.0, false, 1.0, 0.045, 7500.0)        // Shaker
            7 -> set(6200.0, 1.31, 0.09, 0.0, 0.12, 0.12, true, 0.9, 0.07, 8200.0)      // Tamburin
            8 -> set(1050.0, 1.62, 0.028, 0.1, 1.0, 0.4, false, 0.2, 0.002, 4500.0)     // Woodblock
            9 -> set(1200.0, 1.9, 0.02, 2.0, 1.0, 0.2, false, 0.0, 0.004, 4000.0)       // Zap
            else -> set(72.0, 1.0, 0.16, 0.5, 0.8, 0.0, false, 0.0, 0.004, 400.0)       // Kick-Echo
        }
        bMul = decayMul(if (type == 9) 0.03 else 0.012, sr)
        nEnv = 1.0
        env = 1.0; phase = 0.0; phase2 = 0.0
        freq *= Math.pow(2.0, tune / 12.0) * (1.0 + noise.next() * 0.008 * vary)
        level = 0.6 * vel
    }

    fun next(): Double {
        if (!active) return 0.0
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

/** Übergangs-Effekte. Riser, Wirbel und Rückwärts-Becken dauern genau so lange wie ihre Note. */
internal class Transition(private val sr: Double, private val noise: Noise) {
    var active = false; private set
    private val f = Svf(sr)
    private val f2 = Svf(sr)
    private var type = 0
    private var t = 0
    private var len = 1
    private var ph = 0.0
    private var ph2 = 0.0
    private var level = 1.0
    private var tm = 1.0
    private var beat = 0.0
    private var hit = 0.0

    fun trig(kind: Int, vel: Double, tune: Double, decay: Double, noteSamples: Double, beatSamples: Double) {
        type = kind; t = 0; ph = 0.0; ph2 = 0.25; level = vel; hit = 0.0
        tm = Math.pow(2.0, tune / 12.0); beat = beatSamples
        val long = Math.max(noteSamples, beatSamples)
        len = when (kind) {
            0, 1, 6, 7, 8 -> long
            2 -> sr * 2.5 * decay
            3 -> sr * 3.0 * decay
            4 -> Math.max(noteSamples, beatSamples * 4) * decay
            5 -> sr * 1.2 * decay
            9 -> sr * 0.25 * decay
            10 -> sr * 0.6 * decay
            11 -> sr * 0.5 * decay
            else -> sr * 0.35 * decay
        }.toInt().coerceAtLeast(64)
        when (kind) {
            2, 3, 6 -> f.set(6000.0 * tm, 0.8)
            8 -> { f.set(1800.0 * tm, 0.8); f2.set(4600.0 * tm, 1.0) }
            10 -> f.set(2600.0 * tm, 1.0)
            11 -> f.set(1400.0 * tm, 1.5)
            12 -> f.set(2000.0 * tm, 1.2)
        }
        active = true
    }

    fun stop() { if (active && len - t > 400) len = t + 400 }

    fun next(): Double {
        if (!active) return 0.0
        val x = t.toDouble() / len            // 0 .. 1
        val ts = t / sr                       // Sekunden
        val s: Double = when (type) {
            0 -> {
                if (t and 31 == 0) f.set(260.0 * tm * Math.pow(2.0, x * 5.0), 1.6)
                f.bp(noise.next()) * (0.08 + 0.92 * x * x) * 0.42
            }
            1 -> {
                // ansteigender Ton über zwei Oktaven mit Oktav-Schwebung
                val fr = 110.0 * tm * Math.pow(2.0, x * 2.0)
                ph += fr / sr; if (ph >= 1.0) ph -= 1.0
                ph2 += fr * 2.006 / sr; if (ph2 >= 1.0) ph2 -= 1.0
                if (t and 31 == 0) f.set(400.0 * Math.pow(2.0, x * 4.2), 1.2)
                f.lp((2.0 * ph - 1.0) * 0.6 + (2.0 * ph2 - 1.0) * 0.5) * (0.1 + 0.9 * x * x) * 0.2
            }
            2 -> {
                val e = exp(-ts / 0.35)
                ph += (38.0 + 30.0 * e) * tm / sr; if (ph >= 1.0) ph -= 1.0
                sin(TWO_PI * ph) * e * 0.55 + f.hp(noise.next()) * exp(-ts / 0.7) * 0.18
            }
            3 -> f.hp(noise.next()) * exp(-ts / 0.9) * 0.3
            4 -> {
                if (t and 31 == 0) f.set(8000.0 * tm * Math.pow(2.0, -x * 4.5), 2.0)
                f.bp(noise.next()) * Math.pow(1.0 - x, 1.5) * 0.4
            }
            5 -> {
                ph += 120.0 * tm * Math.pow(2.0, -x * 2.0) / sr; if (ph >= 1.0) ph -= 1.0
                sin(TWO_PI * ph) * (1.0 - x) * 0.6
            }
            6 -> f.hp(noise.next()) * exp((x - 1.0) * 5.0) * 0.32
            7 -> {
                val step = beat / 4
                val n = (t / step).toInt()
                val tl = (t - n * step) / sr
                val fr = (210.0 - 110.0 * x) * tm * (1.0 + 0.5 * exp(-tl / 0.01))
                ph += fr / sr; if (ph >= 1.0) ph -= 1.0
                sin(TWO_PI * ph) * exp(-tl / 0.09) * (0.4 + 0.6 * x) * 0.6
            }
            8 -> {
                // Snare-Wirbel: erst Achtel, dann Sechzehntel, zuletzt Zweiunddreißigstel
                val step = beat / (if (x < 0.5) 2.0 else if (x < 0.75) 4.0 else 8.0)
                val tl = (t % step) / sr
                if (tl < 1.0 / sr) { hit = 1.0; ph = 0.0 }
                ph += 200.0 * tm * (1.0 + 0.35 * x) / sr; if (ph >= 1.0) ph -= 1.0
                val n = noise.next()
                (sin(TWO_PI * ph) * exp(-tl / 0.05) * 0.5 + (f.hp(n) * 0.4 + f2.bp(n) * 0.6) * exp(-tl / 0.07)) * (0.25 + 0.75 * x) * 0.5
            }
            9 -> {
                ph += 3000.0 * tm * Math.pow(2.0, -x * 4.0) / sr; if (ph >= 1.0) ph -= 1.0
                sin(TWO_PI * ph) * (1.0 - x) * 0.3
            }
            10 -> {
                val bend = (1.0 - 0.06 * x) * tm
                ph += 220.0 * bend / sr; if (ph >= 1.0) ph -= 1.0
                ph2 += 330.0 * bend / sr; if (ph2 >= 1.0) ph2 -= 1.0
                f.lp((2.0 * ph - 1.0) + (2.0 * ph2 - 1.0)) * Math.sqrt(1.0 - x) * 0.22
            }
            11 -> {
                val env = if (ts < 0.032) exp(-(ts % 0.0107) / 0.0035) else exp(-(ts - 0.032) / 0.12)
                f.bp(noise.next()) * env * 0.9
            }
            else -> f.bp(noise.next()) * exp(-ts / 0.07) * 0.8
        }
        if (++t >= len) active = false
        val tail = len - t                    // kurzes Ausblenden am Ende gegen Knackser
        return s * level * (if (tail < 200) tail / 200.0 else 1.0)
    }
}

/** Spielt auf einem Pad einen beliebigen Drum-Klang. */
internal class DrumVoice(sr: Double, id: Int) {
    private val noise = Noise(22222 + id * 7919)
    private val kick = Kick(sr, noise)
    private val clap = Clap(sr, noise)
    private val snare = Snare(sr, noise)
    private val hat = Hat(sr, noise)
    private val perc = Perc(sr, noise)
    private val fx = Transition(sr, noise)
    private var type = -1
    val active: Boolean get() = when (type) {
        DrumSounds.KICK -> kick.active; DrumSounds.CLAP -> clap.active; DrumSounds.SNARE -> snare.active
        DrumSounds.HAT, DrumSounds.OPEN, DrumSounds.CYMBAL -> hat.active; DrumSounds.PERC -> perc.active
        DrumSounds.FX -> fx.active; else -> false
    }

    /** @param decay Faktor auf die Ausklingzeit, @param vary Stärke der kleinen Zufalls-Abweichungen je Schlag */
    fun trig(s: DrumSound, vel: Double, tune: Double, decay: Double, vary: Double, noteSamples: Double, beatSamples: Double) {
        type = s.type
        val v = (vel * (1.0 + noise.next() * 0.06 * vary)).coerceIn(0.0, 1.3)
        when (type) {
            DrumSounds.KICK -> kick.trig(s.a, v, tune, decay)
            DrumSounds.CLAP -> clap.trig(s.a, v, tune, decay, vary)
            DrumSounds.SNARE -> snare.trig(s.a, v, tune, decay, vary)
            DrumSounds.HAT, DrumSounds.OPEN, DrumSounds.CYMBAL -> hat.trig(type, s.a, v, tune, decay, vary)
            DrumSounds.PERC -> perc.trig(s.a, v, tune, decay, vary)
            else -> fx.trig(s.a, v, tune, decay, noteSamples, beatSamples)
        }
    }

    fun choke() { if (type == DrumSounds.OPEN) hat.choke() }
    fun stop() { if (type == DrumSounds.FX) fx.stop() }

    fun next(): Double = when (type) {
        DrumSounds.KICK -> kick.next()
        DrumSounds.CLAP -> clap.next()
        DrumSounds.SNARE -> snare.next()
        DrumSounds.HAT, DrumSounds.OPEN, DrumSounds.CYMBAL -> hat.next()
        DrumSounds.PERC -> perc.next()
        DrumSounds.FX -> fx.next()
        else -> 0.0
    }
}
