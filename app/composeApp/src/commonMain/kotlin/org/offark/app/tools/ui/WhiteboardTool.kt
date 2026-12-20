package org.offark.app.tools.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.SecurePlanStore
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.nowMillis
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.MaxBrightness
import org.offark.app.tools.WbAction
import org.offark.app.tools.WbBackground
import org.offark.app.tools.WbLabel
import org.offark.app.tools.WbTool
import org.offark.app.tools.snapLine
import org.offark.app.tools.WbSaved
import org.offark.app.tools.WbSizes
import org.offark.app.tools.WbStroke
import org.offark.app.tools.Whiteboard
import org.offark.app.tools.cleanSharedPngs
import org.offark.app.tools.encodePng
import org.offark.app.tools.exportSizeDp
import org.offark.app.tools.rememberPngSharer
import org.offark.app.tools.visibleOf
import org.offark.app.tools.wbPngName
import org.offark.app.tools.farEnough
import org.offark.app.tools.rememberPngSaver
import org.offark.app.ui.AppTheme
import org.offark.app.ui.LocalAppTheme
import org.offark.app.ui.appScope

// ---------------------------------------------------------------------------
// Colours
// ---------------------------------------------------------------------------

/** Paper, grid and the five inks for one theme. Ink 0 is the theme's text colour. */
private class WbPalette(val paper: Color, val grid: Color, val mark: Color, val inks: List<Color>)

private val LightPalette = WbPalette(
    Color.White, Color(0xFFD5E3E5), Color(0xFF4A5A63),
    listOf(Color(0xFF14212B), Color(0xFFC62828), Color(0xFF1E5BB8), Color(0xFF2E7D32), Color(0xFFC77F12)),
)
private val DarkPalette = WbPalette(
    Color(0xFF172126), Color(0xFF2B3B42), Color(0xFFA7B6BA),
    listOf(Color(0xFFEDF2F2), Color(0xFFFF6B6B), Color(0xFF7FB2FF), Color(0xFF5BC27A), Color(0xFFF2B84B)),
)
/** Night mode keeps everything red; the inks differ in brightness only. */
private val NightPalette = WbPalette(
    Color.Black, Color(0xFF3A0E0A), Color(0xFFD9544A),
    listOf(Color(0xFFFF6B5E), Color(0xFFFF2A1A), Color(0xFF9E2E26), Color(0xFFD9544A), Color(0xFFFFA48F)),
)

private val inkNames = listOf(Res.string.wb_color_ink, Res.string.wb_color_red, Res.string.wb_color_blue, Res.string.wb_color_green, Res.string.wb_color_amber)
private val sizeNames = listOf(Res.string.wb_size_thin, Res.string.wb_size_mid, Res.string.wb_size_thick)

@Composable
private fun wbPalette() = when (LocalAppTheme.current) {
    AppTheme.LIGHT -> LightPalette
    AppTheme.DARK -> DarkPalette
    AppTheme.NIGHT -> NightPalette
}

// ---------------------------------------------------------------------------
// Drawing
// ---------------------------------------------------------------------------

/** Labels use the app font (Atkinson), bold, in the label's ink and size. */
private fun labelStyle(base: TextStyle, l: WbLabel, pal: WbPalette) = base.copy(
    color = pal.inks.getOrElse(l.color) { pal.inks[0] },
    fontSize = WbSizes.labels.getOrElse(l.size) { WbSizes.labels[0] }.sp,
    lineHeight = (WbSizes.labels.getOrElse(l.size) { WbSizes.labels[0] } * 1.2f).sp,
    fontWeight = FontWeight.Bold,
)

/** Paper + background template, then strokes and labels in their own layer (so the eraser only clears ink). */
private fun DrawScope.drawBoard(items: List<WbAction>, live: WbStroke?, bg: WbBackground, pal: WbPalette, tm: TextMeasurer, base: TextStyle) {
    drawRect(pal.paper)
    when (bg) {
        WbBackground.PLAIN -> Unit
        WbBackground.GRID -> drawGrid(24.dp.toPx(), pal.grid)
        WbBackground.MAP -> drawMapTemplate(pal, tm)
    }
    val d = density
    drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), Paint()) }
    for (a in items) when (a) {
        is WbAction.Draw -> scale(d, pivot = Offset.Zero) { drawStroke(a.stroke, pal) }
        is WbAction.Text -> drawText(tm.measure(a.label.text, labelStyle(base, a.label, pal)), topLeft = Offset(a.label.x * d, a.label.y * d))
        WbAction.Clear -> Unit
    }
    if (live != null) scale(d, pivot = Offset.Zero) { drawStroke(live, pal) }
    drawIntoCanvas { it.restore() }
}

