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

    func testExtendedStatusReadsEqualizerAndNoiseControl() {
        var payload = [UInt8](repeating: 0, count: 14)
        payload[2] = 90; payload[3] = 80; payload[7] = 50
        payload[9] = 3      // Dynamic
        payload[12] = 1     // noise cancelling
        var s = BudsDeviceStatus()
        XCTAssertTrue(s.apply(SppFrame(id: 97, payload: payload)))
        XCTAssertEqual(s.leftBattery, 90)
        XCTAssertEqual(s.equalizer, .dynamic)
        XCTAssertEqual(s.noiseControl, .noiseCancelling)
        XCTAssertEqual(EqualizerPreset.dynamic.wireValue, 3)
    }

    func testTouchGesturesDecodeAndEncode() {
        var payload = [UInt8](repeating: 0, count: 25)
        payload[0] = 2
        payload[10] = 0x80 | 0x08 | 0x01          // unlocked, single tap + hold only
        payload[21] = 0x40 | 0x10 | 0x04 | 0x01   // left: anc+off, right: anc+off
        var s = BudsDeviceStatus()
        XCTAssertTrue(s.apply(SppFrame(id: 97, payload: payload)))
        XCTAssertEqual(s.touch, TouchGestures(locked: false, single: true, double: false, triple: false,
                                              hold: true, doubleCall: false, holdCall: false))
        XCTAssertEqual(s.cycleLeft, .ancOff)
        XCTAssertEqual(s.cycleRight, .ancOff)
        XCTAssertEqual(s.touch?.payload(includeCalls: true), [1, 1, 0, 0, 1, 0, 0])
        XCTAssertEqual(TouchGestures(locked: true).payload(includeCalls: false), [0, 1, 1, 1, 1])
    }

    func testColorLevelsAndMute() {
        var payload = [UInt8](repeating: 0, count: 30)
        payload[4] = 1                       // coupled: use the right colour
        payload[14] = 0x46; payload[15] = 0x01   // left 326 (Buds2 Pro grey)
        payload[16] = 0x47; payload[17] = 0x01   // right 327 (Buds2 Pro white)
        payload[23] = 2; payload[24] = 1
        var s = BudsDeviceStatus()
        XCTAssertTrue(s.apply(SppFrame(id: 97, payload: payload)))
        XCTAssertEqual(s.colorId, 327)
        XCTAssertEqual(BudsColors.names[327], "Buds2ProWhite")
        XCTAssertEqual(s.ambientVolume, 2)
        XCTAssertEqual(s.noiseReductionHigh, true)
        XCTAssertTrue(s.apply(SppFrame(id: 163, payload: [1, 0])))
        XCTAssertTrue(s.leftMuted)
        XCTAssertFalse(s.rightMuted)
    }
}
