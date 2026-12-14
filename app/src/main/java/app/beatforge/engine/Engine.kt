package app.beatforge.engine

import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sequencer + Klangerzeugung + Mixer + Effekte.
 * render() läuft im Audio-Thread; die UI ändert nur einfache Werte im Projekt
 * und schickt Keyboard-Töne über eine Warteschlange.
 */
class Engine(val sr: Int = 44100) {
    class VocalClip(val data: ShortArray, val len: Int)

    private val srD = sr.toDouble()

    @Volatile var project = Project()
    @Volatile var songMode = false
    @Volatile var autoEvolve = false
    /** Master-Limiter. Beim verlustfreien Export aus: dort wird stattdessen der ganze Titel gleichmäßig leiser gestellt. */
    @Volatile var limiterOn = true
    /** Zusätzliche Verstärkung vor dem Limiter (nur für den lauten Export). */
    @Volatile var outGain = 1.0
    /** Obergrenze des Limiters (linear). */
    @Volatile var limCeil = 0.97
    /** Song-Modus: bei diesem Abschnitt beginnen / den laufenden Abschnitt wiederholen. */
    @Volatile var startSection = 0
    /** Loop-Bereich im Song: Abschnitte von..bis werden wiederholt (-1 = aus). */
    @Volatile var loopFrom = -1
    @Volatile var loopTo = -1
    /**
     * Vorhören: die Spuren in audMask spielen im Takt Baustein audPat zum laufenden Arrangement dazu.
     * audBase = Baustein, den die übrigen Spuren im Loop-Modus währenddessen weiterspielen (-1 = der bearbeitete).
     */
    @Volatile var audMask = 0
    @Volatile var audPat = 0
    @Volatile var audBase = -1
    /** true = beim Vorhören schweigen alle anderen Spuren (nur der Baustein allein). */
    @Volatile var audSolo = false
    @Volatile var vocal: VocalClip? = null

    // Keyboard
    @Volatile var keyTarget = Tracks.LEAD
    @Volatile var keyChord = false
    @Volatile var keyArp = false
    /** Arpeggiator: Spielweise (siehe ARP_MODES), Tempo (siehe ARP_RATES), Oktav-Umfang 1 oder 2. */
    @Volatile var arpMode = 0
    @Volatile var arpRate = 2
    @Volatile var arpOctaves = 2
    @Volatile var recArmed = false

    // Anzeige für die UI
    @Volatile var revision = 0; private set
    @Volatile var uiStep = -1; private set
    @Volatile var uiBar = 0; private set
    @Volatile var uiSection = -1; private set
    @Volatile var uiSecBar = 0; private set
    @Volatile var uiSongBar = 0; private set
    @Volatile var uiCountIn = false; private set
    @Volatile var finished = false; private set
    @Volatile var running = false; private set

    @Volatile private var cmdStart = -1
    @Volatile private var cmdStop = false
    private val events = ConcurrentLinkedQueue<Int>()
    private val rnd = Random(System.nanoTime())

    // Stimmen
    private val noise = Noise()
    private val kick = Kick(srD, noise)
    private val clap = Clap(srD, noise)
    private val hat = Hat(srD, noise, false)
    private val ohat = Hat(srD, noise, true)
    private val perc = Perc(srD, noise)
    private val bassV = Voice(srD, 1).also { it.keyRef = REF_BASS }
    private val leadV = Array(4) { Voice(srD, 10 + it).also { v -> v.keyRef = REF_LEAD } }
    private val padV = Array(8) { Voice(srD, 20 + it).also { v -> v.keyRef = REF_PAD } }
    private val keyV = Array(6) { Voice(srD, 40 + it) }
    private val padNotes = IntArray(4)
    private val shots = Array(4) { OneShot(srD, noise) }
    private var shotIdx = 0
    private var leadIdx = 0
    private var padIdx = 0
    private var keyIdx = 0

    // Effekte
    private val delay = PingPong(sr)
    private val reverb = Reverb(sr)
    private val chorus = Chorus(srD)
    private val shifter = PitchShifter()
    private val harmShifter = PitchShifter()
    private val phoneF = Svf(srD).also { it.set(1300.0, 0.9) }
    private val trackF = Array(Tracks.COUNT * 2) { Svf(srD) }   // Spur t links, t + 9 rechts
    private val plugFx = Array(Tracks.COUNT) { TrackFx(srD) }
    private val plugOn = BooleanArray(Tracks.COUNT)
    private val xl = DoubleArray(Tracks.COUNT)
    private val xr = DoubleArray(Tracks.COUNT)
    private val filtOn = BooleanArray(Tracks.COUNT)
    private val masterFL = Svf(srD)
    private val masterFR = Svf(srD)
    private val sweepFL = Svf(srD)
    private val sweepFR = Svf(srD)
    private val riserF = Svf(srD)
    private var duck = 0.0
    private val duckMul = decayMul(0.11, srD)
    private var robotPh = 0.0
    private var vocGate = 0.0

    // Mixer (geglättet)
    private val gl = DoubleArray(Tracks.COUNT)
    private val gr = DoubleArray(Tracks.COUNT)
    private val tl = DoubleArray(Tracks.COUNT)
    private val tr = DoubleArray(Tracks.COUNT)
    private val rv = DoubleArray(Tracks.COUNT)
    private val dl = DoubleArray(Tracks.COUNT)

