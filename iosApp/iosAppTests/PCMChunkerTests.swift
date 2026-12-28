import XCTest

final class PCMChunkerTests: XCTestCase {
    func testEmptyInputProducesNoChunks() {
        XCTAssertEqual(
            PCMChunker.split(Data(), frameSize: 8, capacity: 64),
            []
        )
    }

    func testInputWithinCapacityRemainsOneChunk() {
        let input = Data(0..<32)

        let chunks = PCMChunker.split(input, frameSize: 8, capacity: 64)

        XCTAssertEqual(chunks, [input])
    }

    func testExactCapacityRemainsOneChunk() {
        let input = Data(0..<64)

        let chunks = PCMChunker.split(input, frameSize: 8, capacity: 64)

        XCTAssertEqual(chunks, [input])
    }

    func testOversizedInputPreservesAllBytesInFrameAlignedChunks() {
        let input = Data((0..<200).map { UInt8($0) })

        let chunks = PCMChunker.split(input, frameSize: 8, capacity: 64)

        XCTAssertEqual(chunks.map(\.count), [64, 64, 64, 8])
        XCTAssertTrue(chunks.allSatisfy { $0.count <= 64 && $0.count % 8 == 0 })
        XCTAssertEqual(chunks.reduce(into: Data()) { $0.append($1) }, input)
    }

    func testCapacityIsReducedToTheLargestWholeFrame() {
        let input = Data((0..<42).map { UInt8($0) })

        let chunks = PCMChunker.split(input, frameSize: 6, capacity: 10)

        XCTAssertEqual(chunks.map(\.count), [6, 6, 6, 6, 6, 6, 6])
        XCTAssertTrue(chunks.allSatisfy { $0.count <= 10 && $0.count % 6 == 0 })
        XCTAssertEqual(chunks.reduce(into: Data()) { $0.append($1) }, input)
    }

    func testRealisticOversizedPcmBlockPreservesEveryByte() {
        let input = Data(repeating: 0xA5, count: 368_640)

        let chunks = PCMChunker.split(input, frameSize: 8, capacity: 65_536)

        XCTAssertEqual(chunks.map(\.count), [65_536, 65_536, 65_536, 65_536, 65_536, 40_960])
        XCTAssertEqual(chunks.reduce(0) { $0 + $1.count }, input.count)
        XCTAssertTrue(chunks.allSatisfy { $0.count <= 65_536 && $0.count % 8 == 0 })
    }
}

final class PCMFadeInTests: XCTestCase {
    private func samples(_ data: Data) -> [Int16] {
        data.withUnsafeBytes { raw in
            stride(from: 0, to: raw.count, by: 2).map { raw.loadUnaligned(fromByteOffset: $0, as: Int16.self) }
        }
    }

    func testRampsAcrossBlocksThenPassesAudioThrough() {
        var fade = PCMFadeIn(sampleRate: 1000, milliseconds: 4)
        let block = [Int16](repeating: 1000, count: 6).withUnsafeBytes { Data($0) }

        let first = fade.apply(block, channels: 2, bytesPerSample: 2)
        let second = fade.apply(block, channels: 2, bytesPerSample: 2)

        XCTAssertEqual(samples(first), [0, 0, 250, 250, 500, 500])
        XCTAssertEqual(samples(second), [750, 750, 1000, 1000, 1000, 1000])
        XCTAssertEqual(fade.apply(block, channels: 2, bytesPerSample: 2), block)
    }

    func testFullScaleInt32DoesNotOverflow() {
        var fade = PCMFadeIn(sampleRate: 1000, milliseconds: 2)
        let block = [Int32.min, Int32.min].withUnsafeBytes { Data($0) }

        let result = fade.apply(block, channels: 1, bytesPerSample: 4)

        let last = result.withUnsafeBytes { $0.loadUnaligned(fromByteOffset: 4, as: Int32.self) }
        XCTAssertEqual(last, Int32.min / 2)
    }
}
