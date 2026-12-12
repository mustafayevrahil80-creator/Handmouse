package com.phonesimulator.app

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class LauncherActivity : Activity() {
    private lateinit var root: FrameLayout
    private var currentApp: String? = null
    private var controlCenterOpen = false
    private var controlCenterPreviousApp: String? = null
    private var controlCenterPreviousPage = 0
    private var homePage = 0
    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
    private var selectedDate = Calendar.getInstance()
    private var calendarSelectionLabel: TextView? = null
    private var calendarMonthLabel: TextView? = null
    private var statusClock: TextView? = null
    private var homeClock: TextView? = null
    private var calculatorDisplay: TextView? = null
    private var calculatorValue = 0.0
    private var calculatorPendingOperation: String? = null
    private var calculatorStartsNewNumber = true
    private var calculatorError = false
    private var wifiEnabled = true
    private var bluetoothEnabled = false
    private var focusEnabled = false
    private var airplaneEnabled = false
    private val handler = Handler(Looper.getMainLooper())
    private var downX = 0f
    private var downY = 0f
    private val clockUpdater = object : Runnable {
        override fun run() {
            val now = Date()
            val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            statusClock?.text = time
            homeClock?.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            handler.postDelayed(this, CLOCK_REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        window.navigationBarColor = Color.rgb(17, 24, 39)
        root = FrameLayout(this)
        setContentView(root)
        renderHome()
        handler.post(clockUpdater)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.rawX
            downY = event.rawY
        } else if (event.actionMasked == MotionEvent.ACTION_UP && handleSwipe(event)) {
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockUpdater)
        cameraProvider?.unbindAll()
        super.onDestroy()
    }

    override fun onBackPressed() {
        when {
            controlCenterOpen -> closeControlCenter()
            currentApp != null -> goHome()
            homePage != 0 -> {
                homePage = 0
                renderHome()
            }
            else -> super.onBackPressed()
        }
    }

    private fun handleSwipe(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_UP) return false
        val dx = event.rawX - downX
        val dy = event.rawY - downY
        if (controlCenterOpen) {
            if (dy < -dp(60)) closeControlCenter()
            return dy < -dp(60)
        }
        if (downY < dp(50) && dy > dp(60)) {
            showControlCenter()
            return true
        }
        if (downY > root.height - dp(80) && dy < -dp(60)) {
            if (currentApp != null) goHome() else {
                homePage = 0
                renderHome()
            }
            return true
        }
        if (currentApp == null && abs(dx) > dp(70) && abs(dx) > abs(dy)) {
            homePage = if (dx < 0) 1 else 0
            renderHome()
            return true
        }
        return false
    }

    private fun renderHome() {
        currentApp = null
        controlCenterOpen = false
        cameraProvider?.unbindAll()
        imageCapture = null
        root.removeAllViews()
        root.background = wallpaper()
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(12), dp(22), dp(12))
        }
        root.addView(page, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        page.addView(statusBar())
        val date = Calendar.getInstance()
        page.addView(TextView(this).apply {
            text = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(date.time)
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(4))
        })
        homeClock = TextView(this).apply {
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            textSize = 54f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }
        page.addView(homeClock)
        val widget = TextView(this).apply {
            text = if (homePage == 0) "Good day ☀\nSwipe down from the top for Control Center" else
                "Phone UI Simulator\nSwipe up from the bottom to return home"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = rounded(Color.argb(48, 255, 255, 255), dp(22))
            setPadding(dp(16), dp(18), dp(16), dp(18))
        }
        page.addView(widget, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(18)
            bottomMargin = dp(22)
        })

        val icons = if (homePage == 0) listOf(
            AppIcon("Camera", "◉", 0xFF475569.toInt()),
            AppIcon("Calendar", "12", 0xFFEF4444.toInt()),
            AppIcon("Calculator", "+", 0xFF334155.toInt()),
            AppIcon("Settings", "⚙", 0xFF64748B.toInt()),
            AppIcon("Photos", "✿", 0xFFEC4899.toInt()),
            AppIcon("Messages", "•••", 0xFF22C55E.toInt()),
            AppIcon("Music", "♪", 0xFF8B5CF6.toInt()),
            AppIcon("Maps", "↗", 0xFF0EA5E9.toInt())
        ) else listOf(
            AppIcon("Weather", "☼", 0xFF38BDF8.toInt()),
            AppIcon("Notes", "▤", 0xFFFBBF24.toInt()),
            AppIcon("Clock", "◷", 0xFF334155.toInt()),
            AppIcon("Files", "▣", 0xFF3B82F6.toInt())
        )
        val grid = GridLayout(this).apply {
            columnCount = 4
            rowCount = 2
            useDefaultMargins = false
        }
        icons.forEach { icon ->
            val tile = iconTile(icon)
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(104)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(2), dp(5), dp(2), dp(5))
            }
            grid.addView(tile, params)
        }
        page.addView(grid)
        val spacer = View(this)
        page.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))

        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(Color.argb(64, 255, 255, 255), dp(28))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        listOf(
            AppIcon("Phone", "☎", 0xFF22C55E.toInt()),
            AppIcon("Messages", "•••", 0xFF10B981.toInt()),
            AppIcon("Calendar", "12", 0xFFEF4444.toInt()),
            AppIcon("Camera", "◉", 0xFF475569.toInt())
        ).forEach { icon ->
            dock.addView(iconTile(icon, showLabel = false), LinearLayout.LayoutParams(0, dp(70), 1f))
        }
        page.addView(dock, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16) })
        page.addView(TextView(this).apply {
            text = "●   ●"
            gravity = Gravity.CENTER
            textSize = 12f
            setTextColor(Color.WHITE)
        })
        addHomeIndicator(page)
        animateIn(page)
    }

    private fun iconTile(icon: AppIcon, showLabel: Boolean = true): View {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setOnClickListener { openApp(icon.name) }
        }
        val glyph = TextView(this).apply {
            text = icon.glyph
            textSize = if (icon.glyph.length > 2) 20f else 29f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(icon.color, blend(icon.color, Color.WHITE, 0.20f))
            ).apply { cornerRadius = dp(18).toFloat() }
            elevation = dp(4).toFloat()
        }
        item.addView(glyph, LinearLayout.LayoutParams(dp(58), dp(58)))
        if (showLabel) {
            item.addView(TextView(this).apply {
                text = icon.name
                textSize = 11f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setShadowLayer(2f, 0f, 1f, Color.BLACK)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) })
        }
        return item
    }

    private fun openApp(name: String) {
        cameraProvider?.unbindAll()
        currentApp = name
        root.removeAllViews()
        root.background = Color.rgb(245, 245, 250).toDrawable()
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(12))
        }
        root.addView(screen, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        header.addView(TextView(this).apply {
            text = "‹"
            textSize = 36f
            setTextColor(ACCENT)
            gravity = Gravity.CENTER
            setOnClickListener { goHome() }
        }, LinearLayout.LayoutParams(dp(42), dp(50)))
        header.addView(TextView(this).apply {
            text = name
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(20, 20, 25))
        })
        screen.addView(header)
        val body = FrameLayout(this)
        screen.addView(body, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        when (name) {
            "Calculator" -> buildCalculator(body)
            "Calendar" -> buildCalendar(body)
            "Settings" -> buildSettings(body)
            "Camera" -> buildCamera(body)
            "Photos" -> buildPhotos(body)
            "Messages" -> buildMessages(body)
            "Music" -> buildMusic(body)
            "Maps" -> buildMaps(body)
            else -> buildSimpleApp(body, name)
        }
        addHomeIndicator(screen)
        animateIn(screen)
    }

    private fun buildCalculator(parent: FrameLayout) {
        parent.setBackgroundColor(Color.rgb(16, 18, 24))
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(18), dp(10), dp(20))
        }
        parent.addView(layout, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        calculatorDisplay = TextView(this).apply {
            text = "0"
            textSize = 54f
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(20), dp(12), dp(20))
        }
        layout.addView(calculatorDisplay, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        val rows = listOf(
            listOf("AC", "±", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "⌫", "=")
        )
        rows.forEach { row ->
            val rowView = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { key ->
                val color = when (key) {
                    "÷", "×", "−", "+", "=" -> Color.rgb(249, 149, 0)
                    "AC", "±", "%" , "⌫" -> Color.rgb(95, 98, 105)
                    else -> Color.rgb(48, 50, 56)
                }
                val button = TextView(this).apply {
                    text = key
                    textSize = 26f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    background = rounded(color, dp(40))
                    setOnClickListener { calculatorInput(key) }
                }
                val weight = if (key == "0") 2f else 1f
                rowView.addView(button, LinearLayout.LayoutParams(0, dp(66), weight).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                })
            }
            layout.addView(rowView)
        }
    }

    private fun calculatorInput(key: String) {
        val display = calculatorDisplay ?: return
        val current = display.text.toString()
        when {
            key == "AC" -> {
                calculatorValue = 0.0
                calculatorPendingOperation = null
                calculatorStartsNewNumber = true
                calculatorError = false
                display.text = "0"
            }
            key == "⌫" -> {
                if (!calculatorStartsNewNumber && current.length > 1) display.text = current.dropLast(1)
                else display.text = "0"
            }
            key == "±" -> {
                val value = current.toDoubleOrNull() ?: return
                display.text = formatNumber(-value)
            }
            key == "%" -> {
                val value = current.toDoubleOrNull() ?: return
                display.text = formatNumber(value / 100.0)
                calculatorStartsNewNumber = true
            }
            key in listOf("÷", "×", "−", "+") -> {
                calculatorValue = current.toDoubleOrNull() ?: 0.0
                calculatorPendingOperation = key
                calculatorStartsNewNumber = true
            }
            key == "=" -> {
                val right = current.toDoubleOrNull() ?: 0.0
                val result = CalculatorMath.calculate(
                    calculatorValue,
                    right,
                    calculatorPendingOperation
                )
                if (result == null) {
                    display.text = "Error"
                    calculatorError = true
                } else {
                    display.text = formatNumber(result)
                }
                calculatorPendingOperation = null
                calculatorStartsNewNumber = true
            }
            key == "." -> {
                if (calculatorStartsNewNumber) {
                    display.text = "0."
                    calculatorStartsNewNumber = false
                } else if (!current.contains('.')) {
                    display.text = "$current."
                }
            }
            key.length == 1 && key[0].isDigit() -> {
                if (calculatorError || calculatorStartsNewNumber || current == "0") {
                    display.text = key
                    calculatorError = false
                } else if (current.length < 14) {
                    display.text = current + key
                }
                calculatorStartsNewNumber = false
            }
        }
    }

    private fun formatNumber(value: Double): String {
        if (!value.isFinite()) return "Error"
        val text = String.format(Locale.US, "%.8f", value).trimEnd('0').trimEnd('.')
        return if (text == "-0" || text.isEmpty()) "0" else text.take(14)
    }

    private fun buildCalendar(parent: FrameLayout) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(12), dp(8), dp(8))
            background = rounded(Color.WHITE, dp(24))
        }
        parent.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        ).apply { topMargin = dp(14) })
        val monthBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val monthText = TextView(this).apply {
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER
        }
        calendarMonthLabel = monthText
        fun updateMonth() {
            monthText.text = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(selectedDate.time)
        }
        val prev = appButton("‹") {
            selectedDate.add(Calendar.MONTH, -1)
            updateMonth()
            renderCalendarGrid(content)
        }
        val next = appButton("›") {
            selectedDate.add(Calendar.MONTH, 1)
            updateMonth()
            renderCalendarGrid(content)
        }
        monthBar.addView(prev, LinearLayout.LayoutParams(dp(48), dp(48)))
        monthBar.addView(monthText, LinearLayout.LayoutParams(0, dp(48), 1f))
        monthBar.addView(next, LinearLayout.LayoutParams(dp(48), dp(48)))
        content.addView(monthBar)
        updateMonth()
        calendarSelectionLabel = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.DKGRAY)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(Color.rgb(246, 246, 250), dp(16))
        }
        renderCalendarGrid(content)
    }

    private fun renderCalendarGrid(content: LinearLayout) {
        if (content.childCount > 1) content.removeViews(1, content.childCount - 1)
        val grid = GridLayout(this).apply {
            columnCount = 7
            rowCount = 7
        }
        val weekdays = listOf("S", "M", "T", "W", "T", "F", "S")
        weekdays.forEach { day ->
            grid.addView(TextView(this).apply {
                text = day
                gravity = Gravity.CENTER
                textSize = 13f
                setTextColor(Color.GRAY)
            }, gridCell())
        }
        val first = selectedDate.clone() as Calendar
        first.set(Calendar.DAY_OF_MONTH, 1)
        val blanks = first.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
        repeat(blanks) { grid.addView(TextView(this), gridCell()) }
        val daysInMonth = first.getActualMaximum(Calendar.DAY_OF_MONTH)
        for (day in 1..daysInMonth) {
            val today = Calendar.getInstance()
            val isToday = today.get(Calendar.YEAR) == first.get(Calendar.YEAR) &&
                today.get(Calendar.MONTH) == first.get(Calendar.MONTH) &&
                today.get(Calendar.DAY_OF_MONTH) == day
            val isSelected = selectedDate.get(Calendar.YEAR) == first.get(Calendar.YEAR) &&
                selectedDate.get(Calendar.MONTH) == first.get(Calendar.MONTH) &&
                selectedDate.get(Calendar.DAY_OF_MONTH) == day
            grid.addView(TextView(this).apply {
                text = day.toString()
                gravity = Gravity.CENTER
                textSize = 15f
                setTextColor(if (isSelected) Color.WHITE else Color.DKGRAY)
                if (isSelected) background = rounded(ACCENT, dp(24))
                else if (isToday) setTextColor(ACCENT)
                setOnClickListener {
                    selectedDate.set(
                        first.get(Calendar.YEAR),
                        first.get(Calendar.MONTH),
                        day
                    )
                    calendarSelectionLabel?.text =
                        "${SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(selectedDate.time)}\nNo events scheduled"
                    calendarMonthLabel?.text =
                        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(selectedDate.time)
                    renderCalendarGrid(content)
                }
            }, gridCell())
        }
        content.addView(grid)
        calendarSelectionLabel?.text =
            "${SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(selectedDate.time)}\nNo events scheduled"
        calendarSelectionLabel?.let { label ->
            content.addView(label, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) })
        }
    }

    private fun gridCell() = GridLayout.LayoutParams().apply {
        width = 0
        height = dp(42)
        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
    }

    private fun buildSettings(parent: FrameLayout) {
        val scroll = android.widget.ScrollView(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(24))
        }
        scroll.addView(list)
        parent.addView(scroll)
        val search = TextView(this).apply {
            text = "⌕   Search settings"
            textSize = 17f
            setTextColor(Color.GRAY)
            background = rounded(Color.WHITE, dp(16))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        list.addView(search, matchWidth().apply { bottomMargin = dp(16) })
        list.addView(settingsGroup("Connectivity", listOf("Airplane mode", "Wi-Fi", "Bluetooth")))
        list.addView(settingsGroup("Personal", listOf("Display & brightness", "Sounds & haptics", "Wallpaper")))
        list.addView(settingsGroup("General", listOf("General", "Accessibility", "Privacy & security")))
        list.addView(settingsGroup("About", listOf("Phone UI Simulator", "Software version 26.0")))
    }

    private fun settingsGroup(title: String, rows: List<String>): View {
        val group = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(6))
            background = rounded(Color.WHITE, dp(18))
        }
        group.addView(TextView(this).apply {
            text = title.uppercase(Locale.getDefault())
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.GRAY)
            setPadding(dp(4), dp(4), 0, dp(8))
        })
        rows.forEachIndexed { index, label ->
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(4), dp(12), dp(2), dp(12))
            }
            row.addView(TextView(this).apply {
                text = settingsGlyph(label)
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = rounded(settingsColor(label), dp(8))
            }, LinearLayout.LayoutParams(dp(30), dp(30)))
            row.addView(TextView(this).apply {
                text = label
                textSize = 16f
                setTextColor(Color.DKGRAY)
                setPadding(dp(12), 0, 0, 0)
                setOnClickListener { showSettingsDetail(label) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (label in listOf("Airplane mode", "Wi-Fi", "Bluetooth")) {
                val toggle = android.widget.Switch(this).apply {
                    isChecked = when (label) {
                        "Wi-Fi" -> wifiEnabled
                        "Bluetooth" -> bluetoothEnabled
                        else -> airplaneEnabled
                    }
                    setOnCheckedChangeListener { _, checked ->
                        when (label) {
                            "Wi-Fi" -> wifiEnabled = checked
                            "Bluetooth" -> bluetoothEnabled = checked
                            "Airplane mode" -> airplaneEnabled = checked
                        }
                        row.animate().alpha(0.7f).setDuration(100).withEndAction {
                            row.animate().alpha(1f).setDuration(140).start()
                        }.start()
                    }
                }
                row.addView(toggle)
            } else {
                row.addView(TextView(this).apply {
                    text = "›"
                    textSize = 24f
                    setTextColor(Color.LTGRAY)
                    setOnClickListener { showSettingsDetail(label) }
                })
                row.setOnClickListener { showSettingsDetail(label) }
            }
            group.addView(row)
            if (index != rows.lastIndex) {
                group.addView(View(this).apply { setBackgroundColor(Color.rgb(238, 238, 243)) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                        leftMargin = dp(44)
                    })
            }
        }
        return group.also {
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.bottomMargin = dp(14)
            it.layoutParams = params
        }
    }

    private fun showSettingsDetail(title: String) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(20))
            background = rounded(Color.WHITE, dp(22))
            alpha = 0f
            translationY = dp(20).toFloat()
        }
        panel.addView(TextView(this).apply {
            text = title
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.DKGRAY)
        })
        panel.addView(TextView(this).apply {
            text = when (title) {
                "Display & brightness" -> "Adjust brightness and appearance."
                "Accessibility" -> "Configure motion, display, and interaction preferences."
                "Privacy & security" -> "Review privacy and device permissions."
                "General" -> "Software version 26.0\nPhone UI Simulator"
                else -> "$title settings"
            }
            textSize = 16f
            setTextColor(Color.GRAY)
            setPadding(0, dp(12), 0, dp(18))
        })
        val slider = SeekBar(this).apply { progress = 75 }
        if (title == "Display & brightness") {
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val attributes = window.attributes
                    attributes.screenBrightness = (0.1f + progress / 100f * 0.9f).coerceIn(0.1f, 1f)
                    window.attributes = attributes
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        panel.addView(slider)
        panel.addView(appButton("Done") {
            (panel.parent as? ViewGroup)?.removeView(panel)
        })
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ).apply { setMargins(dp(18), 0, dp(18), 0) }
        val body = root.getChildAt(0) as? ViewGroup
        (body?.getChildAt(1) as? FrameLayout)?.addView(panel, params)
        panel.animate().alpha(1f).translationY(0f).setDuration(220).start()
    }

    private fun buildCamera(parent: FrameLayout) {
        parent.setBackgroundColor(Color.BLACK)
        val content = FrameLayout(this)
        parent.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val preview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        content.addView(preview, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        val captureButton = TextView(this).apply {
            text = "●"
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.argb(220, 255, 255, 255), dp(40))
            setOnClickListener { takePhoto() }
        }
        content.addView(captureButton, FrameLayout.LayoutParams(dp(76), dp(76),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(28) })
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera(preview)
        } else {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
            content.addView(TextView(this).apply {
                text = "Allow camera access to use the camera."
                textSize = 17f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
    }

    private fun startCamera(previewView: PreviewView) {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (currentApp != "Camera") return@addListener
            try {
                val provider = providerFuture.get()
                cameraProvider = provider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                provider.unbindAll()
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                imageCapture = capture
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
            } catch (error: Exception) {
                Toast.makeText(this, "Camera could not start: ${error.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val capture = imageCapture ?: run {
            Toast.makeText(this, "Camera is still starting.", Toast.LENGTH_SHORT).show()
            return
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "PhoneSim_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PhoneSimulator")
        }
        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ).build()
        capture.takePicture(output, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    Toast.makeText(this@LauncherActivity, "Photo saved to Pictures/PhoneSimulator", Toast.LENGTH_LONG).show()
                }
                override fun onError(error: ImageCaptureException) {
                    Toast.makeText(this@LauncherActivity, "Could not save photo: ${error.message}", Toast.LENGTH_LONG).show()
                }
            })
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CAMERA) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && currentApp == "Camera") {
                val body = root.getChildAt(0) as? ViewGroup
                val content = body?.getChildAt(1) as? FrameLayout
                val preview = (0 until (content?.childCount ?: 0))
                    .mapNotNull { content?.getChildAt(it) as? PreviewView }
                    .firstOrNull()
                if (preview != null) startCamera(preview) else openApp("Camera")
            } else {
                Toast.makeText(this, "Camera permission is needed for the camera app.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun buildPhotos(parent: FrameLayout) {
        val text = TextView(this).apply {
            text = "Your photos\n\nNew photos taken here are saved to Pictures/PhoneSimulator."
            textSize = 18f
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER
        }
        parent.addView(text, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        parent.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI))
            } catch (_: Exception) {
                Toast.makeText(this, "Open your device gallery to view saved photos.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun buildMessages(parent: FrameLayout) {
        buildSimpleApp(parent, "Messages")
        val compose = appButton("Compose message") {
            try {
                startActivity(Intent(Intent.ACTION_SENDTO).apply { data = android.net.Uri.parse("smsto:") })
            } catch (_: Exception) {
                Toast.makeText(this, "No messaging app is available.", Toast.LENGTH_LONG).show()
            }
        }
        (parent.getChildAt(0) as? LinearLayout)?.addView(compose)
    }

    private fun buildMusic(parent: FrameLayout) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        parent.addView(layout, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        layout.addView(TextView(this).apply {
            text = "♫"
            textSize = 88f
            setTextColor(Color.rgb(219, 39, 119))
        })
        layout.addView(TextView(this).apply {
            text = "Local music player"
            textSize = 22f
            setTextColor(Color.DKGRAY)
        })
        val play = appButton("Choose audio") {
            try {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "audio/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }, REQUEST_AUDIO)
            } catch (_: Exception) {
                Toast.makeText(this, "Audio picker is unavailable.", Toast.LENGTH_LONG).show()
            }
        }
        layout.addView(play)
    }

    private fun buildMaps(parent: FrameLayout) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        parent.addView(layout, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        layout.addView(TextView(this).apply {
            text = "Map view"
            textSize = 28f
            setTextColor(Color.DKGRAY)
        })
        layout.addView(appButton("Open device maps") {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=")))
            } catch (_: Exception) {
                Toast.makeText(this, "No maps app is available.", Toast.LENGTH_LONG).show()
            }
        })
    }

    private fun buildSimpleApp(parent: FrameLayout, title: String) {
        val label = when (title) {
            "Weather" -> "Weather\n\nCheck your device weather app for local forecasts."
            "Notes" -> "Notes\n\nA simple notes space."
            "Clock" -> "Clock\n\n${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())}"
            "Files" -> "Files\n\nBrowse files on your device."
            else -> "$title\n\nPhone UI Simulator"
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        layout.addView(TextView(this).apply {
            text = label
            textSize = 21f
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER
        })
        parent.addView(layout, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
    }

    private fun showControlCenter() {
        if (!controlCenterOpen) {
            controlCenterPreviousApp = currentApp
            controlCenterPreviousPage = homePage
            cameraProvider?.unbindAll()
            imageCapture = null
        }
        controlCenterOpen = true
        root.removeAllViews()
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(37, 45, 70), Color.rgb(15, 23, 42))
        )
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(20))
        }
        root.addView(panel, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        panel.addView(statusBar())
        panel.addView(TextView(this).apply {
            text = "Control Center"
            textSize = 27f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(28), 0, dp(18))
        })
        val grid = GridLayout(this).apply {
            columnCount = 2
            rowCount = 2
        }
        listOf(
            ControlItem("Wi-Fi", "⌁", wifiEnabled) { wifiEnabled = !wifiEnabled },
            ControlItem("Bluetooth", "ᛒ", bluetoothEnabled) { bluetoothEnabled = !bluetoothEnabled },
            ControlItem("Focus", "☾", focusEnabled) { focusEnabled = !focusEnabled },
            ControlItem("Airplane", "✈", airplaneEnabled) { airplaneEnabled = !airplaneEnabled }
        ).forEach { (label, glyph, active, toggle) ->
            val tile = controlTile(glyph, label, active, toggle)
            grid.addView(tile, GridLayout.LayoutParams().apply {
                width = 0
                height = dp(106)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(5), dp(5), dp(5), dp(5))
            })
        }
        panel.addView(grid)
        panel.addView(TextView(this).apply {
            text = "Brightness"
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(dp(4), dp(20), 0, dp(2))
        })
        val brightness = SeekBar(this).apply { progress = 76 }
        panel.addView(brightness)
        panel.addView(controlTile("◉", "Camera", false) { openApp("Camera") },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(70)).apply {
                topMargin = dp(14)
            })
        panel.addView(TextView(this).apply {
            text = "Swipe up to dismiss"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(22), 0, dp(8))
        })
        addHomeIndicator(panel)
        animateIn(panel)
    }

    private fun closeControlCenter() {
        controlCenterOpen = false
        val previousApp = controlCenterPreviousApp
        controlCenterPreviousApp = null
        if (previousApp != null) {
            openApp(previousApp)
        } else {
            homePage = controlCenterPreviousPage
            renderHome()
        }
    }

    private fun controlTile(
        glyph: String,
        label: String,
        active: Boolean,
        toggle: () -> Unit
    ): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(10), dp(10), dp(10))
        background = rounded(
            if (active) Color.rgb(37, 99, 235) else Color.argb(68, 255, 255, 255),
            dp(20)
        )
        addView(TextView(this@LauncherActivity).apply {
            text = glyph
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.argb(50, 255, 255, 255), dp(28))
        }, LinearLayout.LayoutParams(dp(46), dp(46)))
        addView(TextView(this@LauncherActivity).apply {
            text = label
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(12), 0, 0, 0)
        })
        setOnClickListener {
            toggle()
            showControlCenter()
        }
    }

    private fun statusBar(): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        orientation = LinearLayout.HORIZONTAL
        val clock = TextView(this@LauncherActivity).apply {
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        statusClock = clock
        addView(clock, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(this@LauncherActivity).apply {
            text = "●  ▮▮▮  ▰"
            textSize = 13f
            setTextColor(Color.WHITE)
        })
    }

    private fun addHomeIndicator(parent: LinearLayout) {
        val indicator = View(this).apply { background = rounded(Color.WHITE, dp(8)) }
        parent.addView(indicator, LinearLayout.LayoutParams(dp(100), dp(5)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(10)
            bottomMargin = dp(4)
        })
    }

    private fun goHome() {
        cameraProvider?.unbindAll()
        imageCapture = null
        currentApp = null
        renderHome()
    }

    private fun animateIn(view: View) {
        view.alpha = 0f
        view.translationY = dp(12).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(220).start()
    }

    private fun appButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    private fun wallpaper() = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(72, 131, 168), Color.rgb(94, 95, 169), Color.rgb(32, 55, 101))
    )

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun blend(color: Int, overlay: Int, amount: Float): Int {
        val inverse = 1f - amount
        return Color.rgb(
            (Color.red(color) * inverse + Color.red(overlay) * amount).toInt(),
            (Color.green(color) * inverse + Color.green(overlay) * amount).toInt(),
            (Color.blue(color) * inverse + Color.blue(overlay) * amount).toInt()
        )
    }

    private fun settingsGlyph(label: String) = when (label) {
        "Airplane mode" -> "✈"
        "Wi-Fi" -> "⌁"
        "Bluetooth" -> "ᛒ"
        "Display & brightness" -> "☼"
        "Sounds & haptics" -> "♫"
        "Wallpaper" -> "▧"
        "Accessibility" -> "◉"
        "Privacy & security" -> "◆"
        else -> "⚙"
    }

    private fun settingsColor(label: String) = when (label) {
        "Airplane mode" -> Color.rgb(249, 115, 22)
        "Wi-Fi", "Bluetooth" -> Color.rgb(37, 99, 235)
        "Display & brightness" -> Color.rgb(100, 116, 139)
        "Sounds & haptics" -> Color.rgb(168, 85, 247)
        "Wallpaper" -> Color.rgb(14, 165, 233)
        "Accessibility" -> Color.rgb(6, 182, 212)
        "Privacy & security" -> Color.rgb(34, 197, 94)
        else -> Color.rgb(107, 114, 128)
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun Int.toDrawable(): android.graphics.drawable.Drawable =
        android.graphics.drawable.ColorDrawable(this)

    private data class AppIcon(val name: String, val glyph: String, val color: Int)
    private data class ControlItem(
        val label: String,
        val glyph: String,
        val active: Boolean,
        val toggle: () -> Unit
    )

    companion object {
        private const val REQUEST_CAMERA = 61
        private const val REQUEST_AUDIO = 62
        private const val CLOCK_REFRESH_MS = 15_000L
        private val ACCENT = Color.rgb(79, 70, 229)
    }
}
