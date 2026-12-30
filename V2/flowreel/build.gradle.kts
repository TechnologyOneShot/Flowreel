// Top-level build file. Plugins are declared here (with `apply false`) and
// applied individually in each module's own build.gradle.kts — this keeps
// the plugin classpath resolved once for the whole build (Section 57).
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

// Section 51 — Compose compiler: treat the immutable domain models as stable (see
// stability_config.conf), and, when asked, emit the compiler's reports so that
// recomposition problems can be found without guessing:
//   ./gradlew :feature:home:assembleRelease -Pflowreel.composeReports
//   → <module>/build/compose_reports and compose_metrics
subprojects {
    plugins.withId("org.jetbrains.kotlin.plugin.compose") {
        extensions.configure<org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension> {
            stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("stability_config.conf"))
            if (providers.gradleProperty("flowreel.composeReports").isPresent) {
                reportsDestination.set(layout.buildDirectory.dir("compose_reports"))
                metricsDestination.set(layout.buildDirectory.dir("compose_metrics"))
            }
        }
    }
}
