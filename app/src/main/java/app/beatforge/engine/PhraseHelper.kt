package app.beatforge.engine

/** Vorlagen und Tipps für den Song-Aufbau in Phrasen (8/16/32 Takte). */
object PhraseHelper {
    private const val K = 1
    private const val C = 2
    private const val H = 4
    private const val O = 8
    private const val P = 16
    private const val B = 32
    private const val L = 64
    private const val PAD = 128
    private const val V = 256
    private const val ALL = Tracks.ALL

    class Template(val name: String, val info: String, private val parts: List<Section>) {
        fun build(): List<Section> = parts.map { it.copy() }
        val bars: Int get() = parts.sumOf { it.bars }
    }

    private fun s(type: Int, bars: Int, pat: Int, mask: Int, fill: Boolean = false, sweep: Int = 0) = Section(type, bars, pat, mask, fill, sweep)

    private val DJ_LONG = Template(
        "DJ-Track", "Langes Intro und Outro nur mit Drums – ideal zum Mixen.",
        listOf(
            s(Section.INTRO, 16, 0, K or H or P),
            s(Section.BUILD, 16, 0, K or H or O or C or P or B, true, 1),
            s(Section.DROP, 32, 0, ALL),
            s(Section.BREAK, 16, 2, PAD or L or V or H, true),
            s(Section.DROP, 32, 1, ALL),
            s(Section.OUTRO, 16, 0, K or H or C or P)
        )
    )
    private val SHORT = Template(
        "Kurz", "Kompakte Version, etwa zwei Minuten.",
        listOf(
            s(Section.INTRO, 8, 0, K or H),
            s(Section.BUILD, 8, 0, K or H or C or P or B, true, 1),
            s(Section.DROP, 16, 0, ALL),
            s(Section.BREAK, 8, 2, PAD or L or V, true),
            s(Section.DROP, 16, 1, ALL),
            s(Section.OUTRO, 8, 0, K or H or C)
        )
    )
    private val VOCAL_SONG = Template(
        "Song mit Gesang", "Vers und Refrain im Wechsel, Gesang durchgehend möglich.",
        listOf(
            s(Section.INTRO, 8, 0, K or H or PAD),
            s(Section.VERSE, 16, 0, K or H or C or B or PAD or V, true),
            s(Section.CHORUS, 16, 1, ALL),
            s(Section.VERSE, 16, 0, K or H or C or P or B or PAD or V, true),
            s(Section.CHORUS, 16, 1, ALL),
            s(Section.BREAK, 8, 2, PAD or L or V, true),
            s(Section.CHORUS, 16, 1, ALL),
            s(Section.OUTRO, 8, 0, K or H or PAD)
        )
    )
    private val AMBIENT_ARC = Template(
        "Ambient-Bogen", "Langsam aufbauen, füllen und wieder ausklingen lassen.",
        listOf(
            s(Section.INTRO, 8, 0, PAD),
            s(Section.BUILD, 8, 0, PAD or L, true, 1),
            s(Section.DROP, 16, 0, ALL),
            s(Section.BREAK, 8, 2, PAD or L or B or V, true),
            s(Section.DROP, 16, 1, ALL),
            s(Section.OUTRO, 8, 0, PAD)
        )
    )

    private val PROG_LONG = Template(
        "Lange Spannungsbögen", "Typisch für Progressive, Melodic Techno und Trance: langer Aufbau, großes Break.",
        listOf(
            s(Section.INTRO, 32, 0, K or H or P),
            s(Section.BUILD, 16, 0, K or H or O or C or P or B, true, 1),
            s(Section.DROP, 32, 0, ALL),
            s(Section.BREAK, 32, 2, PAD or L or V, false),
            s(Section.BUILD, 16, 2, PAD or L or V or H or C, true, 1),
            s(Section.DROP, 32, 1, ALL),
            s(Section.OUTRO, 32, 0, K or H or C or P)
        )
    )

    fun templates(style: Style): List<Template> = when (style) {
        Style.AMBIENT -> listOf(AMBIENT_ARC, VOCAL_SONG, SHORT)
        Style.PROGRESSIVE, Style.MELODIC_HOUSE, Style.MELODIC_TECHNO, Style.TRANCE -> listOf(PROG_LONG, DJ_LONG, SHORT, VOCAL_SONG)
        else -> listOf(DJ_LONG, SHORT, VOCAL_SONG)
    }

    /** Sinnvolle Spur-Vorgabe, wenn ein neuer Abschnitt dieses Typs angelegt wird. */
    fun defaultMask(type: Int, style: Style): Int = when (type) {
        Section.INTRO, Section.OUTRO -> if (style == Style.AMBIENT) PAD else K or H or P
        Section.BUILD -> if (style == Style.AMBIENT) PAD or L else K or H or O or C or P or B
        Section.BREAK -> PAD or L or V
        Section.VERSE -> K or H or C or B or PAD or V
        else -> ALL
    }

