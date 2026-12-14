package app.beatforge.engine

/**
 * Musikstil: bestimmt Generator-Regeln, Klangauswahl und Grundcharakter.
 * duck = Stärke des Sidechain-Pumpens, room = Hallgröße, powerChords = Pad ohne Terz.
 */
enum class Style(val label: String, val duck: Double, val room: Double, val powerChords: Boolean) {
    HOUSE("House", 0.70, 0.84, false),
    TECH_HOUSE("Tech House", 0.60, 0.82, true),
    DEEP_HOUSE("Deep House", 0.60, 0.86, false),
    PROGRESSIVE("Progressive House", 0.75, 0.89, false),
    MELODIC_HOUSE("Melodic House", 0.65, 0.88, false),
    TECHNO("Techno", 0.50, 0.84, true),
    MELODIC_TECHNO("Melodic Techno", 0.60, 0.89, false),
    TRANCE("Trance", 0.80, 0.90, false),
    AMBIENT("Ambient", 0.0, 0.92, false)
}

object Tracks {
    const val KICK = 0
    const val CLAP = 1
    const val HAT = 2
    const val OPEN_HAT = 3
    const val PERC = 4
    const val BASS = 5
    const val LEAD = 6
    const val PAD = 7
    const val VOCAL = 8
    const val COUNT = 9
    const val DRUMS = 5
    const val ALL = 511
    val NAMES = arrayOf("Kick", "Clap", "Hi-Hat", "Open Hat", "Perc", "Bass", "Lead", "Pad", "Gesang")
    val SHORT = arrayOf("Kick", "Clap", "HH", "OH", "Perc", "Bass", "Lead", "Pad", "Vox")
}

object Scales {
    val NAMES = arrayOf("Moll", "Dorisch", "Phrygisch", "Dur")
    val STEPS = arrayOf(
        intArrayOf(0, 2, 3, 5, 7, 8, 10),
        intArrayOf(0, 2, 3, 5, 7, 9, 10),
        intArrayOf(0, 1, 3, 5, 7, 8, 10),
        intArrayOf(0, 2, 4, 5, 7, 9, 11)
    )
    const val MINOR = 0
    const val DORIAN = 1
    const val PHRYGIAN = 2
    const val MAJOR = 3
    val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "H")
    val ROMAN = arrayOf("I", "II", "III", "IV", "V", "VI", "VII")

    /** Skalenstufe (auch negativ) -> Halbtöne über dem Grundton. */
    fun semis(scale: Int, degree: Int): Int {
        val s = STEPS[scale.coerceIn(0, STEPS.size - 1)]
        return s[Math.floorMod(degree, 7)] + 12 * Math.floorDiv(degree, 7)
    }

    fun noteName(root: Int, scale: Int, degree: Int): String =
        NOTE_NAMES[Math.floorMod(root + semis(scale, degree), 12)]

    /** Notenname mit Oktave, z. B. "A3". */
    fun midiName(midi: Int): String = NOTE_NAMES[Math.floorMod(midi, 12)] + (midi / 12 - 1)

    fun inScale(root: Int, scale: Int, midi: Int): Boolean =
        STEPS[scale.coerceIn(0, STEPS.size - 1)].contains(Math.floorMod(midi - root, 12))

    /** Akkordname der Stufe, z. B. "Am", "F", "Hdim". */
    fun chordName(root: Int, scale: Int, degree: Int): String {
        val base = semis(scale, degree)
        val third = semis(scale, degree + 2) - base
        val fifth = semis(scale, degree + 4) - base
        val q = when {
            fifth == 6 -> "dim"
            third == 3 -> "m"
            else -> ""
        }
        return noteName(root, scale, degree) + q
    }

    /** Tiefster Ton (MIDI) von Bass, Lead und Pad für einen Grundton. */
    fun bassBase(root: Int) = if (root <= 6) 36 + root else 24 + root
    fun leadBase(root: Int) = if (root <= 6) 60 + root else 48 + root
    fun padBase(root: Int) = if (root <= 6) 48 + root else 36 + root

    /** Nächste Skalenstufe 0..13 zu einem Abstand in Halbtönen (für die Keyboard-Aufnahme). */
    fun nearestDegree(scale: Int, rel: Int): Int {
        var best = 0
        var bestDist = Int.MAX_VALUE
        for (d in 0 until Pat.DEGREES) {
            val dist = Math.abs(semis(scale, d) - rel)
            if (dist < bestDist) { bestDist = dist; best = d }
        }
        return best
    }
}

