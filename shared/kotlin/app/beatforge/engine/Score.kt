package app.beatforge.engine

import app.beatforge.song.BAR
import app.beatforge.song.Clip
import app.beatforge.song.Kind
import app.beatforge.song.Lane
import app.beatforge.song.Place
import app.beatforge.song.Song
import app.beatforge.song.Track

/** Aufgenommener Gesang im Speicher (mono, 44,1 kHz). */
class Audio(val data: ShortArray)

/**
 * Spielfertige, unveränderliche Fassung einer Spur: alle Noten der Zeitachse nacheinander, mit eingerechnetem Swing.
 * Die Oberfläche baut sie nach jeder Änderung neu, der Ton-Thread liest sie nur.
 */
internal class TrackScore(
    val time: DoubleArray, val len: FloatArray, val pitch: IntArray, val vel: FloatArray,
    val segs: Array<Seg>, val auto: Array<Lane>
) {
    /** Erste Note ab einer Position. */
    fun seek(t: Double): Int {
        var lo = 0; var hi = time.size
        while (lo < hi) { val m = (lo + hi) ushr 1; if (time[m] < t - 1e-6) lo = m + 1 else hi = m }
        return lo
    }

    fun segAt(t: Double): Seg? {
        for (s in segs) if (t >= s.start - 1e-6 && t < s.end - 1e-6) return s
        return null
    }

    companion object { val EMPTY = TrackScore(DoubleArray(0), FloatArray(0), IntArray(0), FloatArray(0), emptyArray(), emptyArray()) }
}

/** Ein Abschnitt, in dem ein Baustein spielt. */
internal class Seg(val start: Double, val end: Double, val clipId: Int, val clipTicks: Int, val offset: Int, val fadeIn: Double, val fadeOut: Double, val lanes: Array<Lane>, val audio: Audio?) {
    /** Position innerhalb des Bausteins. */
    fun local(t: Double): Double { val x = t - start + offset; return x - Math.floor(x / clipTicks) * clipTicks }
    fun fade(t: Double): Double {
        var g = 1.0
        if (fadeIn > 0 && t < start + fadeIn) g = Math.min(g, (t - start) / fadeIn)
        if (fadeOut > 0 && t > end - fadeOut) g = Math.min(g, (end - t) / fadeOut)
        return if (g >= 1.0) 1.0 else Math.sin(g.coerceIn(0.0, 1.0) * Math.PI / 2)      // gleiche Leistung beim Überblenden
    }
}

internal class Score(val ids: IntArray, val tracks: Array<TrackScore>, val endTick: Double) {
    fun of(id: Int): TrackScore { val i = ids.indexOf(id); return if (i < 0) TrackScore.EMPTY else tracks[i] }
}

internal object Compiler {
    /** Swing: die zweite Sechzehntel jedes Achtels kommt später. */
    fun swing(t: Double, sw: Double): Double {
        if (sw <= 0.0) return t
        val p = t - Math.floor(t / 48.0) * 48.0
        val w = if (p < 24.0) p * (1.0 + sw) else 24.0 * (1.0 + sw) + (p - 24.0) * (1.0 - sw)
        return t - p + w
    }

    private class Acc { val t = ArrayList<Double>(); val l = ArrayList<Float>(); val p = ArrayList<Int>(); val v = ArrayList<Float>() }

    private fun addClip(a: Acc, c: Clip, from: Int, to: Int, offset: Int, sw: Double) {
        val L = c.ticks
        if (L <= 0) return
        var base = from - offset % L
        while (base < to) {
            for (n in c.notes) {
                val s = base + n.start
                if (s < from || s >= to || n.start >= L) continue
                val st = swing(s.toDouble(), sw)
                a.t.add(st); a.l.add(Math.max(2.0, swing(Math.min(s + n.len, to).toDouble(), sw) - st).toFloat()); a.p.add(n.pitch); a.v.add(n.vel)
            }
            base += L
        }
    }

    private fun finish(a: Acc, segs: List<Seg>, auto: List<Lane>): TrackScore {
        val idx = a.t.indices.sortedWith(compareBy({ a.t[it] }, { a.p[it] }))
        return TrackScore(DoubleArray(idx.size) { a.t[idx[it]] }, FloatArray(idx.size) { a.l[idx[it]] }, IntArray(idx.size) { a.p[idx[it]] }, FloatArray(idx.size) { a.v[idx[it]] }, segs.toTypedArray(), auto.toTypedArray())
    }

    private fun seg(t: Track, c: Clip, p: Place, audio: (String) -> Audio?) = Seg(
        p.bar * BAR.toDouble(), p.end * BAR.toDouble(), c.id, c.ticks, p.offset * BAR, p.fadeIn * BAR.toDouble(), p.fadeOut * BAR.toDouble(),
        c.lanes.toTypedArray(), if (t.kind == Kind.AUDIO) c.audio?.let(audio) else null
    )

    fun track(s: Song, t: Track, audio: (String) -> Audio?): TrackScore {
        val a = Acc(); val segs = ArrayList<Seg>()
        for (p in t.places) {
            val c = t.clip(p.clip) ?: continue
            addClip(a, c, p.bar * BAR, p.end * BAR, p.offset * BAR, s.swing.toDouble())
            segs.add(seg(t, c, p, audio))
        }
        return finish(a, segs, t.auto)
    }

    /** Ein einzelner Baustein als Schleife (Vorhören und Bearbeiten). */
    fun clip(s: Song, t: Track, c: Clip, audio: (String) -> Audio?): TrackScore {
        val a = Acc()
        addClip(a, c, 0, c.ticks, 0, s.swing.toDouble())
        return finish(a, listOf(seg(t, c, Place(c.id, 0, c.bars), audio)), emptyList())
    }

    fun song(s: Song, audio: (String) -> Audio?): Score {
        val tr = s.tracks
        return Score(IntArray(tr.size) { tr[it].id }, Array(tr.size) { track(s, tr[it], audio) }, s.bars * BAR.toDouble())
    }
}
