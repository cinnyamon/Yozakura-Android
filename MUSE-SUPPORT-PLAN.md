# MuSe / LoveSpouse device support plan

Goal: drive every LoveSpouse / MuSe platform toy the official catalog knows about, the
way `lovespouse-controller` and the official app do, without breaking the original toy
or any saved pattern. Work happens in this repo (`android/`), with matching changes in
`backend/` and `relay/`.

## Ground rules (do not violate)

- Keep MATERIAL YOU / dynamicColors and every existing design decision. Do not remove.
- Preserve the legacy profiles and their action ids exactly: `classic`
  (`speed1..3`, `pattern4..9`, `off`) and `lovespouse` (`v1..v9`, `s1..s5`,
  `heat_on`, `heat_off`, `off`). Saved patterns use these strings and must stay valid.
- Keep the existing classic RF packet bytes untouched (that path is verified working).
- `relay/server.js` stays a thin shim. `relay/public/mockup.html` untouched.
- No em dashes in user-visible copy. Cheap CPU animations only. Keep the sakura look.
- `SECURITY-AUDIT-2026-12.md` stays git-ignored, never commit. Do not touch the
  user's README edits.
- Do not merge or open PRs until told.
- Do not guess UUIDs, encryption tables, or command bytes for the newer encrypted GATT
  or 2.4G families. Those stay research-only until a capture or newer source exists.
- Device images come from the catalog `Pics` URLs via the existing Coil dependency.

## Reference facts (verified)

- The official catalog snapshot lives at `/tmp/opencode/muse/repo/base/*.json`
  (3368 products, each `{"data": {...}}`). 163 unique `ClassicId` templates.
- Every button's `NewCommand` is a 2-digit hex string that is the exact command byte
  fed to `LoveSpouseEncoder`. Confirmed against `MuSe_bleCommand.txt` and the encoder.
- Encoder verified end to end: `encode(77624d5345, cmd)` reproduces the verified
  classic packet byte for byte (header `6db643ce97fe427c` plus the 3-byte tail; e.g.
  `0x01` -> `...e49c6c`, `0x00` -> `...e5157d`). The classic RF path and the catalog
  RF path are therefore the same protocol on wbMSE devices.
- The RF address is the 5-byte `BroadcastPrefix` only. Encoding with prefix + a 6-byte
  dummy address produces a malformed 17-byte payload. This is the core Stage 1 bug.
