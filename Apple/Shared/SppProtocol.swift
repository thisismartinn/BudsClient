import Foundation

/// Galaxy Buds "SPP" wire format (modern header, Buds Live and newer), ported from the desktop client.
///
///     FD | size lo | size hi + flags | id | payload… | crc lo | crc hi | DD
///
/// `size` counts id + payload + crc. The CRC is CRC16-CCITT (XModem) over id + payload.
enum SppMsgId: UInt8 {
    case statusUpdated = 96
    case extendedStatusUpdated = 97
    case managerInfo = 136
    case noiseControlsUpdate = 119
    case noiseReductionLevel = 131
    case ambientVolume = 132
    case noiseControls = 120
    case setTouchAndHoldNoiseControls = 121
    case lockTouchpad = 144
    case equalizer = 134
    case findMyEarbudsStart = 160
    case findMyEarbudsStop = 161
    case muteEarbud = 162
    case muteStatusUpdated = 163
    case findMyEarbudsOnWearingStart = 166
}

struct SppFrame: Equatable {
    var id: UInt8
    var payload: [UInt8]
}

enum Spp {
    static let som: UInt8 = 0xFD
    static let eom: UInt8 = 0xDD

    private static let crcTable: [UInt16] = (0..<256).map { i in
        var crc = UInt16(i) << 8
        for _ in 0..<8 { crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1 }
        return crc
    }

    static func crc16(_ bytes: [UInt8]) -> UInt16 {
        bytes.reduce(UInt16(0)) { crc, b in crcTable[Int(((crc >> 8) ^ UInt16(b)) & 0xFF)] ^ (crc << 8) }
    }

    /// Encodes a request frame.
    static func encode(id: UInt8, payload: [UInt8] = []) -> [UInt8] {
        let size = 1 + payload.count + 2
        let crc = crc16([id] + payload)
        return [som, UInt8(size & 0xFF), UInt8((size >> 8) & 0x03), id] + payload
            + [UInt8(crc & 0xFF), UInt8(crc >> 8), eom]
    }

    static func encode(_ id: SppMsgId, payload: [UInt8] = []) -> [UInt8] {
        encode(id: id.rawValue, payload: payload)
    }
}

/// Reassembles frames from the RFCOMM byte stream. Skips garbage and resyncs on the next start byte.
struct SppStreamParser {
    private var buffer: [UInt8] = []

    mutating func feed(_ bytes: [UInt8]) -> [SppFrame] {
        buffer += bytes
        var frames: [SppFrame] = []
        while true {
            guard let start = buffer.firstIndex(of: Spp.som) else { buffer.removeAll(); break }
            if start > 0 { buffer.removeFirst(start) }
            guard buffer.count >= 4 else { break }
            let size = Int(buffer[1]) | (Int(buffer[2] & 0x03) << 8)
            let total = size + 4
            if size < 3 { buffer.removeFirst(); continue }
            guard buffer.count >= total else { break }
            let id = buffer[3]
            let payload = Array(buffer[4..<(total - 3)])
            let crc = UInt16(buffer[total - 3]) | (UInt16(buffer[total - 2]) << 8)
            if buffer[total - 1] == Spp.eom, crc == Spp.crc16([id] + payload) {
                frames.append(SppFrame(id: id, payload: payload))
                buffer.removeFirst(total)
            } else {
                buffer.removeFirst()
            }
        }
        return frames
    }
}

enum NoiseControlMode: UInt8, CaseIterable, Identifiable {
    case off = 0, noiseCancelling = 1, ambientSound = 2, adaptive = 3
    var id: UInt8 { rawValue }
    var title: String {
        switch self {
        case .off: return "Off"
        case .noiseCancelling: return "Noise cancelling"
        case .ambientSound: return "Ambient sound"
        case .adaptive: return "Adaptive"
        }
    }
    var symbol: String {
        switch self {
        case .off: return "ear"
        case .noiseCancelling: return "ear.and.waveform"
        case .ambientSound: return "waveform"
        case .adaptive: return "sparkles"
        }
    }
}

enum EqualizerPreset: UInt8, CaseIterable, Identifiable {
    case bassBoost = 0, soft, dynamic, clear, trebleBoost
    var id: UInt8 { rawValue }
    var title: String {
        switch self {
        case .bassBoost: return "Bass boost"
        case .soft: return "Soft"
        case .dynamic: return "Dynamic"
        case .clear: return "Clear"
        case .trebleBoost: return "Treble boost"
        }
    }
    /// Wire value: 0 means off, otherwise preset + 1.
    var wireValue: UInt8 { rawValue + 1 }
}

/// Which gestures are on (Buds2 Pro layout). "Locked" turns every gesture off.
struct TouchGestures: Equatable {
    var locked = false
    var single = true, double = true, triple = true, hold = true
    var doubleCall = true, holdCall = true

