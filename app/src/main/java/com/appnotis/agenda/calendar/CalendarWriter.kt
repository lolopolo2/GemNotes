package com.appnotis.agenda.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.util.Log
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.data.Repeat
import com.appnotis.agenda.data.Task
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Apunta tareas en el calendario del móvil (Google Calendar las sincroniza con tu cuenta).
 * Solo toca los eventos que ha creado Ango: nunca cambia ni borra los demás.
 */
object CalendarWriter {
    private const val TAG = "CalendarWriter"
    private const val EVENT_MIN = 30

    /** Un calendario en el que se puede escribir. */
    data class Target(val id: Long, val name: String, val account: String, val google: Boolean, val primary: Boolean)

    fun granted(ctx: Context) = CalendarRepo.granted(ctx) &&
        ctx.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Los calendarios donde puedes apuntar, con el principal de Google primero. */
    fun targets(ctx: Context): List<Target> {
        if (!CalendarRepo.granted(ctx)) return emptyList()
        return runCatching {
            val proj = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE, Calendars.IS_PRIMARY)
            val out = ArrayList<Target>()
            ctx.contentResolver.query(
                Calendars.CONTENT_URI, proj,
                "${Calendars.CALENDAR_ACCESS_LEVEL} >= ${Calendars.CAL_ACCESS_CONTRIBUTOR}", null, null,
            )?.use { c ->
                while (c.moveToNext()) out += Target(
                    c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(),
                    c.getString(3) == "com.google", c.getInt(4) == 1,
                )
            }
            out.sortedWith(compareByDescending<Target> { it.google && it.primary }.thenByDescending { it.google }.thenBy { it.name })
        }.onFailure { Log.w(TAG, "No pude leer los calendarios", it) }.getOrDefault(emptyList())
    }

    private fun target(ctx: Context): Target? {
        val all = targets(ctx)
        return all.firstOrNull { it.id == AppNotisApp.store.current.settings.calendarId } ?: all.firstOrNull()
    }

    /** Crea el evento de [t] o actualiza el que ya tenía. Devuelve su id (null si no se ha podido). */
    fun upsert(ctx: Context, t: Task): Long? {
        if (t.dueAt == null || !granted(ctx)) return null
        return runCatching {
            val v = values(t)
            val old = t.calendarEventId
            if (old != null && ctx.contentResolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, old), v, null, null) > 0) return old
            // Sin evento, o lo borraste desde Google Calendar: se crea de nuevo.
            val cal = target(ctx) ?: return null
            v.put(Events.CALENDAR_ID, cal.id)
            ctx.contentResolver.insert(Events.CONTENT_URI, v)?.let(ContentUris::parseId)
        }.onFailure { Log.w(TAG, "No pude apuntarlo en el calendario", it) }.getOrNull()
    }

    fun delete(ctx: Context, eventId: Long) {
        if (!granted(ctx)) return
        runCatching { ctx.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null) }
            .onFailure { Log.w(TAG, "No pude quitarlo del calendario", it) }
    }

    private fun values(t: Task) = ContentValues().apply {
        val day = Fmt.date(t.dueAt!!)
        put(Events.TITLE, t.title)
        put(Events.EVENT_LOCATION, t.location)
        put(Events.DESCRIPTION, "Apuntado con Ango")
        put(Events.ALL_DAY, if (t.noTime) 1 else 0)
        put(Events.DTSTART, if (t.noTime) day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else t.dueAt)
        put(Events.EVENT_TIMEZONE, if (t.noTime) "UTC" else ZoneId.systemDefault().id)
        // Los que se repiten llevan DURATION y RRULE; los sueltos, DTEND (el calendario no admite los dos).
        val rule = when (t.repeat) {
            null -> null
            Repeat.DAILY -> "FREQ=DAILY"
            Repeat.WEEKDAYS -> "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
            Repeat.WEEKLY -> "FREQ=WEEKLY"
            Repeat.MONTHLY -> "FREQ=MONTHLY"
            Repeat.YEARLY -> "FREQ=YEARLY"
        }
        if (rule != null) {
            put(Events.RRULE, rule)
            put(Events.DURATION, if (t.noTime) "P1D" else "PT${EVENT_MIN}M")
            putNull(Events.DTEND)
        } else {
            putNull(Events.RRULE)
            putNull(Events.DURATION)
            put(Events.DTEND, if (t.noTime) day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else t.dueAt + EVENT_MIN * 60_000L)
        }
    }
}
