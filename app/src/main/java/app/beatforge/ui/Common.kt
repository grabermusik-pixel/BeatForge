package app.beatforge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.MainViewModel

/** Einheitliche, eckige Form für alle Schaltflächen und Felder. */
val Corner = RoundedCornerShape(3.dp)

/** Einheitliche Höhe aller Knöpfe und Umschalter. */
val ControlHeight = 40.dp

val Bg = Color(0xFF0F1014)
val Panel = Color(0xFF1A1C22)
val Panel2 = Color(0xFF292C36)
val CellOff = Color(0xFF22252D)
val CellOffAlt = Color(0xFF2D313B)
val Accent = Color(0xFFFFB300)
val Danger = Color(0xFFFF5252)
val TextCol = Color(0xFFECEDEF)
val TextDim = Color(0xFF9097A3)

val TrackColors = listOf(
    Color(0xFFFF7043), Color(0xFFFFCA28), Color(0xFF66BB6A), Color(0xFF26A69A), Color(0xFF29B6F6),
    Color(0xFF7E57C2), Color(0xFFEC407A), Color(0xFF5C6BC0), Color(0xFFBDBDBD)
)

@Composable
fun BeatForgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent, onPrimary = Color.Black, secondary = Accent,
            background = Bg, onBackground = TextCol,
            surface = Panel, onSurface = TextCol,
            surfaceVariant = Panel2, onSurfaceVariant = TextDim
        ),
        content = content
    )
}

/** Runder Knopf / Auswahl-Chip. */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    color: Color = Accent,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier
            .clip(Corner)
            .background(if (selected) color else Panel2)
            .clickable(enabled = enabled, onClick = onClick)
            .height(ControlHeight)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (selected) Color.Black else if (enabled) TextCol else TextDim,
            fontSize = 13.sp, maxLines = 1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/** Waagerecht scrollbare Reihe für Knöpfe (passt so auch auf das schmale Außendisplay). */
@Composable
fun PillRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
fun Dropdown(label: String, items: List<String>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Pill("$label ▾") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEachIndexed { i, s ->
                DropdownMenuItem(text = { Text(s) }, onClick = { open = false; onPick(i) })
            }
        }
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(Corner).background(Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
fun Label(text: String) {
    Text(text, color = TextDim, fontSize = 12.sp)
}

@Composable
fun Title(text: String) {
    Text(text, color = TextCol, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

/** Schieberegler mit Beschriftung; merkt sich vor dem Ziehen den Zustand für "Rückgängig". */
@Composable
fun ParamSlider(
    vm: MainViewModel,
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    steps: Int = 0,
    onChange: (Float) -> Unit
) {
    var dragging by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(96.dp), color = TextCol, fontSize = 13.sp, maxLines = 1)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = {
                if (!dragging) { dragging = true; vm.snapshot() }
                onChange(it)
                vm.changed()
            },
            onValueChangeFinished = { dragging = false },
            valueRange = range,
            steps = steps,
            modifier = Modifier.weight(1f)
        )
        Text(valueText, Modifier.width(56.dp), color = TextDim, fontSize = 12.sp, textAlign = TextAlign.End, maxLines = 1)
    }
}

/**
 * Raster mit 16 Spalten. value: 0 = leer, 1 = normal, 2 = betont.
 * version sorgt dafür, dass nach jeder Projektänderung neu gezeichnet wird.
 */
@Composable
fun StepGrid(
    rows: Int,
    rowHeight: Dp,
    playCol: Int,
    color: Color,
    version: Int,
    modifier: Modifier = Modifier,
    value: (row: Int, col: Int) -> Int,
    onDragStart: (row: Int, col: Int) -> Unit = { _, _ -> },
    onDragOver: (row: Int, col: Int) -> Unit = { _, _ -> },
    onTap: (row: Int, col: Int) -> Unit
) {
    val tap by rememberUpdatedState(onTap)
    val dragStart by rememberUpdatedState(onDragStart)
    val dragOver by rememberUpdatedState(onDragOver)
    Canvas(
        modifier
            .height(rowHeight * rows)
            .pointerInput(rows) {
                detectTapGestures { off ->
                    val col = (off.x / (size.width / 16f)).toInt().coerceIn(0, 15)
                    val row = (off.y / (size.height / rows.toFloat())).toInt().coerceIn(0, rows - 1)
                    tap(row, col)
                }
            }
            .pointerInput(rows) {
                // waagerecht wischen = mehrere Felder in einem Zug setzen (senkrecht scrollt weiter die Seite)
                var lastCol = -1
                var dragRow = 0
                detectHorizontalDragGestures(
                    onDragStart = { off ->
                        lastCol = (off.x / (size.width / 16f)).toInt().coerceIn(0, 15)
                        dragRow = (off.y / (size.height / rows.toFloat())).toInt().coerceIn(0, rows - 1)
                        dragStart(dragRow, lastCol)
                    },
                    onHorizontalDrag = { change, _ ->
                        val col = (change.position.x / (size.width / 16f)).toInt().coerceIn(0, 15)
                        if (col != lastCol) {
                            // übersprungene Felder mitnehmen
                            val step = if (col > lastCol) 1 else -1
                            var c = lastCol + step
                            while (true) { dragOver(dragRow, c); if (c == col) break; c += step }
                            lastCol = col
                        }
                    }
                )
            }
    ) {
        if (version < 0) return@Canvas
        val cw = size.width / 16f
        val ch = size.height / rows
        val gap = 1.5f
        val rad = CornerRadius(5f, 5f)
        for (r in 0 until rows) {
            for (c in 0 until 16) {
                val v = value(r, c)
                val base = when {
                    v >= 2 -> color
                    v == 1 -> color.copy(alpha = 0.5f)
                    (c / 4) % 2 == 0 -> CellOff
                    else -> CellOffAlt
                }
                drawRoundRect(base, Offset(c * cw + gap, r * ch + gap), Size(cw - 2 * gap, ch - 2 * gap), rad)
            }
        }
        if (playCol in 0..15) {
            drawRect(Color.White.copy(alpha = 0.16f), Offset(playCol * cw, 0f), Size(cw, size.height))
        }
    }
}

/**
 * Seitenaufbau: auf breiten Displays (aufgeklapptes Fold, Tablet) zwei Spalten nebeneinander,
 * auf schmalen eine Spalte untereinander. Jede Spalte scrollt für sich.
 */
@Composable
fun Panes(
    wide: Boolean,
    leftWeight: Float = 1f,
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit
) {
    if (wide) {
        Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.weight(leftWeight).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = left
            )
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = right
            )
        }
    } else {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            left()
            right()
        }
    }
}

/** Zusammengehörige Umschalter als ein Block ohne Lücken (z. B. Loop | Song). */
@Composable
fun Segment(options: List<String>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    Row(modifier.clip(Corner).background(Panel2)) {
        options.forEachIndexed { i, name ->
            Box(
                Modifier.height(ControlHeight).background(if (i == selected) Accent else Panel2).clickable { onPick(i) }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    name, color = if (i == selected) Color.Black else TextCol, fontSize = 13.sp, maxLines = 1,
                    fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

/** Führt am Ende eines Reiters zum nächsten Arbeitsschritt. */
@Composable
fun NextStep(text: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(Corner).background(Panel2).clickable(onClick = onClick).padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text("$text  →", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

fun formatTime(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
