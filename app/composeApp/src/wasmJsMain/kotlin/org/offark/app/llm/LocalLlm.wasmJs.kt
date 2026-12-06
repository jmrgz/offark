package org.offark.app.llm

/** Browser preview: no engine ("Pregunta a OffArk" shows the guide passages only). */
actual object LocalLlm {
    actual val supported: Boolean = false
    actual fun totalRamMb(): Long = 0
    actual suspend fun installed(specs: List<LlmModelSpec>): List<InstalledModel> = emptyList()
    actual suspend fun generate(installed: List<InstalledModel>, prompt: LlmPrompt, onText: (String) -> Unit): LlmOutcome =
        LlmOutcome.Failed(LlmError.UNSUPPORTED)
    actual fun stop() {}
    actual fun release() {}
}
