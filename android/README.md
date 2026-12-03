# Native Android client (Kotlin / Jetpack Compose)

A native rewrite of GalaxyBudsClient for Android. The C# client (on the `master` branch) is the protocol reference.

| Module | Contents |
|---|---|
| `:protocol` | Pure Kotlin/JVM, unit-tested without the Android SDK: SPP framing and stream parser, CRC16, message ids, device specs and feature rules, full extended-status decoder, command encoders, decoders, touch maps, firmware (FOTA) transfer, SMEP rename channel |
| `:app` | Compose + Material 3 UI, RFCOMM transport, foreground service, feature screens |

Other folders: `design/` (layout mockup, icon preview), `docs/` (protocol notes), `tools/` (generators).

```bash
cd android
gradle :protocol:test :app:assembleRelease
```

CI (`.github/workflows/android-native.yml`) runs the tests and publishes the APK as a draft release.

`tools/gen_protocol.py` regenerates `MsgIds.kt`, `Models.kt`, `Features.kt`, `DeviceSpecs.kt` and `DeviceIds.kt` from the C# sources, so it needs a `master` checkout of `GalaxyBudsClient/` next to `android/`. `tools/gen_icon.py` regenerates the launcher icon.
