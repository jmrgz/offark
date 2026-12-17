package org.offark.app.zim.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.Res
import org.offark.app.generated.resources.zim_pdf_cannot_open
import org.offark.app.generated.resources.zim_pdf_page
import org.offark.app.generated.resources.zim_pdf_view_text
import org.offark.app.platform.AndroidPlatform
import org.offark.app.ui.AppTheme
import org.offark.app.ui.LocalAppTheme
import org.offark.app.zim.ZimBook
import org.offark.app.zim.ZimEntry
import org.offark.app.zim.ZimPdfDoc
import org.offark.app.zim.ZimPdfRaster
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

/*
 * The pages of a PDF inside a ZIM, drawn as pictures by the system's PdfRenderer (android.graphics.pdf,
 * no extra library). Scanned books have no text, so this is the only way to read them in OffArk.
 *
 * Memory: the PDF is copied out of the ZIM to the cache folder piece by piece (ZimFile.copyContent: no
 * big array), and the renderer reads it from there. Only the pages the list has on screen (plus the
 * one or two it prepares) have a picture: each is drawn when it appears, as wide as the screen and at
 * most 12 MB (ZimPdfRaster), one at a time, and recycled when it leaves. The last few copies are kept
 * (KEEP_FILES) so that going back to a book is quick.
 */

/** One PDF opened with PdfRenderer. Pages are drawn one at a time (PdfRenderer allows one open page). */
internal class ZimPdfRender private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : Closeable {
    val pageCount: Int = renderer.pageCount
    /** Width / height of the first page: the others take this shape until they are drawn. */
    val firstAspect: Float = runCatching {
        renderer.openPage(0).use { it.width.toFloat() / it.height.coerceAtLeast(1) }
    }.getOrDefault(1f / 1.414f).coerceIn(0.1f, 10f)

    private val queue = Mutex()
    private var closed = false