    // EQ je Spur (Index 9 = Pad rechts) und Master-Dynamik
    private val eqOn = BooleanArray(Tracks.COUNT)
    private val dsOn = BooleanArray(Tracks.COUNT)
    /** Überblend-Stärke je Spur zwischen zwei Song-Abschnitten (1 = voll da). */
    private val blend = DoubleArray(Tracks.COUNT) { 1.0 }
    private var playedSections = 0
    /** Welchen Baustein jede Spur gerade spielt (Song: je Abschnitt platziert, Loop: der bearbeitete). */
    private val trkPat = IntArray(Tracks.COUNT)
    private val sd = DoubleArray(Tracks.COUNT)
    private val dsIn = DoubleArray(Tracks.COUNT)
    private val dsOut = DoubleArray(Tracks.COUNT)
    private val eqGain = Array(Tracks.COUNT) { FloatArray(Project.EQ_BANDS) }     // zuletzt berechnete Stellung
    private val eqC = Array(Tracks.COUNT) { DoubleArray(Project.EQ_BANDS * 5) }   // b0 b1 b2 a1 a2 je Band
    private val eqZ = Array(Tracks.COUNT * 2) { DoubleArray(Project.EQ_BANDS * 2) }
    private var compEnv = 0.0
    private val compAtt = 1.0 - decayMul(0.010, srD)
    private val compRel = 1.0 - decayMul(0.150, srD)
    private var limGain = 1.0
    private val limRel = 1.0 - decayMul(0.120, srD)
    // vorausschauender Limiter: das Signal wird 3 ms verzögert, die Absenkung greift schon vor der Spitze
    private val laN = (srD * 0.003).toInt()
    private val laL = DoubleArray(laN)
    private val laR = DoubleArray(laN)
    private var laI = 0
    private var limHold = 1.0
    private var limHoldCnt = 0
    private val limAtt = 1.0 - Math.exp(-5.0 / laN)
    // Tiefensperre gegen unhörbares Rumpeln und Gleichanteil
    private val rumbleL = Svf(srD).also { it.set(22.0, 0.7) }
    private val rumbleR = Svf(srD).also { it.set(22.0, 0.7) }

    // Sequencer
    private var stepIndex = -1
    private var countInSteps = 0
    private var samplesToNext = 0.0
    private var stepLen = 1.0
    private var secIdx = 0
    private var barInSec = 0
    private var loopBar = 0
    private var songBar = 0
    private var curSt = 0
    private var curPat: Pat? = null
    private var curChordOff = 0
    private var curMask = Tracks.ALL
    private var curSweep = 0
    private var curSecBars = 4
    private var suppressLead = -1
    private var suppressBass = -1
    private var pos = 0L
    private var posOn = false
    private var startPos = 0L

    // Übergang (Riser) und Metronom
    private var riserLen = 0.0
    private var riserPos = -1.0
    private var riserTone = false
    private var tonePh = 0.0
    private var impactPending = false
    private var boomEnv = 0.0
    private var boomPh = 0.0
    private var crashEnv = 0.0
    private val crashF = Svf(srD).also { it.set(5500.0, 0.8) }
    private val boomMul = decayMul(0.35, srD)
    private val crashMul = decayMul(0.7, srD)
    private var clickEnv = 0.0
    private var clickPh = 0.0
    private var clickFreq = 1000.0
    private val clickMul = decayMul(0.012, srD)

    // Arpeggiator
    private val heldKey = IntArray(16)
    private val heldNote = IntArray(16)
    private var heldCount = 0
    private val sorted = IntArray(16)
    private var arpIdx = 0
    private var arpClock = 0.0

    // ------------------------------------------------------------ Steuerung

    fun requestStart(countInBars: Int = 0) { finished = false; cmdStart = countInBars }
    fun requestStop() { cmdStop = true }
    fun noteOn(midi: Int) { events.add(0x10000 or midi) }
    fun noteOff(midi: Int) { events.add(0x20000 or midi) }
    /** One-Shot sofort abfeuern (siehe OneShots.NAMES). */
    fun fireShot(kind: Int) { events.add(0x40000 or (kind and 0xFF)) }
    /** Kurzes Vorhören eines Tons mit dem Klang der Spur (beim Setzen von Noten). */
    fun audition(track: Int, midi: Int) { events.add(0x30000 or (track shl 8) or (midi and 0xFF)) }

    /** Direkt starten (nur für den Offline-Export im selben Thread). */
    fun startNow(countInBars: Int) {
        countInSteps = countInBars * 16
        stepIndex = -1 - countInSteps
        samplesToNext = 0.0
        val pr = project
        val secs = pr.sections
        secIdx = if (songMode) startSection.coerceIn(0, maxOf(0, secs.size - 1)) else 0
        barInSec = 0; loopBar = 0
        songBar = 0
        for (i in 0 until minOf(secIdx, secs.size)) songBar += secs[i].bars
        startPos = if (songMode) barsToSamples(pr, songBar) else 0L
        suppressLead = -1; suppressBass = -1
        posOn = false; pos = 0
        riserPos = -1.0; impactPending = false
        blend.fill(1.0); playedSections = 0
        finished = false
        running = true
    }

    private fun stopNow() {
        running = false
        uiStep = -1; uiSection = -1; uiCountIn = false
        posOn = false
        riserPos = -1.0
        curPat = null
        bassV.release()
        for (v in leadV) v.release()
        for (v in padV) v.release()
    }

    // ---------------------------------------------------------------- Audio

