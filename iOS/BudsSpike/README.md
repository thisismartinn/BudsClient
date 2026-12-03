# BudsSpike

A throwaway iOS app that answers one question: **what can an iOS app actually see or do with Galaxy Buds?**
The existing client talks classic Bluetooth RFCOMM, which iOS does not expose, so this spike probes the
remaining routes on a real device. The code was written without a Swift toolchain and has not been compiled yet.
Expect to fix a few compile errors on first build.

## Run it

Needs a Mac with Xcode 15+ and a real iPhone (the simulator has no Bluetooth).

```bash
brew install xcodegen
cd iOS/BudsSpike
xcodegen generate
open BudsSpike.xcodeproj
```

In Xcode, set your signing team on the `BudsSpike` target and run on the iPhone.

## Test plan

Pair the Buds with the iPhone in Settings first, then run each step and export the **Log** tab (share button).

1. **Route tab.** Play audio with the Buds in your ears.
   - Record the output port name and type (`BluetoothA2DPOutput`?).
   - Switch to *Play & record (HFP)* and check whether an input port appears.
   - Put the Buds in the case and take them out, and watch for `newDeviceAvailable` / `oldDeviceUnavailable`.
2. **BLE tab.** Tap *Scan* and test each state: case closed, case open, Buds in ears, Buds connected and idle.
   - Turn on *Samsung only* and look for manufacturer data under company `0075`.
   - While the Buds are connected and playing, tap *Check system-connected peripherals*.
   - Move a Bud in and out of the case and watch for `adv changed` lines (battery or case state in the advertisement?).
   - If a Samsung device is connectable, tap *Connect and dump GATT* and note the services and characteristics.
3. **Accessory tab.** Confirm no accessories appear, then try the picker and note what it lists.
4. **Log tab.** Share the log from there so results can be pasted back for analysis.

## How to read the results

| Observation | What it means |
| --- | --- |
| Only the route name and type appear | Companion app only: status, routing, guides. |
| Samsung advertisements change with case or bud state | Battery or case state may be decodable. Capture more samples to reverse engineer it. |
| Connectable GATT service with battery or settings characteristics | A real control path may exist for that model. |
| Picker lists the Buds and gives an RFCOMM-like channel | Unexpected. Investigate further. |
| Nothing Samsung-specific anywhere | iOS cannot control Buds. A macOS SwiftUI client is the realistic full-featured option. |
