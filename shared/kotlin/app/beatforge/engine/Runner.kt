package app.beatforge.engine

import app.beatforge.song.*
import app.beatforge.sound.*
import kotlin.math.exp
import kotlin.math.sin

internal const val BLOCK = 32

/** Klangformung eines Kanals: Plugins, EQ, Filter, Verzerrung. Arbeitet auf L/R-Puffern. */
internal class Chain(private val sr: Double) {
    private val fx = TrackFx(sr)
    private val eq = Eq8(sr)
    private val lpL = Svf(sr); private val lpR = Svf(sr); private val hpL = Svf(sr); private val hpR = Svf(sr)
    private var fCur = 0.0

    /** @param stepPos Position in Sechzehnteln am Blockanfang, @param stepInc Zuwachs je Abtastwert (für das Gate) */
    fun process(s: Strip, filterAdd: Double, driveAdd: Double, l: DoubleArray, r: DoubleArray, n: Int, stepPos: Double, stepInc: Double) {
        var plug = false
        for (x in s.plug) if (x > 0f) { plug = true; break }
        if (plug) {
            fx.setup(s.plug)
            var sp = stepPos
            for (i in 0 until n) { fx.process(l[i], r[i], sp - Math.floor(sp)); l[i] = fx.outL; r[i] = fx.outR; sp += stepInc }
        }
        eq.setup(s.eq)
        if (eq.active) for (i in 0 until n) { l[i] = eq.process(0, l[i]); r[i] = eq.process(1, r[i]) }
        val f = (s.filter + filterAdd).coerceIn(-1.0, 1.0)
        fCur += (f - fCur) * 0.25
        if (fCur < -0.01) {
            val fc = 18000.0 * Math.pow(2.0, fCur * 8.2)
            lpL.glide(fc, 0.95, n); lpR.glide(fc, 0.95, n)
            for (i in 0 until n) { l[i] = lpL.lp(l[i]); r[i] = lpR.lp(r[i]) }
        } else if (fCur > 0.01) {
            val fc = 25.0 * Math.pow(2.0, fCur * 8.4)
            hpL.glide(fc, 0.95, n); hpR.glide(fc, 0.95, n)
            for (i in 0 until n) { l[i] = hpL.hp(l[i]); r[i] = hpR.hp(r[i]) }
        }
        val d = (s.drive + driveAdd).coerceIn(0.0, 1.0)
        if (d > 0.005) {
            val g = 1.0 + d * d * 14.0; val back = 1.0 / Math.pow(g, 0.62)
            for (i in 0 until n) { l[i] = sat(l[i] * g) * back; r[i] = sat(r[i] * g) * back }
        }
    }
}

/** Summen eines Blocks: trocken, Hall, Echo. */
internal class Bus {
    val l = DoubleArray(BLOCK); val r = DoubleArray(BLOCK)
    val revL = DoubleArray(BLOCK); val revR = DoubleArray(BLOCK)
    val del = DoubleArray(BLOCK)
    val duck = DoubleArray(BLOCK)
    fun clear(n: Int) { l.fill(0.0, 0, n); r.fill(0.0, 0, n); revL.fill(0.0, 0, n); revR.fill(0.0, 0, n); del.fill(0.0, 0, n) }
}

/** Blockweise geglättete Verstärkung (kein Knistern beim Drehen). */
internal class Ramp { var v = 0.0; fun inc(target: Double, n: Int) = (target - v) / n }

/** Klangerzeuger und Kanalzug einer Spur. Bleibt bestehen, solange es die Spur gibt. */
internal class Runner(val track: Track, private val sr: Double) {
    val id get() = track.id
    private val voices = if (track.kind == Kind.SYNTH) Array(VOICES) { Voice(sr, track.id * 31 + it) } else emptyArray()
    private val live = BooleanArray(VOICES)
    private val age = LongArray(VOICES)
    private var clock = 0L
    private var lastPitch = -1
    private val pads = if (track.kind == Kind.DRUMS) Array(Track.PADS) { PadRunner(sr, track.id * 131 + it) } else emptyArray()
    private val chain = Chain(sr)
    private val bl = DoubleArray(BLOCK); private val br = DoubleArray(BLOCK)
    private val gl = Ramp(); private val gr = Ramp(); private val sendR = Ramp(); private val sendD = Ramp()
    private var hold = 0
    /** Spitzenpegel für die Anzeige; die Oberfläche setzt ihn nach dem Lesen zurück. */
    @Volatile var peak = 0f
    // Gesang
    private val shift by lazy { PitchShifter(sr / 44100.0) }
    private val shift2 by lazy { PitchShifter(sr / 44100.0) }
    private val shift3 by lazy { PitchShifter(sr / 44100.0) }
    private val shift4 by lazy { PitchShifter(sr / 44100.0) }
    private val phoneHp = Svf(sr).also { it.set(420.0, 0.8) }
    private val phoneLp = Svf(sr).also { it.set(2900.0, 0.9) }
    private val dly = DoubleArray((sr * 0.05).toInt()); private var dw = 0
    private var robotPh = 0.0
    private var vGate = 0.0

