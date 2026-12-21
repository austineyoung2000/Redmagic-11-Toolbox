package com.elitedarkkaiser.redmagic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCapabilityPolicyTest {
    @Test
    fun unverifiedCustomProbeDoesNotLockEditorsButConfirmedAbsenceDoes() {
        assertTrue(DeviceCapabilityPolicy.controlsAvailable(false, true, false))
        assertFalse(DeviceCapabilityPolicy.controlsAvailable(false, true, true))
        assertFalse(DeviceCapabilityPolicy.controlsAvailable(false, false, false))
        assertTrue(DeviceCapabilityPolicy.controlsAvailable(true, false, true))
    }

    @Test
    fun pathProbeRequiresEveryExpectedResult() {
        org.junit.Assert.assertEquals(listOf(true, false), DeviceCapabilityPolicy.parsePathProbe("0=1\n1=0", 2))
        org.junit.Assert.assertNull(DeviceCapabilityPolicy.parsePathProbe("0=1", 2))
        org.junit.Assert.assertNull(DeviceCapabilityPolicy.parsePathProbe("0=1\n0=0", 2))
    }

    @Test
    fun confirmedModelMakesSliderAvailableWithoutOptionalSignals() {
        assertTrue(
            DeviceCapabilityPolicy.sliderAvailable(
                supportedModel = true,
                sliderNodeAvailable = false,
                sliderPropertyPresent = false
            )
        )
    }

    @Test
    fun customRomCanExposeSliderThroughDetectedNode() {
        assertTrue(
            DeviceCapabilityPolicy.sliderAvailable(
                supportedModel = false,
                sliderNodeAvailable = true,
                sliderPropertyPresent = false
            )
        )
    }

    @Test
    fun stockSuiteRequiresFirmwareAndBothPackages() {
        assertTrue(
            DeviceCapabilityPolicy.stockGameSuiteAvailable(
                stockFirmware = true,
                gameSpaceInstalled = true,
                gameAssistInstalled = true
            )
        )
        assertFalse(
            DeviceCapabilityPolicy.stockGameSuiteAvailable(
                stockFirmware = true,
                gameSpaceInstalled = true,
                gameAssistInstalled = false
            )
        )
    }
}
