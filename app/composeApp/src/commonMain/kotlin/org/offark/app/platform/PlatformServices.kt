package org.offark.app.platform

/** Current time, epoch milliseconds. */
expect fun nowMillis(): Long

/** Days since 1970-01-01 in the device's local time zone (for "tip of the day"). */
expect fun todayEpochDay(): Long

/** Offset of the device's time zone from UTC at [millis] (ms; +3 600 000 for CET). */
expect fun utcOffsetMillis(millis: Long): Long

/** Short local date + time, e.g. "17/11/2026 13:05", in the given language. */
expect fun formatDateTime(millis: Long, lang: String): String

/** Local date with the day of the week, e.g. "vie, 19 dic 2026", in the given language. */
expect fun formatDate(millis: Long, lang: String): String

/** Local time of day, e.g. "14:32" (or "2:32 PM" where that is the locale's style). */
expect fun formatTime(millis: Long, lang: String): String

/** Two-letter region of the device/browser (ISO 3166-1), or null. */
expect fun systemRegion(): String?

/**
 * Shares plain text: Android share sheet; the browser copies it to the clipboard.
 * Returns true when the text was copied to the clipboard (so the UI can say so).
 */
expect fun shareText(title: String, text: String): Boolean

/**
 * Storage for personal plans (forms).
 * Android: AES-256-GCM with a non-exportable key in the Android Keystore; ciphertext in the
 * app's private files dir; the app opts out of every kind of backup.
 * Browser preview: plain localStorage (the UI warns not to enter real data).
 */
expect object SecurePlanStore {
    val encrypted: Boolean
    suspend fun read(id: String): String?
    suspend fun write(id: String, plain: String)
    /** Removes one document (no-op if missing). */
    suspend fun delete(id: String)
    suspend fun deleteAll()
}