    // Abspielzeiger
    var src: TrackScore = TrackScore.EMPTY
    var loopLen = 0.0
    var idx = 0
    var lastLocal = -1.0

    private val keyRef: Int get() = when (track.role) { Role.BASS -> 44; Role.CHORDS -> 56; else -> 68 }

    fun noteOn(pitch: Int, vel: Double, gate: Double, isLive: Boolean) {
        if (voices.isEmpty()) return
        val p = track.patch
        clock++
        val v: Int
        var from = -1
        if (p.mono) {
            v = 0
            if (voices[0].active) from = lastPitch
            for (i in 1 until VOICES) voices[i].release()
        } else v = pick(pitch)
        // Anschlagstärke: leise Töne sind leiser und dunkler
        voices[v].keyRef = keyRef
        voices[v].trigger(pitch, p.preset, gate, 1.0, 0.25 + 0.75 * vel, from, if (from >= 0) p.glide else 0.0)
        live[v] = isLive; age[v] = clock
        lastPitch = pitch
        hold = (sr * 0.4).toInt()
    }

    /** Freie Stimme suchen, sonst die leiseste ausklingende, sonst die älteste. */
    private fun pick(pitch: Int): Int {
        for (i in 0 until VOICES) if (voices[i].active && voices[i].note == pitch) return i
        for (i in 0 until VOICES) if (!voices[i].active) return i
        var b = -1; var q = 1e9
        for (i in 0 until VOICES) if (voices[i].releasing && voices[i].loudness < q) { q = voices[i].loudness; b = i }
        if (b >= 0) return b
        b = 0
        for (i in 1 until VOICES) if (age[i] < age[b]) b = i
        return b
    }

    fun liveOff(pitch: Int) { for (i in voices.indices) if (live[i] && voices[i].note == pitch) { voices[i].release(); live[i] = false } }

    /** @return true, wenn eine Kick ausgelöst wurde (für den Sidechain) */
    fun padOn(pad: Int, vel: Double, human: Double, noteSamples: Double, beatSamples: Double, kit: Boolean = true): Boolean {
        val p = track.pads.getOrNull(pad) ?: return false
        if (p.strip.mute) return false
        var anySolo = false
        for (q in track.pads) if (q.strip.solo) anySolo = true
        if (anySolo && !p.strip.solo) return false
        val s = DrumSounds.get(p.sound)
        if (s.cat == DrumSounds.HAT) for (o in pads) o.voice.choke()
        pads[pad].trig(s, vel, p, human, noteSamples, beatSamples)
        hold = (sr * 0.4).toInt()
        return s.cat == DrumSounds.KICK
    }

    fun allOff() {
        for (i in voices.indices) { voices[i].release(); live[i] = false }
        for (p in pads) p.voice.stop()
    }

    private fun lanes(seg: Seg?, tick: Double, pad: Int, out: DoubleArray) {
        out[Lane.VOL] = 1.0; out[Lane.FILTER] = 0.0; out[Lane.REV] = 0.0; out[Lane.DEL] = 0.0; out[Lane.PAN] = 0.0; out[Lane.DRIVE] = 0.0
        if (seg != null && seg.lanes.isNotEmpty()) {
            val st = seg.local(tick) / STEP
            for (l in seg.lanes) if (l.pad == pad) {
                val v = l.v; if (v.isEmpty()) continue
                // Stufen mit kurzer Überblendung am Ende: rhythmisch, aber ohne Knacken
                val i = st.toInt().coerceIn(0, v.size - 1); val fr = st - i
                val a = v[i].toDouble(); val b = v[(i + 1) % v.size].toDouble()
                add(out, l.param, if (fr > 0.75) a + (b - a) * (fr - 0.75) * 4 else a)
            }
        }
        if (pad < 0) for (l in src.auto) {
            val v = l.v; if (v.isEmpty()) continue
            val x = (tick / BEAT).coerceIn(0.0, v.size - 1.0); val i = x.toInt(); val a = v[i].toDouble(); val b = v[Math.min(i + 1, v.size - 1)].toDouble()
            add(out, l.param, a + (b - a) * (x - i))
        }
    }

