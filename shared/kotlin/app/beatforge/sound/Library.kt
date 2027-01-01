package app.beatforge.sound

/** Werksklänge, sortiert nach Instrumenten-Art. */
object Library {
    val CATS = arrayOf("Bass", "Synth", "Pluck", "Tasten", "Saiten", "Streicher + Bläser", "Flächen", "Glocken", "Effekte")
    class Sound internal constructor(val name: String, val cat: Int, internal val preset: Preset, internal val trim: Double) {
        /** Eigene, frei veränderbare Kopie. */
        fun patch(): Patch = Patch.fromPreset(preset, name).also {
            it.v[Patch.LEVEL] = (it.v[Patch.LEVEL] * trim).toFloat()
            if (cat == 0) { it.v[Patch.MONO] = 1f; it.v[Patch.GLIDE] = if (name.startsWith("Acid") || name == "Gleit-Bass" || name == "Reese") 0.06f else 0f }
            it.rebuild()
        }
    }

    private val byCat = arrayOf(
        "", // Bass: alle aus der Bass-Liste
        "Supersaw,Sinus-Lead,Hoover,Chiptune,Weicher Sägezahn,Verzerrtes Lead,Sirene,Sync-Lead,Vibrato-Lead,PWM-Lead,Quint-Lead,Wah-Lead,Stutter-Lead,Acid-Lead",
        "Pluck,Techno-Stab,Trance-Pluck,Rave-Stab,Detroit-Stab,Blip,FM-Pluck,Dunkles Arp,Glas-Pluck,Akkord-Stab kurz,Dub-Techno-Akkord,Rave-Akkord",
        "Klavier,E-Piano,Orgel,Cembalo,E-Orgel mit Leslie",
        "Gitarre,Nylon-Gitarre,Harfe,Banjo,Harfen-Akkord",
        "Streicher,Strings,Sanfte Streicher,Detroit-Strings,Bläser,Bläsersatz,Flöte,Pfeifen",
        "Warm,Dunkel,Weit,Glas,Supersaw-Fläche,Chor (Aah),Hohlfläche,Schimmer,Sinus-Drone,Dunkle Drone,Rauschfläche,Metallfläche,Wandernde Fläche,Analog-Chor-Fläche,Trance-Gate,Atem-Fläche,Filter-Schwung,Quint-Fläche",
        "Glocke,Marimba,Kalimba,Vibraphon,Röhrenglocke,Weltraum-Glocke,Metall (FM)",
        "Laser,Rausch-Hit"
    )

    val ALL: List<Sound> = buildList {
        for (p in Presets.BASS) add(Sound(p.name, 0, p, LibraryTrims.of(p.name)))
        for (c in 1 until byCat.size) for (n in byCat[c].split(',')) {
            val p = Presets.LEAD.firstOrNull { it.name == n } ?: Presets.PAD.first { it.name == n }
            add(Sound(n, c, p, LibraryTrims.of(n)))
        }
    }
    private val map = ALL.associateBy { it.name }
    fun find(name: String): Sound? = map[name]
    fun patch(name: String): Patch = (map[name] ?: ALL[0]).patch()
    fun inCat(c: Int): List<Sound> = ALL.filter { it.cat == c }
}
