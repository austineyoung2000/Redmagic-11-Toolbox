package com.elitedarkkaiser.redmagic

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.util.concurrent.TimeUnit

data class DeviceCapabilityReport(
    val model: String,
    val marketName: String,
    val fingerprint: String,
    val isKnownRedmagic11Pro: Boolean,
    val fanAvailable: Boolean,
    val fanRpmAvailable: Boolean,
    val pumpAvailable: Boolean,
    val ledAvailable: Boolean,
    val triggersAvailable: Boolean,
    val sliderAvailable: Boolean,
    val stockFirmware: Boolean,
    val stockGameSuiteAvailable: Boolean,
    val nativeTgkAvailable: Boolean,
    val triggerBridgeAvailable: Boolean,
    val chargeSeparationAvailable: Boolean,
    val refreshRateAvailable: Boolean,
    val touchTuningAvailable: Boolean,
    val performanceModesAvailable: Boolean,
    val gyroSensitivityAvailable: Boolean,
    val superResolutionAvailable: Boolean,
    val dtsEqualizerAvailable: Boolean,
    val stockScreenRecorderAvailable: Boolean,
    val fpsMonitorAvailable: Boolean,
    val summary: String
)

object DeviceCapabilityScanner {
    private fun output(command: String): String {
        return RootShell.execForOutput(command)?.trim().orEmpty()
    }

    private fun prop(name: String): String {
        return output("getprop $name")
    }

    @Suppress("DEPRECATION")
    private fun packageInstalled(
        context: Context,
        packageName: String
    ): Boolean {
        return runCatching {
            context.packageManager.getApplicationInfo(
                packageName,
                0
            )
        }.isSuccess
    }

    /**
     * Check every vendor path directly first, then confirm all paths hidden
     * by SELinux with one read-only root command instead of one shell call
     * per path.
     */
    private fun probePaths(paths: Set<String>): Map<String, Boolean> {
        val direct = paths.associateWith { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        }
        val unresolved = direct.filterValues { exists -> !exists }.keys
        if (unresolved.isEmpty()) return direct

        val ordered = unresolved.toList()
        val command = ordered.mapIndexed { index, path ->
            val safe = path.replace("'", "'\\''")
            "[ -e '$safe' ] && printf '$index=1\\n' || " +
                "printf '$index=0\\n'"
        }.joinToString("; ")
        val rooted = output(command)
            .lineSequence()
            .mapNotNull { line ->
                val parts = line.split('=', limit = 2)
                val index = parts.getOrNull(0)?.toIntOrNull()
                    ?: return@mapNotNull null
                index to (parts.getOrNull(1) == "1")
            }
            .toMap()

        return paths.associateWith { path ->
            direct[path] == true ||
                ordered.indexOf(path).let { index ->
                    index >= 0 && rooted[index] == true
                }
        }
    }

