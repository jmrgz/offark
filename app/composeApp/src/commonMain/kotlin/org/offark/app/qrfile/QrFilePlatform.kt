package org.offark.app.qrfile

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow

/** What the camera saw in one moment: the QR texts read, and now and then a small grey picture to aim with. */
class QrSeen(val texts: List<String>, val preview: Preview?)

/** A small greyscale picture, already upright ([w] x [h], one byte a pixel). */
class Preview(val w: Int, val h: Int, val gray: ByteArray)

/** F73: the back camera reading QR codes as fast as it can. Android only. */
expect object QrCamera {
    val supported: Boolean
    /** Reads while collected (needs the camera permission); nothing is kept. Ends if the camera is lost. */
    fun frames(): Flow<QrSeen>
}

/** A photo too big to send, made smaller: JPEG with its long side at [side] px, without location or other metadata. */
class PhotoOption(val side: Int, val bytes: ByteArray)

/**
 * Opens any file; [onPicked] gets its name and bytes (null bytes: too big or unreadable). A photo above [maxBytes]
 * goes instead to [onPhoto], when given: its name (as .jpg), its real size and the smaller versions that fit.
 * Null where not available.
 */
@Composable
expect fun rememberAnyFilePicker(
    maxBytes: Int,
    onPhoto: ((name: String, size: Long, options: List<PhotoOption>) -> Unit)? = null,
    onPicked: (name: String, bytes: ByteArray?) -> Unit,
): (() -> Unit)?

/** Saves [bytes] where the person chooses, suggesting [name]; [onDone] gets success. Null where not available. */
@Composable
expect fun rememberAnyFileSaver(onDone: (Boolean) -> Unit): ((name: String, bytes: ByteArray) -> Unit)?
