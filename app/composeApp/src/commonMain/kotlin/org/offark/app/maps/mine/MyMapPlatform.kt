package org.offark.app.maps.mine

import androidx.compose.runtime.Composable

/** Returns a function that opens the system file picker for a GPX file; [onPicked] gets (file name, text or null if unreadable/too big). */
@Composable
expect fun rememberGpxPicker(onPicked: (name: String, text: String?) -> Unit): () -> Unit

/** Returns a function that asks where to save a GPX file (system "save as") and writes [content]; [onDone] = saved. */
@Composable
expect fun rememberGpxSaver(onDone: (Boolean) -> Unit): (fileName: String, content: String) -> Unit
