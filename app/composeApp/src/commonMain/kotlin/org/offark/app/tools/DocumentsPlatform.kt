package org.offark.app.tools

import androidx.compose.runtime.Composable

/**
 * F63: gets pages for a document. [takePhoto]: the phone's camera app (asks for the camera permission the first
 * time); [pickImages]: the system photo picker, several at once, no permission. Each page reaches [onPages] already
 * shrunk to a JPEG of at most [DOC_MAX_SIDE] px, upright. [available] false in the browser preview.
 */
class DocPicker(val available: Boolean, val takePhoto: () -> Unit, val pickImages: () -> Unit)

/** Longest side of a stored page: enough to read small print on an ID card, a few hundred KB. */
const val DOC_MAX_SIDE = 2000

@Composable
expect fun rememberDocPicker(onPages: (List<ByteArray>) -> Unit, onFailed: () -> Unit): DocPicker

/** While in composition, this screen cannot be captured nor seen in the recent apps (Android FLAG_SECURE). */
@Composable
expect fun NoScreenshots()
