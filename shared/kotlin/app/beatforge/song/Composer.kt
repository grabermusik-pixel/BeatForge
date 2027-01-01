package app.beatforge.song

import app.beatforge.sound.DrumSounds
import app.beatforge.sound.Library
import kotlin.random.Random

/** Erfindet Musik: Akkordfolge, Drums, Bass, Akkorde, Melodie und Arpeggio – alles als normale, änderbare Noten. */
object Composer {
    const val DARK = 0
    const val AUTO = 1
    const val BRIGHT = 2

    // ------------------------------------------------------------ Klänge je Stil

    private class Pool(val kit: Array<String>, val bass: String, val chords: String, val lead: String, val arp: String)

    private fun pool(s: Style): Pool = when (s) {
        Style.HOUSE -> Pool(arrayOf("Kick House", "Clap House", "Rimshot", "Hat House", "Open House", "Conga", "Shaker", "Tom"),
            "House-Bass,Pluck-Bass,Moog-Bass,Oktav-Bass,Warmer Analog-Bass,E-Bass (gezupft)", "E-Piano,Klavier,Orgel,Warm,Strings", "Pluck,Klavier,Glas-Pluck,Marimba,Vibraphon", "FM-Pluck,Pluck,Kalimba")
        Style.TECH_HOUSE -> Pool(arrayOf("Kick Minimal", "Clap Kurz", "Snare Trocken", "Hat Minimal", "Open 909", "Bongo", "Shaker", "Woodblock"),
            "Pluck-Bass,Donk,Rechteck-Bass,Stakkato-Bass,FM-Bass,Oktav-Bass", "Akkord-Stab kurz,Detroit-Stab,Orgel,Dub-Techno-Akkord", "Techno-Stab,Blip,Rave-Stab,Detroit-Stab", "Blip,FM-Pluck,Dunkles Arp")
        Style.DEEP_HOUSE -> Pool(arrayOf("Kick Deep", "Clap Weit", "Rimshot", "Hat Weich", "Open Weich", "Conga", "Shaker", "Glocke"),
            "House-Bass,Sub,Dub-Sub,Warmer Analog-Bass,E-Bass (gezupft)", "E-Piano,Warm,Dub-Techno-Akkord,E-Orgel mit Leslie", "Vibraphon,Kalimba,Weicher Sägezahn,E-Piano,Flöte", "Marimba,Kalimba,Glas-Pluck")
        Style.PROGRESSIVE -> Pool(arrayOf("Kick House", "Clap 909", "Snare 909", "Hat 909", "Open 909", "Conga", "Ride", "Tom"),
            "House-Bass,Moog-Bass,Breiter Sägezahn,Warmer Analog-Bass", "Strings,Supersaw-Fläche,Weit,Filter-Schwung", "Weicher Sägezahn,PWM-Lead,Pluck,Supersaw", "Trance-Pluck,Glas-Pluck,FM-Pluck,Dunkles Arp")
        Style.MELODIC_HOUSE -> Pool(arrayOf("Kick Deep", "Clap House", "Rimshot", "Hat Weich", "Open House", "Bongo", "Shaker", "Glocke"),
            "House-Bass,Moog-Bass,Warmer Analog-Bass,Sub", "Warm,Weit,Sanfte Streicher,Wandernde Fläche,Chor (Aah)", "Glas-Pluck,Kalimba,Harfe,Weicher Sägezahn,Klavier", "Pluck,Kalimba,Marimba,Glas-Pluck")
        Style.TECHNO -> Pool(arrayOf("Kick Rumble", "Clap Techno", "Snare 909", "Hat Techno", "Open 909", "Zap", "Ride", "Tom"),
            "Techno-Rumble,Rumble (Kick-Bass),Hard-Bass,Acid,FM-Bass", "Dub-Techno-Akkord,Dunkle Drone,Detroit-Strings,Metallfläche", "Techno-Stab,Acid-Lead,Metall (FM),Detroit-Stab,Rave-Stab", "Dunkles Arp,Blip,Acid-Lead")
        Style.MELODIC_TECHNO -> Pool(arrayOf("Kick Techno", "Clap Techno", "Snare Trance", "Hat Techno", "Open 909", "Bongo", "Ride", "Tom"),
            "Reese,Techno-Rumble,Moog-Bass,Breiter Sägezahn", "Strings,Weit,Detroit-Strings,Wandernde Fläche,Hohlfläche", "Sync-Lead,PWM-Lead,Weltraum-Glocke,Weicher Sägezahn", "Dunkles Arp,Pluck,FM-Pluck")
        Style.TRANCE -> Pool(arrayOf("Kick Trance", "Clap 909", "Snare Trance", "Hat 909", "Open 909", "Shaker", "Ride", "Tom"),
            "House-Bass,Breiter Sägezahn,Oktav-Bass,Moog-Bass", "Supersaw-Fläche,Strings,Weit", "Supersaw,Quint-Lead,PWM-Lead", "Trance-Pluck,Pluck,FM-Pluck")
        Style.AMBIENT -> Pool(arrayOf("Kick Weich", "Clap Weit", "Rimshot", "Hat Weich", "Open Weich", "Glocke", "Shaker", "Kick-Echo"),
            "Sub,Dub-Sub,Kontrabass", "Weit,Schimmer,Sanfte Streicher,Chor (Aah),Atem-Fläche", "Klavier,Harfe,Flöte,Weltraum-Glocke,Vibraphon", "Kalimba,Harfe,Glocke")
    }