private fun DrawScope.drawStroke(s: WbStroke, pal: WbPalette) {
    drawPath(
        s.path,
        color = if (s.eraser) Color.Black else pal.inks.getOrElse(s.color) { pal.inks[0] },
        style = Stroke(width = s.width, cap = StrokeCap.Round, join = StrokeJoin.Round),
        blendMode = if (s.eraser) BlendMode.Clear else BlendMode.SrcOver,
    )
}

private fun DrawScope.drawGrid(step: Float, color: Color, width: Float = 1f) {
    var x = step
    while (x < size.width) { drawLine(color, Offset(x, 0f), Offset(x, size.height), width); x += step }
    var y = step
    while (y < size.height) { drawLine(color, Offset(0f, y), Offset(size.width, y), width); y += step }
}

/** "Croquis": light grid, north arrow (top end) and an empty scale bar (bottom start) to fill in by hand. */
private fun DrawScope.drawMapTemplate(pal: WbPalette, tm: TextMeasurer) {
    drawGrid(40.dp.toPx(), pal.grid.copy(alpha = 0.7f))
    val u = 1.dp.toPx()
    val style = TextStyle(color = pal.mark, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    // North arrow
    val cx = size.width - 36 * u
    val top = 34 * u
    val arrow = Path().apply {
        moveTo(cx, top); lineTo(cx + 9 * u, top + 26 * u); lineTo(cx, top + 20 * u); lineTo(cx - 9 * u, top + 26 * u); close()
    }
    drawPath(arrow, pal.mark)
    drawLine(pal.mark, Offset(cx, top + 20 * u), Offset(cx, top + 44 * u), 2 * u)
    val n = tm.measure("N", style)
    drawText(n, topLeft = Offset(cx - n.size.width / 2f, top - n.size.height - 2 * u))
    // Scale bar: 0 |____|____| … m
    val x0 = 20 * u
    val y0 = size.height - 28 * u
    val seg = 40 * u
    drawRect(pal.mark, Offset(x0, y0 - 3 * u), Size(seg, 6 * u))
    drawRect(pal.mark, Offset(x0 + seg, y0 - 3 * u), Size(seg, 6 * u), style = Stroke(1.5f * u))
    for (i in 0..2) drawLine(pal.mark, Offset(x0 + i * seg, y0 - 8 * u), Offset(x0 + i * seg, y0 + 3 * u), 1.5f * u)
    val small = style.copy(fontSize = 12.sp)
    val zero = tm.measure("0", small)
    drawText(zero, topLeft = Offset(x0 - zero.size.width / 2f, y0 - 10 * u - zero.size.height))
    val m = tm.measure("… m", small)
    drawText(m, topLeft = Offset(x0 + 2 * seg - m.size.width / 2f, y0 - 10 * u - m.size.height))
}

/** Renders the visible drawing on white (light palette), at the size it has on screen. */
private fun renderPng(size: IntSize, density: Density, tm: TextMeasurer, base: TextStyle): ByteArray? =
    renderPng(size, density, tm, base, Whiteboard.visible(), Whiteboard.background)

private fun renderPng(size: IntSize, density: Density, tm: TextMeasurer, base: TextStyle, items: List<WbAction>, bg: WbBackground): ByteArray? {
    if (size.width <= 0 || size.height <= 0) return null
    val bmp = ImageBitmap(size.width, size.height)
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(bmp), Size(size.width.toFloat(), size.height.toFloat())) {
        drawBoard(items, null, bg, LightPalette, tm, base)
    }
    return encodePng(bmp)
}

/**
 * Renders a saved copy (decrypted only in memory) at least as big as the board on screen ([screen], px)
 * and big enough for all of its strokes and labels.
 */
