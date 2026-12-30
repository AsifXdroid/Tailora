package dev.tailora

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Device list and settings, stored only on the phone. */
class Saved(context: Context) {
    private val prefs = context.getSharedPreferences("shell", Context.MODE_PRIVATE)

    var devices: List<Device>
        get() {
            val list = runCatching { JSONArray(prefs.getString(DEVICES, "[]")) }.getOrElse { JSONArray() }
            return (0 until list.length()).mapNotNull { i ->
                val item = list.optJSONObject(i) ?: return@mapNotNull null
                val origin = item.optString("origin").ifEmpty { return@mapNotNull null }
                Device(origin, item.optString("name").ifEmpty { Device.defaultName(origin) }, item.optBoolean("auto"), item.optString("group").ifEmpty { null })
            }
        }
        set(value) {
            val list = JSONArray()
            value.forEach { list.put(JSONObject().put("origin", it.origin).put("name", it.name).put("auto", it.auto).put("group", it.group)) }
            prefs.edit().putString(DEVICES, list.toString()).apply()
        }

    init {
        // Migrate the old single-computer storage format
        val old = prefs.getString("origin", null)
        if (old != null && !prefs.contains(DEVICES)) devices = emptyList<Device>().adding(old)
    }

    /** The computer being connected to, or the last one. */
    var origin: String?
        get() = prefs.getString("origin", null)
        set(value) = prefs.edit().putString("origin", value).apply()

    val device: Device? get() = origin?.let { current -> devices.firstOrNull { it.origin == current } }

    /** User-created groups, in display order. */
    var groups: List<String>
        get() {
            val list = runCatching { JSONArray(prefs.getString("groups", "[]")) }.getOrElse { JSONArray() }
            return (0 until list.length()).map { list.optString(it) }.filter { it.isNotEmpty() }
        }
        set(value) = prefs.edit().putString("groups", JSONArray(value).toString()).apply()

    /** Sections collapsed on the home page, stored as Section.key. */
    var collapsed: Set<String>
        get() = prefs.getStringSet("collapsed", null).orEmpty().toSet()
        set(value) = prefs.edit().putStringSet("collapsed", value).apply()

    /** Whether the device list shows each computer's last picture. */
    var thumbnails: Boolean
        get() = prefs.getBoolean("thumbnails", true)
        set(value) = prefs.edit().putBoolean("thumbnails", value).apply()

    var portrait: Boolean
        get() = prefs.getBoolean("portrait", false)
        set(value) = prefs.edit().putBoolean("portrait", value).apply()

    /** Whether opening the keyboard switches to portrait mode and zooms into the last tapped area. */
    var portraitOnKeyboard: Boolean
        get() = prefs.getBoolean("portraitOnKeyboard", true)
        set(value) = prefs.edit().putBoolean("portraitOnKeyboard", value).apply()

    var forceH264: Boolean
        get() = prefs.getBoolean("h264", false)
        set(value) = prefs.edit().putBoolean("h264", value).apply()

    /** Whether to show live stats over the picture. */
    var stats: Boolean
        get() = prefs.getBoolean("stats", false)
        set(value) = prefs.edit().putBoolean("stats", value).apply()

    /** Top row left, middle, right are 0 to 2; bottom row is 3 to 5. */
    var statsSpot: Int
        get() = prefs.getInt("statsSpot", 2).coerceIn(0, 5)
        set(value) = prefs.edit().putInt("statsSpot", value).apply()

    /** Which side the floating ball rests on (0 left, 1 right) and its height fraction, shared by both orientations; (0,0) is the top-left. */
    var ball: Pair<Float, Float>
        get() = prefs.getFloat("ballX", 0f) to prefs.getFloat("ballY", 0f)
        set(value) = prefs.edit().putFloat("ballX", value.first).putFloat("ballY", value.second).apply()

    // The system holds listeners weakly, so callers must keep their own reference
    fun watch(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(listener)
    fun unwatch(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(listener)

    private companion object {
        const val DEVICES = "devices"
    }
}