    private fun one(list: String, rnd: Random): String { val a = list.split(','); return a[rnd.nextInt(a.size)] }

    /** Passenden Klang für eine Spur aussuchen (die Noten bleiben). */
    fun pickSound(s: Song, t: Track, rnd: Random) {
        val p = pool(s.style)
        when (t.role) {
            Role.DRUMS -> for (i in t.pads.indices) t.pads[i].sound = DrumSounds.index(p.kit[i])
            Role.FX -> for (i in t.pads.indices) t.pads[i].sound = DrumSounds.index(FX_KIT[i])
            Role.BASS -> t.patch = Library.patch(one(p.bass, rnd))
            Role.CHORDS -> t.patch = Library.patch(one(p.chords, rnd))
            Role.LEAD -> t.patch = Library.patch(one(p.lead, rnd))
            Role.ARP -> t.patch = Library.patch(one(p.arp, rnd))
            Role.VOCAL -> {}
        }
    }

    fun allPoolNames(): List<String> = Style.values().flatMap { st -> val p = pool(st); listOf(p.bass, p.chords, p.lead, p.arp).flatMap { it.split(',') } }
    fun allKitNames(): List<String> = Style.values().flatMap { pool(it).kit.toList() } + FX_KIT

    private val FX_KIT = arrayOf("Riser Rauschen", "Riser Ton", "Snare-Wirbel", "Einschlag", "Crash-Einsatz", "Downlifter", "Rückwärts-Becken", "Sub-Drop")
    const val KICK = 0; const val CLAP = 1; const val SNARE = 2; const val HAT = 3; const val OPEN = 4; const val PERC = 5; const val SHAKE = 6; const val EXTRA = 7

    // ------------------------------------------------------------ Mischung je Aufgabe

    fun mixDefaults(s: Song, t: Track) {
        val x = t.strip
        x.copyFrom(Strip())
        when (t.role) {
            Role.DRUMS -> {
                x.vol = 0.8f
                fun pad(i: Int, vol: Float, pan: Float, rev: Float, del: Float = 0f) { val q = t.pads[i].strip; q.vol = vol; q.pan = pan; q.rev = rev; q.del = del }
                pad(KICK, 0.82f, 0f, 0f); pad(CLAP, 0.74f, 0f, 0.16f); pad(SNARE, 0.66f, 0.08f, 0.14f); pad(HAT, 0.66f, -0.14f, 0.03f)
                pad(OPEN, 0.6f, 0.14f, 0.05f); pad(PERC, 0.62f, 0.34f, 0.14f, 0.12f); pad(SHAKE, 0.56f, -0.32f, 0.06f); pad(EXTRA, 0.62f, -0.2f, 0.18f, 0.1f)
            }
            Role.BASS -> { x.vol = 0.82f; x.duck = 0.72f }
            Role.CHORDS -> { x.vol = 0.6f; x.duck = 0.55f; x.rev = 0.28f; x.plug[0] = 0.38f }
            Role.LEAD -> { x.vol = 0.75f; x.duck = 0.25f; x.rev = 0.26f; x.del = 0.24f; x.plug[0] = 0.4f }
            Role.ARP -> { x.vol = 0.62f; x.duck = 0.35f; x.rev = 0.26f; x.del = 0.3f; x.pan = 0.16f; x.plug[0] = 0.46f }
            Role.FX -> { x.vol = 0.76f; x.rev = 0.24f; for (p in t.pads) p.strip.vol = 0.8f }
            Role.VOCAL -> { x.vol = 0.82f; x.rev = 0.22f; x.del = 0.1f; x.plug[0] = 0.32f; x.plug[1] = 0.4f }
        }
        when (s.style) {
            Style.AMBIENT -> { if (t.role != Role.BASS) { x.rev = (x.rev + 0.3f).coerceAtMost(1f); x.del = (x.del + 0.1f).coerceAtMost(1f) }; x.duck *= 0.3f; if (t.role == Role.BASS) x.vol = 0.66f; if (t.role == Role.CHORDS) x.vol = 0.52f; for (p in t.pads) p.strip.rev = 0.45f }
            Style.TECHNO -> if (t.role == Role.CHORDS) { x.vol = 0.6f; x.del = 0.3f; x.filter = -0.18f } else if (t.role == Role.LEAD) { x.drive = 0.18f; x.vol = 0.62f }
            Style.TECH_HOUSE -> if (t.role == Role.CHORDS || t.role == Role.LEAD) { x.rev = 0.14f; x.vol = 0.62f }
            Style.DEEP_HOUSE -> if (t.role == Role.CHORDS) { x.rev = 0.34f; x.filter = -0.14f }
            Style.TRANCE, Style.MELODIC_TECHNO, Style.PROGRESSIVE -> if (t.role == Role.LEAD) { x.rev = 0.34f; x.del = 0.32f }
            else -> {}
        }
        if (t.role == Role.DRUMS && (s.style == Style.TECHNO || s.style == Style.MELODIC_TECHNO)) { t.pads[CLAP].strip.vol = 0.66f; t.pads[CLAP].strip.rev = 0.28f }
    }

    // ------------------------------------------------------------ Akkordfolgen

    private val MINOR_PROGS = arrayOf("0526", "0354", "0656", "0056", "0235", "0534", "0362", "5602")
    private val MAJOR_PROGS = arrayOf("0453", "0534", "0304", "0234", "0353", "3045", "5304")
    private val STATIC = arrayOf("0000", "0000", "0055", "0006", "0033")
    private val SLOW = arrayOf("0055", "0056", "0035", "0526", "0656")

