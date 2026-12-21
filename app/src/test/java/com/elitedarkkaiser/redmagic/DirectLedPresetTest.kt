package com.elitedarkkaiser.redmagic

import org.junit.Assert.*
import org.junit.Test

class DirectLedPresetTest {
    @Test fun redLogoUsesVerifiedPackedPreset() {
        val pair = LogoBarSelection("steady", true, 255, true, 1, 255)
        assertEquals("echo 0x1002001 > /sys/class/leds/aw22xxx_led/effect && echo 1 > /sys/class/leds/aw22xxx_led/cfg",
            LedBrightness.directPresetCommand("logo", pair.encode(), 1))
        assertNull(LedBrightness.directPresetCommand("logo", pair.copy(barColor = 7).encode(), 1))
        assertNull(LedBrightness.directPresetCommand("logo", pair.copy(barEnabled = false).encode(), 1))
        assertNull(LedBrightness.directPresetCommand("logo", pair.copy(logoBrightness = 128).encode(), 1))
        assertNull(LedBrightness.directPresetCommand("triggers", LedBrightness.encode(128, "steady"), 1))
    }
}
