package app.beatforge.song

/** Tonleitern, Tonnamen und Akkorde. */
object Theory {
    val SCALES = arrayOf("Moll", "Dorisch", "Phrygisch", "Dur", "Harm. Moll")
    val STEPS = arrayOf(
        intArrayOf(0, 2, 3, 5, 7, 8, 10),
        intArrayOf(0, 2, 3, 5, 7, 9, 10),
        intArrayOf(0, 1, 3, 5, 7, 8, 10),
        intArrayOf(0, 2, 4, 5, 7, 9, 11),
        intArrayOf(0, 2, 3, 5, 7, 8, 11)
    )
    const val MINOR = 0
    const val DORIAN = 1
    const val PHRYGIAN = 2
    const val MAJOR = 3
    private val SHARP = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "B", "H")
    private val FLAT = arrayOf("C", "Des", "D", "Es", "E", "F", "Ges", "G", "As", "A", "B", "H")
    /** Ob die aktuelle Tonart mit b geschrieben wird (D-Moll hat ein B, kein Ais). */
    @Volatile var flat = false
    /** Tonnamen in deutscher Schreibweise, passend zur Tonart. */
    val NOTES: Array<String> get() = if (flat) FLAT else SHARP

    fun spell(root: Int, scale: Int) {
        val major = Math.floorMod(root + intArrayOf(3, 10, 8, 0, 3)[scale.coerceIn(0, 4)], 12)
        flat = major == 5 || major == 10 || major == 3 || major == 8 || major == 1
    }

    /** Leiterstufe (auch negativ) -> Halbtöne über dem Grundton. */
    fun semis(scale: Int, degree: Int): Int {
        val s = STEPS[scale.coerceIn(0, STEPS.size - 1)]
        return s[Math.floorMod(degree, 7)] + 12 * Math.floorDiv(degree, 7)
    }

    fun name(midi: Int): String = NOTES[Math.floorMod(midi, 12)] + (midi / 12 - 1)
    fun inScale(root: Int, scale: Int, midi: Int): Boolean = Math.floorMod(midi - root, 12) in STEPS[scale.coerceIn(0, STEPS.size - 1)]
    fun isBlack(midi: Int): Boolean = Math.floorMod(midi, 12) in BLACK
    private val BLACK = intArrayOf(1, 3, 6, 8, 10)

    /** Nächster Leiterton zu einer beliebigen Taste. */
    fun snap(root: Int, scale: Int, midi: Int): Int {
        for (d in 0..6) {
            if (inScale(root, scale, midi - d)) return midi - d
            if (inScale(root, scale, midi + d)) return midi + d
        }
        return midi
    }

    /** Leiterstufe einer Note bezogen auf den Grundton (gerundet auf die nächste Stufe darunter). */
    fun degree(root: Int, scale: Int, midi: Int): Int {
        val rel = midi - root
        val oct = Math.floorDiv(rel, 12); val st = Math.floorMod(rel, 12)
        val s = STEPS[scale.coerceIn(0, STEPS.size - 1)]
        var k = 0
        for (i in s.indices) if (s[i] <= st) k = i
        return oct * 7 + k
    }

    fun midi(root: Int, scale: Int, degree: Int): Int = root + semis(scale, degree)

    /** Note in eine andere Tonart übertragen: gleiche Stufe, neue Leiter. Leiterfremde Töne behalten ihren Abstand. */
    fun transpose(midi: Int, r0: Int, s0: Int, r1: Int, s1: Int): Int {
        val d = degree(r0, s0, midi)
        val off = midi - midi(r0, s0, d)
        var n = midi(r1, s1, d) + off
        // nicht weiter als eine halbe Oktave springen
        if (n - midi > 6) n -= 12
        if (midi - n > 6) n += 12
        return n.coerceIn(0, 127)
    }

    fun chordName(root: Int, scale: Int, degree: Int): String {
        val b = semis(scale, degree); val third = semis(scale, degree + 2) - b; val fifth = semis(scale, degree + 4) - b
        return NOTES[Math.floorMod(root + b, 12)] + (if (fifth == 6) "dim" else if (third == 3) "m" else "")
    }

    /** Name des Akkords aus klingenden Tönen, sonst die Tonnamen. */
    fun nameOf(pitches: List<Int>): String {
        val pc = pitches.map { it % 12 }.distinct()
        if (pc.isEmpty()) return "–"
        if (pc.size == 1) return NOTES[pc[0]]
        for (r in pc) {
            val iv = pc.map { Math.floorMod(it - r, 12) }.toSet()
            val q = when {
                iv == setOf(0, 4, 7) -> ""; iv == setOf(0, 3, 7) -> "m"; iv == setOf(0, 3, 7, 10) -> "m7"; iv == setOf(0, 4, 7, 11) -> "maj7"
                iv == setOf(0, 4, 7, 10) -> "7"; iv == setOf(0, 3, 6) -> "dim"; iv == setOf(0, 7) -> "5"; iv == setOf(0, 5, 7) -> "sus4"
                iv == setOf(0, 2, 7) -> "sus2"; iv == setOf(0, 3, 6, 10) -> "m7b5"; iv == setOf(0, 2, 4, 7) -> "add9"; iv == setOf(0, 2, 3, 7) -> "m add9"
                else -> null
            }
            if (q != null) return NOTES[r] + q
        }
        return pitches.sorted().joinToString(" ") { NOTES[it % 12] }
    }
}