    fun progressions(s: Song): List<IntArray> = (if (s.scale == Theory.MAJOR) MAJOR_PROGS else MINOR_PROGS + STATIC.drop(2)).map { p -> IntArray(4) { p[it] - '0' } }

    fun newProg(s: Song, rnd: Random) {
        val src = when (s.style) {
            Style.TECHNO -> if (s.scale == Theory.PHRYGIAN) arrayOf("0000", "0010", "0001") else STATIC
            Style.TECH_HOUSE -> STATIC
            Style.MELODIC_TECHNO -> SLOW
            else -> if (s.scale == Theory.MAJOR) MAJOR_PROGS else MINOR_PROGS
        }
        val p = src[rnd.nextInt(src.size)]
        s.prog = IntArray(4) { p[it] - '0' }
    }

    private fun degAt(s: Song, bar: Int) = s.prog[bar % s.prog.size]

    // ------------------------------------------------------------ Drums

    private class Grid(val clip: Clip) {
        fun hit(pad: Int, step: Int, vel: Float, len: Int = STEP) { if (step < clip.bars * 16) clip.notes.add(Note(step * STEP, len, pad, vel.coerceIn(0.15f, 1f))) }
    }

    enum class Beat(val label: String) { FULL("Voll"), LIGHT("Kick + Hats"), KICK("Nur Kick"), TOPS("Ohne Kick"), FILL("Fill") }

    fun drums(s: Song, c: Clip, kind: Beat, rnd: Random) {
        c.notes.clear()
        val g = Grid(c); val st = s.style
        if (kind == Beat.FILL) { fill(s, g, rnd); return }
        val four = st != Style.AMBIENT
        val hatDensity = when (st) { Style.TECH_HOUSE -> 0.85f; Style.DEEP_HOUSE -> 0.3f; Style.HOUSE -> 0.5f; Style.AMBIENT -> 0.25f; else -> 0.92f }
        val hatMask = BooleanArray(16) { it % 4 == 2 || rnd.nextFloat() < hatDensity }
        val percHits = when (st) { Style.TECH_HOUSE -> rnd.nextInt(5, 8); Style.AMBIENT -> rnd.nextInt(2, 4); Style.HOUSE, Style.DEEP_HOUSE -> rnd.nextInt(3, 6); else -> intArrayOf(3, 5)[rnd.nextInt(2)] }
        val percRot = rnd.nextInt(1, 16); val exHits = rnd.nextInt(1, 4); val exRot = rnd.nextInt(16)
        val ghost = intArrayOf(7, 11, 15, 14)[rnd.nextInt(4)]
        val ghostOn = rnd.nextFloat() < (if (st == Style.TECH_HOUSE) 0.7f else 0.35f)
        val kickExtra = if (st == Style.TECHNO && rnd.nextFloat() < 0.35f) intArrayOf(10, 14, 7)[rnd.nextInt(3)] else -1
        val rideOn = st == Style.TECHNO || st == Style.TRANCE || st == Style.PROGRESSIVE || st == Style.MELODIC_TECHNO
        for (b in 0 until c.bars) {
            val o = b * 16
            if (kind != Beat.TOPS) {
                if (four) for (i in 0 until 16 step 4) g.hit(KICK, o + i, 1f)
                else { g.hit(KICK, o, 0.7f); if (b % 2 == 1) g.hit(KICK, o + 10, 0.5f) }
                if (kickExtra >= 0 && b % 2 == 1 && kind == Beat.FULL) g.hit(KICK, o + kickExtra, 0.6f)
            }
            if (kind == Beat.KICK) continue
            // Hi-Hats mit Betonung auf der Zwei-und
            for (i in 0 until 16) if (hatMask[i]) {
                val acc = when (i % 4) { 2 -> 0.95f; 0 -> 0.6f; 1 -> 0.42f; else -> 0.52f }
                if (kind == Beat.LIGHT && i % 2 == 1) continue
                g.hit(HAT, o + i, acc + (rnd.nextFloat() - 0.5f) * 0.1f)
            }
            if (kind == Beat.LIGHT) continue
            if (four) for (i in 2 until 16 step 4) if (st != Style.DEEP_HOUSE || i % 8 == 6) g.hit(OPEN, o + i, 0.8f)
            if (four) { g.hit(CLAP, o + 4, 0.95f); g.hit(CLAP, o + 12, 1f) } else if (b % 2 == 1) g.hit(CLAP, o + 8, 0.45f)
            if (ghostOn && b % 2 == 1) g.hit(SNARE, o + ghost, 0.45f)
            for (i in 0 until 16) if ((i * percHits) % 16 < percHits) g.hit(PERC, o + (i + percRot) % 16, 0.5f + rnd.nextFloat() * 0.35f)
            if (rideOn) { if (kind == Beat.FULL) for (i in 2 until 16 step 4) g.hit(SHAKE, o + i, 0.5f) }
            else for (i in 0 until 16) if (i % 2 == 0 || st == Style.TECH_HOUSE) g.hit(SHAKE, o + i, if (i % 4 == 2) 0.6f else 0.34f)
            if (b % 2 == 1 && four) for (i in 0 until 16) if ((i * exHits) % 16 < exHits) g.hit(EXTRA, o + (i + exRot) % 16, 0.45f + rnd.nextFloat() * 0.2f)
        }
        // kleine Abwandlung am Ende, damit sich der Baustein nicht wie eine Schleife anhört
        if (kind == Beat.FULL && c.bars >= 2 && four) { val o = (c.bars - 1) * 16; g.hit(SNARE, o + 15, 0.5f); if (rnd.nextBoolean()) g.hit(SNARE, o + 13, 0.35f) }
    }

