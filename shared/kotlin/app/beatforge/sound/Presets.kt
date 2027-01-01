package app.beatforge.sound

/** Klang-Voreinstellung einer Synth-Stimme. */
internal class Preset(
    val name: String,
    val wave: Int = 0,            // 0 Sägezahn, 1 Rechteck, 2 Sinus, 3 FM, 4 gezupfte Saite, 5 Klavier, 6 Rauschen, 7 Morph
    val unison: Int = 1,          // Anzahl verstimmter Oszillatoren (1..7)
    val detune: Double = 0.0,     // Verstimmung der äußeren Oszillatoren (Verhältnis)
    val width: Double = 0.0,      // Stereobreite 0..1
    val sub: Double = 0.0,        // Sub-Oszillator eine Oktave tiefer
    val attack: Double = 0.003,
    val sustain: Double = 0.8,
    val decay: Double = 0.2,
    val release: Double = 0.1,
    val fBase: Double = 800.0,
    val fAmt: Double = 0.0,
    val fDecay: Double = 0.2,
    val res: Double = 0.2,        // Resonanz 0..1
    val ladder: Boolean = false,  // 4-Pol-Filter mit Sättigung statt 2-Pol
    val drive: Double = 1.0,
    val fmRatio: Double = 2.0,
    val fmIndex: Double = 0.0,
    val fmDecay: Double = 0.3,
    val pitchAmt: Double = 0.0,   // Tonhöhen-Hüllkurve: Start in Halbtönen über dem Ton
    val pitchDecay: Double = 0.05,
    val post: Double = 1.0,       // Verzerrung nach dem Filter (1 = aus)
    val ksDecay: Double = 0.996,  // Saite: Ausklingen je Schwingung
    val ksBright: Double = 0.5,   // Saite: Helligkeit des Anschlags 0..1
    val gateSteps: Double = 0.7,
    var level: Double = 0.3,
    // ---- Synth-Baukasten (alles Folgende ist bei den Werksklängen aus) ----
    val morph: Double = 0.0,      // Wellenform-Position bei wave 7: 0 Sinus … 0,5 Sägezahn … 1 Rechteck
    val o2Wave: Int = 0, val o2Semi: Double = 0.0, val o2Fine: Double = 0.0, val o2Level: Double = 0.0,
    val o3Wave: Int = 0, val o3Semi: Double = 0.0, val o3Fine: Double = 0.0, val o3Level: Double = 0.0,
    val noise: Double = 0.0,
    val fType: Int = 0,           // 0 Tiefpass, 1 Bandpass, 2 Hochpass
    val l1Rate: Double = 2.0, val l1Shape: Int = 0, val l1Target: Int = 0, val l1Amt: Double = 0.0,
    val l2Rate: Double = 0.5, val l2Shape: Int = 0, val l2Target: Int = 0, val l2Amt: Double = 0.0,
    val mAttack: Double = 0.01, val mDecay: Double = 0.3, val mTarget: Int = 0, val mAmt: Double = 0.0
)

