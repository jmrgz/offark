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

/** Opens any file; [onPicked] gets its name and bytes (null bytes: too big or unreadable). Null where not available. */
@Composable
expect fun rememberAnyFilePicker(maxBytes: Int, onPicked: (name: String, bytes: ByteArray?) -> Unit): (() -> Unit)?

/** Saves [bytes] where the person chooses, suggesting [name]; [onDone] gets success. Null where not available. */
@Composable
expect fun rememberAnyFileSaver(onDone: (Boolean) -> Unit): ((name: String, bytes: ByteArray) -> Unit)?
