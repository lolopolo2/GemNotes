package com.appnotis.agenda.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.util.Log
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.widget.Signals
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Eventos del calendario del móvil (Google Calendar y cualquier otro que tengas).
 * Se leen en local con el permiso READ_CALENDAR si lo activas en Ajustes, se
 * guardan en memoria y no se envían a ningún sitio. Escribir es cosa de [CalendarWriter].
 */
object CalendarRepo {
    private const val TAG = "CalendarRepo"

    enum class Special { BIRTHDAY, HOLIDAY }

    data class Event(
        val id: Long,
        val title: String,
        val begin: Long,
        val end: Long,
        val allDay: Boolean,
        val location: String?,
        /** Día del evento (para los de todo el día, que vienen en UTC). */
        val date: LocalDate,
        val color: Int?,
        /** Cumpleaños de tus contactos o festivo del calendario de fiestas. */
        val special: Special? = null,
    )

    private val _events = MutableStateFlow<List<Event>>(emptyList())
    /** Eventos de hoy y mañana, por hora. Vacío si está apagado o sin permiso. */
    val events: StateFlow<List<Event>> = _events

    /** Los eventos que no son de una tarea de Ango (esas ya salen como tarea, con su «Hecho»). */
    fun unclaimed(events: List<Event>, tasks: List<com.appnotis.agenda.data.Task>): List<Event> {
        val mine = tasks.mapNotNull { t -> t.calendarEventId?.let { it to t.dueAt?.let(com.appnotis.agenda.data.Fmt::date) } }.toSet()
        return if (mine.isEmpty()) events else events.filterNot { (it.id to it.date) in mine }
    }

    /** Solo depuración: eventos de ejemplo en lugar de los reales (null = los reales). */
    @Volatile var debugEvents: List<Event>? = null

    private var observer: ContentObserver? = null
    private var pending: Job? = null

    fun granted(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun enabled(ctx: Context) = AppNotisApp.store.current.settings.calendar && granted(ctx)

    /** Empieza a leer (y a vigilar cambios) si está activado; si no, lo deja vacío. */
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        if (enabled(app) && observer == null) {
            observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = schedule(app)
            }.also { runCatching { app.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, it) } }
        } else if (!enabled(app)) {
            observer?.let { runCatching { app.contentResolver.unregisterContentObserver(it) } }
            observer = null
        }
        schedule(app, 0)
    }

    /** Relee agrupando cambios seguidos (una sincronización manda muchos avisos). */
    private fun schedule(app: Context, wait: Long = 1_500) {
        pending?.cancel()
        pending = AppNotisApp.scope.launch {
            delay(wait)
            refresh(app)
            version.value++
        }
    }

    /** Ya se ha leído al menos una vez desde que arrancó la app. */
    @Volatile var loaded = false
        private set

    fun refresh(ctx: Context) {
        val list = debugEvents ?: if (enabled(ctx)) LocalDate.now().let { load(ctx, it, it.plusDays(1)) } else emptyList()
        loaded = true
        if (list != _events.value) {
            _events.value = list
            Signals.refresh(ctx)
        }
    }

    /** Sube cada vez que cambia algo en el calendario del móvil: la agenda lo mira para releer los días que enseña. */
    val version = MutableStateFlow(0)

    /** Los eventos entre dos días (incluidos), por hora. Vacío si está apagado o sin permiso. */
    suspend fun between(ctx: Context, first: LocalDate, last: LocalDate): List<Event> = withContext(Dispatchers.IO) {
        debugEvents?.filter { it.date in first..last } ?: if (enabled(ctx)) load(ctx, first, last) else emptyList()
    }

    private fun load(ctx: Context, first: LocalDate, last: LocalDate): List<Event> = runCatching {
        val zone = ZoneId.systemDefault()
        // Un día de margen por cada lado para los eventos de todo el día (van en UTC).
        val from = first.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = last.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from); ContentUris.appendId(it, to)
        }.build()
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DISPLAY_COLOR, CalendarContract.Instances.OWNER_ACCOUNT,
        )
        val sel = "${CalendarContract.Instances.VISIBLE} = 1 AND " +
            // COALESCE: en muchos calendarios estos campos vienen vacíos (NULL), y NULL != x no cuenta como cierto.
            "COALESCE(${CalendarContract.Instances.SELF_ATTENDEE_STATUS}, 0) != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED} AND " +
            "COALESCE(${CalendarContract.Instances.STATUS}, 0) != ${CalendarContract.Events.STATUS_CANCELED}"
        val out = ArrayList<Event>()
        ctx.contentResolver.query(uri, proj, sel, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
            while (c.moveToNext()) {
                val allDay = c.getInt(4) == 1
                val begin = c.getLong(2)
                val date = Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()
                val end = c.getLong(3)
                val event = Event(
                    id = c.getLong(0),
                    title = c.getString(1)?.trim()?.ifEmpty { null } ?: "(Sin título)",
                    begin = begin, end = end, allDay = allDay,
                    location = c.getString(5)?.trim()?.ifEmpty { null },
                    date = date,
                    color = if (c.isNull(6)) null else c.getInt(6),
                    special = special(c.getString(1).orEmpty(), c.getString(7).orEmpty()),
                )
                if (date in first..last) out += event
                // Los que duran varios días (vacaciones, un viaje) salen en cada uno, como algo de todo el día.
                val until = Instant.ofEpochMilli(end - 1).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()
                if (until > date && (allDay || end - begin >= 86_400_000L)) {
                    var d = maxOf(date.plusDays(1), first)
                    while (d <= minOf(until, last)) { out += event.copy(date = d, allDay = true); d = d.plusDays(1) }
                }
            }
        }
        out.distinctBy { Triple(it.id, it.begin, it.date) }
    }.onFailure { Log.w(TAG, "No pude leer el calendario", it) }.getOrDefault(emptyList())

    private fun special(title: String, owner: String): Special? = when {
        owner.contains("#contacts@") || Regex("cumplea[nñ]os|birthday", RegexOption.IGNORE_CASE).containsMatchIn(title) -> Special.BIRTHDAY
        owner.contains("#holiday") -> Special.HOLIDAY
        else -> null
    }

    /** Abre el evento en la app de calendario. */
    fun openIntent(id: Long): Intent =
        Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Solo depuración: unos eventos de ejemplo para hoy y mañana. */
    fun sample(now: Long = System.currentTimeMillis()): List<Event> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun ev(id: Long, title: String, startMin: Long, durMin: Long, loc: String? = null) = Event(
            id, title, now + startMin * 60_000, now + (startMin + durMin) * 60_000, false, loc,
            Instant.ofEpochMilli(now + startMin * 60_000).atZone(zone).toLocalDate(), 0xFF4285F4.toInt(),
        )
        val utcToday = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        return listOf(
            Event(900, "Cumpleaños de Ana", utcToday, utcToday + 86_400_000, true, null, today, 0xFF33B679.toInt()),
            ev(901, "Dentista", 12, 45, "Clínica Sonrisas, C/ Mayor 4"),
            ev(902, "Llamada con Laura (trabajo)", 24 * 60 - 60 * 6, 30),
        )
    }
}

