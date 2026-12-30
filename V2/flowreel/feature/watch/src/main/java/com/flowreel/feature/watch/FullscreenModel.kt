package com.flowreel.feature.watch

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Whether the Watch screen is showing the in-app fullscreen player.
 *
 * It lives in the ViewModel, not in `remember`, on purpose: the ViewModel survives rotation, so fullscreen
 * (like the playback position, which belongs to the one shared player) is not lost when the device turns.
 * Fullscreen never creates a second player or a second PlayerView — the screen just lays the SAME
 * PlayerSurface out over the whole window while this is true.
 *
 * Kept free of Android types so it can be unit-tested on the JVM.
 */
internal class FullscreenModel {
    private val _isFullscreen = MutableStateFlow(false)
    val isFullscreen: StateFlow<Boolean> = _isFullscreen.asStateFlow()

    fun enter() {
        _isFullscreen.value = true
    }

    fun exit() {
        _isFullscreen.value = false
    }

    fun toggle() {
        _isFullscreen.update { !it }
    }
}
