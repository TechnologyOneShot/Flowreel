package com.flowreel.core.common.logging

import android.util.Log

/** Debug binding — chosen by :app's LoggerModule based on BuildConfig.DEBUG. */
class LogcatAppLogger : AppLogger {
    override fun d(tag: String, message: String) { Log.d(tag, message) }
    override fun i(tag: String, message: String) { Log.i(tag, message) }
    override fun w(tag: String, message: String, throwable: Throwable?) { Log.w(tag, message, throwable) }
    override fun e(tag: String, message: String, throwable: Throwable?) { Log.e(tag, message, throwable) }
}
