package org.offark.app.maps.mine

actual object RouteFollowAlerts {
    actual fun changed(off: Boolean, routeName: String, distanceM: Double) {}
    actual fun cancel() {}
}
