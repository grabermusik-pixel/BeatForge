package app.beatforge.song

import kotlin.random.Random

/** Aufbau auf der Zeitachse: Vorlagen, Abschnitts-Werkzeuge und fließende Übergänge. */
object Arranger {
    class Template(val name: String, val info: String, val parts: List<Pair<Int, Int>>) { val bars: Int get() = parts.sumOf { it.second } }

    private val SHORT = Template("Kurz", "etwa zwei Minuten, direkt auf den Punkt", listOf(Part.INTRO to 8, Part.BUILD to 8, Part.DROP to 16, Part.BREAK to 8, Part.DROP to 16, Part.OUTRO to 8))
    private val DJ = Template("DJ-Track", "langes Intro und Outro nur mit Drums, ideal zum Mixen", listOf(Part.INTRO to 16, Part.BUILD to 16, Part.DROP to 32, Part.BREAK to 16, Part.BUILD to 8, Part.DROP to 32, Part.OUTRO to 16))
    private val LONG = Template("Große Bögen", "langer Aufbau und großes Break", listOf(Part.INTRO to 32, Part.BUILD to 16, Part.DROP to 32, Part.BREAK to 32, Part.BUILD to 16, Part.DROP to 32, Part.OUTRO to 32))
    private val VOCAL = Template("Song mit Gesang", "Strophe und Refrain im Wechsel", listOf(Part.INTRO to 8, Part.VERSE to 16, Part.BUILD to 8, Part.CHORUS to 16, Part.VERSE to 16, Part.BUILD to 8, Part.CHORUS to 16, Part.BREAK to 8, Part.CHORUS to 16, Part.OUTRO to 8))
    private val ARC = Template("Ambient-Bogen", "langsam füllen und wieder ausklingen", listOf(Part.INTRO to 8, Part.BUILD to 8, Part.DROP to 16, Part.BREAK to 8, Part.DROP to 16, Part.OUTRO to 8))

    fun templates(s: Style): List<Template> = when (s) {
        Style.AMBIENT -> listOf(ARC, VOCAL)
        Style.PROGRESSIVE, Style.TRANCE, Style.MELODIC_TECHNO -> listOf(DJ, SHORT, LONG, VOCAL)
        else -> listOf(DJ, SHORT, VOCAL, LONG)
    }

    // ------------------------------------------------------------ Song bauen

    private fun named(t: Track, vararg names: String): Clip? { for (n in names) t.clips.firstOrNull { it.name == n }?.let { return it }; return t.clips.firstOrNull() }

    fun build(s: Song, tpl: Template, rnd: Random) {
        var bar = 0
        s.parts = tpl.parts.map { (ty, n) -> Part(ty, bar, n).also { bar += n } }
        for (t in s.tracks) { t.places.clear(); t.auto.clear() }
        var peaks = 0
        for ((i, p) in s.parts.withIndex()) { fillPart(s, p, i, peaks); if (Part.isPeak(p.type)) peaks++ }
        smooth(s)
    }

