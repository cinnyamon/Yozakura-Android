# Yozakura · Android

Native Kotlin + Jetpack Compose companion app for Yozakura. Chat with the
companions, watch them answer through a local LLM, and drive the vibration
toy straight from the phone's own Bluetooth, no PC adapter in the loop.

Package `dev.toyai.yozakura`, version 1.4.0, minSdk 26, target/compileSdk 35.

## What it does

- **Chats**: multi-chat history with Yae Miko, Sparkle and Chocola, streamed
  from the backend over SSE. AI narration renders as serif prose in purple
  bubbles; `**bold**` and `*italic*` come through.
- **Home**: serif wordmark, connection chip, search, pinned chats on top,
  unread dots, long-press menu (pin, delete), floating new-chat button that
  hides on scroll down and returns on scroll up.
- **The Room**: live drag canvas with three speed lanes and a fading trail,
  a 3x3 grid for the three speeds and patterns 4 to 9, tap a lit cell again to
  stop it, big STOP bar, and a command history page behind the clock icon.
- **Direct BLE control**: the toy listens for BLE advertisements, so the phone
  advertises the command packets itself. If Bluetooth is unavailable the app
  silently falls back to the backend's `/api/motor` relay. The backend is told
  (`phone_motor`) not to execute motor tool calls through the PC at all, so
  every AI-driven movement runs on the phone.
- **Pattern library**: when the AI creates a pattern (`motor_pattern` tool
  call), the phone saves it and plays it back over its own Bluetooth, same
  steps, interval and duration. A Patterns page (music icon in the Room
  header) lists everything saved: favorite it, replay or stop it, scale the
  pace with a 0.5x to 2x speed slider, or delete it. Identical requests
  collapse into one entry.
- **Setup**: three menus. Connectivity (server URL, status, Bluetooth
  enable/grant), Appearance (Material You colors from the wallpaper), Test
  (send one pulse to check the toy).
- **Material You**: optional wallpaper-derived color scheme on Android 12+,
  plus a monochrome adaptive icon layer so the launcher icon themes too.

## The BLE protocol

The toy is a passive receiver: it executes any advertisement whose
manufacturer data starts with its identity prefix.

```
company id  0x00FF
payload     6d b6 43 ce 97 fe 42 7c  +  3-byte command
```

| Action | Command |
| --- | --- |
| `speed1` / `speed2` / `speed3` | `e4 9c 6c` / `e7 07 5e` / `e6 8e 4f` |
| `off` | `e5 15 7d` |
| `pattern4`..`pattern9` | `e1 31 3b`, `e0 b8 2a`, `e3 23 18`, `e2 aa 09`, `ed 5d f1`, `ec d4 e0` |

`data/ToyBle.kt` builds and advertises these packets: one pulse per command,
kept live ~260ms so the radio actually emits it, LOW_LATENCY mode, high tx
power. Commands fired in quick succession coalesce, so the toy reacts to where
the finger ended up, not to every lane crossed.

Permissions: `BLUETOOTH_ADVERTISE` and `BLUETOOTH_CONNECT` on Android 12+
(requested at runtime from Setup), legacy Bluetooth permissions capped at
SDK 30.

## Backend

The app talks to a Yozakura backend (see the controller repo). Default URL is
the emulator alias `http://10.0.2.2:8000`; on a real phone set your PC's LAN
address in Setup, e.g. `http://192.168.1.x:8000`. The URL persists in app
preferences, so reinstalling over an existing install keeps it.

Avatars are fetched from the backend and cached by Coil.

## Build and install

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

A copy of the latest debug APK is kept at `output/Yozakura.apk` for sideloading.

Requirements: JDK 17+, Android SDK 35. Kotlin 2.0.21; the Lucide icon pack is
pinned to 1.1.0 because 2.x needs a newer Kotlin stdlib than this project
uses. Icons are `Lucide.<Name>` ImageVector properties, not drawables.

## Notes

- No em dashes in UI copy, and text is kept minimal by design.
- The design direction is "Night Sakura": plum ink palette, blossom accent,
  lantern amber, moon violet, jade. The mockup that started it all is
  `public/android.html` in the controller repo.
- `output/` and `build/` artifacts are gitignored.