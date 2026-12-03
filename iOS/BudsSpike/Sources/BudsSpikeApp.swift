import SwiftUI
import WidgetKit

@main
struct BudsSpikeApp: App {
    @StateObject private var route = RouteProbe()
    @StateObject private var ble = BLEProbe()
    @StateObject private var accessory = AccessoryProbe()
    @StateObject private var log = LogStore.shared
    @AppStorage("swapLR") private var swapLR = false
    @State private var lastSavedSnapshot: BudsSnapshot?

    var body: some Scene {
        WindowGroup {
            TabView {
                BudsCompanionView()
                    .tabItem { Label("Buds", systemImage: "earbuds") }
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
            .onChange(of: ble.latestBuds?.beacon) { _ in syncWidgetSnapshot() }
            .onChange(of: route.outputs.first?.uid) { _ in syncWidgetSnapshot() }
            .onChange(of: swapLR) { _ in syncWidgetSnapshot() }
        }
    }

    private func syncWidgetSnapshot() {
        guard let live = ble.latestBuds else { return }
        let b = live.beacon
        let btPort = route.outputs.first { $0.type.contains("Bluetooth") }
        let profile: String? = btPort.map { $0.type.contains("HFP") ? "HFP" : "A2DP" }

        let snap = BudsSnapshot(
            deviceName: btPort?.name ?? live.name,
            leftBattery: swapLR ? b.budBBattery : b.budABattery,
            rightBattery: swapLR ? b.budABattery : b.budBBattery,
            caseBattery: b.caseBattery,
            isCaseClosed: b.isCaseClosed,
            audioProfile: profile,
            updatedAt: live.seen
        )

        let meaningfulChange: Bool
        if let prev = lastSavedSnapshot {
            meaningfulChange =
                prev.deviceName != snap.deviceName ||
                prev.leftBattery != snap.leftBattery ||
                prev.rightBattery != snap.rightBattery ||
                prev.caseBattery != snap.caseBattery ||
                prev.isCaseClosed != snap.isCaseClosed ||
                prev.audioProfile != snap.audioProfile ||
                snap.updatedAt.timeIntervalSince(prev.updatedAt) >= 60
        } else {
            meaningfulChange = true
        }

        guard meaningfulChange else { return }
        lastSavedSnapshot = snap
        SharedBudsStore.save(snap)
        WidgetCenter.shared.reloadAllTimelines()
    }
}
