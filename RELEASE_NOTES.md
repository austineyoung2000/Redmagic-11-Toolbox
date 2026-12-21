# Redmagic 11 Toolbox 2.8.6

Evolution X 12.5 (Android 17) compatibility update for the REDMAGIC 11 Pro (NX809J), with the original stock REDMAGIC OS paths retained.

## Custom ROM changes

- Detect available hardware capabilities on non-stock firmware, including SAR inputs, RGB and the vibrator interfaces; report command acknowledgements in diagnostics.
- Prefer the confirmed AW vibrator duration/activation nodes on custom ROMs, retain the driver gain, and keep the stock haptic implementation.
- Accept physical F7/F8 press and release edges without treating ABS_DISTANCE, SYN_REPORT or autorepeat as shortcut actions. Respect existing trigger safety and mapped-game exclusions.
- Support compatible full-brightness RGB presets on non-stock firmware using the existing packed effect/cfg interface. Advanced RGB effects, split modes and dimming remain subject to the existing validated firmware templates.
- Select the ROM's merged trigger_map service for compatible hold-only profiles when it is available and active; fall back to the companion Trigger Bridge for other supported profiles. Coordinate ownership to avoid overlapping input grabs. Stock firmware remains native-TGK-first.
- Respect the custom-ROM touch-through overlay opacity limit.
- Fix sustained CPU usage from stale input readers by using blocking binary evdev reads on custom ROM SAR monitors and the bridge glow observer. Handle disconnected devices, isolate stderr, and stop held-action repeaters on cleanup.

## Installation

Install the signed 2.8.6 APK over the previous Toolbox to retain settings. For custom ROM trigger mapping and fallback, install companion [Redmagic Trigger Bridge 0.3.7](https://github.com/austineyoung2000/Redmagic-Trigger-Bridge/releases/tag/v0.3.7) and reboot. Root and matching NX809J hardware interfaces are required. Native stock TGK does not require the bridge for its normal path.

## Validation and known limits

The Evolution X compatibility-branch Android CI tests and signed release build passed; individual haptic/input behavior was tested on the owner's Evo X device before the final CPU correction. Full end-to-end physical regression testing of the final APK on both stock and custom ROMs remains pending, as does confirmation of idle CPU improvement and advanced RGB compatibility. The ROM mapper supports only its documented profile subset; fallback is intentional, not a claim of full vendor TGK parity.

Thanks to IronShing for the NX809J ROM mapper interface; all existing contributor history is retained.
