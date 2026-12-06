package org.offark.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import org.offark.app.mesh.PendingRoute

/**
 * DEBUG BUILDS ONLY (src/androidDebug/kotlin + src/debug/AndroidManifest.xml): opens a screen of the app
 * from adb, for the phone smoke test (tools/device/smoke.sh). It takes the same links the guides use
 * and hands them to the app as a notification would (PendingRoute -> nav.openTool):
 *
 *   adb shell am start -n org.offark.app/.DebugRouteActivity --es route tool:traducir
 *   ... --es route tool:preguntar | tool:kit | tool:kit?v=compartir | tool:mensajes | tool:mapa | guide:<id>
 *
 * Only "tool:" and "guide:" links; it reads nothing and changes no data. No UI of its own.
 */
class DebugRouteActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val route = intent?.getStringExtra("route")?.trim()
        if (route != null && (route.startsWith("tool:") || route.startsWith("guide:"))) {
            PendingRoute.route = route
            Log.i("OffArkRoute", "route $route")
        } else Log.w("OffArkRoute", "ignored route: $route")
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