private fun renderSavedPng(bg: WbBackground, items: List<WbAction>, screen: IntSize, density: Density, tm: TextMeasurer, base: TextStyle): ByteArray? {
    val d = density.density
    val visible = visibleOf(items)
    val minW = if (screen.width > 0) screen.width / d else 360f
    val minH = if (screen.height > 0) screen.height / d else 480f
    val (w, h) = exportSizeDp(visible, minW, minH, { l -> tm.measure(l.text, labelStyle(base, l, LightPalette)).size.let { it.width / d to it.height / d } })
    return renderPng(IntSize((w * d).toInt(), (h * d).toInt()), density, tm, base, visible, bg)
}

/**
 * The drawing surface. Pen and eraser: one finger draws; a second finger cancels the stroke in progress
 * (no stray lines from a palm). Points closer than 1.5 dp are skipped. Line: drag from start to end, with
 * a live preview, snapped to 0/45/90° when close. Text: a tap asks for a label ([onTextAt], in dp);
 * dragging any label moves it.
 */
@Composable
private fun BoardCanvas(modifier: Modifier = Modifier, onSize: (IntSize) -> Unit = {}, onTextAt: (Float, Float) -> Unit = { _, _ -> }) {
    val pal = wbPalette()
    val tm = rememberTextMeasurer()
    val base = MaterialTheme.typography.bodyLarge
    var live by remember { mutableStateOf<WbStroke?>(null) }
    val hint = stringResource(Res.string.wb_empty_hint)
    val onText by rememberUpdatedState(onTextAt)
    Box(
        modifier.clipToBounds().onSizeChanged(onSize).semantics { contentDescription = hint }
            .pointerInput(pal, base) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val d = density
                    val x0 = down.position.x / d; val y0 = down.position.y / d
                    down.consume()
                    val tool = Whiteboard.tool
                    if (tool == WbTool.TEXT) {
                        // Any visible label can be dragged (the top-most one under the finger).
                        val hit = Whiteboard.labelAt(x0, y0) { l -> tm.measure(l.text, labelStyle(base, l, pal)).size.let { it.width / d to it.height / d } }
                        val m = Whiteboard.labelOf(hit)
                        var moved = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            if (ch != null && ch.pressed) {
                                val x = ch.position.x / d; val y = ch.position.y / d
                                if (!moved && farEnough(x0, y0, x, y, 6f)) moved = true
                                if (m != null && moved) Whiteboard.moveLabel(hit, m.x + x - x0, m.y + y - y0)
                                ch.consume()
                            }
                            if (ev.changes.none { it.pressed }) break
                        }
                        if (!moved) onText(x0, y0)
                        return@awaitEachGesture
                    }
                    val eraser = tool == WbTool.ERASER
                    val line = tool == WbTool.LINE
                    val width = if (eraser) WbSizes.ERASER else WbSizes.pens[Whiteboard.size.coerceIn(0, 2)]
                    val color = Whiteboard.color
                    val pts = ArrayList<Float>()
                    pts += x0; pts += y0
                    if (line) { pts += x0; pts += y0 }
                    fun snapshot() = WbStroke(color, width, eraser, pts.toFloatArray())
                    live = snapshot()
                    var cancelled = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.changes.count { it.pressed } > 1) { cancelled = true; live = null }
                        val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (!cancelled && ch != null && ch.pressed) {
                            val x = ch.position.x / d; val y = ch.position.y / d
                            if (line) {
                                val (ex, ey) = snapLine(x0, y0, x, y)
                                pts[2] = ex; pts[3] = ey; live = snapshot()
                            } else if (farEnough(pts[pts.size - 2], pts[pts.size - 1], x, y, 1.5f)) {
                                pts += x; pts += y; live = snapshot()
                            }
                            ch.consume()
                        }
                        if (ev.changes.none { it.pressed }) break
                    }
                    if (!cancelled) Whiteboard.add(snapshot())
                    live = null
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            Whiteboard.version // redraw on every change
            drawBoard(Whiteboard.visible(), live, Whiteboard.background, pal, tm, base)
        }
        if (Whiteboard.isEmpty && live == null) Text(
            hint, style = MaterialTheme.typography.titleMedium,
            color = pal.mark.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.Center),
        )
    }
}