    fun render(out: FloatArray, frames: Int) {
        val p = project
        if (cmdStop) { cmdStop = false; stopNow() }
        val cs = cmdStart
        if (cs >= 0) { cmdStart = -1; startNow(cs) }
        drainEvents(p)

        val style = p.style
        val sps = srD * 60.0 / (p.bpm * 4.0)
        delay.setTime((sps * 3).toInt())
        reverb.feedback = style.room
        reverb.damp = if (style == Style.AMBIENT) 0.25 else 0.35

        // Mixer + Automation für diesen Block
        var anySolo = false
        for (t in 0 until Tracks.COUNT) if (p.solo[t]) anySolo = true
        val pat = curPat
        val autoOn = running && stepIndex >= 0 && pat != null
        var ai = 0
        var aj = 0
        var af = 0.0
        if (autoOn) {
            val frac = (1.0 - samplesToNext / stepLen).coerceIn(0.0, 1.0)
            val x = ((loopOrSecBar() and 3) * 16 + curSt + frac) / 4.0
            ai = x.toInt().coerceIn(0, 15)
            aj = (ai + 1) and 15
            af = x - ai
        }
        for (t in 0 until Tracks.COUNT) {
            val audible = !p.mute[t] && (!anySolo || p.solo[t])
            val v = p.vol[t].toDouble()
            var g = if (audible) v * v * 1.5625 else 0.0
            var cut = 1.0
            var addRev = 0.0
            var addDel = 0.0
            if (pat != null && autoOn) {
                val tpat = p.pats[trkPat[t].coerceIn(0, Project.PATTERNS - 1)]
                val ar = tpat.autoRev[t]
                addRev = ar[ai] + (ar[aj] - ar[ai]) * af
                val ad = tpat.autoDel[t]
                addDel = ad[ai] + (ad[aj] - ad[ai]) * af
                val a = p.pats[trkPat[t].coerceIn(0, Project.PATTERNS - 1)].autoVol[t]
                g *= a[ai] + (a[aj] - a[ai]) * af
                val f = p.pats[trkPat[t].coerceIn(0, Project.PATTERNS - 1)].autoFilt[t]
                cut = f[ai] + (f[aj] - f[ai]) * af
            }
            val bl = blend[t]
            if (bl < 0.999) {
                // ein- oder ausblendende Spur: leiser und zugleich dumpfer, wie beim Mixen am Pult
                g *= bl
                cut = min(cut, 0.45 + 0.55 * bl)
            }
            val pn = p.pan[t].toDouble()
            tl[t] = g * min(1.0, 1.0 - pn)
            tr[t] = g * min(1.0, 1.0 + pn)
            rv[t] = min(1.0, p.rev[t] + addRev) * g
            dl[t] = min(1.0, p.del[t] + addDel) * g
            var anyEq = false
            val bands = p.eq[t]
            for (b in 0 until Project.EQ_BANDS) {
                val gv = bands[b]
                if (gv != 0f) anyEq = true
                if (gv != eqGain[t][b]) { eqGain[t][b] = gv; eqCoeffs(t, b, gv) }
            }
            eqOn[t] = anyEq
            val pv = p.plug[t]
            var anyPlug = false
            for (x in pv) if (x > 0f) anyPlug = true
            plugOn[t] = anyPlug
            if (anyPlug) plugFx[t].setup(pv)
            sd[t] = if (p.sidechainOn && t != Tracks.KICK) p.side[t].toDouble() else 0.0
            val dv = p.dist[t].toDouble()
            dsOn[t] = dv > 0.01
            dsIn[t] = 1.0 + dv * 10.0
            dsOut[t] = 1.0 / (1.0 + dv * 2.5)
            filtOn[t] = cut < 0.995
            if (filtOn[t]) {
                val fc = 20000.0 * Math.pow(2.0, -(1.0 - cut) * 7.0)
                trackF[t].set(fc, 0.9)
                trackF[t + Tracks.COUNT].set(fc, 0.9)
            }
        }

        // Master-Filter (DJ-Filter) und Filterfahrt des Abschnitts
        val mf = p.masterFilter.toDouble()
        val mfMode = if (mf < -0.02) 1 else if (mf > 0.02) 2 else 0
        if (mfMode == 1) { val fc = 20000.0 * Math.pow(2.0, mf * 7.0); masterFL.set(fc, 1.1); masterFR.set(fc, 1.1) }
        if (mfMode == 2) { val fc = 20.0 * Math.pow(2.0, mf * 9.0); masterFL.set(fc, 1.1); masterFR.set(fc, 1.1) }
        val sweepOn = running && songMode && curSweep != 0 && stepIndex >= 0
        if (sweepOn) {
            val frac = (1.0 - samplesToNext / stepLen).coerceIn(0.0, 1.0)
            var x = (barInSec * 16 + curSt + frac) / (curSecBars * 16.0)
            if (curSweep == 2) x = 1.0 - x
            val fc = 200.0 * Math.pow(2.0, x.coerceIn(0.0, 1.0) * 6.6)
            sweepFL.set(fc, 1.3); sweepFR.set(fc, 1.3)
        }
        val master = p.masterVol.toDouble().let { it * it * 1.5625 * 0.5 }
        val comp = p.masterComp.toDouble()
        val compMakeup = Math.pow(10.0, comp * 5.0 / 20.0)
        val og = outGain
        val ceil = limCeil

        // Stimme
        val voc = vocal
        val vocRatio = Math.pow(2.0, p.vocPitch / 12.0)
        val harm = p.vocHarmony
        val harmRatio = Math.pow(2.0, (p.vocPitch + harm) / 12.0)
        val robot = p.vocRobot.toDouble()
        val phone = p.vocPhone
        val lat = (p.vocLatencyMs * sr / 1000).toLong()
        val keyT = keyTarget.coerceIn(Tracks.BASS, Tracks.PAD)

        for (i in 0 until frames) {
            if (running) {
                if (samplesToNext <= 0.0) step(p, sps)
                samplesToNext -= 1.0
            }
            if (keyArp && heldCount > 0) {
                if (arpClock <= 0.0) {
                    val period = sps * ARP_STEPS[arpRate.coerceIn(0, ARP_STEPS.size - 1)]
                    arpTick(p, period)
                    arpClock += period
                }
                arpClock -= 1.0
            }

            for (t in 0 until Tracks.COUNT) {
                gl[t] += (tl[t] - gl[t]) * 0.004
                gr[t] += (tr[t] - gr[t]) * 0.004
            }

            // Drums
            var k = kick.next()
            var c = clap.next()
            var h = hat.next()
            var o = ohat.next()
            var pc = perc.next()
            duck *= duckMul
            c *= 1.0 - sd[1] * duck; h *= 1.0 - sd[2] * duck; o *= 1.0 - sd[3] * duck; pc *= 1.0 - sd[4] * duck

            // Synths
            var b = bassV.next()
            var ll = 0.0
            var lr = 0.0
            for (v in leadV) { v.next(); ll += v.outL; lr += v.outR }
            var pl = 0.0
            var pr = 0.0
            for (v in padV) { v.next(); pl += v.outL; pr += v.outR }
            var kl = 0.0
            var kr = 0.0
            for (v in keyV) { v.next(); kl += v.outL; kr += v.outR }
            if (keyT == Tracks.PAD) { pl += kl; pr += kr }
            chorus.process(pl, pr)
            pl = chorus.outL; pr = chorus.outR
            if (keyT == Tracks.BASS) b += (kl + kr) * 0.5
            else if (keyT == Tracks.LEAD) { ll += kl; lr += kr }
            // Sidechain: die Kick drückt die Spuren kurz weg
            val sb = 1.0 - sd[5] * duck; val sl = 1.0 - sd[6] * duck; val sp = 1.0 - sd[7] * duck
            b *= sb; ll *= sl; lr *= sl; pl *= sp; pr *= sp

            // Gesang mit Stimm-Modulator
            var vs = 0.0
            if (voc != null) {
                val idx = (pos + lat) * 44100L / sr      // Aufnahme liegt immer in 44,1 kHz vor
                var x = if (posOn && idx >= 0 && idx < voc.len) voc.data[idx.toInt()] / 32768.0 else 0.0
                val target = if (curMask and 256 != 0) blend[Tracks.VOCAL] else 0.0
                vocGate += (target - vocGate) * 0.002
                x *= vocGate * 1.6 * (1.0 - sd[8] * duck)
                if (phone) x = phoneF.bp(x) * 1.6
                vs = if (p.vocPitch != 0) shifter.process(x, vocRatio) else x
                if (harm != 0) vs = vs * 0.8 + harmShifter.process(x, harmRatio) * 0.6
                if (robot > 0.01) {
                    robotPh += 70.0 / srD
                    if (robotPh >= 1.0) robotPh -= 1.0
                    vs = vs * (1.0 - robot) + vs * sin(2.0 * PI * robotPh) * robot * 1.7
                }
            }
            if (posOn) pos++

            // Ab hier laufen alle Spuren als Stereo-Paar durch dieselbe Kette:
            // Plugins -> Automations-Filter -> EQ -> Verzerrung -> Lautstärke/Panorama und Effekt-Anteile
            xl[0] = k; xr[0] = k; xl[1] = c; xr[1] = c; xl[2] = h; xr[2] = h; xl[3] = o; xr[3] = o
            xl[4] = pc; xr[4] = pc; xl[5] = b; xr[5] = b; xl[6] = ll; xr[6] = lr; xl[7] = pl; xr[7] = pr
            xl[8] = vs; xr[8] = vs
            val stepFrac = if (running && stepLen > 0.0) (1.0 - samplesToNext / stepLen).coerceIn(0.0, 1.0) else 0.0
            var left = 0.0
            var right = 0.0
            var revIn = 0.0
            var delIn = 0.0
            for (t in 0 until Tracks.COUNT) {
                var a = xl[t]
                var z = xr[t]
                if (plugOn[t]) { val f = plugFx[t]; f.process(a, z, stepFrac); a = f.outL; z = f.outR }
                if (filtOn[t]) { a = trackF[t].lp(a); z = trackF[t + Tracks.COUNT].lp(z) }
                if (eqOn[t]) { a = eq(t, t, a); z = eq(t, t + Tracks.COUNT, z) }
                if (dsOn[t]) { a = sat(a * dsIn[t]) * dsOut[t]; z = sat(z * dsIn[t]) * dsOut[t] }
                left += a * gl[t]
                right += z * gr[t]
                val mono = (a + z) * 0.5
                revIn += mono * rv[t]
                delIn += mono * dl[t]
            }

            // One-Shots: gehen direkt in die Summe und anteilig in den Hall
            var shotMix = 0.0
            var shotRev = 0.0
            for (o in shots) if (o.active) { val x = o.next(); shotMix += x; shotRev += x * o.rev }

            delay.process(delIn)
            reverb.process(revIn + shotRev + (delay.outL + delay.outR) * 0.15)
            left += delay.outL + reverb.outL + shotMix
            right += delay.outR + reverb.outR + shotMix

            // Übergangs-Rauschen
            if (riserPos >= 0.0) {
                val x = riserPos / riserLen
                if (x >= 1.0) riserPos = -1.0 else {
                    val s: Double
                    if (riserTone) {
                        // Ton, der über drei Oktaven nach oben zieht
                        tonePh += 110.0 * Math.pow(2.0, x * 3.0) / srD
                        if (tonePh >= 1.0) tonePh -= 1.0
                        s = (sin(2.0 * PI * tonePh) + 0.4 * sin(4.0 * PI * tonePh)) * x * 0.16
                    } else {
                        if ((riserPos.toLong() and 31L) == 0L) riserF.set(300.0 * Math.pow(2.0, x * 4.5), 2.0)
                        s = riserF.bp(noise.next()) * x * x * 0.3
                    }
                    left += s; right += s
                    riserPos += 1.0
                }
            }
            // Einschlag am Anfang des nächsten Abschnitts: tiefer Schlag + ausklingendes Rauschen
            if (boomEnv > 1e-4 || crashEnv > 1e-4) {
                boomPh += (38.0 + 30.0 * boomEnv) / srD
                if (boomPh >= 1.0) boomPh -= 1.0
                val s = sin(2.0 * PI * boomPh) * boomEnv * 0.5 + crashF.hp(noise.next()) * crashEnv * 0.16
                boomEnv *= boomMul; crashEnv *= crashMul
                left += s; right += s
            }

            if (sweepOn) { left = sweepFL.lp(left); right = sweepFR.lp(right) }
            if (mfMode == 1) { left = masterFL.lp(left); right = masterFR.lp(right) }
            else if (mfMode == 2) { left = masterFL.hp(left); right = masterFR.hp(right) }

            left = rumbleL.hp(left) * master; right = rumbleR.hp(right) * master

            // Master-Kompressor (verdichtet den Mix)
            if (comp > 0.01) {
                val pk = Math.max(Math.abs(left), Math.abs(right))
                compEnv += (pk - compEnv) * (if (pk > compEnv) compAtt else compRel)
                var g = compMakeup
                if (compEnv > 0.25) {
                    val overDb = 20.0 * Math.log10(compEnv / 0.25)
                    g *= Math.pow(10.0, -overDb * 0.6 * comp / 20.0)
                }
                left *= g; right *= g
            }

            if (og != 1.0) { left *= og; right *= og }

            if (clickEnv > 1e-4) {
                clickPh += clickFreq / srD
                if (clickPh >= 1.0) clickPh -= 1.0
                val s = sin(2.0 * PI * clickPh) * clickEnv * 0.35
                clickEnv *= clickMul
                left += s; right += s
            }

            // Limiter: fängt Spitzen ab, ohne den Klang zu färben
            val peak = Math.max(Math.abs(left), Math.abs(right))
            val want = if (peak > ceil) ceil / peak else 1.0
            if (want <= limHold) { limHold = want; limHoldCnt = laN } else if (--limHoldCnt <= 0) limHold = want
            limGain += (limHold - limGain) * (if (limHold < limGain) limAtt else limRel)
            val dl0 = laL[laI]
            val dr0 = laR[laI]
            laL[laI] = left; laR[laI] = right
            if (++laI >= laN) laI = 0
            if (limiterOn) {
                out[i * 2] = (dl0 * limGain).coerceIn(-1.0, 1.0).toFloat()
                out[i * 2 + 1] = (dr0 * limGain).coerceIn(-1.0, 1.0).toFloat()
            } else {
                // unbegrenzt ausgeben (darf über 1.0 gehen) – der Export passt den Pegel danach als Ganzes an
                out[i * 2] = dl0.toFloat()
                out[i * 2 + 1] = dr0.toFloat()
            }
        }
    }

