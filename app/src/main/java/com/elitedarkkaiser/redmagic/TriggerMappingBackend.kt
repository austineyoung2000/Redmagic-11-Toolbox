package com.elitedarkkaiser.redmagic

import android.content.Context
import android.util.Base64

/**
 * Keeps the stock TGK path unchanged. On custom ROMs, chooses between the
 * companion and the supported ROM mapper using the companion's existing
 * ownership handoff protocol.
 */
object TriggerMappingBackend {
    const val MODULE_BACKEND = "Trigger Bridge module"
    const val ROM_MAPPER_BACKEND = "ROM trigger_map"
    const val MINIMUM_MODULE_VERSION = "0.3.0"
    private const val MINIMUM_MODULE_VERSION_CODE = 10

    /*
     * Root-only validation escape hatch. This exists solely to exercise the
     * custom-ROM Trigger Bridge lifecycle on stock hardware without disabling
     * or damaging the firmware TGK implementation.
     *
     * Normal users never create this exact sentinel, so production selection
     * remains native-TGK-first.
     */
    private const val FORCE_MODULE_TEST_MARKER =
        "/data/local/tmp/redmagic-force-trigger-bridge"
    private const val FORCE_MODULE_TEST_TOKEN =
        "force-module-v1"

    private fun forceModuleForTesting(): Boolean {
        return RootShell.exec(
            "[ -f '$FORCE_MODULE_TEST_MARKER' ] && " +
                "grep -qx '$FORCE_MODULE_TEST_TOKEN' " +
                "'$FORCE_MODULE_TEST_MARKER'"
        )
    }

    fun moduleInstalled(): Boolean {
        return RootShell.exec(
            "prop='${TriggerBridgeModule.MODULE_PROP_PATH}'; " +
                "[ -r '${TriggerBridgeModule.CONTROL_PATH}' ] && " +
                "[ -x '${TriggerBridgeModule.DAEMON_PATH}' ] && " +
                "grep -qx 'id=redmagic_trigger_bridge' " +
                "\"\$prop\" || exit 1; " +
                "version_code=\$(sed -n " +
                "'s/^versionCode=//p' \"\$prop\" | head -n 1); " +
                "case \"\$version_code\" in " +
                "''|*[!0-9]*) exit 1 ;; esac; " +
                "[ \"\$version_code\" -ge " +
                "$MINIMUM_MODULE_VERSION_CODE ]"
        )
    }

    fun apply(
        context: Context,
        profile: NativeTgkProfile,
        mapping: NativeTgkOrientationMapping,
        displayWidth: Int,
        displayHeight: Int
    ): NativeTgkApplyResult {
        if (!DeviceCompatibility.isStockRedmagicFirmware()) {
            return applyCustomRom(context, profile, mapping, displayWidth >= displayHeight)
        }

        val forceModule = forceModuleForTesting()
        val nativeProbe = NativeTgkBridge.readState(context)
        if (!forceModule && nativeProbe.success) {
            TriggerBridgeModule.disableIfInstalled()

            val nativeResult = NativeTgkBridge.applyMapping(
                context = context,
                mapping = mapping,
                displayWidth = displayWidth,
                displayHeight = displayHeight,
                hapticsEnabled = profile.hapticsEnabled,
                leftBehavior = profile.effectiveLeftBehavior(),
                rightBehavior = profile.effectiveRightBehavior(),
                leftRapidFireCount =
                    profile.effectiveLeftRapidFireCount(),
                rightRapidFireCount =
                    profile.effectiveRightRapidFireCount()
            )

            if (nativeResult.success || !moduleInstalled()) {
                return nativeResult
            }

            /*
             * Some custom frameworks retain readable TGK transactions but
             * reject configuration. Release any partially armed vendor state
             * before falling back to the module.
             */
            runCatching { NativeTgkBridge.disable(context) }
        }

        if (!moduleInstalled()) {
            return NativeTgkApplyResult(
                success = false,
                backend = null,
                state = null,
                message = nativeProbe.message +
                    " | Trigger Bridge $MINIMUM_MODULE_VERSION or newer " +
                    "is not installed"
            )
        }

        /* Best effort: a partial vendor implementation must not remain armed. */
        runCatching { NativeTgkBridge.disable(context) }

        return TriggerBridgeModule.apply(context, profile)
    }

