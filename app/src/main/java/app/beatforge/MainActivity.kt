package app.beatforge

import android.Manifest
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import app.beatforge.ui.App
import app.beatforge.ui.BeatForgeTheme

class MainActivity : ComponentActivity() {
    private val holder: VmHolder by viewModels()
    private var pendingPermission: ((Boolean) -> Unit)? = null

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingPermission?.invoke(granted)
        pendingPermission = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC
        holder.platform.permissionRequest = { callback ->
            pendingPermission = callback
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        val vm = holder.vm
        setContent { BeatForgeTheme { App(vm) } }
    }

    override fun onStart() {
        super.onStart()
        holder.vm.onForeground()
    }

    override fun onStop() {
        holder.vm.onBackground()
        super.onStop()
    }

    override fun onDestroy() {
        holder.platform.permissionRequest = null
        super.onDestroy()
    }
}
