package org.offark.app.kit

import android.content.Intent
import android.os.Bundle
import android.provider.DocumentsContract
import android.util.Log
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.offark.app.data.formatBytes
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.UsbDrive

/**
 * DEBUG BUILDS ONLY (src/androidDebug/kotlin + src/debug/AndroidManifest.xml): drives the kit engine from adb, without the real UI.
 *
 *   adb shell am start -n org.offark.app/org.offark.app.kit.KitDebugActivity --es a pick [--es init primary:Download/OffArkKitTest]
 *   adb shell am start -n org.offark.app/org.offark.app.kit.KitDebugActivity --es a prepare \
 *       --es profile none --es langs en --es include knots_en,maps_zone --es zone madrid-centro:-3.72,40.40,-3.68,40.43:14
 *   ... --es a start | pause | cancel | folder | status | release
 * It uses its own folder grant (KitEngine.debugTree), so the app's chosen folder is left alone.
 * State changes are logged with tag OffArkKit and shown on screen.
 */
class KitDebugActivity : ComponentActivity() {
    private lateinit var text: TextView
    /** Its own folder (KitEngine.debugTree): never touches the app's chosen folder or its grant. */
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            KitEngine.debugTree = uri
        }
        log("picked: $uri")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidPlatform.appContext = applicationContext
        text = TextView(this).apply { setPadding(32, 32, 32, 32); textSize = 12f; setTextIsSelectable(true) }
        setContentView(ScrollView(this).apply { addView(text) })
        lifecycleScope.launch {
            var last = ""
            KitEngine.state.collect { s ->
                if (s.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val t = describe(s)
                text.text = t
                val head = t.lineSequence().first()
                if (head != last) { Log.i(TAG, t); last = head }
            }
        }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        when (i?.getStringExtra("a")) {
            // --es init "primary:Download/OffArkKitTest" opens the picker in that folder
            "pick" -> picker.launch(i.getStringExtra("init")?.let { DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", it) } ?: UsbDrive.initialPickerUri())
            "release" -> {
                KitEngine.debugTree?.let { t -> runCatching { contentResolver.releasePersistableUriPermission(t, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
                KitEngine.debugTree = null
                log("released")
            }
            "folder" -> lifecycleScope.launch(Dispatchers.IO) { log("folder: ${KitEngine.folder()} network: ${KitEngine.network()} notif: ${KitEngine.notificationPermissionNeeded()}") }
            "prepare" -> {
                val zones = i.getStringExtra("zone")?.split(';')?.mapNotNull { z ->
                    val p = z.split(':')
                    KitZone.custom(p[0], p.getOrNull(1)?.split(',')?.map { it.toDouble() } ?: return@mapNotNull null, p.getOrNull(2)?.toInt() ?: 14)
                } ?: emptyList()
                val req = KitRequest(
                    profile = i.getStringExtra("profile") ?: "esencial",
                    languages = (i.getStringExtra("langs") ?: "es,en").split(',').filter { it.isNotBlank() }.toSet(),
                    zones = zones,
                    include = i.getStringExtra("include")?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
                    exclude = i.getStringExtra("exclude")?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
                )
                log("prepare $req")
                lifecycleScope.launch { KitEngine.prepare(req); log(describe(KitEngine.state.value)) }
            }
            "start" -> { log("start"); KitEngine.start() }
            "pause" -> { log("pause"); KitEngine.pause() }
            "cancel" -> { log("cancel"); KitEngine.cancel() }
            "status" -> log(describe(KitEngine.state.value))
        }
    }

    private fun describe(s: KitState): String = buildString {
        append("${s.phase} ${s.pauseReason ?: ""} ${formatBytes(s.doneBytes, "en")}/${formatBytes(s.totalBytes, "en")} ")
        append("${formatBytes(s.bytesPerSecond, "en")}/s eta=${s.etaSeconds}s free=${formatBytes(maxOf(s.freeBytes, 0), "en")} ${s.message}\n")
        for (f in s.files) append("${f.status} ${f.key} ${f.path} ${f.done}/${f.size} ${if (f.verified) "sha256" else ""} ${f.version} ${f.message}\n")
        for (u in s.unsupported) append("UNSUPPORTED ${u.catalogId}: ${u.reason}\n")
        for (w in s.warnings) append("! $w\n")
    }

    private fun log(m: String) { Log.i(TAG, m); runOnUiThread { text.append("\n> $m") } }

    companion object { private const val TAG = "OffArkKit" }
}