    private fun add(out: DoubleArray, param: Int, v: Double) { if (param == Lane.VOL) out[0] *= v else out[param] += v }

    private val au = DoubleArray(Lane.NAMES.size)

    /** @param tick Position in der Quelle, @param audible Zielpegel 0/1 aus Mute, Solo und Vorhören */
    fun render(bus: Bus, n: Int, tick: Double, playing: Boolean, audible: Boolean, sidechain: Boolean, stepPos: Double, stepInc: Double, tps: Double) {
        val s = track.strip
        val seg = if (playing) src.segAt(tick) else null
        var active = hold > 0
        for (v in voices) if (v.active) { active = true; break }
        if (!active) for (p in pads) if (p.busy) { active = true; break }
        if (seg?.audio != null || vGate > 1e-4) active = true
        lanes(seg, tick, -1, au)
        val fade = seg?.fade(tick) ?: 1.0
        val g = if (audible) s.vol * s.vol * 1.5625 * au[Lane.VOL] * fade else 0.0        // 0,8 = 0 dB
        val pan = (s.pan + au[Lane.PAN]).coerceIn(-1.0, 1.0)
        val tl = g * (if (pan > 0) 1.0 - pan else 1.0); val tr = g * (if (pan < 0) 1.0 + pan else 1.0)
        val rv = (s.rev + au[Lane.REV]).coerceIn(0.0, 1.0); val dl = (s.del + au[Lane.DEL]).coerceIn(0.0, 1.0)
        if (!active) { gl.v = tl; gr.v = tr; sendR.v = rv; sendD.v = dl; return }
        if (hold > 0) hold -= n
        bl.fill(0.0, 0, n); br.fill(0.0, 0, n)
        for (v in voices) if (v.active) {
            for (i in 0 until n) { v.next(); bl[i] += v.outL; br[i] += v.outR }
            hold = Math.max(hold, (sr * 0.1).toInt())
        }
        if (track.kind == Kind.AUDIO) voice(seg, tick, tps, n)
        for (k in pads.indices) {
            val p = pads[k]
            if (!p.busy) continue
            lanes(seg, tick, k, au)
            p.render(track.pads[k].strip, au, bl, br, bus, (gl.v + gr.v) * 0.5, n, stepPos, stepInc)
            hold = Math.max(hold, (sr * 0.1).toInt())
        }
        if (pads.isNotEmpty()) lanes(seg, tick, -1, au)
        chain.process(s, au[Lane.FILTER], au[Lane.DRIVE], bl, br, n, stepPos, stepInc)
        val il = gl.inc(tl, n); val ir = gr.inc(tr, n); val iv = sendR.inc(rv, n); val id = sendD.inc(dl, n)
        val duck = if (sidechain) s.duck.toDouble() else 0.0
        var pk = 0.0
        for (i in 0 until n) {
            gl.v += il; gr.v += ir; sendR.v += iv; sendD.v += id
            val d = 1.0 - duck * bus.duck[i]
            val a = bl[i] * gl.v * d; val b = br[i] * gr.v * d
            bus.l[i] += a; bus.r[i] += b
            bus.revL[i] += a * sendR.v; bus.revR[i] += b * sendR.v
            bus.del[i] += (a + b) * 0.5 * sendD.v
            val m = Math.max(Math.abs(a), Math.abs(b)); if (m > pk) pk = m
        }
        if (pk > peak) peak = pk.toFloat()
    }

