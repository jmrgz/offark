package org.offark.app.tools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import org.offark.app.platform.SecurePlanStore
import org.offark.app.platform.nowMillis
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * "Pizarra" (whiteboard, F31j). Strokes are compact vector data in dp, so the drawing does not depend
 * on the screen density, survives rotation (the activity handles configuration changes itself, and this
 * object outlives the composition) and is cheap to store. The current drawing and the saved ones go to
 * SecurePlanStore (AES-GCM on Android, the same store as "Mi plan"), so "Borrar mis datos" wipes them.
 */

enum class WbBackground(val code: Char) {
    PLAIN('p'), GRID('g'), MAP('m');

    companion object {
        fun of(c: Char?) = entries.firstOrNull { it.code == c } ?: PLAIN
    }
}

/** What a touch on the board does. */
enum class WbTool { PEN, LINE, TEXT, ERASER }

/** Pen sizes in dp; the eraser is wider. Label sizes in sp (small, medium). */
object WbSizes {
    val pens = floatArrayOf(3f, 7f, 14f)
    const val ERASER = 28f
    val labels = floatArrayOf(16f, 24f)
}

/**
 * One finger stroke. [points] are x,y pairs in dp from the canvas top-left corner. [color] is an index
 * into the palette (resolved per theme when drawing). Eraser strokes clear what is under them.
 */
class WbStroke(val color: Int, val width: Float, val eraser: Boolean, val points: FloatArray) {
    val path: Path by lazy { smoothPath(points) }
}

/** A short text placed on the board; ([x], [y]) is its top-left corner in dp, [size] an index into WbSizes.labels. */
data class WbLabel(val x: Float, val y: Float, val text: String, val color: Int, val size: Int)

sealed interface WbAction {
    class Draw(val stroke: WbStroke) : WbAction
    data class Text(val label: WbLabel) : WbAction
    data object Clear : WbAction
}

/**
 * End point of a straight line from (x0, y0): snapped to the nearest multiple of 45° when the drag is
 * within [toleranceDeg] of it (horizontal, vertical, diagonals).
 */
fun snapLine(x0: Float, y0: Float, x1: Float, y1: Float, toleranceDeg: Double = 7.0): Pair<Float, Float> {
    val dx = (x1 - x0).toDouble(); val dy = (y1 - y0).toDouble()
    val len = kotlin.math.sqrt(dx * dx + dy * dy)
    if (len < 1e-3) return x1 to y1
    val a = kotlin.math.atan2(dy, dx)
    val step = kotlin.math.PI / 4
    val snapped = kotlin.math.round(a / step) * step
    if (abs(a - snapped) > toleranceDeg * kotlin.math.PI / 180) return x1 to y1
    return (x0 + len * kotlin.math.cos(snapped)).toFloat() to (y0 + len * kotlin.math.sin(snapped)).toFloat()
}

/**
 * Quadratic smoothing: each input point becomes a control point and the curve goes through the
 * midpoints between consecutive points (no corners, no overshoot).
 */
fun smoothPath(p: FloatArray): Path {
    val path = Path()
    val n = p.size / 2
    if (n == 0) return path
    path.moveTo(p[0], p[1])
    if (n == 1) { path.lineTo(p[0] + 0.01f, p[1]); return path }
    for (i in 1 until n - 1) {
        val x = p[2 * i]; val y = p[2 * i + 1]
        path.quadraticTo(x, y, (x + p[2 * i + 2]) / 2f, (y + p[2 * i + 3]) / 2f)
    }
    path.lineTo(p[2 * n - 2], p[2 * n - 1])
    return path
}

/**
 * Text format, version 1:
 * ```
 * OAWB1 <background code>
 * S <color> <width*10> <eraser 0|1> <x0*2> <y0*2> <dx*2> <dy*2> ...   (half-dp integers, deltas after the first point)
 * T <color> <size> <x*2> <y*2> <text>                                  (label; text to the end of the line)
 * C                                                                     (clear all, undoable)
 * ```
 */
object WbCodec {
    private const val MAGIC = "OAWB1"

