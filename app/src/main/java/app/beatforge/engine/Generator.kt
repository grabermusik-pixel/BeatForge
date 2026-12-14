package app.beatforge.engine

import kotlin.random.Random

/** Erzeugt Patterns nach stiltypischen Regeln – komplett oder spurweise. */
object Generator {

    private val PROG_MINOR = arrayOf(
        intArrayOf(0, 5, 2, 6), intArrayOf(0, 3, 5, 4), intArrayOf(0, 6, 5, 6),
        intArrayOf(0, 0, 5, 6), intArrayOf(0, 2, 3, 5), intArrayOf(0, 5, 3, 4)
    )
    private val PROG_MAJOR = arrayOf(
        intArrayOf(0, 4, 5, 3), intArrayOf(0, 5, 3, 4), intArrayOf(0, 3, 0, 4),
        intArrayOf(0, 2, 3, 4), intArrayOf(0, 3, 5, 3)
    )
    private val STATIC = arrayOf(
        intArrayOf(0, 0, 0, 0), intArrayOf(0, 0, 0, 0), intArrayOf(0, 0, 5, 5),
        intArrayOf(0, 0, 0, 6), intArrayOf(0, 0, 3, 3)
    )
    private val SLOW_MINOR = arrayOf(
        intArrayOf(0, 0, 5, 5), intArrayOf(0, 0, 5, 6), intArrayOf(0, 0, 3, 5),
        intArrayOf(0, 5, 2, 6), intArrayOf(0, 6, 5, 6)
    )
    private val HOUSE_BASS = arrayOf(
        intArrayOf(2, 6, 10, 14), intArrayOf(0, 3, 6, 10, 13), intArrayOf(2, 5, 8, 11, 14),
        intArrayOf(0, 2, 6, 8, 10, 14), intArrayOf(3, 6, 10, 11, 14), intArrayOf(0, 3, 6, 8, 11, 14)
    )
    private val TECH_HOUSE_BASS = arrayOf(
        intArrayOf(0, 3, 6, 7, 10, 14), intArrayOf(2, 3, 6, 10, 11, 14), intArrayOf(0, 2, 3, 8, 10, 11),
        intArrayOf(3, 6, 7, 11, 14, 15), intArrayOf(1, 2, 6, 9, 10, 14), intArrayOf(2, 3, 7, 10, 11, 15)
    )
    private val LEAD_SPOTS = intArrayOf(0, 3, 6, 8, 10, 11, 14, 2, 12, 5)

    /** Klänge, die zum Stil passen: Drum-Kits, Bässe, Melodie-Instrumente, Flächen (erster Eintrag = Vorgabe). */
    private class Pool(val kits: IntArray, val bass: Array<String>, val lead: Array<String>, val pad: Array<String>)

