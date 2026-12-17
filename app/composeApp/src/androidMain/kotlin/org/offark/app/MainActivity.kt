package org.offark.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.offark.app.mesh.MeshPlatform
import org.offark.app.mesh.MeshPrefs
import org.offark.app.mesh.PendingRoute
import org.offark.app.messages.IncomingLinks
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.AppResumes
import org.offark.app.platform.Speech

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidPlatform.appContext = applicationContext
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { App() }
        handleLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** lxm:// (LXMF paper message), lxmpart:// (one QR of a long message, F6b) and lxma:// (contact) links, e.g. from the camera's QR reader. */
    private fun handleLink(intent: Intent?) {
        // A mesh notification: open that screen (only our own tool routes).
        intent?.getStringExtra(EXTRA_ROUTE)?.takeIf { it.startsWith("tool:mensajes") || it.startsWith("tool:centinela") }?.let { PendingRoute.route = it }
        val data = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return
        if (data.startsWith("lxm://", true) || data.startsWith("lxma://", true) || data.startsWith("lxmpart://", true)) IncomingLinks.pending = data
    }

    override fun onStart() {
        super.onStart()
        org.offark.app.lock.AppLock.onForeground() // F38: auto-lock after some minutes in the background
        MeshPlatform.onAppVisible(true)
        org.offark.app.sentinel.SentinelWatch.onAppVisible(true)
        // The mesh is on but its service is not running (stopped from the task manager, a refused restart…): resume it.
        if (MeshPrefs.enabled && MeshPlatform.permissionsGranted()) MeshPlatform.start()
        // F44: a library index build left half done (app closed, phone restarted…) continues by itself.
        org.offark.app.zim.ZimTextAutoResume.onAppVisible(true)
    }

    override fun onResume() {
        super.onResume()
        AppResumes.count++
    }

    /** Read-aloud only runs in the foreground: stop and unbind the TTS engine. */
    override fun onStop() {
        super.onStop()
        Speech.release()
        org.offark.app.voice.VoiceRecognizer.release() // F21: never listen from the background
        org.offark.app.lock.AppLock.onBackground()
        MeshPlatform.onAppVisible(false)
        org.offark.app.sentinel.SentinelWatch.onAppVisible(false)
        org.offark.app.zim.ZimTextAutoResume.onAppVisible(false)
    }

    companion object {
        const val EXTRA_ROUTE = "org.offark.app.ROUTE"
    }
}