/** [BoardCanvas] plus the "add text" dialog of the Text tool. [onPlaced] runs after a label is added. */
@Composable
private fun BoardWithText(modifier: Modifier = Modifier, onSize: (IntSize) -> Unit = {}, onPlaced: () -> Unit = {}) {
    var textAt by remember { mutableStateOf<Offset?>(null) }
    BoardCanvas(modifier, onSize, onTextAt = { x, y -> textAt = Offset(x, y) })
    textAt?.let { p ->
        TextLabelDialog(
            onAdd = { text ->
                val sz = Whiteboard.labelSize.coerceIn(0, 1)
                // The tap is the middle of the first line's left edge.
                Whiteboard.addLabel(WbLabel(p.x, p.y - WbSizes.labels[sz] * 0.6f, text, Whiteboard.color, sz))
                textAt = null
                onPlaced()
            },
            onDismiss = { textAt = null },
        )
    }
}

@Composable
private fun TextLabelDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(Res.drawable.ic_type), null, modifier = Modifier.size(28.dp)) },
        title = { Text(stringResource(Res.string.wb_text_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.replace('\n', ' ').take(60) }, singleLine = true,
                    label = { Text(stringResource(Res.string.wb_text_hint)) }, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Res.string.wb_text_small, Res.string.wb_text_medium).forEachIndexed { i, label ->
                        FilterChip(
                            selected = Whiteboard.labelSize == i, onClick = { Whiteboard.labelSize = i },
                            label = { Text(stringResource(label), fontSize = if (i == 0) 14.sp else 18.sp) },
                            modifier = Modifier.heightIn(min = 44.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { Button(enabled = text.isNotBlank(), onClick = { onAdd(text.trim()) }) { Text(stringResource(Res.string.wb_add)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

// ---------------------------------------------------------------------------
// Screen
// ---------------------------------------------------------------------------

/**
 * Pizarra (F31j). [signText] comes from the deep link `tool:pizarra?cartel=...` and opens sign mode;
 * [openId] from `tool:pizarra?abrir=<id>` (the list in "Mi plan") opens that saved copy.
 */
@Composable
fun WhiteboardTool(signText: String? = null, openId: String? = null, onSendQr: () -> Unit = {}) {
    val lang = AppSettings.effectiveLanguage
    val density = LocalDensity.current
    val tm = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var confirmClear by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    var signSetup by remember { mutableStateOf(false) }
    var signShown by remember { mutableStateOf(false) }
    var savedDialog by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var openAsk by remember { mutableStateOf<WbSaved?>(null) }

    val receivedOk = stringResource(Res.string.wb_received)
    val receivedBad = stringResource(Res.string.wb_received_bad)
    // Restore after process death; autosave (debounced) and once more when leaving.
    var restored by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        cleanSharedPngs() // temporary images of earlier shares
        Whiteboard.loadOnce(); restored = true
        if (!signText.isNullOrBlank()) { Whiteboard.signText = signText; signShown = true }
        if (!openId.isNullOrBlank()) Whiteboard.savedById(openId)?.let { item ->
            // Same rule as the "Saved whiteboards" list: ask before replacing a drawing in progress.
            if (Whiteboard.isEmpty) Whiteboard.open(item) else openAsk = item
        }
        org.offark.app.qrfile.QrFileHandoff.drawing?.let { text ->
            org.offark.app.qrfile.QrFileHandoff.drawing = null
            if (!Whiteboard.isEmpty) Whiteboard.saveCopy(formatDateTime(nowMillis(), lang))
            message = if (Whiteboard.openText(text)) receivedOk else receivedBad
        }
    }
    val v = Whiteboard.version
    var savedVersion by remember { mutableStateOf(-1) }
    LaunchedEffect(v, restored) {
        if (!restored) return@LaunchedEffect
        if (savedVersion == -1) { savedVersion = v; return@LaunchedEffect }
        delay(600)
        val text = Whiteboard.encode(); savedVersion = v
        appScope.launch { Whiteboard.autosave(text) }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (restored && savedVersion != Whiteboard.version) {
                val text = Whiteboard.encode()
                appScope.launch { Whiteboard.autosave(text) }
            }
        }
    }
    LaunchedEffect(message) { if (message != null) { delay(2500); message = null } }

    val pngSaved = stringResource(Res.string.wb_png_saved)
    val pngFailed = stringResource(Res.string.wb_png_failed)
    val nothing = stringResource(Res.string.wb_nothing)
    val dragHint = stringResource(Res.string.wb_text_drag)
    val labelBase = MaterialTheme.typography.bodyLarge
    val savePng = rememberPngSaver { ok -> message = when (ok) { true -> pngSaved; false -> pngFailed; null -> null } }
    val shareFailed = stringResource(Res.string.wb_share_failed)
    val sharePng = rememberPngSharer { ok -> if (!ok) message = shareFailed }
    val shareCurrent: () -> Unit = {
        if (Whiteboard.isEmpty) message = nothing
        else {
            val png = renderPng(canvasSize, density, tm, labelBase)
            if (png == null) message = shareFailed
            else sharePng(wbPngName(formatDateTime(nowMillis(), lang)), png)
        }
    }
    // A saved copy is decrypted in memory only now, because the user tapped "share" on it.
    val shareSaved: (WbSaved) -> Unit = { item ->
        scope.launch {
            val png = Whiteboard.read(item)?.let { (bg, list) -> renderSavedPng(bg, list, canvasSize, density, tm, labelBase) }
            if (png == null) message = shareFailed else sharePng(wbPngName(item.name), png)
        }
    }

    Column(Modifier.fillMaxSize()) {
        PenBar(onFullscreen = { fullscreen = true })
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        ) {
            BoardWithText(Modifier.fillMaxSize(), onSize = { canvasSize = it }, onPlaced = { message = dragHint })
            message?.let { m ->
                Surface(
                    color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shape = RoundedCornerShape(10.dp), modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                ) { Text(m, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
            }
        }
        ActionBar(
            onClear = { confirmClear = true },
            onSign = { signSetup = true },
            onSavePng = {
                if (Whiteboard.isEmpty) message = nothing
                else {
                    val png = renderPng(canvasSize, density, tm, labelBase)
                    if (png == null) message = pngFailed
                    else savePng("pizarra-" + formatDateTime(nowMillis(), lang).replace(Regex("[^0-9A-Za-z]+"), "-").trim('-') + ".png", png)
                }
            },
            onShare = shareCurrent,
            onQr = {
                if (Whiteboard.isEmpty) message = nothing
                else {
                    org.offark.app.qrfile.QrFileHandoff.pending =
                        ("pizarra-" + formatDateTime(nowMillis(), lang).replace(Regex("[^0-9A-Za-z]+"), "-").trim('-') + org.offark.app.qrfile.QrFileHandoff.DRAWING_SUFFIX) to Whiteboard.encode().encodeToByteArray()
                    onSendQr()
                }
            },
            onSaved = { savedDialog = true },
        )
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        icon = { Icon(painterResource(Res.drawable.ic_trash), null, modifier = Modifier.size(28.dp)) },
        title = { Text(stringResource(Res.string.wb_clear_q)) },
        text = { Text(stringResource(Res.string.wb_clear_text), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { Button(onClick = { Whiteboard.clear(); confirmClear = false }) { Text(stringResource(Res.string.wb_clear_ok)) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(Res.string.cancel)) } },
    )
    if (fullscreen) FullscreenBoard { fullscreen = false }
    if (signSetup) SignSetupDialog(onShow = { signSetup = false; signShown = true }, onDismiss = { signSetup = false })
    if (signShown) SignFullScreen(Whiteboard.signText) { signShown = false }
    if (savedDialog) SavedDialog(lang, onMessage = { message = it }, onShare = shareSaved, onDismiss = { savedDialog = false })
    openAsk?.let { item ->
        AlertDialog(
            onDismissRequest = { openAsk = null },
            text = { Text(stringResource(Res.string.wb_open_q, item.name), style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { Button(onClick = { openAsk = null; scope.launch { Whiteboard.open(item) } }) { Text(stringResource(Res.string.wb_open)) } },
            dismissButton = { TextButton(onClick = { openAsk = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

private val toolChoices = listOf(
    Triple(WbTool.PEN, Res.drawable.ic_pencil, Res.string.wb_pen),
    Triple(WbTool.LINE, Res.drawable.ic_line, Res.string.wb_line),
    Triple(WbTool.TEXT, Res.drawable.ic_type, Res.string.wb_text),
    Triple(WbTool.ERASER, Res.drawable.ic_eraser, Res.string.wb_eraser),
)

/** Tool (pen / line / text / eraser, with labels), the five inks, the sizes, and full screen. */
@Composable
private fun PenBar(onFullscreen: () -> Unit) {
    val pal = wbPalette()
    val tool = Whiteboard.tool
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            toolChoices.forEach { (t, icon, label) -> ToolChoice(icon, label, tool == t) { Whiteboard.tool = t } }
            BarDivider()
            pal.inks.forEachIndexed { i, c ->
                val selected = tool != WbTool.ERASER && Whiteboard.color == i
                val name = stringResource(inkNames[i])
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .clickable { Whiteboard.color = i; if (Whiteboard.tool == WbTool.ERASER) Whiteboard.tool = WbTool.PEN }
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(if (selected) 34.dp else 28.dp).clip(CircleShape).background(c)
                            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    )
                }
            }
            BarDivider()
            if (tool == WbTool.TEXT) {
                listOf(Res.string.wb_text_small, Res.string.wb_text_medium).forEachIndexed { i, label ->
                    SizeChoice(stringResource(label), Whiteboard.labelSize == i, { Whiteboard.labelSize = i }) {
                        Text("A", fontSize = if (i == 0) 15.sp else 23.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            } else if (tool != WbTool.ERASER) {
                WbSizes.pens.forEachIndexed { i, w ->
                    SizeChoice(stringResource(sizeNames[i]), Whiteboard.size == i, { Whiteboard.size = i }) {
                        Box(Modifier.size((w + 3).dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface))
                    }
                }
            }
        }
        IconButton(onClick = onFullscreen, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(Res.drawable.ic_maximize), contentDescription = stringResource(Res.string.wb_fullscreen))
        }
    }
}

@Composable
private fun SizeChoice(name: String, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Tool button with its name under the icon (clearer than icons alone). */
@Composable
private fun ToolChoice(icon: DrawableResource, label: StringResource, selected: Boolean, onClick: () -> Unit) {
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.width(58.dp).heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(22.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
    }
}

@Composable
private fun BarDivider() = Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(28.dp).background(MaterialTheme.colorScheme.outlineVariant))

@Composable
private fun ToggleIcon(icon: DrawableResource, label: StringResource, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon), contentDescription = stringResource(label),
            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}


/** Undo, redo, clear, background, sign mode, "more" (image / saved). Icon + short label each. */
@Composable
private fun ActionBar(onClear: () -> Unit, onSign: () -> Unit, onSavePng: () -> Unit, onShare: () -> Unit, onQr: () -> Unit, onSaved: () -> Unit) {
    var bgMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        ActionTile(Res.drawable.ic_undo, Res.string.wb_undo, Modifier.weight(1f), enabled = Whiteboard.canUndo) { Whiteboard.undo() }
        ActionTile(Res.drawable.ic_redo, Res.string.wb_redo, Modifier.weight(1f), enabled = Whiteboard.canRedo) { Whiteboard.redo() }
        ActionTile(Res.drawable.ic_trash, Res.string.wb_clear, Modifier.weight(1f), enabled = !Whiteboard.isEmpty, onClick = onClear)
        Box(Modifier.weight(1f)) {
            ActionTile(Res.drawable.ic_grid, Res.string.wb_bg, Modifier.fillMaxWidth()) { bgMenu = true }
            DropdownMenu(expanded = bgMenu, onDismissRequest = { bgMenu = false }) {
                listOf(
                    WbBackground.PLAIN to Res.string.wb_bg_plain,
                    WbBackground.GRID to Res.string.wb_bg_grid,
                    WbBackground.MAP to Res.string.wb_bg_map,
                ).forEach { (b, label) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(label)) },
                        leadingIcon = { RadioButton(selected = Whiteboard.background == b, onClick = null) },
                        onClick = { Whiteboard.selectBackground(b); bgMenu = false },
                    )
                }
            }
        }
        ActionTile(Res.drawable.ic_monitor, Res.string.wb_sign_short, Modifier.weight(1f), onClick = onSign)
        Box(Modifier.weight(1f)) {
            ActionTile(Res.drawable.ic_save, Res.string.wb_save, Modifier.fillMaxWidth()) { moreMenu = true }
            DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.wb_save_png)) },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_download), null, Modifier.size(22.dp)) },
                    onClick = { moreMenu = false; onSavePng() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.wb_share_png)) },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_share), null, Modifier.size(22.dp)) },
                    onClick = { moreMenu = false; onShare() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.wb_send_qr)) },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_qr), null, Modifier.size(22.dp)) },
                    onClick = { moreMenu = false; onQr() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.wb_saved)) },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_lock), null, Modifier.size(22.dp)) },
                    onClick = { moreMenu = false; onSaved() },
                )
            }
        }
    }
}