/** Ein Pattern: 16 Schritte pro Takt, 4 Akkorde (einer pro Takt). */
class Pat {
    /** Drums: 0 = aus, 1 = normal, 2 = Akzent. */
    val drums = Array(Tracks.DRUMS) { IntArray(STEPS) }
    /** -1 = Pause, sonst Skalenstufe 0..13. Der Bass folgt zusätzlich dem Akkord des Takts. */
    val bass = IntArray(STEPS) { -1 }
    val lead = IntArray(STEPS) { -1 }
    /** Akkordstufe 0..6 je Takt, -1 = kein Akkord (Pad schweigt). */
    val chords = IntArray(BARS)
    /** Automation je Spur: 16 Punkte über die 4 Takte, 0..1 (1 = unverändert). */
    val autoVol = Array(Tracks.COUNT) { FloatArray(AUTO_POINTS) { 1f } }
    val autoFilt = Array(Tracks.COUNT) { FloatArray(AUTO_POINTS) { 1f } }
    /** Zusätzlicher Echo- und Hall-Anteil je Spur: 0..1 (0 = nur der Mixer-Wert). */
    val autoDel = Array(Tracks.COUNT) { FloatArray(AUTO_POINTS) }
    val autoRev = Array(Tracks.COUNT) { FloatArray(AUTO_POINTS) }

    fun copyFrom(o: Pat) {
        for (t in drums.indices) o.drums[t].copyInto(drums[t])
        o.bass.copyInto(bass); o.lead.copyInto(lead); o.chords.copyInto(chords)
        for (t in autoVol.indices) {
            o.autoVol[t].copyInto(autoVol[t]); o.autoFilt[t].copyInto(autoFilt[t])
            o.autoDel[t].copyInto(autoDel[t]); o.autoRev[t].copyInto(autoRev[t])
        }
    }

    /** Alles leeren: keine Schläge, keine Noten, keine Automation. */
    fun clear() {
        for (d in drums) d.fill(0)
        bass.fill(-1); lead.fill(-1); chords.fill(-1)
        for (t in autoVol.indices) { autoVol[t].fill(1f); autoFilt[t].fill(1f); autoDel[t].fill(0f); autoRev[t].fill(0f) }
    }

    /** Hat diese Spur in diesem Baustein Inhalt? */
    fun hasContent(track: Int): Boolean = when (track) {
        in 0 until Tracks.DRUMS -> drums[track].any { it > 0 }
        Tracks.BASS -> bass.any { it >= 0 }
        Tracks.LEAD -> lead.any { it >= 0 }
        Tracks.PAD -> chords.any { it >= 0 }
        else -> false
    }

    fun hasAuto(track: Int): Boolean = autoVol[track].any { it < 0.999f } || autoFilt[track].any { it < 0.999f } ||
        autoDel[track].any { it > 0.001f } || autoRev[track].any { it > 0.001f }

    companion object {
        const val STEPS = 16
        const val BARS = 4
        const val DEGREES = 14
        const val AUTO_POINTS = 16
    }
}

