// Pure Kotlin/JVM on purpose: domain models have no Android dependency, so
// this module builds fast and is trivially unit-testable without Robolectric
// or an emulator (Section 42/43).
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
