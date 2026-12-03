import SwiftUI

/// Shown instead of a page's content while the Buds aren't connected.
struct NotConnectedView: View {
    @ObservedObject var connection: BudsConnection
    var body: some View {
        VStack(spacing: 10) {
            Image(systemName: "earbuds").font(.system(size: 36)).foregroundStyle(.secondary)
            Text("Not connected").font(.title3.bold())
            ConnectionSubtitle(connection: connection).foregroundStyle(.secondary)
            Button("Connect") { connection.connect() }
                .disabled(connection.state == .connecting || connection.state == .searching)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.budsBackground)
    }
}

struct SoundPage: View {
    @ObservedObject var connection: BudsConnection

    var body: some View {
        Group {
            if connection.state == .connected {
                Form {
                    Section("Noise control") {
                        Picker("Mode", selection: Binding(
                            get: { connection.status.noiseControl },
                            set: { if let m = $0 { connection.setNoiseControl(m) } })) {
                            ForEach(NoiseControlMode.allCases) { Text($0.title).tag(Optional($0)) }
                        }
                        .pickerStyle(.radioGroup)
                    }
                    if connection.status.isEqualizerKnown {
                        Section("Equalizer") {
                            Picker("Preset", selection: Binding(
                                get: { connection.status.equalizer },
                                set: { connection.setEqualizer($0) })) {
                                Text("Off").tag(EqualizerPreset?.none)
                                ForEach(EqualizerPreset.allCases) { Text($0.title).tag(Optional($0)) }
                            }
                            .pickerStyle(.radioGroup)
                        }
                    }
                }
                .formStyle(.grouped)
            } else {
                NotConnectedView(connection: connection)
            }
        }
        .navigationTitle("Sound")
    }
}

struct FindPage: View {
    @ObservedObject var connection: BudsConnection
    @State private var confirming = false

    var body: some View {
        Group {
            if connection.state == .connected {
                VStack(spacing: 14) {
                    Image(systemName: "dot.radiowaves.left.and.right").font(.system(size: 36)).foregroundStyle(.secondary)
                    Text(connection.isFinding ? "Your Buds are ringing" : "Find my Buds").font(.title3.bold())
                    Text("Rings your Buds so you can find them. Take them out of your ears first, it's loud.")
                        .multilineTextAlignment(.center).foregroundStyle(.secondary).frame(maxWidth: 340)
                    if connection.isFinding {
                        Button("Stop ringing") { connection.setFinding(false) }
                            .keyboardShortcut(.defaultAction)
                    } else {
                        Button("Start ringing…") { confirming = true }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color.budsBackground)
                .confirmationDialog("Ring your Buds?", isPresented: $confirming) {
                    Button("Ring Buds") { connection.setFinding(true) }
                } message: {
                    Text("Make sure they're not in your ears.")
                }
            } else {
                NotConnectedView(connection: connection)
            }
        }
        .navigationTitle("Find my Buds")
        .onDisappear { if connection.isFinding { connection.setFinding(false) } }
    }
}

struct DevicePage: View {
    @ObservedObject var connection: BudsConnection

    var body: some View {
        Form {
            Section {
                LabeledContent("Name", value: connection.deviceName)
                LabeledContent("Connection") { ConnectionSubtitle(connection: connection) }
                if connection.state == .connected {
                    LabeledContent("Left", value: label(connection.status.leftBattery, connection.status.isLeftCharging))
                    LabeledContent("Right", value: label(connection.status.rightBattery, connection.status.isRightCharging))
                    LabeledContent("Case", value: label(connection.status.caseBattery, connection.status.isCaseCharging))
                }
            }
            Section {
                if connection.state == .connected {
                    Button("Disconnect") { connection.disconnect() }
                } else {
                    Button("Connect") { connection.connect() }
                        .disabled(connection.state == .connecting || connection.state == .searching)
                }
            }
        }
        .formStyle(.grouped)
        .navigationTitle("Device")
    }

    private func label(_ percent: Int?, _ charging: Bool) -> String {
        BudsText.percent(percent) + (charging ? " · Charging" : "")
    }
}