/** Ein Abschnitt im Song (Phrase): Länge in Takten, Pattern und aktive Spuren. */
class Section(
    @Volatile var type: Int,
    @Volatile var bars: Int,
    pat: Int,
    mask: Int,
    @Volatile var fill: Boolean = false,
    /** Filterfahrt über den Abschnitt: 0 = aus, 1 = öffnet, 2 = schließt. */
    @Volatile var sweep: Int = 0,
    /** Art des Übergangs-Effekts (nur wenn fill an ist), siehe FX. */
    @Volatile var fx: Int = 0,
    /** One-Shot, der am Anfang des Abschnitts einmal erklingt (0 = keiner), siehe OneShots.NAMES. */
    @Volatile var shot: Int = 0
) {
    /**
     * Platzierte Bausteine wie in einer Clip-Ansicht: je Spur der Baustein (0 = A, 1 = B …)
     * oder -1, wenn die Spur in diesem Abschnitt pausiert. Beim Gesang zählt nur an/aus.
     */
    val tp = IntArray(Tracks.COUNT) { if (mask shr it and 1 == 1) pat else -1 }

    /** Aktive Spuren als Bitmaske. */
    val mask: Int get() { var m = 0; for (t in tp.indices) if (tp[t] >= 0) m = m or (1 shl t); return m }

    /** Der am häufigsten benutzte Baustein (für Anzeige und Tipps). */
    val pat: Int get() {
        var best = 0
        var bestCount = -1
        for (i in 0 until Project.PATTERNS) { val c = tp.count { it == i }; if (c > bestCount) { bestCount = c; best = i } }
        return best
    }

    fun uses(pattern: Int): Boolean = tp.any { it == pattern }

    /** Alle Spuren der Maske auf einen Baustein setzen, die übrigen pausieren. */
    fun setAll(pattern: Int, mask: Int) { for (t in tp.indices) tp[t] = if (mask shr t and 1 == 1) pattern else -1 }

    fun copy() = Section(type, bars, 0, 0, fill, sweep, fx, shot).also { tp.copyInto(it.tp) }

    companion object {
        val TYPES = arrayOf("Intro", "Aufbau", "Drop", "Break", "Outro", "Vers", "Refrain")
        const val INTRO = 0
        const val BUILD = 1
        const val DROP = 2
        const val BREAK = 3
        const val OUTRO = 4
        const val VERSE = 5
        const val CHORUS = 6
        val LENGTHS = intArrayOf(4, 8, 16, 32)
        val SWEEPS = arrayOf("Aus", "Filter öffnet", "Filter schließt")
        val FX = arrayOf("Riser + Wirbel", "Rausch-Riser", "Trommelwirbel", "Ton-Riser", "Stille vor dem Einsatz")
    }
}

/**
 * Das ganze Projekt. Wird von UI und Audio-Thread gemeinsam benutzt
 * (nur einfache Werte, daher ohne Sperren).
 */
class Project {
    @Volatile var style: Style = Style.HOUSE
    @Volatile var bpm: Int = 124
    @Volatile var swing: Float = 0f          // 0 .. 0.35
    @Volatile var root: Int = 9              // 0 = C ... 11 = H
    @Volatile var scale: Int = Scales.MINOR
    @Volatile var editPat: Int = 0
    @Volatile var metronome: Boolean = false
    /** Song: über so viele Takte blenden Spuren zwischen zwei Abschnitten ineinander (0 = harter Schnitt). */
    @Volatile var blendBars: Int = 2

    val pats = Array(PATTERNS) { Pat() }
    /** Selbst gebaute Instrumente. Eine Spur benutzt eines, wenn ihr Klang-Index USER_BASE + Position ist. */
    @Volatile var userInst: List<Patch> = emptyList()

    private fun slot(track: Int) = track - Tracks.BASS + 1

    private fun builtin(track: Int): List<String> = when (track) {
        Tracks.BASS -> SoundNames.BASS
        Tracks.PAD -> SoundNames.PAD
        else -> SoundNames.LEAD
    }

    /** Klang der Spur für die Engine (Werksklang oder eigenes Instrument). */
    internal fun presetFor(track: Int): Preset {
        val i = sound[slot(track)]
        if (i >= USER_BASE) {
            val u = userInst.getOrNull(i - USER_BASE)
            if (u != null) return u.preset
        }
        return when (track) { Tracks.BASS -> Presets.bass(i); Tracks.PAD -> Presets.pad(i); else -> Presets.lead(i) }
    }

    /** Auswahlliste für Bass, Lead oder Pad: Werksklänge, danach eigene Instrumente (mit ★). */
    fun soundNames(track: Int): List<String> = builtin(track) + userInst.map { "★ " + it.name }

    fun soundPos(track: Int): Int {
        val i = sound[slot(track)]
        val n = builtin(track).size
        return if (i >= USER_BASE && i - USER_BASE < userInst.size) n + (i - USER_BASE) else i.coerceIn(0, n - 1)
    }

