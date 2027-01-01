package app.beatforge.engine

import app.beatforge.song.*
import app.beatforge.sound.*
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.sin

/** Einstellungen der Tastatur: Akkorde und Arpeggio. */
class KeySettings {
    @Volatile var track = -1
    @Volatile var chord = 0
    @Volatile var arp = 0
    @Volatile var rate = 2
    @Volatile var octaves = 1
    @Volatile var gate = 0.6f
    @Volatile var record = false

    companion object {
        val CHORDS = arrayOf("Einzeln", "Dreiklang", "Septakkord", "Quinte", "Oktave", "Sus 2")
        val ARPS = arrayOf("Aus", "Auf", "Ab", "Auf + Ab", "Zufall", "Wie gespielt", "Akkord-Puls")
        val RATES = arrayOf("1/4", "1/8", "1/8 T", "1/16", "1/16 T", "1/32")
        val RATE_TICKS = intArrayOf(96, 48, 32, 24, 16, 12)
    }
}

private class Rec(val clip: Int, val start: Double, val pitch: Int, val vel: Float)

/** Ein über die Tastatur gespielter Ton, fertig für die Aufnahme. */
class Played(val track: Int, val clip: Int, val tick: Int, val len: Int, val pitch: Int, val vel: Float)

/**
 * Sequencer, Klangerzeugung und Mischung. Die Oberfläche übergibt fertige Stände über [publish];
 * alle Steuerbefehle laufen über eine Warteschlange, damit der Ton-Thread nie warten muss.
 */
class Engine(val sr: Int = 44100) {
    private val srD = sr.toDouble()

    private class State(val song: Song, val score: Score, val runners: Array<Runner>)
    @Volatile private var state: State? = null

    /**
     * Vorhören bzw. Bearbeiten eines Bausteins als Schleife.
     * alone: nur dieser Baustein ist zu hören. own: eigene Uhr ab 0; sonst läuft er im Takt des Songs mit.
     */
    internal class Solo(val track: Int, val score: TrackScore, val ticks: Int, val alone: Boolean, val own: Boolean)
    @Volatile internal var solo: Solo? = null

    val keys = KeySettings()
    val played = ConcurrentLinkedQueue<Played>()
    private val cmds = ConcurrentLinkedQueue<() -> Unit>()

    @Volatile var running = false; private set
    /** Am Songende angekommen (die Oberfläche quittiert es). */
    @Volatile var finished = false
    /** Aktuelle Position in Ticks; im Alleingang eines Bausteins die Position darin. */
    @Volatile var tick = 0.0; private set
    @Volatile var countIn = 0; private set
    @Volatile var peakL = 0f
    @Volatile var peakR = 0f
    /** Wie stark der Limiter gerade eingreift (1 = gar nicht). */
    @Volatile var limiting = 1f
    @Volatile var limiterOn = true
    @Volatile var outGain = 1.0
    @Volatile var stopAtEnd = true

    private val bus = Bus()
    private val hall = Hall(srD)
    private val echo = PingPong(sr)
    private val rumbleL = Svf(srD).also { it.set(24.0, 0.7) }
    private val rumbleR = Svf(srD).also { it.set(24.0, 0.7) }
    private var pos = 0.0
    private var countLeft = 0.0
    private var duckT = 1e9
    private var duckOut = 0.0
    private var compEnv = 0.0
    private val compAtt = 1.0 - decayMul(0.012, srD)
    private val compRel = 1.0 - decayMul(0.16, srD)
    private val mv = Ramp().also { it.v = 0.59 }
    // Limiter mit Vorausschau
    private val laN = (srD * 0.003).toInt()
    private val laL = DoubleArray(laN); private val laR = DoubleArray(laN)
    private var laI = 0
    private var limGain = 1.0; private var limHold = 1.0; private var limCnt = 0
    private val limAtt = 1.0 - Math.exp(-5.0 / laN)
    private val limRel = 1.0 - decayMul(0.12, srD)
    private var clickEnv = 0.0; private var clickPh = 0.0; private var clickF = 1000.0
    private val clickMul = decayMul(0.012, srD)
    private var lastBeat = -1L
    private val perf = Performer()

    // ------------------------------------------------------------ Steuerung (Oberfläche)