    /**
     * Song glätten: Übergänge vor Höhepunkten, Filterfahrten in Aufbau und Outro, ein Crash auf jeden
     * Einsatz, Überblenden der Spuren und kleine Fills am Ende jeder 8-Takt-Phrase.
     */
    fun smooth(p: Project) {
        val secs = p.sections
        for (i in secs.indices) {
            val cur = secs[i]
            val next = secs.getOrNull(i + 1)
            val peakNext = next != null && (next.type == Section.DROP || next.type == Section.CHORUS)
            if (peakNext) {
                cur.fill = true
                cur.fx = if (cur.type == Section.BREAK) 3 else 0      // Break: Ton-Riser, sonst Riser + Wirbel
                if (cur.type == Section.BUILD) cur.sweep = 1
                next!!.shot = 2                                         // Crash auf den Einsatz
            }
            if (next != null && next.type == Section.BREAK && (cur.type == Section.DROP || cur.type == Section.CHORUS)) next.shot = 3
            if (cur.type == Section.OUTRO && i == secs.size - 1) cur.sweep = 2
        }
        if (p.blendBars < 2) p.blendBars = 2
        p.phraseFills = true
    }

    /** Prüft den Aufbau und gibt verständliche Tipps zurück. */
    fun hints(p: Project): List<String> {
        val secs = p.sections
        val out = ArrayList<String>()
        if (secs.isEmpty()) {
            out.add("Noch kein Aufbau: Wähle oben eine Vorlage oder füge Abschnitte hinzu.")
            return out
        }
        val club = p.style != Style.AMBIENT
        val odd = secs.indices.filter { secs[it].bars % 8 != 0 }
        if (odd.isNotEmpty()) {
            out.add("Abschnitt ${odd.joinToString(", ") { (it + 1).toString() }} ist kein Vielfaches von 8 Takten. Hörer und DJs erwarten Wechsel nach 8, 16 oder 32 Takten.")
        }
        if (club) {
            val first = secs.first()
            if (first.mask and K == 0 || first.bars < 16) {
                out.add("Zum Einmixen: Intro mit Kick und mindestens 16 Takten, ohne Bass und Melodie.")
            } else if (first.mask and (B or L or PAD) != 0) {
                out.add("Im Intro spielen schon Bass oder Melodie. Nur Drums lassen sich leichter mixen.")
            }
            val last = secs.last()
            if (last.mask and K == 0 || last.bars < 16) {
                out.add("Zum Rausmixen: Outro mit Kick und mindestens 16 Takten.")
            }
        }
        if (secs.none { it.type == Section.DROP || it.type == Section.CHORUS }) {
            out.add("Es fehlt ein Höhepunkt (Drop oder Refrain) mit allen Spuren.")
        }
        for (i in 1 until secs.size) {
            val cur = secs[i]
            val prev = secs[i - 1]
            if (cur.type == Section.DROP || cur.type == Section.CHORUS) {
                if (!prev.fill) out.add("Vor ${Section.TYPES[cur.type]} (Abschnitt ${i + 1}) fehlt ein Übergang. Schalte im Abschnitt davor „Übergang“ ein.")
                if (club && cur.type == Section.DROP && prev.mask and K != 0 && prev.mask and B != 0 && prev.type != Section.BUILD) {
                    out.add("Der Drop (Abschnitt ${i + 1}) wirkt stärker, wenn davor Kick und Bass kurz aussetzen (Break).")
                }
            }
            val added = Integer.bitCount(cur.mask and prev.mask.inv())
            if (added >= 5 && cur.type != Section.DROP && cur.type != Section.CHORUS) {
                out.add("Bei Abschnitt ${i + 1} kommen $added Spuren auf einmal dazu. Schichte lieber alle 8 Takte ein bis zwei Elemente.")
            }
        }
        for (i in 1 until secs.size) {
            if (secs[i].mask == secs[i - 1].mask && secs[i].pat == secs[i - 1].pat && secs[i].bars + secs[i - 1].bars > 32) {
                out.add("Abschnitt $i und ${i + 1} sind identisch und zusammen sehr lang. Wechsle das Pattern oder nimm eine Spur raus.")
            }
        }
        val sec = p.songSeconds()
        if (club && sec < 150) out.add("Der Track dauert nur ${sec / 60}:${"%02d".format(sec % 60)} min. Für DJ-Sets sind 4–6 Minuten üblich.")
        if (secs.any { it.mask and V != 0 }.not()) out.add("Der Gesang ist in keinem Abschnitt aktiv.")
        if (out.isEmpty()) out.add("Der Aufbau ist stimmig: klare Phrasen, Übergänge und ein Höhepunkt.")
        return out
    }
}
