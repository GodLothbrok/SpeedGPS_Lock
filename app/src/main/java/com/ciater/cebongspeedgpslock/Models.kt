package com.ciater.cebongspeedgpslock

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Sat(
    val system: Int,
    val id: Int,
    val cn0: Float,
    val used: Boolean
)

data class VoiceOption(
    val name: String,
    val locale: String,
    val label: String
) {
    companion object {
        fun from(index: Int, name: String, locale: String): VoiceOption {
            val n = name.lowercase(Locale.ROOT)
            val gender = when {
                n.contains("female") || n.contains("wanita") || n.contains("perempuan") -> " · wanita"
                n.contains("male") || n.contains("pria") || n.contains("laki") -> " · pria"
                else -> ""
            }
            val mode = when {
                n.contains("network") -> " · online"
                n.contains("local") -> " · offline"
                else -> ""
            }
            return VoiceOption(name, locale, "Suara $index$gender$mode")
        }
    }
}

class TripStats(
    val id: Long,
    val startedAt: Long
) {
    var endedAt: Long = startedAt
    var maxKmh: Double = 0.0
    var avgKmh: Double = 0.0
    var altStart: Double? = null
    var altEnd: Double? = null
    var altMax: Double? = null
    var altMin: Double? = null
    var sampleCount: Int = 0
    var pausedMs: Long = 0L

    private var pausedAt: Long? = null
    private var pendingPauseMs: Long = 0L
    private var speedTimeSum: Double = 0.0
    private var seconds: Double = 0.0
    private var lastTick: Long? = null
    private var altEma: Double? = null
    private var altFirst: Double? = null
    private var altCount: Int = 0

    val durationMs: Long
        get() = (endedAt - startedAt - pausedMs).coerceAtLeast(0L)

    fun pause(now: Long) {
        if (pausedAt == null) pausedAt = now
        lastTick = null
    }

    fun resume(now: Long) {
        pausedAt?.let {
            pendingPauseMs += (now - it).coerceAtLeast(0L)
            pausedAt = null
        }
        lastTick = null
    }

    fun addSample(kmh: Double, altitude: Double, now: Long) {
        sampleCount++
        endedAt = now
        if (pendingPauseMs > 0) {
            pausedMs += pendingPauseMs
            pendingPauseMs = 0L
        }
        if (kmh > maxKmh) maxKmh = kmh

        lastTick?.let { last ->
            var dt = (now - last) / 1000.0
            if (dt > 5.0) dt = 5.0
            if (dt > 0.0) {
                speedTimeSum += kmh * dt
                seconds += dt
                avgKmh = if (seconds > 0.0) speedTimeSum / seconds else 0.0
            }
        }
        lastTick = now

        if (altitude != 0.0 && altitude.isFinite()) {
            altCount++
            val ema = altEma?.let { it + 0.2 * (altitude - it) } ?: altitude
            altEma = ema
            if (altFirst == null) altFirst = ema
            altEnd = ema
            if (altCount == 5) altStart = ema
            if (altCount >= 5) {
                if (altMax == null || ema > altMax!!) altMax = ema
                if (altMin == null || ema < altMin!!) altMin = ema
            }
        }
    }

    fun finish() {
        if (altStart == null) altStart = altFirst
        if (altMax == null) altMax = altEnd
        if (altMin == null) altMin = altEnd
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("startedAt", startedAt)
        put("endedAt", endedAt)
        put("maxKmh", maxKmh)
        put("avgKmh", avgKmh)
        put("pausedMs", pausedMs)
        put("altStart", altStart ?: JSONObject.NULL)
        put("altEnd", altEnd ?: JSONObject.NULL)
        put("altMax", altMax ?: JSONObject.NULL)
        put("altMin", altMin ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(j: JSONObject): TripStats {
            fun optD(key: String): Double? =
                if (j.isNull(key)) null else j.optDouble(key).takeIf { it.isFinite() }

            return TripStats(j.getLong("id"), j.getLong("startedAt")).apply {
                endedAt = j.optLong("endedAt", startedAt)
                maxKmh = j.optDouble("maxKmh", 0.0)
                avgKmh = j.optDouble("avgKmh", 0.0)
                pausedMs = j.optLong("pausedMs", 0L)
                altStart = optD("altStart")
                altEnd = optD("altEnd")
                altMax = optD("altMax")
                altMin = optD("altMin")
                sampleCount = 1
            }
        }
    }
}

object TripStore {
    private const val PREF = "cebong_speed_gps_prefs"
    private const val KEY = "trips_v1"
    private const val MAX_TRIPS = 200

    @Synchronized
    fun load(context: Context): MutableList<TripStats> {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i -> TripStats.fromJson(arr.getJSONObject(i)) }
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    @Synchronized
    private fun save(context: Context, list: List<TripStats>) {
        val arr = JSONArray()
        list.take(MAX_TRIPS).forEach { arr.put(it.toJson()) }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    @Synchronized
    fun upsert(context: Context, trip: TripStats) {
        val list = load(context)
        val idx = list.indexOfFirst { it.id == trip.id }
        if (idx >= 0) list[idx] = trip else list.add(0, trip)
        save(context, list)
    }

    @Synchronized
    fun remove(context: Context, id: Long) {
        val list = load(context).filterNot { it.id == id }
        save(context, list)
    }

    @Synchronized
    fun clear(context: Context) {
        save(context, emptyList())
    }
}

object AppPrefs {
    private const val PREF = "cebong_speed_gps_prefs"
    val INTERVALS = listOf(5, 10, 15, 30, 60)

    private fun p(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun isVoiceOn(c: Context) = p(c).getBoolean("voice_on", true)
    fun setVoiceOn(c: Context, v: Boolean) = p(c).edit().putBoolean("voice_on", v).apply()

    fun getIntervalSec(c: Context) = p(c).getInt("interval_sec", 10)
    fun setIntervalSec(c: Context, v: Int) = p(c).edit().putInt("interval_sec", v).apply()

    fun getVoiceName(c: Context) = p(c).getString("voice_name_v1", "") ?: ""
    fun setVoiceName(c: Context, v: String) = p(c).edit().putString("voice_name_v1", v).apply()

    fun isPriorityOn(c: Context) = p(c).getBoolean("priority_on_v1", true)
    fun setPriorityOn(c: Context, v: Boolean) = p(c).edit().putBoolean("priority_on_v1", v).apply()

    fun getTtsVolume(c: Context) = p(c).getFloat("tts_volume_v1", 1.0f).coerceIn(0.5f, 1.0f)
    fun setTtsVolume(c: Context, v: Float) = p(c).edit().putFloat("tts_volume_v1", v.coerceIn(0.5f, 1.0f)).apply()

    fun getTtsRate(c: Context) = p(c).getFloat("tts_rate_v1", 1.0f).coerceIn(0.5f, 1.5f)
    fun setTtsRate(c: Context, v: Float) = p(c).edit().putFloat("tts_rate_v1", v.coerceIn(0.5f, 1.5f)).apply()
}

object Fmt {
    private val dtFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    fun dateTime(ms: Long): String = dtFormat.format(Date(ms))

    fun duration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, s)
    }

    fun kmh(v: Double?): String = if (v == null) "-" else String.format(Locale.ROOT, "%.1f km/jam", v)
    fun meters(v: Double?): String = if (v == null) "-" else "${Math.round(v)} m"
}