    /** Klang aus der Auswahlliste setzen; bei eigenen Instrumenten kommen deren Effekte mit. */
    fun setSoundPos(track: Int, pos: Int) {
        val n = builtin(track).size
        if (pos < n) sound[slot(track)] = pos else useInstrument(track, pos - n)
    }

    fun useInstrument(track: Int, index: Int) {
        val u = userInst.getOrNull(index) ?: return
        sound[slot(track)] = USER_BASE + index
        applyInstrumentFx(track, u)
    }

    fun applyInstrumentFx(track: Int, u: Patch) {
        rev[track] = u.v[Patch.FX_REV]; del[track] = u.v[Patch.FX_DEL]; dist[track] = u.v[Patch.FX_DIST]
        for (b in 0 until EQ_BANDS) eq[track][b] = u.v[Patch.FX_EQ + b]
        tone[track - Tracks.BASS] = 0f
    }

    fun usesInstrument(track: Int, index: Int): Boolean = sound[slot(track)] == USER_BASE + index

    /** Instrument entfernen; Spuren, die es benutzen, fallen auf den ersten Werksklang zurück. */
    fun removeInstrument(index: Int) {
        if (index !in userInst.indices) return
        for (t in Tracks.BASS..Tracks.PAD) {
            val s = sound[slot(t)]
            if (s == USER_BASE + index) sound[slot(t)] = 0
            else if (s > USER_BASE + index) sound[slot(t)] = s - 1
        }
        userInst = userInst.filterIndexed { i, _ -> i != index }
    }
    @Volatile var sections: List<Section> = emptyList()

    val vol = FloatArray(Tracks.COUNT) { 0.8f }
    val pan = FloatArray(Tracks.COUNT)                 // -1 .. 1
    val mute = BooleanArray(Tracks.COUNT)
    val solo = BooleanArray(Tracks.COUNT)
    val rev = FloatArray(Tracks.COUNT)                 // Hall-Anteil 0 .. 1
    val del = FloatArray(Tracks.COUNT)                 // Delay-Anteil 0 .. 1
    /** Filter-Helligkeit für Bass, Lead, Pad: -1 .. 1. */
    val tone = FloatArray(3)
    /** Sidechain je Spur 0 .. 1: wie stark die Kick die Spur wegdrückt ("Pumpen"). */
    val side = FloatArray(Tracks.COUNT)
    @Volatile var sidechainOn: Boolean = true
    /** Plugins je Spur, Stärke 0 .. 1 (0 = aus); Reihenfolge siehe PLUGINS. */
    val plug = Array(Tracks.COUNT) { FloatArray(PLUGINS.size) }
    /** Song: alle 8 Takte ein kleiner Trommel-Übergang, damit lange Abschnitte lebendig bleiben. */
    @Volatile var phraseFills: Boolean = false
    /** Melodie wandert mit den Akkorden mit (wie der Bass) – ergibt eine Tonfolge über 4 Takte. */
    @Volatile var leadFollow: Boolean = false
    /** Lebendigkeit 0 .. 1: Betonungen und kleine Schwankungen bei Drums, Bass und Melodie. */
    @Volatile var human: Float = 0.6f
    /** Verzerrung je Spur 0 .. 1. */
    val dist = FloatArray(Tracks.COUNT)
    /** Klangauswahl: Drum-Kit, Bass, Lead, Pad, Percussion-Instrument. */
    val sound = IntArray(5)
    /** 8-Band-EQ je Spur: -1 .. 1 pro Band (entspricht ±12 dB), Frequenzen siehe EQ_FREQS. */
    val eq = Array(Tracks.COUNT) { FloatArray(EQ_BANDS) }
    /** Master-Kompressor 0 .. 1. */
    @Volatile var masterComp: Float = 0.3f
    @Volatile var masterVol: Float = 0.8f
    /** DJ-Filter: < 0 Tiefpass, > 0 Hochpass, 0 = aus. */
    @Volatile var masterFilter: Float = 0f

