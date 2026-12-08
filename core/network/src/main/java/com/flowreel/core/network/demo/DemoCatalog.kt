package com.flowreel.core.network.demo

private const val GTV = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/"
private const val GTV_IMG = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/"

internal data class DemoCreator(
    val id: String,
    val name: String,
    val description: String,
    val subscriberCount: Long,
    val verified: Boolean,
)

internal data class DemoVideo(
    val id: String,
    val title: String,
    val description: String,
    val creatorId: String,
    /** A `VideoCategory` name. Categories on demo data are arbitrary — they exist so every Home chip has something under it. */
    val category: String,
    val durationMillis: Long,
    val viewCount: Long,
    val likeCount: Long,
    val daysAgo: Int,
    val thumbnailUrl: String,
    /**
     * Tried in order; the first one that answers wins (see [DemoBackendInterceptor]).
     * `asset:///` entries live inside the APK, are never probed, and need no network.
     */
    val streamCandidates: List<String>,
) {
    val isLocal: Boolean get() = streamCandidates.first().startsWith("asset:///")
}

/**
 * Built-in sample content for demo mode (see DEMO.md). Two kinds, deliberately:
 *
 *  1. **Bundled clips** — three short originals generated with ffmpeg for this app
 *     (`app/src/main/assets/demo/`). They are inside the APK, so they play with no
 *     network at all; if one of these doesn't play, the problem is the player, not the net.
 *  2. **Public sample media** — the Blender Foundation's open movies (CC BY) and the
 *     developer sample clips that Android/ExoPlayer demos commonly use. They are fetched
 *     from their public hosts, and the interceptor *checks on the device* that each one is
 *     really reachable before listing it — these URLs could not be verified when this was
 *     written, so none of them is trusted blindly.
 *
 * Durations and view counts of the remote samples are approximate and cosmetic; the player
 * reads the real duration from the file.
 */
internal object DemoCatalog {

    val creators: List<DemoCreator> = listOf(
        DemoCreator(
            id = "flowreel-demo",
            name = "Flowreel Demo Studio",
            description = "Original test clips generated for Flowreel with ffmpeg, bundled inside the app. Not real content.",
            subscriberCount = 1_200,
            verified = true,
        ),
        DemoCreator(
            id = "blender",
            name = "Blender Foundation",
            description = "Open movies made with Blender, released under Creative Commons licences. (Demo data.)",
            subscriberCount = 1_840_000,
            verified = true,
        ),
        DemoCreator(
            id = "samples",
            name = "Sample Media",
            description = "Public developer sample clips commonly used to test Android video players. (Demo data.)",
            subscriberCount = 52_000,
            verified = false,
        ),
    )

    private fun local(n: Int, title: String, description: String, category: String, durationMillis: Long, views: Long, days: Int) =
        DemoVideo(
            id = "local-$n",
            title = title,
            description = description,
            creatorId = "flowreel-demo",
            category = category,
            durationMillis = durationMillis,
            viewCount = views,
            likeCount = views / 20,
            daysAgo = days,
            thumbnailUrl = "file:///android_asset/demo/thumb_$n.jpg",
            streamCandidates = listOf("asset:///demo/clip_$n.mp4"),
        )

    private fun gtv(
        id: String,
        file: String,
        title: String,
        description: String,
        creatorId: String,
        category: String,
        durationMillis: Long,
        views: Long,
        days: Int,
        mirrors: List<String> = emptyList(),
    ) = DemoVideo(
        id = id,
        title = title,
        description = description,
        creatorId = creatorId,
        category = category,
        durationMillis = durationMillis,
        viewCount = views,
        likeCount = views / 25,
        daysAgo = days,
        thumbnailUrl = "$GTV_IMG$file.jpg",
        streamCandidates = listOf("$GTV$file.mp4") + mirrors,
    )

