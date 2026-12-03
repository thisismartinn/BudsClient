import SwiftUI

@main
struct BudsSpikeApp: App {
    @StateObject private var route = RouteProbe()
    @StateObject private var ble = BLEProbe()
    @StateObject private var accessory = AccessoryProbe()
    @StateObject private var log = LogStore.shared

    var body: some Scene {
        WindowGroup {
            TabView {
                RouteView()
                    .tabItem { Label("Route", systemImage: "speaker.wave.2") }
                BLEView()
                    .tabItem { Label("BLE", systemImage: "dot.radiowaves.left.and.right") }
                AccessoryView()
                    .tabItem { Label("Accessory", systemImage: "cable.connector") }
                LogView()
                    .tabItem { Label("Log", systemImage: "doc.text") }
            }
            .environmentObject(route)
            .environmentObject(ble)
            .environmentObject(accessory)
            .environmentObject(log)
        }
    }
}
