package com.appnotis.agenda.listen

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.ai.Analyzer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Detecta capturas de pantalla nuevas y las manda a analizar (OCR + Nano). */
class ScreenshotWatcher(private val ctx: Context) {

    private var job: Job? = null
    private var lastSeenId = -1L

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            job?.cancel()
            job = AppNotisApp.scope.launch {
                delay(1500) // la captura se escribe en dos pasos (IS_PENDING)
                scan()
            }
        }
    }

    fun start() {
        if (!hasPermission(ctx)) return
        lastSeenId = latest(ctx, 1).firstOrNull()?.first ?: -1L
        ctx.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        Log.i(TAG, "Observando capturas desde id=$lastSeenId")
    }

    fun stop() = runCatching { ctx.contentResolver.unregisterContentObserver(observer) }

    private suspend fun scan() {
        if (!AppNotisApp.store.current.settings.screenshotsEnabled) return
        val fresh = latest(ctx, 5).filter { it.first > lastSeenId }.sortedBy { it.first }
        for ((id, takenAt) in fresh) {
            lastSeenId = maxOf(lastSeenId, id)
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
            runCatching { Analyzer.analyzeCapture(ctx, uri, takenAt) }.onFailure { Log.w(TAG, "Fallo captura", it) }
        }
    }

    companion object {
        private const val TAG = "ScreenshotWatcher"

        fun hasPermission(ctx: Context) =
            ctx.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED

        /** (id, fecha en ms) de las últimas capturas de pantalla. */
        fun latest(ctx: Context, limit: Int): List<Pair<Long, Long>> {
            if (!hasPermission(ctx)) return emptyList()
            val out = mutableListOf<Pair<Long, Long>>()
            val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
            val sel = "(${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? OR ${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?) AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
            val args = arrayOf("%Screenshots%", "Screenshot%")
            val bundle = android.os.Bundle().apply {
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, sel)
                putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                putStringArray(android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Images.Media._ID))
                putInt(android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION, android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
                putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, limit)
            }
            ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, bundle, null)?.use { c ->
                while (c.moveToNext()) out += c.getLong(0) to c.getLong(1) * 1000L
            }
            return out
        }
    }
}
