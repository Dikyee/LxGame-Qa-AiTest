package com.wangzan101.mika.core.cap.phone.game

import org.junit.Assert.*
import org.junit.Test

class GameCalibrationTest {
    @Test fun screenshotPixelsMapToSameNormalizedControlsAfterScaling() {
        assertEquals(GamePoint(500, 500), GameCalibration.point(959.5, 539.5, 1920, 1080))
        assertEquals(GamePoint(500, 500), GameCalibration.point(479.5, 269.5, 960, 540))
        assertEquals(GamePoint(999, 999), GameCalibration.point(1919.0, 1079.0, 1920, 1080))
        assertEquals(GamePoint(0, 0), GameCalibration.point(-1.0, -1.0, 1920, 1080))
    }
    @Test fun radiusKeepsPhysicalDistanceOnLandscapeScreens() {
        val center = GamePoint(170, 780)
        assertEquals(100, GameCalibration.radius(center, GamePoint(226, 780), 1920, 1080))
        assertEquals(100, GameCalibration.radius(center, GamePoint(170, 880), 1920, 1080))
    }
    @Test fun invalidRadiusAndNonFiniteInputRejected() {
        for (block in listOf<() -> Unit>(
            { GameCalibration.point(Double.NaN, 0.0, 1920, 1080) },
            { GameCalibration.point(0.0, 0.0, 0, 1080) },
            { GameCalibration.radius(GamePoint(100, 100), GamePoint(100, 100), 1920, 1080) },
            { GameCalibration.radius(GamePoint(100, 100), GamePoint(800, 800), 1920, 1080) },
        )) {
            try { block(); fail("Invalid calibration accepted") } catch (_: IllegalArgumentException) {}
        }
    }
}
