package com.ciater.cebongspeedgpslock

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.*
import java.util.Locale

class MainActivity : Activity() {
    // AMOLED + Pastel Pantone palette
    private val colBg = Color.BLACK
    private val colSurface = Color.parseColor("#0E0E0E")
    private val colSurfaceHigh = Color.parseColor("#161616")
    private val colBorder = Color.parseColor("#222222")
    private val colText = Color.parseColor("#EAEAEA")
    private val colMuted = Color.parseColor("#9A9A9A")
    private val colGreen = Color.parseColor("#A0DAA9")
    private val colBlue = Color.parseColor("#92A8D1")
    private val colRose = Color.parseColor("#F7CAC9")
    private val colYellow = Color.parseColor("#FAE199")
    private val colLavender = Color.parseColor("#D2C4D6")
    private val colTeal = Color.parseColor("#9ED9D5")

    private val handler = Handler(Looper.getMainLooper())
    private var currentTab = 0
    private var pendingAction: String? = null

    // Containers
    private lateinit var contentHost: FrameLayout
    private val tabPages = arrayOfNulls<View>(4)
    private val tabIcons = arrayOfNulls<ImageView>(4)
    private val tabLabels = arrayOfNulls<TextView>(4)
    private val tabDots = arrayOfNulls<View>(4)

    // Tab 0: Kecepatan
    private lateinit var gaugeView: SpeedGaugeView
    private lateinit var speedStatusTv: TextView
    private lateinit var speedMetaTv: TextView
    private lateinit var batteryCard: LinearLayout
    private lateinit var tripToggleBtn: Button
    private lateinit var tripPauseBtn: Button
    private lateinit var quickVoiceSwitch: Switch
    private lateinit var tripHeaderTv: TextView
    private lateinit var tripSubTv: TextView
    private lateinit var statsTable: LinearLayout

    // Tab 1: GPS Lock
    private lateinit var gpsAccTv: TextView
    private lateinit var gpsInfoTv: TextView
    private lateinit var gpsToggleBtn: Button
    private lateinit var barsView: BarsView

    // Tab 2: Riwayat
    private lateinit var historyCountTv: TextView
    private lateinit var historyClearBtn: Button
    private lateinit var historyListContainer: LinearLayout

    // Tab 3: Suara
    private var localTts: TextToSpeech? = null
    private var localTtsReady = false
    private var detectedVoices: List<VoiceOption> = emptyList()
    private var totalVoicesCount = 0
    private var voiceDebugText = ""
    private lateinit var voiceSwitch: Switch
    private lateinit var prioritySwitch: Switch
    private lateinit var intervalSpinner: Spinner
    private lateinit var voiceContainer: LinearLayout
    private lateinit var volumeLabelTv: TextView
    private lateinit var rateLabelTv: TextView
    private lateinit var ttsStatusTv: TextView
    private lateinit var voiceTestBtn: Button

