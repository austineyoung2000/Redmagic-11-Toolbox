package com.elitedarkkaiser.redmagic

import org.junit.Assert.assertEquals
import org.junit.Test

class RomTriggerMapperCoordinatesTest {
    @Test fun portraitTargetsArePanelCoordinates() {
        assertEquals(250 to 750, RomTriggerMapperCoordinates.panelPoint(500, 1500, 1000, 1000, false))
    }

    @Test fun landscapeTargetsAreConvertedForCanonicalRotation90() {
        assertEquals(250 to 250, RomTriggerMapperCoordinates.panelPoint(1000, 1500, 2000, 1000, true))
        assertEquals(250 to 750, RomTriggerMapperCoordinates.panelPoint(3000, 1500, 2000, 1000, true))
    }

    @Test fun normalizesWithNonSquareCaptureAndBounds() {
        assertEquals(0 to 1000, RomTriggerMapperCoordinates.panelPoint(0, 6000, 1200, 3000, false))
        assertEquals(1000 to 0, RomTriggerMapperCoordinates.panelPoint(0, 0, 3000, 1200, true))
    }
}
