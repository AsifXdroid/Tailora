package dev.tailora

import kotlin.math.abs

/** A rectangle the resting ball must not cover: camera cutout or live stats. In pixels. */
data class Block(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Where the ball may rest: follows the finger while dragging, snaps to the left or right edge on release, and shifts vertically around blocks. */
data class BallPlacement(
    val width: Float, val height: Float, val ball: Float,
    val side: Float, val margin: Float, val blocks: List<Block> = emptyList(),
) {
    private val maxX = maxOf(side, width - side - ball)
    private val maxY = maxOf(margin, height - margin - ball)

    fun drag(x: Float, y: Float) = x.coerceIn(side, maxX) to y.coerceIn(margin, maxY)

    fun nearerRight(x: Float) = x + ball / 2 > width / 2

    fun fraction(y: Float) = if (maxY > margin) (y - margin) / (maxY - margin) else 0f

    /** Position after snapping to an edge. fraction is the height ratio, 0 at the top; when blocked it moves to the nearest free spot. */
    fun rest(right: Boolean, fraction: Float): Pair<Float, Float> {
        val x = if (right) maxX else side
        val y = (margin + fraction * (maxY - margin)).coerceIn(margin, maxY)
        // The nearest free spot is either the original one or flush with a block's top or bottom edge
        val best = (blocks.flatMap { listOf(it.top - ball, it.bottom) } + y)
            .filter { it in margin..maxY && free(x, it) }
            .minByOrNull { abs(it - y) }
        return x to (best ?: y)
    }

    private fun free(x: Float, y: Float) = blocks.none { x < it.right && x + ball > it.left && y < it.bottom && y + ball > it.top }
}
