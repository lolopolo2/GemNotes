package com.appnotis.agenda.weather

import android.Manifest
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.util.Log
import com.appnotis.agenda.AppNotisApp
import com.appnotis.agenda.data.Settings
import com.appnotis.agenda.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

/**
 * El tiempo, de Open-Meteo (gratis, sin cuenta ni clave). Apagado hasta que lo activas. Es lo único de
 * Ango que usa internet, y lo único que manda son las coordenadas de tu zona redondeadas a unos 10 km
 * (y el nombre de la ciudad, si la buscas a mano). Nada de tus tareas.
 */
object WeatherRepo {
    private const val TAG = "WeatherRepo"
    private const val JOB = 8_100

    /** Un sitio encontrado al buscar una ciudad. */
    data class Place(val name: String, val lat: Double, val lon: Double)

    val forecast = MutableStateFlow<Forecast?>(null)
    private var loaded = false

    private fun file(ctx: Context) = File(ctx.filesDir, "weather.json")
    fun on(s: Settings) = s.weather && s.weatherLat != null && s.weatherLon != null

    /** Al arrancar o al cambiar los ajustes: recupera lo guardado y programa (o quita) la consulta de cada hora. */
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        val jobs = app.getSystemService(JobScheduler::class.java)
        if (!on(AppNotisApp.store.current.settings)) {
            jobs.cancel(JOB); forecast.value = null; file(app).delete()
            return
        }
        if (!loaded) {
            loaded = true
            forecast.value = runCatching { Json.decodeFromString(Forecast.serializer(), file(app).readText()) }.getOrNull()
        }
        if (jobs.getPendingJob(JOB) == null) jobs.schedule(
            JobInfo.Builder(JOB, ComponentName(app, WeatherJob::class.java))
                .setPeriodic(60 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build(),
        )
    }

    /** Pide el tiempo si lo que hay tiene más de [olderThan]. Devuelve si hay datos. */
    suspend fun refresh(ctx: Context, olderThan: Long = 45 * 60_000L): Boolean {
        val s = AppNotisApp.store.current.settings
        if (!on(s)) return false
        val now = System.currentTimeMillis()
        forecast.value?.let { if (now - it.at < olderThan) return true }
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f&current=temperature_2m,weather_code,is_day" +
                "&hourly=precipitation_probability,precipitation,weather_code&daily=temperature_2m_min,temperature_2m_max,precipitation_probability_max,weather_code" +
                "&forecast_days=2&timeformat=unixtime&timezone=auto",
            s.weatherLat, s.weatherLon,
        )
        val got = runCatching { Forecast.parse(get(url), now) }.onFailure { Log.w(TAG, "No pude leer el tiempo", it) }.getOrNull() ?: return false
        forecast.value = got
        withContext(Dispatchers.IO) { runCatching { file(ctx).writeText(Json.encodeToString(Forecast.serializer(), got)) } }
        return true
    }

    /** Busca una ciudad por su nombre. */
    suspend fun search(name: String): List<Place> = runCatching {
        val q = URLEncoder.encode(name.trim(), "UTF-8")
        val o = Json.parseToJsonElement(get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=5&language=es")).jsonObject
        o["results"]?.jsonArray.orEmpty().map { e ->
            val r = e.jsonObject
            fun text(k: String) = r[k]?.jsonPrimitive?.content
            Place(listOfNotNull(text("name"), text("admin1")?.takeIf { it != text("name") }, text("country")).joinToString(", "), r.getValue("latitude").jsonPrimitive.double, r.getValue("longitude").jsonPrimitive.double)
        }
    }.onFailure { Log.w(TAG, "No pude buscar la ciudad", it) }.getOrDefault(emptyList())

    fun canLocate(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Tu zona aproximada, una sola vez y con la app abierta. */
    suspend fun locate(ctx: Context): Place? {
        if (!canLocate(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER).firstOrNull { lm.hasProvider(it) } ?: return null
        val l = withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine<android.location.Location?> { c ->
                val stop = android.os.CancellationSignal()
                c.invokeOnCancellation { stop.cancel() }
                try { lm.getCurrentLocation(provider, stop, ctx.mainExecutor) { if (c.isActive) c.resume(it) } } catch (e: SecurityException) { c.resume(null) }
            }
        } ?: return null
        fun rough(v: Double) = Math.round(v * 10) / 10.0
        return Place("Tu zona", rough(l.latitude), rough(l.longitude))
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000; c.readTimeout = 8_000
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }
}

/** Cada hora, y solo con red: el tiempo y, de paso, el widget al día. */
class WeatherJob : JobService() {
    private var work: kotlinx.coroutines.Job? = null

    override fun onStartJob(p: JobParameters): Boolean {
        work = AppNotisApp.scope.launch {
            WeatherRepo.refresh(applicationContext)
            WidgetUpdater.refresh(applicationContext)
            jobFinished(p, false)
        }
        return true
    }

    override fun onStopJob(p: JobParameters): Boolean { work?.cancel(); return false }
}