    private fun pool(style: Style): Pool = when (style) {
        Style.HOUSE -> Pool(intArrayOf(0, 3),
            arrayOf("House-Bass", "Pluck-Bass", "Moog-Bass", "Oktav-Bass", "Warmer Analog-Bass", "E-Bass (gezupft)"),
            arrayOf("Pluck", "E-Piano", "Klavier", "Orgel", "Marimba", "Glas-Pluck", "FM-Pluck"),
            arrayOf("Warm", "Strings", "E-Piano", "Analog-Chor-Fläche", "Orgel"))
        Style.TECH_HOUSE -> Pool(intArrayOf(0, 3, 6),
            arrayOf("Pluck-Bass", "Donk", "Rechteck-Bass", "Stakkato-Bass", "FM-Bass", "Oktav-Bass"),
            arrayOf("Techno-Stab", "Detroit-Stab", "Blip", "Rave-Stab", "Orgel"),
            arrayOf("Dunkel", "Dub-Techno-Akkord", "Akkord-Stab kurz"))
        Style.DEEP_HOUSE -> Pool(intArrayOf(0, 2, 4),
            arrayOf("House-Bass", "Sub", "Dub-Sub", "Warmer Analog-Bass", "E-Bass (gezupft)"),
            arrayOf("E-Piano", "Vibraphon", "Kalimba", "Weicher Sägezahn", "Marimba"),
            arrayOf("Warm", "E-Piano", "Dub-Techno-Akkord", "Sanfte Streicher", "Analog-Chor-Fläche"))
        Style.PROGRESSIVE -> Pool(intArrayOf(0, 3),
            arrayOf("House-Bass", "Moog-Bass", "Breiter Sägezahn", "Warmer Analog-Bass", "Oktav-Bass"),
            arrayOf("Pluck", "Trance-Pluck", "Dunkles Arp", "FM-Pluck", "Glas-Pluck", "PWM-Lead"),
            arrayOf("Strings", "Supersaw-Fläche", "Weit", "Wandernde Fläche", "Filter-Schwung"))
        Style.MELODIC_HOUSE -> Pool(intArrayOf(0, 2),
            arrayOf("House-Bass", "Moog-Bass", "Warmer Analog-Bass", "Sub"),
            arrayOf("Pluck", "Glas-Pluck", "Kalimba", "Harfe", "E-Piano", "Weicher Sägezahn", "Glocke"),
            arrayOf("Warm", "Weit", "Sanfte Streicher", "Schimmer", "Wandernde Fläche", "Chor (Aah)"))
        Style.TECHNO -> Pool(intArrayOf(3, 1, 5),
            arrayOf("Techno-Rumble", "Rumble (Kick-Bass)", "Hard-Bass", "Acid", "FM-Bass", "Zap-Bass"),
            arrayOf("Techno-Stab", "Acid-Lead", "Metall (FM)", "Laser", "Blip", "Detroit-Stab", "Rave-Stab"),
            arrayOf("Dunkel", "Dunkle Drone", "Dub-Techno-Akkord", "Metallfläche", "Detroit-Strings"))
        Style.MELODIC_TECHNO -> Pool(intArrayOf(1, 3),
            arrayOf("Reese", "Techno-Rumble", "Moog-Bass", "Breiter Sägezahn"),
            arrayOf("Pluck", "Dunkles Arp", "Sync-Lead", "Glocke", "FM-Pluck", "Weltraum-Glocke"),
            arrayOf("Strings", "Weit", "Dunkel", "Detroit-Strings", "Wandernde Fläche", "Hohlfläche"))
        Style.TRANCE -> Pool(intArrayOf(0, 3),
            arrayOf("House-Bass", "Breiter Sägezahn", "Oktav-Bass", "Moog-Bass"),
            arrayOf("Supersaw", "Trance-Pluck", "Pluck", "Quint-Lead", "PWM-Lead"),
            arrayOf("Strings", "Supersaw-Fläche", "Trance-Gate", "Weit"))
        Style.AMBIENT -> Pool(intArrayOf(2),
            arrayOf("Sub", "Dub-Sub", "Kontrabass"),
            arrayOf("Glocke", "Harfe", "Kalimba", "Vibraphon", "Flöte", "Weltraum-Glocke", "Klavier"),
            arrayOf("Weit", "Schimmer", "Sanfte Streicher", "Chor (Aah)", "Sinus-Drone", "Atem-Fläche", "Wandernde Fläche"))
    }

    /** Alle Namen aus den Klang-Listen, die es nicht (mehr) gibt – für die Selbstprüfung. */
    fun missingPoolNames(): List<String> {
        val out = ArrayList<String>()
        for (st in Style.values()) {
            val pl = pool(st)
            for (n in pl.bass) if (SoundNames.BASS.indexOf(n) < 0) out.add(n)
            for (n in pl.lead) if (SoundNames.LEAD.indexOf(n) < 0) out.add(n)
            for (n in pl.pad) if (SoundNames.PAD.indexOf(n) < 0) out.add(n)
        }
        return out
    }

    /** Andere, zum Stil passende Klänge auswählen (Muster und Mixer bleiben). */
    fun pickSounds(p: Project, rnd: Random) {
        val pl = pool(p.style)
        val kit = pl.kits[rnd.nextInt(pl.kits.size)]
        p.sound[0] = kit
        p.sound[1] = SoundNames.BASS.indexOf(pl.bass[rnd.nextInt(pl.bass.size)]).coerceAtLeast(0)
        p.sound[2] = SoundNames.LEAD.indexOf(pl.lead[rnd.nextInt(pl.lead.size)]).coerceAtLeast(0)
        p.sound[3] = SoundNames.PAD.indexOf(pl.pad[rnd.nextInt(pl.pad.size)]).coerceAtLeast(0)
        if (p.style != Style.AMBIENT) p.sound[4] = rnd.nextInt(0, 8) else p.sound[4] = 2
    }

    const val MOOD_DARK = 0
    const val MOOD_AUTO = 1
    const val MOOD_BRIGHT = 2

