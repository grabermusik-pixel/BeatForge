package app.beatforge

import android.Manifest
import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import app.beatforge.engine.Engine
import app.beatforge.studio.AudioOut
import app.beatforge.studio.MicIn
import app.beatforge.studio.Platform
import app.beatforge.studio.Studio
import java.io.File
import java.io.OutputStream

/** Android-Umsetzung der geräteabhängigen Teile. */
class AndroidPlatform(private val app: Application) : Platform {
    private val prefs = app.getSharedPreferences("beatforge", Context.MODE_PRIVATE)

    /** Wird von der Activity gesetzt: zeigt den System-Dialog für die Mikrofon-Erlaubnis. */
    @Volatile var permissionRequest: (((Boolean) -> Unit) -> Unit)? = null

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String?) {
        if (value == null) prefs.edit().remove(key).apply() else prefs.edit().putString(key, value).apply()
    }

    override fun keys(): Set<String> = prefs.all.keys

    override val filesDir: File get() = app.filesDir

    override fun createPlayer(engine: Engine): AudioOut = AudioPlayer(engine)
    override fun createRecorder(sampleRate: Int): MicIn = VocalRecorder(sampleRate)

    override fun withMicPermission(result: (Boolean) -> Unit) {
        if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            result(true)
            return
        }
        val ask = permissionRequest
        if (ask != null) ask(result) else result(false)
    }

    override fun exportWav(name: String, write: (OutputStream) -> Unit): String? {
        val resolver = app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/BeatForge")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: return null
        return try {
            val stream = resolver.openOutputStream(uri) ?: throw IllegalStateException("kein Stream")
            stream.use { write(it) }
            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            uri.toString()
        } catch (e: Exception) {
            try { resolver.delete(uri, null, null) } catch (e2: Exception) { }
            null
        }
    }

    override val desktop get() = false
    override val exportHint: String get() = "Musik/BeatForge"
    override val shareLabel: String get() = "Teilen"

    override fun share(location: String) {
        try {
            val send = Intent(Intent.ACTION_SEND)
                .setType("audio/x-wav")
                .putExtra(Intent.EXTRA_STREAM, Uri.parse(location))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            app.startActivity(Intent.createChooser(send, "WAV teilen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { }
    }
}

/** Hält den App-Zustand über Drehen und Auf-/Zuklappen hinweg am Leben. */
class VmHolder(app: Application) : AndroidViewModel(app) {
    val platform = AndroidPlatform(app)
    val vm = Studio(platform)

    override fun onCleared() {
        platform.permissionRequest = null
        vm.dispose()
        super.onCleared()
    }
}
