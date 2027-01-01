package app.beatforge.sound

/**
 * Ein selbst gebautes Instrument: alle Klang-Parameter plus die zugehörigen Effekte.
 * Die Werte liegen in einem Feld, damit sie sich einfach speichern und regeln lassen.
 */
class Patch(@Volatile var name: String, val v: FloatArray = defaults()) {
    @Volatile internal var preset: Preset = build()

    /** Nach jeder Änderung aufrufen: die Engine benutzt den neuen Klang ab dem nächsten Ton. */
    fun rebuild() { preset = build() }

    fun copy() = Patch(name, v.copyOf())

    val mono: Boolean get() = v[MONO] >= 0.5f
    val glide: Double get() = v[GLIDE].toDouble()

    private fun build() = Preset(
        name,
        wave = v[WAVE].toInt().coerceIn(0, 7),
        unison = Math.round(v[UNISON]).coerceIn(1, 7),
        detune = v[DETUNE].toDouble(), width = v[WIDTH].toDouble(), sub = v[SUB].toDouble(),
        attack = v[ATTACK].toDouble().coerceAtLeast(0.001), sustain = v[SUSTAIN].toDouble(),
        decay = v[DECAY].toDouble().coerceAtLeast(0.01), release = v[RELEASE].toDouble().coerceAtLeast(0.01),
        fBase = v[CUTOFF].toDouble(), fAmt = v[FILT_ENV].toDouble(), fDecay = v[FILT_DECAY].toDouble().coerceAtLeast(0.01),
        res = v[RES].toDouble(), ladder = v[LADDER] >= 0.5f, drive = v[DRIVE].toDouble().coerceAtLeast(1.0),
        fmRatio = v[FM_RATIO].toDouble(), fmIndex = v[FM_INDEX].toDouble(), fmDecay = v[FM_DECAY].toDouble().coerceAtLeast(0.01),
        pitchAmt = v[PITCH_AMT].toDouble(), pitchDecay = v[PITCH_DECAY].toDouble().coerceAtLeast(0.003),
        post = v[POST].toDouble().coerceAtLeast(1.0),
        ksDecay = v[KS_DECAY].toDouble().coerceIn(0.95, 0.9998), ksBright = v[KS_BRIGHT].toDouble().coerceIn(0.02, 1.0),
        gateSteps = v[GATE].toDouble().coerceAtLeast(0.1), level = v[LEVEL].toDouble(),
        morph = v[MORPH].toDouble(),
        o2Wave = v[O2_WAVE].toInt(), o2Semi = Math.round(v[O2_SEMI]).toDouble(), o2Fine = v[O2_FINE].toDouble(), o2Level = v[O2_LEVEL].toDouble(),
        o3Wave = v[O3_WAVE].toInt(), o3Semi = Math.round(v[O3_SEMI]).toDouble(), o3Fine = v[O3_FINE].toDouble(), o3Level = v[O3_LEVEL].toDouble(),
        noise = v[NOISE].toDouble(), fType = v[F_TYPE].toInt().coerceIn(0, 2),
        l1Rate = v[L1_RATE].toDouble(), l1Shape = v[L1_SHAPE].toInt(), l1Target = v[L1_TARGET].toInt(), l1Amt = v[L1_AMT].toDouble(),
        l2Rate = v[L2_RATE].toDouble(), l2Shape = v[L2_SHAPE].toInt(), l2Target = v[L2_TARGET].toInt(), l2Amt = v[L2_AMT].toDouble(),
        mAttack = v[M_ATTACK].toDouble(), mDecay = v[M_DECAY].toDouble(), mTarget = v[M_TARGET].toInt(), mAmt = v[M_AMT].toDouble()
    )

    /** Regelbarer Parameter: Bereich, Beschriftung und ob der Regler logarithmisch läuft. */
    class Param(val index: Int, val label: String, val min: Float, val max: Float, val log: Boolean = false, val unit: String = "")

