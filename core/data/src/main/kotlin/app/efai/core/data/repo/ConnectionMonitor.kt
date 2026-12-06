package app.efai.core.data.repo

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import app.efai.core.data.net.BackendClient
import app.efai.core.data.net.ChatErrorKind
import app.efai.core.data.net.ChatException
import app.efai.domain.model.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Honest connection status: device network + what the backend's /v1/status says. Distinguishes
 * offline, not configured, limited (some model roles cooling down), quota and server problems.
 */
class ConnectionMonitor(
    context: Context,
    private val client: BackendClient,
    private val scope: CoroutineScope,
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _state = MutableStateFlow(ConnectionState.UNKNOWN)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()
    private val _online = MutableStateFlow(isOnlineNow())
    val online: StateFlow<Boolean> = _online.asStateFlow()
    private var checkJob: Job? = null
    private val _naturalVoice = MutableStateFlow<Boolean?>(null)
    /** Whether the server offers natural read-aloud (/v1/speech) per its last /v1/status; null = not known yet. */
    val naturalVoice: StateFlow<Boolean?> = _naturalVoice.asStateFlow()

    init {
        runCatching {
            cm?.registerNetworkCallback(
                NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) { _online.value = true; refresh() }
                    override fun onLost(network: Network) { _online.value = isOnlineNow(); if (!_online.value) _state.value = ConnectionState.OFFLINE }
                },
            )
        }
    }

    private fun isOnlineNow(): Boolean {
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Re-checks the backend (debounced). */
    fun refresh() {
        checkJob?.cancel()
        checkJob = scope.launch {
            delay(300)
            if (!isOnlineNow()) { _state.value = ConnectionState.OFFLINE; return@launch }
            _state.value = try {
                val s = client.status()
                _naturalVoice.value = s.speech
                when {
                    !s.configured -> ConnectionState.NOT_CONFIGURED
                    s.roles.values.none { it } -> ConnectionState.SERVER_UNAVAILABLE
                    s.roles.values.any { !it } -> ConnectionState.LIMITED
                    else -> ConnectionState.CONNECTED
                }
            } catch (e: ChatException) {
                stateFor(e.kind)
            }
        }
    }

    /** Lets request failures update the status immediately. */
    fun report(kind: ChatErrorKind) { _state.value = stateFor(kind) }

    private fun stateFor(kind: ChatErrorKind) = when (kind) {
        ChatErrorKind.OFFLINE -> if (isOnlineNow()) ConnectionState.SERVER_UNAVAILABLE else ConnectionState.OFFLINE
        ChatErrorKind.NOT_CONFIGURED, ChatErrorKind.NO_BACKEND_URL -> ConnectionState.NOT_CONFIGURED
        ChatErrorKind.QUOTA_EXHAUSTED -> ConnectionState.QUOTA_EXHAUSTED
        ChatErrorKind.RATE_LIMITED -> ConnectionState.LIMITED
        else -> ConnectionState.SERVER_UNAVAILABLE
    }
}
