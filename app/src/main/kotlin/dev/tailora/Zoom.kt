package dev.tailora

/** Zoom and pan state for the WebView inside its container, using a top-left pivot (0, 0). */
class ViewZoom {
    var scale: Float = MIN_SCALE
        private set
    var tx: Float = 0f
        private set
    var ty: Float = 0f
        private set

    /** Zoom to [targetScale] and center the normalized point ([focusXFraction], [focusYFraction]) in the container. */
    fun focusOn(focusXFraction: Float, focusYFraction: Float, targetScale: Float, width: Float, height: Float) {
        scale = targetScale.coerceIn(MIN_SCALE, MAX_SCALE)
        if (width <= 0f || height <= 0f || scale <= MIN_SCALE) {
            reset()
            return
        }
        val fx = focusXFraction.coerceIn(0f, 1f)
        val fy = focusYFraction.coerceIn(0f, 1f)
        tx = width / 2f - fx * width * scale
        ty = height / 2f - fy * height * scale
        clamp(width, height)
    }

    /** Multiply the current zoom around container point ([focusX], [focusY]), keeping that point under the fingers. */
    fun zoomAt(factor: Float, focusX: Float, focusY: Float, width: Float, height: Float) {
        if (width <= 0f || height <= 0f || factor <= 0f) return
        val oldScale = scale
        val newScale = (oldScale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        if (newScale == oldScale) return
        val contentX = (focusX - tx) / oldScale
        val contentY = (focusY - ty) / oldScale
        scale = newScale
        tx = focusX - contentX * newScale
        ty = focusY - contentY * newScale
        clamp(width, height)
    }

    /** Shift the zoomed view by ([dx], [dy]) pixels in container space, clamped to keep the frame covered. */
    fun pan(dx: Float, dy: Float, width: Float, height: Float) {
        if (scale <= MIN_SCALE || width <= 0f || height <= 0f) return
        tx += dx
        ty += dy
        clamp(width, height)
    }

    /** Clamp scale and offsets so the WebView never reveals empty space outside the container. */
    fun clamp(width: Float, height: Float) {
        scale = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        if (width <= 0f || height <= 0f || scale <= MIN_SCALE) {
            tx = 0f
            ty = 0f
            return
        }
        tx = tx.coerceIn(width * (1f - scale), 0f)
        ty = ty.coerceIn(height * (1f - scale), 0f)
    }

    /** Reset back to fit-to-frame (1x zoom, no offset). */
    fun reset() {
        scale = MIN_SCALE
        tx = 0f
        ty = 0f
    }

    /** Convert a container x coordinate to a normalized 0..1 fraction of the unscaled WebView. */
    fun toContentFractionX(containerX: Float, width: Float): Float =
        if (width <= 0f) 0.5f else (((containerX - tx) / scale) / width).coerceIn(0f, 1f)

    /** Convert a container y coordinate to a normalized 0..1 fraction of the unscaled WebView. */
    fun toContentFractionY(containerY: Float, height: Float): Float =
        if (height <= 0f) 0.5f else (((containerY - ty) / scale) / height).coerceIn(0f, 1f)

    companion object {
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 4f
        const val TYPING_SCALE = 2.2f
    }
}
