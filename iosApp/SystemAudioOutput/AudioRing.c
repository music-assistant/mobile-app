#include "AudioRing.h"
#include <mach/mach_time.h>
#include <math.h>
#include <stdatomic.h>
#include <stdlib.h>
#include <string.h>

// 64 slots hold at least 0.3 s even if CoreAudio delivers only 256 frames at a time.
#define SLOTS 64

typedef struct {
    uint64_t hostTime;
    uint32_t frames;
    float samples[AUDIO_RING_SLOT_FRAMES * AUDIO_RING_CHANNELS];
} Slot;

struct AudioRing {
    double ticksPerFrame;
    _Atomic uint64_t written;
    _Atomic uint64_t read;
    _Atomic uint64_t droppedFrames;
    Slot slots[SLOTS];
};

AudioRingRef AudioRingCreate(double sampleRate) {
    AudioRingRef ring = calloc(1, sizeof(struct AudioRing));
    if (!ring) abort();
    mach_timebase_info_data_t tb;
    mach_timebase_info(&tb);
    ring->ticksPerFrame = 1e9 / sampleRate * tb.denom / tb.numer;
    return ring;
}

void AudioRingWrite(AudioRingRef ring, const float *stereo, uint32_t frames, uint64_t hostTime) {
    uint32_t done = 0;
    while (done < frames) {
        uint64_t w = atomic_load_explicit(&ring->written, memory_order_relaxed);
        if (w - atomic_load_explicit(&ring->read, memory_order_acquire) >= SLOTS) {
            atomic_fetch_add_explicit(&ring->droppedFrames, frames - done, memory_order_relaxed);
            return;
        }
        uint32_t n = frames - done;
        if (n > AUDIO_RING_SLOT_FRAMES) n = AUDIO_RING_SLOT_FRAMES;
        Slot *slot = &ring->slots[w % SLOTS];
        slot->hostTime = hostTime + (uint64_t)(done * ring->ticksPerFrame);
        slot->frames = n;
        memcpy(slot->samples, stereo + (size_t)done * AUDIO_RING_CHANNELS, (size_t)n * AUDIO_RING_CHANNELS * sizeof(float));
        atomic_store_explicit(&ring->written, w + 1, memory_order_release);
        done += n;
    }
}

uint32_t AudioRingRead(AudioRingRef ring, uint8_t *out, uint64_t *hostTime, bool *silent) {
    uint64_t r = atomic_load_explicit(&ring->read, memory_order_relaxed);
    if (r == atomic_load_explicit(&ring->written, memory_order_acquire)) return 0;
    const Slot *slot = &ring->slots[r % SLOTS];
    uint32_t frames = slot->frames;
    *hostTime = slot->hostTime;
    int32_t any = 0;
    for (uint32_t i = 0; i < frames * AUDIO_RING_CHANNELS; i++) {
        float x = slot->samples[i];
        if (!(x > -1.0f)) x = isnan(x) ? 0.0f : -1.0f;
        if (x > 1.0f) x = 1.0f;
        int32_t v = (int32_t)lrintf(x * 8388607.0f);
        any |= v;
        *out++ = (uint8_t)v;
        *out++ = (uint8_t)(v >> 8);
        *out++ = (uint8_t)(v >> 16);
    }
    *silent = any == 0;
    atomic_store_explicit(&ring->read, r + 1, memory_order_release);
    return frames;
}

void AudioRingClear(AudioRingRef ring) {
    atomic_store_explicit(&ring->read, atomic_load_explicit(&ring->written, memory_order_acquire), memory_order_release);
}

uint64_t AudioRingDroppedFrames(AudioRingRef ring) {
    return atomic_load_explicit(&ring->droppedFrames, memory_order_relaxed);
}
