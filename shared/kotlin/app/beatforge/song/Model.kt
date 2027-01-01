package app.beatforge.song

import app.beatforge.sound.DrumSounds
import app.beatforge.sound.Patch
import app.beatforge.sound.Plugins

/*
 * Das Datenmodell:
 *   Song -> Spuren -> Bausteine (Clips) mit Noten
 *                  -> Platzierungen: welcher Baustein ab welchem Takt wie lange spielt
 *        -> Teile (Intro, Drop …) als Beschriftung der Zeitachse
 *
 * Zeit wird in Ticks gezählt: 96 je Viertel, 24 je Sechzehntel, 384 je Takt (4/4).
 */
const val STEP = 24
const val BEAT = 96
const val BAR = 384

class Note(@JvmField var start: Int, @JvmField var len: Int, @JvmField var pitch: Int, @JvmField var vel: Float) {
    fun copy() = Note(start, len, pitch, vel)
}

/** Verlauf (Automation) eines Werts. In Bausteinen ein Wert je Sechzehntel, auf der Songspur einer je Viertel. */
class Lane(val param: Int, val pad: Int, @JvmField var v: FloatArray) {
    fun copy() = Lane(param, pad, v.copyOf())

    companion object {
        const val VOL = 0
        const val FILTER = 1
        const val REV = 2
        const val DEL = 3
        const val PAN = 4
        const val DRIVE = 5
        val NAMES = arrayOf("Lautstärke", "Filter", "Hall", "Echo", "Panorama", "Verzerrung")
        val MIN = floatArrayOf(0f, -1f, 0f, 0f, -1f, 0f)
        /** Wert, bei dem der Verlauf nichts verändert. */
        val NEUTRAL = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f)
    }
}

class Clip(@JvmField val id: Int, @JvmField var name: String, @JvmField var bars: Int) {
    @JvmField var notes: ArrayList<Note> = ArrayList()
    @JvmField var lanes: ArrayList<Lane> = ArrayList()
    /** Nur Gesang: Dateiname der Aufnahme. */
    @JvmField var audio: String? = null

    val ticks: Int get() = bars * BAR
    fun copy(newId: Int, newName: String = name) = Clip(newId, newName, bars).also { c ->
        c.notes = ArrayList(notes.map { it.copy() }); c.lanes = ArrayList(lanes.map { it.copy() }); c.audio = audio
    }
    fun lane(param: Int, pad: Int): Lane? = lanes.firstOrNull { it.param == param && it.pad == pad }
    fun laneOrNew(param: Int, pad: Int): Lane = lane(param, pad) ?: Lane(param, pad, FloatArray(bars * 16) { Lane.NEUTRAL[param] }).also { lanes.add(it) }

    /** Länge ändern; beim Verlängern wird der Inhalt wiederholt. */
    fun resize(newBars: Int, repeat: Boolean = true) {
        if (newBars == bars) return
        val old = ticks; val nt = newBars * BAR
        if (newBars < bars) notes.removeAll { it.start >= nt }
        else if (repeat && old > 0) {
            val src = notes.map { it.copy() }
            var off = old
            while (off < nt) { for (n in src) if (n.start + off < nt) notes.add(Note(n.start + off, n.len, n.pitch, n.vel)); off += old }
        }
        for (n in notes) if (n.start + n.len > nt) n.len = nt - n.start
        for (l in lanes) { val o = l.v; l.v = FloatArray(newBars * 16) { if (o.isEmpty()) Lane.NEUTRAL[l.param] else o[it % o.size] } }
        bars = newBars
    }
}

/** Ein Baustein auf der Zeitachse. Ist er länger als der Baustein selbst, wiederholt sich dieser. */
class Place(@JvmField var clip: Int, @JvmField var bar: Int, @JvmField var bars: Int, @JvmField var fadeIn: Int = 0, @JvmField var fadeOut: Int = 0, @JvmField var offset: Int = 0) {
    val end: Int get() = bar + bars
    fun copy() = Place(clip, bar, bars, fadeIn, fadeOut, offset)
}

