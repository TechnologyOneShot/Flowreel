package com.flowreel.core.common.config

import java.net.URI

/**
 * Rules for the backend configuration (API base URL, OIDC issuer, client id), in one pure place so they can be
 * unit-tested. The same rules are applied by app/build.gradle.kts at BUILD time (a typo fails the build with a
 * message) and by the app at STARTUP (so a build that somehow got past that still fails loudly instead of crashing
 * obscurely inside Retrofit or quietly serving fake data). `scripts/build_config_check.py` keeps the placeholder
 * lists here and in the Gradle script identical.
 *
 * "Placeholder" means a name that can NEVER answer: the reserved example domains and the reserved TLDs (RFC 2606 /
 * 6761). It is decided from the URL's HOST, never from a substring of the URL — `https://api.myexample.company/`
 * contains the text "example.com" but is a real-looking host and must not be mistaken for a placeholder (which
 * would silently switch the app into demo mode with fake data).
 */
object BackendConfig {

    private val reservedDomains = listOf("example.com", "example.org", "example.net")
    private val reservedSuffixes = listOf(".example", ".test", ".invalid")
    private val localHosts = listOf("localhost", "127.0.0.1", "10.0.2.2")

    /** The URL's host, lower-cased, or `null` if it has none or the URL does not parse. */
    fun hostOf(url: String): String? =
        runCatching { URI(url.trim()).host?.lowercase() }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun isPlaceholderHost(host: String?): Boolean {
        if (host == null) return false
        return reservedDomains.any { host == it || host.endsWith(".$it") } || reservedSuffixes.any { host.endsWith(it) }
    }

    fun isPlaceholderUrl(url: String): Boolean = isPlaceholderHost(hostOf(url))

    /**
     * Why [url] cannot be used as a backend address, or an empty list if it can. [requireTrailingSlash] is for the
     * API base URL (Retrofit refuses one without). Cleartext `http` is accepted only for the local development
     * hosts, and only when [allowCleartextLocal] is set (debug builds).
     */
    fun problemsWith(name: String, url: String, requireTrailingSlash: Boolean, allowCleartextLocal: Boolean): List<String> {
        if (url.isBlank()) return listOf("$name is empty")
        val problems = mutableListOf<String>()
        if (url.any { it.isWhitespace() }) problems += "$name contains whitespace"
        val uri = runCatching { URI(url) }.getOrNull() ?: return problems + "$name is not a valid URL"
        val host = uri.host?.lowercase()
        if (host.isNullOrEmpty()) problems += "$name has no host"
        when (uri.scheme?.lowercase()) {
            "https" -> Unit
            "http" -> if (!allowCleartextLocal || host !in localHosts) {
                problems += "$name uses http; only https is accepted" + if (allowCleartextLocal) " (http is allowed just for $localHosts)" else ""
            }
            else -> problems += "$name must start with https:// (found '${uri.scheme}')"
        }
        if (uri.rawQuery != null || uri.rawFragment != null) problems += "$name must not contain a query or fragment"
        if (uri.rawUserInfo != null) problems += "$name must not contain credentials"
        if (requireTrailingSlash && !url.endsWith("/")) problems += "$name must end with '/'"
        return problems
    }

    fun problemsWithClientId(clientId: String): List<String> =
        if (clientId.isBlank() || clientId.any { it.isWhitespace() }) listOf("the OIDC client id must be non-blank and contain no whitespace") else emptyList()

    /** What Settings shows for the backend in use. */
    fun backendLabel(apiBaseUrl: String, demoMode: Boolean, openContent: Boolean = false): String = when {
        demoMode && openContent -> "Open content (PeerTube + Internet Archive)"
        demoMode -> "Demo (built-in sample data)"
        else -> hostOf(apiBaseUrl) ?: "Unknown"
    }
}
