package app.beatforge.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.beatforge.studio.Sheet
import app.beatforge.studio.Studio
import app.beatforge.ui.App
import app.beatforge.ui.BeatForgeTheme
import java.awt.Dimension

val barlow = FontFamily(Font("barlow_400.ttf", FontWeight(400)), Font("barlow_500.ttf", FontWeight(500)), Font("barlow_600.ttf", FontWeight(600)), Font("barlow_700.ttf", FontWeight(700)))

/** Tasten der mittleren Reihe spielen die Tonart, wie die Tastatur auf dem Bildschirm. */
private val ROW = listOf(Key.A, Key.S, Key.D, Key.F, Key.G, Key.H, Key.J, Key.K, Key.L, Key.Semicolon, Key.Apostrophe)

fun main() = application {
    val vm = remember { Studio(DesktopPlatform()) }
    val quit = { vm.onBackground(); vm.dispose(); exitApplication() }
    Window(
        onCloseRequest = quit, title = "BeatForge", state = rememberWindowState(size = DpSize(1360.dp, 880.dp)),
        onKeyEvent = { e ->
            val cmd = e.isMetaPressed || e.isCtrlPressed; val down = e.type == KeyEventType.KeyDown
            val i = ROW.indexOf(e.key)
            when {
                vm.sheet is Sheet.Name -> false
                e.key == Key.Escape -> { if (down && vm.progress == null) vm.sheet = null; true }
                vm.sheet != null -> false
                e.key == Key.Spacebar -> { if (down) { if (vm.previewTrack >= 0) vm.stopPreview() else vm.togglePlay() }; true }
                cmd && e.key == Key.Z -> { if (down) { if (e.isShiftPressed) vm.redo() else vm.undo() }; true }
                cmd && e.key == Key.D -> { if (down) vm.duplicatePlace(); true }
                e.key == Key.Backspace || e.key == Key.Delete -> { if (down) vm.deletePlace(); true }
                !cmd && i >= 0 -> { val k = vm.rowKey(i); if (k >= 0) { if (down) { if (k !in vm.pressed) vm.keyDown(k) } else vm.keyUp(k) }; true }
                else -> false
            }
        }
    ) {
        window.minimumSize = Dimension(900, 620)
        LaunchedEffect(Unit) { vm.onForeground() }
        BeatForgeTheme(barlow) { App(vm) }
    }
}
