package com.ciater.cebongspeedgpslock

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.*
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class SpeedGpsService : Service(), LocationListener, TextToSpeech.OnInitListener {
    companion object {
        const val CHANNEL_ID = "cebong_speed_gps"
        const val NOTIF_ID = 1

        const val ACTION_START_LOCK = "com.ciater.cebongspeedgpslock.START_LOCK"
        const val ACTION_STOP_LOCK = "com.ciater.cebongspeedgpslock.STOP_LOCK"
        const val ACTION_START_TRIP = "com.ciater.cebongspeedgpslock.START_TRIP"
        const val ACTION_PAUSE_TRIP = "com.ciater.cebongspeedgpslock.PAUSE_TRIP"
        const val ACTION_RESUME_TRIP = "com.ciater.cebongspeedgpslock.RESUME_TRIP"
        const val ACTION_STOP_TRIP = "com.ciater.cebongspeedgpslock.STOP_TRIP"
        const val ACTION_SPEAK_TEST = "com.ciater.cebongspeedgpslock.SPEAK_TEST"
        const val ACTION_APPLY_TTS = "com.ciater.cebongspeedgpslock.APPLY_TTS"

        @Volatile var serviceRunning = false
        @Volatile var lockActive = false
        @Volatile var tripActive = false
        @Volatile var tripPaused = false
        @Volatile var location: Location? = null
        @Volatile var sats: List<Sat> = emptyList()
        @Volatile var currentKmh: Double = 0.0
        @Volatile var activeTrip: TripStats? = null
        @Volatile var lastTripSaved: TripStats? = null
        @Volatile var ttsReady = false
        @Volatile var ttsStatus = "Menyiapkan suara..."
        @Volatile var speedStatus = "Siap. Tekan MULAI."

        fun freshLocation(): Location? = location?.takeIf {
            SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 5_000_000_000L
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, SpeedGpsService::class.java).apply { this.action = action }
            if (action == ACTION_START_LOCK || action == ACTION_START_TRIP) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private lateinit var gps: LocationManager
    private lateinit var notifMgr: NotificationManager
    private lateinit var audioMgr: AudioManager
    private var wake: PowerManager.WakeLock? = null
    private var gpsListening = false

    private var tts: TextToSpeech? = null
    private var speaking = false
    private var lastSpokenMs = 0L
    private var lastSaveMs = 0L
    private var focusRequest: AudioFocusRequest? = null

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            sats = List(status.satelliteCount) {
                Sat(
                    status.getConstellationType(it),
                    status.getSvid(it),
                    status.getCn0DbHz(it),
                    status.usedInFix(it)
                )
            }
            updateNotification()
        }
    }

    override fun onCreate() {
        super.onCreate()
        serviceRunning = true
        gps = getSystemService(LocationManager::class.java)
        notifMgr = getSystemService(NotificationManager::class.java)
        audioMgr = getSystemService(AudioManager::class.java)
        notifMgr.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Cebong SpeedGPS Lock", NotificationManager.IMPORTANCE_LOW)
        )
        tts = TextToSpeech(this, this)
        if (lastTripSaved == null) {
            lastTripSaved = TripStore.load(this).firstOrNull()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_LOCK -> {
                lockActive = true
                ensureForegroundAndGps()
            }
            ACTION_STOP_LOCK -> {
                lockActive = false
                if (!tripActive) stopEverything()
            }
            ACTION_START_TRIP -> {
                val now = System.currentTimeMillis()
                activeTrip = TripStats(now, now)
                lastSaveMs = now
                lastSpokenMs = 0L
                tripActive = true
                tripPaused = false
                currentKmh = 0.0
                speedStatus = "Mencari sinyal GPS..."
                ensureForegroundAndGps()
            }
            ACTION_PAUSE_TRIP -> {
                if (tripActive && !tripPaused) {
                    tripPaused = true
                    currentKmh = 0.0
                    tts?.stop()
                    speaking = false
                    abandonAudioFocus()
                    activeTrip?.let {
                        it.pause(System.currentTimeMillis())
                        if (it.sampleCount > 0) TripStore.upsert(this, it)
                    }
                    speedStatus = "Dijeda. Perhitungan berhenti sementara."
                    if (!lockActive) stopGpsOnly()
                    updateNotification()
                }
            }
            ACTION_RESUME_TRIP -> {
                if (tripActive && tripPaused) {
                    val now = System.currentTimeMillis()
                    activeTrip?.resume(now)
                    lastSaveMs = now
                    tripPaused = false
                    speedStatus = "Mencari sinyal GPS..."
                    ensureForegroundAndGps()
                }
            }
            ACTION_STOP_TRIP -> {
                tts?.stop()
                speaking = false
                abandonAudioFocus()
                val t = activeTrip
                var saved = false
                if (t != null && t.sampleCount > 0) {
                    t.finish()
                    TripStore.upsert(this, t)
                    lastTripSaved = t
                    saved = true
                }
                activeTrip = null
                tripActive = false
                tripPaused = false
                currentKmh = 0.0
                speedStatus = if (saved) "Berhenti. Perjalanan tersimpan." else "Berhenti."
                if (!lockActive) stopEverything() else updateNotification()
            }
            ACTION_SPEAK_TEST -> {
                applyTtsConfig()
                speak("Tes suara. 60 kilometer per jam")
            }
            ACTION_APPLY_TTS -> {
                applyTtsConfig()
            }
        }
        return START_NOT_STICKY
    }

    @Suppress("MissingPermission")
    private fun ensureForegroundAndGps() {
        try {
            startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            if (!gpsListening) {
                gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
                gps.registerGnssStatusCallback(mainExecutor, gnssCallback)
                gpsListening = true
            }
            if (wake == null) {
                wake = getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cebong:speedgps").apply { acquire() }
            }
            updateNotification()
        } catch (_: SecurityException) {
            speedStatus = "Izin lokasi belum diberikan."
            stopEverything()
        } catch (_: Exception) {
            stopEverything()
        }
    }

    private fun stopGpsOnly() {
        if (gpsListening) {
            try {
                gps.removeUpdates(this)
                gps.unregisterGnssStatusCallback(gnssCallback)
            } catch (_: Exception) {}
            gpsListening = false
        }
        wake?.let { if (it.isHeld) it.release() }
        wake = null
    }

    private fun stopEverything() {
        stopGpsOnly()
        lockActive = false
        tripActive = false
        tripPaused = false
        location = null
        sats = emptyList()
        currentKmh = 0.0
        abandonAudioFocus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val acc = freshLocation()?.let { String.format(Locale.ROOT, "±%.1f m", it.accuracy) } ?: "mencari fix"
        val used = sats.count { it.used }
        val total = sats.size
        val title = when {
            tripActive && tripPaused -> "Cebong SpeedGPS: Dijeda"
            tripActive -> "Cebong SpeedGPS: ${Math.round(currentKmh)} km/jam"
            else -> "Cebong GPS Lock: $acc"
        }
        val text = when {
            tripActive && lockActive -> "Akurasi $acc · Dipakai $used dari $total satelit"
            tripActive -> "Kecepatan aktif · Akurasi $acc"
            else -> "Dipakai $used dari $total sinyal"
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tab_gps)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification() {
        if (lockActive || tripActive) {
            notifMgr.notify(NOTIF_ID, buildNotification())
        }
    }

    override fun onLocationChanged(loc: Location) {
        location = loc
        if (tripActive && !tripPaused) {
            var kmh = (loc.speed * 3.6).coerceAtLeast(0.0)
            if (kmh < 1.0) kmh = 0.0
            currentKmh = kmh

            val now = System.currentTimeMillis()
            activeTrip?.let { trip ->
                trip.addSample(kmh, loc.altitude, now)
                if (now - lastSaveMs >= 30_000L) {
                    lastSaveMs = now
                    TripStore.upsert(this, trip)
                }
            }
            speedStatus = String.format(Locale.ROOT, "GPS aktif (akurasi ±%.0f m)", loc.accuracy)

            if (AppPrefs.isVoiceOn(this)) {
                val intervalMs = AppPrefs.getIntervalSec(this) * 1000L
                if (now - lastSpokenMs >= intervalMs) {
                    lastSpokenMs = now
                    speak("${Math.round(kmh)} kilometer per jam")
                }
            }
        }
        updateNotification()
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {
        location = null
        sats = emptyList()
        if (tripActive) {
            currentKmh = 0.0
            speedStatus = "GPS mati. Aktifkan lokasi lalu coba lagi."
        }
        updateNotification()
    }

    // ---- TTS ----
    override fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            ttsReady = false
            ttsStatus = "TTS gagal disiapkan (kode $status)"
            return
        }
        val res = engine.setLanguage(Locale("id", "ID"))
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            ttsReady = false
            ttsStatus = "Suara bahasa Indonesia belum terpasang di HP ini."
            return
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { speaking = true }
            override fun onDone(utteranceId: String?) {
                speaking = false
                abandonAudioFocus()
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                speaking = false
                abandonAudioFocus()
            }
        })
        ttsReady = true
        ttsStatus = "Suara bahasa Indonesia siap."
        applyTtsConfig()
    }

    private fun applyTtsConfig() {
        val engine = tts ?: return
        if (!ttsReady) return
        engine.setSpeechRate(AppPrefs.getTtsRate(this))
        val priority = AppPrefs.isPriorityOn(this)
        val usage = if (priority) {
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
        } else {
            AudioAttributes.USAGE_MEDIA
        }
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        val savedName = AppPrefs.getVoiceName(this)
        if (savedName.isEmpty()) {
            engine.language = Locale("id", "ID")
        } else {
            val found = engine.voices?.firstOrNull { it.name == savedName }
            if (found != null) engine.voice = found
        }
    }

    private fun requestAudioFocus() {
        if (!AppPrefs.isPriorityOn(this)) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .build()
        focusRequest = req
        audioMgr.requestAudioFocus(req)
    }

    private fun abandonAudioFocus() {
        focusRequest?.let {
            try { audioMgr.abandonAudioFocusRequest(it) } catch (_: Exception) {}
        }
        focusRequest = null
    }

    private fun speak(text: String) {
        val engine = tts ?: return
        if (!ttsReady || speaking) return
        requestAudioFocus()
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, AppPrefs.getTtsVolume(this@SpeedGpsService))
        }
        speaking = true
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "speed_${System.currentTimeMillis()}")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopGpsOnly()
        abandonAudioFocus()
        tts?.stop()
        tts?.shutdown()
        tts = null
        serviceRunning = false
        ttsReady = false
        super.onDestroy()
    }
}