    /**
     * Neuen Stand übernehmen. Klangerzeuger vorhandener Spuren bleiben bestehen, damit nichts abreißt.
     * @param changed nur diese Spur neu berechnen (-1 = alle)
     */
    fun publish(song: Song, changed: Int = -1, audio: (String) -> Audio? = { null }) {
        val old = state
        val score = if (old != null && old.song === song && changed >= 0 && old.score.ids.contentEquals(IntArray(song.tracks.size) { song.tracks[it].id })) {
            Score(old.score.ids, Array(song.tracks.size) { i -> if (song.tracks[i].id == changed) Compiler.track(song, song.tracks[i], audio) else old.score.tracks[i] }, song.bars * BAR.toDouble())
        } else Compiler.song(song, audio)
        val runners = Array(song.tracks.size) { i -> val t = song.tracks[i]; old?.runners?.firstOrNull { it.track === t } ?: Runner(t, srD) }
        state = State(song, score, runners)
    }

    /** Baustein als Schleife einspeisen; null beendet das Vorhören. */
    fun setSolo(song: Song, track: Track?, clip: Clip?, alone: Boolean, own: Boolean, audio: (String) -> Audio? = { null }) {
        solo = if (track == null || clip == null) null else Solo(track.id, Compiler.clip(song, track, clip, audio), clip.ticks, alone, own)
    }

    fun play(fromTick: Double, countInBars: Int = 0) { finished = false; cmds.add { start(fromTick, countInBars) } }
    fun stop() { cmds.add { halt() } }
    fun seek(t: Double) { cmds.add { pos = t; tick = t; for (r in state?.runners ?: emptyArray()) { r.lastLocal = -1.0; r.allOff() } } }

    fun keyDown(k: Int, vel: Float = 0.85f) { cmds.add { perf.down(k, vel) } }
    fun keyUp(k: Int) { cmds.add { perf.up(k) } }
    fun keysOff() { cmds.add { perf.reset() } }

    /** Einen Ton oder ein Pad kurz anspielen. */
    fun audition(track: Int, pitch: Int, vel: Float = 0.85f) {
        cmds.add {
            val st = state; val r = st?.runners?.firstOrNull { it.id == track }
            if (st != null && r != null) {
                if (r.track.kind == Kind.DRUMS) { if (r.padOn(pitch, vel.toDouble(), 0.0, srD * 1.5, srD * 60.0 / st.song.bpm)) duckT = 0.0 }
                else r.noteOn(pitch, vel.toDouble(), srD * 0.28, false)
            }
        }
    }

    fun level(track: Int): Float { val r = state?.runners?.firstOrNull { it.id == track } ?: return 0f; val p = r.peak; r.peak = 0f; return p }

    // ------------------------------------------------------------ Ton-Thread

    internal fun start(from: Double, countInBars: Int) {
        pos = from; tick = from; running = true; finished = false
        countLeft = countInBars * BAR.toDouble(); lastBeat = -1
        for (r in state?.runners ?: emptyArray()) r.lastLocal = -1.0
    }

    private fun halt() {
        running = false; countIn = 0; countLeft = 0.0
        for (r in state?.runners ?: emptyArray()) r.allOff()
    }

    private fun audible(r: Runner, sl: Solo?, anySolo: Boolean): Boolean {
        if (sl != null && sl.alone) return r.id == sl.track || r.id == keys.track
        val s = r.track.strip
        return !s.mute && (!anySolo || s.solo)
    }

