import Combine
import SwiftUI
import WidgetKit

/// Combines the BLE reading and audio route into one snapshot, and shares it with the widget.
@MainActor
final class BudsStatus: ObservableObject {
    @Published var swapLR = UserDefaults.standard.bool(forKey: "swapLR") {
        didSet { UserDefaults.standard.set(swapLR, forKey: "swapLR"); rebuild() }
    }
    private var lastDeviceName: String {
        get { UserDefaults.standard.string(forKey: "lastDeviceName") ?? "Galaxy Buds2 Pro" }
        set { UserDefaults.standard.set(newValue, forKey: "lastDeviceName") }
    }

    let scanner = BudsScanner()
    let route = AudioRoute()

    @Published private(set) var snapshot: BudsSnapshot?
    private var cancellables = Set<AnyCancellable>()

    init() {
        snapshot = SharedBudsStore.load()
        scanner.$reading.sink { [weak self] _ in self?.rebuild() }.store(in: &cancellables)
        route.$outputName.sink { [weak self] _ in self?.rebuild() }.store(in: &cancellables)
    }

    var deviceName: String {
        if route.isBluetooth, let n = route.outputName, n.lowercased().contains("buds") { return n }
        return snapshot?.deviceName ?? lastDeviceName
    }

    private func rebuild() {
        guard let r = scanner.reading else { return }
        let b = r.beacon
        let snap = BudsSnapshot(
            deviceName: deviceName,
            leftBattery: swapLR ? b.budBBattery : b.budABattery,
            rightBattery: swapLR ? b.budABattery : b.budBBattery,
            caseBattery: b.caseBattery,
            isCaseClosed: b.isCaseClosed,
            openCount: Int(b.openCount),
            signal: r.signal,
            colorId: snapshot?.colorId,
            updatedAt: r.seen)
        lastDeviceName = snap.deviceName
        let old = snapshot
        snapshot = snap
        let changed = old.map {
            $0.leftBattery != snap.leftBattery || $0.rightBattery != snap.rightBattery ||
            $0.caseBattery != snap.caseBattery || $0.isCaseClosed != snap.isCaseClosed ||
            $0.deviceName != snap.deviceName || snap.updatedAt.timeIntervalSince($0.updatedAt) >= 60
        } ?? true
        if changed {
            SharedBudsStore.save(snap)
            WidgetCenter.shared.reloadAllTimelines()
        }
    }
}
