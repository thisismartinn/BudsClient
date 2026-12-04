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
                    if let level = connection.status.ambientVolume, let high = connection.status.noiseReductionHigh {
                        Section("Levels") {
                            Picker("Ambient sound", selection: Binding(
                                get: { level }, set: { connection.setAmbientVolume($0) })) {
                                ForEach(0...connection.maximumAmbientVolume, id: \.self) { Text("Level \($0 + 1)").tag($0) }
                            }
                            Picker("Noise cancelling", selection: Binding(
                                get: { high }, set: { connection.setNoiseReductionHigh($0) })) {
                                Text("Low").tag(false)
                                Text("High").tag(true)
                            }
                        }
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
                        HStack(spacing: 20) {
                            Toggle("Mute left", isOn: Binding(
                                get: { connection.status.leftMuted },
                                set: { connection.setMute(left: $0, right: connection.status.rightMuted) }))
                            Toggle("Mute right", isOn: Binding(
                                get: { connection.status.rightMuted },
                                set: { connection.setMute(left: connection.status.leftMuted, right: $0) }))
                        }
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

struct TouchPage: View {
    @ObservedObject var connection: BudsConnection

    private func gesture(_ title: String, _ keyPath: WritableKeyPath<TouchGestures, Bool>) -> some View {
        Toggle(title, isOn: Binding(
            get: { connection.status.touch?[keyPath: keyPath] ?? false },
            set: { value in connection.updateTouch { $0[keyPath: keyPath] = value } }))
    }

    var body: some View {
        Group {
            if connection.state != .connected {
                NotConnectedView(connection: connection)
            } else if !connection.supportsTouchControls {
                VStack(spacing: 8) {
                    Text("Touch controls aren't available for these Buds yet").font(.title3.bold())
                    Text("Only the Buds2 family is supported so far.").foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color.budsBackground)
            } else {
                let locked = connection.status.touch?.locked ?? false
                Form {
                    Section {
                        Toggle("Lock touchpad", isOn: Binding(
                            get: { locked },
                            set: { value in connection.updateTouch { $0.locked = value } }))
                    } footer: {
                        Text("Turns off every touch gesture.")
                    }
                    Section("Gestures") {
                        gesture("Single tap", \.single)
                        gesture("Double tap", \.double)
                        gesture("Triple tap", \.triple)
                        gesture("Touch and hold", \.hold)
                    }
                    .disabled(locked)
                    if connection.status.revision >= 1 {
                        Section("During calls") {
                            gesture("Double tap", \.doubleCall)
                            gesture("Touch and hold", \.holdCall)
                        }
                        .disabled(locked)
                    }
                    Section("Touch and hold changes") {
                        cyclePicker("Left earbud", connection.status.cycleLeft) { connection.setCycle(left: $0, right: nil) }
                        cyclePicker("Right earbud", connection.status.cycleRight) { connection.setCycle(left: nil, right: $0) }
                    }
                    .disabled(locked)
                }
                .formStyle(.grouped)
            }
        }
        .navigationTitle("Touch controls")
    }

    private func cyclePicker(_ title: String, _ value: CycleMode?, _ set: @escaping (CycleMode) -> Void) -> some View {
        Picker(title, selection: Binding(get: { value }, set: { if let m = $0 { set(m) } })) {
            ForEach(CycleMode.allCases) { Text($0.title).tag(Optional($0)) }
        }
    }
}
