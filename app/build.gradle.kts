import java.io.StringReader
import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// ---- Build-time configuration (Section 57) ---------------------------------
// Public, non-secret values only. Override per environment without editing
// this file, e.g.:
//   ./gradlew :app:assembleRelease -Pflowreel.apiBaseUrl=https://api.your-domain.tld/v1/ \
//       -Pflowreel.oidcIssuerUrl=https://auth.your-domain.tld/ -Pflowreel.oidcClientId=<your public client id>
// Every value is VALIDATED below, so a typo fails the BUILD with a message instead of crashing the app on launch
// or silently turning into demo data. These are the same rules as BackendConfig in :core:common (which the app
// also applies at startup); scripts/build_config_check.py keeps the placeholder lists identical.
val apiBaseUrl = (findProperty("flowreel.apiBaseUrl") as String?) ?: "https://api.flowreel.example.com/v1/"
val oidcIssuerUrl = (findProperty("flowreel.oidcIssuerUrl") as String?) ?: "https://auth.flowreel.example.com/"
val oidcClientId = (findProperty("flowreel.oidcClientId") as String?) ?: "flowreel-android"
val appVersionName = (findProperty("flowreel.versionName") as String?) ?: "0.7.0"
val appVersionCode = (findProperty("flowreel.versionCode") as String?)?.toIntOrNull() ?: 1

// A flag must be exactly "true" or "false": anything else (yes, 1, True, a typo) used to be ignored without a word.
fun booleanProperty(name: String): Boolean? = when (val raw = findProperty(name) as String?) {
    null -> null
    "true" -> true
    "false" -> false
    else -> throw GradleException("-P$name must be exactly 'true' or 'false', but was '$raw'.")
}
val allowPlaceholderUrls = booleanProperty("flowreel.allowPlaceholderUrls") ?: false

// "Placeholder" = a name that can never answer. Decided from the HOST, never from a substring of the URL: a real
// host such as api.myexample.company contains the text "example.com" and must not be taken for one.
val reservedPlaceholderDomains = listOf("example.com", "example.org", "example.net")
val reservedPlaceholderSuffixes = listOf(".example", ".test", ".invalid")
val localDevelopmentHosts = listOf("localhost", "127.0.0.1", "10.0.2.2")
fun hostOf(url: String): String? =
    runCatching { URI(url.trim()).host?.lowercase() }.getOrNull()?.takeIf { it.isNotEmpty() }
fun isPlaceholderUrl(url: String): Boolean {
    val host = hostOf(url) ?: return false
    return reservedPlaceholderDomains.any { host == it || host.endsWith(".$it") } || reservedPlaceholderSuffixes.any { host.endsWith(it) }
}
fun backendUrlProblems(name: String, url: String, requireTrailingSlash: Boolean): List<String> {
    if (url.isBlank()) return listOf("$name is empty")
    val problems = mutableListOf<String>()
    if (url.any { it.isWhitespace() }) problems += "$name contains whitespace"
    val uri = runCatching { URI(url) }.getOrNull() ?: return problems + "$name is not a valid URL"
    val host = uri.host?.lowercase()
    if (host.isNullOrEmpty()) problems += "$name has no host"
    when (uri.scheme?.lowercase()) {
        "https" -> Unit
        "http" -> if (host !in localDevelopmentHosts) problems += "$name uses http; only https is accepted (http is allowed just for $localDevelopmentHosts)"
        else -> problems += "$name must start with https:// (found '${uri.scheme}')"
    }
    if (uri.rawQuery != null || uri.rawFragment != null) problems += "$name must not contain a query or fragment"
    if (uri.rawUserInfo != null) problems += "$name must not contain credentials"
    if (requireTrailingSlash && !url.endsWith("/")) problems += "$name must end with '/'"
    return problems
}
run {
    val problems = backendUrlProblems("flowreel.apiBaseUrl", apiBaseUrl, requireTrailingSlash = true) +
        backendUrlProblems("flowreel.oidcIssuerUrl", oidcIssuerUrl, requireTrailingSlash = false) +
        (if (oidcClientId.isBlank() || oidcClientId.any { it.isWhitespace() }) listOf("flowreel.oidcClientId must be non-blank and contain no whitespace") else emptyList())
    if (problems.isNotEmpty()) throw GradleException("Invalid Flowreel backend configuration:\n  - " + problems.joinToString("\n  - "))
}

// Demo mode: the app answers its own API calls with built-in sample content (see DEMO.md). It is on by default
// ONLY while the API host is a reserved placeholder — that host can never answer, so without demo data the app
// would just show an error. Force it with -Pflowreel.demo=true|false; a release build refuses it (see below).
val demoMode = booleanProperty("flowreel.demo") ?: isPlaceholderUrl(apiBaseUrl)

// What fills the app while there is no backend of our own: `open` = real videos from PeerTube and the Internet Archive (read-only,
// see OpenContentInterceptor); `demo` = the built-in sample catalog. A build with a real backend uses neither.
val contentSourceProperty = (findProperty("flowreel.contentSource") as String?) ?: "open"
if (contentSourceProperty != "open" && contentSourceProperty != "demo") {
    throw GradleException("-Pflowreel.contentSource must be exactly 'open' or 'demo', but was '$contentSourceProperty'.")
}
val openContent = demoMode && contentSourceProperty == "open"

// The language the open-content FEED is limited to: `hi` (Hindi, the default), `en` (English) or `any`. A search puts this language first.
val contentLanguage = (findProperty("flowreel.contentLanguage") as String?) ?: "hi"
if (contentLanguage !in listOf("hi", "en", "any")) {
    throw GradleException("-Pflowreel.contentLanguage must be exactly 'hi', 'en' or 'any', but was '$contentLanguage'.")
}

