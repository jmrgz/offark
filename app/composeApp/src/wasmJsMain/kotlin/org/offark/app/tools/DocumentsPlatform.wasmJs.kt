package org.offark.app.tools

import androidx.compose.runtime.Composable

@Composable
actual fun rememberDocPicker(onPages: (List<ByteArray>) -> Unit, onFailed: () -> Unit): DocPicker = DocPicker(false, {}, {})

@Composable
actual fun NoScreenshots() {}
