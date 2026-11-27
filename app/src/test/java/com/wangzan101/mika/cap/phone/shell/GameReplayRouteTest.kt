package com.wangzan101.mika.cap.phone.shell

import org.junit.Assert.*
import org.junit.Test

class GameReplayRouteTest {
    @Test fun mainScreenCanNeverReceiveSavedReplayEvenIfMistakenlyMarkedOwned() {
        assertEquals("virtual_display_required", GameReplayRoute.denial(0, true, 0, 0))
        assertEquals("virtual_display_required", GameReplayRoute.denial(-1, true, 0, 0))
    }
    @Test fun foreignOrDestroyedVirtualScreensAreRejected() {
        assertEquals("virtual_display_required", GameReplayRoute.denial(12, false, 0, 0))
    }
    @Test fun unknownOrDifferentAndroidUsersCannotReceiveRecordedInput() {
        assertEquals("target_changed", GameReplayRoute.denial(12, true, -1, 0))
        assertEquals("target_changed", GameReplayRoute.denial(12, true, 10, 0))
    }
    @Test fun ownedVirtualScreenForCurrentAppUserIsAccepted() {
        assertNull(GameReplayRoute.denial(12, true, 0, 0))
        assertNull(GameReplayRoute.denial(7, true, 10, 10))
    }
}
