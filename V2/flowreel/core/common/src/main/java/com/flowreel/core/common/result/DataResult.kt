package com.flowreel.core.common.result

import com.flowreel.core.model.error.DomainError

/**
 * One outcome type shared by every repository (Section 33 — one source of
 * truth for UI state; Section 29 — typed domain errors, never a raw
 * exception, cross the repository boundary).
 */
sealed interface DataResult<out T> {
    data class Success<T>(val data: T) : DataResult<T>
    data class Error(val error: DomainError) : DataResult<Nothing>
}

inline fun <T, R> DataResult<T>.map(transform: (T) -> R): DataResult<R> = when (this) {
    is DataResult.Success -> DataResult.Success(transform(data))
    is DataResult.Error -> this
}

inline fun <T> DataResult<T>.onSuccess(action: (T) -> Unit): DataResult<T> {
    if (this is DataResult.Success) action(data)
    return this
}

inline fun <T> DataResult<T>.onError(action: (DomainError) -> Unit): DataResult<T> {
    if (this is DataResult.Error) action(error)
    return this
}