    /**
     * Only the companion's established ownership API may switch the ROM mapper.
     * No direct service/property writes are introduced by this preference.
     */
    private fun applyCustomRom(
        context: Context,
        profile: NativeTgkProfile,
        mapping: NativeTgkOrientationMapping,
        landscape: Boolean
    ): NativeTgkApplyResult {
        val preference = TriggerBackendPreferences.effective(context, profile.packageName)
        val mapper = RomTriggerMapper.probe()
            ?: return customFailure("Cannot verify ROM mapper state: ${RootShell.status()}")
        val moduleAvailable = moduleInstalled() && TriggerBridgeModule.enabled()
        val handoffAvailable = RomTriggerMapper.handoffInstalled()
        if (mapper == "unsupported") {
            return customFailure("ROM mapper contract not verified; leaving RedMagic Control untouched")
        }
        if (mapper != "absent" && !handoffAvailable) {
            return customFailure(
                "Trigger Bridge 0.3.7 or newer is required for safe ROM mapper handoff. " +
                    "RedMagic Control retains its own mapper settings."
            )
        }

        val candidates = CustomTriggerBackendPolicy.candidates(
            preference,
            bridgeAvailable = moduleAvailable,
            nativeAvailable = mapper == "available" && handoffAvailable &&
                RomTriggerMapper.eligible(profile)
        )
        if (candidates.isEmpty()) {
            return customFailure(
                "No compatible Toolbox backend. Install/enable Trigger Bridge, or use " +
                    "RedMagic Control independently. ROM mapping requires hold-only targets " +
                    "with haptics and bridge feedback disabled."
            )
        }

        val run = CustomTriggerBackendPolicy.activate(
            candidates,
            attempt = { candidate ->
                val result = when (candidate) {
                    CustomTriggerBackend.BRIDGE -> {
                        val applied = TriggerBridgeModule.apply(context, profile)
                        if (applied.success && mapper != "absent" && !RomTriggerMapper.releasedForBridge()) {
                            customFailure("Bridge started but native mapper release could not be verified")
                        } else applied
                    }
                    CustomTriggerBackend.ROM -> {
                        // Release only a bridge lease, not an active native lease.
                        if (!TriggerBridgeModule.releaseForNative()) {
                            return@activate CustomBackendAttempt.Blocked(
                                "Bridge release not verified; ROM handoff cancelled"
                            )
                        }
                        RomTriggerMapper.apply(mapping, landscape)
                    }
                }
                if (result?.success == true) CustomBackendAttempt.Active(result)
                else CustomBackendAttempt.Failed(result?.message ?: "ROM mapper not ready")
            },
            // A failed activation may have partially acquired inputs. The
            // companion must confirm off and virtual input removal first.
            cleanup = { TriggerBridgeModule.disableIfInstalled()?.success == true }
        )
        val result = run.result ?: return customFailure(run.failures.joinToString("; "))
        val preferred = if (preference == TriggerBackendPreference.ROM) CustomTriggerBackend.ROM
            else CustomTriggerBackend.BRIDGE
        val fallback = run.backend != preferred || run.failures.isNotEmpty()
        return if (fallback) result.copy(
            message = "${result.message}; fallback for ${preference.label}" +
                if (run.failures.isEmpty()) " (preferred backend unavailable or incompatible)"
                else ": ${run.failures.joinToString("; ")}"
        ) else result
    }

    private fun customFailure(message: String) = NativeTgkApplyResult(
        success = false, backend = null, state = null, message = message
    )

    fun readState(
        context: Context,
        activeBackend: String? = NativeTgkRuntimeState.activeBackend()
    ): NativeTgkApplyResult {
        if (!DeviceCompatibility.isStockRedmagicFirmware() && activeBackend == ROM_MAPPER_BACKEND) {
            return RomTriggerMapper.readState()
        }
        if (activeBackend == MODULE_BACKEND || !DeviceCompatibility.isStockRedmagicFirmware()) {
            val bridge = TriggerBridgeModule.readState()
            if (!DeviceCompatibility.isStockRedmagicFirmware() && activeBackend == MODULE_BACKEND &&
                bridge.success && bridge.state?.mappingEnabled() == true) {
                val mapper = RomTriggerMapper.probe()
                if (mapper == null || mapper == "unsupported" ||
                    (mapper != "absent" && !RomTriggerMapper.releasedForBridge())) {
                    return customFailure("Bridge ownership could not be verified; reconcile required")
                }
            }
            return bridge
        }

        val native = NativeTgkBridge.readState(context)
        if (native.success || !moduleInstalled()) {
            return native
        }

        return TriggerBridgeModule.readState()
    }

