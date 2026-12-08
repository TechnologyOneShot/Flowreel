package com.flowreel.core.common.dispatcher

import kotlinx.coroutines.CoroutineDispatcher

/**
 * Rule 13 — structured concurrency, testable by construction: code depends on
 * this interface, never on [kotlinx.coroutines.Dispatchers] directly, so unit
 * tests can bind a fake that runs everything on a single test dispatcher
 * instead of touching real threads.
 */
interface DispatcherProvider {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
    val unconfined: CoroutineDispatcher
}