    val videos: List<DemoVideo> = listOf(
        local(1, "Test Pattern (bundled, plays offline)", "A 15-second test pattern with a 440 Hz tone, generated with ffmpeg. It is bundled inside the app, so it plays even with no internet connection. The running timer makes seeking easy to check.", "TECHNOLOGY", 15_000, 48_200, 1),
        local(2, "Mandelbrot Zoom (bundled)", "A 15-second Mandelbrot-set animation with a 330 Hz tone, generated with ffmpeg and bundled inside the app.", "LEARNING", 15_000, 31_900, 3),
        local(3, "Colour Bars and Tone (bundled)", "SMPTE colour bars with a 523 Hz tone, generated with ffmpeg and bundled inside the app. Handy for checking audio and picture are both working.", "MUSIC", 15_000, 12_400, 5),

        gtv(
            "bbb", "BigBuckBunny", "Big Buck Bunny",
            "A giant rabbit with a heart bigger than himself. Big Buck Bunny \u00a9 2008 Blender Foundation | peach.blender.org, licensed CC BY 3.0.",
            "blender", "ENTERTAINMENT", 596_000, 9_800_000, 40,
            mirrors = listOf(
                "https://download.blender.org/peach/bigbuckbunny_movies/BigBuckBunny_320x180.mp4",
                "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4",
            ),
        ),
        gtv(
            "elephants-dream", "ElephantsDream", "Elephants Dream",
            "The first Blender open movie. Elephants Dream \u00a9 2006 Blender Foundation | orange.blender.org, licensed CC BY 2.5.",
            "blender", "ENTERTAINMENT", 653_000, 4_100_000, 400,
        ),
        gtv(
            "sintel", "Sintel", "Sintel",
            "A lonely young woman searches for her dragon. Sintel \u00a9 Blender Foundation | durian.blender.org, licensed CC BY 3.0.",
            "blender", "ENTERTAINMENT", 888_000, 7_300_000, 210,
        ),
        gtv(
            "tears-of-steel", "TearsOfSteel", "Tears of Steel",
            "A sci-fi short made with Blender. Tears of Steel \u00a9 Blender Foundation | mango.blender.org, licensed CC BY 3.0.",
            "blender", "TECHNOLOGY", 734_000, 3_600_000, 120,
        ),
        gtv("fb-blazes", "ForBiggerBlazes", "For Bigger Blazes", "A short developer sample clip.", "samples", "TECHNOLOGY", 15_000, 210_000, 9),
        gtv("fb-escapes", "ForBiggerEscapes", "For Bigger Escapes", "A short developer sample clip.", "samples", "LEARNING", 15_000, 180_000, 11),
        gtv("fb-fun", "ForBiggerFun", "For Bigger Fun", "A one-minute developer sample clip.", "samples", "MUSIC", 60_000, 330_000, 14),
        gtv("fb-joyrides", "ForBiggerJoyrides", "For Bigger Joyrides", "A short developer sample clip.", "samples", "GAMING", 15_000, 150_000, 16),
        gtv("fb-meltdowns", "ForBiggerMeltdowns", "For Bigger Meltdowns", "A short developer sample clip.", "samples", "GAMING", 15_000, 120_000, 18),
        gtv("subaru-outback", "SubaruOutbackOnStreetAndDirt", "Subaru Outback On Street And Dirt", "A car review used as a long-form developer sample clip.", "samples", "SPORTS", 566_000, 640_000, 25),
        gtv("vw-gti", "VolkswagenGTIReview", "Volkswagen GTI Review", "A car review used as a long-form developer sample clip.", "samples", "TECHNOLOGY", 586_000, 590_000, 30),
        gtv("what-car", "WhatCarCanYouGetForAGrand", "What Car Can You Get For A Grand?", "A car-buying video used as a long-form developer sample clip.", "samples", "NEWS", 540_000, 410_000, 33),
        gtv("bullrun", "WeAreGoingOnBullrun", "We Are Going On Bullrun", "A road-rally video used as a developer sample clip.", "samples", "SPORTS", 287_000, 275_000, 45),
    )

    fun creator(id: String): DemoCreator = creators.first { it.id == id }

    fun video(id: String): DemoVideo? = videos.firstOrNull { it.id == id }
}
