import CoreBluetooth
import Foundation

/// Listens for the Samsung Buds BLE beacon (company ID 0x0075) while the app is open.
final class BudsScanner: NSObject, ObservableObject, CBCentralManagerDelegate {
    struct Reading: Equatable {
        var beacon: BudsBeacon
        var signal: Int
        var seen: Date
    }

    @Published private(set) var reading: Reading?
    @Published private(set) var isAuthorized = true
    @Published private(set) var isPoweredOn = true

    private var central: CBCentralManager!
    private var wantsScan = false

    override init() {
        super.init()
        central = CBCentralManager(delegate: self, queue: .main)
    }

    func start() {
        wantsScan = true
        guard central.state == .poweredOn, !central.isScanning else { return }
        central.scanForPeripherals(withServices: nil,
                                   options: [CBCentralManagerScanOptionAllowDuplicatesKey: true])
    }

    func stop() {
        wantsScan = false
        if central.isScanning { central.stopScan() }
    }

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        isAuthorized = CBCentralManager.authorization != .denied && CBCentralManager.authorization != .restricted
        isPoweredOn = central.state == .poweredOn
        if central.state == .poweredOn, wantsScan { start() }
    }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                        advertisementData: [String: Any], rssi RSSI: NSNumber) {
        guard let m = advertisementData[CBAdvertisementDataManufacturerDataKey] as? Data, m.count > 2,
              UInt16(m[m.startIndex]) | (UInt16(m[m.startIndex + 1]) << 8) == 0x0075,
              let beacon = BudsBeacon.parse(manufacturerPayload: Data(m.dropFirst(2))),
              beacon.hasExtendedTail else { return }
        let next = Reading(beacon: beacon, signal: RSSI.intValue, seen: Date())
        if next.beacon != reading?.beacon || next.seen.timeIntervalSince(reading?.seen ?? .distantPast) > 5 {
            reading = next
        }
    }
}