    /** The picture of page [index] (0-based) for a screen [screenW] pixels wide; null if it cannot be drawn. */
    suspend fun render(index: Int, screenW: Int): Bitmap? = queue.withLock {
        coroutineContext.ensureActive()
        synchronized(this) {
            if (closed) return@withLock null
            runCatching {
                renderer.openPage(index).use { page ->
                    val (w, h) = ZimPdfRaster.size(page.width, page.height, screenW)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }.getOrNull()
        }
    }

    override fun close() = synchronized(this) {
        if (closed) return
        closed = true
        runCatching { renderer.close() }
        runCatching { pfd.close() }
        Unit
    }

    companion object {
        /** Copies kept in the cache folder (the newest ones). */
        private const val KEEP_FILES = 3
        /** Free space left on the phone after the copy. */
        private const val SPARE_BYTES = 64L * 1024 * 1024
        private val copyLock = Any()

        /** Copies the PDF to the cache folder (once) and opens it. Throws when it cannot. */
        fun open(book: ZimBook, entry: ZimEntry): ZimPdfRender {
            val file = synchronized(copyLock) { cachedCopy(book, entry) }
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return try {
                ZimPdfRender(pfd, PdfRenderer(pfd))
            } catch (t: Throwable) {
                runCatching { pfd.close() }
                throw t
            }
        }

        private fun cachedCopy(book: ZimBook, entry: ZimEntry): File {
            val dir = File(AndroidPlatform.appContext.cacheDir, "zim/pdf").apply { mkdirs() }
            val file = File(dir, "${book.id}-${entry.index}.pdf")
            if (file.isFile && file.length() > 0) {
                file.setLastModified(System.currentTimeMillis())
                return file
            }
            dir.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
            val tmp = File(dir, file.name + ".tmp")
            val room = (dir.usableSpace - SPARE_BYTES).coerceAtLeast(0)
            try {
                FileOutputStream(tmp).use { out ->
                    book.file.copyContent(entry, minOf(ZimPdfRaster.MAX_PDF, room)) { b, off, len -> out.write(b, off, len) }
                }
                if (!tmp.renameTo(file)) throw java.io.IOException("cannot keep the copy")
            } catch (t: Throwable) {
                tmp.delete()
                throw t
            }
            dir.listFiles()?.filter { it.name.endsWith(".pdf") && it != file }
                ?.sortedByDescending { it.lastModified() }?.drop(KEEP_FILES - 1)?.forEach { it.delete() }
            return file
        }
    }
}

private val mainHandler = Handler(Looper.getMainLooper())

/**
 * The pages of [pdf], one under the other, scrolled like a list. Two fingers zoom (up to 4x) and move
 * the zoomed page; a double tap zooms in or back out. [onShowText]: a "see the text" button on top.
 */
@Composable
internal fun ZimPdfPagesView(
    book: ZimBook,
    pdf: ZimPdfDoc,
    background: Color,
    onShowText: (() -> Unit)?,
    modifier: Modifier = Modifier,
    startPage: Int = 1,
) {
    // null: opening; a ZimPdfRender; or false: it cannot be opened.
    val state by produceState<Any?>(null, book, pdf.entry.index) {
        val r = withContext(Dispatchers.IO + NonCancellable) { runCatching { ZimPdfRender.open(book, pdf.entry) }.getOrNull() }
        value = r ?: false
        awaitDispose { r?.close() }
    }
    // Covers the web view: touches stop here.
    Box(modifier.background(background).clipToBounds().pointerInput(Unit) {}, contentAlignment = Alignment.Center) {
        when (val s = state) {
            null -> CircularProgressIndicator()
            is ZimPdfRender -> PdfPages(s, onShowText, startPage)
            else -> Text(
                stringResource(Res.string.zim_pdf_cannot_open),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}

@Composable
private fun PdfPages(doc: ZimPdfRender, onShowText: (() -> Unit)?, startPage: Int) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = constraints.maxWidth
        val w = screenW.toFloat()
        val h = constraints.maxHeight.toFloat()
        val center = Offset(w / 2, h / 2)
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        fun clamp(o: Offset, s: Float) = Offset(
            o.x.coerceIn(-(s - 1) * w / 2, (s - 1) * w / 2),
            o.y.coerceIn(-(s - 1) * h / 2, (s - 1) * h / 2),
        )
        // Zoom keeps the point under the fingers (or the double tap) where it is.
        fun zoomTo(s: Float, at: Offset, pan: Offset = Offset.Zero) {
            val target = s.coerceIn(1f, 4f)
            val ratio = target / scale
            offset = clamp((at - center) * (1 - ratio) + offset * ratio + pan, target)
            scale = target
        }
        Box(
            Modifier.fillMaxSize()
                .pointerInput(w, h) {
                    // Two fingers: zoom and move (taken before the list scrolls); one finger: the list scrolls.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        do {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            if (ev.changes.count { it.pressed } >= 2) {
                                zoomTo(scale * ev.calculateZoom(), ev.calculateCentroid(useCurrent = true), ev.calculatePan())
                                ev.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (ev.changes.any { it.pressed })
                    }
                }
                .pointerInput(w, h) {
                    detectTapGestures(onDoubleTap = { at -> if (scale > 1.01f) { scale = 1f; offset = Offset.Zero } else zoomTo(2.5f, at) })
                },
        ) {
            // The "read as text" button is the first item, seen when opening at the start; page N > 1 is item N (N - 1 without it)
            val list = rememberLazyListState(
                initialFirstVisibleItemIndex = if (startPage <= 1) 0 else (startPage - 1).coerceIn(0, doc.pageCount - 1) + if (onShowText != null) 1 else 0,
            )
            LazyColumn(
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale
                    translationX = offset.x; translationY = offset.y
                },
                state = list,
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onShowText != null) item {
                    FilledTonalButton(onClick = onShowText, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(stringResource(Res.string.zim_pdf_view_text))
                    }
                }
                items(doc.pageCount) { i -> PdfPage(doc, i, screenW) }
            }
        }
    }
}

@Composable
private fun PdfPage(doc: ZimPdfRender, index: Int, screenW: Int) {
    var bmp by remember(doc, index, screenW) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(doc, index, screenW) {
        bmp = withContext(Dispatchers.IO) {
            val b = doc.render(index, screenW)
            // Scrolled past while it was being drawn: not needed any more.
            if (b != null && !isActive) { b.recycle(); null } else b
        }
    }
    // Off screen: the picture goes. Recycled a moment later, once no frame can still be drawing it.
    DisposableEffect(bmp) {
        val b = bmp
        onDispose { if (b != null) mainHandler.postDelayed({ b.recycle() }, 1000) }
    }
    val label = stringResource(Res.string.zim_pdf_page, index + 1, doc.pageCount)
    val theme = LocalAppTheme.current
    val filter = remember(theme) { pageFilter(theme) }
    Column(Modifier.fillMaxWidth()) {
        val b = bmp
        val aspect = if (b != null) b.width.toFloat() / b.height else doc.firstAspect
        Box(
            Modifier.fillMaxWidth().aspectRatio(aspect)
                .background(if (theme == AppTheme.LIGHT) Color.White else MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (b != null && !b.isRecycled) {
                val image = remember(b) { b.asImageBitmap() }
                Image(
                    image, contentDescription = label, modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds, colorFilter = filter, alpha = if (theme == AppTheme.DARK) 0.85f else 1f,
                )
            } else CircularProgressIndicator(Modifier.size(32.dp))
        }
        Text(
            label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

/** Night (red on black): the white paper turns black and the ink dim red, like the articles' pictures. */
private fun pageFilter(theme: AppTheme): ColorFilter? = if (theme != AppTheme.NIGHT) null else ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.18f, -0.35f, -0.07f, 0f, 153f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)
