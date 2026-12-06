package org.offark.app.zim

/** Browser preview: no libraries, so no full-text indexes and no builds. */
actual object ZimTextPlatform {
    actual val supported: Boolean = false
    actual fun workDir(book: ZimBook): ZimTextDir? = null
    actual fun indexSources(book: ZimBook): List<ZimSource> = emptyList()
    actual fun install(book: ZimBook, dir: ZimTextDir) {}
    actual fun startService(): Boolean = false
    actual fun isCharging(): Boolean = false
    actual fun freeBytes(): Long = -1
    actual fun memoryBudget(): Long = 16L * 1024 * 1024
    actual fun batteryPercent(): Int = -1
    actual fun foregroundAllowed(): Boolean = false
    actual fun scheduleResume(plan: ZimTextResume.JobPlan?) {}
}