    private val tickLoop = object : Runnable {
        override fun run() {
            updateUi()
            handler.postDelayed(this, 800L)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = v * resources.displayMetrics.density

    private fun cardBg(fill: Int = colSurface, stroke: Int = colBorder, radiusDp: Float = 16f) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dpf(radiusDp)
            setStroke(dp(1), stroke)
        }

    private fun pillButton(text: String, bgColor: Int, textColor: Int = Color.BLACK, onClick: () -> Unit) =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(textColor)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            minHeight = dp(46)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dpf(14f)
            }
            setOnClickListener { onClick() }
        }

    private fun outlineButton(text: String, strokeColor: Int, textColor: Int, onClick: () -> Unit) =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(textColor)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minHeight = dp(46)
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = dpf(14f)
                setStroke(dp(1), strokeColor)
            }
            setOnClickListener { onClick() }
        }

    private fun label(text: String, size: Float = 14f, color: Int = colText, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

    private fun hasLocationPermission() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun ensureLocationAndRun(action: String) {
        if (!hasLocationPermission()) {
            pendingAction = action
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS
                ),
                101
            )
            return
        }
        val lm = getSystemService(LocationManager::class.java)
        if (!lm.isLocationEnabled) {
            Toast.makeText(this, "Aktifkan Lokasi/GPS terlebih dahulu", Toast.LENGTH_SHORT).show()
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        SpeedGpsService.sendAction(this, action)
        updateUi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colBg)
        }

        // Top compact app header
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(6))
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.mipmap.ic_launcher)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                    marginEnd = dp(10)
                }
            })
            addView(label("Cebong SpeedGPS Lock", 18f, colText, bold = true),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(label("AMOLED", 10f, colGreen, bold = true).apply {
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = cardBg(Color.parseColor("#0D1F12"), Color.parseColor("#254A2F"), 99f)
            })
        }
        root.addView(topBar, LinearLayout.LayoutParams(-1, -2))

        // Content area
        contentHost = FrameLayout(this).apply { setBackgroundColor(colBg) }
        root.addView(contentHost, LinearLayout.LayoutParams(-1, 0, 1f))

        // Build all 4 pages once (low RAM, instant tab switch)
        tabPages[0] = buildSpeedTab()
        tabPages[1] = buildGpsLockTab()
        tabPages[2] = buildHistoryTab()
        tabPages[3] = buildVoiceTab()
        tabPages.forEach { contentHost.addView(it, FrameLayout.LayoutParams(-1, -1)) }

        // Divider above bottom bar
        root.addView(View(this).apply { setBackgroundColor(colBorder) },
            LinearLayout.LayoutParams(-1, dp(1)))

        // Bottom Tab Bar
        val bottomBar = buildBottomBar()
        root.addView(bottomBar, LinearLayout.LayoutParams(-1, -2))

        // Edge-to-edge WindowInsets for AMOLED system bars & cutout
        root.setOnApplyWindowInsetsListener { v, insets ->
            val s = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(s.left, s.top, s.right, s.bottom)
            insets
        }

        setContentView(root)
        selectTab(0)
        initLocalTts()
    }

    private fun buildBottomBar(): LinearLayout {
        val items = listOf(
            Triple("Kecepatan", R.drawable.ic_tab_speed, colGreen),
            Triple("GPS Lock", R.drawable.ic_tab_gps, colBlue),
            Triple("Riwayat", R.drawable.ic_tab_history, colLavender),
            Triple("Suara", R.drawable.ic_tab_voice, colYellow)
        )
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(colBg)
            setPadding(dp(4), dp(6), dp(4), dp(8))
            items.forEachIndexed { idx, (title, iconRes, _) ->
                val tab = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(6), dp(4), dp(4))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { selectTab(idx) }

                    val dot = View(this@MainActivity).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(20), dp(3)).apply {
                            bottomMargin = dp(4)
                        }
                        background = GradientDrawable().apply { cornerRadius = dpf(2f) }
                    }
                    val icon = ImageView(this@MainActivity).apply {
                        setImageResource(iconRes)
                        layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
                    }
                    val tv = TextView(this@MainActivity).apply {
                        text = title
                        textSize = 11f
                        gravity = Gravity.CENTER
                        setPadding(0, dp(3), 0, 0)
                    }
                    tabDots[idx] = dot
                    tabIcons[idx] = icon
                    tabLabels[idx] = tv
                    addView(dot)
                    addView(icon)
                    addView(tv)
                }
                addView(tab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
    }

    private fun selectTab(index: Int) {
        currentTab = index
        val activeColors = intArrayOf(colGreen, colBlue, colLavender, colYellow)
        for (i in 0..3) {
            val active = i == index
            tabPages[i]?.visibility = if (active) View.VISIBLE else View.GONE
            val c = if (active) activeColors[i] else Color.parseColor("#6E6E6E")
            tabIcons[i]?.imageTintList = ColorStateList.valueOf(c)
            tabLabels[i]?.setTextColor(c)
            tabLabels[i]?.typeface = Typeface.create(Typeface.DEFAULT, if (active) Typeface.BOLD else Typeface.NORMAL)
            (tabDots[i]?.background as? GradientDrawable)?.setColor(if (active) activeColors[i] else Color.TRANSPARENT)
        }
        if (index == 2) refreshHistoryList()
        updateUi()
    }

    // ==================== TAB 0: KECEPATAN ====================
    private fun buildSpeedTab(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(4), dp(16), dp(20))
        }

        gaugeView = SpeedGaugeView(this)
        page.addView(gaugeView, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })

        speedStatusTv = label("Siap. Tekan MULAI.", 14f, colText, bold = false).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(2))
        }
        speedMetaTv = label("Satelit: 0/0 · Suara: aktif", 12f, colMuted).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10))
        }
        page.addView(speedStatusTv)
        page.addView(speedMetaTv)

        // Battery optimization warning card
        batteryCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = cardBg(Color.parseColor("#18150A"), Color.parseColor("#4D4219"), 14f)
            isClickable = true
            setOnClickListener {
                try {
                    val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(i)
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            addView(label("Izinkan berjalan di latar belakang", 13f, colYellow, bold = true))
            addView(label("Ketuk agar GPS & suara tidak terputus saat layar mati.", 12f, colMuted).apply {
                setPadding(0, dp(2), 0, 0)
            })
        }
        page.addView(batteryCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        // Primary action row
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(outlineButton("Tes suara", colBlue, colBlue) {
                testSpeak()
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            tripToggleBtn = pillButton("MULAI", colGreen, Color.BLACK) {
                if (SpeedGpsService.tripActive) {
                    SpeedGpsService.sendAction(this@MainActivity, SpeedGpsService.ACTION_STOP_TRIP)
                } else {
                    ensureLocationAndRun(SpeedGpsService.ACTION_START_TRIP)
                }
            }
            addView(tripToggleBtn, LinearLayout.LayoutParams(0, -2, 1.4f))
        }
        page.addView(btnRow, LinearLayout.LayoutParams(-1, -2))

        // Pause / Resume button (visible only while tripActive)
        tripPauseBtn = pillButton("JEDA", colYellow, Color.BLACK) {
            if (SpeedGpsService.tripPaused) {
                ensureLocationAndRun(SpeedGpsService.ACTION_RESUME_TRIP)
            } else {
                SpeedGpsService.sendAction(this@MainActivity, SpeedGpsService.ACTION_PAUSE_TRIP)
            }
        }
        page.addView(tripPauseBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        // Quick voice switch card
        val quickCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = cardBg()
            addView(label("Narasi suara kecepatan", 14f, colText),
                LinearLayout.LayoutParams(0, -2, 1f))
            quickVoiceSwitch = Switch(this@MainActivity).apply {
                isChecked = AppPrefs.isVoiceOn(this@MainActivity)
                setOnCheckedChangeListener { _, checked ->
                    AppPrefs.setVoiceOn(this@MainActivity, checked)
                    if (::voiceSwitch.isInitialized && voiceSwitch.isChecked != checked) {
                        voiceSwitch.isChecked = checked
                    }
                    updateUi()
                }
            }
            addView(quickVoiceSwitch)
        }
        page.addView(quickCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        // Trip stats card
        val statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
            background = cardBg()
            tripHeaderTv = label("Perjalanan terakhir", 15f, colTeal, bold = true)
            tripSubTv = label("Belum ada perjalanan tersimpan", 12f, colMuted).apply {
                setPadding(0, dp(2), 0, dp(8))
            }
            statsTable = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            addView(tripHeaderTv)
            addView(tripSubTv)
            addView(statsTable)
        }
        page.addView(statsCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        return ScrollView(this).apply { setBackgroundColor(colBg); addView(page) }
    }

    private fun populateStatsTable(container: LinearLayout, trip: TripStats?, live: Boolean) {
        container.removeAllViews()
        val rows = listOf(
            "Kecepatan maksimal" to Fmt.kmh(trip?.maxKmh),
            "Kecepatan rata-rata" to Fmt.kmh(trip?.avgKmh),
            "Ketinggian dimulai" to Fmt.meters(trip?.altStart),
            "Ketinggian dihentikan" to if (live) "-" else Fmt.meters(trip?.altEnd),
            "Ketinggian maksimal" to Fmt.meters(trip?.altMax),
            "Ketinggian terendah" to Fmt.meters(trip?.altMin)
        )
        rows.forEachIndexed { idx, (k, v) ->
            if (idx > 0) {
                container.addView(View(this).apply { setBackgroundColor(colBorder) },
                    LinearLayout.LayoutParams(-1, dp(1)))
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, dp(8))
                addView(label(k, 13f, colMuted), LinearLayout.LayoutParams(0, -2, 1.4f))
                addView(label(v, 13f, colText, bold = true).apply { gravity = Gravity.END },
                    LinearLayout.LayoutParams(0, -2, 1f))
            }
            container.addView(row)
        }
    }

    // ==================== TAB 1: GPS LOCK ====================
    private fun buildGpsLockTab(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
        }

        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = cardBg()
            addView(label("Kunci Satelit GNSS", 13f, colBlue, bold = true))
            gpsAccTv = label("-- m", 44f, colGreen, bold = true).apply {
                setPadding(0, dp(4), 0, dp(2))
            }
            gpsInfoTv = label("Berhenti\nTerbaca: 0 satelit · Dipakai: 0", 14f, colText).apply {
                setLineSpacing(dpf(3f), 1f)
            }
            addView(gpsAccTv)
            addView(gpsInfoTv)
        }
        page.addView(heroCard, LinearLayout.LayoutParams(-1, -2))

        gpsToggleBtn = pillButton("Mulai kunci GPS", colRose, Color.BLACK) {
            if (SpeedGpsService.lockActive) {
                SpeedGpsService.sendAction(this@MainActivity, SpeedGpsService.ACTION_STOP_LOCK)
            } else {
                ensureLocationAndRun(SpeedGpsService.ACTION_START_LOCK)
            }
        }
        page.addView(gpsToggleBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        page.addView(pillButton("Pengaturan Lokasi", colYellow, Color.BLACK) {
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val legendCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = cardBg()
            addView(label("Sinyal Satelit (dB-Hz)", 14f, colBlue, bold = true))
            addView(label("Bar penuh = dipakai dalam fix · garis = hanya terbaca", 11f, colMuted).apply {
                setPadding(0, dp(2), 0, dp(10))
            })
            barsView = BarsView(this@MainActivity)
            addView(barsView, LinearLayout.LayoutParams(-1, -2))
        }
        page.addView(legendCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        return ScrollView(this).apply { setBackgroundColor(colBg); addView(page) }
    }

    // ==================== TAB 2: RIWAYAT ====================
    private fun buildHistoryTab(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            historyCountTv = label("0 perjalanan tersimpan", 14f, colLavender, bold = true)
            addView(historyCountTv, LinearLayout.LayoutParams(0, -2, 1f))
            historyClearBtn = outlineButton("Hapus semua", colRose, colRose) {
                AlertDialog.Builder(this@MainActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setMessage("Hapus semua riwayat perjalanan?")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Hapus") { _, _ ->
                        TripStore.clear(this@MainActivity)
                        SpeedGpsService.lastTripSaved = null
                        refreshHistoryList()
                        updateUi()
                    }.show()
            }
            addView(historyClearBtn)
        }
        page.addView(headerRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        historyListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(historyListContainer, LinearLayout.LayoutParams(-1, -2))

        return ScrollView(this).apply { setBackgroundColor(colBg); addView(page) }
    }

    private fun refreshHistoryList() {
        val trips = TripStore.load(this)
        historyCountTv.text = "${trips.size} perjalanan tersimpan"
        historyClearBtn.isEnabled = trips.isNotEmpty()
        historyClearBtn.alpha = if (trips.isNotEmpty()) 1f else 0.4f
        historyListContainer.removeAllViews()

        if (trips.isEmpty()) {
            historyListContainer.addView(label("Belum ada perjalanan tersimpan.", 14f, colMuted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(40), 0, dp(40))
            })
            return
        }

        trips.forEach { t ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(10), dp(12))
                background = cardBg()
                isClickable = true
                setOnClickListener { showTripDetail(t) }

                val info = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label(Fmt.dateTime(t.startedAt), 14f, colText, bold = true))
                    addView(label(
                        "Durasi ${Fmt.duration(t.durationMs)} · maks ${Math.round(t.maxKmh)} · rata ${String.format(Locale.ROOT, "%.1f", t.avgKmh)} km/jam",
                        12f, colMuted
                    ).apply { setPadding(0, dp(3), 0, 0) })
                }
                addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                addView(outlineButton("Hapus", colBorder, colRose) {
                    AlertDialog.Builder(this@MainActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setMessage("Hapus perjalanan ini?")
                        .setNegativeButton("Batal", null)
                        .setPositiveButton("Hapus") { _, _ ->
                            TripStore.remove(this@MainActivity, t.id)
                            SpeedGpsService.lastTripSaved = TripStore.load(this@MainActivity).firstOrNull()
                            refreshHistoryList()
                            updateUi()
                        }.show()
                })
            }
            historyListContainer.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(8)
            })
        }
    }

    private fun showTripDetail(t: TripStats) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
            addView(label(Fmt.dateTime(t.startedAt), 16f, colTeal, bold = true))
            addView(label("Durasi ${Fmt.duration(t.durationMs)}", 12f, colMuted).apply {
                setPadding(0, dp(2), 0, dp(10))
            })
            val table = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            populateStatsTable(table, t, live = false)
            addView(table)
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setView(box)
            .setPositiveButton("Tutup", null)
            .show()
    }

    // ==================== TAB 3: SUARA ====================
    private fun buildVoiceTab(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(24))
        }

        // Status & Test
        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = cardBg()
            addView(label("Pengaturan Suara (TTS Bahasa Indonesia)", 14f, colYellow, bold = true))
            ttsStatusTv = label("Menyiapkan daftar suara...", 12f, colMuted).apply {
                setPadding(0, dp(3), 0, dp(10))
            }
            addView(ttsStatusTv)
            voiceTestBtn = pillButton("Tes suara", colYellow, Color.BLACK) { testSpeak() }
            addView(voiceTestBtn, LinearLayout.LayoutParams(-1, -2))
        }
        page.addView(statusCard, LinearLayout.LayoutParams(-1, -2))

        // Main controls card
        val ctrlCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = cardBg()

            // Suara aktif
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(8))
                addView(label("Suara aktif", 14f, colText), LinearLayout.LayoutParams(0, -2, 1f))
                voiceSwitch = Switch(this@MainActivity).apply {
                    isChecked = AppPrefs.isVoiceOn(this@MainActivity)
                    setOnCheckedChangeListener { _, checked ->
                        AppPrefs.setVoiceOn(this@MainActivity, checked)
                        if (::quickVoiceSwitch.isInitialized && quickVoiceSwitch.isChecked != checked) {
                            quickVoiceSwitch.isChecked = checked
                        }
                    }
                }
                addView(voiceSwitch)
            })

            addView(View(this@MainActivity).apply { setBackgroundColor(colBorder) },
                LinearLayout.LayoutParams(-1, dp(1)))

            // Interval
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
                addView(label("Ucapkan setiap", 14f, colText), LinearLayout.LayoutParams(0, -2, 1f))
                intervalSpinner = Spinner(this@MainActivity).apply {
                    val items = AppPrefs.INTERVALS.map { "$it detik" }
                    adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
                    val idx = AppPrefs.INTERVALS.indexOf(AppPrefs.getIntervalSec(this@MainActivity)).coerceAtLeast(0)
                    setSelection(idx)
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                            AppPrefs.setIntervalSec(this@MainActivity, AppPrefs.INTERVALS[pos])
                        }
                        override fun onNothingSelected(p: AdapterView<*>?) {}
                    }
                }
                addView(intervalSpinner)
            })

            addView(View(this@MainActivity).apply { setBackgroundColor(colBorder) },
                LinearLayout.LayoutParams(-1, dp(1)))

            // Priority / ducking
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label("Prioritaskan suara", 14f, colText))
                    addView(label("Turunkan volume media lain saat berbicara", 11f, colMuted))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                prioritySwitch = Switch(this@MainActivity).apply {
                    isChecked = AppPrefs.isPriorityOn(this@MainActivity)
                    setOnCheckedChangeListener { _, checked ->
                        AppPrefs.setPriorityOn(this@MainActivity, checked)
                        if (SpeedGpsService.serviceRunning) {
                            SpeedGpsService.sendAction(this@MainActivity, SpeedGpsService.ACTION_APPLY_TTS)
                        }
                    }
                }
                addView(prioritySwitch)
            })

            addView(View(this@MainActivity).apply { setBackgroundColor(colBorder) },
                LinearLayout.LayoutParams(-1, dp(1)))

            // Volume SeekBar (50..100%)
            val initVol = Math.round(AppPrefs.getTtsVolume(this@MainActivity) * 100f)
            volumeLabelTv = label("Volume suara: $initVol%", 13f, colText).apply {
                setPadding(0, dp(10), 0, dp(4))
            }
            addView(volumeLabelTv)
            addView(SeekBar(this@MainActivity).apply {
                max = 10 // 50%..100% step 5%
                progress = ((initVol - 50) / 5).coerceIn(0, 10)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        val pct = 50 + p * 5
                        volumeLabelTv.text = "Volume suara: $pct%"
                        if (fromUser) AppPrefs.setTtsVolume(this@MainActivity, pct / 100f)
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {
                        if (SpeedGpsService.serviceRunning) {
                            SpeedGpsService.sendAction(this@MainActivity, SpeedGpsService.ACTION_APPLY_TTS)
                        }
                    }
                })
            })

            // Speech rate SeekBar (0.5x..1.5x)
            val initRate = AppPrefs.getTtsRate(this@MainActivity)
            rateLabelTv = label(String.format(Locale.ROOT, "Kecepatan suara: %.1fx", initRate), 13f, colText).apply {
                setPadding(0, dp(10), 0, dp(4))
            }
            addView(rateLabelTv)
            addView(SeekBar(this@MainActivity).apply {
                max = 10 // 0.5..1.5 step 0.1
                progress = Math.round((initRate - 0.5f) * 10f).coerceIn(0, 10)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        val r = 0.5f + p * 0.1f
                        rateLabelTv.text = String.format(Locale.ROOT, "Kecepatan suara: %.1fx", r)
                        if (fromUser) AppPrefs.setTtsRate(this@MainActivity, r)
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {
                        localTts?.setSpeechRate(AppPrefs.getTtsRate(this@MainActivity))
                        if (SpeedGpsService.serviceRunning) {
                            SpeedGpsService.sendAction(this@MainActivity, SpeedGpsService.ACTION_APPLY_TTS)
                        }
                    }
                })
            })
        }
        page.addView(ctrlCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        // Voice selector card
        val voiceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = cardBg()
            addView(label("Pilihan Suara Indonesia", 14f, colBlue, bold = true))
            voiceContainer = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(6), 0, 0)
            }
            addView(voiceContainer)
        }
        page.addView(voiceCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        return ScrollView(this).apply { setBackgroundColor(colBg); addView(page) }
    }

    private fun initLocalTts() {
        localTts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = localTts?.setLanguage(Locale("id", "ID"))
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    localTtsReady = false
                    ttsStatusTv.text = "Suara bahasa Indonesia belum terpasang di HP ini."
                } else {
                    localTtsReady = true
                    ttsStatusTv.text = "Suara bahasa Indonesia siap."
                    loadVoices()
                }
            } else {
                localTtsReady = false
                ttsStatusTv.text = "TTS gagal disiapkan (kode $status)."
            }
        }
    }

    private fun loadVoices() {
        val engine = localTts ?: return
        val all = engine.voices?.toList() ?: emptyList()
        totalVoicesCount = all.size
        val ind = all.filter { v ->
            val loc = v.locale.toLanguageTag().lowercase(Locale.ROOT)
            val name = v.name.lowercase(Locale.ROOT)
            loc == "id" || loc == "in" || loc == "ind" ||
                loc.startsWith("id-") || loc.startsWith("in-") || loc.startsWith("ind-") ||
                name.startsWith("id-") || name.startsWith("in-") || name.contains("indonesia")
        }.sortedBy { it.name }

        detectedVoices = ind.mapIndexed { idx, v ->
            VoiceOption.from(idx + 1, v.name, v.locale.toLanguageTag())
        }
        voiceDebugText = if (all.isEmpty()) {
            "HP mengembalikan daftar suara kosong."
        } else {
            "Contoh: " + all.take(5).joinToString("; ") { "${it.name} (${it.locale.toLanguageTag()})" }
        }
        renderVoiceOptions()
    }

    private fun renderVoiceOptions() {
        voiceContainer.removeAllViews()
        if (detectedVoices.isEmpty()) {
            voiceContainer.addView(label(
                "Suara Indonesia tidak terdeteksi (total suara di HP: $totalVoicesCount). Memakai suara bawaan.",
                12f, colMuted
            ))
            if (voiceDebugText.isNotEmpty()) {
                voiceContainer.addView(label(voiceDebugText, 11f, Color.parseColor("#6E6E6E")).apply {
                    setPadding(0, dp(4), 0, dp(8))
                })
            }
            voiceContainer.addView(outlineButton("Muat ulang daftar suara", colBlue, colBlue) {
                loadVoices()
            })
            return
        }

        val currentSaved = AppPrefs.getVoiceName(this)
        val options = listOf(VoiceOption("", "id-ID", "Otomatis (bawaan)")) + detectedVoices
        options.forEach { opt ->
            val selected = opt.name == currentSaved
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = cardBg(
                    if (selected) Color.parseColor("#132219") else colSurfaceHigh,
                    if (selected) colGreen else colBorder,
                    12f
                )
                isClickable = true
                setOnClickListener {
                    AppPrefs.setVoiceName(this@MainActivity, opt.name)
                    if (SpeedGpsService.serviceRunning) {
                        SpeedGpsService.sendAction(this@MainActivity, SpeedGpsService.ACTION_APPLY_TTS)
                    }
                    renderVoiceOptions()
                    testSpeak("Contoh suara. 60 kilometer per jam")
                }
                addView(label(if (selected) "● ${opt.label}" else opt.label, 13f, if (selected) colGreen else colText, bold = selected))
                if (opt.name.isNotEmpty()) {
                    addView(label(opt.name, 11f, colMuted).apply { setPadding(0, dp(2), 0, 0) })
                }
            }
            voiceContainer.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
    }

    private fun testSpeak(phrase: String = "Tes suara. 60 kilometer per jam") {
        if (SpeedGpsService.serviceRunning && SpeedGpsService.ttsReady) {
            if (phrase.startsWith("Tes suara")) {
                SpeedGpsService.sendAction(this, SpeedGpsService.ACTION_SPEAK_TEST)
                return
            }
        }
        val engine = localTts
        if (engine == null || !localTtsReady) {
            Toast.makeText(this, "TTS belum siap", Toast.LENGTH_SHORT).show()
            return
        }
        engine.setSpeechRate(AppPrefs.getTtsRate(this))
        val usage = if (AppPrefs.isPriorityOn(this)) {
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
            engine.voices?.firstOrNull { it.name == savedName }?.let { engine.voice = it }
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, AppPrefs.getTtsVolume(this@MainActivity))
        }
        engine.speak(phrase, TextToSpeech.QUEUE_FLUSH, params, "preview_${System.currentTimeMillis()}")
    }

    // ==================== LIVE UI SYNC ====================
    private fun updateUi() {
        val lm = getSystemService(LocationManager::class.java)
        val locOn = lm.isLocationEnabled
        val fix = SpeedGpsService.freshLocation()
        val sats = SpeedGpsService.sats
        val usedCount = sats.filter { it.used }.distinctBy { it.system to it.id }.size
        val seenCount = sats.distinctBy { it.system to it.id }.size

        // Battery exemption status
        val pm = getSystemService(PowerManager::class.java)
        batteryCard.visibility = if (pm.isIgnoringBatteryOptimizations(packageName)) View.GONE else View.VISIBLE

        // Tab 0: Speed
        gaugeView.setSpeed(SpeedGpsService.currentKmh.toFloat())
        speedStatusTv.text = SpeedGpsService.speedStatus
        val voiceLabel = if (AppPrefs.isVoiceOn(this)) "aktif (${AppPrefs.getIntervalSec(this)}d)" else "mati"
        val lockLabel = if (SpeedGpsService.lockActive) "terkunci" else "mati"
        speedMetaTv.text = "Satelit: $usedCount/$seenCount · Kunci GPS: $lockLabel · Suara: $voiceLabel"

        tripToggleBtn.text = if (SpeedGpsService.tripActive) "BERHENTI" else "MULAI"
        (tripToggleBtn.background as? GradientDrawable)?.setColor(
            if (SpeedGpsService.tripActive) colRose else colGreen
        )
        tripPauseBtn.visibility = if (SpeedGpsService.tripActive) View.VISIBLE else View.GONE
        tripPauseBtn.text = if (SpeedGpsService.tripPaused) "LANJUTKAN" else "JEDA"

        val activeTrip = SpeedGpsService.activeTrip
        val shownTrip = activeTrip ?: SpeedGpsService.lastTripSaved ?: TripStore.load(this).firstOrNull().also {
            SpeedGpsService.lastTripSaved = it
        }
        tripHeaderTv.text = when {
            SpeedGpsService.tripActive && SpeedGpsService.tripPaused -> "Statistik perjalanan (dijeda)"
            SpeedGpsService.tripActive -> "Statistik perjalanan (berjalan)"
            else -> "Perjalanan terakhir"
        }
        tripSubTv.text = shownTrip?.let {
            "${Fmt.dateTime(it.startedAt)} · durasi ${Fmt.duration(it.durationMs)}"
        } ?: "Belum ada perjalanan tersimpan"
        populateStatsTable(statsTable, shownTrip, live = SpeedGpsService.tripActive)

        // Tab 1: GPS Lock
        gpsAccTv.text = fix?.let { String.format(Locale.ROOT, "±%.1f m", it.accuracy) } ?: "-- m"
        val gpsState = when {
            !locOn -> "Lokasi mati. Nyalakan dulu."
            !SpeedGpsService.lockActive && !SpeedGpsService.tripActive -> "Berhenti"
            fix == null -> "Mencari fix..."
            else -> String.format(Locale.ROOT, "Terkunci\n%.6f, %.6f", fix.latitude, fix.longitude)
        }
        gpsInfoTv.text = "$gpsState\nTerbaca: $seenCount satelit · Dipakai: $usedCount"
        gpsToggleBtn.text = if (SpeedGpsService.lockActive) "Hentikan kunci GPS" else "Mulai kunci GPS"
        barsView.show(sats)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        if (hasLocationPermission()) {
            pendingAction?.let { act ->
                pendingAction = null
                ensureLocationAndRun(act)
            }
        } else {
            pendingAction = null
            Toast.makeText(this, "Izinkan Lokasi akurat di pengaturan aplikasi", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(tickLoop)
        if (currentTab == 2) refreshHistoryList()
    }

    override fun onPause() {
        handler.removeCallbacks(tickLoop)
        super.onPause()
    }

    override fun onDestroy() {
        localTts?.stop()
        localTts?.shutdown()
        localTts = null
        super.onDestroy()
    }
}