internal object Presets {
    val BASS = arrayOf(
        Preset("House-Bass", wave = 0, sub = 0.6, sustain = 0.75, decay = 0.15, release = 0.05, fBase = 180.0, fAmt = 1500.0, fDecay = 0.13, res = 0.25, ladder = true, drive = 1.6, gateSteps = 0.7, level = 0.85),
        Preset("Techno-Rumble", wave = 0, sub = 0.4, attack = 0.002, sustain = 0.65, decay = 0.09, release = 0.03, fBase = 110.0, fAmt = 800.0, fDecay = 0.06, res = 0.45, ladder = true, drive = 2.4, gateSteps = 0.5, level = 0.85),
        Preset("Sub", wave = 2, sub = 0.0, attack = 0.02, sustain = 1.0, decay = 1.0, release = 0.6, fBase = 900.0, res = 0.1, gateSteps = 7.0, level = 0.4),
        Preset("Acid", wave = 0, attack = 0.002, sustain = 0.5, decay = 0.12, release = 0.04, fBase = 220.0, fAmt = 2600.0, fDecay = 0.11, res = 0.78, ladder = true, drive = 2.2, gateSteps = 0.6, level = 0.7),
        Preset("Reese", wave = 0, unison = 3, detune = 0.011, sub = 0.35, attack = 0.01, sustain = 0.9, decay = 0.3, release = 0.08, fBase = 320.0, fAmt = 500.0, fDecay = 0.3, res = 0.3, ladder = true, drive = 2.0, gateSteps = 0.9, level = 0.8),
        Preset("Pluck-Bass", wave = 1, sub = 0.5, sustain = 0.3, decay = 0.1, release = 0.05, fBase = 200.0, fAmt = 2200.0, fDecay = 0.07, res = 0.3, ladder = true, drive = 1.4, gateSteps = 0.5, level = 0.75),
        Preset("E-Bass (gezupft)", wave = 4, sub = 0.25, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.08, fBase = 1800.0, res = 0.1, ksDecay = 0.997, ksBright = 0.25, gateSteps = 0.9, level = 0.8),
        Preset("FM-Bass", wave = 3, sub = 0.3, attack = 0.002, sustain = 0.6, decay = 0.2, release = 0.06, fBase = 3000.0, res = 0.1, fmRatio = 1.0, fmIndex = 2.6, fmDecay = 0.09, gateSteps = 0.7, level = 0.5),
        Preset("808-Sub", wave = 2, attack = 0.002, sustain = 0.0, decay = 0.9, release = 0.3, fBase = 1200.0, res = 0.1, ladder = true, drive = 2.5, gateSteps = 3.0, level = 0.5),
        Preset("Moog-Bass", wave = 0, sub = 0.4, sustain = 0.6, decay = 0.2, release = 0.06, fBase = 160.0, fAmt = 1300.0, fDecay = 0.18, res = 0.55, ladder = true, drive = 1.8, gateSteps = 0.8, level = 0.8),
        Preset("Rechteck-Bass", wave = 1, sub = 0.3, sustain = 0.8, decay = 0.2, release = 0.05, fBase = 400.0, fAmt = 900.0, fDecay = 0.1, res = 0.2, ladder = true, drive = 1.5, gateSteps = 0.7, level = 0.6),
        Preset("Breiter Sägezahn", wave = 0, unison = 5, detune = 0.014, sub = 0.5, sustain = 0.9, decay = 0.3, release = 0.08, fBase = 500.0, fAmt = 1200.0, fDecay = 0.2, res = 0.2, ladder = true, drive = 1.6, gateSteps = 0.9, level = 0.75),
        Preset("Kontrabass", wave = 4, sub = 0.35, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.15, fBase = 900.0, res = 0.1, ksDecay = 0.9985, ksBright = 0.15, gateSteps = 1.5, level = 0.9),
        Preset("Rumble (Kick-Bass)", wave = 2, attack = 0.004, sustain = 0.5, decay = 0.12, release = 0.08, fBase = 140.0, fAmt = 200.0, fDecay = 0.1, res = 0.2, ladder = true, drive = 3.0, pitchAmt = 12.0, pitchDecay = 0.03, post = 2.5, gateSteps = 0.8, level = 0.5),
        Preset("Hard-Bass", wave = 0, sub = 0.4, sustain = 0.8, decay = 0.1, release = 0.04, fBase = 300.0, fAmt = 1800.0, fDecay = 0.08, res = 0.35, ladder = true, drive = 3.0, post = 4.0, gateSteps = 0.6, level = 0.42),
        Preset("Donk", wave = 3, attack = 0.001, sustain = 0.0, decay = 0.16, release = 0.05, fBase = 5000.0, res = 0.1, fmRatio = 1.0, fmIndex = 6.0, fmDecay = 0.035, pitchAmt = 7.0, pitchDecay = 0.02, gateSteps = 0.6, level = 0.6),
        Preset("FM-Growl", wave = 3, sub = 0.3, attack = 0.005, sustain = 0.8, decay = 0.3, release = 0.06, fBase = 1600.0, res = 0.3, ladder = true, drive = 2.0, fmRatio = 0.5, fmIndex = 4.5, fmDecay = 0.4, post = 2.0, gateSteps = 0.9, level = 0.45),
        Preset("Zap-Bass", wave = 2, attack = 0.001, sustain = 0.4, decay = 0.1, release = 0.05, fBase = 2500.0, res = 0.1, pitchAmt = 36.0, pitchDecay = 0.018, post = 1.8, gateSteps = 0.6, level = 0.5),
        Preset("Acid verzerrt", wave = 1, attack = 0.002, sustain = 0.5, decay = 0.12, release = 0.04, fBase = 200.0, fAmt = 3000.0, fDecay = 0.1, res = 0.85, ladder = true, drive = 2.5, post = 3.5, gateSteps = 0.6, level = 0.36),
        Preset("Dub-Sub", wave = 2, sub = 0.5, attack = 0.01, sustain = 1.0, decay = 1.0, release = 0.2, fBase = 500.0, res = 0.1, post = 1.6, gateSteps = 1.8, level = 0.4),
        Preset("Wobble-Bass", wave = 7, morph = 0.6, sub = 0.5, o2Wave = 1, o2Semi = 12.0, o2Level = 0.3, sustain = 0.9, decay = 0.3, release = 0.06, fBase = 350.0, res = 0.45, ladder = true, drive = 2.2, post = 2.0, l1Target = 1, l1Amt = 0.7, l1Rate = 4.2, gateSteps = 3.5, level = 0.5),
        Preset("Neuro-Bass", wave = 3, sub = 0.4, o2Wave = 0, o2Semi = 0.0, o2Fine = 12.0, o2Level = 0.5, sustain = 0.85, decay = 0.3, release = 0.05, fBase = 900.0, res = 0.5, fType = 1, fmRatio = 1.0, fmIndex = 3.5, fmDecay = 0.6, post = 3.0, l1Target = 1, l1Amt = 0.5, l1Rate = 6.0, l1Shape = 1, gateSteps = 0.9, level = 0.45),
        Preset("Oktav-Bass", wave = 0, sub = 0.4, o2Wave = 1, o2Semi = 12.0, o2Level = 0.45, sustain = 0.6, decay = 0.14, release = 0.05, fBase = 260.0, fAmt = 1700.0, fDecay = 0.12, res = 0.3, ladder = true, drive = 1.6, gateSteps = 0.6, level = 0.7),
        Preset("Gleit-Bass", wave = 0, sub = 0.5, sustain = 0.8, decay = 0.2, release = 0.08, fBase = 300.0, fAmt = 900.0, fDecay = 0.2, res = 0.35, ladder = true, drive = 1.8, pitchAmt = -5.0, pitchDecay = 0.06, gateSteps = 0.9, level = 0.75),
        Preset("Stakkato-Bass", wave = 1, sub = 0.3, sustain = 0.0, decay = 0.09, release = 0.03, fBase = 500.0, fAmt = 1400.0, fDecay = 0.06, res = 0.25, ladder = true, drive = 1.5, gateSteps = 0.35, level = 0.7),
        Preset("Warmer Analog-Bass", wave = 7, morph = 0.4, unison = 2, detune = 0.005, sub = 0.5, sustain = 0.85, decay = 0.25, release = 0.1, fBase = 380.0, fAmt = 600.0, fDecay = 0.25, res = 0.25, ladder = true, drive = 1.4, gateSteps = 0.9, level = 0.75)
    )
    val LEAD = arrayOf(
        Preset("Pluck", wave = 0, unison = 3, detune = 0.006, width = 0.6, attack = 0.002, sustain = 0.2, decay = 0.13, release = 0.18, fBase = 600.0, fAmt = 4200.0, fDecay = 0.11, res = 0.3, ladder = true, drive = 1.3, gateSteps = 0.6, level = 0.55),
        Preset("Techno-Stab", wave = 1, unison = 2, detune = 0.004, width = 0.4, sustain = 0.12, decay = 0.06, release = 0.07, fBase = 450.0, fAmt = 3000.0, fDecay = 0.05, res = 0.6, ladder = true, drive = 1.8, gateSteps = 0.4, level = 0.5),
        Preset("Glocke", wave = 3, attack = 0.002, sustain = 0.0, decay = 1.3, release = 1.6, fBase = 9000.0, res = 0.1, fmRatio = 3.5, fmIndex = 2.2, fmDecay = 0.5, gateSteps = 3.0, level = 0.28),
        Preset("Supersaw", wave = 0, unison = 7, detune = 0.012, width = 1.0, attack = 0.008, sustain = 0.7, decay = 0.3, release = 0.25, fBase = 1500.0, fAmt = 3500.0, fDecay = 0.3, res = 0.15, gateSteps = 0.9, level = 0.45),
        Preset("E-Piano", wave = 3, attack = 0.002, sustain = 0.25, decay = 0.6, release = 0.4, fBase = 7000.0, res = 0.1, fmRatio = 1.0, fmIndex = 1.6, fmDecay = 0.25, gateSteps = 1.5, level = 0.36),
        Preset("Acid-Lead", wave = 0, sustain = 0.4, decay = 0.1, release = 0.06, fBase = 500.0, fAmt = 3800.0, fDecay = 0.09, res = 0.8, ladder = true, drive = 2.2, gateSteps = 0.6, level = 0.36),
        Preset("Klavier", wave = 5, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.3, fBase = 9000.0, res = 0.05, gateSteps = 2.5, level = 0.4),
        Preset("Gitarre", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.25, fBase = 5200.0, res = 0.1, ksDecay = 0.996, ksBright = 0.55, gateSteps = 3.0, level = 0.75),
        Preset("Harfe", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.8, fBase = 9000.0, res = 0.05, ksDecay = 0.9985, ksBright = 0.85, gateSteps = 4.0, level = 0.6),
        Preset("Streicher", wave = 0, unison = 5, detune = 0.006, width = 0.8, attack = 0.12, sustain = 0.95, decay = 0.6, release = 0.45, fBase = 2400.0, res = 0.1, gateSteps = 1.6, level = 0.34),
        Preset("Marimba", wave = 3, attack = 0.001, sustain = 0.0, decay = 0.35, release = 0.3, fBase = 8000.0, res = 0.05, fmRatio = 4.0, fmIndex = 1.3, fmDecay = 0.04, gateSteps = 1.5, level = 0.42),
        Preset("Orgel", wave = 1, unison = 2, detune = 0.002, width = 0.4, attack = 0.005, sustain = 0.95, decay = 0.3, release = 0.08, fBase = 1800.0, res = 0.1, gateSteps = 0.9, level = 0.2),
        Preset("Sinus-Lead", wave = 2, attack = 0.01, sustain = 0.9, decay = 0.4, release = 0.2, fBase = 6000.0, res = 0.05, gateSteps = 0.9, level = 0.32),
        Preset("Trance-Pluck", wave = 0, unison = 5, detune = 0.009, width = 0.9, attack = 0.002, sustain = 0.1, decay = 0.16, release = 0.25, fBase = 900.0, fAmt = 5000.0, fDecay = 0.14, res = 0.2, gateSteps = 0.7, level = 0.5),
        Preset("Hoover", wave = 0, unison = 7, detune = 0.022, width = 1.0, attack = 0.02, sustain = 0.9, decay = 0.3, release = 0.2, fBase = 1800.0, fAmt = 1500.0, fDecay = 0.3, res = 0.3, ladder = true, drive = 1.8, gateSteps = 0.9, level = 0.5),
        Preset("Chiptune", wave = 1, attack = 0.001, sustain = 0.8, decay = 0.1, release = 0.03, fBase = 9000.0, res = 0.05, gateSteps = 0.6, level = 0.16),
        Preset("Flöte", wave = 3, attack = 0.06, sustain = 0.9, decay = 0.4, release = 0.15, fBase = 5000.0, res = 0.05, fmRatio = 1.0, fmIndex = 0.35, fmDecay = 2.0, gateSteps = 0.95, level = 0.34),
        Preset("Bläser", wave = 0, unison = 3, detune = 0.004, width = 0.5, attack = 0.05, sustain = 0.85, decay = 0.4, release = 0.15, fBase = 700.0, fAmt = 2200.0, fDecay = 0.6, res = 0.2, ladder = true, drive = 1.5, gateSteps = 0.9, level = 0.5),
        Preset("Kalimba", wave = 3, attack = 0.001, sustain = 0.0, decay = 0.7, release = 0.5, fBase = 8000.0, res = 0.05, fmRatio = 3.0, fmIndex = 0.9, fmDecay = 0.06, gateSteps = 2.0, level = 0.4),
        Preset("Vibraphon", wave = 3, attack = 0.002, sustain = 0.0, decay = 1.8, release = 1.2, fBase = 8000.0, res = 0.05, fmRatio = 4.0, fmIndex = 0.6, fmDecay = 0.5, gateSteps = 3.0, level = 0.35),
        Preset("Röhrenglocke", wave = 3, attack = 0.002, sustain = 0.0, decay = 2.5, release = 2.0, fBase = 9000.0, res = 0.05, fmRatio = 1.41, fmIndex = 2.8, fmDecay = 1.2, gateSteps = 4.0, level = 0.28),
        Preset("Cembalo", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.12, fBase = 9000.0, res = 0.05, ksDecay = 0.997, ksBright = 0.95, gateSteps = 1.5, level = 0.7),
        Preset("Banjo", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.1, fBase = 7000.0, res = 0.3, ksDecay = 0.990, ksBright = 0.9, gateSteps = 1.5, level = 0.7),
        Preset("Nylon-Gitarre", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.3, fBase = 3200.0, res = 0.1, ksDecay = 0.9965, ksBright = 0.3, gateSteps = 3.0, level = 0.7),
        Preset("Weicher Sägezahn", wave = 0, unison = 2, detune = 0.005, width = 0.5, attack = 0.02, sustain = 0.8, decay = 0.3, release = 0.25, fBase = 1500.0, fAmt = 800.0, fDecay = 0.4, res = 0.15, gateSteps = 0.9, level = 0.4),
        Preset("Rave-Stab", wave = 0, unison = 5, detune = 0.016, width = 0.9, attack = 0.002, sustain = 0.5, decay = 0.1, release = 0.1, fBase = 1200.0, fAmt = 4000.0, fDecay = 0.12, res = 0.25, post = 2.2, gateSteps = 0.5, level = 0.36),
        Preset("Detroit-Stab", wave = 1, unison = 3, detune = 0.005, width = 0.6, attack = 0.002, sustain = 0.0, decay = 0.2, release = 0.15, fBase = 400.0, fAmt = 2200.0, fDecay = 0.12, res = 0.35, ladder = true, drive = 1.4, gateSteps = 0.6, level = 0.6),
        Preset("Laser", wave = 2, attack = 0.001, sustain = 0.0, decay = 0.18, release = 0.1, fBase = 9000.0, res = 0.05, pitchAmt = 30.0, pitchDecay = 0.05, gateSteps = 0.6, level = 0.36),
        Preset("Metall (FM)", wave = 3, attack = 0.001, sustain = 0.1, decay = 0.25, release = 0.2, fBase = 9000.0, res = 0.05, fmRatio = 2.71, fmIndex = 4.0, fmDecay = 0.2, gateSteps = 0.6, level = 0.24),
        Preset("Verzerrtes Lead", wave = 0, unison = 2, detune = 0.006, width = 0.4, attack = 0.004, sustain = 0.9, decay = 0.3, release = 0.1, fBase = 1400.0, fAmt = 2500.0, fDecay = 0.25, res = 0.4, ladder = true, drive = 2.5, post = 5.0, gateSteps = 0.9, level = 0.22),
        Preset("Sirene", wave = 0, attack = 0.03, sustain = 1.0, decay = 1.0, release = 0.2, fBase = 2500.0, res = 0.3, ladder = true, drive = 1.5, pitchAmt = -12.0, pitchDecay = 0.5, gateSteps = 3.5, level = 0.3),
        Preset("Rausch-Hit", wave = 6, attack = 0.001, sustain = 0.0, decay = 0.12, release = 0.1, fBase = 800.0, fAmt = 6000.0, fDecay = 0.08, res = 0.6, gateSteps = 0.5, level = 0.4),
        Preset("Blip", wave = 1, attack = 0.001, sustain = 0.0, decay = 0.05, release = 0.03, fBase = 6000.0, res = 0.1, pitchAmt = 12.0, pitchDecay = 0.01, gateSteps = 0.3, level = 0.3),
        Preset("FM-Pluck", wave = 3, attack = 0.001, sustain = 0.0, decay = 0.3, release = 0.2, fBase = 9000.0, res = 0.05, fmRatio = 2.0, fmIndex = 3.0, fmDecay = 0.07, gateSteps = 0.8, level = 0.36),
        Preset("Dunkles Arp", wave = 0, attack = 0.002, sustain = 0.1, decay = 0.14, release = 0.2, fBase = 300.0, fAmt = 1500.0, fDecay = 0.12, res = 0.5, ladder = true, drive = 1.8, gateSteps = 0.6, level = 0.7),
        Preset("Sync-Lead", wave = 3, attack = 0.003, sustain = 0.8, decay = 0.3, release = 0.1, fBase = 6000.0, res = 0.2, fmRatio = 1.0, fmIndex = 5.0, fmDecay = 0.25, post = 1.8, gateSteps = 0.8, level = 0.24),
        Preset("Vibrato-Lead", wave = 0, unison = 2, detune = 0.004, width = 0.4, o2Wave = 2, o2Semi = 12.0, o2Level = 0.25, attack = 0.02, sustain = 0.85, decay = 0.3, release = 0.2, fBase = 2200.0, res = 0.2, l1Target = 2, l1Amt = 0.4, l1Rate = 5.5, gateSteps = 0.9, level = 0.3),
        Preset("PWM-Lead", wave = 7, morph = 0.8, unison = 3, detune = 0.006, width = 0.7, attack = 0.005, sustain = 0.8, decay = 0.3, release = 0.15, fBase = 2600.0, res = 0.2, l1Target = 4, l1Amt = 0.5, l1Rate = 0.7, gateSteps = 0.9, level = 0.3),
        Preset("Quint-Lead", wave = 0, unison = 3, detune = 0.007, width = 0.7, o2Wave = 0, o2Semi = 7.0, o2Level = 0.5, attack = 0.004, sustain = 0.6, decay = 0.2, release = 0.2, fBase = 1400.0, fAmt = 3000.0, fDecay = 0.2, res = 0.2, gateSteps = 0.8, level = 0.3),
        Preset("Pfeifen", wave = 2, attack = 0.05, sustain = 0.9, decay = 0.4, release = 0.15, fBase = 6000.0, res = 0.05, noise = 0.03, l1Target = 2, l1Amt = 0.3, l1Rate = 5.0, gateSteps = 0.95, level = 0.36),
        Preset("Wah-Lead", wave = 0, attack = 0.004, sustain = 0.8, decay = 0.3, release = 0.1, fBase = 900.0, res = 0.6, fType = 1, mTarget = 1, mAmt = 0.7, mAttack = 0.03, mDecay = 0.25, gateSteps = 0.8, level = 0.7),
        Preset("Glas-Pluck", wave = 3, o2Wave = 2, o2Semi = 12.0, o2Level = 0.2, attack = 0.001, sustain = 0.0, decay = 0.5, release = 0.4, fBase = 9000.0, res = 0.05, fmRatio = 5.0, fmIndex = 1.4, fmDecay = 0.08, gateSteps = 1.2, level = 0.36),
        Preset("Stutter-Lead", wave = 0, unison = 3, detune = 0.008, width = 0.8, sustain = 0.9, decay = 0.3, release = 0.1, fBase = 2500.0, res = 0.2, l1Target = 3, l1Amt = 1.0, l1Rate = 12.0, l1Shape = 3, gateSteps = 0.95, level = 0.36),
        Preset("Weltraum-Glocke", wave = 3, attack = 0.002, sustain = 0.0, decay = 2.0, release = 2.0, fBase = 9000.0, res = 0.05, fmRatio = 2.4, fmIndex = 2.0, fmDecay = 0.9, l1Target = 5, l1Amt = 0.6, l1Rate = 0.8, gateSteps = 3.0, level = 0.28)
    )
    val PAD = arrayOf(
        Preset("Warm", wave = 0, unison = 4, detune = 0.008, width = 0.9, attack = 0.05, sustain = 0.8, decay = 0.5, release = 0.35, fBase = 800.0, fAmt = 1100.0, fDecay = 0.4, res = 0.15, gateSteps = 16.0, level = 0.13),
        Preset("Dunkel", wave = 0, unison = 4, detune = 0.010, width = 0.8, attack = 0.3, sustain = 1.0, decay = 1.0, release = 0.5, fBase = 480.0, res = 0.3, gateSteps = 16.0, level = 0.14),
        Preset("Weit", wave = 0, unison = 5, detune = 0.007, width = 1.0, attack = 1.2, sustain = 1.0, decay = 1.0, release = 2.5, fBase = 1100.0, res = 0.1, gateSteps = 16.0, level = 0.13),
        Preset("Strings", wave = 0, unison = 7, detune = 0.009, width = 1.0, attack = 0.25, sustain = 1.0, decay = 1.0, release = 0.9, fBase = 2600.0, res = 0.1, gateSteps = 16.0, level = 0.13),
        Preset("Glas", wave = 3, unison = 1, attack = 0.4, sustain = 0.8, decay = 1.5, release = 2.0, fBase = 8000.0, res = 0.1, fmRatio = 2.0, fmIndex = 0.9, fmDecay = 1.5, gateSteps = 16.0, level = 0.14),
        Preset("Orgel", wave = 1, unison = 2, detune = 0.003, width = 0.5, attack = 0.01, sustain = 0.9, decay = 0.3, release = 0.15, fBase = 1400.0, res = 0.1, gateSteps = 16.0, level = 0.08),
        Preset("Klavier", wave = 5, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.4, fBase = 9000.0, res = 0.05, gateSteps = 16.0, level = 0.32),
        Preset("Gitarre", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 0.4, fBase = 5200.0, res = 0.1, ksDecay = 0.997, ksBright = 0.55, gateSteps = 16.0, level = 0.5),
        Preset("E-Piano", wave = 3, attack = 0.002, sustain = 0.3, decay = 1.2, release = 0.5, fBase = 7000.0, res = 0.1, fmRatio = 1.0, fmIndex = 1.5, fmDecay = 0.3, gateSteps = 16.0, level = 0.2),
        Preset("Sanfte Streicher", wave = 0, unison = 5, detune = 0.007, width = 1.0, attack = 0.6, sustain = 1.0, decay = 1.0, release = 1.2, fBase = 1700.0, res = 0.1, gateSteps = 16.0, level = 0.12),
        Preset("Supersaw-Fläche", wave = 0, unison = 7, detune = 0.013, width = 1.0, attack = 0.08, sustain = 1.0, decay = 1.0, release = 0.6, fBase = 3500.0, res = 0.1, gateSteps = 16.0, level = 0.11),
        Preset("Chor (Aah)", wave = 0, unison = 5, detune = 0.008, width = 1.0, attack = 0.45, sustain = 1.0, decay = 1.0, release = 1.0, fBase = 850.0, res = 0.55, gateSteps = 16.0, level = 0.1),
        Preset("Hohlfläche", wave = 1, unison = 4, detune = 0.006, width = 0.9, attack = 0.5, sustain = 1.0, decay = 1.0, release = 1.0, fBase = 1100.0, res = 0.15, gateSteps = 16.0, level = 0.09),
        Preset("Schimmer", wave = 3, attack = 0.8, sustain = 0.9, decay = 2.0, release = 2.5, fBase = 9000.0, res = 0.05, fmRatio = 3.0, fmIndex = 0.5, fmDecay = 2.5, gateSteps = 16.0, level = 0.12),
        Preset("Bläsersatz", wave = 0, unison = 3, detune = 0.005, width = 0.7, attack = 0.06, sustain = 0.85, decay = 0.5, release = 0.25, fBase = 600.0, fAmt = 1800.0, fDecay = 0.7, res = 0.2, gateSteps = 16.0, level = 0.14),
        Preset("Sinus-Drone", wave = 2, attack = 1.0, sustain = 1.0, decay = 1.0, release = 2.0, fBase = 4000.0, res = 0.05, gateSteps = 16.0, level = 0.12),
        Preset("Harfen-Akkord", wave = 4, attack = 0.001, sustain = 1.0, decay = 1.0, release = 1.0, fBase = 9000.0, res = 0.05, ksDecay = 0.9985, ksBright = 0.85, gateSteps = 16.0, level = 0.7),
        Preset("Dub-Techno-Akkord", wave = 0, unison = 3, detune = 0.006, width = 0.8, attack = 0.003, sustain = 0.0, decay = 0.25, release = 0.3, fBase = 350.0, fAmt = 1400.0, fDecay = 0.18, res = 0.35, gateSteps = 2.0, level = 0.3),
        Preset("Rave-Akkord", wave = 0, unison = 7, detune = 0.018, width = 1.0, attack = 0.002, sustain = 0.6, decay = 0.2, release = 0.15, fBase = 1500.0, fAmt = 3500.0, fDecay = 0.15, res = 0.2, post = 2.0, gateSteps = 3.0, level = 0.12),
        Preset("Detroit-Strings", wave = 0, unison = 5, detune = 0.011, width = 1.0, attack = 0.35, sustain = 1.0, decay = 1.0, release = 0.9, fBase = 1300.0, res = 0.2, gateSteps = 16.0, level = 0.12),
        Preset("Dunkle Drone", wave = 0, unison = 3, detune = 0.004, width = 0.7, attack = 1.5, sustain = 1.0, decay = 1.0, release = 2.5, fBase = 260.0, res = 0.5, ladder = true, drive = 2.0, gateSteps = 16.0, level = 0.3),
        Preset("Rauschfläche", wave = 6, attack = 1.0, sustain = 1.0, decay = 1.0, release = 2.0, fBase = 900.0, res = 0.85, gateSteps = 16.0, level = 0.07),
        Preset("Metallfläche", wave = 3, attack = 0.6, sustain = 0.9, decay = 2.0, release = 2.0, fBase = 7000.0, res = 0.05, fmRatio = 3.53, fmIndex = 1.6, fmDecay = 3.0, gateSteps = 16.0, level = 0.09),
        Preset("Akkord-Stab kurz", wave = 1, unison = 3, detune = 0.005, width = 0.8, attack = 0.002, sustain = 0.0, decay = 0.14, release = 0.12, fBase = 500.0, fAmt = 2600.0, fDecay = 0.09, res = 0.3, gateSteps = 1.0, level = 0.26),
        Preset("Wandernde Fläche", wave = 7, morph = 0.3, unison = 5, detune = 0.009, width = 1.0, o2Wave = 3, o2Semi = 12.0, o2Level = 0.3, noise = 0.03, attack = 0.8, sustain = 1.0, decay = 1.0, release = 2.0, fBase = 1000.0, res = 0.25, l1Target = 4, l1Amt = 0.6, l1Rate = 0.12, l2Target = 1, l2Amt = 0.35, l2Rate = 0.07, l2Shape = 1, gateSteps = 16.0, level = 0.11),
        Preset("Analog-Chor-Fläche", wave = 0, unison = 5, detune = 0.012, width = 1.0, o2Wave = 1, o2Semi = -12.0, o2Level = 0.3, attack = 0.25, sustain = 1.0, decay = 1.0, release = 0.9, fBase = 1300.0, res = 0.15, l1Target = 1, l1Amt = 0.15, l1Rate = 0.3, gateSteps = 16.0, level = 0.11),
        Preset("Trance-Gate", wave = 0, unison = 5, detune = 0.01, width = 1.0, sustain = 1.0, decay = 1.0, release = 0.3, fBase = 2500.0, res = 0.15, l1Target = 3, l1Amt = 1.0, l1Rate = 8.0, l1Shape = 3, l2Target = 5, l2Amt = 0.6, l2Rate = 0.5, gateSteps = 16.0, level = 0.14),
        Preset("Atem-Fläche", wave = 6, o2Wave = 2, o2Level = 0.5, attack = 0.9, sustain = 1.0, decay = 1.0, release = 2.0, fBase = 1400.0, res = 0.7, fType = 1, l1Target = 1, l1Amt = 0.3, l1Rate = 0.1, gateSteps = 16.0, level = 0.16),
        Preset("Filter-Schwung", wave = 0, unison = 4, detune = 0.008, width = 0.9, attack = 0.05, sustain = 1.0, decay = 1.0, release = 0.6, fBase = 500.0, res = 0.45, mTarget = 1, mAmt = 0.8, mAttack = 1.2, mDecay = 2.0, gateSteps = 16.0, level = 0.14),
        Preset("Quint-Fläche", wave = 0, unison = 4, detune = 0.008, width = 1.0, o2Wave = 0, o2Semi = 7.0, o2Level = 0.5, attack = 0.4, sustain = 1.0, decay = 1.0, release = 1.2, fBase = 1500.0, res = 0.15, gateSteps = 16.0, level = 0.1),
        Preset("E-Orgel mit Leslie", wave = 1, unison = 2, detune = 0.003, width = 0.6, o2Wave = 2, o2Semi = 12.0, o2Level = 0.4, o3Wave = 2, o3Semi = 19.0, o3Level = 0.2, attack = 0.01, sustain = 0.9, decay = 0.3, release = 0.15, fBase = 2200.0, res = 0.1, l1Target = 5, l1Amt = 0.5, l1Rate = 5.5, l2Target = 3, l2Amt = 0.25, l2Rate = 5.5, gateSteps = 16.0, level = 0.08)
    )