    private fun fill(s: Song, g: Grid, rnd: Random) {
        if (s.style == Style.AMBIENT) { for (i in 0 until 8) g.hit(EXTRA, 8 + i, 0.2f + i * 0.05f); return }
        when (rnd.nextInt(3)) {
            0 -> { for (i in 0 until 12 step 4) g.hit(KICK, i, 1f); for (i in 8 until 16) g.hit(SNARE, i, 0.35f + (i - 8) * 0.08f) }
            1 -> { g.hit(KICK, 0, 1f); g.hit(KICK, 4, 1f); g.hit(KICK, 8, 1f); for (i in intArrayOf(8, 10, 11, 13, 14, 15)) g.hit(if (i % 2 == 0) EXTRA else PERC, i, 0.6f + (i - 8) * 0.05f) }
            else -> { g.hit(KICK, 0, 1f); g.hit(KICK, 4, 1f); for (i in intArrayOf(8, 11, 14)) g.hit(CLAP, i, 0.75f); for (i in 12 until 16) g.hit(SNARE, i, 0.4f + (i - 12) * 0.15f) }
        }
        for (i in 0 until 12) if (i % 4 == 2) g.hit(OPEN, i, 0.75f) else g.hit(HAT, i, 0.5f)
        g.hit(CLAP, 4, 0.95f)
    }

    // ------------------------------------------------------------ Bass

    private val HOUSE_BASS = arrayOf(intArrayOf(2, 6, 10, 14), intArrayOf(0, 3, 6, 10, 13), intArrayOf(2, 5, 8, 11, 14), intArrayOf(0, 2, 6, 8, 10, 14), intArrayOf(3, 6, 10, 11, 14), intArrayOf(0, 3, 6, 8, 11, 14))
    private val TECH_BASS = arrayOf(intArrayOf(0, 3, 6, 7, 10, 14), intArrayOf(2, 3, 6, 10, 11, 14), intArrayOf(0, 2, 3, 8, 10, 11), intArrayOf(3, 6, 7, 11, 14, 15), intArrayOf(2, 3, 7, 10, 11, 15))

    private fun bassRoot(s: Song) = if (s.root <= 4) 36 + s.root else 24 + s.root       // tiefster Grundton zwischen F1 und E2

    fun bass(s: Song, c: Clip, rnd: Random) {
        c.notes.clear()
        val root = bassRoot(s)
        val st = s.style
        val steps: IntArray; val len: Int
        when (st) {
            Style.HOUSE, Style.DEEP_HOUSE, Style.MELODIC_HOUSE -> { steps = HOUSE_BASS[rnd.nextInt(HOUSE_BASS.size)]; len = if (st == Style.HOUSE) 34 else 44 }
            Style.TECH_HOUSE -> { steps = TECH_BASS[rnd.nextInt(TECH_BASS.size)]; len = 20 }
            Style.PROGRESSIVE -> { val m = rnd.nextInt(3); steps = (0 until 16).filter { i -> when (m) { 0 -> i % 4 != 0; 1 -> i % 4 >= 2; else -> i % 4 == 2 || i % 4 == 3 } }.toIntArray(); len = 21 }
            Style.TRANCE -> { steps = if (rnd.nextFloat() < 0.5f) intArrayOf(2, 6, 10, 14) else (0 until 16).filter { it % 4 != 0 }.toIntArray(); len = if (steps.size == 4) 40 else 20 }
            Style.TECHNO, Style.MELODIC_TECHNO -> { val m = rnd.nextInt(3); steps = (0 until 16).filter { i -> if (m == 1) i % 4 >= 2 else i % 4 != 0 }.toIntArray(); len = 18 }
            Style.AMBIENT -> { steps = intArrayOf(0); len = BAR - 12 }
        }
        // Tonwahl je Schritt einmal festlegen: das ergibt ein wiedererkennbares Motiv
        val pick = IntArray(16) { val r = rnd.nextInt(100); when (st) {
            Style.TECH_HOUSE -> if (r < 66) 0 else if (r < 88) 7 else if (r < 94) 6 else 4
            Style.TECHNO -> if (r < 84) 0 else if (r < 94) 7 else if (s.scale == Theory.PHRYGIAN) 1 else 0
            Style.PROGRESSIVE, Style.TRANCE, Style.MELODIC_TECHNO -> if (r < 90) 0 else 7
            Style.AMBIENT -> 0
            else -> if (r < 58) 0 else if (r < 75) 7 else if (r < 90) 4 else 6
        } }
        val firstStep = steps.minOrNull() ?: 0
        for (b in 0 until c.bars) {
            val d = degAt(s, b); val next = degAt(s, b + 1)
            // Stufe so legen, dass der Bass nicht durch die Oktaven springt
            val base = if (d >= 4 && Theory.semis(s.scale, d) + root > 41) d - 7 else d
            for (k in steps) {
                var deg = base + (if (k == firstStep) 0 else pick[k])
                // Durchgangston zum nächsten Akkord auf dem letzten Ton des Takts
                if (k == steps.last() && next != d && st != Style.TECHNO && st != Style.TECH_HOUSE && st != Style.AMBIENT && b % 2 == 1) deg = base + (if (next > d) 1 else -1)
                c.notes.add(Note(b * BAR + k * STEP, len, (root + Theory.semis(s.scale, deg)).coerceIn(24, 72), if (k % 4 == 0) 0.95f else if (k % 2 == 0) 0.88f else 0.76f))
            }
        }
        trim(c)
    }

