package org.offark.app.tools

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** Encodes a bitmap as PNG (Android: Bitmap.compress; browser: Skia). Null on failure. */
expect fun encodePng(image: ImageBitmap): ByteArray?

/**
 * Returns a function that saves a PNG where the user chooses.
 * Android: the system "save as" picker (ACTION_CREATE_DOCUMENT, no storage permission).
 * Browser preview: a normal download.
 * [onResult]: true = saved, false = failed, null = the user cancelled.
 */
@Composable
expect fun rememberPngSaver(onResult: (Boolean?) -> Unit): (fileName: String, png: ByteArray) -> Unit

/**
 * Returns a function that offers a PNG through the system share sheet.
 * Android: a temporary copy in cache/pizarra/ given to the chosen app through the FileProvider (read-only
 * grant); it is deleted a few minutes after the share sheet closes, when the next image is shared, when the
 * whiteboard is opened again and with "Borrar mis datos". Browser preview: a normal download.
 * [onResult]: false = it could not be offered.
 */
@Composable
expect fun rememberPngSharer(onResult: (Boolean) -> Unit): (fileName: String, png: ByteArray) -> Unit

/** Deletes temporary shared images: all of them ([all]) or only those older than a few minutes. */
expect fun cleanSharedPngs(all: Boolean = false)
