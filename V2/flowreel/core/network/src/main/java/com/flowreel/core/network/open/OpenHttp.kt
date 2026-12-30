package com.flowreel.core.network.open

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** An answer the open-content layer cannot give; [status] is what the app is told (404 not found, 502 the source misbehaved, 503 unreachable). */
internal class OpenContentException(val status: Int, message: String) : Exception(message)

/**
 * GETs JSON from a public API and remembers the answer for a minute, so one screen that asks the same question twice (a video's
 * details for the player and for the page) does not hit a volunteer-run server twice.
 */
internal class OpenHttp(
    private val client: OkHttpClient,
    private val json: Json,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val cache = HashMap<String, Pair<Long, JsonElement>>()

    fun getJson(url: HttpUrl): JsonElement {
        val key = url.toString()
        synchronized(cache) {
            val hit = cache[key]
            if (hit != null && clock() - hit.first < TTL_MS) return hit.second
        }
        val request = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", USER_AGENT).build()
        val parsed = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw OpenContentException(if (response.code == 404) 404 else 502, "The source answered HTTP ${response.code}.")
            }
            json.parseToJsonElement(response.body.string())
        }
        synchronized(cache) {
            if (cache.size > 200) cache.clear()
            cache[key] = clock() to parsed
        }
        return parsed
    }

    companion object {
        const val TTL_MS = 60_000L
        const val USER_AGENT = "Flowreel/0.7 (open-content reader; read-only)"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
