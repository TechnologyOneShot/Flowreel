package com.flowreel.core.network.open

/** The content routes of FlowreelApiService, copied from its @GET annotations by the generator (never typed by hand). */
internal object OpenRoutes {
    const val HOME = "home/feed"
    const val SEARCH = "search"
    const val SUGGEST = "search/suggestions"
    const val VIDEO = "videos/{id}"
    const val RELATED = "videos/{id}/related"
    const val PLAYBACK = "playback/{id}"
    const val COMMENTS = "videos/{id}/comments"
    const val CREATOR = "creators/{id}"
    const val CREATOR_VIDEOS = "creators/{id}/videos"
}
