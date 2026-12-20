package org.offark.app.platform

/**
 * Every notification id of the app in one place. Several foreground services can run at the same time
 * (kit download, receiving files, library index, track recording, mesh): with a shared id each one would
 * overwrite the others' notification, and stopping one (STOP_FOREGROUND_REMOVE) would remove the
 * notification of another one that is still running. NotificationIdsTest checks they never collide.
 */
object NotificationIds {
    const val KIT = 4711
    const val MESH_STATUS = 4712
    const val TRACK = 4714
    const val RECEIVE = 4715
    const val RECEIVE_END = 4716
    const val ZIM_TEXT = 4717
    const val SENTINEL = 4718
    const val SENTINEL_ALARM = 4719
    const val STORM = 4720
    const val BOARDS = 4721
    const val CHECKIN = 4722
    const val SHIFTS = 4723
    const val ROUTE_OFF = 4724
    const val FALL = 4725
    const val FALL_ALARM = 4726
    /** Reminders use this id and the 50 after it. */
    const val REMINDER = 4800

    /** Mesh message notices: MESH_NEWS + 0..255, + 300.., + 600.. (MeshService.notifyNews). */
    const val MESH_NEWS = 5000
    val MESH_NEWS_RANGE = MESH_NEWS..(MESH_NEWS + 600 + 255)

    val singles = listOf(KIT, MESH_STATUS, TRACK, RECEIVE, RECEIVE_END, ZIM_TEXT, SENTINEL, SENTINEL_ALARM, BOARDS, CHECKIN, SHIFTS, ROUTE_OFF, FALL, FALL_ALARM)
}
