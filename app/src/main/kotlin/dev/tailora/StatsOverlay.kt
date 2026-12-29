package dev.tailora

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.TextView

/** A separate live-stats layer fixed at the position chosen in settings; it does not move with anything else. It receives no touches; tapping it taps what is below. */
@SuppressLint("ViewConstructor")
class StatsOverlay(context: Context, private val saved: Saved) : TextView(context) {
    var onMoved: () -> Unit = {}
    private val dp = resources.displayMetrics.density
    private var lost: Long? = null

    init {
        setBackgroundResource(R.drawable.stats)
        setTextColor(0xE6FFFFFF.toInt())
        // The background is very light; the shadow keeps it readable even on white windows
        setShadowLayer(3 * dp, 0f, 0f, 0xE6000000.toInt())
        textSize = 12f
        fontFeatureSettings = "tnum"
        maxLines = 1
        val (h, v) = (10 * dp).toInt() to (5 * dp).toInt()
        setPadding(h, v, h, v)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = GONE
    }

    fun show(stats: Stats) {
        text = stats.line(lost)
        lost = stats.lost
    }

    /** Show or hide per settings, and place at the chosen spot. */
    fun arrange(insets: WindowInsets?) {
        visibility = if (saved.stats) VISIBLE else GONE
        if (!saved.stats) {
            lost = null
            text = Stats().line(null)
            onMoved()
            return
        }
        val gap = (16 * dp).toInt()
        val cutout = insets?.displayCutout
        val side = when (saved.statsSpot % 3) { 0 -> Gravity.LEFT; 1 -> Gravity.CENTER_HORIZONTAL; else -> Gravity.RIGHT }
        gravity = side
        val params = layoutParams as FrameLayout.LayoutParams
        params.gravity = (if (atTop()) Gravity.TOP else Gravity.BOTTOM) or side
        params.setMargins(gap, gap + (cutout?.safeInsetTop ?: 0), gap, gap + (cutout?.safeInsetBottom ?: 0))
        layoutParams = params
    }

    /** The space it now occupies, with a little margin, so the floating ball can avoid it. */
    fun block(): Block? {
        if (visibility != VISIBLE || width == 0) return null
        val gap = 8 * dp
        return Block(left - gap, top - gap, right + gap, bottom + gap)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) onMoved()
    }

    private fun atTop() = saved.statsSpot < 3
}