    companion object {
        const val WAVE = 0
        const val UNISON = 1
        const val DETUNE = 2
        const val WIDTH = 3
        const val SUB = 4
        const val ATTACK = 5
        const val DECAY = 6
        const val SUSTAIN = 7
        const val RELEASE = 8
        const val CUTOFF = 9
        const val FILT_ENV = 10
        const val FILT_DECAY = 11
        const val RES = 12
        const val LADDER = 13
        const val DRIVE = 14
        const val FM_RATIO = 15
        const val FM_INDEX = 16
        const val FM_DECAY = 17
        const val PITCH_AMT = 18
        const val PITCH_DECAY = 19
        const val POST = 20
        const val KS_DECAY = 21
        const val KS_BRIGHT = 22
        const val GATE = 23
        const val LEVEL = 24
        const val FX_REV = 25
        const val FX_DEL = 26
        const val FX_DIST = 27
        const val FX_EQ = 28          // 8 Bänder: 28..35
        const val MORPH = 36
        const val O2_WAVE = 37
        const val O2_SEMI = 38
        const val O2_FINE = 39
        const val O2_LEVEL = 40
        const val O3_WAVE = 41
        const val O3_SEMI = 42
        const val O3_FINE = 43
        const val O3_LEVEL = 44
        const val NOISE = 45
        const val F_TYPE = 46
        const val L1_RATE = 47
        const val L1_SHAPE = 48
        const val L1_TARGET = 49
        const val L1_AMT = 50
        const val L2_RATE = 51
        const val L2_SHAPE = 52
        const val L2_TARGET = 53
        const val L2_AMT = 54
        const val M_ATTACK = 55
        const val M_DECAY = 56
        const val M_TARGET = 57
        const val M_AMT = 58
        const val MONO = 59
        const val GLIDE = 60
        const val SIZE = 61

        val OSC_WAVES = arrayOf("Sägezahn", "Rechteck", "Sinus", "Dreieck")
        val FILTER_TYPES = arrayOf("Tiefpass", "Bandpass", "Hochpass")
        val LFO_SHAPES = arrayOf("Sinus", "Dreieck", "Rampe", "Rechteck", "Zufall")
        val MOD_TARGETS = arrayOf("Aus", "Filter", "Tonhöhe", "Lautstärke", "Wellenform", "Panorama", "FM-Stärke")
        val MORPH_PARAM = Param(MORPH, "Wellenform", 0f, 1f)
        val NOISE_PARAM = Param(NOISE, "Rauschen", 0f, 1f)
        fun oscParams(second: Boolean): List<Param> {
            val o = if (second) O2_SEMI else O3_SEMI
            return listOf(Param(o + 2, "Lautstärke", 0f, 1f), Param(o, "Halbtöne", -24f, 24f, false, "HT"), Param(o + 1, "Feinstimmung", -50f, 50f, false, "Cent"))
        }
        fun lfoParams(first: Boolean): List<Param> {
            val o = if (first) L1_RATE else L2_RATE
            return listOf(Param(o, "Tempo", 0.05f, 20f, true, "LFO"), Param(o + 3, "Stärke", -1f, 1f, false, "±"))
        }
        val MOD_ENV = listOf(Param(M_ATTACK, "Anstieg", 0.001f, 2f, true, "s"), Param(M_DECAY, "Abfall", 0.02f, 3f, true, "s"), Param(M_AMT, "Stärke", -1f, 1f, false, "±"))

        val WAVES = arrayOf("Sägezahn", "Rechteck", "Sinus", "FM", "Saite", "Klavier", "Rauschen", "Morph")

        val OSC = listOf(
            Param(UNISON, "Stimmen", 1f, 7f), Param(DETUNE, "Verstimmung", 0f, 0.03f), Param(WIDTH, "Stereobreite", 0f, 1f),
            Param(SUB, "Sub-Oszillator", 0f, 1f)
        )
        val FM = listOf(
            Param(FM_RATIO, "FM-Verhältnis", 0.5f, 8f), Param(FM_INDEX, "FM-Stärke", 0f, 8f), Param(FM_DECAY, "FM-Abklingen", 0.02f, 3f, true, "s"),
            Param(SUB, "Sub-Oszillator", 0f, 1f)
        )
        val STRING = listOf(Param(KS_DECAY, "Ausklingen", 0.98f, 0.9995f), Param(KS_BRIGHT, "Anschlag hell", 0.05f, 1f), Param(SUB, "Sub-Oszillator", 0f, 1f))
        val ENV = listOf(
            Param(ATTACK, "Einschwingen", 0.001f, 2f, true, "s"), Param(DECAY, "Abklingen", 0.02f, 3f, true, "s"),
            Param(SUSTAIN, "Haltepegel", 0f, 1f), Param(RELEASE, "Ausklingen", 0.02f, 4f, true, "s"),
            Param(GATE, "Notenlänge", 0.2f, 16f, true, "Schr.")
        )
        val FILTER = listOf(
            Param(CUTOFF, "Grenzfrequenz", 60f, 12000f, true, "Hz"), Param(FILT_ENV, "Hüllkurve", 0f, 8000f, false, "Hz"),
            Param(FILT_DECAY, "Hüllk.-Dauer", 0.02f, 2f, true, "s"), Param(RES, "Resonanz", 0f, 0.95f), Param(DRIVE, "Filter-Sättigung", 1f, 4f)
        )
        val PITCH = listOf(
            Param(PITCH_AMT, "Tonhöhen-Sprung", -24f, 36f, false, "HT"), Param(PITCH_DECAY, "Sprung-Dauer", 0.005f, 1f, true, "s"),
            Param(POST, "Verzerrung (Klang)", 1f, 6f)
        )

        fun defaults(): FloatArray {
            val a = FloatArray(SIZE)
            a[UNISON] = 1f; a[ATTACK] = 0.003f; a[DECAY] = 0.2f; a[SUSTAIN] = 0.8f; a[RELEASE] = 0.15f
            a[CUTOFF] = 1500f; a[FILT_DECAY] = 0.2f; a[RES] = 0.2f; a[DRIVE] = 1f; a[FM_RATIO] = 2f; a[FM_DECAY] = 0.3f
            a[L1_RATE] = 2f; a[L2_RATE] = 0.5f; a[M_ATTACK] = 0.01f; a[M_DECAY] = 0.3f; a[O2_SEMI + 2] = 0f
            a[PITCH_DECAY] = 0.05f; a[POST] = 1f; a[KS_DECAY] = 0.996f; a[KS_BRIGHT] = 0.5f; a[GATE] = 0.8f; a[LEVEL] = 0.35f
            return a
        }

        internal fun fromPreset(p: Preset, name: String): Patch {
            val a = defaults()
            a[WAVE] = p.wave.toFloat(); a[UNISON] = p.unison.toFloat(); a[DETUNE] = p.detune.toFloat(); a[WIDTH] = p.width.toFloat()
            a[SUB] = p.sub.toFloat(); a[ATTACK] = p.attack.toFloat(); a[DECAY] = p.decay.toFloat(); a[SUSTAIN] = p.sustain.toFloat()
            a[RELEASE] = p.release.toFloat(); a[CUTOFF] = p.fBase.toFloat(); a[FILT_ENV] = p.fAmt.toFloat(); a[FILT_DECAY] = p.fDecay.toFloat()
            a[RES] = p.res.toFloat(); a[LADDER] = if (p.ladder) 1f else 0f; a[DRIVE] = p.drive.toFloat()
            a[FM_RATIO] = p.fmRatio.toFloat(); a[FM_INDEX] = p.fmIndex.toFloat(); a[FM_DECAY] = p.fmDecay.toFloat()
            a[PITCH_AMT] = p.pitchAmt.toFloat(); a[PITCH_DECAY] = p.pitchDecay.toFloat(); a[POST] = p.post.toFloat()
            a[KS_DECAY] = p.ksDecay.toFloat(); a[KS_BRIGHT] = p.ksBright.toFloat(); a[GATE] = p.gateSteps.toFloat(); a[LEVEL] = p.level.toFloat()
            a[MORPH] = p.morph.toFloat(); a[NOISE] = p.noise.toFloat(); a[F_TYPE] = p.fType.toFloat()
            return Patch(name, a)
        }

        /** Liste von Instrumenten als Text (für Projekt und Bibliothek). */
        fun encode(list: List<Patch>): String = list.joinToString("#") { clean(it.name) + "|" + it.v.joinToString(",") }

        fun decode(text: String?): List<Patch> {
            if (text.isNullOrEmpty()) return emptyList()
            return text.split('#').mapNotNull { e ->
                val f = e.split('|')
                if (f.size != 2) null else {
                    val a = defaults()
                    f[1].split(',').forEachIndexed { i, x -> if (i < a.size) a[i] = x.toFloatOrNull() ?: a[i] }
                    Patch(f[0], a)
                }
            }
        }

        fun clean(name: String): String = name.replace(Regex("[;=#|,]"), " ").trim().take(30).ifEmpty { "Instrument" }
    }
}
