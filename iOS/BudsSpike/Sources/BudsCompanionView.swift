import SwiftUI

struct BudsCompanionView: View {
    @EnvironmentObject var ble: BLEProbe
    @EnvironmentObject var route: RouteProbe
    @AppStorage("swapLR") private var swapLR = false
    @State private var showInspector = true

    private var activeBluetoothOutput: PortInfo? {
        route.outputs.first { $0.type.contains("Bluetooth") }
    }

    private var displayName: String {
        activeBluetoothOutput?.name ?? ble.latestBuds?.name ?? "Galaxy Buds"
    }

    private var audioBadge: (text: String, color: Color) {
        guard let port = activeBluetoothOutput else {
            return ble.latestBuds != nil ? ("BLE Beacon Only", .orange) : ("Not Connected", .secondary)
        }
        if port.type.contains("HFP") {
            return ("Connected · HFP", .blue)
        }
        return ("Connected · A2DP", .green)
    }

    var body: some View {
        NavigationStack {
            List {
                companionCardSection
                markerSection
                if let live = ble.latestBuds {
                    inspectorSection(live)
                }
                historySection
            }
            .navigationTitle("Buds")
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(ble.scanning ? "Stop" : "Scan") { ble.toggleScan() }
                }
            }
        }
    }

    // MARK: - Companion Card

    private var companionCardSection: some View {
        Section {
            VStack(spacing: 16) {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(displayName)
                            .font(.title3.weight(.semibold))
                        HStack(spacing: 8) {
                            statusPill(audioBadge.text, color: audioBadge.color)
                            if let beacon = ble.latestBuds?.beacon {
                                statusPill(
                                    beacon.isCaseClosed ? "Lid Closed" : "Lid Open",
                                    color: beacon.isCaseClosed ? .purple : .teal
                                )
                            }
                        }
                    }
                    Spacer()
                    RoutePicker()
                        .frame(width: 36, height: 36)
                }

                if let live = ble.latestBuds {
                    let b = live.beacon
                    let leftVal = swapLR ? b.budBBattery : b.budABattery
                    let leftRaw = swapLR ? b.budBRaw : b.budARaw
                    let leftIdx = swapLR ? "b33" : "b32"

                    let rightVal = swapLR ? b.budABattery : b.budBBattery
                    let rightRaw = swapLR ? b.budARaw : b.budBRaw
                    let rightIdx = swapLR ? "b32" : "b33"

                    HStack(spacing: 16) {
                        BatteryRingView(
                            title: "Left (\(leftIdx))",
                            systemImage: "earbud.left",
                            percent: leftVal,
                            rawByte: leftRaw
                        )
                        BatteryRingView(
                            title: "Right (\(rightIdx))",
                            systemImage: "earbud.right",
                            percent: rightVal,
                            rawByte: rightRaw
                        )
                        BatteryRingView(
                            title: "Case (b31)",
                            systemImage: "earbuds.case",
                            percent: b.caseBattery,
                            rawByte: b.caseRaw
                        )
                    }
                    .padding(.vertical, 4)

                    HStack {
                        Label("\(live.rssi) dBm", systemImage: "dot.radiowaves.left.and.right")
                        Spacer()
                        Text("Open #\(b.openCount)")
                        Spacer()
                        Text(live.seen, style: .time)
                    }
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(.secondary)
                } else {
                    VStack(spacing: 8) {
                        Image(systemName: "earbuds.case")
                            .font(.largeTitle)
                            .foregroundStyle(.secondary)
                        Text(ble.scanning
                             ? "Waiting for Samsung 0x0075 Buds beacon…\nOpen the Buds case nearby."
                             : "Tap Scan to listen for your Galaxy Buds.")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 16)
                }

                if let mac = activeBluetoothOutput?.uid {
                    HStack {
                        Text("Audio UID")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        Spacer()
                        Text(mac)
                            .font(.caption2.monospaced())
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .padding(.vertical, 6)
        }
    }

    // MARK: - Verification Markers

    private var markerSection: some View {
        Section {
            Toggle("Swap Left / Right (b32 ↔ b33)", isOn: $swapLR)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(["Left Out", "Right Out", "Both In Ears", "Case Open", "Case Closed", "Plugged In"], id: \.self) { label in
                        Button(label) { ble.markEvent(label) }
                            .buttonStyle(.bordered)
                            .controlSize(.small)
                    }
                }
                .padding(.vertical, 2)
            }
        } header: {
            Text("Verify L/R & Flags")
        } footer: {
            Text("Tap a marker as you test each state so the change history and Log tab stay aligned.")
        }
    }

    // MARK: - Protocol Inspector

    private func inspectorSection(_ live: BLEProbe.BudsLiveState) -> some View {
        let b = live.beacon
        return Section {
            DisclosureGroup("Live Beacon Inspector (\(b.rawBytes.count) bytes)", isExpanded: $showInspector) {
                VStack(alignment: .leading, spacing: 8) {
                    fieldRow("Byte 9 (lid)", value: b.rawBytes[9], note: b.isCaseClosed ? "bit7=1 closed" : "bit7=0 open")
                    fieldRow("Byte 10 (open#)", value: b.openCount, note: "counter \(b.openCount)")
                    fieldRow("Byte 14 (wear?)", value: b.byte14, note: "observed 05/06")
                    fieldRow("Byte 15 (link)", value: b.byte15, note: b.linkActive ? "bit7=1 active" : "bit7=0 idle")
                    if let f = b.flagsByte36 {
                        fieldRow("Byte 36 (flags)", value: f, note: "lid=\(b.flagsLidClosed == true ? 1 : 0) bit0=\(b.flagsBit0 == true ? 1 : 0)")
                    }
                }
                .padding(.vertical, 4)

                hexGrid(bytes: b.rawBytes, changed: live.changedIndices)
                    .padding(.vertical, 4)
            }
        }
    }

    // MARK: - History

    private var historySection: some View {
        Section("Recent Beacon Changes (\(ble.beaconHistory.count))") {
            if ble.beaconHistory.isEmpty {
                Text("No beacon changes captured yet.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            ForEach(ble.beaconHistory) { item in
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(item.time, format: .dateTime.hour().minute().second())
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(.secondary)
                    Text(item.text)
                        .font(.caption.monospaced())
                        .foregroundStyle(item.isMarker ? .blue : .primary)
                        .fontWeight(item.isMarker ? .semibold : .regular)
                }
            }
        }
    }

    // MARK: - Helpers

    private func statusPill(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.caption2.weight(.medium))
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(color.opacity(0.16), in: Capsule())
            .foregroundStyle(color)
    }

    private func fieldRow(_ label: String, value: UInt8, note: String) -> some View {
        HStack {
            Text(label)
                .font(.caption)
                .foregroundStyle(.secondary)
            Spacer()
            Text(String(format: "0x%02X  %@", value, Self.binary(value)))
                .font(.caption2.monospaced())
            Text(note)
                .font(.caption2)
                .foregroundStyle(.secondary)
                .frame(width: 92, alignment: .trailing)
        }
    }

    private func hexGrid(bytes: [UInt8], changed: Set<Int>) -> some View {
        let cols = Array(repeating: GridItem(.flexible(), spacing: 4), count: 8)
        return LazyVGrid(columns: cols, spacing: 4) {
            ForEach(Array(bytes.enumerated()), id: \.offset) { idx, byte in
                let isChanged = changed.contains(idx)
                VStack(spacing: 1) {
                    Text(String(format: "%02d", idx))
                        .font(.system(size: 8, design: .monospaced))
                        .foregroundStyle(.secondary)
                    Text(String(format: "%02X", byte))
                        .font(.system(size: 11, weight: isChanged ? .bold : .regular, design: .monospaced))
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 3)
                .background(
                    isChanged ? Color.orange.opacity(0.28) : Color.secondary.opacity(0.08),
                    in: RoundedRectangle(cornerRadius: 4)
                )
            }
        }
    }

    private static func binary(_ v: UInt8) -> String {
        let raw = String(v, radix: 2)
        return String(repeating: "0", count: max(0, 8 - raw.count)) + raw
    }
}

private struct BatteryRingView: View {
    let title: String
    let systemImage: String
    let percent: Int?
    let rawByte: UInt8?

    private var ringColor: Color {
        guard let percent else { return .secondary }
        if percent <= 20 { return .red }
        if percent <= 40 { return .orange }
        return .green
    }

    var body: some View {
        VStack(spacing: 6) {
            ZStack {
                Circle()
                    .stroke(Color.secondary.opacity(0.18), lineWidth: 6)
                if let percent {
                    Circle()
                        .trim(from: 0, to: CGFloat(percent) / 100.0)
                        .stroke(ringColor, style: StrokeStyle(lineWidth: 6, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                }
                VStack(spacing: 2) {
                    Image(systemName: systemImage)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(percent.map { "\($0)%" } ?? "--")
                        .font(.headline.monospacedDigit())
                }
            }
            .frame(width: 74, height: 74)

            Text(title)
                .font(.caption2.weight(.medium))
            if let rawByte {
                Text(String(format: "0x%02X (%d)", rawByte, rawByte))
                    .font(.system(size: 9, design: .monospaced))
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity)
    }
}
