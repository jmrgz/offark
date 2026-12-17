package org.offark.app.zim.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.offark.app.zim.ZimBook
import org.offark.app.zim.ZimPageStyle

/** Browser preview: never reached (ZimPlatform.supported is false there). */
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
) {}
