package com.flowreel.core.common.logging

/** Release binding: swallows everything so no PII, token, or URL ever reaches logcat. */
class NoOpAppLogger : AppLogger {
    override fun d(tag: String, message: String) = Unit
    override fun i(tag: String, message: String) = Unit
    override fun w(tag: String, message: String, throwable: Throwable?) = Unit
    override fun e(tag: String, message: String, throwable: Throwable?) = Unit
}
