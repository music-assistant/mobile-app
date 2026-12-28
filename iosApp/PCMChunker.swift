import Foundation

/// Splits interleaved PCM into chunks that fit an AudioQueue buffer.
///
/// Expects whole-frame input; a short tail chunk is emitted as-is, not truncated.
enum PCMChunker {
    static func split(_ data: Data, frameSize: Int, capacity: Int) -> [Data] {
        precondition(frameSize > 0)
        precondition(capacity >= frameSize)

        guard !data.isEmpty else { return [] }

        let chunkCapacity = capacity - (capacity % frameSize)
        var chunks: [Data] = []
        chunks.reserveCapacity((data.count + chunkCapacity - 1) / chunkCapacity)

        var offset = 0
        while offset < data.count {
            let length = min(chunkCapacity, data.count - offset)
            chunks.append(data.subdata(in: offset..<(offset + length)))
            offset += length
        }
        return chunks
    }
}

/// Ramps the first milliseconds of interleaved Int16 or Int32 PCM up from silence.
///
/// Audio after a seek starts in the middle of a wave, and the step from silence to that sample
/// is an audible click. The ramp runs across blocks; later audio passes through unchanged.
struct PCMFadeIn {
    private let totalFrames: Int
    private var position = 0

    init(sampleRate: Int, milliseconds: Int = 10) {
        totalFrames = sampleRate * milliseconds / 1000
    }

    mutating func apply(_ data: Data, channels: Int, bytesPerSample: Int) -> Data {
        guard position < totalFrames, channels > 0 else { return data }
        switch bytesPerSample {
        case 2: return ramp(data, channels: channels, as: Int16.self)
        case 4: return ramp(data, channels: channels, as: Int32.self)
        default: return data
        }
    }

    private mutating func ramp<Sample: FixedWidthInteger>(
        _ data: Data,
        channels: Int,
        as type: Sample.Type
    ) -> Data {
        let sampleBytes = MemoryLayout<Sample>.size
        let frames = min(data.count / (channels * sampleBytes), totalFrames - position)
        let start = position
        let total = Int64(totalFrames)
        var result = data
        result.withUnsafeMutableBytes { (raw: UnsafeMutableRawBufferPointer) in
            for index in 0..<(frames * channels) {
                let offset = index * sampleBytes
                let sample = Int64(raw.loadUnaligned(fromByteOffset: offset, as: Sample.self))
                let gain = Int64(start + index / channels)
                raw.storeBytes(of: Sample(sample * gain / total), toByteOffset: offset, as: Sample.self)
            }
        }
        position += frames
        return result
    }
}