    /**
     * Komplett neues Projekt im gewünschten Stil: Pattern A–D, Klänge, Mixer-Vorgaben, Song-Vorlage.
     * @param mood Stimmung: dunkel, automatisch (stiltypisch) oder hell
     * @param template Nummer der Song-Vorlage des Stils (Länge und Aufbau)
     */
    fun generate(p: Project, style: Style, rnd: Random, mood: Int = MOOD_AUTO, template: Int = 0) {
        p.style = style
        when (style) {
            Style.HOUSE -> {
                p.bpm = rnd.nextInt(120, 127); p.swing = 0.08f + rnd.nextFloat() * 0.08f
                p.scale = pick(rnd, intArrayOf(Scales.MINOR, Scales.DORIAN, Scales.MAJOR), intArrayOf(50, 35, 15))
            }
            Style.TECH_HOUSE -> {
                p.bpm = rnd.nextInt(124, 129); p.swing = 0.10f + rnd.nextFloat() * 0.08f
                p.scale = pick(rnd, intArrayOf(Scales.MINOR, Scales.DORIAN, Scales.PHRYGIAN), intArrayOf(45, 30, 25))
            }
            Style.DEEP_HOUSE -> {
                p.bpm = rnd.nextInt(118, 124); p.swing = 0.12f + rnd.nextFloat() * 0.08f
                p.scale = if (rnd.nextBoolean()) Scales.MINOR else Scales.DORIAN
            }
            Style.PROGRESSIVE -> {
                p.bpm = rnd.nextInt(120, 126); p.swing = 0f
                p.scale = pick(rnd, intArrayOf(Scales.MINOR, Scales.DORIAN, Scales.MAJOR), intArrayOf(55, 25, 20))
            }
            Style.MELODIC_HOUSE -> {
                p.bpm = rnd.nextInt(120, 125); p.swing = rnd.nextFloat() * 0.06f
                p.scale = pick(rnd, intArrayOf(Scales.MINOR, Scales.DORIAN), intArrayOf(65, 35))
            }
            Style.TECHNO -> {
                p.bpm = rnd.nextInt(128, 137); p.swing = 0f
                p.scale = if (rnd.nextBoolean()) Scales.MINOR else Scales.PHRYGIAN
            }
            Style.MELODIC_TECHNO -> {
                p.bpm = rnd.nextInt(120, 127); p.swing = 0f
                p.scale = pick(rnd, intArrayOf(Scales.MINOR, Scales.PHRYGIAN), intArrayOf(70, 30))
            }
            Style.TRANCE -> {
                p.bpm = rnd.nextInt(136, 142); p.swing = 0f
                p.scale = pick(rnd, intArrayOf(Scales.MINOR, Scales.MAJOR), intArrayOf(80, 20))
            }
            Style.AMBIENT -> {
                p.bpm = rnd.nextInt(72, 93); p.swing = 0f
                p.scale = pick(rnd, intArrayOf(Scales.MAJOR, Scales.DORIAN, Scales.MINOR), intArrayOf(40, 30, 30))
            }
        }
        if (mood == MOOD_DARK) {
            p.scale = if (style == Style.TECHNO || style == Style.TECH_HOUSE || style == Style.MELODIC_TECHNO) pick(rnd, intArrayOf(Scales.MINOR, Scales.PHRYGIAN), intArrayOf(55, 45)) else Scales.MINOR
        } else if (mood == MOOD_BRIGHT) {
            p.scale = if (style == Style.TECHNO || style == Style.TECH_HOUSE) Scales.DORIAN else pick(rnd, intArrayOf(Scales.MAJOR, Scales.DORIAN), intArrayOf(60, 40))
        }
        p.root = rnd.nextInt(12)
        // Arpeggio-Stile: die Melodie wandert mit den Akkorden mit
        p.leadFollow = style == Style.PROGRESSIVE || style == Style.MELODIC_HOUSE || style == Style.MELODIC_TECHNO ||
            style == Style.TRANCE || style == Style.AMBIENT
        mixerDefaults(p)
        pickSounds(p, rnd)

        val a = p.pats[0]
        for (t in 0 until Tracks.VOCAL) regenTrack(p, a, t, rnd)
        deriveVariants(p, rnd, Tracks.ALL)
        for (i in 4 until Project.PATTERNS) p.pats[i].clear()      // E–H bleiben frei für eigene Ideen
        p.editPat = 0
        val tpl = PhraseHelper.templates(style)
        p.sections = tpl[template.coerceIn(0, tpl.size - 1)].build()
        PhraseHelper.smooth(p)
    }

    /**
     * Bausteine B, C und D aus A ableiten, damit der ganze Song aus EINER Idee besteht:
     * B = Antwort für den zweiten Höhepunkt (gleicher Rhythmus, höher geführt, neue Percussion),
     * C = ruhige Fassung für das Break (ausgedünnte Melodie), D = Umkehrung mit neuen Hi-Hats.
     * @param mask welche Spuren übernommen werden (Bit je Spur)
     */
    fun deriveVariants(p: Project, rnd: Random, mask: Int) {
        val a = p.pats[0]
        val pl = leadPool(p)
        for (k in 1..3) {
            val d = p.pats[k]
            for (t in 0 until Tracks.DRUMS) if (mask shr t and 1 == 1) a.drums[t].copyInto(d.drums[t])
            if (mask and (1 shl Tracks.BASS) != 0) a.bass.copyInto(d.bass)
            if (mask and (1 shl Tracks.PAD) != 0) a.chords.copyInto(d.chords)
            if (mask and (1 shl Tracks.LEAD) != 0) varyLead(a.lead, d.lead, pl, k, rnd)
        }
        if (mask and (1 shl Tracks.PERC) != 0) { perc(p, p.pats[1], rnd); perc(p, p.pats[3], rnd) }
        if (mask and (1 shl Tracks.HAT) != 0) hat(p, p.pats[3], rnd)
    }

