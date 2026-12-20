package org.offark.app.messages.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.offark.app.generated.resources.Res
import org.offark.app.generated.resources.msg_live_aim
import org.offark.app.generated.resources.msg_live_title
import org.offark.app.generated.resources.qf_stop_camera
import org.jetbrains.compose.resources.stringResource
import org.offark.app.qrfile.QrCamera
import org.offark.app.qrfile.ui.bitmapOf
import org.offark.app.tools.KeepScreenOn

/**
 * Reads one QR with the live camera (the same reader as «Archivos por QR»): many frames a second, so a
 * code on a screen with reflections or a little blur still reads, where a single photo often fails.
 * Calls [onText] with the first code seen, or [onClose] if the person gives up.
 */
@Composable
internal fun LiveQrScanDialog(onText: (String) -> Unit, onClose: () -> Unit) {
    val found = rememberUpdatedState(onText)
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    KeepScreenOn()
    LaunchedEffect(Unit) {
        QrCamera.frames().collect { seen ->
            seen.texts.firstOrNull { it.isNotBlank() }?.let { found.value(it); return@collect }
            seen.preview?.let { p -> preview = withContext(Dispatchers.Default) { bitmapOf(p) } }
        }
        onClose()
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.msg_live_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(Res.string.msg_live_aim), style = MaterialTheme.typography.bodyMedium)
                preview?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(it.width.toFloat() / it.height)) }
                OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.qf_stop_camera)) }
            }
        }
    }
}
