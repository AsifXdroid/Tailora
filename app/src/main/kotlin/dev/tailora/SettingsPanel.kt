package dev.tailora

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * The settings UI. Overlaid on the picture while connected: covers part of the screen from
 * the right in landscape, full screen in portrait; opening it does not drop the connection.
 * With connected == false it is a standalone page without the connection-only items.
 */
@SuppressLint("ViewConstructor")
class SettingsPanel(
    context: Context,
    private val saved: Saved,
    private val actions: Actions,
    private val connected: Boolean = true,
) : FrameLayout(context) {
    /** Actions that make no sense without a connection need not be implemented. */
    interface Actions {
        fun orientationChanged() {}
        fun portraitOnKeyboardChanged() {}
        fun codecChanged() {}
        fun statsChanged() {}
        fun reconnect() {}
        fun showDevices() {}
        fun quit() {}
        fun resetBall()
        fun closed()
        fun thumbnailsChanged()
        fun openLink(url: String)
    }

    private val sheet = LayoutInflater.from(context).inflate(R.layout.settings, this, false)
    private val list: LinearLayout = sheet.findViewById(R.id.list)
    private val stats = LinkedHashMap<String, TextView>()
    private var report = ""
    init {
        visibility = GONE
        if (connected) {
            setBackgroundColor(0x80000000.toInt())
            setOnClickListener { close() }
        }
        // Tapping empty space inside the panel should not close it
        sheet.isClickable = true
        sheet.findViewById<View>(R.id.close).setOnClickListener { close() }
        addView(sheet)
    }

    fun open() {
        if (visibility == VISIBLE) return
        build()
        visibility = VISIBLE
        (list.parent as View).scrollTo(0, 0)
        if (!connected) return
        val distance = 48 * resources.displayMetrics.density
        alpha = 0f
        sheet.translationX = distance
        animate().alpha(1f).setDuration(160)
        sheet.animate().translationX(0f).setDuration(200)
    }

    fun close() {
        if (visibility != VISIBLE) return
        animate().cancel()
        visibility = GONE
        actions.closed()
    }

    /** Recompute width and margins on orientation change and system-bar changes. */
    fun fit(insets: WindowInsets?) {
        val dp = resources.displayMetrics.density
        val wide = resources.configuration.screenWidthDp >= 600
        if (!connected) {
            // As a standalone page the outer view avoids system bars; in landscape keep the content centered instead of stretching it
            sheet.layoutParams = LayoutParams(if (wide) (560 * dp).toInt() else -1, -1, Gravity.CENTER_HORIZONTAL)
            sheet.setPadding((20 * dp).toInt(), 0, (20 * dp).toInt(), 0)
            return
        }
        sheet.layoutParams = LayoutParams(if (wide) (440 * dp).toInt() else -1, -1, Gravity.END)
        val cutout = insets?.displayCutout
        val side = (20 * dp).toInt()
        sheet.setPadding(
            side + if (wide) 0 else cutout?.safeInsetLeft ?: 0,
            cutout?.safeInsetTop ?: 0,
            side + (cutout?.safeInsetRight ?: 0),
            cutout?.safeInsetBottom ?: 0,
        )
    }

    private fun build() {
        list.removeAllViews()
        stats.clear()

        if (connected) {
            group("Computer") {
                action(saved.device?.name ?: "Not added", "Device list") { close(); actions.showDevices() }
                action("Reconnect") { close(); actions.reconnect() }
            }
        }
        group("Device list") {
            toggle("Show last pictures", saved.thumbnails) { saved.thumbnails = it; actions.thumbnailsChanged() }
        }
        note("Pictures stay on this phone only; turning this off deletes them immediately.")
        group("Screen") {
            choice("Orientation", listOf("Landscape", "Portrait"), if (saved.portrait) 1 else 0) { saved.portrait = it == 1; actions.orientationChanged() }
            toggle("Portrait mode when typing", saved.portraitOnKeyboard) { saved.portraitOnKeyboard = it; actions.portraitOnKeyboardChanged() }
            choice("Video codec", listOf("Auto", "H.264"), if (saved.forceH264) 1 else 0) { saved.forceH264 = it == 1; actions.codecChanged() }
        }
        note("Auto prefers HEVC, which uses less data. Pick H.264 if the picture glitches or refuses to start.")
        group("Live stats") {
            var spot: View? = null
            toggle("Show fps, latency and more over the picture", saved.stats) {
                saved.stats = it
                spot?.visibility = if (it) VISIBLE else GONE
                actions.statsChanged()
            }
            spot = screen("Position", saved.statsSpot) { saved.statsSpot = it; actions.statsChanged() }
            spot.visibility = if (saved.stats) VISIBLE else GONE
        }
        group("Floating ball") {
            action("Reset to top-left corner") { actions.resetBall(); toast("Moved back to the top-left corner") }
        }
        if (connected) {
            group("Connection status") {
                for (name in Stats().rows().keys) info(name, "—")
                action("Copy diagnostics") {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("stats", report))
                    toast("Copied; it does not include the computer address")
                }
            }
        }
        group("About") {
            info("Version", BuildConfig.VERSION_NAME)
            action("Licenses", "AGPL-3.0") { showLicences() }
        }
        note("Derived from TailRemote-for-Android, AGPL-3.0.")
        if (!connected) return
        val quit = LayoutInflater.from(context).inflate(R.layout.settings_quit, list, false)
        quit.setOnClickListener { actions.quit() }
        list.addView(quit)
    }

    private fun group(title: String, fill: LinearLayout.() -> Unit) {
        val view = LayoutInflater.from(context).inflate(R.layout.settings_group, list, false)
        view.findViewById<TextView>(R.id.title).text = title
        view.findViewById<LinearLayout>(R.id.rows).apply { clipToOutline = true }.fill()
        list.addView(view)
    }

    private fun note(text: String) {
        val view = LayoutInflater.from(context).inflate(R.layout.settings_note, list, false) as TextView
        view.text = text
        list.addView(view)
    }

    private fun ViewGroup.row(label: String, value: String): View {
        val view = LayoutInflater.from(context).inflate(R.layout.settings_row, this, false)
        view.findViewById<TextView>(R.id.label).text = label
        view.findViewById<TextView>(R.id.value).text = value
        addView(view)
        return view
    }

    private fun ViewGroup.info(label: String, value: String) {
        stats[label] = row(label, value).findViewById(R.id.value)
    }

    private fun ViewGroup.action(label: String, value: String = "", run: () -> Unit) {
        row(label, value).apply {
            findViewById<View>(R.id.next).visibility = VISIBLE
            setBackgroundResource(R.drawable.row)
            setOnClickListener { run() }
        }
    }

    private fun ViewGroup.choice(label: String, options: List<String>, selected: Int, changed: (Int) -> Unit): View {
        val inflater = LayoutInflater.from(context)
        val view = inflater.inflate(R.layout.settings_choice, this, false)
        view.findViewById<TextView>(R.id.label).text = label
        val group = view.findViewById<RadioGroup>(R.id.choices)
        val ids = options.mapIndexed { i, option ->
            val button = inflater.inflate(R.layout.settings_segment, group, false) as RadioButton
            button.id = generateViewId()
            button.text = option
            group.addView(button)
            button.isChecked = i == selected
            button.id
        }
        group.setOnCheckedChangeListener { _, id -> changed(ids.indexOf(id)) }
        addView(view)
        return view
    }

    /** A rectangle standing in for the screen, with three positions on the top and bottom rows. */
    private fun ViewGroup.screen(label: String, selected: Int, changed: (Int) -> Unit): View {
        val inflater = LayoutInflater.from(context)
        val view = inflater.inflate(R.layout.settings_screen, this, false)
        view.findViewById<TextView>(R.id.label).text = label
        val spots = ArrayList<RadioButton>()
        for ((i, name) in listOf("Top left", "Top middle", "Top right", "Bottom left", "Bottom middle", "Bottom right").withIndex()) {
            val row = view.findViewById<LinearLayout>(if (i < 3) R.id.top else R.id.bottom)
            val spot = inflater.inflate(R.layout.settings_spot, row, false) as RadioButton
            spot.text = name
            spot.isChecked = i == selected
            spot.setOnClickListener {
                spots.forEach { it.isChecked = it === spot }
                changed(i)
            }
            spots += spot
            row.addView(spot)
        }
        addView(view)
        return view
    }

    private fun ViewGroup.toggle(label: String, on: Boolean, changed: (Boolean) -> Unit) {
        val view = LayoutInflater.from(context).inflate(R.layout.settings_toggle, this, false) as Switch
        view.text = label
        view.isChecked = on
        view.setOnCheckedChangeListener { _, checked -> changed(checked) }
        addView(view)
    }

    fun showStats(value: Stats) {
        if (visibility != VISIBLE) return
        for ((name, text) in value.rows()) stats[name]?.text = text ?: "—"
        val webView = WebView.getCurrentWebViewPackage()
        report = value.report("${webView?.packageName} ${webView?.versionName}")
    }

    private fun showLicences() {
        fun asset(name: String) = context.assets.open("upstream/$name").bufferedReader().use { it.readText() }
        val text = "Tailora — AGPL-3.0, Copyright © 2026 Asif\n\nZXing core, androidx.webkit, Kotlin: Apache License 2.0\n\n" + asset("NOTICE.txt") + "\n" + asset("LICENSE")
        AlertDialog.Builder(context).setTitle("Licenses").setMessage(text).setPositiveButton("Close", null).show()
    }

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}
