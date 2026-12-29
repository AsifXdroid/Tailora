package dev.tailora

import android.os.Build
import org.json.JSONObject
import java.util.Locale

/** One batch of connection stats read by inject.js. Null means no data for this item yet. */
data class Stats(
    val state: String? = null,
    val codec: String? = null,
    val size: String? = null,
    val fps: Double? = null,
    val mbps: Double? = null,
    val roundTrip: Double? = null,
    val buffer: Double? = null,
    val decode: Double? = null,
    val lost: Long? = null,
    val dropped: Long? = null,
    val hardware: Boolean? = null,
    val hevcSupported: Boolean? = null,
) {
    /** The single line floating over the picture. lostBefore is the previous cumulative loss, used to compute the new loss. */
    fun line(lostBefore: Long?): String {
        if (codec == null && fps == null) return "Waiting for picture…"
        val newlyLost = if (lost != null && lostBefore != null) lost - lostBefore else 0
        return listOfNotNull(
            fps?.let { show(it, " fps") },
            roundTrip?.let { "Net " + show(it, " ms") },
            decode?.let { "Decode " + show(it, " ms") },
            mbps?.let { show(it, " Mbps", 1) },
            if (newlyLost > 0) "Lost +$newlyLost" else null,
        ).joinToString("  ")
    }

    /** The rows under "Connection status" in settings. */
    fun rows(): Map<String, String?> = linkedMapOf(
        "Video codec" to codec,
        "Resolution" to size,
        "FPS and bitrate" to listOfNotNull(fps?.let { show(it, " fps") }, mbps?.let { show(it, " Mbps", 1) }).joinToString(", ").ifEmpty { null },
        "Round trip" to roundTrip?.let { show(it, " ms") },
        "Decode" to decode?.let { show(it, " ms") },
        "Lost packets / frames" to lost?.let { "$it / ${dropped ?: "—"}" },
    )

    /** Contains no computer address; safe to copy out. */
    fun report(webView: String): String = buildString {
        for ((name, value) in rows()) appendLine("$name: ${value ?: "unknown"}")
        appendLine("Buffer: ${buffer?.let { show(it, " ms", 1) } ?: "unknown"}, State: ${state ?: "unknown"}")
        appendLine("Hardware decode (WebView-reported): ${yes(hardware)}, HEVC supported: ${yes(hevcSupported)}")
        appendLine("Phone: ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("WebView: $webView")
        append("App: ${BuildConfig.VERSION_NAME}")
    }

    private fun yes(value: Boolean?) = when (value) { true -> "Yes"; false -> "No"; null -> "Unknown" }

    companion object {
        private fun show(value: Double, unit: String, digits: Int = 0) = String.format(Locale.ROOT, "%.${digits}f%s", value, unit)

        fun parse(json: String?): Stats {
            val s = json?.takeIf { it != "null" }?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return Stats()
            fun value(key: String) = s.opt(key)?.takeIf { it != JSONObject.NULL }
            fun number(key: String) = (value(key) as? Number)?.toDouble()
            return Stats(
                state = value("state")?.toString(),
                codec = when (val c = value("codec")?.toString()?.substringAfter('/')) { "H265" -> "HEVC (H.265)"; "H264" -> "H.264"; else -> c },
                size = value("width")?.let { "$it×${value("height")}" },
                fps = number("fps"),
                mbps = number("mbps"),
                roundTrip = number("rttMs"),
                buffer = number("bufferMs"),
                decode = number("decodeMs"),
                lost = number("lost")?.toLong(),
                dropped = number("dropped")?.toLong(),
                hardware = value("hardware") as? Boolean,
                hevcSupported = value("hevcSupported") as? Boolean,
            )
        }
    }
}