    fun encode(background: WbBackground, actions: List<WbAction>): String = buildString {
        append(MAGIC).append(' ').append(background.code)
        for (a in actions) {
            append('\n')
            when (a) {
                WbAction.Clear -> append('C')
                is WbAction.Text -> {
                    val t = a.label
                    append("T ").append(t.color).append(' ').append(t.size).append(' ')
                        .append((t.x * 2).roundToInt()).append(' ').append((t.y * 2).roundToInt()).append(' ')
                        .append(t.text.replace('\n', ' ').replace('\r', ' '))
                }
                is WbAction.Draw -> {
                    val s = a.stroke
                    append("S ").append(s.color).append(' ').append((s.width * 10).roundToInt()).append(' ').append(if (s.eraser) 1 else 0)
                    var px = 0; var py = 0
                    for (i in 0 until s.points.size / 2) {
                        val x = (s.points[2 * i] * 2).roundToInt(); val y = (s.points[2 * i + 1] * 2).roundToInt()
                        append(' ').append(x - px).append(' ').append(y - py)
                        px = x; py = y
                    }
                }
            }
        }
    }

    fun decode(text: String): Pair<WbBackground, List<WbAction>>? {
        val lines = text.split('\n')
        val head = lines.firstOrNull()?.split(' ') ?: return null
        if (head.firstOrNull() != MAGIC) return null
        val bg = WbBackground.of(head.getOrNull(1)?.firstOrNull())
        val out = ArrayList<WbAction>()
        for (l in lines.drop(1)) {
            if (l == "C") { out += WbAction.Clear; continue }
            if (l.startsWith("T ")) {
                val f = l.split(' ', limit = 6)
                if (f.size < 6) continue
                val c = f[1].toIntOrNull() ?: continue; val sz = f[2].toIntOrNull() ?: continue
                val x = f[3].toIntOrNull() ?: continue; val y = f[4].toIntOrNull() ?: continue
                out += WbAction.Text(WbLabel(x / 2f, y / 2f, f[5], c, sz))
                continue
            }
            val f = l.split(' ')
            if (f.size < 4 || f[0] != "S") continue
            val color = f[1].toIntOrNull() ?: continue
            val width = (f[2].toIntOrNull() ?: continue) / 10f
            val nums = f.drop(4).map { it.toIntOrNull() ?: return null }
            if (nums.size % 2 != 0) continue
            val pts = FloatArray(nums.size)
            var x = 0; var y = 0
            for (i in 0 until nums.size / 2) {
                x += nums[2 * i]; y += nums[2 * i + 1]
                pts[2 * i] = x / 2f; pts[2 * i + 1] = y / 2f
            }
            out += WbAction.Draw(WbStroke(color, width, f[3] == "1", pts))
        }
        return bg to out
    }
}

data class WbSaved(val id: String, val name: String, val timeMillis: Long)

/** Drawing state of the Pizarra tool (one per app), with undo/redo and encrypted storage. */
object Whiteboard {
    private const val US = '\u001F'
    private const val CURRENT = "pizarra.current"
    private const val INDEX = "pizarra.index"

    /** Every action since the drawing was started or opened; what is visible is after the last Clear. */
    val actions = mutableStateListOf<WbAction>()
    private val redoStack = ArrayList<WbAction>()
    var background by mutableStateOf(WbBackground.PLAIN)
        private set

    /** Bumped on every change (redraw + autosave). */
    var version by mutableIntStateOf(0)
        private set

    // Tool choices (not saved with the drawing).
    var color by mutableIntStateOf(0)
    var size by mutableIntStateOf(1)
    var tool by mutableStateOf(WbTool.PEN)
    var labelSize by mutableIntStateOf(0)
    var signText by mutableStateOf("")

    var canRedo by mutableStateOf(false)
        private set
    val canUndo get() = actions.isNotEmpty()

    /** Strokes and labels after the last "clear all", in drawing order. */
    fun visible(): List<WbAction> = visibleOf(actions).toList()

    /** Index in [actions] of the top-most visible label under (x, y) dp, or -1. [sizeOf] gives a label's width and height in dp. */
    fun labelAt(x: Float, y: Float, sizeOf: (WbLabel) -> Pair<Float, Float>): Int = labelIndexAt(actions, x, y, sizeOf)

    /** Label at [index] in [actions], if it is one. */
    fun labelOf(index: Int): WbLabel? = (actions.getOrNull(index) as? WbAction.Text)?.label

    /**
     * Moves the label at [index] (any visible label, not only the last one). It is changed in place, with
     * no new undo step: undo still removes the actions made after it, and removes the label itself if it
     * is the last one.
     */
    fun moveLabel(index: Int, x: Float, y: Float) {
        val l = labelOf(index) ?: return
        actions[index] = WbAction.Text(l.copy(x = x, y = y)); changed()
    }

