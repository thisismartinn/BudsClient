import SwiftUI

// MARK: - Route

struct RouteView: View {
    @EnvironmentObject var probe: RouteProbe

    var body: some View {
        NavigationStack {
            List {
                Section("Session mode") {
                    Picker("Mode", selection: $probe.mode) {
                        ForEach(RouteProbe.Mode.allCases) { Text($0.rawValue).tag($0) }
                    }
                    .pickerStyle(.segmented)
                }
                portSection("Current outputs", probe.outputs)
                portSection("Current inputs", probe.inputs)
                portSection("Available inputs", probe.available)
                Section("Switch output") {
                    HStack {
                        Text("System route picker")
                        Spacer()
                        RoutePicker().frame(width: 44, height: 44)
                    }
                }
            }
            .navigationTitle("Audio route")
            .toolbar { Button("Refresh") { probe.refresh() } }
        }
    }

    private func portSection(_ title: String, _ ports: [PortInfo]) -> some View {
        Section(title) {
            if ports.isEmpty {
                Text("None").foregroundStyle(.secondary)
            }
            ForEach(ports) { p in
                VStack(alignment: .leading, spacing: 2) {
                    Text(p.name).font(.headline)
                    Text("\(p.type) · \(p.channels) ch").font(.caption).foregroundStyle(.secondary)
                    Text(p.uid).font(.caption2.monospaced()).foregroundStyle(.secondary)
                }
            }
        }
    }
}

// MARK: - BLE

struct BLEView: View {
    @EnvironmentObject var probe: BLEProbe
    @State private var samsungOnly = false
    @State private var filter = ""

    private var rows: [BLEProbe.Found] {
        probe.found.values
            .filter { !samsungOnly || $0.isSamsung }
            .filter { filter.isEmpty || $0.name.localizedCaseInsensitiveContains(filter) }
            .sorted { ($0.isInteresting ? 0 : 1, -$0.rssi) < ($1.isInteresting ? 0 : 1, -$1.rssi) }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    LabeledContent("Bluetooth", value: probe.state)
                    Toggle("Allow duplicate advertisements", isOn: $probe.allowDuplicates)
                        .disabled(probe.scanning)
                    Toggle("Samsung only (0x0075)", isOn: $samsungOnly)
                    TextField("Filter by name", text: $filter)
                        .textInputAutocapitalization(.never)
                    Button("Check system-connected peripherals") { probe.checkSystemConnected() }
                }
                Section("Devices (\(rows.count))") {
                    ForEach(rows) { d in
                        VStack(alignment: .leading, spacing: 2) {
                            HStack {
                                Text(d.name).font(.headline)
                                if d.isSamsung { Text("Samsung").font(.caption2).padding(.horizontal, 6)
                                    .background(.blue.opacity(0.2), in: Capsule()) }
                                Spacer()
                                Text("\(d.rssi) dBm").font(.caption).foregroundStyle(.secondary)
                            }
                            Text(d.adv).font(.caption2.monospaced()).foregroundStyle(.secondary)
                            Button("Connect and dump GATT") { probe.connect(d.id) }
                                .font(.caption)
                                .buttonStyle(.borderless)
                        }
                    }
                }
            }
            .navigationTitle("BLE scan")
            .toolbar {
                Button(probe.scanning ? "Stop" : "Scan") { probe.toggleScan() }
            }
        }
    }
}

// MARK: - ExternalAccessory

struct AccessoryView: View {
    @EnvironmentObject var probe: AccessoryProbe

    var body: some View {
        NavigationStack {
            List {
                Section("Connected MFi accessories") {
                    if probe.accessories.isEmpty {
                        Text("None (expected for Galaxy Buds)").foregroundStyle(.secondary)
                    }
                    ForEach(probe.accessories, id: \.self) { Text($0).font(.caption) }
                }
                Section {
                    Button("Refresh") { probe.refresh() }
                    Button("Show Bluetooth accessory picker") { probe.showPicker() }
                } footer: {
                    Text("The picker probe checks whether iOS lists nearby classic Bluetooth devices to an app.")
                }
            }
            .navigationTitle("ExternalAccessory")
        }
    }
}

// MARK: - Log

struct LogView: View {
    @EnvironmentObject var log: LogStore

    var body: some View {
        NavigationStack {
            ScrollView {
                Text(log.lines.isEmpty ? "No events yet." : log.text)
                    .font(.caption2.monospaced())
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding()
            }
            .navigationTitle("Log")
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) { Button("Clear") { log.clear() } }
                ToolbarItem(placement: .navigationBarTrailing) { ShareLink(item: log.text) }
            }
        }
    }
}
