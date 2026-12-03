import CoreBluetooth
import Foundation

/// Probe 2: does anything about the Buds show up over BLE (advertisements or GATT)?
final class BLEProbe: NSObject, ObservableObject, CBCentralManagerDelegate, CBPeripheralDelegate {
    struct Found: Identifiable {
        let id: UUID
        var name: String
        var rssi: Int
        var adv: String
        var company: UInt16?
        var seen: Date
        var isSamsung: Bool { company == 0x0075 }
        var isInteresting: Bool {
            isSamsung || name.lowercased().contains("buds") || name.lowercased().contains("galaxy")
        }
    }

    @Published var state = "unknown"
    @Published var scanning = false
    @Published var found: [UUID: Found] = [:]
    @Published var allowDuplicates = true

    private var central: CBCentralManager!
    private var peripherals: [UUID: CBPeripheral] = [:]

    override init() {
        super.init()
        central = CBCentralManager(delegate: self, queue: .main)
    }

    // MARK: Actions

    func toggleScan() {
        if scanning {
            central.stopScan()
            scanning = false
            LogStore.shared.add("ble", "scan stopped")
        } else {
            guard central.state == .poweredOn else {
                LogStore.shared.add("ble", "cannot scan, state: \(state)")
                return
            }
            central.scanForPeripherals(
                withServices: nil,
                options: [CBCentralManagerScanOptionAllowDuplicatesKey: allowDuplicates])
            scanning = true
            LogStore.shared.add("ble", "scan started (duplicates: \(allowDuplicates))")
        }
    }

    /// Peripherals the system already holds a connection to, for common GATT services.
    /// Classic-only Bluetooth devices will NOT appear here.
    func checkSystemConnected() {
        let uuids = ["1800", "180A", "180F", "1812", "184E", "1858", "1844", "1843"].map(CBUUID.init(string:))
        let list = central.retrieveConnectedPeripherals(withServices: uuids)
        LogStore.shared.add("ble", "system-connected peripherals: \(list.count)")
        for p in list {
            peripherals[p.identifier] = p
            LogStore.shared.add("ble", "  connected: \(p.name ?? "(unnamed)") \(p.identifier)")
            if found[p.identifier] == nil {
                found[p.identifier] = Found(id: p.identifier, name: p.name ?? "(unnamed)", rssi: 0,
                                            adv: "system-connected", company: nil, seen: Date())
            }
        }
    }

    func connect(_ id: UUID) {
        guard let p = peripherals[id] else { return }
        LogStore.shared.add("ble", "connecting to \(p.name ?? "(unnamed)")")
        central.connect(p)
    }

    // MARK: CBCentralManagerDelegate

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        state = Self.name(central.state)
        LogStore.shared.add("ble", "central state: \(state)")
    }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                        advertisementData: [String: Any], rssi RSSI: NSNumber) {
        peripherals[peripheral.identifier] = peripheral

        let local = advertisementData[CBAdvertisementDataLocalNameKey] as? String
        let name = peripheral.name ?? local ?? "(unnamed)"
        var parts: [String] = []
        var company: UInt16?

        if let m = advertisementData[CBAdvertisementDataManufacturerDataKey] as? Data, m.count >= 2 {
            let c = UInt16(m[m.startIndex]) | (UInt16(m[m.startIndex + 1]) << 8)
            company = c
            parts.append("mfr \(String(format: "%04X", c)): \(m.dropFirst(2).hex)")
        }
        if let uuids = advertisementData[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID], !uuids.isEmpty {
            parts.append("svc " + uuids.map(\.uuidString).joined(separator: ","))
        }
        if let sd = advertisementData[CBAdvertisementDataServiceDataKey] as? [CBUUID: Data] {
            for (k, v) in sd { parts.append("svcdata \(k.uuidString): \(v.hex)") }
        }
        if let tx = advertisementData[CBAdvertisementDataTxPowerLevelKey] as? NSNumber {
            parts.append("tx \(tx)")
        }
        if let c = advertisementData[CBAdvertisementDataIsConnectable] as? NSNumber {
            parts.append("connectable \(c)")
        }

        let adv = parts.joined(separator: " | ")
        let entry = Found(id: peripheral.identifier, name: name, rssi: RSSI.intValue, adv: adv,
                          company: company, seen: Date())
        let old = found[peripheral.identifier]
        found[peripheral.identifier] = entry

        if old == nil {
            if entry.isInteresting || !allowDuplicates {
                LogStore.shared.add("ble", "new: \(name) \(peripheral.identifier) rssi \(entry.rssi) :: \(adv)")
            }
        } else if let old, old.adv != adv, entry.isInteresting {
            LogStore.shared.add("ble", "adv changed: \(name) :: \(adv)")
        }
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        LogStore.shared.add("ble", "connected: \(peripheral.name ?? "(unnamed)")")
        peripheral.delegate = self
        peripheral.discoverServices(nil)
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        LogStore.shared.add("ble", "connect failed: \(error?.localizedDescription ?? "unknown")")
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        LogStore.shared.add("ble", "disconnected: \(peripheral.name ?? "(unnamed)") \(error?.localizedDescription ?? "")")
    }

    // MARK: CBPeripheralDelegate

    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        for s in peripheral.services ?? [] {
            LogStore.shared.add("gatt", "service \(s.uuid.uuidString)")
            peripheral.discoverCharacteristics(nil, for: s)
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        for c in service.characteristics ?? [] {
            LogStore.shared.add("gatt", "  \(service.uuid.uuidString) / \(c.uuid.uuidString) props: \(Self.props(c.properties))")
            if c.properties.contains(.read) { peripheral.readValue(for: c) }
            if service.uuid == CBUUID(string: "180F"), c.properties.contains(.notify) {
                peripheral.setNotifyValue(true, for: c)
            }
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        if let error {
            LogStore.shared.add("gatt", "  read \(characteristic.uuid.uuidString) error: \(error.localizedDescription)")
            return
        }
        let data = characteristic.value ?? Data()
        let text = String(data: data, encoding: .utf8)?.filter { !$0.isNewline } ?? ""
        LogStore.shared.add("gatt", "  value \(characteristic.uuid.uuidString) = \(data.hex) \"\(text)\"")
    }

    // MARK: Helpers

    private static func name(_ s: CBManagerState) -> String {
        switch s {
        case .unknown: return "unknown"
        case .resetting: return "resetting"
        case .unsupported: return "unsupported"
        case .unauthorized: return "unauthorized"
        case .poweredOff: return "poweredOff"
        case .poweredOn: return "poweredOn"
        @unknown default: return "other"
        }
    }

    private static func props(_ p: CBCharacteristicProperties) -> String {
        var out: [String] = []
        if p.contains(.read) { out.append("read") }
        if p.contains(.write) { out.append("write") }
        if p.contains(.writeWithoutResponse) { out.append("writeNoResp") }
        if p.contains(.notify) { out.append("notify") }
        if p.contains(.indicate) { out.append("indicate") }
        return out.joined(separator: ",")
    }
}