    /** Einen Abschnitt mit den passenden Bausteinen füllen. Innerhalb des Abschnitts kommt alle 8 Takte etwas dazu. */
    fun fillPart(s: Song, p: Part, index: Int, peaksBefore: Int) {
        val amb = s.style == Style.AMBIENT
        val a = p.bar; val n = p.bars; val e = p.end
        val q = if (n >= 16) 8 else n / 2                        // Länge einer Stufe
        for (t in s.tracks) {
            if (t.role == Role.VOCAL) continue
            t.clearRange(a, e)
            fun put(c: Clip?, from: Int, to: Int) { if (c != null && to > from) t.put(c.id, from, to - from) }
            when (t.role) {
                Role.DRUMS -> when (p.type) {
                    Part.INTRO -> if (!amb) { if (n >= 16) { put(named(t, "Nur Kick"), a, a + n / 4); put(named(t, "Kick + Hats"), a + n / 4, a + n / 2); put(named(t, "Voll"), a + n / 2, e) } else put(named(t, "Kick + Hats"), a, e) }
                    Part.VERSE -> put(named(t, if (amb) "Ohne Kick" else "Kick + Hats"), a, e)
                    Part.BUILD -> { put(named(t, if (amb) "Ohne Kick" else if (n >= 16) "Voll" else "Kick + Hats"), a, e - Math.min(2, n / 4)); if (!amb) put(named(t, "Ohne Kick"), e - Math.min(2, n / 4), e) }
                    Part.DROP, Part.CHORUS -> put(named(t, "Voll"), a, e)
                    Part.BREAK -> if (amb || n >= 32) put(named(t, "Ohne Kick"), e - n / 4, e)
                    Part.OUTRO -> if (!amb) { if (n >= 16) { put(named(t, "Voll"), a, a + n / 2); put(named(t, "Kick + Hats"), a + n / 2, e - n / 4); put(named(t, "Nur Kick"), e - n / 4, e) } else put(named(t, "Kick + Hats"), a, e) }
                }
                Role.BASS -> when (p.type) {
                    Part.INTRO -> if (n >= 32) put(named(t, "A"), e - 8, e)
                    Part.VERSE -> put(named(t, "A"), a, e)
                    Part.BUILD -> if (n >= 16) put(named(t, "A"), a + n / 2, e - 2) else put(named(t, "A"), a, e - Math.min(2, n / 4))
                    Part.DROP, Part.CHORUS -> { if (n >= 32) { put(named(t, "A"), a, a + n / 2); put(named(t, "B"), a + n / 2, a + n * 3 / 4); put(named(t, "A"), a + n * 3 / 4, e) } else put(named(t, if (peaksBefore % 2 == 1) "B" else "A"), a, e) }
                    Part.BREAK -> if (amb) put(named(t, "A"), a, e)
                    Part.OUTRO -> if (!amb && n >= 16) put(named(t, "A"), a, a + n / 2)
                }
                Role.CHORDS -> when (p.type) {
                    Part.INTRO -> if (amb) put(named(t, "Weit"), a, e) else if (n >= 32) put(named(t, "A"), e - 8, e)
                    Part.VERSE, Part.BUILD -> put(named(t, if (p.type == Part.VERSE) "Weit" else "A"), if (p.type == Part.BUILD && n >= 16) a + n / 4 else a, e)
                    Part.DROP, Part.CHORUS -> put(named(t, "A"), a, e)
                    Part.BREAK -> put(named(t, "Weit"), a, e)
                    Part.OUTRO -> put(named(t, if (amb) "Weit" else "A"), a, if (amb) e else a + n / 4)
                }
                Role.LEAD -> when (p.type) {
                    Part.DROP, Part.CHORUS -> {
                        if (n >= 32) { if (peaksBefore == 0) { put(named(t, "A"), a + q, a + 2 * q); put(named(t, "B"), a + 2 * q, a + 3 * q); put(named(t, "A"), a + 3 * q, e) } else { put(named(t, "A"), a, a + q); put(named(t, "B"), a + q, a + 2 * q); put(named(t, "A"), a + 2 * q, a + 3 * q); put(named(t, "B"), a + 3 * q, e) } }
                        else { put(named(t, "A"), a, a + n / 2); put(named(t, "B"), a + n / 2, e) }
                    }
                    Part.BREAK -> put(named(t, "Ruhig"), if (n >= 16) a + 4 else a, e)
                    Part.BUILD -> if (amb) put(named(t, "Ruhig"), a, e) else if (peaksBefore > 0) put(named(t, "A"), a, e)
                }
                Role.ARP -> when (p.type) {
                    Part.INTRO -> if (!amb && n >= 16) put(named(t, "A"), e - 8, e)
                    Part.BUILD -> put(named(t, "A"), a, e)
                    Part.DROP, Part.CHORUS -> if (n >= 32) { put(named(t, "A"), a + n / 2, a + n * 3 / 4); put(named(t, "B"), a + n * 3 / 4, e) } else if (peaksBefore > 0) put(named(t, "B"), a + n / 2, e)
                    Part.BREAK -> if (n >= 16) put(named(t, "A"), e - n / 2, e)
                    Part.OUTRO -> if (amb) put(named(t, "A"), a, a + n / 2)
                }
                else -> {}
            }
        }
    }

    // ------------------------------------------------------------ Fließende Übergänge

    private fun fxClip(t: Track, k: Composer.Fx): Clip = t.clips.firstOrNull { it.name == k.label } ?: Clip(t.nextClipId(), k.label, k.bars).also { Composer.fx(it, k); t.clips.add(it) }