    // ------------------------------------------------------------ Akkorde

    /** Akkord einer Stufe, so umgekehrt, dass er nahe am vorigen Akkord liegt (Stimmführung). */
    fun voicing(s: Song, degree: Int, prev: List<Int>?): List<Int> {
        val seventh = s.style == Style.DEEP_HOUSE || s.style == Style.HOUSE || s.style == Style.MELODIC_HOUSE
        val degs = when {
            s.style == Style.TECHNO -> intArrayOf(0, 2, 4)
            s.style == Style.AMBIENT -> intArrayOf(0, 2, 4, 8)
            seventh -> intArrayOf(0, 2, 4, 6)
            else -> intArrayOf(0, 2, 4, 7)
        }
        val lo = 52; val center = 62.0
        val pcs = degs.map { s.root + Theory.semis(s.scale, degree + it) }
        // jede Stimme in die Lage um center legen, dann die beste der möglichen Umkehrungen nehmen
        var best: List<Int> = emptyList(); var cost = 1e9
        for (inv in pcs.indices) for (shift in -1..1) {
            var n = lo + shift * 3
            val v = ArrayList<Int>()
            for (i in pcs.indices) { val pc = Math.floorMod(pcs[(i + inv) % pcs.size], 12); while (Math.floorMod(n, 12) != pc) n++; if (n !in v) v.add(n); n++ }
            val mean = v.average()
            var q = Math.abs(mean - center) * 0.8 + (v.last() - v.first()) * 0.12
            for (i in 1 until v.size) if (v[i] - v[i - 1] == 1) q += 3          // kleine Sekunden in der Mitte klingen matschig
            if (prev != null) for (x in v) q += prev.minOf { Math.abs(it - x) } * 0.9
            if (q < cost) { cost = q; best = v }
        }
        return best
    }

    fun chords(s: Song, c: Clip, rnd: Random, long: Boolean) {
        c.notes.clear()
        // Rhythmus: Paare aus Startschritt und Länge in Sechzehnteln
        val rh: Array<IntArray> = if (long) arrayOf(intArrayOf(0, 16)) else when (s.style) {
            Style.HOUSE -> arrayOf(arrayOf(intArrayOf(2, 2), intArrayOf(6, 2), intArrayOf(10, 2), intArrayOf(14, 2)), arrayOf(intArrayOf(0, 3), intArrayOf(3, 3), intArrayOf(6, 4), intArrayOf(11, 3)), arrayOf(intArrayOf(0, 2), intArrayOf(3, 2), intArrayOf(7, 2), intArrayOf(10, 4)))[rnd.nextInt(3)]
            Style.TECH_HOUSE -> arrayOf(arrayOf(intArrayOf(3, 1), intArrayOf(6, 2)), arrayOf(intArrayOf(7, 1), intArrayOf(10, 2)), arrayOf(intArrayOf(6, 2)))[rnd.nextInt(3)]
            Style.DEEP_HOUSE -> arrayOf(arrayOf(intArrayOf(0, 5), intArrayOf(7, 7)), arrayOf(intArrayOf(3, 3), intArrayOf(10, 5)), arrayOf(intArrayOf(0, 3), intArrayOf(6, 2), intArrayOf(11, 4)))[rnd.nextInt(3)]
            Style.TECHNO -> arrayOf(arrayOf(intArrayOf(3, 2), intArrayOf(11, 2)), arrayOf(intArrayOf(6, 3)), arrayOf(intArrayOf(0, 16)))[rnd.nextInt(3)]
            Style.TRANCE -> arrayOf(arrayOf(intArrayOf(0, 16)), arrayOf(intArrayOf(0, 3), intArrayOf(3, 3), intArrayOf(6, 2), intArrayOf(8, 3), intArrayOf(11, 3), intArrayOf(14, 2)))[rnd.nextInt(2)]
            else -> arrayOf(intArrayOf(0, 16))
        }
        var prev: List<Int>? = null
        for (b in 0 until c.bars) {
            val v = voicing(s, degAt(s, b), prev); prev = v
            for ((k, r) in rh.withIndex()) for (p in v) c.notes.add(Note(b * BAR + r[0] * STEP, r[1] * STEP - (if (r[1] >= 16) 4 else 6), p, if (k == 0) 0.85f else 0.74f))
        }
        if (rh.size == 1 && rh[0][1] == 16) tie(c)
    }

    /** Gleichbleibende Töne über die Taktgrenze halten statt neu anschlagen. */
    private fun tie(c: Clip) {
        val out = ArrayList<Note>()
        for (n in c.notes.sortedBy { it.start }) {
            val p = out.lastOrNull { it.pitch == n.pitch && Math.abs(it.start + it.len - n.start) <= 8 }
            if (p != null) p.len = n.start + n.len - p.start else out.add(n)
        }
        c.notes = out
    }

    // ------------------------------------------------------------ Melodie

    private val MOTIFS = arrayOf(            // Start und Länge in Sechzehnteln
        "0:3 3:3 6:4 12:4", "0:4 6:2 8:4 14:2", "0:2 3:2 6:2 10:4", "2:2 4:4 10:2 12:4", "0:6 6:2 8:6", "0:3 4:2 7:3 11:5", "0:8 10:2 12:4", "3:3 6:2 8:3 12:3"
    )
    private val STAB = arrayOf("3:1 6:1 11:1", "2:1 5:1 10:1", "6:2 14:1", "3:1 7:1 10:1 14:1", "0:1 3:1 6:1")
    private val SLOWM = arrayOf("0:8 8:8", "0:12 12:4", "4:12", "0:6 8:6", "0:16")