    // Stimm-Modulator
    @Volatile var vocPitch: Int = 0          // Halbtöne -12 .. 12
    @Volatile var vocHarmony: Int = 0        // zweite Stimme in Halbtönen, 0 = aus
    @Volatile var vocRobot: Float = 0f       // 0 .. 1
    @Volatile var vocPhone: Boolean = false
    @Volatile var vocLatencyMs: Int = 100    // Latenz-Ausgleich

    fun totalBars(): Int = sections.sumOf { it.bars }
    fun songSeconds(): Int = (totalBars() * 240.0 / bpm).toInt()

    fun copyFrom(o: Project) {
        style = o.style; bpm = o.bpm; swing = o.swing; root = o.root; scale = o.scale
        editPat = o.editPat; metronome = o.metronome; blendBars = o.blendBars
        for (i in pats.indices) pats[i].copyFrom(o.pats[i])
        userInst = o.userInst.map { it.copy() }
        sections = o.sections.map { it.copy() }
        o.vol.copyInto(vol); o.pan.copyInto(pan); o.mute.copyInto(mute); o.solo.copyInto(solo)
        o.rev.copyInto(rev); o.del.copyInto(del); o.tone.copyInto(tone)
        o.sound.copyInto(sound); o.dist.copyInto(dist); for (t in plug.indices) o.plug[t].copyInto(plug[t]); phraseFills = o.phraseFills; leadFollow = o.leadFollow; human = o.human; o.side.copyInto(side); sidechainOn = o.sidechainOn; for (t in eq.indices) o.eq[t].copyInto(eq[t]); masterComp = o.masterComp
        masterVol = o.masterVol; masterFilter = o.masterFilter
        vocPitch = o.vocPitch; vocHarmony = o.vocHarmony; vocRobot = o.vocRobot
        vocPhone = o.vocPhone; vocLatencyMs = o.vocLatencyMs
    }

    fun serialize(): String = buildString {
        append("v=2;style=").append(style.name)
        append(";bpm=").append(bpm).append(";swing=").append(swing)
        append(";root=").append(root).append(";scale=").append(scale)
        append(";blend=").append(blendBars)
        append(";edit=").append(editPat).append(";metro=").append(if (metronome) 1 else 0)
        for (i in pats.indices) {
            val p = pats[i]
            for (t in p.drums.indices) append(";p").append(i).append('d').append(t).append('=').append(p.drums[t].joinToString(","))
            append(";p").append(i).append("bass=").append(p.bass.joinToString(","))
            append(";p").append(i).append("lead=").append(p.lead.joinToString(","))
            append(";p").append(i).append("chords=").append(p.chords.joinToString(","))
            for (t in 0 until Tracks.COUNT) {
                if (p.autoVol[t].any { it < 0.999f }) append(";p").append(i).append("av").append(t).append('=').append(p.autoVol[t].joinToString(","))
                if (p.autoFilt[t].any { it < 0.999f }) append(";p").append(i).append("af").append(t).append('=').append(p.autoFilt[t].joinToString(","))
                if (p.autoDel[t].any { it > 0.001f }) append(";p").append(i).append("ae").append(t).append('=').append(p.autoDel[t].joinToString(","))
                if (p.autoRev[t].any { it > 0.001f }) append(";p").append(i).append("ar").append(t).append('=').append(p.autoRev[t].joinToString(","))
            }
        }
        if (userInst.isNotEmpty()) append(";inst=").append(Patch.encode(userInst))
        append(";song=").append(sections.joinToString(",") { "${it.type}:${it.bars}:${it.pat}:${it.mask}:${if (it.fill) 1 else 0}:${it.sweep}:${it.fx}:${it.tp.joinToString("") { v -> if (v < 0) "-" else PAT_NAMES[v.coerceIn(0, PATTERNS - 1)] }}:${it.shot}" })
        append(";vol=").append(vol.joinToString(","))
        append(";pan=").append(pan.joinToString(","))
        append(";rev=").append(rev.joinToString(","))
        append(";del=").append(del.joinToString(","))
        append(";tone=").append(tone.joinToString(","))
        append(";side=").append(side.joinToString(",")).append(";sideon=").append(if (sidechainOn) 1 else 0)
        for (t in plug.indices) if (plug[t].any { it != 0f }) append(";plug").append(t).append('=').append(plug[t].joinToString(","))
        append(";pfill=").append(if (phraseFills) 1 else 0)
        append(";lfol=").append(if (leadFollow) 1 else 0).append(";hum=").append(human)
        append(";dist=").append(dist.joinToString(","))
        append(";sound=").append(sound.joinToString(","))
        for (t in eq.indices) if (eq[t].any { it != 0f }) append(";eq").append(t).append('=').append(eq[t].joinToString(","))
        append(";mcomp=").append(masterComp)
        append(";mute=").append(mute.joinToString(",") { if (it) "1" else "0" })
        append(";solo=").append(solo.joinToString(",") { if (it) "1" else "0" })
        append(";mvol=").append(masterVol).append(";mfilt=").append(masterFilter)
        append(";vpitch=").append(vocPitch).append(";vharm=").append(vocHarmony)
        append(";vrobot=").append(vocRobot).append(";vphone=").append(if (vocPhone) 1 else 0)
        append(";vlat=").append(vocLatencyMs)
    }

