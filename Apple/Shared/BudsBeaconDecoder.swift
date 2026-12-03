import Foundation

/// Decodes Samsung's 0x0075 (`42 09 ...`) Galaxy Buds BLE manufacturer payload.
///
/// Layout observed on Galaxy Buds2 Pro (37-byte extended advertisement):
/// - `0..1`: `42 09` Samsung Buds beacon header
/// - `9`: bit 7 (`0x80`) = case lid closed / sleep state (`0x49` open, `0xc9`/`0x89` closed)
/// - `10`: case-open counter (increments by 1 each time the lid opens)
/// - `14`: bud placement / wear-state byte (observed `0x05` / `0x06`)
/// - `15`: bit 7 (`0x80`) = link / connection flag (`0xbc` vs `0x3c`)
/// - `31`: Case battery % (`0...100`; `>= 101` = unavailable)
/// - `32`: Bud A battery % (`0...100`; `0x65`/101 = bud unavailable/sleeping)
/// - `33`: Bud B battery % (`0...100`; `0x65`/101 = bud unavailable/sleeping)
/// - `36`: status flags — bit 3 (`0x08`) = lid closed, bit 0 (`0x01`) = unconfirmed (toggles around bud removal/wear)
struct BudsBeacon: Equatable {
    let rawBytes: [UInt8]
    let hasExtendedTail: Bool

    let isCaseClosed: Bool
    let openCount: UInt8
    let byte14: UInt8
    let byte15: UInt8

    let caseRaw: UInt8?
    let budARaw: UInt8?
    let budBRaw: UInt8?
    let flagsByte36: UInt8?

    var caseBattery: Int? { Self.validPercent(caseRaw) }
    var budABattery: Int? { Self.validPercent(budARaw) }
    var budBBattery: Int? { Self.validPercent(budBRaw) }

    var linkActive: Bool { (byte15 & 0x80) != 0 }
    var flagsLidClosed: Bool? { flagsByte36.map { ($0 & 0x08) != 0 } }
    var flagsBit0: Bool? { flagsByte36.map { ($0 & 0x01) != 0 } }

    static func parse(manufacturerPayload data: Data) -> BudsBeacon? {
        let bytes = [UInt8](data)
        guard bytes.count >= 24, bytes[0] == 0x42, bytes[1] == 0x09 else {
            return nil
        }

        let hasTail = bytes.count >= 37
        let flags: UInt8? = hasTail ? bytes[36] : nil
        let lidClosed: Bool
        if let flags {
            lidClosed = (flags & 0x08) != 0
        } else {
            lidClosed = (bytes[9] & 0x80) != 0
        }

        return BudsBeacon(
            rawBytes: bytes,
            hasExtendedTail: hasTail,
            isCaseClosed: lidClosed,
            openCount: bytes[10],
            byte14: bytes[14],
            byte15: bytes[15],
            caseRaw: hasTail ? bytes[31] : nil,
            budARaw: hasTail ? bytes[32] : nil,
            budBRaw: hasTail ? bytes[33] : nil,
            flagsByte36: flags
        )
    }

    private static func validPercent(_ raw: UInt8?) -> Int? {
        guard let raw, raw <= 100 else { return nil }
        return Int(raw)
    }
}
