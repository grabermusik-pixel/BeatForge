package app.beatforge.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.beatforge.MainViewModel
import app.beatforge.ui.App
import app.beatforge.ui.BeatForgeTheme

fun main() = application {
    val vm = remember { MainViewModel(DesktopPlatform()) }
    Window(
        onCloseRequest = {
            vm.onBackground()          // Wiedergabe stoppen und Stand speichern
            vm.dispose()
            exitApplication()
        },
        title = "BeatForge",
        state = rememberWindowState(width = 1320.dp, height = 880.dp)
    ) {
        LaunchedEffect(Unit) { vm.onForeground() }
        BeatForgeTheme { App(vm) }
    }
}
