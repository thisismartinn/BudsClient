import SwiftUI

@main
struct BudsClientMacApp: App {
    // Placeholder data until the Mac client talks to the Buds over RFCOMM.
    @State private var snapshot = BudsSnapshot.placeholder

    var body: some Scene {
        WindowGroup {
            MacOverviewView(snapshot: snapshot)
                .frame(minWidth: 520, minHeight: 460)
        }
        .windowResizability(.contentMinSize)

        MenuBarExtra {
            Text(snapshot.deviceName).font(.headline)
            Text("Left \(BudsText.percent(snapshot.leftBattery))")
            Text("Right \(BudsText.percent(snapshot.rightBattery))")
            Text("Case \(BudsText.percent(snapshot.caseBattery))")
            Divider()
            Button("Quit Buds Client") { NSApplication.shared.terminate(nil) }
                .keyboardShortcut("q")
        } label: {
            Label("Buds", systemImage: "earbuds")
        }
    }
}
