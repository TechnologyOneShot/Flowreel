package com.flowreel.core.common

import com.flowreel.core.common.config.BackendConfig
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BackendConfigTest {

    private fun api(url: String, local: Boolean = false) = BackendConfig.problemsWith("api", url, requireTrailingSlash = true, allowCleartextLocal = local)

    // ------------------------------------------------------------ placeholder detection: by HOST, not by substring

    @Test
    fun `the reserved example domains and their subdomains are placeholders`() {
        for (u in listOf("https://api.flowreel.example.com/v1/", "https://example.com/", "https://auth.example.org/", "https://a.b.example.net/x/")) {
            assertThat(BackendConfig.isPlaceholderUrl(u)).isTrue()
        }
    }

    @Test
    fun `the reserved TLDs are placeholders`() {
        for (u in listOf("https://api.myapp.example/", "https://api.myapp.test/", "https://api.myapp.invalid/")) {
            assertThat(BackendConfig.isPlaceholderUrl(u)).isTrue()
        }
    }

    @Test
    fun `a real host whose name merely CONTAINS the text example dot com is not a placeholder`() {
        // The old check was apiBaseUrl.contains("example.com"): these would have silently switched the app to demo data.
        for (u in listOf("https://api.myexample.company/v1/", "https://example.community/", "https://notexample.com/v1/", "https://api.example.com.evil.io/")) {
            assertThat(BackendConfig.isPlaceholderUrl(u)).isFalse()
        }
    }

    @Test
    fun `a text that merely mentions example dot com in the path or query is not a placeholder`() {
        assertThat(BackendConfig.isPlaceholderUrl("https://api.real-service.io/v1/?ref=example.com")).isFalse()
        assertThat(BackendConfig.isPlaceholderUrl("https://api.real-service.io/example.com/")).isFalse()
    }

    @Test
    fun `local development hosts are not placeholders`() {
        for (u in listOf("http://10.0.2.2:8080/v1/", "http://localhost:3000/", "http://127.0.0.1/")) {
            assertThat(BackendConfig.isPlaceholderUrl(u)).isFalse()
        }
    }

    @Test
    fun `host parsing is case-insensitive and tolerates surrounding whitespace`() {
        assertThat(BackendConfig.hostOf("  HTTPS://API.Example.COM/v1/ ")).isEqualTo("api.example.com")
        assertThat(BackendConfig.isPlaceholderUrl("HTTPS://API.EXAMPLE.COM/")).isTrue()
    }

    @Test
    fun `garbage has no host and is not a placeholder`() {
        assertThat(BackendConfig.hostOf("not a url")).isNull()
        assertThat(BackendConfig.hostOf("")).isNull()
        assertThat(BackendConfig.isPlaceholderUrl("not a url")).isFalse()
        assertThat(BackendConfig.isPlaceholderHost(null)).isFalse()
    }

    // ------------------------------------------------------------ validation: missing and malformed values

    @Test
    fun `a good https API base URL has no problems, with or without a path`() {
        assertThat(api("https://api.real-service.io/v1/")).isEmpty()
        assertThat(api("https://api.real-service.io:8443/")).isEmpty()
    }

    @Test
    fun `an empty or blank value is reported as empty`() {
        assertThat(api("")).containsExactly("api is empty")
        assertThat(api("   ")).containsExactly("api is empty")
    }

    @Test
    fun `a missing trailing slash is caught before Retrofit crashes on it`() {
        assertThat(api("https://api.real-service.io/v1")).containsExactly("api must end with '/'")
    }

    @Test
    fun `malformed URLs are reported, not thrown`() {
        assertThat(api("not a url")).isNotEmpty()
        assertThat(api("https://")).isNotEmpty()
        assertThat(api("ftp://files.real-service.io/")).isNotEmpty()
        assertThat(api("https://api.real service.io/")).isNotEmpty()
    }

    @Test
    fun `cleartext http is refused unless it is a local host in a debug build`() {
        assertThat(api("http://api.real-service.io/v1/")).isNotEmpty()
        assertThat(api("http://api.real-service.io/v1/", local = true)).isNotEmpty()       // debug, but not a local host
        assertThat(api("http://10.0.2.2:8080/v1/")).isNotEmpty()                           // local host, but release
        assertThat(api("http://10.0.2.2:8080/v1/", local = true)).isEmpty()                // the one accepted case
    }

    @Test
    fun `credentials, queries and fragments in the address are refused`() {
        assertThat(api("https://user:pw@api.real-service.io/v1/")).isNotEmpty()
        assertThat(api("https://api.real-service.io/v1/?key=1")).isNotEmpty()
        assertThat(api("https://api.real-service.io/v1/#frag")).isNotEmpty()
    }

    @Test
    fun `the OIDC issuer does not need a trailing slash`() {
        assertThat(BackendConfig.problemsWith("issuer", "https://auth.real-service.io", requireTrailingSlash = false, allowCleartextLocal = false)).isEmpty()
    }

    @Test
    fun `a client id must be present and free of whitespace`() {
        assertThat(BackendConfig.problemsWithClientId("flowreel-android")).isEmpty()
        assertThat(BackendConfig.problemsWithClientId("")).isNotEmpty()
        assertThat(BackendConfig.problemsWithClientId("two words")).isNotEmpty()
    }

    // ------------------------------------------------------------ what the user is told

    @Test
    fun `demo and real backends are labelled differently and the label never claims a server in demo mode`() {
        assertThat(BackendConfig.backendLabel("https://api.flowreel.example.com/v1/", demoMode = true)).isEqualTo("Demo (built-in sample data)")
        assertThat(BackendConfig.backendLabel("https://api.real-service.io/v1/", demoMode = false)).isEqualTo("api.real-service.io")
        assertThat(BackendConfig.backendLabel("not a url", demoMode = false)).isEqualTo("Unknown")
    }

    @Test
    fun `open content has its own label, and a real backend is never called open content`() {
        assertThat(BackendConfig.backendLabel("https://api.flowreel.example.com/v1/", demoMode = true, openContent = true)).isEqualTo("Open content (PeerTube + Internet Archive)")
        assertThat(BackendConfig.backendLabel("https://api.real-service.io/v1/", demoMode = false, openContent = true)).isEqualTo("api.real-service.io")
    }
}
