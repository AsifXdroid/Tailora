package dev.tailora

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/** Settings opened from the device list; works without connecting to a computer. Changes apply the next time the picture opens. */
class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = Saved(this)
        val panel = SettingsPanel(this, saved, PageActions(saved), connected = false)
        setContentView(panel)
        padForSystemBars(panel)
        panel.fit(null)
        panel.open()
    }

    private inner class PageActions(private val saved: Saved) : SettingsPanel.Actions {
        override fun closed() = finish()
        override fun resetBall() {
            saved.ball = 0f to 0f
        }

        override fun thumbnailsChanged() {
            if (!saved.thumbnails) Thumbnails(this@SettingsActivity).deleteAll()
        }

        override fun openLink(url: String) = openInBrowser(Uri.parse(url))
    }
}

/** Hand it to the system browser. */
fun Activity.openInBrowser(url: Uri) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show()
    }
}
