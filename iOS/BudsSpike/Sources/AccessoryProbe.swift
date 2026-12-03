import ExternalAccessory
import Foundation

/// Probe 3: ExternalAccessory only exposes MFi accessories. Expected: Buds do not show up.
/// The Bluetooth accessory picker is probed in case it lists nearby classic devices.
final class AccessoryProbe: NSObject, ObservableObject {
    @Published var accessories: [String] = []

    override init() {
        super.init()
        let manager = EAAccessoryManager.shared()
        manager.registerForLocalNotifications()
        NotificationCenter.default.addObserver(
            self, selector: #selector(changed(_:)), name: .EAAccessoryDidConnect, object: nil)
        NotificationCenter.default.addObserver(
            self, selector: #selector(changed(_:)), name: .EAAccessoryDidDisconnect, object: nil)
        refresh()
    }

    @objc private func changed(_ note: Notification) {
        LogStore.shared.add("ea", "accessory notification: \(note.name.rawValue)")
        refresh()
    }

    func refresh() {
        accessories = EAAccessoryManager.shared().connectedAccessories.map {
            "\($0.name) | \($0.manufacturer) | \($0.modelNumber) | protocols: \($0.protocolStrings.joined(separator: ","))"
        }
        LogStore.shared.add("ea", "connected accessories: \(accessories.count)")
        for a in accessories { LogStore.shared.add("ea", "  \(a)") }
    }

    func showPicker() {
        EAAccessoryManager.shared().showBluetoothAccessoryPicker(withNameFilter: nil) { error in
            LogStore.shared.add("ea", "picker result: \(error?.localizedDescription ?? "ok")")
        }
    }
}