    /** Neue Idee nur für einen Teil des Tracks – in A und passend abgeleitet in B, C, D. */
    fun reroll(p: Project, what: Int, rnd: Random) {
        val a = p.pats[0]
        when (what) {
            REROLL_MELODY -> { lead(p, a, rnd); deriveVariants(p, rnd, 1 shl Tracks.LEAD) }
            REROLL_BASS -> { bass(p, a, rnd); deriveVariants(p, rnd, 1 shl Tracks.BASS) }
            REROLL_CHORDS -> { chords(p, a, rnd); deriveVariants(p, rnd, 1 shl Tracks.PAD) }
            REROLL_DRUMS -> {
                for (t in 0 until Tracks.DRUMS) regenTrack(p, a, t, rnd)
                deriveVariants(p, rnd, (1 shl Tracks.DRUMS) - 1)
            }
            else -> pickSounds(p, rnd)
        }
    }

    const val REROLL_MELODY = 0
    const val REROLL_BASS = 1
    const val REROLL_CHORDS = 2
    const val REROLL_DRUMS = 3
    const val REROLL_SOUNDS = 4

    /** Tonvorrat der Melodie: Akkordtöne (wenn sie den Akkorden folgt), sonst Fünfton-Leiter über zwei Oktaven. */
    private fun leadPool(p: Project): IntArray {
        if (p.leadFollow && p.style != Style.AMBIENT) return intArrayOf(0, 2, 4, 7, 9, 11)
        val penta = pentatonic(p.scale)
        return IntArray(10) { penta[it % 5] + 7 * (it / 5) }
    }

    private fun nearest(pool: IntArray, note: Int): Int {
        var best = 0
        for (i in pool.indices) if (Math.abs(pool[i] - note) < Math.abs(pool[best] - note)) best = i
        return best
    }

    /** Ruhepunkte der Tonart: Grundton, Terz, Quinte (in jeder Oktave). */
    private fun stable(note: Int): Boolean { val d = Math.floorMod(note, 7); return d == 0 || d == 2 || d == 4 }

    /** Die letzte Note eines Motivs auf einen Ruhepunkt führen – das Motiv wirkt dadurch abgeschlossen. */
    private fun resolveEnd(l: IntArray, pool: IntArray) {
        val last = (15 downTo 0).firstOrNull { l[it] >= 0 } ?: return
        if (stable(l[last])) return
        val i = nearest(pool, l[last])
        for (d in intArrayOf(-1, 1, -2, 2)) {
            val j = i + d
            if (j in pool.indices && stable(pool[j])) { l[last] = pool[j]; return }
        }
    }

    private fun varyLead(src: IntArray, dst: IntArray, pool: IntArray, kind: Int, rnd: Random) {
        src.copyInto(dst)
        val top = pool.size - 1
        when (kind) {
            1 -> {
                // Antwort: zweite Takthälfte eine Stufe höher, Schluss auf einem Ruhepunkt
                for (s in 8 until 16) if (dst[s] >= 0) dst[s] = pool[(nearest(pool, dst[s]) + 1).coerceAtMost(top)]
                resolveEnd(dst, pool)
            }
            2 -> {
                // Break: nur jede zweite Note bleibt – Raum zum Atmen
                var n = 0
                for (s in 0 until 16) if (dst[s] >= 0) { if (n % 2 == 1) dst[s] = -1; n++ }
                if (dst.none { it >= 0 }) src.copyInto(dst)
            }
            else -> {
                // Umkehrung: was aufwärts ging, geht abwärts (gespiegelt am ersten Ton)
                val first = dst.firstOrNull { it >= 0 } ?: return
                val c = nearest(pool, first)
                for (s in 0 until 16) if (dst[s] >= 0) dst[s] = pool[(2 * c - nearest(pool, dst[s])).coerceIn(0, top)]
                if (dst.contentEquals(src)) {
                    val s = (15 downTo 0).firstOrNull { dst[it] >= 0 }
                    if (s != null) dst[s] = pool[(nearest(pool, dst[s]) + (if (rnd.nextBoolean()) 1 else -1)).coerceIn(0, top)]
                }
                resolveEnd(dst, pool)
            }
        }
    }

    /**
     * Leeres Projekt: alle vier Patterns und der Song-Aufbau sind leer.
     * Tempo, Tonart und Stil bleiben; der Stil liefert nur die Start-Klänge und Mixer-Vorgaben.
     */
    fun blank(p: Project) {
        for (pt in p.pats) pt.clear()
        p.sections = emptyList()
        p.editPat = 0
        mixerDefaults(p)
    }