/** Mischpult-Kanal: gilt für eine ganze Spur oder ein einzelnes Drum-Pad. */
class Strip {
    @Volatile @JvmField var vol = 0.8f
    @Volatile @JvmField var pan = 0f
    /** Filter: unter 0 Tiefpass, über 0 Hochpass. */
    @Volatile @JvmField var filter = 0f
    @Volatile @JvmField var drive = 0f
    @Volatile @JvmField var rev = 0f
    @Volatile @JvmField var del = 0f
    /** Sidechain: wie stark die Kick diese Spur wegdrückt. */
    @Volatile @JvmField var duck = 0f
    @Volatile @JvmField var mute = false
    @Volatile @JvmField var solo = false
    @JvmField val eq = FloatArray(8)
    @JvmField val plug = FloatArray(Plugins.COUNT)

    fun copyFrom(o: Strip) {
        vol = o.vol; pan = o.pan; filter = o.filter; drive = o.drive; rev = o.rev; del = o.del; duck = o.duck; mute = o.mute; solo = o.solo
        o.eq.copyInto(eq); o.plug.copyInto(plug)
    }
    fun copy() = Strip().also { it.copyFrom(this) }
    /** Klangformende Werte übernehmen, Lautstärke, Panorama und Schalter behalten. */
    fun copySound(o: Strip) {
        filter = o.filter; drive = o.drive; rev = o.rev; del = o.del
        o.eq.copyInto(eq); o.plug.copyInto(plug)
    }
}

class Pad(@Volatile @JvmField var sound: Int) {
    @Volatile @JvmField var tune = 0f        // Halbtöne
    @Volatile @JvmField var decay = 0f       // -1 kurz … 0 normal … 1 lang
    @JvmField val strip = Strip()
    val name: String get() = DrumSounds.get(sound).name
    fun copy() = Pad(sound).also { it.tune = tune; it.decay = decay; it.strip.copyFrom(strip) }
}

/** Stimmen-Modulator einer Gesangsspur. */
class VoiceFx {
    @Volatile @JvmField var pitch = 0f       // Halbtöne
    @Volatile @JvmField var harmony = 0      // zweite Stimme in Halbtönen, 0 = aus
    @Volatile @JvmField var robot = 0f
    @Volatile @JvmField var phone = 0f
    @Volatile @JvmField var double = 0f      // Doppler: breite, leicht verstimmte Verdopplung
    fun copyFrom(o: VoiceFx) { pitch = o.pitch; harmony = o.harmony; robot = o.robot; phone = o.phone; double = o.double }
}

enum class Kind { DRUMS, SYNTH, AUDIO }

/** Aufgabe einer Spur – danach richten sich Würfeln, Tonlage und Aufbau-Vorschläge. */
enum class Role(val label: String, val kind: Kind) {
    DRUMS("Drums", Kind.DRUMS), BASS("Bass", Kind.SYNTH), CHORDS("Akkorde", Kind.SYNTH), LEAD("Melodie", Kind.SYNTH),
    ARP("Arpeggio", Kind.SYNTH), FX("Übergänge", Kind.DRUMS), VOCAL("Gesang", Kind.AUDIO)
}

class Track(@JvmField val id: Int, @JvmField var role: Role, @JvmField var name: String, @JvmField var color: Int) {
    val kind: Kind get() = role.kind
    @JvmField val strip = Strip()
    @Volatile @JvmField var patch: Patch = Patch("Init")
    @JvmField val pads: Array<Pad> = if (role.kind == Kind.DRUMS) Array(PADS) { Pad(0) } else emptyArray()
    @JvmField val voice = VoiceFx()
    @JvmField var clips: ArrayList<Clip> = ArrayList()
    @JvmField var places: ArrayList<Place> = ArrayList()
    /** Verläufe über den ganzen Song, ein Wert je Viertel. */
    @JvmField var auto: ArrayList<Lane> = ArrayList()

    fun clip(id: Int): Clip? = clips.firstOrNull { it.id == id }
    fun nextClipId(): Int = (clips.maxOfOrNull { it.id } ?: 0) + 1
    fun placeAt(bar: Int): Place? = places.firstOrNull { bar >= it.bar && bar < it.end }

    /** Platz schaffen: vorhandene Platzierungen im Bereich kürzen, teilen oder entfernen. */
    fun clearRange(from: Int, to: Int, except: Place? = null) {
        val out = ArrayList<Place>()
        for (p in places) {
            if (p === except || p.end <= from || p.bar >= to) { out.add(p); continue }
            val len = clip(p.clip)?.bars ?: 1
            if (p.bar < from) out.add(Place(p.clip, p.bar, from - p.bar, p.fadeIn, 0, p.offset))
            if (p.end > to) out.add(Place(p.clip, to, p.end - to, 0, p.fadeOut, (p.offset + to - p.bar) % len))
        }
        places = ArrayList(out.sortedBy { it.bar })
    }