    /** Glockenfilter (Peaking-EQ) für ein Band berechnen. */
    private fun eqCoeffs(t: Int, band: Int, gain: Float) {
        val a = Math.pow(10.0, gain * 12.0 / 40.0)
        val w = 2.0 * PI * Project.EQ_FREQS[band] / srD
        val alpha = sin(w) / (2.0 * 1.1)
        val cs = Math.cos(w)
        val a0 = 1.0 + alpha / a
        val c = eqC[t]
        val o = band * 5
        c[o] = (1.0 + alpha * a) / a0
        c[o + 1] = -2.0 * cs / a0
        c[o + 2] = (1.0 - alpha * a) / a0
        c[o + 3] = -2.0 * cs / a0
        c[o + 4] = (1.0 - alpha / a) / a0
    }

    /** 8-Band-EQ einer Spur; s = Zustands-Platz (für Stereo-Spuren zwei Plätze). */
    private fun eq(t: Int, s: Int, input: Double): Double {
        var x = input
        val c = eqC[t]
        val z = eqZ[s]
        val g = eqGain[t]
        for (b in 0 until Project.EQ_BANDS) {
            if (g[b] == 0f) continue
            val o = b * 5
            val y = c[o] * x + z[b * 2]
            z[b * 2] = c[o + 1] * x - c[o + 3] * y + z[b * 2 + 1]
            z[b * 2 + 1] = c[o + 2] * x - c[o + 4] * y
            x = y
        }
        return x
    }

