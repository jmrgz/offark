package org.offark.app.platform

/**
 * Alarms at their exact time even in deep sleep (Doze). Without it Android may run "if I don't come back", guard
 * shifts and reminders minutes to hours late. Since Android 12 the user allows it in the system settings
 * (SCHEDULE_EXACT_ALARM, "Alarms & reminders"); without it we fall back to inexact alarms that still ring in Doze.
 */
expect object ExactAlarms {
    /** True where exact alarms can be set (always below Android 12; false where there are none, as on the web). */
    fun allowed(): Boolean
    /** Whether asking makes sense here (Android 12 or newer, not yet allowed). */
    fun canAsk(): Boolean
    /** Opens the system page where the user allows them for this app. */
    fun ask()
}