// Signing material is read from a git-ignored keystore.properties or from
// environment variables — never from a committed file (Section 39/57). With
// neither present the release build is simply left unsigned, which is exactly
// what CI wants for its R8 check. Read through `providers` so the
// configuration cache notices when the file changes.
val keystoreProperties = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("keystore.properties"))
        .asText.orNull?.let { load(StringReader(it)) }
}

fun signingValue(property: String, env: String): String? =
    keystoreProperties.getProperty(property) ?: System.getenv(env)

android {
    namespace = "com.flowreel.app"

    // NOTE: compileSdk is declared here, at the `android {}` level — not
    // inside defaultConfig. A real-world project's CI caught a bug where
    // placing it inside defaultConfig let Gradle's outer-scope resolution
    // silently compile against a stale SDK while targetSdk reported the
    // intended one. Keep them as siblings, not nested.
    compileSdk = 36

    defaultConfig {
        applicationId = "com.flowreel.app"
        minSdk = 24
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Public, non-secret base URL only — see SECURITY.md for what may
        // and may not live in BuildConfig.
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")

        // Section 32/39 — OIDC *public client* identifiers: an issuer URL, a
        // client id, and a redirect URI are meant to be public (PKCE is what
        // protects the flow; there is no client secret). These are
        // placeholders — sign-in cannot succeed until they point at a real
        // identity provider. See SECURITY.md.
        buildConfigField("String", "OIDC_ISSUER_URL", "\"$oidcIssuerUrl\"")
        buildConfigField("String", "OIDC_CLIENT_ID", "\"$oidcClientId\"")
        buildConfigField("boolean", "DEMO_MODE", demoMode.toString())
        buildConfigField("boolean", "OPEN_CONTENT", "$openContent")
        buildConfigField("String", "OPEN_CONTENT_LANGUAGE", "\"$contentLanguage\"")
        buildConfigField("String", "OIDC_REDIRECT_URI", "\"com.flowreel.app:/oauth2redirect\"")
        // AppAuth's RedirectUriReceiverActivity needs the scheme as a
        // manifest placeholder, and it must match OIDC_REDIRECT_URI above.
        manifestPlaceholders["appAuthRedirectScheme"] = "com.flowreel.app"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            val storePath = signingValue("storeFile", "FLOWREEL_KEYSTORE_PATH")
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = signingValue("storePassword", "FLOWREEL_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "FLOWREEL_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "FLOWREEL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            applicationIdSuffix = ".debug"
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Unsigned when no keystore is configured (see above).
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // Section 57 — lint is a gate, not a report nobody opens. The first run on
    // a never-compiled codebase will have findings to triage; fix them, or
    // record what you consciously accept with `./gradlew updateLintBaseline`.
    lint {
        abortOnError = true
        checkReleaseBuilds = true
        checkDependencies = true // one report covering every module
        warningsAsErrors = false
        htmlReport = true
        xmlReport = true
        sarifReport = true
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":core:data"))
    implementation(project(":core:player"))
    implementation(project(":core:ui"))
    implementation(project(":feature:home"))
    implementation(project(":feature:search"))
    implementation(project(":feature:watch"))
    implementation(project(":core:download"))
    implementation(project(":feature:library"))
    implementation(project(":feature:downloads"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:profile"))
    implementation(project(":feature:subscriptions"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    implementation(libs.navigation.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // Section 14 (Phase 5) — FlowreelApplication implements Configuration.Provider
    // so WorkManager uses Hilt's WorkerFactory, which is what lets
    // DownloadWorker (an @HiltWorker in :core:download) receive injected
    // dependencies.
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.hilt.work)
    ksp(libs.hilt.work.compiler)

    // Section 6/27 — the single global ImageLoader every AsyncImage in the
    // app uses; configured once in FlowreelApplication.
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    debugImplementation(libs.leakcanary.android)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
}

// Section 57 — a release must not ship pointing at placeholder hosts (it would build, install, and fail every
// request) and must talk https only. This runs before any release variant builds. CI's R8 check passes
// -Pflowreel.allowPlaceholderUrls=true because it only cares that the minified build succeeds, not where it points.
val verifyReleaseConfig by tasks.registering {
    group = "verification"
    description = "Fails a release build that still points at placeholder endpoints, or at cleartext ones."
    val configured = listOf(apiBaseUrl, oidcIssuerUrl)
    val placeholderUrls = configured.filter { isPlaceholderUrl(it) }
    val cleartextUrls = configured.filter { !it.trim().startsWith("https://", ignoreCase = true) }
    val allow = allowPlaceholderUrls
    val demo = demoMode
    doLast {
        if (demo && !allow) {
            throw GradleException(
                "Refusing to build a release with demo mode on: it would ship sample videos and a fake account. " +
                    "Configure a real backend with -Pflowreel.apiBaseUrl=... (or -Pflowreel.allowPlaceholderUrls=true for a CI-only R8 check).",
            )
        }
        if (placeholderUrls.isNotEmpty() && !allow) {
            throw GradleException(
                "Refusing to build a release against placeholder endpoints: $placeholderUrls. " +
                    "Pass real values with -Pflowreel.apiBaseUrl=... -Pflowreel.oidcIssuerUrl=... " +
                    "(or -Pflowreel.allowPlaceholderUrls=true for a CI-only R8 check).",
            )
        }
        if (cleartextUrls.isNotEmpty()) {
            throw GradleException("Refusing to build a release that talks cleartext http: $cleartextUrls. Release builds use https only.")
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseConfig) }