    /** @param out verschränkt L/R */
    fun render(out: FloatArray, frames: Int) {
        while (true) { val c = cmds.poll() ?: break; c() }
        val st = state
        if (st == null) { out.fill(0f, 0, frames * 2); return }
        val song = st.song
        val tps = song.bpm * BEAT / 60.0 / srD
        hall.setup(song.room.toDouble(), song.roomDamp.toDouble())
        echo.setTime((song.echoSteps * STEP / tps).toInt()); echo.feedback = song.echoFeedback.toDouble()
        var done = 0
        while (done < frames) {
            var n = Math.min(BLOCK, frames - done)
            val sl = solo
            var anySolo = false
            for (r in st.runners) if (r.track.strip.solo) anySolo = true
            val counting = running && countLeft > 0
            if (counting) n = Math.min(n, Math.max(1, Math.ceil(countLeft / tps).toInt()))
            var loopA = 0.0; var loopB = 0.0
            if (running && !counting) {
                if (sl != null && sl.own) { loopA = 0.0; loopB = sl.ticks.toDouble() }
                else if (song.loopOn && song.loopTo > song.loopFrom) { loopA = song.loopFrom * BAR.toDouble(); loopB = song.loopTo * BAR.toDouble() }
                if (loopB > loopA && pos >= loopB - 1e-6 && (pos < loopB + BAR || sl != null && sl.own)) {
                    pos = loopA + (pos - loopB) % (loopB - loopA)
                    for (r in st.runners) r.lastLocal = -1.0
                    perf.wrapped()
                }
                if (loopB <= loopA && sl == null && pos >= st.score.endTick) {
                    if (stopAtEnd) { finished = true; halt() }
                }
            }
            if (running && !counting) {
                if (loopB > pos) n = Math.min(n, Math.max(1, Math.ceil((loopB - pos) / tps).toInt()))
                // Noten auslösen und den Block genau bis zur nächsten Note schneiden
                for (i in st.runners.indices) {
                    val r = st.runners[i]
                    val own = sl != null && sl.track == r.id
                    val src = if (own) sl!!.score else st.score.tracks[i]
                    val loop = if (own) sl!!.ticks.toDouble() else 0.0
                    val local = if (loop > 0) pos - Math.floor(pos / loop + 1e-9) * loop else pos
                    if (r.src !== src || r.lastLocal < 0 || local < r.lastLocal - 1e-3) { r.src = src; r.loopLen = loop; r.idx = src.seek(if (r.lastLocal < 0 || local < r.lastLocal - 1e-3) local - tps else Math.max(local, r.lastLocal + 1e-6)) }
                    r.lastLocal = local
                    if (loop > 0) n = Math.min(n, Math.max(1, Math.ceil((loop - local) / tps).toInt()))
                    val hear = audible(r, sl, anySolo)
                    while (r.idx < src.time.size && src.time[r.idx] <= local + tps * 0.5) {
                        val k = r.idx++
                        if (!hear && !(sl == null)) continue
                        val len = src.len[k] / tps
                        if (r.track.kind == Kind.DRUMS) { if (r.padOn(src.pitch[k], src.vel[k].toDouble(), song.human.toDouble(), len, BEAT / tps) && hear) duckT = 0.0 }
                        else if (r.track.kind == Kind.SYNTH) r.noteOn(src.pitch[k], src.vel[k].toDouble(), len, false)
                    }
                    if (r.idx < src.time.size) n = Math.min(n, Math.max(1, Math.ceil((src.time[r.idx] - local) / tps).toInt()))
                }
            }
            n = perf.step(st, n, tps)
            // Metronom / Einzähler
            if (running && (counting || song.metronome)) {
                val t = if (counting) countLeft - 1e-6 else pos
                val beat = if (counting) Math.ceil(t / BEAT).toLong() else Math.floor(t / BEAT + 1e-9).toLong()
                if (beat != lastBeat) { lastBeat = beat; clickEnv = 1.0; clickPh = 0.0; clickF = if (beat % 4 == 0L) 1700.0 else 1100.0 }
                countIn = if (counting) ((beat - 1) % 4 + 1).toInt() else 0
            } else countIn = 0
            mix(st, sl, anySolo, out, done, n, tps)
            if (running) { if (counting) { countLeft -= n * tps; if (countLeft <= 1e-9) { countLeft = 0.0; lastBeat = -1 } } else pos += n * tps }
            tick = pos
            done += n
        }
    }