    /** Mixer, Effekt-Anteile und Klangauswahl passend zum Stil. */
    fun mixerDefaults(p: Project) {
        for (i in 0 until Tracks.COUNT) {
            p.mute[i] = false; p.solo[i] = false; p.vol[i] = 0.8f; p.pan[i] = 0f; p.rev[i] = 0f; p.del[i] = 0f
        }
        p.tone.fill(0f); p.dist.fill(0f); p.side.fill(0f); for (t in p.plug.indices) p.plug[t].fill(0f)
        val duck = p.style.duck.toFloat()
        p.side[Tracks.BASS] = duck; p.side[Tracks.PAD] = duck; p.side[Tracks.LEAD] = duck * 0.5f
        p.sidechainOn = true
        for (t in p.eq.indices) p.eq[t].fill(0f)
        p.masterComp = 0.3f
        p.masterFilter = 0f
        p.pan[Tracks.HAT] = -0.15f; p.pan[Tracks.OPEN_HAT] = 0.15f; p.pan[Tracks.PERC] = 0.25f
        p.rev[Tracks.CLAP] = 0.25f; p.rev[Tracks.HAT] = 0.05f; p.rev[Tracks.OPEN_HAT] = 0.08f
        p.rev[Tracks.PERC] = 0.2f; p.del[Tracks.PERC] = 0.15f
        p.rev[Tracks.VOCAL] = 0.3f; p.del[Tracks.VOCAL] = 0.15f
        // sound = Drum-Kit, Bass, Lead, Pad
        fun sounds(kit: Int, bass: Int, lead: Int, pad: Int) {
            p.sound[0] = kit; p.sound[1] = bass; p.sound[2] = lead; p.sound[3] = pad
            p.sound[4] = if (kit == 2) 2 else if (kit == 0) 0 else 1      // Percussion passend zum Kit
        }
        fun fx(leadRev: Float, leadDel: Float, padRev: Float) { p.rev[Tracks.LEAD] = leadRev; p.del[Tracks.LEAD] = leadDel; p.rev[Tracks.PAD] = padRev }
        when (p.style) {
            Style.HOUSE -> { sounds(0, 0, 0, 0); fx(0.2f, 0.35f, 0.25f) }
            Style.TECH_HOUSE -> {
                sounds(0, 5, 1, 1); fx(0.15f, 0.3f, 0.25f)
                p.vol[Tracks.PAD] = 0.5f; p.vol[Tracks.PERC] = 0.85f; p.eq[Tracks.HAT][6] = 0.2f
            }
            Style.DEEP_HOUSE -> {
                sounds(0, 0, 4, 0); fx(0.3f, 0.25f, 0.35f)
                p.tone[0] = -0.4f; p.vol[Tracks.HAT] = 0.7f; p.eq[Tracks.CLAP][6] = -0.2f
            }
            Style.PROGRESSIVE -> { sounds(0, 0, 0, 3); fx(0.35f, 0.45f, 0.4f); p.vol[Tracks.PAD] = 0.75f }
            Style.MELODIC_HOUSE -> { sounds(0, 0, 0, 0); fx(0.4f, 0.45f, 0.4f); p.tone[0] = -0.2f; p.vol[Tracks.HAT] = 0.7f }
            Style.TECHNO -> { sounds(3, 1, 1, 1); fx(0.15f, 0.4f, 0.3f); p.vol[Tracks.PAD] = 0.6f }
            Style.MELODIC_TECHNO -> { sounds(1, 4, 0, 3); fx(0.4f, 0.45f, 0.45f); p.vol[Tracks.PAD] = 0.7f; p.tone[1] = -0.2f }
            Style.TRANCE -> { sounds(0, 0, 3, 3); fx(0.35f, 0.4f, 0.4f); p.vol[Tracks.LEAD] = 0.7f }
            Style.AMBIENT -> {
                sounds(2, 2, 2, 2); fx(0.6f, 0.5f, 0.6f)
                p.rev[Tracks.PERC] = 0.5f; p.del[Tracks.PERC] = 0.4f; p.rev[Tracks.BASS] = 0.1f
            }
        }
    }

    /** Nur eine Spur eines Patterns neu würfeln (Vorschlag der App). */
    fun regenTrack(p: Project, pat: Pat, track: Int, rnd: Random) {
        when (track) {
            Tracks.KICK -> kick(p, pat, rnd)
            Tracks.CLAP -> clap(p, pat, rnd)
            Tracks.HAT -> hat(p, pat, rnd)
            Tracks.OPEN_HAT -> openHat(p, pat, rnd)
            Tracks.PERC -> perc(p, pat, rnd)
            Tracks.BASS -> bass(p, pat, rnd)
            Tracks.LEAD -> lead(p, pat, rnd)
            Tracks.PAD -> chords(p, pat, rnd)
        }
    }

    /** Kleine Veränderung für den Auto-Modus: eine Nebenspur wird neu erfunden. */
    fun evolve(p: Project, pat: Pat, rnd: Random) {
        val t = pick(
            rnd,
            intArrayOf(Tracks.LEAD, Tracks.PERC, Tracks.HAT, Tracks.BASS, Tracks.OPEN_HAT, Tracks.PAD),
            intArrayOf(32, 22, 16, 14, 8, 8)
        )
        regenTrack(p, pat, t, rnd)
    }