- Catalog prefixes: `77624d5345` (wbMSE, 3331), `77624b9665` (wbK96e, 22),
  `7762162343` (wb#C, 7), `776238a545` (wb8a5E, 4), `776296e533` (wb96e5, 3),
  `7762eb67c5` (wbeb67, 1). `MuSe_bleCommand.txt` also lists `7762737079` (wbspy).
- Only 376 products carry explicit button groups. The rest rely on app-side templates
  (2082 use template 1 "普通经典", 858 use template 3 "双马达独立控制经典"). 10 products
  have no `ClassicId` at all.
- `StopCommand` values are 2-hex plus the sentinels `NO`, `NOV`, and empty. Treat
  `NO` / `NOV` / empty / non-hex as "no explicit stop".
- Command blocks: `0x31-0x39` stop `0x30`; `0x41-0x49` stop `0x40`/`0x4A`;
  `0x91-0x99` stop `0x90`; legacy `0x01-0x09` stop `0x00`; heat `0x25` on / `0x24` off
  (extended `0x27`/`0x29` with stops `0x26`/`0x28`); some 12-mode toys continue with
  `0x51-0x53` and `0x61-0x63`.
- GATT MuSe (Dream Lover / Galaku): service `0000aaa0-0000-1000-8000-00805f9b34fb`,
  write characteristic `0000aaa1-...`, 2-byte frames `[AA, BB]`. Official classic path
  writes `[cmd, 0x00]`, stop `[0, 0]`.
- Reference advertiser (lovespouse-controller): `ADVERTISE_MODE_BALANCED`,
  `setConnectable(true)`, TX power HIGH, timeout 0; data has no device name, no tx
  power, manufacturer id `0x00FF`, and service uuid `0000ae8f-0000-1000-8000-00805f9b34fb`.
  Auto mode cycles prefixes with a 300 ms dwell.

---

## Stage 0: bundled catalog asset (done)

`android/scripts/build_muse_catalog.py` generates
`android/app/src/main/assets/muse_catalog.json` from the snapshot. Verified: 3368
products, 163 templates, zero template conflicts, 10 products without `ClassicId`,
1.0 MB asset. Re-run it whenever the snapshot is refreshed.

Schema:

```
{
  "version": 1,
  "templates": {
    "<templateId>": {
      "name": "<ClassicId name>",
      "groups": [ { "name": "...", "special": 0,
        "buttons": [ { "name": "Mode1", "cmd": "31", "stop": "30" } ] } ]
    }
  },
  "products": [ {
    "barcode": "8131", "title": "...", "name": "...", "model": "YCGS001",
    "image": "https://...png", "prefix": "77624d5345", "template": 138,
    "wireless": "2.4g", "bleName": "", "funcs": ["heating", "..."]
  } ]
}
```

Rules:

- Dedupe the 163 templates by `ClassicId[0].Id`; keep only buttons with a valid
  2-hex `cmd`. Preserve `stop` verbatim (including `NO` / `NOV` / empty).
- `prefix`: lowercase hex from `BroadcastPrefix` with spaces removed; fall back to
  `77624d5345` when blank.
- `title` / `name` / `model` from `Title` / `Name` / `DeviceTitle`. `image` from `Pics`
  (empty when absent). `funcs`: the truthy `FuncObj` keys.
- Products with no `ClassicId` get `template: 0` (mapped to the template 1 fallback).
- Validate: 3368 products, unique barcodes, 163 templates, asset well under 1.5 MB.

## Stage 1: fix the RF advertiser path

Files: `data/ToyBle.kt`, `data/Devices.kt`, call sites in `ui/ChatViewModel.kt` and
`ui/FriendsViewModel.kt`.

- Encode with the prefix only: `LoveSpouseEncoder.encode(prefix, commandByte)`. Delete
  `LS_ADDRESS` and the `p + LS_ADDRESS` concatenation.
- Prefix list: add `77624b9665` and `7762737079`. Keep `lovespousePrefix` semantics
  (-1 auto cycles all, otherwise pin one index).
- Advertise data for the LoveSpouse / catalog RF path: `setIncludeDeviceName(false)`,
  `setIncludeTxPowerLevel(false)`, `addManufacturerData(0x00FF, payload)`,
  `addServiceUuid(0000ae8f-...)`. Settings: `setConnectable(true)`, TX HIGH, timeout 0
  (matching the references). Mode stays LOW_LATENCY, not the references' BALANCED: it is
  the only shape verified to put packets on air inside a short dwell on real hardware
  (the classic path), while BALANCED's first packet can arrive after the dwell window.
  Leave the verified classic packet and its advertiser settings alone.
- Reliable per-dispatch advertising (the toy latches one advertisement, as the classic
  path proves):
  - Known prefix (a catalog device, or a pinned legacy prefix): advertise that one
    prefix for a reliable window (~300 ms), one start/stop, wait for `onStartSuccess`.
  - Auto (unknown legacy prefix): cycle the whole prefix list within this one dispatch
    (~300 ms each, no overlap) so the device hears the command whatever its family.
    This replaces the old "rotate one prefix per command" behaviour that broke patterns.
  - Report failure (not success) on `onStartFailure`, a missing advertiser, BT off, or
    missing permissions, so callers fall back honestly.
- Stop semantics: track the active action's stop byte per channel. `off` (and pattern
  end / pause) sends the active channel stop bytes, falling back to `0x00` when unknown.
  Legacy `lovespouse` off stays `0x00`; classic off stays its raw packet. (The
  per-action stop bytes arrive with the catalog model in Stage 2; Stage 1 keeps the
  legacy `off` -> `0x00` behaviour.)
- `isReady` / `send` must return false when the adapter is off, permissions are missing,
  or the advertise fails, so callers fall back honestly.

Done in this pass: prefix-only encoding (`LS_ADDRESS` removed), `77624b9665` and
`7762737079` appended to the prefix list (saved index choices keep their meaning),
reference-shaped advertiser with a 300 ms dwell, auto mode cycles every family inside
one dispatch instead of rotating one family per command, settings labels updated.
Classic path untouched. `./gradlew assembleDebug` passes; encoder verified against the
known classic frames.

## Stage 2: catalog-driven profiles

Files: `data/Devices.kt` (model + catalog repository), `data/AppSettings.kt`,
`ui/SettingsScreen.kt`, `ui/ChatViewModel.kt`, `data/DirectEngine.kt`,
`ui/DashboardScreen.kt`, `ui/PatternViz.kt`, `ui/PlaybackScreen.kt`,
`ui/FloatingControl.kt`, `ui/CallScreen.kt`, `ui/FriendChatScreen.kt`,
`ui/ChatScreen.kt`, `ui/FriendsViewModel.kt`, plus `backend/` and `relay/`.

Model:

- Extend `ToyAction` with optional `command: Int?`, `stop: Int?`, and channel/group info.
  Extend `DeviceProfile` with `imageUrl`, `barcode`, `prefix`, `transport`. Keep the
  existing constructors working via defaults.
- Catalog action ids are `g<groupIndex>b<buttonIndex>` (0-based), unique per product.
  Legacy ids are preserved for the two legacy profiles.
- Build a `DeviceProfile` per product: id `muse:<barcode>`, groups from the template's
  explicit buttons, else a conservative fallback (see table below). Display name is
  `Title` else `Name` else `DeviceTitle`.
- Resolve missing stops at dispatch time: high nibble 3 -> `0x30`, 4 -> `0x40`,
  9 -> `0x90`, 0 -> `0x00`, 5 -> `0x50`, 6 -> `0x60`, odd 2 -> `cmd - 1`, else `0x00`.

Fallback groups for templates with no buttons:

