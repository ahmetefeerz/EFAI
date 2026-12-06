package app.efai.core.designsystem.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface VoiceState {
    data object Idle : VoiceState
    /** Microphone open. [level] 0..1 drives the pulse; [partial] is the live transcript. */
    data class Listening(val partial: String = "", val level: Float = 0f) : VoiceState
}

enum class VoiceError {
    NO_MATCH, NETWORK, PERMISSION, UNAVAILABLE, OTHER,
    /** No in-app recognizer worked: the caller should open the system speech dialog instead. */
    USE_SYSTEM_DIALOG,
}

/**
 * Speech-to-text with Android's SpeechRecognizer.
 *
 * Phones differ a lot here (on-device models without the language, a default "speech services"
 * recognizer without a language pack, OEM services...), so recognizers are tried in order and
 * the next one is used when one fails before hearing anything:
 * 1. the on-device recognizer (Android 12+; audio never leaves the phone),
 * 2. the phone's default recognizer,
 * 3. the Google app's recognizer, if installed.
 * If none works, [VoiceError.USE_SYSTEM_DIALOG] asks the caller to open the system dialog.
 * The non-on-device recognizers may process audio on their provider's servers (PRIVACY_DATA_MAP).
 * Main thread only.
 */
class VoiceInput(private val context: Context) {
    private val mutableState = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = mutableState
    private var recognizer: SpeechRecognizer? = null
    private var candidates: List<() -> SpeechRecognizer?> = emptyList()
    private var attempt = 0
    private var heardSomething = false
    private var languageTag = "tr-TR"
    private var onFinal: (String) -> Unit = {}
    private var onError: (VoiceError) -> Unit = {}

    /** Some way to recognise speech exists (in-app recognizer or the system dialog). */
    val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context) || onDeviceAvailable() || googleAppInstalled() ||
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null

    private fun onDeviceAvailable() = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    private fun googleAppInstalled() = runCatching { context.packageManager.getPackageInfo(GOOGLE_APP, 0) }.isSuccess

    fun start(languageTag: String, onFinal: (String) -> Unit, onError: (VoiceError) -> Unit) {
        this.languageTag = languageTag
        this.onFinal = onFinal
        this.onError = onError
        val list = ArrayList<() -> SpeechRecognizer?>()
        if (onDeviceAvailable() && Build.VERSION.SDK_INT >= 31) list += { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }
        if (SpeechRecognizer.isRecognitionAvailable(context)) list += { SpeechRecognizer.createSpeechRecognizer(context) }
        if (googleAppInstalled()) list += { SpeechRecognizer.createSpeechRecognizer(context, ComponentName(GOOGLE_APP, GOOGLE_SERVICE)) }
        candidates = list
        attempt = -1
        next()
    }

    private fun next() {
        destroyRecognizer()
        attempt++
        val factory = candidates.getOrNull(attempt)
        if (factory == null) {
            mutableState.value = VoiceState.Idle
            onError(VoiceError.USE_SYSTEM_DIALOG)
            return
        }
        val r = runCatching { factory() }.getOrNull()
        if (r == null) { next(); return }
        recognizer = r
        heardSomething = false
        r.setRecognitionListener(listener)
        mutableState.value = VoiceState.Listening()
        runCatching { r.startListening(recognizerIntent(context, languageTag)) }.onFailure {
            Log.w(TAG, "startListening failed on attempt $attempt", it)
            next()
        }
    }

    /** Stops listening and delivers what was heard so far. */
    fun stop() { recognizer?.stopListening() }

    /** Closes the microphone and discards the transcript. */
    fun cancel() {
        recognizer?.cancel()
        destroyRecognizer()
        mutableState.value = VoiceState.Idle
    }

    fun destroy() { destroyRecognizer(); mutableState.value = VoiceState.Idle }

    private fun destroyRecognizer() {
        recognizer?.let { runCatching { it.setRecognitionListener(null); it.destroy() } }
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() { heardSomething = true }
        override fun onRmsChanged(rmsdB: Float) {
            val s = mutableState.value as? VoiceState.Listening ?: return
            mutableState.value = s.copy(level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            val s = mutableState.value as? VoiceState.Listening ?: return
            if (text.isNotBlank()) { heardSomething = true; mutableState.value = s.copy(partial = text) }
        }
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            val partial = (mutableState.value as? VoiceState.Listening)?.partial.orEmpty()
            mutableState.value = VoiceState.Idle
            destroyRecognizer()
            val heard = text.ifBlank { partial.trim() }
            if (heard.isNotEmpty()) onFinal(heard) else onError(VoiceError.NO_MATCH)
        }
        override fun onError(error: Int) {
            Log.w(TAG, "recognizer attempt $attempt failed: error=$error heard=$heardSomething")
            val userSide = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            // The recognizer itself failed before hearing anything: try the next one.
            if (!heardSomething && !userSide && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                next()
                return
            }
            mutableState.value = VoiceState.Idle
            destroyRecognizer()
            onError(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceError.NO_MATCH
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> VoiceError.NETWORK
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceError.PERMISSION
                    else -> VoiceError.OTHER
                },
            )
        }
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        private const val TAG = "EfAiVoice"
        private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"
        private const val GOOGLE_SERVICE = "com.google.android.voicesearch.serviceapi.GoogleRecognitionService"

        fun recognizerIntent(context: Context, languageTag: String): Intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
    }
}
