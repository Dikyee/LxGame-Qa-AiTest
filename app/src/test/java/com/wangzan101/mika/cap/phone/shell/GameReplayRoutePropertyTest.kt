package com.wangzan101.mika.cap.phone.shell

import com.wangzan101.mika.core.testing.Properties
import org.junit.Assert.*
import org.junit.Test

class GameReplayRoutePropertyTest {
    @Test fun everyAcceptedReplayRouteIsOwnedNonMainDisplayInTheExactAndroidUser() {
        Properties.check("virtual-replay-isolation", cases = 5000, generate = { r ->
            listOf(r.nextInt(-2, 10), if (r.nextBoolean()) 1 else 0, r.nextInt(-2, 10), r.nextInt(-2, 10))
        }) { v ->
            val denied = GameReplayRoute.denial(v[0], v[1] == 1, v[2], v[3])
            if (denied == null) { assertTrue(v[0] > 0); assertEquals(1, v[1]); assertTrue(v[2] >= 0); assertEquals(v[2], v[3]) }
            if (v[0] <= 0 || v[1] == 0) assertEquals("virtual_display_required", denied)
            if (v[0] > 0 && v[1] == 1 && (v[2] < 0 || v[2] != v[3])) assertEquals("target_changed", denied)
        }
    }
}
