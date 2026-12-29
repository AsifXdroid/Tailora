package dev.tailora

import org.junit.Assert.*
import org.junit.Test

class StatsTest {
    private val stats = Stats(codec = "H.264", fps = 59.6, mbps = 0.94, roundTrip = 25.2, decode = 21.0, lost = 2018)

    @Test fun showsOneLine() = assertEquals("60 fps  Net 25 ms  Decode 21 ms  0.9 Mbps  Lost +7", stats.line(2011))

    @Test fun hidesLossWhenNothingNew() {
        assertFalse("Lost" in stats.line(2018))
        assertFalse("first sample has nothing to compare with", "Lost" in stats.line(null))
        assertFalse("a new connection starts counting from zero", "Lost" in stats.line(9999))
    }

    @Test fun waitsForPicture() = assertEquals("Waiting for picture…", Stats(state = "connecting").line(null))
}
