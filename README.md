# Yozakura · Android

An open-source companion app for local AI roleplay that can also drive
Bluetooth adult toys, straight from the phone. Chat with the companions,
watch them answer through an LLM running on your own PC, and let them move
your toy over the phone's own Bluetooth, no cloud, no account, no tracking.

Package `dev.toyai.yozakura`, minSdk 26, target/compileSdk 35.
Kotlin + Jetpack Compose, no server-side state on the phone.

## Download

Grab the latest `Yozakura.apk` from the
[Releases](https://github.com/cinnyamon/Yozakura-Android/releases) page.
Every `v*` tag builds and publishes an APK automatically. Debug-signed, so it
installs anywhere without a store.

## What it does

- **Two ways to connect**: **Direct** talks straight to any OpenAI-compatible
  model server (LM Studio, llama.cpp) and keeps every chat on the phone.
  **Yozakura server** points the app at the companion backend, which stores
  chats in SQLite and serves the web client. Both stream over SSE and render
  the same way.
- **Chats**: multi-chat history with three adult companions. AI narration
  renders as serif prose in purple bubbles; `**bold**` and `*italic*` come
  through.
- **The Room**: a live drag canvas with speed lanes and a fading trail, a
  grid of waveform buttons for every mode, tap a lit cell again to stop it,
  and a big STOP bar. On LoveSpouse devices the canvas is replaced by a mode grid.
- **Direct BLE control**: toys listen for BLE advertisements, so the phone
  advertises the command packets itself. In server mode the backend relay is
  a fallback if Bluetooth is unavailable; Direct mode has no backend, so
  movement is phone-Bluetooth only. Either way the AI-driven motor tool calls
  execute on the phone.
- **Pattern library**: when the AI creates a pattern, the phone saves it and
  replays it over its own Bluetooth. Favorite, rename, scrub, loop and change
  the speed of anything it has ever made, from 0.25x to 4x.
- **Playback screen**: an oscilloscope view of the pattern with a playhead,
  a scrubber to jump anywhere, loop, speed, and the full step sequence drawn
  as wave tiles.
- **Device support**: pick your toy family in Setup. See below.
- **Onboarding**: a first-launch walkthrough that gets you from a fresh
  install to a working local AI in four steps.
- **Material You**: optional wallpaper-derived color scheme on Android 12+.

## Supported devices

Switch families under **Setup → Device**.

| Family | Modes | Notes |
| --- | --- | --- |
| Original toy | 3 speeds + 6 built-in patterns | MuSe / Galaku / Leten style OEM platform |
| LoveSpouse | 9 vibration + 5 suction + heat | Generic LoveSpouse-family toys |

The LoveSpouse packets are encoded the same way the open-source
[love-spouse-controller](https://github.com/hirusha-adi/love-spouse-controller)
does (RF-style preamble, CRC-16, LFSR scrambling), with attribution in
`data/LoveSpouseEncoder.kt`. Those firmwares have not all been verified against
real hardware: if a mode does nothing on your device, it simply is not
implemented in its firmware. When the prefix family is set to **Auto**,
Yozakura cycles through all five known LoveSpouse prefixes until one responds.

More device families are welcome: add a profile in `data/Devices.kt` and the
encoder branch in `data/ToyBle.kt`.

## Setting up a local AI

The recommended path needs no backend at all.

1. **Run a model on your PC.** Install [LM Studio](https://lmstudio.ai) or
   [llama.cpp](https://github.com/ggml-org/llama.cpp) and load any
   open-weight instruct model that supports tool calling (a Qwen model works
   well). llama.cpp: `llama-server -m model.gguf --host 0.0.0.0 --port 8080`.
   In LM Studio, open the Developer tab and press Start Server.
2. **Connect the phone in Direct mode.** Setup → Connectivity → pick
   **Direct**, enter your model server URL, e.g. `http://192.168.1.x:1234/v1`
   for LM Studio or `http://192.168.1.x:8080/v1` for llama.cpp, and tap Test.
   Allow the port through your firewall. Chats are stored on the phone.
3. **Pick your device** under Setup → Device and allow Bluetooth.

Prefer server-stored chats? Switch the same page to **Yozakura server** and
enter the backend address (port 8000) from the companion repository instead;
that backend proxies your model server and keeps history in SQLite, shared
with the web client.

Everything stays on your LAN. The app talks only to the server you point it
at, and stores patterns and (in Direct mode) chats locally.

## The BLE protocol (original toy)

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
power. Commands fired in quick succession coalesce.

Permissions: `BLUETOOTH_ADVERTISE` and `BLUETOOTH_CONNECT` on Android 12+
(requested at runtime from Setup), legacy Bluetooth permissions capped at
SDK 30.

## Build from source

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Requirements: JDK 17+, Android SDK 35. Kotlin 2.0.21; the Lucide icon pack is
pinned to 1.1.0 because 2.x needs a newer Kotlin stdlib than this project
uses.

## License

MIT, see [LICENSE](LICENSE). Portions of the LoveSpouse advertisement encoder are
derived from love-spouse-controller, copyright (c) 2026 Hirusha Adikari, MIT
licensed; attribution lives in `data/LoveSpouseEncoder.kt`.