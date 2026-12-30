package com.elitedarkkaiser.redmagic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RomSettingsLauncherIntegrationTest {
    private fun hide(
        device: String? = "NX809J",
        system: Boolean = true,
        enabled: Boolean = true,
        version: Int = 1,
        homepage: Boolean = true,
        entry: Boolean = true
    ) = RomSettingsLauncherIntegration.shouldHideLauncher(
        device, system, enabled, version, homepage, entry
    )

    @Test fun supportedHostHidesOnlyLauncherAlias() {
        assertTrue(hide())
        assertTrue(hide(device = "nx809j"))
    }

    @Test fun unsupportedRomOrDeviceKeepsLauncher() {
        assertFalse(hide(version = 0))
        assertFalse(hide(version = 2))
        assertFalse(hide(device = "blazer"))
        assertFalse(hide(device = "dodge"))
        assertFalse(hide(device = null))
    }

    @Test fun untrustedDisabledOrIncompleteHostKeepsLauncher() {
        assertFalse(hide(system = false))
        assertFalse(hide(enabled = false))
        assertFalse(hide(homepage = false))
        assertFalse(hide(entry = false))
    }
}
