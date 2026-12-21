package com.elitedarkkaiser.redmagic

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class HapticPulseCommandTest {
    @Test fun customUsesAwRegardlessOfGain() {
        val dir = Files.createTempDirectory("haptic-test").toFile()
        try {
            listOf("duration", "activate", "duration_aw", "activate_aw", "gain").forEach {
                dir.resolve(it).writeText("unchanged")
            }
            val command = HapticPulseCommand.build(false, 30, 150)
                .replace("/sys/class/leds/zte_vibrator", dir.path)
            val child = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
            val output = child.inputStream.bufferedReader().readText()
            assertEquals(0, child.waitFor())
            assertEquals("activate_aw", output.trim())
            assertEquals("30", dir.resolve("duration_aw").readText().trim())
            assertEquals("0", dir.resolve("activate_aw").readText().trim())
            assertEquals("unchanged", dir.resolve("gain").readText())
            assertEquals("unchanged", dir.resolve("activate").readText())
            dir.resolve("duration_aw").delete()
            val fallback = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
            assertEquals("activate", fallback.inputStream.bufferedReader().readText().trim())
            assertEquals(0, fallback.waitFor())
            assertEquals("0", dir.resolve("activate").readText().trim())
        } finally { dir.deleteRecursively() }
    }

    @Test fun stockRetainsLegacyGainAndActivation() {
        val dir = Files.createTempDirectory("haptic-stock-test").toFile()
        try {
            listOf("duration", "activate", "duration_aw", "activate_aw", "gain").forEach {
                dir.resolve(it).writeText("unchanged")
            }
            val child = ProcessBuilder("sh", "-c", HapticPulseCommand.build(true, 100, 150)
                .replace("/sys/class/leds/zte_vibrator", dir.path)).redirectErrorStream(true).start()
            assertEquals("activate", child.inputStream.bufferedReader().readText().trim())
            assertEquals(0, child.waitFor())
            assertEquals("150", dir.resolve("gain").readText().trim())
            assertEquals("1", dir.resolve("activate").readText().trim())
            assertEquals("unchanged", dir.resolve("activate_aw").readText())
        } finally { dir.deleteRecursively() }
    }
}
