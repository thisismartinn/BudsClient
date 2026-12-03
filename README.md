# BudsConnect

A native Android app for Samsung Galaxy Buds. It's small, starts instantly and shows everything your earbuds can do, without the Samsung Wearable app.

<p>
  <img src="docs/screenshots/home.jpg" width="200" alt="Home screen">
  <img src="docs/screenshots/disconnected.jpg" width="200" alt="Disconnected state">
  <img src="docs/screenshots/advanced.jpg" width="200" alt="Advanced settings">
  <img src="docs/screenshots/picker.jpg" width="200" alt="Choose your earbuds">
</p>

Download the latest APK from [Releases](../../releases).

## Features

- **Home:** battery for each earbud and the case, with charging bolts, and whether the earbuds are in your ears, out of the case or in the case
- **Noise control:** noise cancelling, ambient sound and off, plus noise cancelling level, ambient volume, voice detection, siren detection and auto pause
- **Equalizer:** presets, a 9-band custom EQ (63 Hz – 16 kHz, ±10 dB), left/right balance and adaptive sound
- **Touch controls:** lock the touchpad, turn gestures on or off, set "touch and hold" separately for each earbud, and choose which noise modes to switch between
- **Find my earbuds:** make them beep, and mute either side
- **Advanced:** seamless connection, sidetone, call path control and more, depending on the model
- **About earbuds:** firmware, hardware and serial details, fit test, self test and a message log you can copy
- **Firmware:** update or downgrade from the online list, or install a `.bin` file
- **Rename:** change the earbuds' Bluetooth name from inside the app
- **Pairing mode** and **factory reset**

Settings only appear when your model and firmware support them.

## Why a rewrite?

BudsConnect is based on the reverse-engineered protocol work of [GalaxyBudsClient](https://github.com/timschneeb/GalaxyBudsClient), a cross-platform desktop app written in C# and Avalonia. That app is great on Windows, macOS and Linux, but a phone needs something different:

| | Desktop client (C# / Avalonia) | BudsConnect |
|---|---|---|
| Runtime | .NET + Avalonia, bundled with the app | Kotlin and Jetpack Compose, which Android already has |
| APK size | Tens of MB | **About 1.4 MB** |
| Startup | Loads the .NET runtime first | Opens instantly |
| Look and feel | Designed for desktop windows | Built for phones: system font, light and dark mode, predictive back, edge-to-edge |
| Background | Built for an always-on desktop | One foreground service while connected; no polling and no background reconnect loops |

The rewrite also makes some choices that suit a phone:

- **Connects only when it should:** when the earbuds connect to your phone, or when you tap Reconnect. It never retries in the background and drains your battery. If the data link drops while Bluetooth stays up (for example when you open the case), it quietly reattaches.
- **Only Samsung earbuds** appear in the device picker.
- **Changes are instant:** a setting updates on screen straight away, and the app keeps up with changes made on the earbuds themselves (case open/close, noise mode switched by touch).

## Technical breakdown

The code is in [`android/`](android/README.md) and split into two Gradle modules.

### `:protocol` — pure Kotlin, no Android dependency

All protocol code, unit-tested on the JVM:

- **SPP framing:** start/end markers, a CRC16 checksum and a stream parser that copes with partial and back-to-back packets. It also handles the alternative framing that the rename channel uses.
- **Message ids, models, device specs and feature rules,** generated from the C# sources (`tools/gen_protocol.py`). A feature can depend on the model and on the firmware's status revision.
- **Extended status decoder:** the full settings snapshot the earbuds send on connect and on every change, covering every model and revision.
- **Command encoders and decoders:** noise control, EQ, touch options, find/mute, fit test, self test, version and serial info.
- **Firmware (FOTA):** the transfer state machine (session, control, segmented data with CRC, reconnect after the update), plus a client for the firmware list API.
- **Rename:** the separate SMEP channel the earbuds use to change their Bluetooth name.

### `:app` — Android

- **`BudsService`:** a foreground service (`connectedDevice` type) that owns the RFCOMM socket. It reacts to Bluetooth link up/down broadcasts, so it connects when the earbuds do.
- **`BudsConnection`:** connects, runs a session and decides when to reattach.
- **`BudsRepository`:** a single `StateFlow<BudsState>` the UI observes. It updates settings optimistically, replies to every status update the way the official app does (otherwise the earbuds stop reporting changes made on them), re-applies your custom EQ, and keeps a short message log for troubleshooting.
- **UI:** Jetpack Compose + Material 3, a single activity with a `NavHost`, slide transitions and predictive back. Text and spacing scale slightly so text stays readable on large, high-density screens.
- **Build:** R8 minify and resource shrinking, English resources only. The result is about 1.4 MB.

### Build and CI

```bash
cd android
gradle :protocol:test :app:assembleRelease
```

The `Android native build` workflow runs the tests, builds the APK and publishes it as a draft release with the notes in `android/RELEASE_NOTES.md`. When the signing secrets are set (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`), the APK is signed with the release key and named BudsConnect. Otherwise it's signed with the debug key for testing.

## Credits

The protocol research comes from [GalaxyBudsClient](https://github.com/timschneeb/GalaxyBudsClient) by Tim Schneeberger and its contributors, and firmware downloads use its firmware server. The original desktop client is on the `master` branch. This project keeps the same licence (see [LICENSE](LICENSE)).
