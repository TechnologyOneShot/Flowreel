package com.flowreel.core.ui.util

import android.content.Context
import android.content.Intent
import com.flowreel.core.model.Video

/** Section 37 — Android Sharesheet with an app deep link. The one place a share Intent gets built. */
fun shareVideo(context: Context, video: Video) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "Check out \"${video.title}\" on Flowreel: flowreel://video/${video.id}")
    }
    context.startActivity(Intent.createChooser(sendIntent, null))
}