    fun put(clip: Int, bar: Int, bars: Int): Place {
        clearRange(bar, bar + bars)
        val p = Place(clip, bar, bars)
        places.add(p); places.sortBy { it.bar }
        return p
    }

    companion object { const val PADS = 8 }
}

/** Beschrifteter Abschnitt der Zeitachse. */
class Part(@JvmField var type: Int, @JvmField var bar: Int, @JvmField var bars: Int) {
    val end: Int get() = bar + bars
    fun copy() = Part(type, bar, bars)

    companion object {
        val NAMES = arrayOf("Intro", "Strophe", "Aufbau", "Drop", "Break", "Refrain", "Outro")
        const val INTRO = 0
        const val VERSE = 1
        const val BUILD = 2
        const val DROP = 3
        const val BREAK = 4
        const val CHORUS = 5
        const val OUTRO = 6
        fun isPeak(t: Int) = t == DROP || t == CHORUS
    }
}

class Song {
    @Volatile @JvmField var name = "Neuer Song"
    @Volatile @JvmField var style: Style = Style.HOUSE
    @Volatile @JvmField var bpm = 124
    @Volatile @JvmField var swing = 0f
    @Volatile @JvmField var root = 9
    @Volatile @JvmField var scale = Theory.MINOR
    /** Akkordfolge: eine Leiterstufe je Takt (0 = Grundton). Bass, Melodie und Arpeggio richten sich danach. */
    @Volatile @JvmField var prog: IntArray = intArrayOf(0, 5, 2, 6)
    /** Lebendigkeit: kleine Schwankungen bei den Drums. */
    @Volatile @JvmField var human = 0.5f
    @Volatile @JvmField var sidechain = true
    @Volatile @JvmField var masterVol = 0.85f
    @Volatile @JvmField var masterComp = 0.35f
    @Volatile @JvmField var room = 0.45f
    @Volatile @JvmField var roomDamp = 0.4f
    /** Echo-Zeit in Sechzehnteln. */
    @Volatile @JvmField var echoSteps = 3
    @Volatile @JvmField var echoFeedback = 0.45f
    @Volatile @JvmField var metronome = false
    @Volatile @JvmField var loopFrom = 0
    @Volatile @JvmField var loopTo = 0
    @Volatile @JvmField var loopOn = false
    /** Ausgleich der Mikrofon-Verzögerung. */
    @Volatile @JvmField var latencyMs = 100
    @Volatile @JvmField var tracks: List<Track> = emptyList()
    @Volatile @JvmField var parts: List<Part> = emptyList()

    val bars: Int get() = maxOf(tracks.maxOfOrNull { t -> t.places.maxOfOrNull { it.end } ?: 0 } ?: 0, 0)
    fun track(id: Int): Track? = tracks.firstOrNull { it.id == id }
    fun nextTrackId(): Int = (tracks.maxOfOrNull { it.id } ?: 0) + 1
    fun partAt(bar: Int): Part? = parts.firstOrNull { bar >= it.bar && bar < it.end }
    fun copy(): Song = Store.decode(Store.encode(this))!!

    companion object { const val MAX_TRACKS = 14; const val MAX_BARS = 400 }
}

enum class Style(val label: String, val bpm: IntRange, val info: String) {
    HOUSE("House", 122..126, "warm, mit Akkorden und Offbeat-Hats"),
    TECH_HOUSE("Tech House", 124..128, "trocken, viel Percussion, kurzer Bass"),
    DEEP_HOUSE("Deep House", 119..123, "weich, E-Piano, viel Raum"),
    PROGRESSIVE("Progressive House", 121..125, "lange Bögen, rollender Bass"),
    MELODIC_HOUSE("Melodic House", 120..124, "gezupfte Melodie über weiten Flächen"),
    TECHNO("Techno", 130..138, "hart, hypnotisch, wenig Harmonie"),
    MELODIC_TECHNO("Melodic Techno", 122..126, "dunkel, großer Melodiebogen"),
    TRANCE("Trance", 134..140, "Supersaws, Arpeggio, großes Break"),
    AMBIENT("Ambient", 70..90, "Flächen ohne festen Beat")
}