    // ---------------------------------------------------------------- Drums

    private fun kick(p: Project, pat: Pat, rnd: Random) {
        val d = pat.drums[Tracks.KICK]; d.fill(0)
        when (p.style) {
            Style.AMBIENT -> {
                if (rnd.nextFloat() < 0.4f) {
                    d[0] = 1
                    if (rnd.nextBoolean()) d[10] = 1
                }
            }
            Style.TECHNO -> {
                for (i in 0 until 16 step 4) d[i] = 2
                if (rnd.nextFloat() < 0.3f) d[intArrayOf(10, 14, 15, 7)[rnd.nextInt(4)]] = 1
            }
            Style.HOUSE, Style.TECH_HOUSE, Style.DEEP_HOUSE -> {
                for (i in 0 until 16 step 4) d[i] = 2
                if (rnd.nextFloat() < 0.2f) d[15] = 1
            }
            Style.PROGRESSIVE, Style.MELODIC_HOUSE, Style.MELODIC_TECHNO, Style.TRANCE -> for (i in 0 until 16 step 4) d[i] = 2
        }
    }

    private fun clap(p: Project, pat: Pat, rnd: Random) {
        val d = pat.drums[Tracks.CLAP]; d.fill(0)
        when (p.style) {
            Style.AMBIENT -> {}
            Style.TECHNO, Style.MELODIC_TECHNO -> {
                val r = rnd.nextFloat()
                if (r < 0.6f) { d[4] = 2; d[12] = 2 } else if (r < 0.8f) d[12] = 2
            }
            Style.TECH_HOUSE -> {
                d[4] = 2; d[12] = 2
                if (rnd.nextFloat() < 0.45f) d[intArrayOf(7, 11, 15, 14)[rnd.nextInt(4)]] = 1
            }
            Style.HOUSE, Style.DEEP_HOUSE -> {
                d[4] = 2; d[12] = 2
                if (rnd.nextFloat() < 0.2f) d[if (rnd.nextBoolean()) 15 else 11] = 1
            }
            Style.PROGRESSIVE, Style.MELODIC_HOUSE, Style.TRANCE -> { d[4] = 2; d[12] = 2 }
        }
    }

    private fun hat(p: Project, pat: Pat, rnd: Random) {
        val d = pat.drums[Tracks.HAT]; d.fill(0)
        when (p.style) {
            Style.AMBIENT -> {
                if (rnd.nextBoolean()) euclid(d, if (rnd.nextBoolean()) 3 else 5, rnd.nextInt(16), 1, 1, rnd)
            }
            Style.TECHNO, Style.MELODIC_TECHNO, Style.PROGRESSIVE, Style.MELODIC_HOUSE, Style.TRANCE -> {
                // durchlaufende Sechzehntel mit betontem Offbeat
                val full = p.style != Style.TECHNO || rnd.nextFloat() < 0.75f
                if (full) {
                    for (i in 0 until 16) d[i] = if (i % 4 == 2) 2 else if (rnd.nextFloat() < 0.9f) 1 else 0
                } else {
                    for (i in 2 until 16 step 4) d[i] = 2
                }
            }
            Style.HOUSE, Style.TECH_HOUSE, Style.DEEP_HOUSE -> {
                val density = when (p.style) {
                    Style.TECH_HOUSE -> 0.7f + rnd.nextFloat() * 0.25f     // dicht und treibend
                    Style.DEEP_HOUSE -> 0.15f + rnd.nextFloat() * 0.3f     // luftig
                    else -> 0.25f + rnd.nextFloat() * 0.6f
                }
                for (i in 0 until 16) {
                    if (i % 4 == 2) d[i] = 2 else if (rnd.nextFloat() < density) d[i] = 1
                }
            }
        }
    }

    private fun openHat(p: Project, pat: Pat, rnd: Random) {
        val d = pat.drums[Tracks.OPEN_HAT]; d.fill(0)
        when (p.style) {
            Style.AMBIENT -> if (rnd.nextFloat() < 0.2f) d[8] = 1
            Style.PROGRESSIVE, Style.MELODIC_HOUSE, Style.TRANCE, Style.TECH_HOUSE -> for (i in 2 until 16 step 4) d[i] = 2
            Style.TECHNO, Style.MELODIC_TECHNO -> if (rnd.nextFloat() < 0.8f) for (i in 2 until 16 step 4) d[i] = 2
            Style.HOUSE, Style.DEEP_HOUSE -> {
                if (rnd.nextFloat() < 0.7f) for (i in 2 until 16 step 4) d[i] = 2
                else { d[14] = 2; if (rnd.nextBoolean()) d[6] = 2 }
            }
        }
    }

