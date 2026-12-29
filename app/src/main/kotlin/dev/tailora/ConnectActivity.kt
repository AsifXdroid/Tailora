package dev.tailora

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * Home page: pick the computer to connect to. When one is set to auto-connect, opening the
 * app goes straight to the picture. This is the launcher entry point.
 */
class ConnectActivity : Activity() {
    private lateinit var saved: Saved
    private lateinit var thumbnails: Thumbnails
    private lateinit var list: LinearLayout
    private val checking = HashSet<String>()
    private var shown: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        saved = Saved(this)
        thumbnails = Thumbnails(this)
        val wantsList = savedInstanceState != null || intent.getBooleanExtra(EXTRA_LIST, false)
        val start = saved.devices.startWith()
        if (start != null && !wantsList) {
            connect(start)
            return
        }

        setContentView(R.layout.devices)
        padForSystemBars(findViewById(R.id.scroll))
        list = findViewById(R.id.list)
        findViewById<TextView>(R.id.version).text = "Tailora ${BuildConfig.VERSION_NAME}"
        findViewById<View>(R.id.add).setOnClickListener { addOptions(it) }
        findViewById<View>(R.id.settings).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        if (saved.devices.isEmpty() && savedInstanceState == null) add()
    }

    override fun onResume() {
        super.onResume()
        if (isFinishing) return
        render()
        check()
    }

    override fun onPause() {
        window.decorView.removeCallbacks(again)
        super.onPause()
    }

    @Deprecated("Not introducing androidx.activity; keeping the platform API")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(request, result, data)
        // A computer was added and the connection started; do not leave the home page behind it
        if (result == RESULT_OK) finish()
    }

    private fun addOptions(anchor: View) {
        // With no computers at all, groups make no sense
        if (saved.devices.isEmpty()) return add()
        PopupMenu(this, anchor).apply {
            menu.add("Add computer").setOnMenuItemClickListener { add(); true }
            menu.add("New group").setOnMenuItemClickListener { newGroup(); true }
            show()
        }
    }

    private fun add() {
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(this, AddActivity::class.java), 1)
    }

    private fun connect(device: Device) {
        saved.origin = device.origin
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    private val again = Runnable { check() }

    private fun check() {
        for (origin in saved.devices.map { it.origin }) {
            if (!checking.add(origin)) continue
            thread(name = "reachability") {
                val result = Reachability.check(origin)
                runOnUiThread {
                    checking.remove(origin)
                    known[origin] = result
                    if (!isDestroyed) render()
                }
            }
        }
        window.decorView.removeCallbacks(again)
        window.decorView.postDelayed(again, CHECK_MS)
    }

    private fun render() {
        val devices = saved.devices
        val groups = saved.groups
        val states = devices.associate { it.origin to (known[it.origin] ?: Reachability.CHECKING) }
        val collapsed = saved.collapsed
        // Do not rebuild when nothing changed, so taps in progress are not interrupted
        val now = listOf(devices, groups, states, collapsed, saved.thumbnails, devices.map { thumbnails.savedAt(it.origin) })
        if (now == shown) return
        shown = now

        list.removeAllViews()
        findViewById<View>(R.id.empty).visibility = if (devices.isEmpty()) View.VISIBLE else View.GONE
        for (section in devices.sections(groups) { states.getValue(it.origin).isOffline }) {
            val hidden = section.title != null && section.key in collapsed
            if (section.title != null) header(section, section.title, hidden)
            if (!hidden) cards(section.devices.map { it to states.getValue(it.origin) })
        }
    }

    private fun header(section: Section, title: String, hidden: Boolean) {
        val header = LayoutInflater.from(this).inflate(R.layout.devices_header, list, false)
        header.findViewById<TextView>(R.id.title).text = "$title  ${section.devices.size}"
        header.findViewById<View>(R.id.arrow).rotation = if (hidden) 90f else -90f
        header.findViewById<View>(R.id.toggle).apply {
            if (Build.VERSION.SDK_INT >= 30) stateDescription = if (hidden) "Collapsed" else "Expanded"
            setOnClickListener {
                saved.collapsed = if (hidden) saved.collapsed - section.key else saved.collapsed + section.key
                render()
            }
        }
        if (section.custom) {
            header.findViewById<View>(R.id.group_more).apply {
                visibility = View.VISIBLE
                contentDescription = getString(R.string.group_options, title)
                setOnClickListener { groupOptions(it, title) }
            }
        }
        list.addView(header)
    }

    /** One column in portrait, two in landscape. */
    private fun cards(devices: List<Pair<Device, Reachability>>) {
        val columns = if (resources.configuration.screenWidthDp >= 600) 2 else 1
        val gap = (12 * resources.displayMetrics.density).toInt()
        for (group in devices.chunked(columns)) {
            val row = LinearLayout(this)
            for (i in 0 until columns) {
                val cell = group.getOrNull(i)?.let { (device, state) -> card(row, device, state) } ?: FrameLayout(this)
                row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = gap })
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = gap })
        }
    }

    private fun card(parent: ViewGroup, device: Device, state: Reachability): View {
        val card = LayoutInflater.from(this).inflate(R.layout.device, parent, false)
        card.clipToOutline = true
        card.findViewById<TextView>(R.id.name).text = device.name
        card.findViewById<TextView>(R.id.state).text = if (device.auto) "${state.label} · auto-connect" else state.label
        card.findViewById<ImageView>(R.id.dot).setColorFilter(
            getColor(
                when (state) {
                    Reachability.ONLINE -> R.color.online
                    Reachability.BAD_CERTIFICATE -> R.color.danger
                    else -> R.color.faint
                },
            ),
        )
        val picture = if (saved.thumbnails) thumbnails.load(device.origin) else null
        card.findViewById<ImageView>(R.id.picture).apply {
            setImageBitmap(picture)
            alpha = if (state.isOffline) 0.45f else 1f
        }
        card.findViewById<View>(R.id.placeholder).visibility = if (picture == null) View.VISIBLE else View.GONE
        val more = card.findViewById<View>(R.id.more)
        more.contentDescription = getString(R.string.device_options, device.name)
        more.setOnClickListener { options(it, device) }
        // The check result may be stale; even an offline computer may be opened to retry
        card.setOnClickListener { connect(device) }
        card.setOnLongClickListener { options(more, device); true }
        return card
    }

    private fun options(anchor: View, device: Device) {
        PopupMenu(this, anchor).apply {
            menu.add(if (device.auto) "Don't auto-connect" else "Auto-connect on launch").setOnMenuItemClickListener {
                saved.devices = saved.devices.connectingTo(if (device.auto) null else device.origin)
                render()
                true
            }
            menu.add("Move to group…").setOnMenuItemClickListener { move(device); true }
            menu.add("Rename").setOnMenuItemClickListener { rename(device); true }
            menu.add("Delete").setOnMenuItemClickListener { delete(device); true }
            show()
        }
    }

    private fun rename(device: Device) {
        askName("Rename", device.name, Device.defaultName(device.origin), 40) {
            saved.devices = saved.devices.renamed(device.origin, it)
            render()
        }
    }

    private fun move(device: Device) {
        val groups = saved.groups
        val current = groups.indexOf(device.group)
        val choices = listOf("No group") + groups + "New group…"
        AlertDialog.Builder(this).setTitle("Move to group")
            .setSingleChoiceItems(choices.toTypedArray(), current + 1) { dialog, which ->
                dialog.dismiss()
                if (which == choices.lastIndex) {
                    newGroup(device)
                } else {
                    saved.devices = saved.devices.movedTo(device.origin, groups.getOrNull(which - 1))
                    render()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** When device is not null, move it into the new group right away. */
    private fun newGroup(device: Device? = null) {
        askName("New group", "", "e.g. Home", 20) { name ->
            if (!canUse(name)) return@askName
            saved.groups += name
            if (device != null) saved.devices = saved.devices.movedTo(device.origin, name)
            render()
        }
    }

    private fun groupOptions(anchor: View, group: String) {
        PopupMenu(this, anchor).apply {
            menu.add("Rename").setOnMenuItemClickListener {
                askName("Rename group", group, group, 20) { name ->
                    if (name == group || !canUse(name)) return@askName
                    replaceGroup(group, name)
                }
                true
            }
            menu.add("Delete group").setOnMenuItemClickListener {
                // Computers survive; the group is easy to recreate, so no confirmation
                replaceGroup(group, null)
                Toast.makeText(this@ConnectActivity, "Group deleted; its computers were kept", Toast.LENGTH_SHORT).show()
                true
            }
            show()
        }
    }

    private fun replaceGroup(from: String, to: String?) {
        saved.groups = saved.groups.mapNotNull { if (it == from) to else it }
        saved.devices = saved.devices.groupRenamed(from, to)
        saved.collapsed -= "group:$from"
        render()
    }

    private fun canUse(group: String): Boolean {
        val problem = when {
            group.isEmpty() -> "Group name can't be empty"
            group in saved.groups -> "A group with that name already exists"
            else -> return true
        }
        Toast.makeText(this, problem, Toast.LENGTH_SHORT).show()
        return false
    }

    private fun askName(title: String, value: String, hint: String, limit: Int, done: (String) -> Unit) {
        val view = LayoutInflater.from(this).inflate(R.layout.device_name, FrameLayout(this), false)
        val field = view.findViewById<EditText>(R.id.name)
        field.filters = arrayOf(InputFilter.LengthFilter(limit))
        field.inputType = InputType.TYPE_CLASS_TEXT
        field.hint = hint
        field.setText(value)
        field.selectAll()
        AlertDialog.Builder(this).setTitle(title).setView(view)
            .setPositiveButton("Save") { _, _ -> done(field.text.toString().trim()) }
            .setNegativeButton("Cancel", null)
            .show()
        field.requestFocus()
    }

    private fun delete(device: Device) {
        AlertDialog.Builder(this).setTitle("Delete “${device.name}”?")
            .setMessage("Removes it from this phone only; the computer is unaffected. You can add it again later by scanning its QR code.")
            .setPositiveButton("Delete") { _, _ ->
                saved.devices = saved.devices.without(device.origin)
                if (saved.origin == device.origin) saved.origin = null
                thumbnails.delete(device.origin)
                known.remove(device.origin)
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    companion object {
        const val EXTRA_LIST = "list"
        private const val CHECK_MS = 10_000L

        /** Last check results, shown immediately on return instead of restarting at “Checking”. */
        private val known = HashMap<String, Reachability>()
    }
}
