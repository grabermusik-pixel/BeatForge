package app.beatforge.song

import app.beatforge.sound.DrumSounds
import app.beatforge.sound.Library
import app.beatforge.sound.Patch

/** Übernimmt Projekte aus BeatForge 1: Muster A–H werden zu Bausteinen, Abschnitte zu Platzierungen. */
object Legacy {
    private val KITS = arrayOf("House", "Techno", "Weich", "909", "808", "Hart", "Minimal")
    private val CLAPS = arrayOf("Clap House", "Clap Techno", "Clap Weit", "Clap 909", "Clap 808", "Clap Kurz", "Clap Kurz")
    private val PERCS = arrayOf("Conga", "Rimshot", "Glocke", "Tom", "Cowbell", "Clave", "Shaker", "Snare 909", "Ride", "Zap")
    private val BASS = "House-Bass|Techno-Rumble|Sub|Acid|Reese|Pluck-Bass|E-Bass (gezupft)|FM-Bass|808-Sub|Moog-Bass|Rechteck-Bass|Breiter Sägezahn|Kontrabass|Rumble (Kick-Bass)|Hard-Bass|Donk|FM-Growl|Zap-Bass|Acid verzerrt|Dub-Sub|Wobble-Bass|Neuro-Bass|Oktav-Bass|Gleit-Bass|Stakkato-Bass|Warmer Analog-Bass".split('|')
    private val LEAD = "Pluck|Techno-Stab|Glocke|Supersaw|E-Piano|Acid-Lead|Klavier|Gitarre|Harfe|Streicher|Marimba|Orgel|Sinus-Lead|Trance-Pluck|Hoover|Chiptune|Flöte|Bläser|Kalimba|Vibraphon|Röhrenglocke|Cembalo|Banjo|Nylon-Gitarre|Weicher Sägezahn|Rave-Stab|Detroit-Stab|Laser|Metall (FM)|Verzerrtes Lead|Sirene|Rausch-Hit|Blip|FM-Pluck|Dunkles Arp|Sync-Lead|Vibrato-Lead|PWM-Lead|Quint-Lead|Pfeifen|Wah-Lead|Glas-Pluck|Stutter-Lead|Weltraum-Glocke".split('|')
    private val PAD = "Warm|Dunkel|Weit|Strings|Glas|Orgel|Klavier|Gitarre|E-Piano|Sanfte Streicher|Supersaw-Fläche|Chor (Aah)|Hohlfläche|Schimmer|Bläsersatz|Sinus-Drone|Harfen-Akkord|Dub-Techno-Akkord|Rave-Akkord|Detroit-Strings|Dunkle Drone|Rauschfläche|Metallfläche|Akkord-Stab kurz|Wandernde Fläche|Analog-Chor-Fläche|Trance-Gate|Atem-Fläche|Filter-Schwung|Quint-Fläche|E-Orgel mit Leslie".split('|')

    /** Abschnittsarten in BeatForge 1: Intro, Aufbau, Drop, Break, Outro, Vers, Refrain. */
    private val TYPES = intArrayOf(Part.INTRO, Part.BUILD, Part.DROP, Part.BREAK, Part.OUTRO, Part.VERSE, Part.CHORUS)