    private fun loopOrSecBar(): Int = if (songMode) barInSec else loopBar

    // ------------------------------------------------------------ Sequencer

    private fun step(p: Project, sps: Double) {
        stepIndex++
        val sw = p.swing.toDouble()
        stepLen = if (stepIndex and 1 == 0) sps * (1.0 + sw) else sps * (1.0 - sw)
        samplesToNext += stepLen

        if (stepIndex < 0) {                       // Einzähler
            val s = stepIndex + countInSteps
            uiCountIn = true
            if (s % 4 == 0) click(s % 16 == 0)
            return
        }
        uiCountIn = false
        if (stepIndex == 0) { pos = startPos; posOn = true }
        val st = stepIndex and 15
        val song = songMode
        val secs = p.sections

        if (st == 0 && stepIndex > 0) {            // neuer Takt
            if (song) {
                barInSec++; songBar++
                if (secIdx < secs.size && barInSec >= secs[secIdx].bars) {
                    val lf = loopFrom
                    if (loopTo == secIdx && lf in 0..secIdx) {
                        // Loop-Bereich: zurück an den Anfang des markierten Bereichs
                        var b = 0
                        for (i in 0 until lf) b += secs[i].bars
                        songBar = b
                        secIdx = lf
                        barInSec = 0
                        pos = barsToSamples(p, songBar)
                    } else { secIdx++; barInSec = 0; playedSections++ }
                }
            } else {
                loopBar = (loopBar + 1) and 3
                if (loopBar == 0) {
                    pos = 0
                    if (autoEvolve) { Generator.evolve(p, p.pats[p.editPat], rnd); revision++ }
                }
            }
        }
        if (song && secIdx >= secs.size) {         // Song zu Ende
            finished = true
            stopNow()
            return
        }

        val sec = if (song) secs[secIdx] else null
        var mask = sec?.mask ?: Tracks.ALL
        val am = audMask
        if (sec == null) {
            blend.fill(1.0)
            val base = audBase
            trkPat.fill((if (am != 0 && base >= 0) base else p.editPat).coerceIn(0, Project.PATTERNS - 1))
        } else {
            // Abschnitte verschmelzen: neue Spuren kommen schon am Ende des alten Abschnitts leise dazu,
            // wegfallende klingen am Anfang des neuen noch aus. Kick und Bass setzen bewusst hart ein.
            val x = minOf(p.blendBars.toDouble(), sec.bars / 2.0)
            val posBars = barInSec + st / 16.0
            val looping = loopTo == secIdx && loopFrom in 0..secIdx
            val nextSec = if (looping) secs[loopFrom] else secs.getOrNull(secIdx + 1)
            val prevSec = if (playedSections > 0 && secIdx > 0) secs[secIdx - 1] else sec
            val nextMask = nextSec?.mask ?: 0
            val prevMask = prevSec.mask
            var eff = 0
            for (t in 0 until Tracks.COUNT) {
                val bit = 1 shl t
                var g = 0.0
                var which = sec.tp[t]
                if (mask and bit != 0) g = 1.0
                else if (x > 0.0) {
                    if (nextMask and bit != 0 && t != Tracks.KICK && t != Tracks.BASS && posBars >= sec.bars - x) {
                        g = (posBars - (sec.bars - x) + 0.0625) / x
                        which = nextSec?.tp?.get(t) ?: -1          // blendet schon mit dem Baustein des nächsten Abschnitts ein
                    } else if (prevMask and bit != 0 && t != Tracks.KICK && posBars < x) {
                        g = 1.0 - posBars / x
                        which = prevSec.tp[t]                       // klingt mit dem Baustein des vorigen Abschnitts aus
                    }
                }
                trkPat[t] = which.coerceIn(0, Project.PATTERNS - 1)
                blend[t] = g.coerceIn(0.0, 1.0)
                if (g > 0.0) eff = eff or bit
            }
            mask = eff
        }
        if (am != 0) {
            // Vorhören: diese Spuren spielen den gewählten Baustein im Takt dazu
            val ap = audPat.coerceIn(0, Project.PATTERNS - 1)
            for (t in 0 until Tracks.COUNT) if (am shr t and 1 == 1) { trkPat[t] = ap; blend[t] = 1.0; mask = mask or (1 shl t) }
            if (audSolo) mask = am
        }
        val bar = if (song) barInSec else loopBar
        // Akkorde gibt der Baustein der Pad-Spur vor; pausiert das Pad, der des Basses
        val chordPat = p.pats[trkPat[if (mask and 128 != 0) Tracks.PAD else Tracks.BASS]]
        val pat = p.pats[trkPat[keyTarget.coerceIn(Tracks.BASS, Tracks.PAD)]]      // Ziel für Keyboard-Aufnahmen
        val c = chordPat.chords[bar and 3]
        val chordOff = if (c > 3) c - 7 else if (c < 0) 0 else c
        val fillBar = sec != null && sec.fill && barInSec == sec.bars - 1
        val fx = sec?.fx ?: 0
        val roll = fillBar && (fx == 0 || fx == 2)
        val silence = fillBar && fx == 4 && st >= 12
        val phraseFill = sec != null && p.phraseFills && !fillBar && sec.bars > 8 && barInSec % 8 == 7 && p.style != Style.AMBIENT
        if (sec != null && st == 0 && barInSec == 0 && sec.shot > 0) shot(p, sec.shot)
        if (st == 0 && impactPending) { impactPending = false; boomEnv = 1.0; boomPh = 0.0; crashEnv = 1.0 }
        if (fillBar && st == 15) impactPending = true
        if (silence && st == 12) { bassV.release(); for (v in leadV) v.release(); for (v in padV) v.release() }
        val style = p.style
        val kit = p.sound[0].coerceIn(0, SoundNames.KITS.size - 1)
        val hum = p.human.toDouble()
        curSt = st; curPat = pat; curChordOff = chordOff; curMask = mask
        curSweep = sec?.sweep ?: 0; curSecBars = sec?.bars ?: 4

        // Drums
        for (t in 0 until Tracks.DRUMS) {
            var v = if (mask shr t and 1 == 1 && !silence) p.pats[trkPat[t]].drums[t][st] else 0
            if (phraseFill && st >= 12) {
                // kleiner Übergang am Ende jeder 8-Takt-Phrase: Hi-Hat-Wirbel, Open Hat setzt aus
                if (t == Tracks.HAT && mask and 4 != 0) v = Math.max(v, if (st == 15) 2 else 1)
                if (t == Tracks.OPEN_HAT) v = 0
                if (t == Tracks.CLAP && st == 15 && mask and 2 != 0) v = Math.max(v, 1)
            }
            if (roll && style != Style.AMBIENT) {
                if (t == Tracks.KICK && st >= 12) v = 0
                if (t == Tracks.CLAP && (st == 8 || st == 10 || st >= 12)) v = if (st >= 12) 2 else 1
            }
            if (v > 0) when (t) {
                Tracks.KICK -> { kick.trig(kit, v); duck = 1.0 }
                Tracks.CLAP -> clap.trig(kit, v, 1.0 + noise.next() * 0.05 * hum, hum)
                Tracks.HAT -> { hat.trig(kit, v, groove(HAT_GROOVE, st, hum, 0.10), hum); ohat.choke() }
                Tracks.OPEN_HAT -> ohat.trig(kit, v, 1.0 + noise.next() * 0.06 * hum, hum * 0.5)
                Tracks.PERC -> perc.trig(p.sound[4], v, groove(PERC_GROOVE, st, hum, 0.12), hum)
            }
        }
        if (fillBar && st == 0 && (fx == 0 || fx == 1 || fx == 3)) { riserLen = 16 * sps; riserPos = 0.0; riserTone = fx == 3; tonePh = 0.0 }

        // Bass
        val bd = p.pats[trkPat[Tracks.BASS]].bass[st]
        if (bd >= 0 && mask and 32 != 0 && st != suppressBass && !silence) {
            val pr = p.presetFor(Tracks.BASS)
            bassV.trigger(Scales.bassBase(p.root) + Scales.semis(p.scale, bd + chordOff), pr, pr.gateSteps * sps, tone(p, 0), groove(NOTE_GROOVE, st, hum, 0.04))
        }
        if (st == suppressBass) suppressBass = -1

        // Lead
        val ld = p.pats[trkPat[Tracks.LEAD]].lead[st]
        if (ld >= 0 && mask and 64 != 0 && st != suppressLead && !silence) {
            val pr = p.presetFor(Tracks.LEAD)
            leadV[leadIdx].trigger(Scales.leadBase(p.root) + Scales.semis(p.scale, ld + (if (p.leadFollow) chordOff else 0)), pr, pr.gateSteps * sps, tone(p, 1), groove(NOTE_GROOVE, st, hum, 0.06))
            leadIdx = (leadIdx + 1) and 3
        }
        if (st == suppressLead) suppressLead = -1

        // Pad: ein Akkord pro Takt
        if (st == 0 && mask and 128 != 0 && c >= 0) {
            val pr = p.presetFor(Tracks.PAD)
            val base = Scales.padBase(p.root)
            val gate = 16 * sps - 0.03 * srD
            val t = tone(p, 2)
            if (style.powerChords) {
                padNote(base + Scales.semis(p.scale, chordOff), pr, gate, t)
                padNote(base + Scales.semis(p.scale, chordOff + 4), pr, gate, t)
                padNote(base + Scales.semis(p.scale, chordOff + 7), pr, gate, t)
            } else {
                // Stimmführung: alle Akkordtöne bleiben in derselben Oktavlage. Gemeinsame Töne bleiben
                // liegen, die übrigen bewegen sich nur einen kleinen Schritt – statt dass der ganze
                // Akkord als Block springt.
                for (i in 0 until 4) {
                    var n = base + Scales.semis(p.scale, chordOff + i * 2)
                    while (n >= base + 9) n -= 12
                    while (n < base - 3) n += 12
                    padNotes[i] = n
                }
                for (i in 0 until 4) {
                    var dup = false
                    for (j in 0 until i) if (padNotes[j] == padNotes[i]) dup = true
                    if (!dup) padNote(padNotes[i], pr, gate, t)
                }
            }
        }

        if (p.metronome && st % 4 == 0) click(st == 0)

        uiStep = st; uiBar = bar and 3
        uiSection = if (song) secIdx else -1
        uiSecBar = barInSec; uiSongBar = songBar
    }