    fun addLabel(label: WbLabel) { if (label.text.isNotBlank()) { actions += WbAction.Text(label); redoStack.clear(); changed() } }

    val isEmpty get() = actions.lastOrNull().let { it == null || it == WbAction.Clear }

    private fun changed() { canRedo = redoStack.isNotEmpty(); version++ }

    fun add(stroke: WbStroke) { actions += WbAction.Draw(stroke); redoStack.clear(); changed() }

    fun clear() { if (!isEmpty) { actions += WbAction.Clear; redoStack.clear(); changed() } }

    fun undo() { if (actions.isNotEmpty()) { redoStack += actions.removeAt(actions.lastIndex); changed() } }

    fun redo() { if (redoStack.isNotEmpty()) { actions += redoStack.removeAt(redoStack.lastIndex); changed() } }

    fun selectBackground(b: WbBackground) { background = b; changed() }

    fun encode() = WbCodec.encode(background, actions)

    private fun replaceWith(bg: WbBackground, list: List<WbAction>) {
        actions.clear(); actions.addAll(list); redoStack.clear(); background = bg
    }

    // --- storage -------------------------------------------------------------------------------
    private var loaded = false

    /** Restores the autosaved drawing once per process (after process death). */
    suspend fun loadOnce() {
        if (loaded) return
        loaded = true
        if (actions.isNotEmpty()) return
        SecurePlanStore.read(CURRENT)?.let { WbCodec.decode(it) }?.let { (bg, list) -> replaceWith(bg, list); changed() }
    }

    private val writeLock = Mutex()

    /** [text] is [encode]d on the UI thread; the write itself can run anywhere (serialised). */
    suspend fun autosave(text: String) = writeLock.withLock { SecurePlanStore.write(CURRENT, text) }

    /** Only the visible part is kept when saving a copy. */
    private fun encodeVisible() = WbCodec.encode(background, visible())

    var saved = mutableStateListOf<WbSaved>()
        private set
    private var indexLoaded = false

    suspend fun loadIndex() {
        if (indexLoaded) return
        indexLoaded = true
        val list = SecurePlanStore.read(INDEX)?.split('\n')?.mapNotNull { l ->
            val f = l.split(US)
            if (f.size < 3) null else f[2].toLongOrNull()?.let { WbSaved(f[0], f[1], it) }
        }.orEmpty()
        saved.clear(); saved.addAll(list)
    }

    private suspend fun saveIndex() = writeLock.withLock {
        SecurePlanStore.write(INDEX, saved.joinToString("\n") { listOf(it.id, it.name.replace(US, ' ').replace('\n', ' '), it.timeMillis).joinToString("$US") })
    }

    suspend fun saveCopy(name: String) {
        loadIndex()
        val now = nowMillis()
        val id = "pizarra.s$now"
        val text = encodeVisible()
        writeLock.withLock { SecurePlanStore.write(id, text) }
        saved.add(0, WbSaved(id, name.trim(), now))
        saveIndex()
    }

    /** A drawing received by QR (its WbCodec text) replaces the current one (the caller saves that one first). */
    fun openText(text: String): Boolean {
        val (bg, list) = WbCodec.decode(text) ?: return false
        replaceWith(bg, list); changed()
        return true
    }

    suspend fun open(item: WbSaved): Boolean {
        val (bg, list) = read(item) ?: return false
        replaceWith(bg, list); changed()
        return true
    }

    /** Decrypts a saved copy without touching the current drawing (to share it as an image). */
    suspend fun read(item: WbSaved): Pair<WbBackground, List<WbAction>>? =
        SecurePlanStore.read(item.id)?.takeIf { it.isNotEmpty() }?.let { WbCodec.decode(it) }

    /** Saved copy by id (deep link `tool:pizarra?abrir=<id>` from "Mi plan"). */
    suspend fun savedById(id: String): WbSaved? { loadIndex(); return saved.firstOrNull { it.id == id } }

    /** SecurePlanStore has no per-item delete: the entry is overwritten with an empty (encrypted) value. */
    suspend fun delete(item: WbSaved) {
        writeLock.withLock { SecurePlanStore.write(item.id, "") }
        saved.removeAll { it.id == item.id }
        saveIndex()
    }

