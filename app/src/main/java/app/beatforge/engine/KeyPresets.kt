package app.beatforge.engine

/**
 * Stimmungs-Presets für das Klavier: ein Tipp stellt Klang, Filter, Hall, Echo und
 * Verzerrung der gewählten Spur (Bass, Lead oder Pad) passend ein.
 */
object KeyPresets {
    class KeyPreset(
        val name: String, val bass: String, val lead: String, val pad: String,
        val tone: Float, val rev: Float, val del: Float, val dist: Float = 0f
    )

    val ALL = listOf(
        KeyPreset("Cloudy", "Sub", "E-Piano", "Weit", -0.35f, 0.7f, 0.35f),
        KeyPreset("Dreamy", "Sub", "Glocke", "Schimmer", 0f, 0.65f, 0.5f),
        KeyPreset("Warm Keys", "House-Bass", "E-Piano", "E-Piano", -0.15f, 0.25f, 0.1f),
        KeyPreset("Klavier pur", "Kontrabass", "Klavier", "Klavier", 0f, 0.2f, 0f),
        KeyPreset("Glassy", "FM-Bass", "Kalimba", "Glas", 0.3f, 0.5f, 0.4f),
        KeyPreset("Dark", "Reese", "Dunkles Arp", "Dunkel", -0.5f, 0.4f, 0.3f),
        KeyPreset("Lo-Fi", "E-Bass (gezupft)", "E-Piano", "Warm", -0.6f, 0.2f, 0.15f, 0.25f),
        KeyPreset("Space", "Dub-Sub", "Sinus-Lead", "Metallfläche", 0f, 0.8f, 0.6f),
        KeyPreset("Underwater", "Sub", "Vibraphon", "Hohlfläche", -0.7f, 0.7f, 0.3f),
        KeyPreset("Sunrise", "House-Bass", "Pluck", "Strings", 0.25f, 0.45f, 0.45f),
        KeyPreset("Trance", "House-Bass", "Supersaw", "Supersaw-Fläche", 0.2f, 0.4f, 0.4f),
        KeyPreset("Rave", "Hard-Bass", "Rave-Stab", "Rave-Akkord", 0.2f, 0.2f, 0.25f, 0.15f),
        KeyPreset("Dub", "Dub-Sub", "Detroit-Stab", "Dub-Techno-Akkord", -0.2f, 0.5f, 0.65f),
        KeyPreset("Streicher", "Kontrabass", "Streicher", "Sanfte Streicher", 0f, 0.45f, 0.1f),
        KeyPreset("Orgel", "Rechteck-Bass", "Orgel", "Orgel", 0f, 0.3f, 0f),
        KeyPreset("Gitarre", "E-Bass (gezupft)", "Nylon-Gitarre", "Gitarre", 0f, 0.3f, 0.15f),
        KeyPreset("Acid", "Acid", "Acid-Lead", "Dunkle Drone", 0.1f, 0.15f, 0.35f, 0.2f),
        KeyPreset("Glocken", "Sub", "Röhrenglocke", "Harfen-Akkord", 0f, 0.6f, 0.3f)
    )

    val NAMES: List<String> get() = ALL.map { it.name }

    /** Wendet ein Preset auf die Spur an (Tracks.BASS, LEAD oder PAD). */
    fun apply(p: Project, track: Int, index: Int) {
        val k = ALL[index.coerceIn(0, ALL.size - 1)]
        val t = track.coerceIn(Tracks.BASS, Tracks.PAD)
        val slot = t - Tracks.BASS + 1
        val (names, wanted) = when (t) {
            Tracks.BASS -> SoundNames.BASS to k.bass
            Tracks.PAD -> SoundNames.PAD to k.pad
            else -> SoundNames.LEAD to k.lead
        }
        val i = names.indexOf(wanted)
        if (i >= 0) p.sound[slot] = i
        p.tone[t - Tracks.BASS] = k.tone
        // der Bass bleibt weitgehend trocken, sonst wird der Mix unten herum unklar
        val wet = if (t == Tracks.BASS) 0.2f else 1f
        p.rev[t] = k.rev * wet
        p.del[t] = k.del * wet
        p.dist[t] = k.dist
    }
}
