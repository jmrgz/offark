package org.offark.app.zim

/** Browser preview: no USB drive and no files, so no libraries ("En tus bibliotecas" stays hidden). */
actual object ZimPlatform {
    actual val supported: Boolean = false
    actual val codecs: ZimCodecs = ZimCodecs.NONE
    actual suspend fun locate(): List<ZimLocation> = emptyList()
    actual fun open(location: ZimLocation): ZimSource? = null
    actual fun readCache(name: String): ByteArray? = null
    actual fun writeCache(name: String, data: ByteArray) {}
    /** No PDF renderer here: a PDF shows only its text. */
    actual val pdfPages: Boolean = false
}
