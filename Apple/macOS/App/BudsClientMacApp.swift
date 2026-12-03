import SwiftUI

@main
struct BudsClientMacApp: App {
    @StateObject private var connection = BudsConnection()

    var body: some Scene {
        WindowGroup {
            MacOverviewView(connection: connection)
                .frame(minWidth: 520, minHeight: 460)
                .onAppear { connection.connect() }
        }
        .windowResizability(.contentMinSize)

        MenuBarExtra {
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