    /** Betonung eines Schritts: festes Muster je Zählzeit plus kleine zufällige Schwankung. */
    private fun groove(table: DoubleArray, st: Int, hum: Double, jitter: Double): Double =
        1.0 + ((table[st and 3] - 1.0) + noise.next() * jitter) * hum

    private fun barsToSamples(p: Project, bars: Int): Long = Math.round(bars * srD * 240.0 / p.bpm)

    private fun tone(p: Project, i: Int): Double = Math.pow(2.0, p.tone[i] * 2.0)

    private fun padNote(midi: Int, pr: Preset, gate: Double, tone: Double) {
        padV[padIdx].trigger(midi, pr, gate, tone)
        padIdx = (padIdx + 1) and 7
    }

    private fun click(accent: Boolean) {
        clickFreq = if (accent) 1600.0 else 1000.0
        clickEnv = 1.0; clickPh = 0.0
    }

    // ------------------------------------------------------------- Keyboard

    private fun drainEvents(p: Project) {
        while (true) {
            val e = events.poll() ?: break
            val midi = e and 0xFF
            when (e shr 16) {
                1 -> keyDown(p, midi)
                2 -> keyUp(midi)
                4 -> shot(p, midi)
                else -> {
                    val tr = (e shr 8) and 0xFF
                    val pr = when (tr) {
                        Tracks.BASS -> p.presetFor(Tracks.BASS)
                        Tracks.PAD -> p.presetFor(Tracks.PAD)
                        else -> p.presetFor(Tracks.LEAD)
                    }
                    val v = keyV[keyIdx]
                    keyIdx = (keyIdx + 1) % keyV.size
                    v.keyRef = refFor(tr)
                    v.trigger(midi, pr, srD * 0.25, tone(p, (tr - Tracks.BASS).coerceIn(0, 2)))
                    v.note = -2
                }
            }
        }
    }

