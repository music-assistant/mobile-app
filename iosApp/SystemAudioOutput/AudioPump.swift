import Foundation

/// Takes the audio from the ring that the realtime thread fills, on a thread that can allocate.
final class AudioPump: @unchecked Sendable {
    typealias Push = (_ bytes: UnsafeMutableRawPointer, _ count: Int32, _ hostMicros: Int64, _ isSilent: Bool) -> Void

    private static let bytesPerFrame = Int(AUDIO_RING_CHANNELS) * 3
    private static let microsPerTick: Double = {
        var timebase = mach_timebase_info_data_t()
        mach_timebase_info(&timebase)
        return Double(timebase.numer) / Double(timebase.denom) / 1_000
    }()

    private let timer: any DispatchSourceTimer
    private let buffer = UnsafeMutablePointer<UInt8>.allocate(capacity: Int(AUDIO_RING_SLOT_FRAMES) * bytesPerFrame)

    init(ring: AudioRingRef, push: @escaping Push) {
        let queue = DispatchQueue(label: "io.music-assistant.system-audio-output.pump", qos: .userInteractive)
        timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: .milliseconds(10), leeway: .milliseconds(2))
        timer.setEventHandler { [buffer] in
            var hostTime: UInt64 = 0
            var isSilent = true
            while case let frames = AudioRingRead(ring, buffer, &hostTime, &isSilent), frames > 0 {
                let micros = Int64(Double(hostTime) * Self.microsPerTick)
                push(UnsafeMutableRawPointer(buffer), Int32(Int(frames) * Self.bytesPerFrame), micros, isSilent)
            }
        }
        timer.resume()
    }

    /// The buffer stays: a last event can still use it, and the process ends soon after.
    func stop() { timer.cancel() }
}