    fun disable(context: Context): NativeTgkApplyResult {
        if (!DeviceCompatibility.isStockRedmagicFirmware()) {
            return TriggerBridgeModule.disableIfInstalled() ?: NativeTgkApplyResult(
                success = false, backend = MODULE_BACKEND, state = null,
                message = "Trigger Bridge not verified for cleanup: ${RootShell.status()}"
            )
        }
        val native = NativeTgkBridge.disable(context)
        val module = TriggerBridgeModule.disableIfInstalled()

        if (native.success) {
            return native.copy(
                message = native.message +
                    if (module?.success == true) {
                        "; Trigger Bridge inactive"
                    } else {
                        ""
                    }
            )
        }

        if (module?.success == true) {
            return module
        }

        return NativeTgkApplyResult(
            success = false,
            backend = null,
            state = null,
            message = listOfNotNull(
                native.message,
                module?.message
            ).joinToString(" | ")
        )
    }
}

private object TriggerBridgeModule {
    const val MODULE_DIR =
        "/data/adb/modules/redmagic_trigger_bridge"
    const val CONTROL_PATH = "$MODULE_DIR/bridge-control.sh"
    const val DAEMON_PATH = "$MODULE_DIR/bin/redmagic-trigger-bridge"
    const val MODULE_PROP_PATH = "$MODULE_DIR/module.prop"

    private const val STATE_DIR =
        "/data/adb/redmagic_trigger_bridge"
    private const val CONFIG_PATH = "$STATE_DIR/config.conf"
    private const val PID_PATH = "$STATE_DIR/bridge.pid"

    private fun present(): Boolean {
        return RootShell.exec(
            "[ -r '$CONTROL_PATH' ] && " +
                "grep -qx 'id=redmagic_trigger_bridge' " +
                "'$MODULE_PROP_PATH'"
        )
    }

    fun enabled(): Boolean = RootShell.exec(
        "[ ! -e '$MODULE_DIR/disable' ] && [ ! -e '$MODULE_DIR/remove' ]"
    )

    fun releaseForNative(): Boolean {
        val idle = RootShell.exec(
            "[ \"\$(sh '$CONTROL_PATH' status 2>/dev/null)\" = inactive ] && " +
                "[ ! -e '$STATE_DIR/rom-mapper-stopped' ] && " +
                "for n in /sys/class/input/event*/device/name; do " +
                "[ \"\$(cat \"\$n\" 2>/dev/null)\" != redmagic_trigger_bridge ] || exit 1; done"
        )
        return idle || disableIfInstalled()?.success == true
    }

