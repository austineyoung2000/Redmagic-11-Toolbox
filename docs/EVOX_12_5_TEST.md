# NX809J Evolution X 12.5 compatibility test

Owner diagnostics: kernel 6.12.38-android16-OP-WILD, SELinux enforcing;
both duration/activate and duration_aw/activate_aw produced physical vibration
with 100 ms duration and an explicit stop. Gain was not changed in the test.
The RGB class, SAR input devices, standard light/vibrator HALs, Toolbox and
Trigger Bridge were present; no provided denial implicated these devices.

- Non-stock haptics prefer the AW pair and retain current driver gain; duration
  selects the feedback strength. Fallback to the legacy pair is allowed only
  before activation. Stock retains legacy gain and activation.
- Non-stock trigger profiles requesting haptics prefer the installed bridge;
  stock native TGK remains first. The experimental bridge does not duplicate
  all native TGK features (e.g. rapid fire).
- Basic full-brightness RGB presets on non-stock ROM use the existing packed
  effect/cfg path instead of requiring a stock-hash-matched register replay.
  Advanced dimming, split and logo/bar modes still require verified templates;
  RGB Studio retains its existing validation. No new register values are used.
- Capability and boot diagnostics report RGB nodes, last LED command result
  and haptic backend acknowledgement. A successful sysfs command is not proof
  of physical output.

Test on Evo X: install the signed APK over 2.7.0, install companion bridge
0.3.5-evox-test and reboot. Test low/medium/high preview, enable module-mapped
shoulders with profile haptics, and verify touch mapping and feedback in a game.
Test simple full-brightness logo/trigger/fan presets, then advanced modes;
check device capability and boot diagnostics if they fail. Verify cooling,
notification/charging ownership, sleep/wake and boot persistence. Repeat on
stock OS. Physical test and RGB firmware compatibility remain unverified.