    /**
     * Abschnitte verschmelzen: Riser vor Höhepunkten, Einschlag auf den Einsatz, Drum-Fills alle 8 Takte,
     * Filterfahrten im Aufbau und weiche Blenden an den Rändern.
     */
    fun smooth(s: Song) {
        val parts = s.parts
        if (parts.isEmpty()) return
        val fx = s.tracks.firstOrNull { it.role == Role.FX }
        val drums = s.tracks.firstOrNull { it.role == Role.DRUMS }
        fx?.places?.clear()
        for ((i, p) in parts.withIndex()) {
            val next = parts.getOrNull(i + 1)
            if (fx != null) {
                if (next != null && Part.isPeak(next.type)) { val k = if (p.bars >= 16) Composer.Fx.RISE8 else Composer.Fx.RISE4; if (p.bars >= k.bars) fx.put(fxClip(fx, k).id, p.end - k.bars, k.bars) }
                else if (next != null && p.bars >= 4) fx.put(fxClip(fx, Composer.Fx.SWELL).id, p.end - 1, 1)
                if (i > 0) { if (Part.isPeak(p.type)) fx.put(fxClip(fx, Composer.Fx.HIT).id, p.bar, 1) else if (p.type == Part.BREAK || p.type == Part.OUTRO) fx.put(fxClip(fx, Composer.Fx.DOWN).id, p.bar, 2) }
            }
            // Fill im letzten Takt jeder 8-Takt-Phrase, solange die Drums durchlaufen
            if (drums != null && s.style != Style.AMBIENT) {
                val fill = drums.clips.firstOrNull { it.name == "Fill" }; val full = drums.clips.firstOrNull { it.name == "Voll" }
                if (fill != null && full != null) { var b = p.bar + 7; while (b < p.end) { val at = drums.placeAt(b); if (at != null && at.clip == full.id && (Part.isPeak(p.type) || b == p.end - 1)) drums.put(fill.id, b, 1); b += 8 } }
            }
        }
        for (t in s.tracks) if (t.role == Role.CHORDS || t.role == Role.ARP || t.role == Role.LEAD) {
            for (q in t.places) {
                val before = t.places.any { it.end == q.bar }; val after = t.places.any { it.bar == q.end }
                val part = s.partAt(q.bar); val start = part == null || q.bar > part.bar
                // Spuren, die mitten im Abschnitt dazukommen, blenden ein; vor Höhepunkten bleibt der Einsatz hart
                q.fadeIn = if (!before && (start || !Part.isPeak(part!!.type)) && q.bars >= 4) Math.min(2, q.bars / 2) else 0
                q.fadeOut = if (!after && q.bars >= 4 && s.parts.none { it.bar == q.end && Part.isPeak(it.type) }) Math.min(2, q.bars / 2) else 0
            }
            // Filter öffnet sich im Aufbau und schließt sich im Outro
            t.auto.removeAll { it.param == Lane.FILTER }
            val v = FloatArray(Math.max(1, s.bars * 4)); var any = false
            for (p in parts) for (b in p.bar * 4 until p.end * 4) if (b < v.size) {
                val x = (b - p.bar * 4) / (p.bars * 4f)
                if (p.type == Part.BUILD) { v[b] = -0.42f * (1f - x); any = true }
                if (p.type == Part.OUTRO) { v[b] = -0.45f * x; any = true }
            }
            if (any) t.auto.add(Lane(Lane.FILTER, -1, v))
        }
    }

    // ------------------------------------------------------------ Abschnitte bearbeiten

    private class Slice(val places: List<List<Place>>, val auto: List<List<Lane>>, val bars: Int)

    private fun slice(s: Song, from: Int, to: Int): Slice = Slice(
        s.tracks.map { t -> t.places.filter { it.end > from && it.bar < to }.map { p ->
            val a = Math.max(p.bar, from); val e = Math.min(p.end, to); val len = t.clip(p.clip)?.bars ?: 1
            Place(p.clip, a - from, e - a, if (a == p.bar) p.fadeIn else 0, if (e == p.end) p.fadeOut else 0, (p.offset + a - p.bar) % len)
        } },
        s.tracks.map { t -> t.auto.map { l -> Lane(l.param, l.pad, FloatArray((to - from) * 4) { l.v.getOrElse(from * 4 + it) { Lane.NEUTRAL[l.param] } }) } },
        to - from
    )

    /** Leere Takte einfügen: alles danach rückt nach hinten. */
    fun insertBars(s: Song, at: Int, n: Int) {
        for (t in s.tracks) {
            val out = ArrayList<Place>()
            for (p in t.places) {
                if (p.end <= at) out.add(p)
                else if (p.bar >= at) { p.bar += n; out.add(p) }
                else { val len = t.clip(p.clip)?.bars ?: 1; out.add(Place(p.clip, p.bar, at - p.bar, p.fadeIn, 0, p.offset)); out.add(Place(p.clip, at + n, p.end - at, 0, p.fadeOut, (p.offset + at - p.bar) % len)) }
            }
            t.places = out
            for (l in t.auto) { val o = l.v; val k = (at * 4).coerceAtMost(o.size); val fillV = if (o.isEmpty()) Lane.NEUTRAL[l.param] else o[(k - 1).coerceAtLeast(0)]; l.v = FloatArray(o.size + n * 4) { if (it < k) o[it] else if (it < k + n * 4) fillV else o[it - n * 4] } }
        }
        for (p in s.parts) if (p.bar >= at) p.bar += n else if (p.end > at) p.bars += n
    }

