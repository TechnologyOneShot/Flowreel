package com.flowreel.feature.watch

import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the Loading -> Success | Error transitions of the Watch screen and the one rule that makes Retry safe:
 * **at most one load runs at a time**.
 *
 * The Watch screen used to wire its error "Retry" button to `onBackClick`, so pressing Retry navigated away.
 * Now Retry re-fetches the SAME video (same ViewModel, same id, same back-stack entry):
 *
 *  - it is accepted only from [WatchUiState.Error] — not while a load is running, not when it has succeeded;
 *  - it moves to [WatchUiState.Loading] at once, which clears the previous error from the screen;
 *  - if it fails again, the screen shows THAT failure (not the old one, not a generic message);
 *  - rapid extra taps while a retry is in flight are ignored, so there is never a duplicate request.
 *
 * [onLoaded] is `suspend` because the follow-up work (starting playback) suspends; the load counts as running until
 * it has finished, so a second load cannot start in the middle of it.
 *
 * `state` is the ViewModel's own state holder: other code (watch-later, related videos, ...) updates it too,
 * so this class writes to it instead of keeping a copy. Kept free of Android types so it can be unit-tested
 * on the JVM.
 */
internal class VideoLoadController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<WatchUiState>,
    private val fetch: suspend () -> DataResult<Video>,
    private val onLoaded: suspend (Video) -> Unit,
) {
    private var job: Job? = null

    /** First load. Returns `false` if a load is already running. */
    fun start(): Boolean = launchLoad()

    /** Retry after a failure. Returns `true` only if a new load was started. */
    fun retry(): Boolean = if (state.value is WatchUiState.Error) launchLoad() else false

    private fun launchLoad(): Boolean {
        if (job?.isActive == true) return false
        state.value = WatchUiState.Loading
        job = scope.launch {
            when (val result = fetch()) {
                is DataResult.Success -> {
                    state.value = WatchUiState.Success(video = result.data)
                    onLoaded(result.data)
                }
                is DataResult.Error -> state.value = WatchUiState.Error(result.error)
            }
        }
        return true
    }
}
