# Yozakura · Android

<div align="center">
<img src="assets/yozakura-icon.png" alt="Yozakura" width="120" />
</div>

An open-source companion app that can be used with LoveSpouse compatible toys\* and allows for a locally running AI to control said toys. The project aims to allow you to either freely roleplay or chat with your favorite character or let them control your toy. It works through llama.cpp or through LM-studio so you can download your fav tool enabled model and connect it. Only works on local network for now but tailscale instructions will be available in the future.

This is my first Kotlin project so expect some bugs or issues. Also i've built this project for myself and decided to open source it, I only have 1 LoveSpouse toy available which i initially built this project for and then decided on a whim to allow the rest to be connected too. The rest of the device protocols are available thanks to the [Love Spouse Controller](https://github.com/hirusha-adi/love-spouse-controller) project on github.

\*untested toys/features

Package `dev.toyai.yozakura`, minSdk 26, target/compileSdk 35.
Kotlin + Jetpack Compose

As I am a beginner I encourage any support or recommendations or ideas. Feel free to contribute too if you'd like to, I'm quite friendly. You can use AI to contribute as well just dont send 1 million line PR plz.

## Screenshots

<table>
  <tr>
    <td width="25%" align="center" valign="top"><img src="screenshots/chats.png" alt="All Chats" width="100%" /></td>
    <td width="25%" align="center" valign="top"><img src="screenshots/roleplaying.png" alt="Roleplaying" width="100%" /></td>
    <td width="25%" align="center" valign="top"><img src="screenshots/room.png" alt="Control Room" width="100%" /></td>
    <td width="25%" align="center" valign="top"><img src="screenshots/setup.png" alt="Setup" width="100%" /></td>
  </tr>
  <tr>
    <td width="25%" valign="top"><b>All Chats</b><br />Also the homepage of the app</td>
    <td width="25%" valign="top"><b>Roleplaying with Miko desu</b><br />Characters understand images and talk about them</td>
    <td width="25%" valign="top"><b>Control Room</b><br />Each toy will have different buttons depending on its functions.</td>
    <td width="25%" valign="top"><b>Settings/Setup page</b></td>
  </tr>
</table>

<table>
  <tr>
    <td width="25%" align="center" valign="top"><img src="screenshots/devices.png" alt="Devices" width="100%" /></td>
    <td width="25%" align="center" valign="top"><img src="screenshots/device_catalog.png" alt="Device Search" width="100%" /></td>
    <td width="25%" align="center" valign="top"><img src="screenshots/floating_window_settings.png" alt="Floating window settings" width="100%" /></td>
    <td width="25%" align="center" valign="top"><img src="screenshots/floating_window.png" alt="Floating Window" width="100%" /></td>
  </tr>
  <tr>
    <td width="25%" valign="top"><b>Protocols and Favorite devices/Recent devices</b></td>
    <td width="25%" valign="top"><b>Device Search with images</b><br />Similar to XToys.</td>
    <td width="25%" valign="top"><b>Floating window settings</b><br />To allow more comfortable one hand use ( ͡° ͜ʖ ͡°)</td>
    <td width="25%" valign="top"><b>Floating Window on the Homescreen</b><br />and Sparkle armpits</td>
  </tr>
</table>

## Run the Server on your PC (OPTIONAL)

This is only if you want to store the messages as well as the characters on your PC. It's a legacy feature that will eventually be phased out. Used to be good for the time when I only had a web app and wanted to share chats between.
Go to [Yozakura Server](https://github.com/cinnyamon/Yozakura-Server) and follow the instructions from there.

## Download

Grab the latest `Yozakura.apk` from the
[Releases](https://github.com/cinnyamon/Yozakura-Android/releases) page.

## What you can do

- **Two ways to connect**: **Direct** talks straight to any OpenAI-compatible
  model server (LM Studio, llama.cpp) and keeps every chat on the phone.
  **Yozakura server** points the app at the companion backend (not yet available, will make it public soon), which stores
  chats in SQLite and serves the web client. Both stream over SSE and render
  the same way.
- **Chats**: multi-chat history with three built-in characters (Currently only Sparkle, Yae Miko and Chocola. More coming soon and a way to add your own as well). Character narration
  renders as serif prose in purple bubbles; `**bold**` and `*italic*` come
  through.
- **Dashboard**: a live canvas with speed lanes, a
  grid of buttons that control various functions of the toy. On LoveSpouse devices the canvas is replaced by a mode grid.
- **Direct BLE control**: toys listen for BLE advertisements, so the phone
  advertises the command packets itself. In server mode the backend relay is
  a fallback if Bluetooth is unavailable; Direct mode has no backend, so
  movement is phone-Bluetooth only. The AI character tool calls
  run on the phone.
- **Pattern library**: when the AI creates a pattern, the phone saves it and
  replays it over its own Bluetooth. You can favorite, rename, remove, loop and change
  the speed as well from 0.25x to 4x.
- **Playback screen**: an animated view of the pattern similar to a music player, loop, speed etc.
- **Device support**: pick your toy family in Setup. See below.
- **Onboarding**: a walkthrough that appears on first-launch shows you some steps on how to set everything up.
- **Material You**: optional wallpaper-derived color scheme on Android 12+.

## Supported devices

Switch families under **Setup → Device**.

| Family                                                 | Modes                          | Notes                                    |
| ------------------------------------------------------ | ------------------------------ | ---------------------------------------- |
| Personal toy (the one the app was initially built for) | 3 speeds + 6 built-in patterns | MuSe / Galaku / Leten style OEM platform |
| LoveSpouse                                             | 9 vibration + 5 suction + heat | Generic LoveSpouse-family toys           |

More device families are welcome: add a profile in `data/Devices.kt` and the
encoder branch in `data/ToyBle.kt`.

## Setting up a local AI

The recommended path needs no backend at all.

1. **Run a model on your PC.** Install [LM Studio](https://lmstudio.ai) or
   [llama.cpp](https://github.com/ggml-org/llama.cpp) and load any
   open-weight instruct model that supports tool calling (I use qwen4-35B-a3b xs quant, but uncensored models work best for obv reasons). llama.cpp: `llama-server -m model.gguf --host 0.0.0.0 --port 8080`.
   In LM Studio, open the Developer tab and press Start Server.
2. **Connect the phone in Direct mode.** Setup -> Connectivity → pick
   **Direct**, enter your model server URL, for ex: `http://192.168.1.x:1234/v1`
   for LM Studio or `http://192.168.1.x:8080/v1` for llama.cpp, and tap Test.
   **IMPORTANT**Allow the port through your firewall otherwise it will not work. (sudo ufw allow 1234/tcp or 8080/tcp)
3. **Pick your device** under Setup -> Device and allow Bluetooth.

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

| Action                         | Command                                                                |
| ------------------------------ | ---------------------------------------------------------------------- |
| `speed1` / `speed2` / `speed3` | `e4 9c 6c` / `e7 07 5e` / `e6 8e 4f`                                   |
| `off`                          | `e5 15 7d`                                                             |
| `pattern4`..`pattern9`         | `e1 31 3b`, `e0 b8 2a`, `e3 23 18`, `e2 aa 09`, `ed 5d f1`, `ec d4 e0` |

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

GPL-3.0-only, see [LICENSE](LICENSE). Portions of the LoveSpouse advertisement
encoder are derived from love-spouse-controller, copyright (c) 2026 Hirusha
Adikari, MIT licensed (compatible with GPL-3.0); attribution lives in
`data/LoveSpouseEncoder.kt` and the full upstream notice in
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
