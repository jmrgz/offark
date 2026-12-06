package org.offark.app.messages

import androidx.compose.runtime.Composable

@Composable
actual fun rememberQrReader(onResult: (QrScan) -> Unit): QrReader = QrReader(false, {}, {})

@Composable
actual fun rememberQrImagesSaver(onDone: (Int) -> Unit): ((images: List<QrImage>) -> Unit)? = null

@Composable
actual fun rememberQrImageSaver(onDone: (Boolean) -> Unit): ((qr: QrCode, fileName: String) -> Unit)? = null
