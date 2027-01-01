package app.beatforge.sound

import kotlin.math.abs
import kotlin.math.sin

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
    // Klavier: Obertöne als gedämpfte Schwinger, je Oberton zwei leicht verstimmte Saiten (Schwebung)
    private val piano by lazy(LazyThreadSafetyMode.NONE) { PianoBank(sr) }
    private var hammer = 0.0
    private var hammerLp = 0.0
    // Gleiten vom vorigen Ton (nur einstimmige Klänge)
    private var glideSemi = 0.0
    private var glideMul = 0.0
    /** Lautstärke der Hüllkurve – damit sucht die Engine die leiseste Stimme zum Ablösen. */
    val loudness: Double get() = if (active) env * level else 0.0
    val releasing: Boolean get() = stage == 3

    private fun rnd(): Double {
        seed = seed * 1664525 + 1013904223
        return (seed ushr 9) / 4194304.0 - 1.0
    }

    fun trigger(midi: Int, p: Preset, gateSamples: Double, tone: Double = 1.0, vel: Double = 1.0, glideFrom: Int = -1, glideSec: Double = 0.0) {
        glideSemi = if (glideFrom >= 0 && glideSec > 0.0) (glideFrom - midi).toDouble() else 0.0
        glideMul = if (glideSec > 0.0) Math.pow(decayMul(glideSec / 3.0, sr), 16.0) else 0.0
        // jede Note minimal verstimmt (wie bei analogen Oszillatoren) – macht Akkorde und Flächen lebendig
        val drift = if (p.wave == 5) 0.0 else rnd() * 2.5
        val f = 440.0 * Math.pow(2.0, (midi - 69 + drift / 100.0) / 12.0)
        val track = Math.pow(2.0, (midi - keyRef) / 12.0 * 0.33).coerceIn(0.5, 2.0)
        val bright = (0.7 + 0.3 * vel).coerceIn(0.6, 1.1)
        note = midi
        wave = p.wave
        n = if (p.wave == 4 || p.wave == 5) 1 else p.unison.coerceIn(1, 7)
        stereo = n > 1 && p.width > 0.0 || p.wave == 5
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
            piano.strike(f, midi, vel)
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
        pRatio = if (pAmt + glideSemi != 0.0) Math.pow(2.0, (pAmt + glideSemi) / 12.0) else 1.0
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
            piano.next()
            l = piano.l; r = piano.r
            if (hammer > 1e-3) {
                // Hammeranschlag: kurzes, dumpfes Rauschen
                hammerLp += (rnd() - hammerLp) * 0.22
                val h = hammerLp * hammer * 0.35
                l += h; r += h
                hammer *= 0.9965
            }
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
            if (glideSemi != 0.0) { glideSemi *= glideMul; if (abs(glideSemi) < 0.005) glideSemi = 0.0 }
            val semis = pAmt * pEnv + modSemi + glideSemi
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

/**
 * Klaviersaiten: bis zu 16 Obertöne mit leichter Streckung (Inharmonizität), je zwei Saiten mit Schwebung.
 * Gerechnet wird mit gedämpften Drehungen statt mit Sinus-Aufrufen – genau und schnell.
 */
internal class PianoBank(private val sr: Double) {
    private val max = 32
    private val re = DoubleArray(max); private val im = DoubleArray(max)
    private val c = DoubleArray(max); private val s = DoubleArray(max)
    private val gl = DoubleArray(max); private val gr = DoubleArray(max)
    private var n = 0
    var l = 0.0
    var r = 0.0

    fun strike(f: Double, midi: Int, vel: Double) {
        n = 0
        val stretch = 0.00035 * Math.pow(2.0, (midi - 60) / 24.0)
        val base = 2.6 * Math.pow(2.0, (60 - midi) / 20.0)
        val bright = 0.55 + 0.45 * vel.coerceIn(0.0, 1.0)
        // tiefe Töne links, hohe rechts – wie am Flügel
        val place = ((midi - 60) / 48.0).coerceIn(-0.55, 0.55)
        for (h in 1..16) {
            val fk = f * h * Math.sqrt(1.0 + stretch * h * h)
            if (fk > sr * 0.42) break
            // Anschlagpunkt bei 1/8 der Saite: der 8. Oberton fehlt fast, wie beim echten Klavier
            val strikePos = abs(sin(Math.PI * h / 8.0 * 0.985)) * 0.9 + 0.1
            val amp = Math.pow(h.toDouble(), -1.05) * strikePos * Math.pow(bright, (h - 1) * 0.55) * 0.24
            for (u in 0..1) {
                val det = if (u == 0) -0.00018 else 0.00022
                val w = TWO_PI * fk * (1.0 + det) / sr
                // erste Saite verklingt schnell, die zweite trägt den langen Nachklang
                val tau = base / (1.0 + 0.55 * (h - 1)) * (if (u == 0) 0.45 else 1.25)
                val m = decayMul(tau, sr)
                c[n] = Math.cos(w) * m; s[n] = sin(w) * m
                re[n] = 0.0; im[n] = amp * (if (u == 0) 1.0 else 0.75)
                val pan = (place + (if (h and 1 == 0) 0.22 else -0.22) * (if (u == 0) 1.0 else -1.0)).coerceIn(-1.0, 1.0)
                gl[n] = Math.sqrt(0.5 * (1.0 - pan)); gr[n] = Math.sqrt(0.5 * (1.0 + pan))
                n++
            }
        }
    }

    fun next() {
        var a = 0.0
        var b = 0.0
        for (i in 0 until n) {
            val x = re[i]; val y = im[i]
            val nx = x * c[i] + y * s[i]
            im[i] = y * c[i] - x * s[i]
            re[i] = nx
            a += nx * gl[i]; b += nx * gr[i]
        }
        l = a; r = b
    }
}