    fun apply(
        context: Context,
        profile: NativeTgkProfile
    ): NativeTgkApplyResult {
        val encoded = Base64.encodeToString(
            buildConfig(context, profile).toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP
        )

        val command = """
            redmagic_apply_trigger_bridge() {
                state='$STATE_DIR'
                control='$CONTROL_PATH'
                temporary='${CONFIG_PATH}.new'
                mkdir -p "${'$'}state" || return 1
                chmod 0700 "${'$'}state" || return 1
                printf '%s' '$encoded' |
                    base64 -d > "${'$'}temporary" || return 1
                chmod 0600 "${'$'}temporary" || return 1
                if cmp -s "${'$'}temporary" '$CONFIG_PATH'; then
                    rm -f "${'$'}temporary"
                else
                    # Stop the previous mapping before replacing coordinates.
                    # Never signal reload and on in immediate succession.
                    sh "${'$'}control" off >/dev/null || return 1
                    i=0
                    while [ "${'$'}i" -lt 20 ]; do
                        found=0
                        for n in /sys/class/input/event*/device/name; do
                            [ "${'$'}(cat "${'$'}n" 2>/dev/null)" = redmagic_trigger_bridge ] && found=1
                        done
                        [ "${'$'}found" = 0 ] && break
                        i=${'$'}((i + 1))
                        sleep 0.2
                    done
                    [ "${'$'}found" = 0 ] || return 1
                    mv -f "${'$'}temporary" '$CONFIG_PATH' || return 1
                fi
                # Already-running identical mappings must not be reloaded.
                [ "${'$'}(sh "${'$'}control" status)" = active ] ||
                    sh "${'$'}control" on >/dev/null || return 1
                i=0
                while [ "${'$'}i" -lt 20 ]; do
                    pid="${'$'}(cat '$PID_PATH' 2>/dev/null)"
                    if [ -n "${'$'}pid" ] &&
                        kill -0 "${'$'}pid" 2>/dev/null &&
                        [ "${'$'}(sh "${'$'}control" status)" = active ]; then
                        for n in /sys/class/input/event*/device/name; do
                            [ "${'$'}(cat "${'$'}n" 2>/dev/null)" = redmagic_trigger_bridge ] && return 0
                        done
                    fi
                    i=${'$'}((i + 1))
                    sleep 0.2
                done
                sh "${'$'}control" off >/dev/null
                return 1
            }
            redmagic_apply_trigger_bridge
            redmagic_status="${'$'}?"
            unset -f redmagic_apply_trigger_bridge
            (exit "${'$'}redmagic_status")
        """.trimIndent()

        if (!RootShell.exec(command)) {
            disableIfInstalled()
            return NativeTgkApplyResult(
                success = false,
                backend = TriggerMappingBackend.MODULE_BACKEND,
                state = null,
                message = "Trigger Bridge activation failed (virtual input not confirmed or root command failed): ${RootShell.status()}"
            )
        }

        return enabledResult("Trigger Bridge mapping enabled")
    }

    fun readState(): NativeTgkApplyResult {
        if (!TriggerMappingBackend.moduleInstalled()) {
            return NativeTgkApplyResult(
                success = false,
                backend = TriggerMappingBackend.MODULE_BACKEND,
                state = null,
                message = "Trigger Bridge " +
                    TriggerMappingBackend.MINIMUM_MODULE_VERSION +
                    " or newer is not installed"
            )
        }

        val output = RootShell.execForOutput(
            "control='$CONTROL_PATH'; " +
                "pid=\$(cat '$PID_PATH' 2>/dev/null); " +
                "state=\$(sh \"\$control\" status 2>/dev/null); " +
                "if [ -n \"\$pid\" ] && " +
                "kill -0 \"\$pid\" 2>/dev/null; then " +
                "if [ \"\$state\" = active ]; then " +
                "for n in /sys/class/input/event*/device/name; do " +
                "if [ \"\$(cat \"\$n\" 2>/dev/null)\" = redmagic_trigger_bridge ]; then printf active; exit 0; fi; done; " +
                "printf inactive; else printf '%s' \"\$state\"; fi; else exit 1; fi"
        )?.trim()

        if (output == null) {
            return NativeTgkApplyResult(
                success = false,
                backend = TriggerMappingBackend.MODULE_BACKEND,
                state = null,
                message = "Trigger Bridge daemon is not running"
            )
        }

        val active = output == "active"
        return NativeTgkApplyResult(
            success = true,
            backend = TriggerMappingBackend.MODULE_BACKEND,
            state = NativeTgkState(
                globalEnabled = active,
                leftEnabled = active,
                rightEnabled = active,
                hapticsEnabled = null
            ),
            message = if (active) {
                "Trigger Bridge mapping active"
            } else {
                "Trigger Bridge inactive"
            }
        )
    }

    fun disableIfInstalled(): NativeTgkApplyResult? {
        /*
         * Disable even an outdated installation. It must never retain input
         * ownership merely because it is too old to qualify for activation.
         */
        if (!present()) {
            return null
        }

        val disabled = RootShell.exec(
            """
            sh '$CONTROL_PATH' off >/dev/null || exit 1
            i=0
            while [ "${'$'}i" -lt 20 ]; do
                found=0
                for n in /sys/class/input/event*/device/name; do
                    [ "${'$'}(cat "${'$'}n" 2>/dev/null)" = redmagic_trigger_bridge ] && found=1
                done
                if [ "${'$'}found" = 0 ] && [ "${'$'}(sh '$CONTROL_PATH' status)" = inactive ]; then
                    exit 0
                fi
                i=${'$'}((i + 1))
                sleep 0.2
            done
            exit 1
            """.trimIndent()
        )

        return NativeTgkApplyResult(
            success = disabled,
            backend = TriggerMappingBackend.MODULE_BACKEND,
            state = if (disabled) {
                NativeTgkState(
                    globalEnabled = false,
                    leftEnabled = false,
                    rightEnabled = false,
                    hapticsEnabled = null
                )
            } else {
                null
            },
            message = if (disabled) {
                "Trigger Bridge mapping disabled"
            } else {
                "Could not disable Trigger Bridge"
            }
        )
    }

