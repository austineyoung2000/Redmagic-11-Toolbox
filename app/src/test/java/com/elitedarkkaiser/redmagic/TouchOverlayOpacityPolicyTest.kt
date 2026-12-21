package com.elitedarkkaiser.redmagic

import org.junit.Assert.*
import org.junit.Test

class TouchOverlayOpacityPolicyTest {
    @Test fun threePassiveWindowsStayBelowAndroidLimit() {
        for (max in listOf(0f, 0.25f, 0.5f, 0.8f, 1f)) {
            val alpha = TouchOverlayOpacityPolicy.perWindowAlpha(max)
            val combined = 1f - (1f - alpha) * (1f - alpha) * (1f - alpha)
            assertTrue(combined <= max + 0.00001f)
        }
    }
}