    private fun shot(p: Project, kind: Int) {
        if (kind <= 0 || kind >= OneShots.NAMES.size) return
        shots[shotIdx].trig(kind, srD * 240.0 / p.bpm)
        shotIdx = (shotIdx + 1) and 3
    }

    private fun refFor(track: Int): Int = when (track) { Tracks.BASS -> REF_BASS; Tracks.PAD -> REF_PAD; else -> REF_LEAD }

    private fun keyPreset(p: Project): Preset = when (keyTarget) {
        Tracks.BASS -> p.presetFor(Tracks.BASS)
        Tracks.PAD -> p.presetFor(Tracks.PAD)
        else -> p.presetFor(Tracks.LEAD)
    }

    private fun keyTone(p: Project): Double = tone(p, (keyTarget - Tracks.BASS).coerceIn(0, 2))

    private fun keyDown(p: Project, midi: Int) {
        val notes = IntArray(3)
        var count = 1
        notes[0] = midi
        var degree = -1
        if (keyChord) {
            // Dreiklang aus der Tonart auf der gedrückten Taste
            val rel = Math.floorMod(midi - p.root, 12)
            val base = midi - rel
            var d = 0
            var best = 99
            for (i in 0 until 7) {
                val dist = Math.abs(Scales.semis(p.scale, i) - rel)
                if (dist < best) { best = dist; d = i }
            }
            degree = d
            notes[0] = base + Scales.semis(p.scale, d)
            notes[1] = base + Scales.semis(p.scale, d + 2)
            notes[2] = base + Scales.semis(p.scale, d + 4)
            count = 3
        }
        if (keyArp) {
            // erster Ton: läuft der Sequencer, auf den nächsten Schritt warten, damit es im Takt bleibt
            if (heldCount == 0) { arpIdx = 0; arpClock = if (running && stepIndex >= 0) samplesToNext else 0.0 }
            for (i in 0 until count) if (heldCount < heldKey.size) {
                heldKey[heldCount] = midi; heldNote[heldCount] = notes[i]; heldCount++
            }
        } else {
            val pr = keyPreset(p)
            val t = keyTone(p)
            for (i in 0 until count) {
                val v = keyV[keyIdx]
                keyIdx = (keyIdx + 1) % keyV.size
                v.keyRef = refFor(keyTarget)
                v.trigger(notes[i], pr, srD * 20.0, t, if (count > 1) 0.7 else 1.0)
                v.note = midi
            }
            if (recArmed && running && stepIndex >= 0) {
                val pat = curPat
                if (pat != null) {
                    if (keyChord || keyTarget == Tracks.PAD) {
                        val d = if (degree >= 0) degree else Math.floorMod(Scales.nearestDegree(p.scale, Math.floorMod(midi - p.root, 12)), 7)
                        pat.chords[loopOrSecBar() and 3] = d
                    } else {
                        val late = 1.0 - samplesToNext / stepLen >= 0.5
                        val tgt = if (late) (curSt + 1) and 15 else curSt
                        writeNote(p, pat, midi, tgt)
                        if (late) { if (keyTarget == Tracks.BASS) suppressBass = tgt else suppressLead = tgt }
                    }
                    revision++
                }
            }
        }
    }