    private fun mix(st: State, sl: Solo?, anySolo: Boolean, out: FloatArray, off: Int, n: Int, tps: Double) {
        val song = st.song
        bus.clear(n)
        // Ducking-Kurve: schnell runter, weich wieder hoch, passend zum Tempo
        val T = Math.min(0.36, 0.7 * 60.0 / song.bpm) * srD
        for (i in 0 until n) {
            val d = if (duckT < T) { val x = 1.0 - duckT / T; x * Math.sqrt(x) } else 0.0
            duckT += 1.0
            duckOut += (d - duckOut) * 0.02
            bus.duck[i] = duckOut
        }
        val stepInc = tps / STEP; val stepPos = (if (running) pos else perf.free) / STEP
        for (r in st.runners) {
            val local = if (r.loopLen > 0) pos - Math.floor(pos / r.loopLen) * r.loopLen else pos
            r.render(bus, n, local, running && countLeft <= 0, audible(r, sl, anySolo), song.sidechain, stepPos, stepInc, tps)
        }
        val target = song.masterVol * song.masterVol * 0.82; val inc = mv.inc(target, n)
        val comp = song.masterComp.toDouble(); val makeup = Math.pow(10.0, comp * 3.2 / 20.0); val thr = 0.34 - comp * 0.16
        val og = outGain
        var pl = 0.0; var pr = 0.0
        for (i in 0 until n) {
            hall.process(bus.revL[i], bus.revR[i])
            echo.process(bus.del[i])
            mv.v += inc
            var l = (bus.l[i] + hall.outL * 0.9 + echo.outL * 0.8) * mv.v
            var r = (bus.r[i] + hall.outR * 0.9 + echo.outR * 0.8) * mv.v
            l = rumbleL.hp(l); r = rumbleR.hp(r)
            if (comp > 0.01) {
                val pk = Math.max(Math.abs(l), Math.abs(r))
                compEnv += (pk - compEnv) * (if (pk > compEnv) compAtt else compRel)
                var g = makeup
                if (compEnv > thr) g *= Math.pow(thr / compEnv, comp * 0.55)
                l *= g; r *= g
            }
            l *= og; r *= og
            if (clickEnv > 1e-4) {
                clickPh += clickF / srD; if (clickPh >= 1.0) clickPh -= 1.0
                val c = sin(TWO_PI * clickPh) * clickEnv * 0.35
                l += c; r += c; clickEnv *= clickMul
            }
            if (limiterOn) {
                val pk = Math.max(Math.abs(l), Math.abs(r))
                val want = if (pk > CEIL) CEIL / pk else 1.0
                if (want <= limHold) { limHold = want; limCnt = laN } else if (--limCnt <= 0) limHold = want
                limGain += (limHold - limGain) * (if (limHold < limGain) limAtt else limRel)
                val a = laL[laI]; val b = laR[laI]
                laL[laI] = l; laR[laI] = r
                if (++laI >= laN) laI = 0
                l = (a * limGain).coerceIn(-CEIL, CEIL); r = (b * limGain).coerceIn(-CEIL, CEIL)
            }
            val o = (off + i) * 2
            out[o] = l.toFloat(); out[o + 1] = r.toFloat()
            val al = Math.abs(l); val ar = Math.abs(r)
            if (al > pl) pl = al; if (ar > pr) pr = ar
        }
        if (pl > peakL) peakL = pl.toFloat(); if (pr > peakR) peakR = pr.toFloat()
        if (limGain < limiting) limiting = limGain.toFloat()
    }

