package app.beatforge.song

import app.beatforge.sound.DrumSounds
import app.beatforge.sound.Patch

/** Speichern und Laden: ein Zeilenformat, das fehlende oder unbekannte Zeilen verzeiht. */
object Store {
    private const val HEAD = "BEATFORGE3"

    fun clean(s: String): String = s.replace('|', ' ').replace('\n', ' ').replace(';', ' ').trim().take(40)
    private fun f(x: Float): String = if (x == x.toInt().toFloat()) x.toInt().toString() else (Math.round(x * 10000f) / 10000f).toString()
    private fun b(x: Boolean) = if (x) "1" else "0"

    private fun strip(sb: StringBuilder, i: Int, s: Strip) {
        sb.append("strip|").append(i).append('|').append(listOf(s.vol, s.pan, s.filter, s.drive, s.rev, s.del, s.duck).joinToString(",") { f(it) })
            .append('|').append(s.eq.joinToString(",") { f(it) }).append('|').append(s.plug.joinToString(",") { f(it) })
            .append('|').append(b(s.mute)).append(b(s.solo)).append('\n')
    }

    fun encodeStrip(s: Strip): String = StringBuilder().also { strip(it, -1, s) }.toString().trim()
    fun decodeStrip(t: String, into: Strip) { readStrip(t.split('|'), into) }

    fun encode(s: Song): String = buildString {
        append(HEAD).append('\n')
        append("song|").append(clean(s.name)).append('|').append(s.style.name).append('|').append(s.bpm).append('|').append(f(s.swing)).append('|')
            .append(s.root).append('|').append(s.scale).append('|').append(f(s.human)).append('|').append(b(s.sidechain)).append('|')
            .append(f(s.masterVol)).append('|').append(f(s.masterComp)).append('|').append(f(s.room)).append('|').append(f(s.roomDamp)).append('|')
            .append(s.echoSteps).append('|').append(f(s.echoFeedback)).append('|').append(b(s.metronome)).append('|')
            .append(s.loopFrom).append('|').append(s.loopTo).append('|').append(b(s.loopOn)).append('|').append(s.latencyMs).append('|').append(s.prog.joinToString(",")).append('\n')
        for (p in s.parts) append("part|").append(p.type).append('|').append(p.bar).append('|').append(p.bars).append('\n')
        for (t in s.tracks) {
            append("track|").append(t.id).append('|').append(t.role.name).append('|').append(clean(t.name)).append('|').append(t.color).append('\n')
            strip(this, -1, t.strip)
            if (t.kind == Kind.SYNTH) append("patch|").append(clean(t.patch.name)).append('|').append(t.patch.v.joinToString(",")).append('\n')
            t.pads.forEachIndexed { i, p ->
                append("pad|").append(i).append('|').append(p.name).append('|').append(f(p.tune)).append('|').append(f(p.decay)).append('\n')
                strip(this, i, p.strip)
            }
            if (t.kind == Kind.AUDIO) t.voice.let { v -> append("voice|").append(f(v.pitch)).append('|').append(v.harmony).append('|').append(f(v.robot)).append('|').append(f(v.phone)).append('|').append(f(v.double)).append('\n') }
            for (l in t.auto) lane(this, "auto", l)
            for (c in t.clips) {
                append("clip|").append(c.id).append('|').append(clean(c.name)).append('|').append(c.bars).append('|').append(c.audio ?: "").append('\n')
                if (c.notes.isNotEmpty()) { append("notes|"); c.notes.joinTo(this, ";") { "${it.start},${it.len},${it.pitch},${f(it.vel)}" }; append('\n') }
                for (l in c.lanes) lane(this, "lane", l)
            }
            for (p in t.places) append("place|").append(p.clip).append('|').append(p.bar).append('|').append(p.bars).append('|').append(p.fadeIn).append('|').append(p.fadeOut).append('|').append(p.offset).append('\n')
        }
    }

    private fun lane(sb: StringBuilder, key: String, l: Lane) {
        // gleiche Werte hintereinander zusammenfassen: 0.5x16
        sb.append(key).append('|').append(l.param).append('|').append(l.pad).append('|')
        var i = 0
        while (i < l.v.size) {
            var n = 1
            while (i + n < l.v.size && l.v[i + n] == l.v[i]) n++
            if (i > 0) sb.append(',')
            sb.append(f(l.v[i])); if (n > 1) sb.append('x').append(n)
            i += n
        }
        sb.append('\n')
    }

    private fun readLane(p: List<String>): Lane? {
        val out = ArrayList<Float>()
        for (e in p.getOrElse(3) { "" }.split(',')) {
            val k = e.indexOf('x')
            val v = (if (k > 0) e.substring(0, k) else e).toFloatOrNull() ?: continue
            repeat(if (k > 0) (e.substring(k + 1).toIntOrNull() ?: 1).coerceIn(1, 20000) else 1) { out.add(v) }
        }
        val param = p[1].toInt()
        if (param !in Lane.NAMES.indices || out.isEmpty()) return null
        return Lane(param, p[2].toInt(), out.toFloatArray())
    }