    private fun leadRoot(s: Song) = if (s.root <= 6) 60 + s.root else 48 + s.root

    private fun chordTone(deg: Int, chord: Int): Boolean { val x = Math.floorMod(deg - chord, 7); return x == 0 || x == 2 || x == 4 }
    private fun toChord(deg: Int, chord: Int): Int { for (d in 0..3) { if (chordTone(deg - d, chord)) return deg - d; if (chordTone(deg + d, chord)) return deg + d }; return deg }

    enum class Tune(val label: String) { A("A"), B("B"), CALM("Ruhig") }

    fun lead(s: Song, c: Clip, rnd: Random, kind: Tune = Tune.A, like: Clip? = null) {
        if (kind != Tune.A && like != null && like.notes.isNotEmpty()) { vary(s, c, like, kind, rnd); return }
        c.notes.clear()
        if (s.style == Style.TECHNO) { sequence(s, c, rnd, leadRoot(s) - 12, 0.62f); return }
        val src = when (s.style) { Style.TECH_HOUSE -> STAB; Style.AMBIENT -> SLOWM; else -> MOTIFS }
        fun parse(t: String) = t.split(' ').map { val a = it.split(':'); a[0].toInt() to a[1].toInt() }
        val rh = parse(src[rnd.nextInt(src.size)])
        // Verlauf: überwiegend Schritte, ab und zu ein Terzsprung, der danach zurückgeht
        var d = intArrayOf(2, 4, 7)[rnd.nextInt(3)]; var dir = if (rnd.nextBoolean()) 1 else -1
        val shape = rh.map { val x = d; val leap = rnd.nextFloat() < 0.28f; d += dir * (if (leap) 2 else 1); if (leap || rnd.nextFloat() < 0.3f) dir = -dir; if (d > 9) { d = 8; dir = -1 }; if (d < -1) { d = 0; dir = 1 }; x }
        val root = leadRoot(s)
        for (b in 0 until c.bars) {
            val chord = degAt(s, b)
            val last = b == c.bars - 1
            val half = b % 4 == 1                       // zweiter Takt: gleicher Anfang, anderes Ende
            for ((i, e) in rh.withIndex()) {
                if (last && c.bars > 1 && i > 0 && i >= rh.size - 1 && rh.size > 2) continue
                var deg = shape[i] + (if (half && i == rh.size - 1) (if (shape[i] > 4) -2 else 2) else 0)
                val strong = e.first % 4 == 0 || e.second >= 4 || i == 0
                if (strong) deg = toChord(deg, chord)
                var len = e.second * STEP - 4
                if (last && c.bars > 1 && i == maxOf(0, rh.size - 2)) { deg = toChord(if (rnd.nextBoolean()) 0 else 4, chord); len = BAR - e.first * STEP - 24 }
                c.notes.add(Note(b * BAR + e.first * STEP, len, root + Theory.semis(s.scale, deg), if (e.first % 4 == 0) 0.88f else 0.74f))
            }
        }
        trim(c)
    }

    /** B-Teil oder ruhige Fassung aus einer vorhandenen Melodie ableiten – der Song bleibt bei einer Idee. */
    private fun vary(s: Song, c: Clip, like: Clip, kind: Tune, rnd: Random) {
        c.notes = ArrayList(like.notes.map { it.copy() }); if (c.bars != like.bars) { val want = c.bars; c.bars = like.bars; c.resize(want) }
        val root = leadRoot(s)
        if (kind == Tune.CALM) {
            val keep = ArrayList<Note>()
            for (b in 0 until c.bars) {
                val bar = c.notes.filter { it.start / BAR == b }.sortedBy { it.start }
                val sel = bar.filterIndexed { i, n -> i == 0 || n.len >= 4 * STEP }.take(2)
                for ((i, n) in sel.withIndex()) { val end = if (i + 1 < sel.size) sel[i + 1].start else (b + 1) * BAR; keep.add(Note(n.start, Math.max(STEP, end - n.start - 8), n.pitch, n.vel * 0.85f)) }
            }
            c.notes = keep
        } else for (n in c.notes) {
            val chord = degAt(s, n.start / BAR)
            val pos = (n.start % BAR) / STEP
            // zweite Takthälfte höher geführt: wirkt wie eine Antwort
            var deg = Theory.degree(root, s.scale, n.pitch) + (if (pos >= 8) 2 else if (n.start / BAR % 2 == 1) 1 else 0)
            if (pos % 4 == 0 || n.len >= 4 * STEP) deg = toChord(deg, chord)
            n.pitch = (root + Theory.semis(s.scale, deg)).coerceIn(36, 96)
        }
    }

    /** Hypnotische Tonfolge, die sich gegen den Takt verschiebt (Techno). */
    private fun sequence(s: Song, c: Clip, rnd: Random, root: Int, dens: Float) {
        val len = intArrayOf(3, 5, 6, 7)[rnd.nextInt(4)]
        val seq = IntArray(len) { intArrayOf(0, 0, 2, 4, 6, 7, 3)[rnd.nextInt(7)] }; seq[0] = 0
        val hits = (16 * dens).toInt() + rnd.nextInt(-1, 2); val rot = rnd.nextInt(16)
        var n = 0
        for (i in 0 until c.bars * 16) { val k = (i + 16 - rot) % 16; if ((k * hits) % 16 < hits) { c.notes.add(Note(i * STEP, 16, root + Theory.semis(s.scale, seq[n % len]), if (i % 4 == 0) 0.9f else 0.62f + rnd.nextFloat() * 0.2f)); n++ } }
    }