    /// `includeCalls` is true from status revision 1 on.
    func payload(includeCalls: Bool) -> [UInt8] {
        let flags: [Bool] = [!locked, single, double, triple, hold] + (includeCalls ? [doubleCall, holdCall] : [])
        return flags.map { $0 ? 1 : 0 }
    }
}

/// The two noise control modes that touch and hold cycles between.
enum CycleMode: CaseIterable, Identifiable {
    case ancOff, ambOff, ancAmb
    var id: Self { self }
    var title: String {
        switch self {
        case .ancOff: return "Noise cancelling and off"
        case .ambOff: return "Ambient sound and off"
        case .ancAmb: return "Noise cancelling and ambient sound"
        }
    }
    /// Wire order: noise cancelling, ambient, off.
    var bytes: [UInt8] {
        switch self {
        case .ancOff: return [1, 0, 1]
        case .ambOff: return [0, 1, 1]
        case .ancAmb: return [1, 1, 0]
        }
    }
    init?(anc: Bool, amb: Bool, off: Bool) {
        switch (anc, amb, off) {
        case (true, false, true): self = .ancOff
        case (false, true, true): self = .ambOff
        case (true, true, false): self = .ancAmb
        default: return nil
        }
    }
}

/// What the Buds report in their status messages (Buds2 Pro layout).
struct BudsDeviceStatus: Equatable {
    var leftBattery: Int?
    var rightBattery: Int?
    var caseBattery: Int?
    var isCaseClosed = false
    var isLeftCharging = false
    var isRightCharging = false
    var isCaseCharging = false
    var noiseControl: NoiseControlMode?
    /// nil = off
    var equalizer: EqualizerPreset?
    var isEqualizerKnown = false
    var revision = 0
    var colorId: Int?
    var ambientVolume: Int?
    var noiseReductionHigh: Bool?
    var leftMuted = false
    var rightMuted = false
    var touch: TouchGestures?
    var cycleLeft: CycleMode?
    var cycleRight: CycleMode?

    private static func percent(_ v: UInt8) -> Int? { v <= 100 ? Int(v) : nil }

    /// Merges a status frame into `self`. Returns false for frames that aren't status updates.
    mutating func apply(_ frame: SppFrame) -> Bool {
        let p = frame.payload
        switch SppMsgId(rawValue: frame.id) {
        case .statusUpdated where p.count >= 7:
            leftBattery = Self.percent(p[1]); rightBattery = Self.percent(p[2]); caseBattery = Self.percent(p[6])
            applyPlacement(p[5])
            if p.count > 7 {
                isLeftCharging = p[7] & 0x10 != 0
                isRightCharging = p[7] & 0x04 != 0
                isCaseCharging = p[7] & 0x01 != 0
            }
            return true
        case .extendedStatusUpdated where p.count >= 8:
            leftBattery = Self.percent(p[2]); rightBattery = Self.percent(p[3]); caseBattery = Self.percent(p[7])
            applyPlacement(p[6])
            if p.count > 12 { noiseControl = NoiseControlMode(rawValue: p[12]) }
            revision = Int(p[0])
            if p.count > 17 {
                // Left and right colour ids; coupled buds report the right one, otherwise the main side's.
                let l = Int(p[14]) | (Int(p[15]) << 8), r = Int(p[16]) | (Int(p[17]) << 8)
                let coupled = p[4] != 0, mainIsRight = p[5] == 0
                let id = coupled ? (r != 0 ? r : l) : (mainIsRight ? r : l)
                colorId = id == 0 ? nil : id
            }
            if p.count > 24 {
                ambientVolume = Int(p[23])
                noiseReductionHigh = p[24] == 1
            }
            if p.count > 21 {
                let b = p[10]
                touch = TouchGestures(locked: b & 0x80 == 0, single: b & 0x08 != 0, double: b & 0x04 != 0,
                                      triple: b & 0x02 != 0, hold: b & 0x01 != 0,
                                      doubleCall: b & 0x10 != 0, holdCall: b & 0x20 != 0)
                let c = p[21]
                cycleRight = CycleMode(anc: c & 0x04 != 0, amb: c & 0x02 != 0, off: c & 0x01 != 0)
                cycleLeft = CycleMode(anc: c & 0x40 != 0, amb: c & 0x20 != 0, off: c & 0x10 != 0)
            }
            if p.count > 9 {
                isEqualizerKnown = true
                equalizer = p[9] == 0 ? nil : EqualizerPreset(rawValue: p[9] - 1)
            }
            return true
        case .muteStatusUpdated where p.count >= 2:
            leftMuted = p[0] != 0
            rightMuted = p[1] != 0
            return true
        case .noiseControlsUpdate where p.count >= 1:
            noiseControl = NoiseControlMode(rawValue: p[0])
            return true
        default:
            return false
        }
    }

    /// High nibble is the left bud, low nibble the right. 4 means "in a closed case".
    private mutating func applyPlacement(_ byte: UInt8) {
        let l = byte >> 4, r = byte & 0x0F
        isCaseClosed = l == 4 || r == 4
    }
}