    fun convert(text: String?, name: String, vocalFile: String? = null, vocalSeconds: Float = 0f): Song? {
        if (text == null || !text.startsWith("v=2")) return null
        return try {
            val m = HashMap<String, String>()
            for (p in text.split(';')) { val i = p.indexOf('='); if (i > 0) m[p.substring(0, i)] = p.substring(i + 1) }
            fun ints(k: String) = m[k]?.split(',')?.map { it.toIntOrNull() ?: 0 }
            fun fl(k: String) = m[k]?.split(',')?.map { it.toFloatOrNull() ?: 0f }
            val s = Song(); s.name = name
            s.style = Style.values().firstOrNull { it.name == m["style"] } ?: Style.HOUSE
            s.bpm = (m["bpm"]?.toIntOrNull() ?: 124).coerceIn(50, 200); s.swing = (m["swing"]?.toFloatOrNull() ?: 0f).coerceIn(0f, 0.5f)
            s.root = (m["root"]?.toIntOrNull() ?: 0).coerceIn(0, 11); s.scale = (m["scale"]?.toIntOrNull() ?: 0).coerceIn(0, 3)
            s.sidechain = m["sideon"] != "0"; s.human = m["hum"]?.toFloatOrNull() ?: 0.5f
            val chordsOf = Array(8) { k -> ints("p${k}chords") ?: listOf(0, 0, 0, 0) }
            s.prog = chordsOf[0].map { Math.max(0, it) }.toIntArray()
            val snd = ints("sound") ?: listOf(0, 0, 0, 0, 0)
            val own = Patch.decode(m["inst"])
            val follow = m["lfol"] == "1"
            val rnd = kotlin.random.Random(1)
            val drums = Composer.newTrack(s, Role.DRUMS, rnd); s.tracks = s.tracks + drums
            val bass = Composer.newTrack(s, Role.BASS, rnd); s.tracks = s.tracks + bass
            val pad = Composer.newTrack(s, Role.CHORDS, rnd); s.tracks = s.tracks + pad
            val lead = Composer.newTrack(s, Role.LEAD, rnd); s.tracks = s.tracks + lead
            val fx = Composer.newTrack(s, Role.FX, rnd); s.tracks = s.tracks + fx
            val voc = Composer.newTrack(s, Role.VOCAL, rnd); s.tracks = s.tracks + voc
            val kit = snd.getOrElse(0) { 0 }.coerceIn(0, 6)
            val slots = intArrayOf(Composer.KICK, Composer.CLAP, Composer.HAT, Composer.OPEN, Composer.PERC)
            val kitNames = arrayOf("Kick " + KITS[kit], CLAPS[kit], "Hat " + KITS[kit], "Open " + KITS[kit], PERCS[snd.getOrElse(4) { 0 }.coerceIn(0, 9)])
            for (i in 0..4) drums.pads[slots[i]].sound = DrumSounds.index(kitNames[i])
            fun sound(i: Int, names: List<String>) = if (i >= 100) own.getOrNull(i - 100)?.copy() ?: Library.patch(names[0]) else Library.patch(names.getOrElse(i) { names[0] })
            bass.patch = sound(snd.getOrElse(1) { 0 }, BASS); lead.patch = sound(snd.getOrElse(2) { 0 }, LEAD); pad.patch = sound(snd.getOrElse(3) { 0 }, PAD)
            // Mischpult übernehmen
            val vol = fl("vol"); val pan = fl("pan"); val rev = fl("rev"); val del = fl("del"); val dist = fl("dist"); val side = fl("side")
            fun strip(x: Strip, t: Int, keepVol: Boolean) {
                if (!keepVol) vol?.getOrNull(t)?.let { x.vol = (0.45f + it * 0.45f).coerceIn(0f, 1f) * (if (it <= 0f) 0f else 1f) }
                pan?.getOrNull(t)?.let { x.pan = it }; rev?.getOrNull(t)?.let { x.rev = it * 0.7f }; del?.getOrNull(t)?.let { x.del = it * 0.8f }
                dist?.getOrNull(t)?.let { x.drive = it * 0.7f }; side?.getOrNull(t)?.let { x.duck = it }
                fl("eq$t")?.forEachIndexed { i, v -> if (i < 8) x.eq[i] = v }; fl("plug$t")?.forEachIndexed { i, v -> if (i < 8) x.plug[i] = v }
            }
            for (i in 0..4) strip(drums.pads[slots[i]].strip, i, true)
            strip(bass.strip, 5, false); strip(lead.strip, 6, false); strip(pad.strip, 7, false); strip(voc.strip, 8, false)
            fl("tone")?.let { bass.strip.filter = it.getOrElse(0) { 0f } * 0.4f; lead.strip.filter = it.getOrElse(1) { 0f } * 0.4f; pad.strip.filter = it.getOrElse(2) { 0f } * 0.4f }

            val abc = "ABCDEFGH"
            val made = HashMap<String, Int>()
            fun drumClip(tp: IntArray): Int? {
                if (tp.take(5).all { it < 0 }) return null
                val key = "d" + tp.take(5).joinToString("")
                return made.getOrPut(key) {
                    val same = tp.take(5).filter { it >= 0 }.distinct()
                    val c = Clip(drums.nextClipId(), (if (same.size == 1) abc[same[0]].toString() else tp.take(5).joinToString("") { if (it < 0) "–" else abc[it].toString() }) + (if (tp.take(5).any { it < 0 } && same.size == 1) " ${drums.clips.size + 1}" else ""), 1)
                    for (i in 0..4) if (tp[i] >= 0) ints("p${tp[i]}d$i")?.forEachIndexed { st, v -> if (v > 0) c.notes.add(Note(st * STEP, STEP, slots[i], if (v == 2) 0.95f else 0.6f)) }
                    drums.clips.add(c); c.id
                }
            }
            val bassBase = if (s.root <= 6) 36 + s.root else 24 + s.root; val leadBase = if (s.root <= 6) 60 + s.root else 48 + s.root
            fun line(t: Track, key: String, base: Int, k: Int, ch: Int, moves: Boolean, len: Int): Int? {
                if (k < 0) return null
                val src = ints("p$k$key") ?: return null
                if (src.none { it >= 0 }) return null
                return made.getOrPut("$key$k/${if (moves) ch else -1}") {
                    val c = Clip(t.nextClipId(), abc[k].toString() + (if (moves && ch != k) abc[ch].toString().lowercase() else ""), 4)
                    for (b in 0..3) for (i in 0..15) if (src[i] >= 0) c.notes.add(Note(b * BAR + i * STEP, len, base + Theory.semis(s.scale, src[i] + (if (moves) Math.max(0, chordsOf[ch].getOrElse(b) { 0 }) else 0)), 0.85f))
                    t.clips.add(c); c.id
                }
            }
            fun chordClip(k: Int): Int? {
                if (k < 0 || chordsOf[k].all { it < 0 }) return null
                return made.getOrPut("c$k") {
                    val c = Clip(pad.nextClipId(), abc[k].toString(), 4); var prev: List<Int>? = null
                    for (b in 0..3) { val d = chordsOf[k].getOrElse(b) { 0 }; if (d < 0) continue; val v = Composer.voicing(s, d, prev); prev = v; for (p in v) c.notes.add(Note(b * BAR, BAR - 6, p, 0.8f)) }
                    pad.clips.add(c); c.id
                }
            }
            // alle benutzten Muster als Bausteine anlegen, auch wenn sie im Song nicht vorkommen
            for (k in 0..7) { drumClip(intArrayOf(k, k, k, k, k)).let { id -> if (id != null && drums.clip(id)?.notes?.isEmpty() == true) { drums.clips.removeAll { it.id == id }; made.remove("d" + "$k".repeat(5)) } }; line(bass, "bass", bassBase, k, k, true, 20); line(lead, "lead", leadBase, k, k, follow, 20); if (k < 4) chordClip(k) }
            var bar = 0; val parts = ArrayList<Part>()
            for (e in (m["song"] ?: "").split(',')) {
                val f = e.split(':'); if (f.size < 4) continue
                val bars = f[1].toInt().coerceIn(1, 64); val def = f[2].toInt(); val mask = f[3].toInt()
                val str = f.getOrNull(7)
                val tp = IntArray(9) { i -> if (str != null && str.length == 9) (if (str[i] == '-') -1 else str[i] - 'A') else if (mask shr i and 1 == 1) def else -1 }
                parts.add(Part(TYPES[f[0].toInt().coerceIn(0, 6)], bar, bars))
                drumClip(tp)?.let { drums.put(it, bar, bars) }
                val ch = if (tp[7] >= 0) tp[7] else if (tp[5] >= 0) tp[5] else def.coerceIn(0, 7)
                line(bass, "bass", bassBase, tp[5], ch, true, 20)?.let { bass.put(it, bar, bars) }
                line(lead, "lead", leadBase, tp[6], ch, follow, 20)?.let { lead.put(it, bar, bars) }
                chordClip(tp[7])?.let { pad.put(it, bar, bars) }
                bar += bars
            }
            s.parts = parts
            Composer.seed(s, fx, rnd)
            if (parts.isNotEmpty()) Arranger.smooth(s)
            if (vocalFile != null && vocalSeconds > 0.2f) {
                val n = Math.max(1, Math.ceil(vocalSeconds / (240.0 / s.bpm)).toInt())
                voc.clips.add(Clip(1, "Aufnahme", Math.min(64, n)).also { it.audio = vocalFile }); voc.put(1, 0, Math.min(64, n))
                voc.voice.pitch = m["vpitch"]?.toFloatOrNull() ?: 0f; voc.voice.harmony = m["vharm"]?.toIntOrNull() ?: 0; voc.voice.robot = m["vrobot"]?.toFloatOrNull() ?: 0f; voc.voice.phone = if (m["vphone"] == "1") 1f else 0f
            }
            s
        } catch (e: Exception) { null }
    }
}
