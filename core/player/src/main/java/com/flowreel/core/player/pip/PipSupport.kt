package com.flowreel.core.player.pip

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class PipEligibility(
    val isEligible: Boolean = false,
    val aspectRatioWidth: Int = 16,
    val aspectRatioHeight: Int = 9,
)

/**
 * Section 12 — whether leaving the app right now should enter Picture-in-Picture.
 *
 * There is ONE of these for the whole app but SEVERAL Watch screens can exist at once (A -> related B ->
 * related C all stay on the back stack). So eligibility belongs to whichever screen is currently on top, and
 * only that screen may change it:
 *
 *  - [claim] makes `owner` the owner (replacing whoever held it) and sets eligibility for ITS video;
 *  - [release] clears eligibility ONLY if `owner` still is the owner.
 *
 * The second rule is the point. Before, every WatchViewModel cleared eligibility unconditionally in
 * `onCleared()`, and a popped screen's ViewModel is cleared AFTER the screen beneath it has already resumed
 * and claimed eligibility — so going back from B to A switched PiP off for A. A stale release is now a no-op.
 *
 * `owner` is compared by identity; callers pass `this`.
 */
@Singleton
class PipSupport @Inject constructor() {

    private val lock = Any()
    private var owner: Any? = null

    private val _eligibility = MutableStateFlow(PipEligibility())
    val eligibility: StateFlow<PipEligibility> = _eligibility.asStateFlow()

    private val _isInPipMode = MutableStateFlow(false)
    val isInPipMode: StateFlow<Boolean> = _isInPipMode.asStateFlow()

    /** For tests: who currently owns eligibility. */
    internal val currentOwner: Any? get() = synchronized(lock) { owner }

    /**
     * [owner] is now the active screen. [eligible] reflects ITS video's `pipAllowed` capability; a screen whose
     * video does not allow PiP still claims (with `eligible = false`) so that a stale screen cannot enable it.
     */
    fun claim(owner: Any, eligible: Boolean, aspectRatioWidth: Int = 16, aspectRatioHeight: Int = 9) {
        synchronized(lock) {
            this.owner = owner
            _eligibility.value =
                if (eligible) PipEligibility(true, aspectRatioWidth, aspectRatioHeight) else PipEligibility()
        }
    }

    /** Returns `true` if it changed anything. A screen that is not the current owner has nothing to release. */
    fun release(owner: Any): Boolean {
        synchronized(lock) {
            if (this.owner !== owner) return false
            this.owner = null
            _eligibility.value = PipEligibility()
            return true
        }
    }

    /** Mirrors the Activity's real PiP state; independent of who owns eligibility. */
    fun setInPipMode(inPipMode: Boolean) {
        _isInPipMode.value = inPipMode
    }
}