    private fun writeNote(p: Project, pat: Pat, midi: Int, stepPos: Int) {
        if (keyTarget == Tracks.BASS) {
            val d = Scales.nearestDegree(p.scale, midi - Scales.bassBase(p.root)) - curChordOff
            pat.bass[stepPos] = d.coerceIn(0, Pat.DEGREES - 1)
        } else {
            val d = Scales.nearestDegree(p.scale, midi - Scales.leadBase(p.root)) - (if (p.leadFollow) curChordOff else 0)
            pat.lead[stepPos] = d.coerceIn(0, Pat.DEGREES - 1)
        }
    }

    private fun keyUp(midi: Int) {
        for (v in keyV) if (v.note == midi) v.release()
        var n = 0
        for (i in 0 until heldCount) {
            if (heldKey[i] != midi) { heldKey[n] = heldKey[i]; heldNote[n] = heldNote[i]; n++ }
        }
        heldCount = n
    }

    /** Spielt den nächsten Ton der gehaltenen Tasten in der gewählten Spielweise. */
    private fun arpTick(p: Project, period: Double) {
        val n = heldCount
        if (n == 0) return
        for (i in 0 until n) sorted[i] = heldNote[i]
        if (arpMode != 4) {                         // 4 = in gespielter Reihenfolge
            for (i in 1 until n) {
                val x = sorted[i]
                var j = i - 1
                while (j >= 0 && sorted[j] > x) { sorted[j + 1] = sorted[j]; j-- }
                sorted[j + 1] = x
            }
        }
        val m = n * arpOctaves.coerceIn(1, 2)
        val k = when (arpMode) {
            1 -> m - 1 - arpIdx % m                 // ab
            2 -> if (m < 2) 0 else { val q = arpIdx % (2 * m - 2); if (q < m) q else 2 * m - 2 - q }   // auf und ab
            3 -> rnd.nextInt(m)                     // Zufall
            else -> arpIdx % m                      // auf / wie gespielt
        }
        val midi = sorted[k % n] + 12 * (k / n)
        arpIdx++
        val v = keyV[keyIdx]
        keyIdx = (keyIdx + 1) % keyV.size
        v.keyRef = refFor(keyTarget)
        v.trigger(midi, keyPreset(p), period * 0.8, keyTone(p))
        v.note = -2
        val pat = curPat
        if (recArmed && running && stepIndex >= 0 && pat != null && keyTarget != Tracks.PAD) {
            val late = 1.0 - samplesToNext / stepLen >= 0.5
            val tgt = if (late) (curSt + 1) and 15 else curSt
            writeNote(p, pat, midi, tgt)
            if (late) { if (keyTarget == Tracks.BASS) suppressBass = tgt else suppressLead = tgt }
            revision++
        }
    }

    companion object {
        val ARP_MODES = arrayOf("Auf", "Ab", "Auf + Ab", "Zufall", "Wie gespielt")
        val ARP_RATES = arrayOf("1/4", "1/8", "1/16", "1/32", "1/8 Triole", "1/16 Triole")
        /** Länge eines Arp-Tons in Sechzehnteln. */
        const val REF_BASS = 44
        const val REF_LEAD = 70
        const val REF_PAD = 56
        // Betonung je Sechzehntel innerhalb eines Schlags (1 = volle Stärke)
        private val HAT_GROOVE = doubleArrayOf(0.85, 0.66, 1.0, 0.74)
        private val PERC_GROOVE = doubleArrayOf(1.0, 0.82, 0.92, 0.78)
        private val NOTE_GROOVE = doubleArrayOf(1.0, 0.84, 0.94, 0.86)
        private val ARP_STEPS = doubleArrayOf(4.0, 2.0, 1.0, 0.5, 4.0 / 3.0, 2.0 / 3.0)
    }
}
