import Combine
import Foundation
import IOBluetooth
import os
import WidgetKit

/// Talks to paired Galaxy Buds over classic Bluetooth RFCOMM, which iOS does not allow.
///
/// The connection steps follow the desktop client's native macOS layer (`Bluetooth.mm`):
/// open the baseband link, run an SDP query, look up the service record, open the RFCOMM
/// channel synchronously and poll until it's open. That work blocks, so it runs off the main
/// thread; IOBluetooth delivers its callbacks on the main run loop.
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

    private let log = Logger(subsystem: "com.example.budsclient.mac", category: "rfcomm")
    private let connectQueue = DispatchQueue(label: "budsclient.connect", qos: .userInitiated)
    private let lock = NSLock()
    private var sdpDone = false
    private var channel: IOBluetoothRFCOMMChannel?
    private var parser = SppStreamParser()

    var snapshot: BudsSnapshot {
        BudsSnapshot(deviceName: deviceName, leftBattery: status.leftBattery, rightBattery: status.rightBattery,
                     caseBattery: status.caseBattery, isCaseClosed: status.isCaseClosed, openCount: nil,
                     signal: nil, colorId: status.colorId, updatedAt: updatedAt ?? Date())
    }

    // MARK: Connecting

    func connect() {
        guard state != .searching, state != .connecting, state != .connected else { return }
        state = .searching
        connectQueue.async { self.connectBlocking() }
    }

    private func fail(_ message: String) {
        log.error("\(message, privacy: .public)")
        DispatchQueue.main.async { self.state = .failed(message) }
    }

    private func connectBlocking() {
        let paired = (IOBluetoothDevice.pairedDevices() as? [IOBluetoothDevice]) ?? []
        let candidates = paired.filter { ($0.name ?? "").lowercased().contains("buds") }
        guard let found = candidates.first(where: { $0.isConnected() }) ?? candidates.first,
              let address = found.addressString,
              let device = IOBluetoothDevice(addressString: address) else {
            fail("No paired Galaxy Buds found. Pair them in System Settings first.")
            return
        }
        let name = Self.cleanName(device.name ?? "Galaxy Buds")
        DispatchQueue.main.async { self.deviceName = name; self.state = .connecting }
        log.info("Connecting to \(name, privacy: .public), baseband connected: \(device.isConnected())")

        // The RFCOMM and SDP calls need an open baseband connection.
        if !device.isConnected() {
            let r = device.openConnection()
            if r == kIOReturnTimeout { fail("The Buds weren't found nearby. Make sure they're on and in range."); return }
            if r != kIOReturnSuccess { fail("Couldn't connect to the Buds (error \(r))."); return }
        }

        // SDP query with UUIDs silently fails since macOS Ventura, so do the plain query and wait for it.
        setSdpDone(false)
        let q = device.performSDPQuery(self)
        log.info("SDP query started: \(q, privacy: .public)")
        if q == kIOReturnSuccess {
            var i = 0
            while !isSdpDone, i < 15 { Thread.sleep(forTimeInterval: 0.1); i += 1 }
            if !isSdpDone { log.warning("SDP query timed out, continuing") }
        }

        let uuid = Self.serviceUUID.withUnsafeBytes { IOBluetoothSDPUUID(bytes: $0.baseAddress, length: 16) }
        guard let record = device.getServiceRecord(for: uuid) else {
            fail("These Buds don't offer the control service. Is another app connected to them?")
            return
        }
        var channelID: BluetoothRFCOMMChannelID = 0
        guard record.getRFCOMMChannelID(&channelID) == kIOReturnSuccess else {
            fail("Couldn't find the control channel on the Buds.")
            return
        }
        log.info("Service \(record.getServiceName() ?? "?", privacy: .public), RFCOMM channel \(channelID, privacy: .public)")

        // The status returned here is unreliable on macOS even when the channel opens, so poll isOpen instead.
        var opened: IOBluetoothRFCOMMChannel?
        let status = device.openRFCOMMChannelSync(&opened, withChannelID: channelID, delegate: self)
        log.info("openRFCOMMChannelSync returned \(status, privacy: .public), channel: \(opened != nil)")
        guard let ch = opened else { fail("Couldn't open the control channel (error \(status))."); return }
        var i = 0
        while !ch.isOpen(), i < 15 { Thread.sleep(forTimeInterval: 0.1); i += 1 }
        guard ch.isOpen() else {
            ch.setDelegate(nil); ch.close()
            fail("The control channel didn't open. Close other Galaxy Buds apps and try again.")
            return
        }

        lock.lock(); channel = ch; lock.unlock()
        log.info("RFCOMM channel open")
        DispatchQueue.main.async {
            self.parser = SppStreamParser()
            self.sentManagerInfo = false
            self.state = .connected
        }
    }

    private var isSdpDone: Bool { lock.lock(); defer { lock.unlock() }; return sdpDone }
    private func setSdpDone(_ v: Bool) { lock.lock(); sdpDone = v; lock.unlock() }

    @objc func sdpQueryComplete(_ device: IOBluetoothDevice!, status: IOReturn) {
        log.info("SDP query complete: \(status, privacy: .public)")
        setSdpDone(true)
    }

    func disconnect() {
        if isFinding { setFinding(false) }
        lock.lock(); let ch = channel; channel = nil; lock.unlock()
        ch?.setDelegate(nil)
        ch?.close()
        state = .idle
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
        // From status revision 4 on, Buds2 Pro can ring while worn; the app uses that variant when it exists.
        let start: SppMsgId = status.revision >= 4 ? .findMyEarbudsOnWearingStart : .findMyEarbudsStart
        if send(Spp.encode(on ? start : .findMyEarbudsStop)) {
            isFinding = on
            if on { status.leftMuted = false; status.rightMuted = false }
        }
    }

    func setMute(left: Bool, right: Bool) {
        let previous = (status.leftMuted, status.rightMuted)
        status.leftMuted = left; status.rightMuted = right
        if !send(Spp.encode(.muteEarbud, payload: [left ? 1 : 0, right ? 1 : 0])) {
            (status.leftMuted, status.rightMuted) = previous
        }
    }

    /// Buds2 Pro supports ambient volume levels 0...2.
    let maximumAmbientVolume = 2

    func setAmbientVolume(_ level: Int) {
        let previous = status.ambientVolume
        status.ambientVolume = level
        if !send(Spp.encode(.ambientVolume, payload: [UInt8(level)])) { status.ambientVolume = previous }
    }

    func setNoiseReductionHigh(_ high: Bool) {
        let previous = status.noiseReductionHigh
        status.noiseReductionHigh = high
        if !send(Spp.encode(.noiseReductionLevel, payload: [high ? 1 : 0])) { status.noiseReductionHigh = previous }
    }

    @discardableResult
    private func send(_ bytes: [UInt8]) -> Bool {
        lock.lock(); let ch = channel; lock.unlock()
        guard let ch, state == .connected, ch.isOpen() else { return false }
        // Each write may carry at most one MTU, and chunks must not interleave.
        let mtu = max(Int(ch.getMTU()), 1)
        var offset = 0
        while offset < bytes.count {
            var chunk = Array(bytes[offset..<min(offset + mtu, bytes.count)])
            let r = chunk.withUnsafeMutableBytes { ch.writeSync($0.baseAddress, length: UInt16($0.count)) }
            if r != kIOReturnSuccess { log.error("writeSync failed: \(r, privacy: .public)"); return false }
            offset += chunk.count
        }
        return true
    }

    // MARK: IOBluetoothRFCOMMChannelDelegate

    func rfcommChannelData(_ rfcommChannel: IOBluetoothRFCOMMChannel!, data dataPointer: UnsafeMutableRawPointer!, length dataLength: Int) {
        let bytes = Array(UnsafeRawBufferPointer(start: dataPointer, count: dataLength))
        DispatchQueue.main.async { self.receive(bytes) }
    }

    func rfcommChannelClosed(_ rfcommChannel: IOBluetoothRFCOMMChannel!) {
        log.info("RFCOMM channel closed")
        lock.lock(); channel = nil; lock.unlock()
        DispatchQueue.main.async {
            self.isFinding = false
            self.state = .idle
        }
    }

    private func receive(_ bytes: [UInt8]) {
        var changed = false
        for frame in parser.feed(bytes) {
            if status.apply(frame) { changed = true }
            // Like the official app (and the Android port): answer every extended status with MANAGER_INFO.
            // Without it the Buds stop reporting changes made on the Buds themselves, such as the case lid
            // or a noise control change by touch.
            if frame.id == SppMsgId.extendedStatusUpdated.rawValue {
                send(Spp.encode(.managerInfo, payload: [1, 1, 34]))   // [1, Samsung client, SDK]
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
