package com.flowreel.core.common.logging

/**
 * Section 44 — a single logging seam. Nothing in the app calls
 * android.util.Log directly; everything goes through this interface so the
 * release binding ([NoOpAppLogger]) can guarantee no token, URL, or PII ever
 * reaches logcat.
 */
interface AppLogger {
    fun d(tag: String, message: String)
    fun i(tag: String, message: String)
    fun w(tag: String, message: String, throwable: Throwable? = null)
    fun e(tag: String, message: String, throwable: Throwable? = null)
}
