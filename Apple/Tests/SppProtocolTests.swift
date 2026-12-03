import XCTest

final class SppProtocolTests: XCTestCase {
    func testCrcOfStandardCheckString() {
        // CRC-16/XMODEM check value
        XCTAssertEqual(Spp.crc16(Array("123456789".utf8)), 0x31C3)
    }

    func testEncodeLayout() {
        let bytes = Spp.encode(.noiseControls, payload: [2])
        XCTAssertEqual(Array(bytes.prefix(5)), [0xFD, 0x04, 0x00, 120, 2])
        XCTAssertEqual(bytes.last, 0xDD)
        XCTAssertEqual(bytes.count, 8)
    }

    func testRoundTripAcrossSplitChunksAndGarbage() {
        var parser = SppStreamParser()
        let a = Spp.encode(id: 96, payload: [1, 100, 99, 1, 1, 0x22, 64, 0])
        let b = Spp.encode(id: 119, payload: [3])
        let stream: [UInt8] = [0x00, 0x13] + a + b
        var frames = parser.feed(Array(stream[..<10]))
        XCTAssertTrue(frames.isEmpty)
        frames += parser.feed(Array(stream[10...]))
        XCTAssertEqual(frames, [SppFrame(id: 96, payload: [1, 100, 99, 1, 1, 0x22, 64, 0]),
                                SppFrame(id: 119, payload: [3])])
    }

    func testCorruptCrcIsDropped() {
        var parser = SppStreamParser()
        var bytes = Spp.encode(id: 119, payload: [1])
        bytes[bytes.count - 3] ^= 0xFF
        XCTAssertTrue(parser.feed(bytes).isEmpty)
    }

    func testStatusUpdate() {
        var s = BudsDeviceStatus()
        let frame = SppFrame(id: 96, payload: [1, 100, 82, 1, 1, 0x22, 64, 0x01])
        XCTAssertTrue(s.apply(frame))
        XCTAssertEqual(s.leftBattery, 100)
        XCTAssertEqual(s.rightBattery, 82)
        XCTAssertEqual(s.caseBattery, 64)
        XCTAssertTrue(s.isCaseCharging)
        XCTAssertFalse(s.isCaseClosed)
    }

    func testNoiseControlUpdate() {
        var s = BudsDeviceStatus()
        XCTAssertTrue(s.apply(SppFrame(id: 119, payload: [2])))
        XCTAssertEqual(s.noiseControl, .ambientSound)
    }
}
