# Optional custom-ROM Settings entry (experimental)
 
The Toolbox remains an independently installed APK (`com.elitedarkkaiser.redmagic`).
No ROM integration is required to use it. This contract changes navigation only.
The same APK works with the normal launcher on stock or unsupported custom ROMs.

## Version 1 contract

* The system `com.android.settings` app advertises application metadata
  `com.elitedarkkaiser.redmagic.ROM_SETTINGS_ENTRY_VERSION` with integer value `1`.
* The host must limit this integration to the NX809J (the same exact `Build.DEVICE`
  check the Toolbox uses), and expose an actually reachable Settings entry whenever
  the Toolbox is installed and its exported alias is enabled.
* Resolve and launch only `com.elitedarkkaiser.redmagic/.RomSettingsEntry`, using an
  explicit intent. Do not require the APK to be privileged or preinstalled. Older
  versions may be opened through the explicit `.MainActivity` component, but they
  keep their original launcher icon.
* Refresh the entry after package add, remove, change and replace; hide it when
  unavailable. If the native RedMagic Control is absent, the Toolbox must still
  be accessible. Do not advertise the metadata on a ROM that cannot provide this
  entry in every supported Settings homepage style.
* The Toolbox disables only its own `.LauncherActivity` alias after checking the
  system Settings package, version, enabled state, and a reachable Settings home
  and ROM entry. Its real activity, widgets, services, permissions and root
  behavior remain unchanged. Stock firmware and ROMs with no contract retain the
  launcher icon. A fresh APK may need its first launch before hiding the icon.
* Detection reruns on application startup, foreground resume, and Settings
  package changes while the Toolbox process is alive. After replacing a ROM,
  the next Toolbox process start/boot restores the launcher if the contract is
  gone. An uninstalled or disabled Toolbox never leaves a permanent Settings tile.

Settings does not control the Toolbox's hardware or grant it root; no change to
your existing authorization or competing hardware-owner behavior is implied.

## Validation checklist

1. NX809J stock: normal app drawer icon and launch; existing widgets, tiles and
   root authorization unchanged.
2. NX809J with a supporting RR build: absent APK = one full-width native card;
   installed APK = two upright cards beside each other; launch each independently.
3. First launch: Toolbox icon disappears, explicit Settings entry still launches.
4. APK uninstall/disable: Toolbox card vanishes; native card grows to full width.
   Native app absent: Toolbox remains independently reachable via its own card.
5. Unsupported ROM, Pixel or OnePlus identity: no launcher hiding; no new RR
   Settings entry.
6. Update/reboot/rollback to a ROM without the metadata: launcher is restored
   on reconciliation. Check accent, light/dark, Classic/Original/V1/V2, desktop,
   landscape, RTL, and large font settings.
7. Verify signatures/package update path before distributing the experimental APK.