    // Lautheits-Abgleich: jeder Klang wurde im Zusammenspiel gemessen und so eingestellt, dass alle
    // Klänge einer Spur etwa gleich laut sind. Ein Klangwechsel verschiebt die Mischung dadurch nicht.
    private val TRIM_BASS = doubleArrayOf(0.89, 1.33, 0.64, 1.54, 0.99, 0.90, 0.98, 1.21, 1.12, 1.00, 0.89, 0.94, 0.78, 1.33, 1.15, 1.12, 0.94, 1.09, 1.19, 0.76, 0.81, 1.05, 1.13, 0.94, 1.24, 1.19)
    private val TRIM_LEAD = doubleArrayOf(1.34, 1.38, 0.51, 0.73, 0.88, 2.00, 1.37, 1.00, 1.59, 0.87, 0.72, 1.10, 0.98, 0.87, 1.13, 1.76, 1.08, 1.30, 0.61, 0.50, 0.50, 1.80, 1.48, 0.97, 0.82, 1.11, 0.89, 1.06, 1.17, 1.18, 0.97, 0.88, 1.59, 0.87, 1.17, 1.04, 1.00, 1.04, 1.02, 0.98, 0.61, 0.73, 1.11, 0.62)
    private val TRIM_PAD = doubleArrayOf(1.04, 0.71, 1.10, 0.94, 0.70, 0.97, 1.18, 1.04, 0.80, 1.08, 1.09, 0.97, 0.81, 0.97, 0.90, 1.01, 1.00, 0.90, 1.28, 0.97, 1.23, 2.00, 1.21, 0.76, 1.35, 0.98, 1.38, 0.75, 0.71, 1.07, 1.21)

    init {
        for (i in BASS.indices) BASS[i].level *= TRIM_BASS.getOrElse(i) { 1.0 }
        for (i in LEAD.indices) LEAD[i].level *= TRIM_LEAD.getOrElse(i) { 1.0 }
        for (i in PAD.indices) PAD[i].level *= TRIM_PAD.getOrElse(i) { 1.0 }
    }

    fun bass(i: Int) = BASS[i.coerceIn(0, BASS.size - 1)]
    fun lead(i: Int) = LEAD[i.coerceIn(0, LEAD.size - 1)]
    fun pad(i: Int) = PAD[i.coerceIn(0, PAD.size - 1)]
}
