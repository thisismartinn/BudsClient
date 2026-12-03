import Combine
import Foundation
import IOBluetooth
import WidgetKit

/// Talks to paired Galaxy Buds over classic Bluetooth RFCOMM, which iOS does not allow.
final class BudsConnection: NSObject, ObservableObject, IOBluetoothRFCOMMChannelDelegate {
    enum State: Equatable {
        case idle, searching, connecting, connected
        case failed(String)
    }

    @Published private(set) var state: State = .idle
    @Published private(set) var deviceName = "Galaxy Buds"
    @Published private(set) var status = BudsDeviceStatus()
    @Published private(set) var updatedAt: Date?
    @Published private(set) var isFinding = false

    /// Service UUID used by Buds Live and newer.
    private static let serviceUUID: [UInt8] = [
        0x2e, 0x73, 0xa4, 0xad, 0x33, 0x2d, 0x41, 0xfc, 0x90, 0xe2, 0x16, 0xbe, 0xf0, 0x65, 0x23, 0xf2,
    ]

    private var device: IOBluetoothDevice?
    private var channel: IOBluetoothRFCOMMChannel?
    private var parser = SppStreamParser()
    private var sentManagerInfo = false

    var snapshot: BudsSnapshot {
        BudsSnapshot(deviceName: deviceName, leftBattery: status.leftBattery, rightBattery: status.rightBattery,
                     caseBattery: status.caseBattery, isCaseClosed: status.isCaseClosed, openCount: nil,
                     signal: nil, updatedAt: updatedAt ?? Date())
    }

    // MARK: Connecting

    func connect() {
        guard state != .connecting, state != .connected else { return }
        state = .searching
        let paired = (IOBluetoothDevice.pairedDevices() as? [IOBluetoothDevice]) ?? []
        guard let buds = paired.first(where: { ($0.name ?? "").lowercased().contains("buds") && $0.isConnected() })
                ?? paired.first(where: { ($0.name ?? "").lowercased().contains("buds") }) else {
            state = .failed("No paired Galaxy Buds found. Pair them in System Settings first.")
            return
        }
        device = buds
        deviceName = Self.cleanName(buds.name ?? "Galaxy Buds")
        state = .connecting
        buds.performSDPQuery(self)
    }

    func disconnect() {
        if isFinding { setFinding(false) }
        channel?.close()
        channel = nil
        state = .idle
    }

    @objc func sdpQueryComplete(_ device: IOBluetoothDevice!, status: IOReturn) {
        DispatchQueue.main.async { self.openChannel(on: device) }
    }

    private func openChannel(on device: IOBluetoothDevice) {
        let uuid = Self.serviceUUID.withUnsafeBytes { IOBluetoothSDPUUID(bytes: $0.baseAddress, length: 16) }
        guard let record = device.getServiceRecord(for: uuid) else {
            state = .failed("These Buds don't offer the control service. Is another app connected to them?")
            return
        }
        var channelID: BluetoothRFCOMMChannelID = 0
        guard record.getRFCOMMChannelID(&channelID) == kIOReturnSuccess else {
            state = .failed("Couldn't find the control channel.")
            return
        }
        var opened: IOBluetoothRFCOMMChannel?
        if device.openRFCOMMChannelAsync(&opened, withChannelID: channelID, delegate: self) == kIOReturnSuccess {
            channel = opened
        } else {
            state = .failed("Couldn't open the control channel.")
        }
    }

    // MARK: Sending

    func setNoiseControl(_ mode: NoiseControlMode) {
        let previous = status.noiseControl
        status.noiseControl = mode   // optimistic, the Buds confirm with a 119 update
        if !send(Spp.encode(.noiseControls, payload: [mode.rawValue])) { status.noiseControl = previous }
    }

    func setEqualizer(_ preset: EqualizerPreset?) {
        let previous = (status.equalizer, status.isEqualizerKnown)
        status.equalizer = preset
        status.isEqualizerKnown = true
        if !send(Spp.encode(.equalizer, payload: [preset?.wireValue ?? 0])) {
            (status.equalizer, status.isEqualizerKnown) = previous
        }
    }

    /// Touch controls are only known to work on the Buds2 layout so far.
    var supportsTouchControls: Bool {
        let n = deviceName.lowercased()
        return !(n.contains("buds3") || n.contains("buds4")) && status.touch != nil
    }

    func updateTouch(_ change: (inout TouchGestures) -> Void) {
        guard var touch = status.touch else { return }
        let previous = touch
        change(&touch)
        status.touch = touch
        if !send(Spp.encode(.lockTouchpad, payload: touch.payload(includeCalls: status.revision >= 1))) {
            status.touch = previous
        }
    }

    func setCycle(left: CycleMode?, right: CycleMode?) {
        guard let l = left ?? status.cycleLeft, let r = right ?? status.cycleRight else { return }
        let previous = (status.cycleLeft, status.cycleRight)
        status.cycleLeft = l; status.cycleRight = r
        if !send(Spp.encode(.setTouchAndHoldNoiseControls, payload: l.bytes + r.bytes)) {
            (status.cycleLeft, status.cycleRight) = previous
        }
    }

    func setFinding(_ on: Bool) {
        if send(Spp.encode(on ? .findMyEarbudsStart : .findMyEarbudsStop)) { isFinding = on }
    }

    @discardableResult
    private func send(_ bytes: [UInt8]) -> Bool {
        guard let channel, state == .connected else { return false }
        var data = bytes
        return data.withUnsafeMutableBytes {
            channel.writeSync($0.baseAddress, length: UInt16($0.count)) == kIOReturnSuccess
        }
    }

    // MARK: IOBluetoothRFCOMMChannelDelegate

    func rfcommChannelOpenComplete(_ rfcommChannel: IOBluetoothRFCOMMChannel!, status error: IOReturn) {
        DispatchQueue.main.async {
            if error == kIOReturnSuccess {
                self.parser = SppStreamParser()
                self.sentManagerInfo = false
                self.state = .connected
            } else {
                self.state = .failed("Couldn't connect to the Buds.")
            }
        }
    }

    func rfcommChannelData(_ rfcommChannel: IOBluetoothRFCOMMChannel!, data dataPointer: UnsafeMutableRawPointer!, length dataLength: Int) {
        let bytes = Array(UnsafeRawBufferPointer(start: dataPointer, count: dataLength))
        DispatchQueue.main.async { self.receive(bytes) }
    }

    func rfcommChannelClosed(_ rfcommChannel: IOBluetoothRFCOMMChannel!) {
        DispatchQueue.main.async {
            self.channel = nil
            self.isFinding = false
            self.state = .idle
        }
    }

    private func receive(_ bytes: [UInt8]) {
        var changed = false
        for frame in parser.feed(bytes) {
            if status.apply(frame) { changed = true }
            // The official app answers the first status with its manager info; the Buds expect it.
            if !sentManagerInfo, frame.id == SppMsgId.statusUpdated.rawValue || frame.id == SppMsgId.extendedStatusUpdated.rawValue {
                sentManagerInfo = true
                send(Spp.encode(.managerInfo, payload: [1, 2, 34]))
            }
        }
        guard changed else { return }
        updatedAt = Date()
        SharedBudsStore.save(snapshot)
        WidgetCenter.shared.reloadAllTimelines()
    }

    private static func cleanName(_ name: String) -> String {
        // "Galaxy Buds2 Pro (ABCD)" -> "Galaxy Buds2 Pro"
        name.components(separatedBy: " (").first ?? name
    }
}
