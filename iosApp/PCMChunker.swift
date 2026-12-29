import Foundation

/// Sizes interleaved PCM for the AudioQueue buffers.
enum PCMChunker {
    /// Splits PCM into chunks that fit an AudioQueue buffer.
    ///
    /// Expects whole-frame input; a short tail chunk is emitted as-is, not truncated.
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

    /// Removes the first chunks that together fit in `limit` bytes and returns them joined.
    ///
    /// Always takes one chunk, also when it is larger than `limit`. Returns nil if there are none.
    static func take(from chunks: inout [Data], limit: Int) -> Data? {
        guard var taken = chunks.first else { return nil }

        var count = 1
        while count < chunks.count, taken.count + chunks[count].count <= limit {
            taken.append(chunks[count])
            count += 1
        }
        chunks.removeFirst(count)
        return taken
    }
}
