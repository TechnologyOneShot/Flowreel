# Section 29/57 — this file is intentionally short.
#
# Room, Hilt/Dagger, Retrofit, OkHttp, and kotlinx.serialization all ship
# their own R8 "consumer" keep rules bundled inside their AARs — every
# @Serializable DTO, @Entity, and Hilt-generated component is protected
# automatically. Do not duplicate those rules here; check the library's own
# consumer-rules.pro if a real ClassNotFoundException/NoSuchMethodError shows
# up in a release build first, and only then add a narrowly-scoped rule.

# Readable crash stack traces once the build's mapping.txt is uploaded
# (RELEASE.md). Without these, release traces lose file names and line numbers.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Domain/network models are @Serializable and already covered by the
# kotlinx-serialization-core consumer rules. Uncomment only if a specific
# reflection-based crash is observed in a release build:
# -keep class com.flowreel.core.model.** { *; }
# -keep class com.flowreel.core.network.dto.** { *; }
