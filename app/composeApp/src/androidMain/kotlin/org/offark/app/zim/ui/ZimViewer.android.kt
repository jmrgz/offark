package org.offark.app.zim.ui

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import org.offark.app.platform.PlatformBackHandler
import org.offark.app.zim.ZimBook
import org.offark.app.zim.ZimPageStyle
import org.offark.app.zim.ZimPdfDoc
import org.offark.app.zim.ZimResponse
import org.offark.app.zim.ZimServer
import org.offark.app.zim.ZimTranslate
import org.offark.app.zim.ZimUrls
import java.io.ByteArrayInputStream

/*
 * In-app article viewer for ZIM libraries. OFFLINE BY CONSTRUCTION (KitNetworkIsolationTest checks
 * these lines):
 *  - shouldInterceptRequest answers EVERY request: the book's fake host (https://b<id>.zim.offark.invalid)
 *    from the ZIM file, anything else with an empty 403 — nothing reaches the network stack;
 *  - blockNetworkLoads = true and Safe Browsing off (it would contact Google);
 *  - links to other sites are not followed (a short notice instead);
 *  - no JavaScript, no file:// or content:// access, no JavaScript interface.
 * Back: the system back gesture and the top bar arrow (ZimViewerBack) go back inside the viewer first.
 * PDFs: the web view shows their text; their pages as pictures go over it (ZimPdfPages.android.kt), at
 * once for a scanned PDF (no text) and from the "see the pages" link for the others.
 */