    /**
     * A capability scan must not depend on the hardware writer's queue or
     * completion journal. This fixed, read-only root probe cannot change
     * hardware, and never replays a hardware command.
     */
    private fun probeCustomPaths(paths: Set<String>): Map<String, Boolean>? {
        val ordered = paths.toList()
        val command = "[ \"\$(id -u)\" = 0 ] || exit 1; " +
            ordered.mapIndexed { index, path ->
                "[ -e '$path' ] && printf '$index=1\\n' || printf '$index=0\\n'"
            }.joinToString("; ")
        return runCatching {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true).start()
            try {
                if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) {
                    null
                } else {
                    val result = DeviceCapabilityPolicy.parsePathProbe(
                        process.inputStream.bufferedReader().use { it.readText() },
                        ordered.size
                    )
                    result?.let { values -> ordered.mapIndexed { i, path -> path to values[i] }.toMap() }
                }
            } finally {
                process.destroy()
            }
        }.getOrNull()
    }

    private fun handlesIntent(
        context: Context,
        action: String
    ): Boolean {
        val intent = Intent(action)
        val packageManager = context.packageManager

        return packageManager.queryIntentActivities(
            intent,
            0
        ).isNotEmpty() ||
            packageManager.queryIntentServices(
                intent,
                0
            ).isNotEmpty() ||
            packageManager.queryBroadcastReceivers(
                intent,
                0
            ).isNotEmpty()
    }

    fun scan(context: Context): DeviceCapabilityReport {
        val identity = DeviceCompatibility.identity()
        val model = identity.detectedModel
        val marketName = identity.marketName
        val fingerprint = Build.FINGERPRINT.orEmpty().ifBlank { prop("ro.build.fingerprint") }

        val vendorPaths = setOf(
            DeviceCompatibility.Paths.FAN_ENABLE,
            DeviceCompatibility.Paths.FAN_LEVEL,
            DeviceCompatibility.Paths.FAN_RPM,
            DeviceCompatibility.Paths.PUMP_ENABLE,
            DeviceCompatibility.Paths.PUMP_FREQ,
            DeviceCompatibility.Paths.PUMP_SPEED,
            DeviceCompatibility.Paths.LED_EFFECT,
            DeviceCompatibility.Paths.LED_CFG,
            DeviceCompatibility.Paths.SAR0_MODE,
            DeviceCompatibility.Paths.SAR1_MODE,
            DeviceCompatibility.Paths.GYRO_ENABLE,
            DeviceCompatibility.Paths.GYRO_X,
            DeviceCompatibility.Paths.GYRO_Y,
            "/proc/driver/slider"
        )
        val stockFirmware = DeviceCompatibility.isStockRedmagicFirmware()
        val customNx809j = identity.supported && !stockFirmware
        val customPaths = if (customNx809j) probeCustomPaths(vendorPaths) else null
        val availablePaths = customPaths ?: probePaths(vendorPaths)
        fun exists(path: String): Boolean {
            return availablePaths[path] == true
        }

        val fanAvailable =
            exists(DeviceCompatibility.Paths.FAN_ENABLE) &&
            exists(DeviceCompatibility.Paths.FAN_LEVEL)

        val fanRpmAvailable =
            exists(DeviceCompatibility.Paths.FAN_RPM)

        val pumpAvailable =
            exists(DeviceCompatibility.Paths.PUMP_ENABLE) &&
            exists(DeviceCompatibility.Paths.PUMP_FREQ) &&
            exists(DeviceCompatibility.Paths.PUMP_SPEED)

        val ledDetected = exists(DeviceCompatibility.Paths.LED_EFFECT) &&
            exists(DeviceCompatibility.Paths.LED_CFG)
        val triggersDetected = exists(DeviceCompatibility.Paths.SAR0_MODE) &&
            exists(DeviceCompatibility.Paths.SAR1_MODE)
        // A failed root query is not proof that these NX809J interfaces are absent.
        // Keep configuration editable until a verified probe proves absence.
        // All hardware writes retain their own root/ownership/validation checks.
        val ledAvailable = DeviceCapabilityPolicy.controlsAvailable(
            ledDetected, customNx809j, customPaths != null
        )
        val triggersAvailable = DeviceCapabilityPolicy.controlsAvailable(
            triggersDetected, customNx809j, customPaths != null
        )

        /*
         * NX809J exposes Magic Key behavior primarily through
         * system settings, not a consistently readable node.
         * The physical slider is guaranteed by the model gate;
         * optional vendor signals only strengthen that result.
         */
        val sliderNodeAvailable = exists("/proc/driver/slider")
        val sliderPropertyPresent =
            if (identity.supported || sliderNodeAvailable) {
                false
            } else {
                prop("persist.sys.nubia.slider").isNotBlank()
            }
        val sliderAvailable = DeviceCapabilityPolicy.sliderAvailable(
            supportedModel = identity.supported,
            sliderNodeAvailable = sliderNodeAvailable,
            sliderPropertyPresent = sliderPropertyPresent
        )

        val gameSpaceInstalled = packageInstalled(
            context,
            "cn.nubia.gamelauncher"
        )
        val gameAssistInstalled = packageInstalled(
            context,
            "cn.nubia.gameassist"
        )
        val stockGameSuiteAvailable =
            DeviceCapabilityPolicy.stockGameSuiteAvailable(
                stockFirmware = stockFirmware,
                gameSpaceInstalled = gameSpaceInstalled,
                gameAssistInstalled = gameAssistInstalled
            )
        val nativeTgkAvailable =
            identity.supported &&
                NativeTgkBridge.readState(context).success
        val triggerBridgeAvailable =
            identity.supported &&
                TriggerMappingBackend.moduleInstalled()
        val chargeSeparationAvailable =
            ChargeSeparationController
                .probe(context)
                .compatible
        val gyroSensitivityAvailable =
            exists(DeviceCompatibility.Paths.GYRO_ENABLE) &&
                exists(DeviceCompatibility.Paths.GYRO_X) &&
                exists(DeviceCompatibility.Paths.GYRO_Y)
        val refreshRateAvailable =
            RefreshRateBridge.probe(context).compatible
        val touchTuningAvailable =
            TouchTuningController.probe(context).compatible
        val performanceModesAvailable =
            stockGameSuiteAvailable &&
                PerformanceModeController.probe(context).compatible
        val superResolutionAvailable = stockGameSuiteAvailable
        val fpsMonitorAvailable = stockGameSuiteAvailable
        val dtsEqualizerAvailable =
            stockFirmware && handlesIntent(
                context,
                "cn.zte.intent.action.EQUALIZERSERVICE"
            )
        val stockScreenRecorderAvailable =
            stockFirmware && handlesIntent(
                context,
                "cn.nubia.action.supersnap.screenrecord"
            )

        val summary = buildString {
            append("Model: ").append(model.ifBlank { "unknown" })
            if (marketName.isNotBlank()) append(" / ").append(marketName)
            append("\nCompatibility: ").append(
                if (identity.supported) {
                    "NX809J confirmed"
                } else {
                    "unsupported device"
                }
            )
            append("\nFan: ").append(if (fanAvailable) "available" else "missing")
            append("\nFan RPM: ").append(
                if (fanRpmAvailable) "available" else "missing"
            )
            append("\nPump: ").append(if (pumpAvailable) "available" else "missing")
            append("\nLED: ").append(if (ledDetected) "available" else if (ledAvailable) "unverified; controls editable" else "missing")
            if (customNx809j) append("\nCustom root path probe: ").append(if (customPaths != null) "verified" else "unverified")
            if (identity.supported) {
                val nodes = output("for n in effect cfg rgb reg fw brightness; do " +
                    "p=/sys/class/leds/aw22xxx_led/\$n; " +
                    "if [ -w \"\$p\" ]; then echo \"\$n:write\"; " +
                    "elif [ -e \"\$p\" ]; then echo \"\$n:present\"; else echo \"\$n:missing\"; fi; done")
                append("\nAW22xxx root probe: ").append(nodes.replace('\n', ' ').ifBlank { "unavailable" })
            }
            append("\nTriggers: ").append(if (triggersDetected) "available" else if (triggersAvailable) "unverified; controls editable" else "missing")
            append("\nSlider: ").append(if (sliderAvailable) "available" else "unknown/missing")
            append("\nStock REDMAGIC firmware: ").append(
                if (stockFirmware) "confirmed" else "not confirmed"
            )
            append("\nNative TGK: ").append(
                if (nativeTgkAvailable) "available" else "unavailable"
            )
            append("\nTrigger Bridge module: ").append(
                if (triggerBridgeAvailable) {
                    "available"
                } else {
                    "requires v${TriggerMappingBackend.MINIMUM_MODULE_VERSION}+"
                }
            )
            append("\nCharge separation: ").append(
                if (chargeSeparationAvailable) "available" else "unavailable"
            )
            append("\nRefresh rate: ").append(
                if (refreshRateAvailable) "available" else "unavailable"
            )
            append("\nTouch tuning: ").append(
                if (touchTuningAvailable) "available" else "unavailable"
            )
            append("\nPerformance modes: ").append(
                if (performanceModesAvailable) "available" else "unavailable"
            )
            append("\nGyroscope sensitivity: ").append(
                if (gyroSensitivityAvailable) "available" else "unavailable"
            )
            append("\nSuper resolution: ").append(
                if (superResolutionAvailable) "available" else "unavailable"
            )
            append("\nDTS equalizer: ").append(
                if (dtsEqualizerAvailable) "available" else "unavailable"
            )
            append("\nStock screen recorder: ").append(
                if (stockScreenRecorderAvailable) "available" else "unavailable"
            )
            append("\nPerformance monitor: ").append(
                if (fpsMonitorAvailable) "available" else "unavailable"
            )
        }

        return DeviceCapabilityReport(
            model = model,
            marketName = marketName,
            fingerprint = fingerprint,
            isKnownRedmagic11Pro = identity.supported,
            fanAvailable = fanAvailable,
            fanRpmAvailable = fanRpmAvailable,
            pumpAvailable = pumpAvailable,
            ledAvailable = ledAvailable,
            triggersAvailable = triggersAvailable,
            sliderAvailable = sliderAvailable,
            stockFirmware = stockFirmware,
            stockGameSuiteAvailable =
                stockGameSuiteAvailable,
            nativeTgkAvailable = nativeTgkAvailable,
            triggerBridgeAvailable = triggerBridgeAvailable,
            chargeSeparationAvailable =
                chargeSeparationAvailable,
            refreshRateAvailable = refreshRateAvailable,
            touchTuningAvailable = touchTuningAvailable,
            performanceModesAvailable =
                performanceModesAvailable,
            gyroSensitivityAvailable =
                gyroSensitivityAvailable,
            superResolutionAvailable =
                superResolutionAvailable,
            dtsEqualizerAvailable = dtsEqualizerAvailable,
            stockScreenRecorderAvailable =
                stockScreenRecorderAvailable,
            fpsMonitorAvailable = fpsMonitorAvailable,
            summary = summary
        )
    }
}
