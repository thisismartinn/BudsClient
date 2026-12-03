# Native Android client (Kotlin / Jetpack Compose)

Rewrite of the Avalonia-based `GalaxyBudsClient.Android` as a fully native app. The C# sources stay the reference.

| Module | Status | Contents |
|---|---|---|
| `:protocol` | started | Pure Kotlin/JVM, unit-testable without the Android SDK: CRC16, SPP framing + stream parser, `MsgId`/`Model`/`Feature` enums and device specs (generated from the C# sources by `tools/gen_protocol.py`) |
| `:app` | todo | Compose + Material 3 UI, RFCOMM `BluetoothSocket` transport, foreground service |

Next: message encoders/decoders (status, extended status, noise control, EQ, touch actions), `:app` scaffold, device picker + dashboard.

```bash
cd android && gradle :protocol:test   # regenerate tables first with: python3 tools/gen_protocol.py
```
