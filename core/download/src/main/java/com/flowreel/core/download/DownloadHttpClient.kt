package com.flowreel.core.download

import javax.inject.Qualifier

/**
 * Section 39/54 — :core:network already provides an unqualified
 * [okhttp3.OkHttpClient] carrying the app's auth/error/logging interceptors.
 * That client must never be used for a backend-issued signed download URL:
 * the signed URL is pre-authorized via its own query parameters/token, and
 * attaching the app's session bearer token to a request bound for a
 * third-party CDN would leak it to a host that was never meant to see it.
 * This qualifier is what lets Hilt provide a second, deliberately plain,
 * `OkHttpClient` without a binding conflict.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DownloadHttpClient
