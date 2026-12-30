package com.flowreel.core.download

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Section 14 — the single definition of where downloaded files live, shared
 * by [DownloadWorker] (which writes them) and DownloadRepositoryImpl (which
 * must find them again to cancel/delete). An in-progress download's
 * `localFileUri` isn't written to Room until it *completes*, so cleanup
 * can't rely on it — the location has to be derivable from the entity's own
 * title/creator/mime type via [FilenameSanitizer], deterministically.
 *
 * App-private external storage: no storage permission needed, invisible to
 * other apps and the gallery, removed automatically on uninstall — the
 * right place for licensed content (see DOWNLOADS.md). Falls back to
 * internal storage in the rare case external storage is unavailable, rather
 * than letting a null parent silently turn the path into a relative one.
 */
object DownloadFiles {
    private const val SUBDIR = "flowreel_downloads"

    fun directory(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(base, SUBDIR)
    }

    fun file(context: Context, fileName: String): File = File(directory(context), fileName)
}
