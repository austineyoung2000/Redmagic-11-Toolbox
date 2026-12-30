# Experimental trigger backend preference

This branch extends Toolbox 2.8.6 (no release/tag or ROM changes).

- Hardware > Game trigger backend: global Automatic, Trigger Bridge, or ROM mapper.
- In a mapped game, open Game Space > Triggers > Backend. Tap the row to cycle the
  saved per-game override (global default, Automatic, Trigger Bridge, ROM mapper).
- Automatic and Trigger Bridge prefer the companion on custom ROMs. ROM mapper
  prefers a compatible native mapping. The live status shows the actual backend,
  and backend diagnostics report the preference and fallback reason.
- Existing EDIT L/R TARGETS, orientation layouts and profiles are unchanged.
  The ROM backend cannot represent rapid fire, toggle behavior, haptics or bridge
  feedback: Toolbox keeps those features by using the companion instead.
- Coordinated ROM mapping requires the enabled Trigger Bridge 0.3.7+ control
  interface (even if the Bridge daemon is not the selected backend). Without
  that interface, Toolbox does not write the native mapper settings directly:
  RedMagic Control can still operate its own mappings independently.
- Stock firmware retains the existing native-TGK-first path and fallback. The
  custom-ROM preference is not selectable/enforced on stock.
- Changes are reconciled by the existing foreground executor, and fallback is
  conditional on verified cleanup. Avoid independently toggling RedMagic
  Control's mapper while a Toolbox mapping owns the game.

## Device acceptance checklist

Test with RR's existing RedMagic Control and Toolbox side by side, root granted,
and an enabled 0.3.7+ companion. Use a configured game with complete L/R targets:

1. Automatic: Bridge active; native mapper stopped during the Bridge session;
   verify touch targets, ordinary multitouch and game exit restoration.
2. ROM preference: with long-press/hold-only on both sides, haptics and bridge
   feedback off, and RedMagic Control native mapping enabled, verify native
   active, Bridge inactive, targets and multitouch.
3. Switch within one game, both directions; actual status follows preference or
   reports fallback. Rotate, leave game, screen off, and return; no doubled
   touch events or stuck contacts. Verify RedMagic Control's prior native
   settings on game exit.
4. ROM preference with rapid fire or bridge haptics: companion fallback, no
   behavior downgrade.
5. No/disabled/outdated companion, or denied root: no unsafe attempt to take
   native ownership; independent RedMagic Control still works.
6. Stock REDMAGIC OS: native TGK first as before; module fallback tested only
   under established stock compatibility conditions; no custom preference.
7. Preserve existing RGB, split light controls, cooling, pump and other
   Toolbox/RedMagic Control functionality.

Read-only device verification (Termux, with root):
```sh
su -c '
echo "native mapper: $(getprop init.svc.trigger_map)"
echo "game foreground: $(getprop sys.rm.game_front)"
/data/adb/modules/redmagic_trigger_bridge/bridge-control.sh status
/data/adb/modules/redmagic_trigger_bridge/bridge-control.sh native-status
'
```

An installed module is not necessarily active; check during a mapped game.