    fun arp(s: Song, c: Clip, rnd: Random) {
        c.notes.clear()
        if (s.style == Style.TECHNO) { sequence(s, c, rnd, leadRoot(s), 0.5f); return }
        val root = leadRoot(s) - (if (leadRoot(s) > 62) 12 else 0)
        val pat = arrayOf(intArrayOf(0, 2, 4, 7), intArrayOf(0, 4, 7, 9), intArrayOf(7, 4, 2, 0), intArrayOf(0, 7, 4, 9), intArrayOf(0, 2, 4, 2))[rnd.nextInt(5)]
        val hits = when (s.style) { Style.TRANCE, Style.PROGRESSIVE -> 16 - rnd.nextInt(0, 4); Style.AMBIENT -> 5; Style.TECH_HOUSE -> 5; Style.DEEP_HOUSE, Style.HOUSE -> rnd.nextInt(6, 9); else -> rnd.nextInt(9, 13) }
        for (b in 0 until c.bars) {
            val ch = degAt(s, b); var n = 0
            for (i in 0 until 16) if ((i * hits) % 16 < hits) {
                val up = if (n / pat.size % 2 == 1 && s.style != Style.AMBIENT) 0 else 0
                c.notes.add(Note(b * BAR + i * STEP, if (s.style == Style.AMBIENT) 60 else 18, root + Theory.semis(s.scale, ch + pat[n % pat.size] + up), if (i % 4 == 0) 0.85f else if (i % 2 == 0) 0.7f else 0.58f)); n++
            }
        }
    }

    private fun trim(c: Clip) {
        // einstimmige Linien: kein Ton überlappt den nächsten
        c.notes.sortBy { it.start }
        for (i in 0 until c.notes.size - 1) { val g = c.notes[i + 1].start - c.notes[i].start; if (g > 0 && c.notes[i].len > g) c.notes[i].len = Math.max(6, g - 2) }
        for (n in c.notes) if (n.start + n.len > c.ticks) n.len = c.ticks - n.start
    }

    // ------------------------------------------------------------ Übergänge

    enum class Fx(val label: String, val bars: Int) { RISE8("Aufbau 8 Takte", 8), RISE4("Aufbau 4 Takte", 4), HIT("Einsatz", 1), DOWN("Abgang", 2), SWELL("Rückwärts", 1) }

    fun fx(c: Clip, kind: Fx) {
        c.notes.clear(); c.bars = kind.bars
        val L = c.ticks
        fun n(pad: Int, start: Int, len: Int, vel: Float) { c.notes.add(Note(start, len, pad, vel)) }
        when (kind) {
            Fx.RISE8, Fx.RISE4 -> { n(0, 0, L, 0.85f); n(1, L / 2, L / 2, 0.6f); n(2, L - 2 * BAR, 2 * BAR, 0.6f); n(6, L - 2 * BEAT, 2 * BEAT, 0.8f) }
            Fx.HIT -> { n(3, 0, BAR, 0.9f); n(4, 0, BAR, 0.85f) }
            Fx.DOWN -> { n(5, 0, L, 0.8f); n(7, 0, BAR, 0.75f) }
            Fx.SWELL -> n(6, 0, L, 0.8f)
        }
    }

    // ------------------------------------------------------------ Spuren und Neuwürfe

    fun newTrack(s: Song, role: Role, rnd: Random): Track {
        val t = Track(s.nextTrackId(), role, role.label, COLOR_OF[role.ordinal])
        pickSound(s, t, rnd); mixDefaults(s, t)
        return t
    }
    private val COLOR_OF = intArrayOf(0, 1, 2, 3, 4, 5, 6)

    /** Startbausteine einer Spur anlegen. */
    fun seed(s: Song, t: Track, rnd: Random) {
        t.clips.clear()
        fun clip(name: String, bars: Int): Clip = Clip(t.nextClipId(), name, bars).also { t.clips.add(it) }
        when (t.role) {
            Role.DRUMS -> for (b in Beat.values()) { val k = rnd.nextInt(); drums(s, clip(b.label, if (b == Beat.FILL) 1 else if (b == Beat.KICK) 1 else 2), b, Random(if (b == Beat.TOPS) lastSeed else k)); if (b == Beat.FULL) lastSeed = k }
            Role.BASS -> { bass(s, clip("A", 4), rnd); val b = clip("B", 4); bass(s, b, rnd) }
            Role.CHORDS -> { chords(s, clip("A", 4), rnd, false); chords(s, clip("Weit", 4), rnd, true) }
            Role.LEAD -> { val a = clip("A", 4); lead(s, a, rnd); lead(s, clip("B", 4), rnd, Tune.B, a); lead(s, clip("Ruhig", 4), rnd, Tune.CALM, a) }
            Role.ARP -> { arp(s, clip("A", 4), rnd); arp(s, clip("B", 4), rnd) }
            Role.FX -> for (k in Fx.values()) fx(clip(k.label, k.bars), k)
            Role.VOCAL -> {}
        }
    }
    private var lastSeed = 1