    fun removeBars(s: Song, from: Int, to: Int) {
        val n = to - from
        for (t in s.tracks) {
            t.clearRange(from, to)
            for (p in t.places) if (p.bar >= to) p.bar -= n
            for (l in t.auto) { val o = l.v; val a = (from * 4).coerceAtMost(o.size); val b = (to * 4).coerceAtMost(o.size); l.v = o.copyOfRange(0, a) + o.copyOfRange(b, o.size) }
        }
        val out = ArrayList<Part>()
        for (p in s.parts) { val a = if (p.bar < from) p.bar else Math.max(from, p.bar - n); val e = if (p.end <= from) p.end else if (p.end <= to) from else p.end - n; if (e > a) out.add(Part(p.type, a, e - a)) }
        s.parts = out
    }

    private fun paste(s: Song, sl: Slice, at: Int) {
        for ((i, t) in s.tracks.withIndex()) {
            t.clearRange(at, at + sl.bars)
            for (p in sl.places[i]) t.places.add(Place(p.clip, p.bar + at, p.bars, p.fadeIn, p.fadeOut, p.offset))
            t.places.sortBy { it.bar }
            for (l in sl.auto[i]) { val d = t.auto.firstOrNull { it.param == l.param && it.pad == l.pad } ?: continue
                if (d.v.size < (at + sl.bars) * 4) { val o = d.v; d.v = FloatArray((at + sl.bars) * 4) { if (it < o.size) o[it] else Lane.NEUTRAL[l.param] } }
                l.v.copyInto(d.v, at * 4) }
        }
    }

    fun duplicatePart(s: Song, i: Int) {
        val p = s.parts.getOrNull(i) ?: return
        val sl = slice(s, p.bar, p.end); val at = p.end
        insertBars(s, at, p.bars)
        paste(s, sl, at)
        s.parts = (s.parts + Part(p.type, at, sl.bars)).sortedBy { it.bar }
    }

    fun deletePart(s: Song, i: Int) { val p = s.parts.getOrNull(i) ?: return; removeBars(s, p.bar, p.end) }

    /** @return neue Stelle des Abschnitts */
    fun movePart(s: Song, i: Int, dir: Int): Int {
        val p = s.parts.getOrNull(i) ?: return i; val o = s.parts.getOrNull(i + dir) ?: return i
        val first = if (dir > 0) p else o; val second = if (dir > 0) o else p
        val a = slice(s, first.bar, first.end); val b = slice(s, second.bar, second.end); val at = first.bar
        val ta = first.type; val tb = second.type
        paste(s, b, at); paste(s, a, at + b.bars)
        s.parts = s.parts.filter { it !== first && it !== second } + Part(tb, at, b.bars) + Part(ta, at + b.bars, a.bars)
        s.parts = s.parts.sortedBy { it.bar }
        return i + dir
    }

    /** Länge ändern: beim Verlängern wiederholt sich der Inhalt des Abschnitts. */
    fun resizePart(s: Song, i: Int, bars: Int) {
        val p = s.parts.getOrNull(i) ?: return
        if (bars < p.bars) { removeBars(s, p.bar + bars, p.end); return }
        val sl = slice(s, p.bar, p.end); val old = p.bars; val end = p.end; val extra = bars - old
        insertBars(s, end, extra)
        var at = end
        while (at < end + extra) { val n = Math.min(old, end + extra - at); val part = if (n == old) sl else Slice(sl.places.map { l -> l.filter { it.bar < n }.map { q -> q.copy().also { it.bars = Math.min(it.bars, n - it.bar) } } }, sl.auto.map { l -> l.map { Lane(it.param, it.pad, it.v.copyOf(n * 4)) } }, n); paste(s, part, at); at += n }
        s.parts.firstOrNull { it.bar == p.bar }?.bars = bars
    }

    /** Kurze, verständliche Hinweise zum Aufbau. */
    fun hints(s: Song): List<String> {
        val out = ArrayList<String>()
        if (s.bars == 0) return listOf("Noch leer: Ziehe Bausteine auf die Zeitachse.")
        for (p in s.parts) if (p.bars % 4 != 0) out.add("${Part.NAMES[p.type]} ab Takt ${p.bar + 1} hat ${p.bars} Takte. Zum Mixen sind 8, 16 oder 32 üblich.")
        if (s.parts.isNotEmpty() && s.parts.none { Part.isPeak(it.type) }) out.add("Es fehlt ein Höhepunkt (Drop oder Refrain).")
        for (i in 1 until s.parts.size) if (Part.isPeak(s.parts[i].type) && s.parts[i - 1].type == s.parts[i].type) out.add("Zwei Höhepunkte folgen direkt aufeinander. Ein Break dazwischen gibt dem zweiten mehr Wirkung.")
        val muted = s.tracks.filter { it.strip.mute }; if (muted.isNotEmpty()) out.add("Stummgeschaltet: " + muted.joinToString { it.name })
        if (s.tracks.any { it.strip.solo }) out.add("Solo ist an – im Export wäre nur diese Spur zu hören.")
        return out
    }
}
