plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.flowreel.core.database"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets {
        // MigrationTestHelper reads the exported schema JSON from the test APK's assets
        // (<dbClass>/<version>.json), so the schemas directory is an androidTest asset root.
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
    ksp {
        arg("room.generateKotlin", "true")
        // Section 20 — with `exportSchema = true`, Room writes one JSON per database
        // version here on every build, and migration tests validate a migration's
        // end-state against those files instead of trusting the migrate() SQL.
        // NOTE: nothing is committed yet — the files only exist after the first
        // successful build, and only the real Room processor may write them (never by hand).
        // CI uploads whatever the build generated as the `room-schemas` artifact; commit it under
        // core/database/schemas/ and re-commit whenever the schema changes. Until then the migration
        // tests report SKIPPED (not passed). CI fails only when committed schemas drift from the build.
        arg("room.schemaLocation", "$projectDir/schemas")
    }
}

dependencies {
    // `api`, not `implementation`: DAOs return Room/Paging/Flow types
    // directly, so those types are part of this module's public surface —
    // consumers (:core:data) need to see them without redeclaring the deps.
    api(libs.room.runtime)
    api(libs.room.ktx)
    api(libs.room.paging)
    ksp(libs.room.compiler)
    api(libs.kotlinx.coroutines.android)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.room.testing)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.truth)
}