    private fun perc(p: Project, pat: Pat, rnd: Random) {
        val d = pat.drums[Tracks.PERC]; d.fill(0)
        val hits = when (p.style) {
            Style.TECH_HOUSE -> rnd.nextInt(5, 8)                     // viel Percussion
            Style.HOUSE, Style.DEEP_HOUSE -> rnd.nextInt(3, 6)
            Style.TECHNO, Style.MELODIC_TECHNO -> intArrayOf(3, 5, 7)[rnd.nextInt(3)]
            Style.PROGRESSIVE, Style.MELODIC_HOUSE, Style.TRANCE -> rnd.nextInt(2, 5)
            Style.AMBIENT -> rnd.nextInt(2, 5)
        }
        euclid(d, hits, rnd.nextInt(1, 16), 1, if (p.style == Style.AMBIENT) 1 else 2, rnd)
    }

    /** Gleichmäßig verteilte Schläge (euklidischer Rhythmus), um "rot" Schritte gedreht. */
    private fun euclid(d: IntArray, hits: Int, rot: Int, lo: Int, hi: Int, rnd: Random) {
        val n = d.size
        for (i in 0 until n) {
            if ((i * hits) % n < hits) d[(i + rot) % n] = if (hi > lo) rnd.nextInt(lo, hi + 1) else lo
        }
    }

    // -------------------------------------------------------------- Melodie

    private fun bass(p: Project, pat: Pat, rnd: Random) {
        val b = pat.bass; b.fill(-1)
        when (p.style) {
            Style.HOUSE, Style.DEEP_HOUSE, Style.MELODIC_HOUSE -> {
                val tpl = HOUSE_BASS[rnd.nextInt(HOUSE_BASS.size)]
                for (s in tpl) b[s] = pick(rnd, intArrayOf(0, 7, 4, 6), intArrayOf(60, 15, 15, 10))
            }
            Style.TECH_HOUSE -> {
                // kurze, synkopierte Töne fast nur auf dem Grundton, mit Oktavsprüngen
                val tpl = TECH_HOUSE_BASS[rnd.nextInt(TECH_HOUSE_BASS.size)]
                for (s in tpl) b[s] = pick(rnd, intArrayOf(0, 7, 6, 4), intArrayOf(68, 22, 5, 5))
            }
            Style.PROGRESSIVE -> {
                // rollender Bass zwischen den Kicks, folgt den Akkorden
                val mode = rnd.nextInt(3)
                for (i in 0 until 16) {
                    val on = when (mode) { 0 -> i % 4 != 0; 1 -> i % 4 >= 2; else -> i % 2 == 0 && i % 4 != 0 || i % 4 == 3 }
                    if (on) b[i] = if (rnd.nextFloat() < 0.1f) 7 else 0
                }
            }
            Style.TRANCE -> {
                // klassischer Offbeat-Bass, wahlweise rollend
                if (rnd.nextFloat() < 0.6f) for (i in 2 until 16 step 4) b[i] = 0
                else for (i in 0 until 16) if (i % 4 != 0) b[i] = 0
            }
            Style.TECHNO, Style.MELODIC_TECHNO -> {
                val mode = rnd.nextInt(3)
                val flat2 = if (p.style == Style.TECHNO) 6 else 0
                for (i in 0 until 16) {
                    val on = when (mode) {
                        0 -> i % 4 != 0
                        1 -> i % 4 >= 2
                        else -> i % 4 != 0 && rnd.nextFloat() < 0.75f
                    }
                    if (on) b[i] = pick(rnd, intArrayOf(0, 7, 1), intArrayOf(84, 10 + (6 - flat2), flat2))
                }
            }
            Style.AMBIENT -> {
                b[0] = 0
                if (rnd.nextBoolean()) b[8] = if (rnd.nextBoolean()) 0 else 4
            }
        }
        rootFirst(b)
    }

    private fun rootFirst(b: IntArray) {
        val first = (0 until 16).firstOrNull { b[it] >= 0 } ?: return
        b[first] = 0
    }

    private fun pentatonic(scale: Int): IntArray =
        if (scale == Scales.MAJOR) intArrayOf(0, 1, 2, 4, 5) else intArrayOf(0, 2, 3, 4, 6)