@Composable
private fun ActionTile(icon: DrawableResource, label: StringResource, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Column(
        modifier.heightIn(min = 60.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(icon), null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(2.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = color, textAlign = TextAlign.Center, maxLines = 2)
    }
}

// ---------------------------------------------------------------------------
// Full-screen drawing
// ---------------------------------------------------------------------------

@Composable
private fun FullscreenBoard(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize()) {
            BoardWithText(Modifier.fillMaxSize())
            Row(
                // Top start: the north arrow of the "croquis" background sits at the top end.
                Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).padding(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                toolChoices.forEach { (t, icon, label) -> ToggleIcon(icon, label, Whiteboard.tool == t) { Whiteboard.tool = t } }
                IconButton(onClick = { Whiteboard.undo() }, enabled = Whiteboard.canUndo, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(Res.drawable.ic_undo), stringResource(Res.string.wb_undo), Modifier.size(24.dp))
                }
                IconButton(onClick = { Whiteboard.redo() }, enabled = Whiteboard.canRedo, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(Res.drawable.ic_redo), stringResource(Res.string.wb_redo), Modifier.size(24.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.phr_close), Modifier.size(24.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Sign mode ("modo cartel")
// ---------------------------------------------------------------------------

private enum class SignColors(val label: StringResource, val bg: Color, val fg: Color) {
    BLACK_ON_WHITE(Res.string.wb_sign_bw, Color.White, Color.Black),
    WHITE_ON_BLACK(Res.string.wb_sign_wb, Color.Black, Color.White),
    YELLOW_ON_BLACK(Res.string.wb_sign_yb, Color.Black, Color(0xFFFFE000)),
    RED_ON_BLACK(Res.string.wb_sign_rb, Color.Black, Color(0xFFFF3B2F)),
}

/** Chosen colours, kept for the session; night mode starts with red on black. */
private object SignPrefs { var colors: SignColors? = null }

@Composable
private fun signColors() = SignPrefs.colors ?: if (LocalAppTheme.current == AppTheme.NIGHT) SignColors.RED_ON_BLACK else SignColors.BLACK_ON_WHITE

@Composable
private fun SignSetupDialog(onShow: () -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(Whiteboard.signText) }
    var colors by remember { mutableStateOf<SignColors?>(null) }
    val current = colors ?: signColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(Res.drawable.ic_monitor), null, modifier = Modifier.size(28.dp)) },
        title = { Text(stringResource(Res.string.wb_sign)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(300) },
                    label = { Text(stringResource(Res.string.wb_sign_hint)) },
                    textStyle = MaterialTheme.typography.titleLarge,
                    minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(Res.string.wb_sign_colors), style = MaterialTheme.typography.titleSmall)
                SignColors.entries.forEach { c ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { colors = c },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = current == c, onClick = null, modifier = Modifier.padding(horizontal = 6.dp))
                        Box(
                            Modifier.size(width = 40.dp, height = 28.dp).clip(RoundedCornerShape(6.dp)).background(c.bg)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Text("A", color = c.fg, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(c.label), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Text(stringResource(Res.string.wb_sign_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(enabled = text.isNotBlank(), onClick = {
                Whiteboard.signText = text.trim(); colors?.let { SignPrefs.colors = it }; onShow()
            }) { Text(stringResource(Res.string.wb_sign_show)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** The text as big as fits, high contrast, screen kept on; can be turned 180° for someone opposite. */
@Composable
private fun SignFullScreen(text: String, onClose: () -> Unit) {
    val c = signColors()
    var rotated by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        KeepScreenOn()
        if (c != SignColors.RED_ON_BLACK) MaxBrightness()
        Column(Modifier.fillMaxSize().background(c.bg).padding(12.dp)) {
            Box(
                Modifier.weight(1f).fillMaxWidth().graphicsLayer { rotationZ = if (rotated) 180f else 0f },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text,
                    style = MaterialTheme.typography.displayLarge.copy(
                        color = c.fg, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 1.1.em(),
                    ),
                    autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 400.sp, stepSize = 2.sp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            HorizontalDivider(color = c.fg.copy(alpha = 0.25f))
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { rotated = !rotated }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Icon(painterResource(Res.drawable.ic_refresh), null, tint = c.fg, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.phr_rotate), color = c.fg, maxLines = 1)
                }
                OutlinedButton(onClick = onClose, modifier = Modifier.heightIn(min = 52.dp)) {
                    Icon(painterResource(Res.drawable.ic_close), null, tint = c.fg, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.phr_close), color = c.fg)
                }
            }
        }
    }
}

private fun Double.em() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)

// ---------------------------------------------------------------------------
// Saved whiteboards (encrypted, same store as "Mi plan")
// ---------------------------------------------------------------------------

@Composable
private fun SavedDialog(lang: String, onMessage: (String) -> Unit, onShare: (WbSaved) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Whiteboard.loadIndex() }
    val defaultName = stringResource(Res.string.wb_default_name, formatDateTime(nowMillis(), lang))
    // Null until edited: string resources load asynchronously in the browser, so the default is read late.
    var edited by remember { mutableStateOf<String?>(null) }
    val name = edited ?: defaultName
    var confirm by remember { mutableStateOf<Triple<String, StringResource, () -> Unit>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val savedOk = stringResource(Res.string.wb_saved_ok, name.trim())
    val openQ = stringResource(Res.string.wb_open_q, "%s")
    val deleteQ = stringResource(Res.string.wb_delete_q, "%s")

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(Res.drawable.ic_lock), null, modifier = Modifier.size(28.dp)) },
        title = { Text(stringResource(Res.string.wb_saved)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!Whiteboard.isEmpty) {
                    OutlinedTextField(
                        value = name, onValueChange = { edited = it.take(80) }, singleLine = true,
                        label = { Text(stringResource(Res.string.wb_name)) }, modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = !busy && name.isNotBlank(),
                        onClick = {
                            busy = true
                            scope.launch { Whiteboard.saveCopy(name); busy = false; onMessage(savedOk); onDismiss() }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(painterResource(Res.drawable.ic_lock), null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(if (SecurePlanStore.encrypted) Res.string.wb_save_secure else Res.string.wb_save_web))
                    }
                }
                Text(
                    stringResource(if (SecurePlanStore.encrypted) Res.string.wb_secure_note else Res.string.form_web_banner),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                if (Whiteboard.saved.isEmpty()) Text(stringResource(Res.string.wb_saved_empty), style = MaterialTheme.typography.bodyMedium)
                else LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(Whiteboard.saved, key = { it.id }) { item ->
                        SavedRow(item, lang,
                            onOpen = {
                                val go: () -> Unit = { scope.launch { Whiteboard.open(item); onDismiss() } }
                                if (Whiteboard.isEmpty) go() else confirm = Triple(openQ.replace("%s", item.name), Res.string.wb_open, go)
                            },
                            onShare = { onShare(item) },
                            onDelete = {
                                val del: () -> Unit = { scope.launch { Whiteboard.delete(item) } }
                                confirm = Triple(deleteQ.replace("%s", item.name), Res.string.wb_delete, del)
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.phr_close)) } },
    )

    confirm?.let { (q, label, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(q, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { Button(onClick = { confirm = null; action() }) { Text(stringResource(label)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

@Composable
private fun SavedRow(item: WbSaved, lang: String, onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpen).padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(formatDateTime(item.timeMillis, lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onShare, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(Res.drawable.ic_share), stringResource(Res.string.wb_share_png), Modifier.size(22.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(Res.drawable.ic_trash), stringResource(Res.string.wb_delete), Modifier.size(22.dp))
        }
    }
}
