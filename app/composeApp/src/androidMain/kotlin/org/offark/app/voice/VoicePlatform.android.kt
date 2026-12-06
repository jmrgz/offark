package org.offark.app.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.Speech

/*
 * F21: android.speech.SpeechRecognizer. The recognition service is another app (Google, the phone
 * maker's…) bound by the system; it gets the audio from the microphone itself. We only ask it to work
 * offline and read the text back. The manifest's <queries> lists android.speech.RecognitionService so
 * the service is visible on Android 11+.
 */
actual object VoiceRecognizer {
    actual val supported: Boolean = true

    private val ctx: Context get() = AndroidPlatform.appContext
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listener: VoiceListener? = null
    /** Bumped on every start()/cancel() so callbacks of an older session are ignored. */
    private var generation = 0

    actual fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    actual fun systemLanguageTag(): String? = runCatching {
        Resources.getSystem().configuration.locales[0]?.toLanguageTag()
    }.getOrNull()

    private fun onDeviceAvailable(): Boolean =
        Build.VERSION.SDK_INT >= 33 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) }.getOrDefault(false)

    private fun systemAvailable(): Boolean = runCatching { SpeechRecognizer.isRecognitionAvailable(ctx) }.getOrDefault(false)

    actual fun start(languageTag: String, listener: VoiceListener) {
        cancel()
        Speech.stop() // the phone must not hear its own voice
        this.listener = listener
        val gen = generation
        val onDevice = onDeviceAvailable()
        if (!onDevice && !systemAvailable()) { deliverError(gen, VoiceError.NO_RECOGNIZER); return }
        startWith(gen, onDevice, languageTag)
    }

    private fun intentFor(languageTag: String): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)

    private fun startWith(gen: Int, onDevice: Boolean, languageTag: String) {
        val r = runCatching {
            if (onDevice && Build.VERSION.SDK_INT >= 33) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            else SpeechRecognizer.createSpeechRecognizer(ctx)
        }.getOrNull()
        if (r == null) { deliverError(gen, VoiceError.NO_RECOGNIZER); return }
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                if (gen != generation) return
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                listener?.onPartial(text)
            }

            override fun onResults(results: Bundle?) {
                if (gen != generation) return
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val l = listener
                finish()
                l?.onResults(list)
            }

            override fun onError(error: Int) {
                if (gen != generation) return
                destroy()
                if (AndroidRecognizerErrors.retryWithSystemRecognizer(error, onDevice) && systemAvailable()) {
                    main.post { if (gen == generation) startWith(gen, false, languageTag) }
                    return
                }
                deliverError(gen, AndroidRecognizerErrors.toVoiceError(error))
            }
        })
        runCatching { r.startListening(intentFor(languageTag)) }.onFailure {
            destroy()
            deliverError(gen, VoiceError.OTHER)
        }
    }

    private fun deliverError(gen: Int, error: VoiceError) {
        main.post {
            if (gen != generation) return@post
            val l = listener
            finish()
            l?.onError(error)
        }
    }

    /** Session over: release the recognizer, no more callbacks. */
    private fun finish() {
        generation++
        listener = null
        destroy()
    }

    private fun destroy() {
        val r = recognizer ?: return
        recognizer = null
        // destroy() from inside a callback is allowed, but post it to be safe with some services.
        main.post { runCatching { r.destroy() } }
    }

    actual fun stop() {
        runCatching { recognizer?.stopListening() }
    }

    actual fun cancel() {
        generation++
        listener = null
        recognizer?.let { r -> runCatching { r.cancel() } }
        destroy()
    }

    /** App in the background (MainActivity.onStop): stop listening and tell the screen. */
    fun release() {
        val l = listener ?: return
        cancel()
        main.post { l.onInterrupted() }
    }

    actual fun openVoiceSettings(): Boolean {
        val actions = listOf(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_INPUT_METHOD_SETTINGS, Settings.ACTION_LOCALE_SETTINGS, Settings.ACTION_SETTINGS)
        return actions.any { a ->
            runCatching { ctx.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
        }
    }

    actual fun openAppSettings(): Boolean = runCatching {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
actual fun rememberMicPermissionRequest(onResult: (granted: Boolean, canAskAgain: Boolean) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onResult)
    val activity = LocalContext.current.findActivity()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val again = granted || activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO) } ?: true
        cb.value(granted, again)
    }
    return { launcher.launch(Manifest.permission.RECORD_AUDIO) }
}