    /** "Borrar mis datos": the files are already gone (SecurePlanStore.deleteAll); drop the memory copy. */
    fun reset() {
        actions.clear(); redoStack.clear(); canRedo = false
        background = WbBackground.PLAIN; signText = ""; tool = WbTool.PEN
        saved.clear(); indexLoaded = false
    }
}

/** Visible part of a list of actions: what comes after the last "clear all". */
fun visibleOf(actions: List<WbAction>): List<WbAction> = actions.subList(actions.indexOfLast { it == WbAction.Clear } + 1, actions.size)

/**
 * Index of the top-most visible label whose box (plus [slack] dp around it) contains (x, y), or -1.
 * Labels drawn later are on top, so the search goes from the end; labels before a "clear all" are not visible.
 */
fun labelIndexAt(actions: List<WbAction>, x: Float, y: Float, sizeOf: (WbLabel) -> Pair<Float, Float>, slack: Float = 12f): Int {
    val from = actions.indexOfLast { it == WbAction.Clear } + 1
    for (i in actions.lastIndex downTo from) {
        val l = (actions[i] as? WbAction.Text)?.label ?: continue
        val (w, h) = sizeOf(l)
        if (x in (l.x - slack)..(l.x + w + slack) && y in (l.y - slack)..(l.y + h + slack)) return i
    }
    return -1
}

/**
 * Size in dp of the image for a drawing: at least [minW] x [minH] (the board on screen) and big enough
 * to hold every stroke and label plus [margin] (a saved copy may come from a bigger screen or a tablet).
 */
fun exportSizeDp(items: List<WbAction>, minW: Float, minH: Float, sizeOf: (WbLabel) -> Pair<Float, Float>, margin: Float = 16f): Pair<Float, Float> {
    var right = 0f; var bottom = 0f
    for (a in items) when (a) {
        is WbAction.Draw -> if (!a.stroke.eraser) {
            val half = a.stroke.width / 2
            val p = a.stroke.points
            for (i in 0 until p.size / 2) { right = maxOf(right, p[2 * i] + half); bottom = maxOf(bottom, p[2 * i + 1] + half) }
        }
        is WbAction.Text -> { val (w, h) = sizeOf(a.label); right = maxOf(right, a.label.x + w); bottom = maxOf(bottom, a.label.y + h) }
        WbAction.Clear -> Unit
    }
    val w = if (right > 0f) maxOf(minW, right + margin) else minW
    val h = if (bottom > 0f) maxOf(minH, bottom + margin) else minH
    // Keep it reasonable (a stray label far away must not make a huge bitmap).
    return w.coerceIn(1f, 4000f) to h.coerceIn(1f, 4000f)
}

/** Deep link that opens the Pizarra tool on a saved copy (used by the list in "Mi plan"). */
fun wbOpenLink(id: String) = "tool:pizarra?abrir=" + id

/** File name for an exported drawing: "pizarra-<name>.png" with only safe characters (a-z, 0-9, -). */
fun wbPngName(name: String): String {
    val folded = name.lowercase().map { c ->
        when (c) {
            'á', 'à', 'â', 'ä', 'ã' -> 'a'; 'é', 'è', 'ê', 'ë' -> 'e'; 'í', 'ì', 'î', 'ï' -> 'i'
            'ó', 'ò', 'ô', 'ö', 'õ' -> 'o'; 'ú', 'ù', 'û', 'ü' -> 'u'; 'ñ' -> 'n'; 'ç' -> 'c'
            in 'a'..'z', in '0'..'9' -> c
            else -> '-'
        }
    }.joinToString("").replace(Regex("-+"), "-").trim('-').take(60).trim('-')
    return "pizarra" + (if (folded.isEmpty() || folded == "pizarra") "" else "-" + folded.removePrefix("pizarra-")) + ".png"
}

/**
 * Shared images are temporary copies: which of the files in the share folder (name to last-modified time)
 * to delete now. Everything except [keep] when [all]; otherwise only files older than [maxAgeMs].
 */
fun staleSharedFiles(files: Map<String, Long>, now: Long, maxAgeMs: Long, keep: String? = null, all: Boolean = false): List<String> =
    files.filter { (name, time) -> name != keep && (all || now - time >= maxAgeMs || time > now) }.keys.sorted()

/** Distance check used while drawing (skip points closer than [minDp]). */
internal fun farEnough(x0: Float, y0: Float, x1: Float, y1: Float, minDp: Float) = abs(x1 - x0) + abs(y1 - y0) >= minDp
