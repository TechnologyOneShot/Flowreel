package com.flowreel.feature.watch

import com.flowreel.core.common.result.DataResult
import com.flowreel.core.model.Video
import com.flowreel.core.model.error.DomainError
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Test

/**
 * Real state transitions of the Watch screen's load / Retry, recorded as they happen (Unconfined dispatch makes
 * each step synchronous, so what is asserted is exactly the sequence the UI would be given).
 */
class VideoLoadControllerTest {

    private val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())

    @After
    fun tearDown() = scope.cancel()

    private val offline = DomainError.Network("No internet")
    private val gone = DomainError.NotFound("No such video")

    private fun failure(e: DomainError): suspend () -> DataResult<Video> = { DataResult.Error(e) }
    private fun success(v: Video): suspend () -> DataResult<Video> = { DataResult.Success(v) }

    private class Fixture(
        scope: CoroutineScope,
        private val answers: ArrayDeque<suspend () -> DataResult<Video>>,
        private val afterLoaded: CompletableDeferred<Unit>? = null,
    ) {
        val state = MutableStateFlow<WatchUiState>(WatchUiState.Loading)
        val seen = mutableListOf<WatchUiState>()
        var fetchCalls = 0
        val loaded = mutableListOf<Video>()
        val controller = VideoLoadController(
            scope = scope,
            state = state,
            fetch = { fetchCalls++; answers.removeFirst().invoke() },
            onLoaded = { loaded += it; afterLoaded?.await() },
        )

        init {
            scope.launch(Dispatchers.Unconfined) { state.collect { seen += it } }
        }

        fun labels() = seen.map {
            when (it) {
                is WatchUiState.Loading -> "Loading"
                is WatchUiState.Success -> "Success"
                is WatchUiState.Error -> "Error"
            }
        }

        fun error() = (state.value as WatchUiState.Error).error
    }

    private fun fixture(
        vararg answers: suspend () -> DataResult<Video>,
        in_: CoroutineScope = scope,
        afterLoaded: CompletableDeferred<Unit>? = null,
    ) = Fixture(in_, ArrayDeque(answers.toList()), afterLoaded)

    @Test
    fun `the first load failing shows the real error and nothing was loaded`() {
        val f = fixture(failure(offline))

        f.controller.start()

        assertThat(f.labels()).containsExactly("Loading", "Error").inOrder()
        assertThat(f.error()).isEqualTo(offline)
        assertThat(f.fetchCalls).isEqualTo(1)
        assertThat(f.loaded).isEmpty()
    }

    @Test
    fun `retry after the network recovers goes Loading then Success and the error is gone`() {
        val video = testVideo("v1")
        val f = fixture(failure(offline), success(video))
        f.controller.start()

        val started = f.controller.retry()

        assertThat(started).isTrue()
        assertThat(f.labels()).containsExactly("Loading", "Error", "Loading", "Success").inOrder()
        assertThat((f.state.value as WatchUiState.Success).video).isEqualTo(video)
        assertThat(f.loaded).containsExactly(video)
        assertThat(f.fetchCalls).isEqualTo(2)
    }

    @Test
    fun `retry for a video that does not exist shows that real error, not the old one, and can be retried again`() {
        val video = testVideo("v1")
        val f = fixture(failure(offline), failure(gone), success(video))
        f.controller.start()
        assertThat(f.error()).isEqualTo(offline)

        f.controller.retry()
        assertThat(f.error()).isEqualTo(gone)                       // the NEW failure is shown
        assertThat(f.labels()).containsExactly("Loading", "Error", "Loading", "Error").inOrder()

        assertThat(f.controller.retry()).isTrue()                    // and the screen is still retryable
        assertThat(f.state.value).isInstanceOf(WatchUiState.Success::class.java)
    }

    @Test
    fun `many rapid retry taps start exactly one more request`() {
        val video = testVideo("v1")
        val gate = CompletableDeferred<DataResult<Video>>()
        val f = fixture(failure(offline), { gate.await() })
        f.controller.start()

        val accepted = List(10) { f.controller.retry() }

        assertThat(accepted.count { it }).isEqualTo(1)
        assertThat(f.fetchCalls).isEqualTo(2)                        // 1 initial + exactly 1 retry
        assertThat(f.state.value).isEqualTo(WatchUiState.Loading)    // the error is cleared while it runs

        gate.complete(DataResult.Success(video))
        assertThat(f.state.value).isInstanceOf(WatchUiState.Success::class.java)
        assertThat(f.fetchCalls).isEqualTo(2)                        // the extra taps did not queue anything
        assertThat(f.loaded).containsExactly(video)
    }

    @Test
    fun `retry is ignored while the first load is still running`() {
        val gate = CompletableDeferred<DataResult<Video>>()
        val f = fixture({ gate.await() })
        f.controller.start()

        assertThat(f.controller.retry()).isFalse()                   // still Loading: nothing to retry
        assertThat(f.fetchCalls).isEqualTo(1)

        gate.complete(DataResult.Success(testVideo()))
        assertThat(f.controller.retry()).isFalse()                   // Success: nothing to retry either
        assertThat(f.fetchCalls).isEqualTo(1)
    }

    @Test
    fun `a second start while a load is running is ignored`() {
        val gate = CompletableDeferred<DataResult<Video>>()
        val f = fixture({ gate.await() })

        assertThat(f.controller.start()).isTrue()
        assertThat(f.controller.start()).isFalse()
        assertThat(f.fetchCalls).isEqualTo(1)
    }

    @Test
    fun `another Watch screen loading a related video does not disturb this screen's retry`() {
        // A fails; the user opens related video B (its own controller); back on A, Retry still works for A.
        val a = fixture(failure(offline), success(testVideo("A")))
        val b = fixture(success(testVideo("B")))
        a.controller.start()

        b.controller.start()
        assertThat(b.state.value).isInstanceOf(WatchUiState.Success::class.java)
        assertThat(a.error()).isEqualTo(offline)                     // A untouched while B was on top

        assertThat(a.controller.retry()).isTrue()
        assertThat((a.state.value as WatchUiState.Success).video.id).isEqualTo("A")
        assertThat(b.fetchCalls).isEqualTo(1)                        // and A's retry did not re-fetch B
    }

    @Test
    fun `the load counts as running until its follow-up work has finished`() {
        // onLoaded starts playback, which suspends: the details are on screen already, but a second load must not
        // begin in the middle of it.
        val gate = CompletableDeferred<Unit>()
        val f = fixture(success(testVideo()), success(testVideo()), afterLoaded = gate)

        assertThat(f.controller.start()).isTrue()
        assertThat(f.state.value).isInstanceOf(WatchUiState.Success::class.java)
        assertThat(f.controller.start()).isFalse()                   // still running its follow-up work

        gate.complete(Unit)
        assertThat(f.controller.start()).isTrue()                    // finished: a new load may start
    }

    @Test
    fun `when the ViewModel is cleared mid-load, nothing is written afterwards`() {
        val child = CoroutineScope(Dispatchers.Unconfined + Job())
        val gate = CompletableDeferred<DataResult<Video>>()
        val f = fixture({ gate.await() }, in_ = child)
        f.controller.start()

        child.cancel()
        gate.complete(DataResult.Success(testVideo()))

        assertThat(f.state.value).isEqualTo(WatchUiState.Loading)
        assertThat(f.loaded).isEmpty()
    }
}
