import SwiftUI

@main
struct BudsClientMacApp: App {
    @StateObject private var connection = BudsConnection()
    @AppStorage("autoConnect") private var autoConnect = true
    @AppStorage("showMenuBarItem") private var showMenuBarItem = true

    var body: some Scene {
        WindowGroup {
            MacRootView(connection: connection)
                .frame(minWidth: 760, minHeight: 500)
                .onAppear { if autoConnect { connection.connect() } }
        }
        .windowResizability(.contentMinSize)

        Settings { SettingsView() }

        MenuBarExtra(isInserted: $showMenuBarItem) {
            if connection.state == .connected {
                Text(connection.deviceName).font(.headline)
                Text("Left \(BudsText.percent(connection.status.leftBattery))")
                Text("Right \(BudsText.percent(connection.status.rightBattery))")
                Text("Case \(BudsText.percent(connection.status.caseBattery))")
                Divider()
                ForEach(NoiseControlMode.allCases) { mode in
                    Toggle(mode.title, isOn: Binding(
                        get: { connection.status.noiseControl == mode },
                        set: { _ in connection.setNoiseControl(mode) }))
                }
            } else {
                Text("Not connected")
                Button("Connect") { connection.connect() }
            }
            Divider()
            Button("Quit Buds Client") { NSApplication.shared.terminate(nil) }
                .keyboardShortcut("q")
        } label: {
            Label("Buds", systemImage: "earbuds")
        }
    }
}