    private fun voice(seg: Seg?, tick: Double, tps: Double, n: Int) {
        val a = seg?.audio
        val fx = track.voice
        val ratio = 44100.0 / sr
        // Zeit seit Beginn des Bausteins in Abtastwerten der Aufnahme
        var x = if (seg != null) seg.local(tick) / tps * ratio else 0.0
        val pr = Math.pow(2.0, fx.pitch / 12.0); val hr = Math.pow(2.0, (fx.pitch + fx.harmony) / 12.0)
        for (i in 0 until n) {
            var y = 0.0
            val k = x.toInt()
            val has = a != null && k >= 0 && k + 1 < a.data.size
            if (has) { val fr = x - k; y = (a!!.data[k] + (a.data[k + 1] - a.data[k]) * fr) / 32768.0 }
            x += ratio
            vGate += ((if (has) 1.0 else 0.0) - vGate) * 0.003
            y *= vGate * 1.6
            var l = if (fx.pitch != 0f) shift.process(y, pr) else y
            if (fx.harmony != 0) l = l * 0.8 + shift2.process(y, hr) * 0.55
            if (fx.robot > 0f) {
                robotPh += 92.0 / sr; if (robotPh >= 1.0) robotPh -= 1.0
                l = l * (1.0 - fx.robot * 0.75) + l * sin(TWO_PI * robotPh) * 1.5 * fx.robot
            }
            if (fx.phone > 0f) l = l * (1.0 - fx.phone) + sat(phoneLp.lp(phoneHp.hp(l)) * 3.0) * 0.55 * fx.phone
            var r = l
            if (fx.double > 0f) {
                dly[dw] = l
                val p1 = dly[(dw + dly.size - (sr * 0.017).toInt()) % dly.size]; val p2 = dly[(dw + dly.size - (sr * 0.026).toInt()) % dly.size]
                if (++dw >= dly.size) dw = 0
                val dd = fx.double * 0.6
                r = l + shift4.process(p2, 0.9945) * dd; l += shift3.process(p1, 1.0055) * dd
            }
            bl[i] += l; br[i] += r
        }
    }

    companion object { const val VOICES = 10 }
}

/** Ein Drum-Pad mit eigenem Kanalzug. */
internal class PadRunner(private val sr: Double, id: Int) {
    val voice = DrumVoice(sr, id)
    private val chain = Chain(sr)
    private val l = DoubleArray(BLOCK); private val r = DoubleArray(BLOCK)
    private val gl = Ramp(); private val gr = Ramp()
    private var hold = 0
    private var fresh = true
    val busy: Boolean get() = voice.active || hold > 0

    fun trig(s: DrumSound, vel: Double, p: Pad, human: Double, noteSamples: Double, beatSamples: Double) {
        voice.trig(s, vel, p.tune.toDouble(), Math.pow(4.0, p.decay.toDouble()), human, noteSamples, beatSamples)
        if (!busy) fresh = true
        hold = (sr * 0.3).toInt()
    }

    fun render(s: Strip, au: DoubleArray, outL: DoubleArray, outR: DoubleArray, bus: Bus, trackGain: Double, n: Int, stepPos: Double, stepInc: Double) {
        if (voice.active) { for (i in 0 until n) { val x = voice.next() * GAIN; l[i] = x; r[i] = x } } else { l.fill(0.0, 0, n); r.fill(0.0, 0, n); hold -= n }
        chain.process(s, au[Lane.FILTER], au[Lane.DRIVE], l, r, n, stepPos, stepInc)
        val g = s.vol * s.vol * 1.5625 * au[Lane.VOL]
        val pan = (s.pan + au[Lane.PAN]).coerceIn(-1.0, 1.0)
        val tl = g * (if (pan > 0) 1.0 - pan else 1.0); val tr = g * (if (pan < 0) 1.0 + pan else 1.0)
        if (fresh) { gl.v = tl; gr.v = tr; fresh = false }
        val il = gl.inc(tl, n); val ir = gr.inc(tr, n)
        val rv = (s.rev + au[Lane.REV]).coerceIn(0.0, 1.0) * trackGain; val dl = (s.del + au[Lane.DEL]).coerceIn(0.0, 1.0) * trackGain
        for (i in 0 until n) {
            gl.v += il; gr.v += ir
            val a = l[i] * gl.v; val b = r[i] * gr.v
            outL[i] += a; outR[i] += b
            bus.revL[i] += a * rv; bus.revR[i] += b * rv; bus.del[i] += (a + b) * 0.5 * dl
        }
    }

    private companion object { const val GAIN = 0.72 }
}