@Composable
actual fun ZimWebView(
    book: ZimBook,
    url: String,
    style: ZimPageStyle,
    textZoom: Int,
    background: Color,
    externalLinkMessage: String,
    modifier: Modifier,
    onPage: (String) -> Unit,
    navigate: Pair<Int, String>?,
    trLabels: org.offark.app.zim.ZimTranslate.Labels?,
    onTranslateMore: () -> Unit,
    onTranslated: (Boolean) -> Unit,
) {
    val currentStyle by rememberUpdatedState(style)
    val labels by rememberUpdatedState(trLabels)
    val more by rememberUpdatedState(onTranslateMore)
    val translatedShown by rememberUpdatedState(onTranslated)
    var navigated by remember { mutableStateOf(navigate?.first ?: 0) }
    val pageShown by rememberUpdatedState(onPage)
    val message by rememberUpdatedState(externalLinkMessage)
    var canGoBack by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<WebView?>(null) }
    // The pages of a PDF, over the web view (ZimPdfPages.android.kt).
    var pdf by remember { mutableStateOf<PdfShown?>(null) }

    /** Closes the page view: a scanned PDF has nothing else to show, so it also goes back. */
    fun closePdf(): Boolean {
        val p = pdf ?: return false
        pdf = null
        if (p.scanned) view?.takeIf { it.canGoBack() }?.goBack()
        return true
    }

    PlatformBackHandler(enabled = canGoBack) { view?.goBack() }
    PlatformBackHandler(enabled = pdf != null) { closePdf() }
    DisposableEffect(Unit) {
        ZimViewerBack.handler = { closePdf() || view?.takeIf { it.canGoBack() }?.let { it.goBack(); true } ?: false }
        onDispose { ZimViewerBack.handler = null }
    }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.apply {
                        javaScriptEnabled = false
                        blockNetworkLoads = true
                        allowFileAccess = false
                        allowContentAccess = false
                        domStorageEnabled = false
                        setGeolocationEnabled(false)
                        safeBrowsingEnabled = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        builtInZoomControls = true
                        displayZoomControls = false
                        loadWithOverviewMode = true
                        useWideViewPort = true
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse {
                            val u = request.url
                            if (u.scheme != "https" || ZimUrls.bookIdOfHost(u.host) != book.id) return blocked()
                            // A translated page (ZimTranslate), when one has been made for it
                            val to = u.getQueryParameter(ZimTranslate.QUERY)
                            val l = labels
                            if (request.isForMainFrame && to != null && l != null) {
                                val path = ZimUrls.decodePath(u.encodedPath ?: "/").removePrefix("/")
                                ZimTranslate.rendered(book.id, path, to, l)?.let { html ->
                                    v.post { pdf = null }
                                    return WebResourceResponse("text/html", "utf-8", 200, "OK", headers, ByteArrayInputStream(html.encodeToByteArray()))
                                }
                            }
                            val r = runCatching {
                                ZimServer.serve(book.id, book.file, u.encodedPath ?: "/", request.isForMainFrame, currentStyle)
                            }.getOrNull() ?: return notFound()
                            if (request.isForMainFrame) {
                                // A PDF shows its pages first, as printed (with its drawings); its text is one tap away,
                                // to read it larger or to translate it. A search result starts at its page.
                                val doc = (r as? ZimResponse.Content)?.pdf
                                val start = ZimServer.pdfStartPage(u.query)
                                v.post { pdf = doc?.let { PdfShown(it, scanned = !it.hasText, start) } }
                            }
                            return when (r) {
                                is ZimResponse.Content -> WebResourceResponse(r.mime, r.charset, 200, "OK", headers, ByteArrayInputStream(r.bytes))
                                // A redirect reached as a page: send the WebView to the article's real path.
                                is ZimResponse.Redirect -> WebResourceResponse(
                                    "text/html", "utf-8", 200, "OK", headers,
                                    ByteArrayInputStream(("<meta http-equiv=\"refresh\" content=\"0;url=" + r.url.replace("\"", "%22") + "\">").toByteArray()),
                                )
                                ZimResponse.NotFound -> notFound()
                            }
                        }

                        override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                            val u = request.url
                            if (u.scheme == "https" && ZimUrls.bookIdOfHost(u.host) == book.id && u.getQueryParameter(ZimTranslate.MORE) != null) {
                                more()
                                return true
                            }
                            if (u.scheme == "https" && ZimUrls.bookIdOfHost(u.host) == book.id) return false
                            Toast.makeText(v.context, message, Toast.LENGTH_SHORT).show()
                            return true
                        }

                        override fun doUpdateVisitedHistory(v: WebView, u: String?, isReload: Boolean) {
                            canGoBack = v.canGoBack()
                            u?.let { android.net.Uri.parse(it) }?.takeIf { ZimUrls.bookIdOfHost(it.host) == book.id }
                                ?.let {
                                    pageShown(ZimUrls.decodePath(it.encodedPath ?: "/").removePrefix("/"))
                                    translatedShown(it.getQueryParameter(ZimTranslate.QUERY) != null)
                                }
                        }
                    }
                    setBackgroundColor(background.toArgb())
                    this.settings.textZoom = textZoom
                    loadUrl(url)
                    view = this
                }
            },
            update = { w ->
                navigate?.let { (n, target) -> if (n != navigated) { navigated = n; w.loadUrl(target) } }
                w.settings.textZoom = textZoom
                w.setBackgroundColor(background.toArgb())
            },
            onRelease = { w ->
                view = null
                w.stopLoading()
                w.destroy()
            },
        )
        pdf?.let { p ->
            ZimPdfPagesView(
                book = book, pdf = p.doc, background = background,
                onShowText = if (p.scanned) null else ({ pdf = null }),
                startPage = p.startPage,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private class PdfShown(val doc: ZimPdfDoc, val scanned: Boolean, val startPage: Int = 1)

/** No caching, and nothing may be loaded from anywhere else even if a page asks. */
private val headers = mapOf(
    "Cache-Control" to "no-store",
    "Content-Security-Policy" to "default-src 'self' data: 'unsafe-inline'; script-src 'none'; object-src 'none'",
)

private fun blocked() = WebResourceResponse("text/plain", "utf-8", 403, "Offline", headers, ByteArrayInputStream(ByteArray(0)))
private fun notFound() = WebResourceResponse("text/plain", "utf-8", 404, "Not found", headers, ByteArrayInputStream(ByteArray(0)))
