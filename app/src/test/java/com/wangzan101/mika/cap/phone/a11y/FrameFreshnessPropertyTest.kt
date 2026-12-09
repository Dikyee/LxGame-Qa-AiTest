package com.wangzan101.mika.cap.phone.a11y

import com.wangzan101.mika.core.testing.Properties
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FrameFreshnessPropertyTest {
    @Test fun productionTimestampMustStrictlyFollowLaunchEvenWhenConsumptionOccursLater() {
        Properties.check("frame-producer-launch-boundary", cases = 2500, generate = { r ->
            r.nextLong(1, 100000000) to r.nextLong(-1000, 1001)
        }) { (launch, offset) ->
            assertEquals(if (offset > 0) FrameFreshness.Serve.Fresh else FrameFreshness.Serve.Guarded,
                FrameFreshness.serve({ launch + offset }, launch))
            assertEquals(FrameFreshness.Serve.Guarded, FrameFreshness.serve({ null }, launch))
            var now = 0L
            val found = runBlocking { FrameFreshness.awaitNewFrame({ now }, { now += it }, { launch + offset }, launch, 120) }
            assertEquals(offset > 0, found)
            if (offset <= 0) assertEquals(120L, now)
        }
    }
}