    companion object {
        const val PATTERNS = 8
        val PLUGINS = arrayOf("Low-Cut", "Kompressor", "Chorus", "Phaser", "Bitcrusher", "Gate", "Stereo-Breite", "Tremolo")
        val PLUGIN_HINTS = arrayOf(
            "schneidet tiefe Frequenzen weg – macht Platz für Kick und Bass",
            "gleicht laute und leise Stellen an, die Spur wirkt dichter",
            "verdoppelt und verstimmt leicht – breiter, schwebender Klang",
            "wandernde Kerben im Klang – typisch für Flächen und Hi-Hats",
            "rauer Digital-Klang durch weniger Auflösung",
            "zerhackt die Spur im Sechzehntel-Takt",
            "verteilt die Spur weiter im Stereobild",
            "lässt die Lautstärke gleichmäßig schwanken"
        )
        const val USER_BASE = 100
        const val EQ_BANDS = 8
        val EQ_FREQS = doubleArrayOf(60.0, 150.0, 400.0, 1000.0, 2400.0, 5000.0, 9000.0, 14000.0)
        val EQ_LABELS = arrayOf("60", "150", "400", "1k", "2,4k", "5k", "9k", "14k")
        val PAT_NAMES = arrayOf("A", "B", "C", "D", "E", "F", "G", "H")

        fun parse(text: String?): Project? {
            if (text.isNullOrBlank()) return null
            return try {
                val m = HashMap<String, String>()
                for (part in text.split(';')) {
                    val i = part.indexOf('=')
                    if (i > 0) m[part.substring(0, i)] = part.substring(i + 1)
                }
                if (m["v"] != "2") return null
                val p = Project()
                p.style = Style.valueOf(m.getValue("style"))
                p.bpm = m.getValue("bpm").toInt().coerceIn(60, 160)
                p.swing = m.getValue("swing").toFloat().coerceIn(0f, 0.35f)
                p.root = m.getValue("root").toInt().coerceIn(0, 11)
                p.scale = m.getValue("scale").toInt().coerceIn(0, Scales.STEPS.size - 1)
                p.editPat = m.getValue("edit").toInt().coerceIn(0, PATTERNS - 1)
                p.metronome = m.getValue("metro") == "1"
                p.blendBars = (m["blend"]?.toIntOrNull() ?: 2).coerceIn(0, 8)
                fun ints(key: String, dst: IntArray, lo: Int, hi: Int) {
                    val v = m.getValue(key).split(',')
                    for (i in dst.indices) dst[i] = v[i].toInt().coerceIn(lo, hi)
                }
                fun floats(key: String, dst: FloatArray, lo: Float, hi: Float) {
                    val v = m.getValue(key).split(',')
                    for (i in dst.indices) dst[i] = v[i].toFloat().coerceIn(lo, hi)
                }
                fun bools(key: String, dst: BooleanArray) {
                    val v = m.getValue(key).split(',')
                    for (i in dst.indices) dst[i] = v[i] == "1"
                }
                for (i in p.pats.indices) {
                    val pt = p.pats[i]
                    if (!m.containsKey("p${i}bass")) { pt.clear(); continue }      // ältere Projekte hatten nur A–D
                    for (t in pt.drums.indices) ints("p${i}d$t", pt.drums[t], 0, 2)
                    ints("p${i}bass", pt.bass, -1, Pat.DEGREES - 1)
                    ints("p${i}lead", pt.lead, -1, Pat.DEGREES - 1)
                    ints("p${i}chords", pt.chords, -1, 6)
                    for (t in 0 until Tracks.COUNT) {
                        if (m.containsKey("p${i}av$t")) floats("p${i}av$t", pt.autoVol[t], 0f, 1f)
                        if (m.containsKey("p${i}af$t")) floats("p${i}af$t", pt.autoFilt[t], 0f, 1f)
                        if (m.containsKey("p${i}ae$t")) floats("p${i}ae$t", pt.autoDel[t], 0f, 1f)
                        if (m.containsKey("p${i}ar$t")) floats("p${i}ar$t", pt.autoRev[t], 0f, 1f)
                    }
                }
                val song = m.getValue("song")
                p.sections = if (song.isEmpty()) emptyList() else song.split(',').map {
                    val f = it.split(':')
                    Section(
                        f[0].toInt().coerceIn(0, Section.TYPES.size - 1),
                        f[1].toInt().coerceIn(1, 64),
                        f[2].toInt().coerceIn(0, PATTERNS - 1),
                        f[3].toInt() and Tracks.ALL,
                        f[4] == "1",
                        f[5].toInt().coerceIn(0, 2),
                        (f.getOrNull(6)?.toIntOrNull() ?: 0).coerceIn(0, 4)
                    ).also { sec ->
                        sec.shot = (f.getOrNull(8)?.toIntOrNull() ?: 0).coerceIn(0, OneShots.NAMES.size - 1)
                        val clips = f.getOrNull(7)
                        if (clips != null && clips.length == Tracks.COUNT) {
                            for (t in 0 until Tracks.COUNT) sec.tp[t] = if (clips[t] == '-') -1 else (clips[t] - 'A').coerceIn(0, PATTERNS - 1)
                        }
                    }
                }
                floats("vol", p.vol, 0f, 1f); floats("pan", p.pan, -1f, 1f)
                floats("rev", p.rev, 0f, 1f); floats("del", p.del, 0f, 1f)
                floats("tone", p.tone, -1f, 1f)
                if (m.containsKey("dist")) floats("dist", p.dist, 0f, 1f)
                for (t in p.plug.indices) m["plug$t"]?.split(',')?.forEachIndexed { i, x -> if (i < p.plug[t].size) p.plug[t][i] = (x.toFloatOrNull() ?: 0f).coerceIn(0f, 1f) }
                p.phraseFills = m["pfill"] == "1"
                p.leadFollow = m["lfol"] == "1"
                p.human = (m["hum"]?.toFloatOrNull() ?: 0.6f).coerceIn(0f, 1f)
                if (m.containsKey("side")) { floats("side", p.side, 0f, 1f); p.sidechainOn = m["sideon"] != "0" }
                m.getValue("sound").split(',').forEachIndexed { i, s -> if (i < p.sound.size) p.sound[i] = s.toInt().coerceIn(0, 999) }
                p.userInst = Patch.decode(m["inst"])
                for (t in p.eq.indices) if (m.containsKey("eq$t")) floats("eq$t", p.eq[t], -1f, 1f)
                p.masterComp = m.getValue("mcomp").toFloat().coerceIn(0f, 1f)
                bools("mute", p.mute); bools("solo", p.solo)
                p.masterVol = m.getValue("mvol").toFloat().coerceIn(0f, 1f)
                p.masterFilter = m.getValue("mfilt").toFloat().coerceIn(-1f, 1f)
                p.vocPitch = m.getValue("vpitch").toInt().coerceIn(-12, 12)
                p.vocHarmony = m.getValue("vharm").toInt().coerceIn(-12, 12)
                p.vocRobot = m.getValue("vrobot").toFloat().coerceIn(0f, 1f)
                p.vocPhone = m.getValue("vphone") == "1"
                p.vocLatencyMs = m.getValue("vlat").toInt().coerceIn(0, 400)
                p
            } catch (e: Exception) {
                null
            }
        }
    }
}
