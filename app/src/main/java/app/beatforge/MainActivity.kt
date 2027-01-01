package app.beatforge

import android.Manifest
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.beatforge.ui.App
import app.beatforge.ui.BeatForgeTheme

private val barlow = FontFamily(Font(R.font.barlow_400, FontWeight(400)), Font(R.font.barlow_500, FontWeight(500)), Font(R.font.barlow_600, FontWeight(600)), Font(R.font.barlow_700, FontWeight(700)))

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
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (!vm.back()) moveTaskToBack(true) }
        })
        setContent { BeatForgeTheme(barlow) { App(vm) } }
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