| template | name | fallback groups |
|---|---|---|
| 0 (no ClassicId) / 1 | 普通经典 | Vibration 31-39 stop 30 |
| 2 | 伸缩经典模式 | Extension 31-39 stop 30 |
| 3 | 双马达独立控制经典 | Motor A 31-39 stop 30; Motor B 41-49 stop 40 |
| 4 / 5 | 12按钮同步 / 独立 | A 31-39 stop 30; B 41-49 stop 40 |
| 7 | 带滑条调节震动 | Vibration 31-39 stop 30 |
| 9 | 15个按钮 | A 31-39 stop 30; B 41-46 stop 40 |
| 12 | 6个按钮 | Vibration 31-36 stop 30 |
| 13 | 上面6个，下面6个 | Top 31-36 stop 30; Bottom 41-46 stop 40 |
| 16 | 18个按钮 | Top 31-39 stop 30; Bottom 41-49 stop 40 |
| any other empty | | Vibration 31-39 stop 30 |

Repository and settings:

- A catalog repository loads the asset once (background), caches profiles, and resolves
  `muse:<barcode>` anywhere (including friend screens). Legacy profiles always resolve.
- `AppSettings.deviceId` accepts `classic`, `lovespouse`, or `muse:<barcode>`. Add a
  `toyTransport` setting (`rf` default, `gatt`). Keep `lovespousePrefix` for legacy.
- Settings Device page: selected-device card (image, name, barcode, prefix, transport),
  the two legacy families, and a searchable catalog picker (Coil images, search across
  title/name/model/barcode, capped list). Transport toggle RF / GATT.

Generalize dispatch, labels, and visuals:

- `ChatViewModel` resolves the active profile, exposes `actionLabel(action)`, and
  dispatches catalog actions through the profile. `DirectEngine.streamChat` takes the
  action list (and labels) from the profile instead of hardcoded lists; keep the legacy
  hints for `classic` / `lovespouse`.
- Profile-aware send: `ToyBle` gains a send path that takes the resolved command byte
  and stop byte from the active profile, so catalog actions carry their own bytes.
  Update `ChatViewModel.dispatchMotor` and the `FriendsViewModel` `ToyExec` handler.
  Legacy `send(context, action)` keeps working for the two legacy profiles.
- `DashboardScreen` renders profile groups for catalog devices (scrollable grid of
  tiles with labels and profile-aware waves); keep the classic speed-lane Room and the
  LoveSpouse board exactly as they are.
- `PatternViz` gains catalog-aware waves (level from the command low nibble, group
  color, heat/valve shapes) while keeping the legacy `speedWave` / `lovespouseWave`
  shapes. `WaveIcon` / `ActionViz` accept an optional profile.
- `PlaybackScreen`, `PatternsScreen`, `FloatingControl`, `ChatScreen` tool bubbles use
  profile-aware labels and waves. Floating quick buttons map to the active profile's
  primary actions for catalog devices; legacy built-ins stay for the legacy profiles.
- `CallScreen` / `FriendChatScreen` render the friend's profile groups (wrapped or
  scrollable) instead of branching on a `kind` string.

Backend and relay:

- `ChatRequest` gains `actions: Optional[list[str]]` and `action_labels`. Validate:
  max 40, each matches `^[A-Za-z0-9_-]{1,32}$`, `off` allowed. Build tool schemas per
  request. Keep `phone_motor` gating: `toyctl` only runs for the legacy `self.actions`;
  catalog actions are only accepted when `phone_motor` is true. History preview accepts
  any safe action id.
- Relay `TOY_COMMANDS` validation accepts the legacy set plus catalog ids matching
  `^g[0-9]{1,2}b[0-9]{1,2}$` (and `off`). Device pass-through allows `classic`,
  `lovespouse`, or `muse:<barcode>` (`^muse:[A-Za-z0-9_-]{1,32}$`), else `classic`.
- `FriendsViewModel` syncs `relay.device` when the selected device changes and executes
  `ToyExec` with the owner's active profile.

## Stage 3: GATT MuSe transport

Files: `AndroidManifest.xml`, `data/ToyBle.kt` (or a sibling `ToyGatt.kt`),
`ui/SettingsScreen.kt`.

- Manifest: add `BLUETOOTH_SCAN` (neverForLocation) and `ACCESS_FINE_LOCATION` with
  `maxSdkVersion=30`. Request scan/connect permissions at runtime on Android 12+.
- Scan for service `0000aaa0-...`, connect, write 2-byte `[cmd, 0x00]` frames to
  `0000aaa1-...`, stop `[0, 0]`. Periodic refresh (~1 s) for speed mode. Clean up on
  disconnect / transport switch.
- Transport setting selects RF (default) vs GATT. The Bluetooth status row reflects the
  selected transport's readiness.

## Verification

- `./gradlew clean assembleDebug` after each stage.
- Emulator (Pixel8): dynamic colors on/off, catalog images/search/selection, playback
  and patterns, floating window, chat/call boards, BLE status and permissions.
- Physical toys: confirm the selected barcode's groups move the toy and that `off`
  stops it. Report anything that does not match the catalog.

## Commit plan

One commit per stage (Stage 0 asset with Stage 2, or as its own commit), each with a
clear message. No merge, no PR, no tag until the user says so.