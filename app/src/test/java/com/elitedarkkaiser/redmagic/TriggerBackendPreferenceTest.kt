package com.elitedarkkaiser.redmagic

import org.junit.Assert.assertEquals
import org.junit.Test

class TriggerBackendPreferenceTest {
    private val bridge = CustomTriggerBackend.BRIDGE
    private val rom = CustomTriggerBackend.ROM

    @Test fun defaultAndUnknownKeysAreAutomatic() {
        assertEquals(TriggerBackendPreference.AUTO, TriggerBackendPreference.fromKey(null))
        assertEquals(TriggerBackendPreference.AUTO, TriggerBackendPreference.fromKey("future"))
        TriggerBackendPreference.entries.forEach {
            assertEquals(it, TriggerBackendPreference.fromKey(it.name))
        }
    }

    @Test fun automaticAndBridgePreferCompanion() {
        listOf(TriggerBackendPreference.AUTO, TriggerBackendPreference.BRIDGE).forEach {
            assertEquals(listOf(bridge, rom), CustomTriggerBackendPolicy.candidates(it, true, true))
        }
    }

    @Test fun romPreferenceReversesOrder() {
        assertEquals(listOf(rom, bridge), CustomTriggerBackendPolicy.candidates(
            TriggerBackendPreference.ROM, true, true))
    }

    @Test fun onlyCompatibleBackendsAreCandidates() {
        TriggerBackendPreference.entries.forEach {
            assertEquals(listOf(bridge), CustomTriggerBackendPolicy.candidates(it, true, false))
            assertEquals(listOf(rom), CustomTriggerBackendPolicy.candidates(it, false, true))
            assertEquals(emptyList<CustomTriggerBackend>(), CustomTriggerBackendPolicy.candidates(it, false, false))
        }
    }

    @Test fun failedBridgeIsCleanedUpBeforeNativeFallback() {
        val calls = mutableListOf<String>()
        val result = CustomTriggerBackendPolicy.activate(
            listOf(bridge, rom),
            attempt = {
                calls.add(it.name)
                if (it == bridge) CustomBackendAttempt.Failed("bridge failed")
                else CustomBackendAttempt.Active("native ready")
            },
            cleanup = { calls.add("cleanup"); true }
        )
        assertEquals(listOf("BRIDGE", "cleanup", "ROM"), calls)
        assertEquals(rom, result.backend)
        assertEquals("native ready", result.result)
    }

    @Test fun failedCleanupCannotStartAnotherBackend() {
        val calls = mutableListOf<CustomTriggerBackend>()
        val result = CustomTriggerBackendPolicy.activate<String>(
            listOf(bridge, rom),
            attempt = { calls.add(it); CustomBackendAttempt.Failed("failed") },
            cleanup = { false }
        )
        assertEquals(listOf(bridge), calls)
        assertEquals(null, result.result)
        assertEquals(listOf("failed", "Cleanup not verified; fallback cancelled"), result.failures)
    }

    @Test fun unverifiedHandoffDoesNotTryAnotherBackend() {
        val calls = mutableListOf<CustomTriggerBackend>()
        val result = CustomTriggerBackendPolicy.activate<String>(
            listOf(rom, bridge),
            attempt = { calls.add(it); CustomBackendAttempt.Blocked("release not verified") },
            cleanup = { error("Blocked handoff must abort") }
        )
        assertEquals(listOf(rom), calls)
        assertEquals(null, result.backend)
    }

    @Test fun successfulFirstBackendDoesNotStartSecond() {
        val result = CustomTriggerBackendPolicy.activate(
            listOf(bridge, rom),
            attempt = { CustomBackendAttempt.Active(it.name) },
            cleanup = { error("Successful mapping must not be released") }
        )
        assertEquals(bridge, result.backend)
        assertEquals("BRIDGE", result.result)
        assertEquals(emptyList<String>(), result.failures)
    }
}
