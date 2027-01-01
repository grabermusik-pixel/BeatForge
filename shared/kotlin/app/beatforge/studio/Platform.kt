package app.beatforge.studio

import app.beatforge.engine.Engine
import java.io.File
import java.io.OutputStream

/** Tonausgabe: spielt die Engine über einen eigenen Thread ab. */
interface AudioOut {
    fun start()
    fun stop()
}

/** Mikrofon-Aufnahme (mono, 16 Bit). */
interface MicIn {
    val level: Float
    val seconds: Float
    fun start(): Boolean
    /** Beendet die Aufnahme; die ersten skip Abtastwerte (Einzähler, Verzögerung) werden abgeschnitten. */
    fun stop(skip: Int): ShortArray?
}

/** Alles, was sich zwischen Android und Mac unterscheidet. Der gesamte Rest der App ist gemeinsam. */
interface Platform {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun keys(): Set<String>
    /** Ordner für Songs und Aufnahmen. */
    val filesDir: File
    fun createPlayer(engine: Engine): AudioOut
    fun createRecorder(sampleRate: Int): MicIn
    fun withMicPermission(result: (Boolean) -> Unit)
    /** Schreibt eine WAV-Datei in den Musik-Ordner; gibt ihren Ort zurück oder null bei Fehler. */
    fun exportWav(name: String, write: (OutputStream) -> Unit): String?
    val exportHint: String
    val shareLabel: String
    fun share(location: String)
    /** Mit Maus und Tastatur bedient (Mac). */
    val desktop: Boolean
}
