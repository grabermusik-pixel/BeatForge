package app.beatforge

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
    /** Beendet die Aufnahme; die ersten skip Samples (Einzähler) werden abgeschnitten. */
    fun stop(skip: Int): ShortArray?
}

/**
 * Alles, was sich zwischen Android und Mac unterscheidet: Speichern, Tonausgabe, Mikrofon,
 * Datei-Export und Teilen. Der gesamte Rest der App (Engine, Oberfläche, Logik) ist gemeinsam.
 */
interface Platform {
    fun getString(key: String): String?
    /** value = null löscht den Eintrag. */
    fun putString(key: String, value: String?)
    fun keys(): Set<String>

    /** Ordner für eigene Dateien der App (Gesangsaufnahmen). */
    val filesDir: File

    fun createPlayer(engine: Engine): AudioOut
    fun createRecorder(sampleRate: Int): MicIn

    /** Fragt bei Bedarf nach der Mikrofon-Erlaubnis und meldet das Ergebnis. */
    fun withMicPermission(result: (Boolean) -> Unit)

    /** Schreibt eine WAV-Datei in den Musik-Ordner; gibt ihren Ort zurück oder null bei Fehler. */
    fun exportWav(name: String, write: (OutputStream) -> Unit): String?

    /** Wo exportierte Dateien landen, als Text für die Oberfläche. */
    val exportHint: String
    /** Beschriftung des Knopfs nach dem Export ("Teilen" / "Im Finder zeigen"). */
    val shareLabel: String
    fun share(location: String)
}