    private fun enabledResult(message: String): NativeTgkApplyResult {
        return NativeTgkApplyResult(
            success = true,
            backend = TriggerMappingBackend.MODULE_BACKEND,
            state = NativeTgkState(
                globalEnabled = true,
                leftEnabled = true,
                rightEnabled = true,
                hapticsEnabled = null
            ),
            message = message
        )
    }

    private fun buildConfig(
        context: Context,
        profile: NativeTgkProfile
    ): String {
        val portrait = profile.mappingFor(NativeTgkOrientation.PORTRAIT)
        val landscape = profile.mappingFor(NativeTgkOrientation.LANDSCAPE)
        val hapticStrength = HapticFeedback.Strength.fromKey(
            HapticFeedback.read(context).strength
        )

        val portraitLeft = portrait?.left.normalizedOr(2500, 5000)
        val portraitRight = portrait?.right.normalizedOr(7500, 5000)
        val landscapeLeft = landscape?.left.normalizedOr(2500, 5000)
        val landscapeRight = landscape?.right.normalizedOr(7500, 5000)

        return buildString {
            appendLine("enabled=1")
            appendLine("grab_devices=1")
            appendLine("swap_triggers=0")
            appendLine("left_behavior=${profile.effectiveLeftBehavior().vendorMode}")
            appendLine("right_behavior=${profile.effectiveRightBehavior().vendorMode}")
            appendLine("left_rapid_fire=${profile.effectiveLeftRapidFireCount()}")
            appendLine("right_rapid_fire=${profile.effectiveRightRapidFireCount()}")
            appendLine("haptics_enabled=${if (profile.hapticsEnabled) 1 else 0}")
            appendLine("haptic_gain=${hapticStrength.gain}")
            appendLine("haptic_duration_ms=${hapticStrength.durationMs}")

            for (rotation in 0..3) {
                val left = if (rotation % 2 == 0) {
                    portraitLeft
                } else {
                    landscapeLeft
                }
                val right = if (rotation % 2 == 0) {
                    portraitRight
                } else {
                    landscapeRight
                }
                appendLine("rot${rotation}_left_x=${left.first}")
                appendLine("rot${rotation}_left_y=${left.second}")
                appendLine("rot${rotation}_right_x=${right.first}")
                appendLine("rot${rotation}_right_y=${right.second}")
            }
        }
    }

    private fun NativeTgkRect?.normalizedOr(
        fallbackX: Int,
        fallbackY: Int
    ): Pair<Int, Int> {
        if (this == null || !isValid()) {
            return fallbackX to fallbackY
        }

        val centerX = (left.toLong() + right.toLong()) * 5_000L /
            captureWidth.toLong()
        val centerY = (top.toLong() + bottom.toLong()) * 5_000L /
            captureHeight.toLong()

        return centerX.toInt().coerceIn(0, 10_000) to
            centerY.toInt().coerceIn(0, 10_000)
    }
}


/** Property contract audited against IronShing's NX809J nx809j-evo12 device tree.
 * Module control owns the undo journal and mutually exclusive hardware handoff.
 */
private object RomTriggerMapper {
    // Distinguish a missing mapper from a failed root probe. A service
    // installed but not yet started still needs the handoff-capable module.
    fun probe(): String? = RootShell.execForOutput(
        "if [ ! -x /system_ext/bin/trigger_map ]; then printf absent; " +
            "elif [ \"\$(getprop ro.product.device)\" != NX809J ] || " +
            "! grep -Eq '^[[:space:]]*service[[:space:]]+trigger_map[[:space:]]+/system_ext/bin/trigger_map([[:space:]]|$)' " +
            "/system_ext/etc/init/trigger_map.rc; then printf unsupported; " +
            "else case \"\$(getprop ro.build.fingerprint | tr A-Z a-z)\" in " +
            "redmagic/nx809j*) printf unsupported ;; *) " +
            "case \"\$(getprop ro.build.display.id | tr A-Z a-z)\" in " +
            "redmagicos*) printf unsupported ;; *) " +
            "if [ -n \"\$(getprop init.svc.trigger_map)\" ]; then printf available; " +
            "else printf present; fi ;; esac ;; esac; fi"
    )?.trim()?.takeIf { it in setOf("available", "present", "absent", "unsupported") }

