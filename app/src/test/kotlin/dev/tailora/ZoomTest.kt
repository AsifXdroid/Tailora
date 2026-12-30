package dev.tailora

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomTest {
    @Test
    fun focusOnCenterAtTwoX() {
        val z = ViewZoom()
        z.focusOn(0.5f, 0.5f, 2f, 1000f, 800f)
        assertEquals(2f, z.scale, 0.001f)
        assertEquals(-500f, z.tx, 0.001f)
        assertEquals(-400f, z.ty, 0.001f)
    }

    @Test
    fun focusOnCornerClampsInsideBounds() {
        val z = ViewZoom()
        z.focusOn(0f, 0f, 2f, 1000f, 800f)
        assertEquals(0f, z.tx, 0.001f)
        assertEquals(0f, z.ty, 0.001f)

        z.focusOn(1f, 1f, 2f, 1000f, 800f)
        assertEquals(-1000f, z.tx, 0.001f)
        assertEquals(-800f, z.ty, 0.001f)
    }

    @Test
    fun zoomOutToOneResetsOffsets() {
        val z = ViewZoom()
        z.focusOn(0.8f, 0.3f, 2.5f, 1000f, 800f)
        z.zoomAt(0.1f, 500f, 400f, 1000f, 800f)
        assertEquals(1f, z.scale, 0.001f)
        assertEquals(0f, z.tx, 0.001f)
        assertEquals(0f, z.ty, 0.001f)
    }

    @Test
    fun zoomAtKeepsFocalPointStable() {
        val z = ViewZoom()
        z.zoomAt(2f, 250f, 200f, 1000f, 800f)
        assertEquals(2f, z.scale, 0.001f)
        assertEquals(-250f, z.tx, 0.001f)
        assertEquals(-200f, z.ty, 0.001f)
        assertEquals(0.25f, z.toContentFractionX(250f, 1000f), 0.001f)
        assertEquals(0.25f, z.toContentFractionY(200f, 800f), 0.001f)
    }

    @Test
    fun panClampsAndRespectsReset() {
        val z = ViewZoom()
        z.focusOn(0.5f, 0.5f, 2f, 1000f, 800f)
        z.pan(2000f, -2000f, 1000f, 800f)
        assertEquals(0f, z.tx, 0.001f)
        assertEquals(-800f, z.ty, 0.001f)

        z.reset()
        assertEquals(1f, z.scale, 0.001f)
        assertEquals(0f, z.tx, 0.001f)
        assertEquals(0f, z.ty, 0.001f)
    }
}