    private fun readStrip(p: List<String>, s: Strip) {
        val a = p[2].split(',').map { it.toFloatOrNull() ?: 0f }
        s.vol = a.getOrElse(0) { 0.8f }.coerceIn(0f, 1f); s.pan = a.getOrElse(1) { 0f }.coerceIn(-1f, 1f); s.filter = a.getOrElse(2) { 0f }.coerceIn(-1f, 1f)
        s.drive = a.getOrElse(3) { 0f }.coerceIn(0f, 1f); s.rev = a.getOrElse(4) { 0f }.coerceIn(0f, 1f); s.del = a.getOrElse(5) { 0f }.coerceIn(0f, 1f); s.duck = a.getOrElse(6) { 0f }.coerceIn(0f, 1f)
        p.getOrNull(3)?.split(',')?.forEachIndexed { i, x -> if (i < s.eq.size) s.eq[i] = (x.toFloatOrNull() ?: 0f).coerceIn(-1f, 1f) }
        p.getOrNull(4)?.split(',')?.forEachIndexed { i, x -> if (i < s.plug.size) s.plug[i] = (x.toFloatOrNull() ?: 0f).coerceIn(0f, 1f) }
        val fl = p.getOrElse(5) { "00" }
        s.mute = fl.getOrElse(0) { '0' } == '1'; s.solo = fl.getOrElse(1) { '0' } == '1'
    }

    fun decode(text: String?): Song? {
        if (text == null || !text.startsWith(HEAD)) return null
        return try {
            val s = Song()
            val tracks = ArrayList<Track>(); val parts = ArrayList<Part>()
            var t: Track? = null; var c: Clip? = null
            for (line in text.lineSequence()) {
                val p = line.split('|')
                when (p[0]) {
                    "song" -> {
                        s.name = p[1]; s.style = Style.values().firstOrNull { it.name == p[2] } ?: Style.HOUSE
                        s.bpm = p[3].toInt().coerceIn(50, 200); s.swing = p[4].toFloat().coerceIn(0f, 0.5f); s.root = p[5].toInt().coerceIn(0, 11); s.scale = p[6].toInt().coerceIn(0, Theory.SCALES.size - 1)
                        s.human = p[7].toFloat(); s.sidechain = p[8] == "1"; s.masterVol = p[9].toFloat(); s.masterComp = p[10].toFloat(); s.room = p[11].toFloat(); s.roomDamp = p[12].toFloat()
                        s.echoSteps = p[13].toInt().coerceIn(1, 16); s.echoFeedback = p[14].toFloat().coerceIn(0f, 0.9f); s.metronome = p[15] == "1"
                        s.loopFrom = p[16].toInt(); s.loopTo = p[17].toInt(); s.loopOn = p[18] == "1"; s.latencyMs = p.getOrNull(19)?.toIntOrNull() ?: 100
                        p.getOrNull(20)?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.isNotEmpty() }?.let { s.prog = it.toIntArray() }
                    }
                    "part" -> parts.add(Part(p[1].toInt().coerceIn(0, Part.NAMES.size - 1), p[2].toInt(), p[3].toInt().coerceAtLeast(1)))
                    "track" -> { t = Track(p[1].toInt(), Role.values().firstOrNull { it.name == p[2] } ?: Role.LEAD, p[3], p[4].toInt()); tracks.add(t); c = null }
                    "strip" -> { val i = p[1].toInt(); val tr = t; if (tr != null) { if (i < 0) readStrip(p, tr.strip) else tr.pads.getOrNull(i)?.let { readStrip(p, it.strip) } } }
                    "patch" -> { val v = Patch.defaults(); p[2].split(',').forEachIndexed { i, x -> if (i < v.size) v[i] = x.toFloatOrNull() ?: v[i] }; t?.patch = Patch(p[1], v) }
                    "pad" -> t?.pads?.getOrNull(p[1].toInt())?.let { it.sound = DrumSounds.index(p[2]); it.tune = p[3].toFloat(); it.decay = p[4].toFloat() }
                    "voice" -> t?.voice?.let { it.pitch = p[1].toFloat(); it.harmony = p[2].toInt(); it.robot = p[3].toFloat(); it.phone = p[4].toFloat(); it.double = p[5].toFloat() }
                    "auto" -> readLane(p)?.let { t?.auto?.add(it) }
                    "clip" -> { c = Clip(p[1].toInt(), p[2], p[3].toInt().coerceIn(1, 64)).also { it.audio = p.getOrNull(4)?.ifEmpty { null } }; t?.clips?.add(c) }
                    "notes" -> c?.let { cl ->
                        for (e in p[1].split(';')) { val n = e.split(','); cl.notes.add(Note(n[0].toInt(), n[1].toInt().coerceAtLeast(1), n[2].toInt(), n[3].toFloat())) }
                    }
                    "lane" -> readLane(p)?.let { c?.lanes?.add(it) }
                    "place" -> { val tr = t; if (tr != null && tr.clip(p[1].toInt()) != null) tr.places.add(Place(p[1].toInt(), p[2].toInt(), p[3].toInt().coerceAtLeast(1), p[4].toInt(), p[5].toInt(), p.getOrNull(6)?.toIntOrNull() ?: 0)) }
                }
            }
            s.tracks = tracks; s.parts = parts.sortedBy { it.bar }
            s
        } catch (e: Exception) { null }
    }
}
