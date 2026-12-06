package org.offark.app.messages

import androidx.compose.runtime.Composable

/*
 * Platform side of Messages. Android: the system camera app (ACTION_IMAGE_CAPTURE with EXTRA_OUTPUT,
 * no CAMERA permission) or the photo picker, decoded with ZXing; saving a QR image goes through the
 * system "save as" dialog (no storage permission). Browser preview: not available.
 */

sealed interface QrScan {
    data class Found(val text: String) : QrScan
    /** The photo was read but no QR code was found in it. */
    data object NotFound : QrScan
    data object Cancelled : QrScan
    /** No camera app could be opened. */
    data object NoCamera : QrScan
}

class QrReader(val available: Boolean, val takePhoto: () -> Unit, val pickImage: () -> Unit)

/** Launchers to read a QR code from a new photo or an existing image. */
@Composable
expect fun rememberQrReader(onResult: (QrScan) -> Unit): QrReader

/** One QR image to save: [label] (e.g. "QR 2 de 4") is printed under the code. */
class QrImage(val qr: QrCode, val fileName: String, val label: String? = null)

/**
 * F6b: returns a function that asks for a folder and saves every image there as PNG; [onDone] gets
 * how many were saved (0 = failed or cancelled). Null where not available.
 */
@Composable
expect fun rememberQrImagesSaver(onDone: (Int) -> Unit): ((images: List<QrImage>) -> Unit)?

/** Returns a function that asks where to save [qr] as a PNG named [fileName]; [onDone] gets success. */
@Composable
expect fun rememberQrImageSaver(onDone: (Boolean) -> Unit): ((qr: QrCode, fileName: String) -> Unit)?
