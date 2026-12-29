package dev.tailora

import android.os.Build
import android.view.View
import android.view.WindowInsets

/** Content may extend behind the system bars, but buttons and text must avoid bars, cutout and keyboard. */
@Suppress("DEPRECATION")
fun padForSystemBars(view: View) {
    val (l, t, r, b) = listOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
    view.setOnApplyWindowInsetsListener { v, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(l + i.left, t + i.top, r + i.right, b + i.bottom)
        } else {
            v.setPadding(l + insets.systemWindowInsetLeft, t + insets.systemWindowInsetTop, r + insets.systemWindowInsetRight, b + insets.systemWindowInsetBottom)
        }
        insets
    }
}
