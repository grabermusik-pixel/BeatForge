package app.beatforge.sound

/** Gemessener Lautheits-Abgleich: alle Werksklänge sind bei gleicher Spielweise etwa gleich laut. */
internal object LibraryTrims {
    private val T: Map<String, Double> = arrayOf(
        "House-Bass|1.228", "Techno-Rumble|1.147", "Sub|2.054", "Acid|1.204", "Reese|1.266",
        "Pluck-Bass|1.310", "E-Bass (gezupft)|1.291", "FM-Bass|1.166", "808-Sub|1.907", "Moog-Bass|1.303",
        "Rechteck-Bass|1.167", "Breiter Sägezahn|1.292", "Kontrabass|1.630", "Rumble (Kick-Bass)|1.260", "Hard-Bass|1.135",
        "Donk|1.412", "FM-Growl|1.365", "Zap-Bass|1.315", "Acid verzerrt|1.232", "Dub-Sub|1.710",
        "Wobble-Bass|1.952", "Neuro-Bass|1.859", "Oktav-Bass|1.347", "Gleit-Bass|1.337", "Stakkato-Bass|1.388",
        "Warmer Analog-Bass|1.338", "Supersaw|0.917", "Sinus-Lead|0.810", "Hoover|0.793", "Chiptune|0.702",
        "Weicher Sägezahn|0.874", "Verzerrtes Lead|0.810", "Sirene|1.408", "Sync-Lead|0.940", "Vibrato-Lead|0.910",
        "PWM-Lead|1.288", "Quint-Lead|1.061", "Wah-Lead|0.626", "Stutter-Lead|0.685", "Acid-Lead|1.025",
        "Pluck|1.084", "Techno-Stab|1.142", "Trance-Pluck|1.190", "Rave-Stab|0.847", "Detroit-Stab|1.027",
        "Blip|1.159", "FM-Pluck|1.125", "Dunkles Arp|1.101", "Glas-Pluck|1.210", "Akkord-Stab kurz|1.731",
        "Dub-Techno-Akkord|1.509", "Rave-Akkord|1.864", "Klavier|2.494", "E-Piano|1.074", "Orgel|0.777",
        "Cembalo|0.997", "E-Orgel mit Leslie|1.758", "Gitarre|1.043", "Nylon-Gitarre|1.057", "Harfe|1.071",
        "Banjo|1.027", "Harfen-Akkord|1.454", "Streicher|0.840", "Strings|2.057", "Sanfte Streicher|2.121",
        "Detroit-Strings|2.063", "Bläser|0.626", "Bläsersatz|1.945", "Flöte|0.647", "Pfeifen|0.656",
        "Warm|1.892", "Dunkel|2.122", "Weit|2.134", "Glas|1.866", "Supersaw-Fläche|2.062",
        "Chor (Aah)|2.004", "Hohlfläche|2.116", "Schimmer|2.055", "Sinus-Drone|2.129", "Dunkle Drone|2.818",
        "Rauschfläche|2.818", "Metallfläche|1.881", "Wandernde Fläche|2.818", "Analog-Chor-Fläche|2.272", "Trance-Gate|1.213",
        "Atem-Fläche|2.605", "Filter-Schwung|1.749", "Quint-Fläche|2.334", "Glocke|1.578", "Marimba|1.236",
        "Kalimba|1.245", "Vibraphon|1.433", "Röhrenglocke|1.648", "Weltraum-Glocke|1.309", "Metall (FM)|1.169",
        "Laser|1.220", "Rausch-Hit|1.070",
    ).associate { val i = it.lastIndexOf('|'); it.substring(0, i) to it.substring(i + 1).toDouble() }

    fun of(name: String): Double = T[name] ?: 1.0
}
