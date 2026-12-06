package org.offark.app.translate

/** Browser preview: no engine (the tool shows "solo en Android"). */
actual object Translator {
    actual val supported: Boolean = false
    actual suspend fun installed(): List<MtDirection> = emptyList()
    actual suspend fun translate(from: String, to: String, text: String): TranslateOutcome = TranslateOutcome.Unsupported
    actual fun release() {}
    actual suspend fun remove(a: String, b: String) {}
}