    /** Spielt die Tastatur: Akkorde, Arpeggio und Aufnahme. */
    private inner class Performer {
        private val held = ArrayList<Int>()
        private val sounding = HashMap<Int, IntArray>()
        private val order = ArrayList<Int>()
        /** Freilaufende Uhr, wenn der Song steht. */
        var free = 0.0
        private var nextAt = -1.0
        private var step = 0
        private val rnd = Noise(4711)
        private val rec = ArrayList<Rec>()

        private fun runner() = state?.runners?.firstOrNull { it.id == keys.track }

        private fun chord(k: Int): IntArray {
            val s = state?.song ?: return intArrayOf(k)
            if (keys.chord == 0) return intArrayOf(k)
            if (keys.chord == 4) return intArrayOf(k, k + 12)
            val d = Theory.degree(s.root, s.scale, k)
            val degs = when (keys.chord) { 1 -> intArrayOf(0, 2, 4); 2 -> intArrayOf(0, 2, 4, 6); 3 -> intArrayOf(0, 4, 7); else -> intArrayOf(0, 1, 4) }
            return IntArray(degs.size) { if (it == 0) k else Theory.midi(s.root, s.scale, d + degs[it]) }
        }

        /** Stelle im Baustein, an der gerade aufgenommen wird. */
        private fun where(r: Runner): Pair<Int, Double>? {
            if (!running || countLeft > 0) return null
            val sl = solo
            if (sl != null && sl.track == r.id) return (sl.score.segs.firstOrNull()?.clipId ?: return null) to (pos % sl.ticks)
            val seg = r.src.segAt(pos) ?: return null
            return seg.clipId to seg.local(pos)
        }

        private fun on(r: Runner, p: Int, vel: Float, gate: Double) {
            if (r.track.kind == Kind.DRUMS) {
                if (r.padOn(p, vel.toDouble(), 0.0, srD, srD * 60 / (state?.song?.bpm ?: 120))) duckT = 0.0
                if (keys.record) where(r)?.let { (c, t) -> played.add(Played(r.id, c, t.toInt(), STEP, p, vel)) }
                return
            }
            r.noteOn(p, vel.toDouble(), gate, gate > srD * 30)
            if (keys.record) where(r)?.let { (c, t) ->
                if (gate < srD * 30) { val tps = (state?.song?.bpm ?: 120) * BEAT / 60.0 / srD; played.add(Played(r.id, c, t.toInt(), Math.max(6, (gate * tps).toInt()), p, vel)) }
                else rec.add(Rec(c, t, p, vel))
            }
        }

        private fun off(r: Runner, p: Int) {
            r.liveOff(p)
            val i = rec.indexOfFirst { it.pitch == p }
            if (i >= 0) { val e = rec.removeAt(i); val w = where(r); val end = if (w != null && w.first == e.clip && w.second > e.start) w.second else e.start + BEAT; played.add(Played(r.id, e.clip, e.start.toInt(), Math.max(6, (end - e.start).toInt()), p, e.vel)) }
        }

        fun wrapped() { /* gehaltene Töne enden in off() mit einer Viertel Länge */ }

        fun down(k: Int, vel: Float) {
            val r = runner() ?: return
            if (k !in held) held.add(k)
            if (r.track.kind == Kind.DRUMS) { on(r, k, vel, 0.0); return }
            if (keys.arp == 0) {
                val c = chord(k); sounding[k] = c
                val v = if (c.size > 1) vel * 0.85f else vel
                for (p in c) on(r, p, v, srD * 600)
            } else {
                for (p in chord(k)) if (p !in order) order.add(p)
                if (held.size == 1) { step = 0; nextAt = -1.0 }
            }
        }

        fun up(k: Int) {
            held.remove(k)
            val r = runner() ?: return
            sounding.remove(k)?.let { c -> for (p in c) if (sounding.values.none { p in it }) off(r, p) }
            if (keys.arp != 0) { order.clear(); for (h in held) for (p in chord(h)) if (p !in order) order.add(p) }
        }

        fun reset() { held.clear(); order.clear(); sounding.clear(); rec.clear(); nextAt = -1.0; for (r in state?.runners ?: emptyArray()) if (!running) r.allOff() else if (r.id == keys.track) for (p in 0..127) r.liveOff(p) }

        /** Arpeggio takten; kürzt den Block bis zum nächsten Schlag. */
        fun step(st: State, n0: Int, tps: Double): Int {
            var n = n0
            val now = if (running && countLeft <= 0) pos else free
            if (keys.arp != 0 && order.isNotEmpty()) {
                val rate = KeySettings.RATE_TICKS[keys.rate.coerceIn(0, 5)].toDouble()
                // läuft der Song, rastet das Arpeggio auf seinem Raster ein
                if (nextAt < 0 || nextAt > now + rate * 1.01 || nextAt < now - rate) nextAt = if (running) Math.ceil((now - 2.0) / rate) * rate else now
                if (nextAt <= now + tps * 0.5) {
                    runner()?.let { fire(it, rate, tps) }
                    nextAt += rate
                }
                n = Math.min(n, Math.max(1, Math.ceil((nextAt - now) / tps).toInt()))
            }
            if (!(running && countLeft <= 0)) free += n * tps
            return n
        }

        private fun fire(r: Runner, rate: Double, tps: Double) {
            val oct = keys.octaves.coerceIn(1, 3)
            val base = if (keys.arp == 5) order else order.sorted()
            val total = base.size * oct
            fun at(i: Int) = base[i % base.size] + 12 * (i / base.size)
            val gate = rate / tps * keys.gate
            val vel = if (step % 4 == 0) 0.9f else 0.72f
            when (keys.arp) {
                2 -> on(r, at(total - 1 - step % total), vel, gate)
                3 -> { val cyc = Math.max(1, total * 2 - 2); val k = step % cyc; on(r, at(if (k < total) k else cyc - k), vel, gate) }
                4 -> on(r, at(((rnd.next() * 0.5 + 0.5) * total).toInt().coerceIn(0, total - 1)), vel, gate)
                6 -> for (i in base.indices) on(r, base[i] + 12 * (step % oct), vel * 0.8f, gate)
                else -> on(r, at(step % total), vel, gate)
            }
            step++
        }
    }

    companion object { const val CEIL = 0.97 }
}
