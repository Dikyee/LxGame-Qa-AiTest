package com.wangzan101.mika.cap.phone.display

import com.wangzan101.mika.core.testing.Properties
import org.junit.Assert.*
import org.junit.Test

class DisplayFrameGeometryPropertyTest {
    @Test fun quarterTurnsPreservePixelAreaAndPreviewNeverUpscalesOrChangesAspectBeyondRounding() {
        Properties.check("display-rotation-and-preview", cases = 4000, generate = { r ->
            listOf(r.nextInt(2, 8193), r.nextInt(2, 8193), r.nextInt(4), r.nextInt(1, 1000))
        }) { v ->
            val g = DisplayFrameGeometry(v[0], v[1], v[2])
            assertEquals(v[0].toLong() * v[1], g.width.toLong() * g.height)
            assertEquals(if (v[2] % 2 == 0) v[0] else v[1], g.width)
            val (w, h) = g.previewSize(v[3])
            assertTrue(w in 1..g.width); assertTrue(h in 1..g.height)
            // Integer height rounding, including a minimum one-pixel preview, has less than one-pixel error.
            assertTrue(kotlin.math.abs(h.toDouble() - g.height.toDouble() * w / g.width) <= 1.0)
        }
    }
}