    fun releasedForBridge(): Boolean = RootShell.exec(
        "case \"\$(getprop init.svc.trigger_map)\" in stopped|'') exit 0 ;; *) exit 1 ;; esac"
    )

    fun handoffInstalled(): Boolean = RootShell.exec(
        "[ -r '${TriggerBridgeModule.CONTROL_PATH}' ] && " +
            "[ -r '${TriggerBridgeModule.MODULE_DIR}/mapper-owner.sh' ] && " +
            "[ ! -e '${TriggerBridgeModule.MODULE_DIR}/disable' ] && " +
            "[ ! -e '${TriggerBridgeModule.MODULE_DIR}/remove' ] && " +
            "grep -qx 'id=redmagic_trigger_bridge' '${TriggerBridgeModule.MODULE_PROP_PATH}' || exit 1; " +
            "version_code=\$(sed -n 's/^versionCode=//p' '${TriggerBridgeModule.MODULE_PROP_PATH}' | head -n 1); " +
            "case \"\$version_code\" in ''|*[!0-9]*) exit 1 ;; esac; " +
            "[ \"\$version_code\" -ge 19 ]"
    )

    fun eligible(profile: NativeTgkProfile): Boolean =
        !profile.hapticsEnabled && !profile.bridgeVisualFeedback &&
            profile.effectiveLeftBehavior() == NativeTgkTriggerBehavior.LONG_PRESS &&
            profile.effectiveRightBehavior() == NativeTgkTriggerBehavior.LONG_PRESS

    fun apply(mapping: NativeTgkOrientationMapping, landscape: Boolean): NativeTgkApplyResult? {
        if (!handoffInstalled()) return null
        val left = mapping.left ?: return null
        val right = mapping.right ?: return null
        if (!left.isValid() || !right.isValid()) return null
        fun point(rect: NativeTgkRect): Pair<Int, Int> =
            RomTriggerMapperCoordinates.panelPoint(
                rect.left.toLong() + rect.right,
                rect.top.toLong() + rect.bottom,
                rect.captureWidth, rect.captureHeight, landscape
            )
        val (lx, ly) = point(left)
        val (rx, ry) = point(right)
        val orientation = if (landscape) "landscape" else "portrait"
        val output = RootShell.execForOutput(
            "sh '${TriggerBridgeModule.CONTROL_PATH}' native-on $orientation $lx $ly $rx $ry"
        )?.trim()
        return if (output == "native-active") readState().takeIf {
            it.success && it.state?.mappingEnabled() == true
        } else null
    }

    fun readState(): NativeTgkApplyResult {
        val active = RootShell.execForOutput(
            "sh '${TriggerBridgeModule.CONTROL_PATH}' native-status"
        )?.trim() == "native-active"
        return NativeTgkApplyResult(
            success = true,
            backend = TriggerMappingBackend.ROM_MAPPER_BACKEND,
            state = NativeTgkState(
                globalEnabled = active, leftEnabled = active,
                rightEnabled = active, hapticsEnabled = false
            ),
            message = if (active) "ROM trigger_map mapping active" else "ROM mapper not ready"
        )
    }
}

internal object RomTriggerMapperCoordinates {
    // Toolbox stores display-space centers. Upstream stores panel-space
    // per-mille coordinates for canonical rotations 0 and 90.
    fun panelPoint(
        centerX2: Long, centerY2: Long, width: Int, height: Int, landscape: Boolean
    ): Pair<Int, Int> {
        val x = (centerX2 * 500L / width).toInt().coerceIn(0, 1000)
        val y = (centerY2 * 500L / height).toInt().coerceIn(0, 1000)
        return if (landscape) (1000 - y) to x else x to y
    }
}
