package app.efai.core.designsystem.voice

import android.Manifest
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.efai.core.designsystem.EfAiColors
import app.efai.core.designsystem.R
import kotlinx.coroutines.launch

/** One screen's microphone: permission, errors, lifecycle and the live transcript. */
class VoiceController internal constructor(
    private val input: VoiceInput,
    val state: State<VoiceState>,
    val available: Boolean,
    private val onToggle: () -> Unit,
) {
    val listening: VoiceState.Listening? get() = state.value as? VoiceState.Listening
    /** Mic tapped: start (asking for permission the first time) or finish listening. */
    fun toggle() = onToggle()
    /** Close the microphone and drop what was heard. */
    fun cancel() = input.cancel()
}

/**
 * @param languageTag recognition language (BCP 47), read when listening starts.
 * @param onListeningChanged lets the scene show the avatar's "listening" mood.
 * @param beforeStart e.g. stop an answer being read aloud.
 * @param onFinal the recognised sentence.
 */
@Composable
fun rememberVoiceController(
    languageTag: suspend () -> String,
    onListeningChanged: (Boolean) -> Unit,
    beforeStart: () -> Unit,
    onFinal: (String) -> Unit,
): VoiceController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val input = remember { VoiceInput(context) }
    val state = input.state.collectAsStateWithLifecycle()
    val available = remember { input.isAvailable }
    val final by rememberUpdatedState(onFinal)
    val listeningChanged by rememberUpdatedState(onListeningChanged)
    val language by rememberUpdatedState(languageTag)
    val before by rememberUpdatedState(beforeStart)

    DisposableEffect(Unit) { onDispose { input.destroy(); listeningChanged(false) } }
    LaunchedEffect(state.value is VoiceState.Listening) { listeningChanged(state.value is VoiceState.Listening) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { input.cancel() }

    fun toast(r: Int) = Toast.makeText(context, r, Toast.LENGTH_SHORT).show()
    // Last resort when no in-app recognizer works on this phone: the system speech dialog.
    val systemDialog = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
        if (heard.isNotEmpty()) final(heard)
    }
    fun start() {
        before()
        scope.launch {
            input.start(
                languageTag = language(),
                onFinal = { final(it) },
                onError = handler@{ err ->
                    if (err == VoiceError.USE_SYSTEM_DIALOG) {
                        scope.launch {
                            val ok = runCatching { systemDialog.launch(VoiceInput.recognizerIntent(context, language())) }.isSuccess
                            if (!ok) toast(R.string.voice_unavailable)
                        }
                        return@handler
                    }
                    toast(
                        when (err) {
                            VoiceError.NO_MATCH -> R.string.voice_no_match
                            VoiceError.NETWORK -> R.string.voice_network
                            VoiceError.PERMISSION -> R.string.voice_permission_denied
                            VoiceError.UNAVAILABLE -> R.string.voice_unavailable
                            VoiceError.OTHER, VoiceError.USE_SYSTEM_DIALOG -> R.string.voice_error
                        },
                    )
                },
            )
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else toast(R.string.voice_permission_denied)
    }
    return remember(input) {
        VoiceController(input, state, available) {
            when {
                input.state.value is VoiceState.Listening -> input.stop()
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> start()
                else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}

/** The round gold mic button (pulses with the voice level and becomes "stop" while listening). */
@Composable
fun VoiceMicButton(voice: VoiceController, modifier: Modifier = Modifier.size(52.dp)) {
    val listening = voice.listening
    val pulse = 1f + 0.18f * (listening?.level ?: 0f)
    FilledIconButton(
        onClick = voice::toggle,
        modifier = modifier.graphicsLayer { scaleX = pulse; scaleY = pulse },
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = EfAiColors.accent, contentColor = EfAiColors.onAccent),
    ) {
        if (listening != null) Icon(Icons.Filled.Stop, stringResource(R.string.voice_stop_listening))
        else Icon(Icons.Filled.Mic, stringResource(R.string.voice_mic))
    }
}
