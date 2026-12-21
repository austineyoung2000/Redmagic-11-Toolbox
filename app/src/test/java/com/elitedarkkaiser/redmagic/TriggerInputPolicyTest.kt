package com.elitedarkkaiser.redmagic

import org.junit.Assert.*
import org.junit.Test

class TriggerInputPolicyTest {
    @Test fun acceptsOnlyExpectedPhysicalKeyEdges() {
        assertEquals(TriggerInputPolicy.Edge.DOWN, TriggerInputPolicy.edge("[ 254.847796] EV_KEY KEY_F7 DOWN", true))
        assertEquals(TriggerInputPolicy.Edge.UP, TriggerInputPolicy.edge("EV_KEY KEY_F8 UP", false))
        assertNull(TriggerInputPolicy.edge("EV_ABS ABS_DISTANCE 00000001", true))
        assertNull(TriggerInputPolicy.edge("EV_SYN SYN_REPORT 00000000", true))
        assertNull(TriggerInputPolicy.edge("EV_KEY KEY_F8 DOWN", true))
        assertNull(TriggerInputPolicy.edge("EV_KEY KEY_F7 REPEAT", true))
    }

    @Test fun binaryEventsMatchExistingCustomRomPolicy() {
        assertEquals(TriggerInputPolicy.Edge.DOWN, TriggerInputPolicy.edge(1, 65, 1, true))
        assertEquals(TriggerInputPolicy.Edge.UP, TriggerInputPolicy.edge(1, 66, 0, false))
        assertNull(TriggerInputPolicy.edge(3, 65, 1, true))
        assertNull(TriggerInputPolicy.edge(0, 0, 0, true))
        assertNull(TriggerInputPolicy.edge(1, 66, 1, true))
        assertNull(TriggerInputPolicy.edge(1, 65, 2, true))
    }

    @Test fun preservesStockShortcutFeedbackAndAllowsStandaloneCustomFeedback() {
        assertFalse(TriggerInputPolicy.shouldPulse(true, "NONE"))
        assertTrue(TriggerInputPolicy.shouldPulse(true, "MEDIA_NEXT"))
        assertTrue(TriggerInputPolicy.shouldPulse(false, "NONE"))
        assertTrue(TriggerInputPolicy.shouldPulse(false, "MEDIA_NEXT"))
    }
}
