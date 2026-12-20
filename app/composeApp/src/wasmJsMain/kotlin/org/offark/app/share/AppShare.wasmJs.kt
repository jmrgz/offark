package org.offark.app.share

import androidx.compose.runtime.Composable

actual object AppShare {
    actual val supported: Boolean = false
    actual suspend fun apkInfo(): ApkInfo = ApkInfo(ApkStatus.UNAVAILABLE)
    actual suspend fun shareApk(chooserTitle: String): Boolean = false

    @Composable
    actual fun rememberApkSaver(onResult: (Boolean?) -> Unit): ((fileName: String) -> Unit)? = null
}

actual object LocalShare {
    actual val supported: Boolean = false
    actual fun startServer() {}
    actual fun startHotspot() {}
    actual fun refresh() {}
    actual fun stop() {}
    actual fun loadContent() {}
    actual fun choose(appOn: Boolean, chosen: Set<String>) {}
    actual fun setMine(items: List<MineGpx>) {}
    actual fun removeFile(id: String) {}
    actual fun shareLibraries(labels: org.offark.app.zim.ZimWebLabels?) {}
    actual fun shareCommunity(on: Boolean, hostLang: String) {}
    actual fun newCommunityKey() {}
    actual fun leaveShare() {}
    actual suspend fun boardsSdInfo(): Pair<Boolean, Long> = false to 0L
    actual suspend fun restoreBoardsFromSd(): Boolean = false
    @androidx.compose.runtime.Composable
    actual fun rememberCommunityExport(onDone: (Boolean) -> Unit): () -> Unit = {}
    @androidx.compose.runtime.Composable
    actual fun rememberCommunityImport(onDone: (Boolean) -> Unit): () -> Unit = {}

    @Composable
    actual fun rememberFilePicker(): (() -> Unit)? = null

    @Composable
    actual fun rememberHotspotPermission(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }
}

actual object LocalReceive {
    actual val supported: Boolean = false
    actual fun connect(address: String) {}
    actual fun download(ids: Set<String>) {}
    actual fun pause() {}
    actual fun reset() {}
}