    private fun lead(p: Project, pat: Pat, rnd: Random) {
        val l = pat.lead; l.fill(-1)
        val pool = leadPool(p)
        when (p.style) {
            Style.HOUSE, Style.DEEP_HOUSE -> {
                // Motiv in der ersten Takthälfte, zweite Hälfte wiederholt es mit Abwandlung
                val count = rnd.nextInt(2, 4)
                var idx = rnd.nextInt(2, 7)
                val used = HashSet<Int>()
                while (used.size < count) used.add(LEAD_SPOTS[rnd.nextInt(LEAD_SPOTS.size)] % 8)
                for (s in used.sorted()) {
                    idx = (idx + rnd.nextInt(-2, 3)).coerceIn(0, pool.size - 1)
                    l[s] = pool[idx]
                }
                for (s in 0 until 8) l[s + 8] = l[s]
                if (rnd.nextFloat() < 0.6f) {
                    val last = (15 downTo 8).firstOrNull { l[it] >= 0 }
                    if (last != null) l[last] = pool[(idx + rnd.nextInt(-2, 3)).coerceIn(0, pool.size - 1)]
                }
            }
            Style.TECH_HOUSE -> {
                // wenige, tiefe Stabs auf synkopierten Zählzeiten, in beiden Takthälften gleich
                val count = rnd.nextInt(1, 4)
                val spots = intArrayOf(3, 6, 7, 2, 5)
                val used = HashSet<Int>()
                while (used.size < count) used.add(spots[rnd.nextInt(spots.size)])
                val note = pool[rnd.nextInt(0, 4)]
                for (s in used) { l[s] = note; l[s + 8] = note }
                if (rnd.nextBoolean()) {
                    val last = (15 downTo 8).firstOrNull { l[it] >= 0 }
                    if (last != null) l[last] = pool[rnd.nextInt(0, 5)]
                }
            }
            Style.PROGRESSIVE, Style.MELODIC_HOUSE, Style.MELODIC_TECHNO, Style.TRANCE -> {
                // melodisches Arpeggio: 8-Schritte-Motiv, zweite Hälfte leicht abgewandelt
                val hits = when (p.style) {
                    Style.TRANCE -> rnd.nextInt(6, 9)        // fast durchgehende Sechzehntel
                    Style.PROGRESSIVE -> rnd.nextInt(4, 7)
                    else -> rnd.nextInt(3, 6)
                }
                val rot = rnd.nextInt(8)
                var idx = rnd.nextInt(1, minOf(6, pool.size))
                var dir = if (rnd.nextBoolean()) 1 else -1
                for (i in 0 until 8) {
                    if ((i * hits) % 8 < hits) {
                        if (rnd.nextFloat() < 0.25f) dir = -dir
                        idx += dir * (if (pool.size <= 6) 1 else rnd.nextInt(1, 3))
                        if (idx < 0) { idx = 1; dir = 1 }
                        if (idx > pool.size - 1) { idx = pool.size - 2; dir = -1 }
                        l[(i + rot) % 8] = pool[idx]
                    }
                }
                for (s in 0 until 8) l[s + 8] = l[s]
                val changes = rnd.nextInt(1, 3)
                repeat(changes) {
                    val s = (15 downTo 8).filter { l[it] >= 0 }.randomOrNull(rnd)
                    if (s != null) l[s] = pool[(pool.indexOf(l[s]) + rnd.nextInt(-2, 3)).coerceIn(0, pool.size - 1)]
                }
            }
            Style.TECHNO -> {
                // Kurze Tonfolge, die sich gegen den 16er-Takt verschiebt
                val len = intArrayOf(3, 5, 6)[rnd.nextInt(3)]
                val seq = IntArray(len) { pool[rnd.nextInt(0, minOf(6, pool.size))] }
                seq[0] = 0
                val hits = rnd.nextInt(7, 12)
                val rot = rnd.nextInt(16)
                var n = 0
                for (i in 0 until 16) {
                    if ((i * hits) % 16 < hits) { l[(i + rot) % 16] = seq[n % len]; n++ }
                }
            }
            Style.AMBIENT -> {
                val count = rnd.nextInt(3, 6)
                var idx = rnd.nextInt(4, 9)
                repeat(count) {
                    idx = (idx + rnd.nextInt(-2, 3)).coerceIn(3, pool.size - 1)
                    l[rnd.nextInt(8) * 2] = pool[idx]
                }
            }
        }
        if (p.style != Style.TECHNO) resolveEnd(l, pool)
    }

    private fun chords(p: Project, pat: Pat, rnd: Random) {
        val src: IntArray = when (p.style) {
            Style.TECHNO -> when {
                rnd.nextFloat() < 0.55f -> intArrayOf(0, 0, 0, 0)
                p.scale == Scales.PHRYGIAN -> intArrayOf(0, 0, 1, 0)
                rnd.nextBoolean() -> intArrayOf(0, 0, 5, 5)
                else -> intArrayOf(0, 0, 0, 6)
            }
            Style.TECH_HOUSE -> STATIC[rnd.nextInt(STATIC.size)]
            Style.MELODIC_TECHNO -> SLOW_MINOR[rnd.nextInt(SLOW_MINOR.size)]
            Style.HOUSE, Style.DEEP_HOUSE, Style.PROGRESSIVE, Style.MELODIC_HOUSE, Style.TRANCE, Style.AMBIENT -> {
                val list = if (p.scale == Scales.MAJOR) PROG_MAJOR else PROG_MINOR
                list[rnd.nextInt(list.size)]
            }
        }
        src.copyInto(pat.chords)
    }

    private fun pick(rnd: Random, values: IntArray, weights: IntArray): Int {
        var r = rnd.nextInt(weights.sum())
        for (i in values.indices) {
            r -= weights[i]
            if (r < 0) return values[i]
        }
        return values[0]
    }
}
