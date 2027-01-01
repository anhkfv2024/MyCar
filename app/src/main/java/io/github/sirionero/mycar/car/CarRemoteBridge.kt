package io.github.sirionero.mycar.car

import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Lightweight command bus from the phone's passenger remote card (`HomeScreen`)
 * to the live car-screen [CarNavigator]. Zero extra VirtualDisplay or video overhead.
 */
internal object CarRemoteBridge {
    sealed interface Action {
        data object OpenHome : Action
        data object OpenMusic : Action
        data object OpenCinema : Action
        data object OpenApps : Action
        data object StartVoice : Action
        data class OpenWeb(val url: String) : Action
    }

    private val _actions = MutableSharedFlow<Action>(extraBufferCapacity = 8)
    val actions: SharedFlow<Action> = _actions.asSharedFlow()

    fun openHome() { _actions.tryEmit(Action.OpenHome) }
    fun openMusic() { _actions.tryEmit(Action.OpenMusic) }
    fun openCinema() { _actions.tryEmit(Action.OpenCinema) }
    fun openApps() { _actions.tryEmit(Action.OpenApps) }
    fun startVoice() { _actions.tryEmit(Action.StartVoice) }

    fun searchCinema(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            openCinema()
            return
        }
        val url = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://m.youtube.com/results?search_query=" + Uri.encode(trimmed)
        }
        CinemaAsks.send(CinemaAsks.Page(url, SystemClock.elapsedRealtime(), agreed = true))
    }

    fun searchWeb(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val url = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://www.google.com/search?q=" + Uri.encode(trimmed)
        }
        _actions.tryEmit(Action.OpenWeb(url))
    }
}