    /** Einen Baustein neu erfinden – passend zu seiner Aufgabe und seinem Namen. */
    fun reroll(s: Song, t: Track, c: Clip, rnd: Random) {
        c.lanes.clear()
        when (t.role) {
            Role.DRUMS -> drums(s, c, Beat.values().firstOrNull { it.label == c.name } ?: Beat.FULL, rnd)
            Role.BASS -> bass(s, c, rnd)
            Role.CHORDS -> chords(s, c, rnd, c.name.startsWith("Weit"))
            Role.LEAD -> lead(s, c, rnd)
            Role.ARP -> arp(s, c, rnd)
            Role.FX -> fx(c, Fx.values()[rnd.nextInt(Fx.values().size)])
            Role.VOCAL -> {}
        }
    }

    /** Leichte Abwandlung: einige Töne ändern sich, der Charakter bleibt. */
    fun mutate(s: Song, t: Track, c: Clip, rnd: Random) {
        if (c.notes.isEmpty()) { reroll(s, t, c, rnd); return }
        if (t.kind == Kind.DRUMS) {
            val drop = c.notes.filter { it.pitch != KICK && it.pitch != CLAP && rnd.nextFloat() < 0.14f }; c.notes.removeAll(drop.toSet())
            repeat(2 + c.bars) { val st = rnd.nextInt(c.bars * 16); val p = intArrayOf(HAT, PERC, SHAKE, EXTRA, SNARE)[rnd.nextInt(5)]; if (c.notes.none { it.pitch == p && it.start == st * STEP }) c.notes.add(Note(st * STEP, STEP, p, 0.4f + rnd.nextFloat() * 0.3f)) }
            return
        }
        if (t.role == Role.CHORDS) return
        val root = leadRoot(s)
        for (n in c.notes) if (rnd.nextFloat() < 0.3f) {
            val chord = degAt(s, n.start / BAR)
            val d = Theory.degree(root, s.scale, n.pitch) + intArrayOf(-2, -1, 1, 2)[rnd.nextInt(4)]
            n.pitch = (root + Theory.semis(s.scale, if (n.start / STEP % 4 == 0) toChord(d, chord) else d)).coerceIn(24, 100)
        }
    }

    // ------------------------------------------------------------ Ganzer Song

    fun blank(style: Style): Song {
        val s = Song(); val rnd = Random.Default
        s.style = style; s.bpm = style.bpm.first + (style.bpm.last - style.bpm.first) / 2
        s.swing = if (style == Style.HOUSE || style == Style.DEEP_HOUSE || style == Style.TECH_HOUSE) 0.1f else 0f
        for (r in arrayOf(Role.DRUMS, Role.BASS, Role.CHORDS, Role.LEAD)) {
            val t = newTrack(s, r, rnd)
            t.clips.add(Clip(1, "A", if (r == Role.DRUMS) 1 else 4))
            s.tracks = s.tracks + t
        }
        s.parts = emptyList()
        return s
    }

    fun create(style: Style, mood: Int, template: Int, rnd: Random): Song {
        val s = Song(); s.style = style
        s.bpm = rnd.nextInt(style.bpm.first, style.bpm.last + 1)
        s.swing = when (style) { Style.HOUSE -> 0.1f; Style.DEEP_HOUSE -> 0.16f; Style.TECH_HOUSE -> 0.12f; Style.MELODIC_HOUSE -> 0.06f; else -> 0f }
        s.root = rnd.nextInt(12)
        s.scale = when (mood) {
            DARK -> if (style == Style.TECHNO || style == Style.TECH_HOUSE) (if (rnd.nextBoolean()) Theory.PHRYGIAN else Theory.MINOR) else Theory.MINOR
            BRIGHT -> if (style == Style.TECHNO || style == Style.TECH_HOUSE || rnd.nextFloat() < 0.35f) Theory.DORIAN else Theory.MAJOR
            else -> when (style) { Style.TECHNO -> if (rnd.nextFloat() < 0.4f) Theory.PHRYGIAN else Theory.MINOR; Style.AMBIENT, Style.PROGRESSIVE, Style.TRANCE -> if (rnd.nextFloat() < 0.35f) Theory.MAJOR else Theory.MINOR; Style.HOUSE, Style.DEEP_HOUSE -> if (rnd.nextFloat() < 0.4f) Theory.DORIAN else Theory.MINOR; else -> Theory.MINOR }
        }
        s.room = when (style) { Style.AMBIENT -> 0.85f; Style.TECH_HOUSE -> 0.25f; Style.TRANCE, Style.MELODIC_TECHNO -> 0.6f; else -> 0.45f }
        s.echoSteps = if (style == Style.TECHNO || style == Style.TRANCE || style == Style.PROGRESSIVE) 3 else if (style == Style.AMBIENT) 6 else 3
        newProg(s, rnd)
        for (r in Role.values()) { val t = newTrack(s, r, rnd); seed(s, t, rnd); s.tracks = s.tracks + t }
        Arranger.build(s, Arranger.templates(style).let { it[template.coerceIn(0, it.size - 1)] }, rnd)
        s.name = NAMES_A[rnd.nextInt(NAMES_A.size)] + " " + NAMES_B[rnd.nextInt(NAMES_B.size)]
        return s
    }
    private val NAMES_A = arrayOf("Stille", "Rote", "Letzte", "Lange", "Kalte", "Helle", "Ferne", "Blaue", "Erste", "Wilde")
    private val NAMES_B = arrayOf("Nacht", "Welle", "Glut", "Strecke", "Küste", "Linie", "Stunde", "Halle", "Brücke", "Kurve")
}
