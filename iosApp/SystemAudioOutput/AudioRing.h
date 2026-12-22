//  AudioRing.h
//  Carries audio from CoreAudio's realtime thread to a normal one.
//  One producer, one consumer, no locks or allocation on the producer side.

#pragma once
#include <stdbool.h>
#include <stdint.h>

#define AUDIO_RING_SLOT_FRAMES 1024
#define AUDIO_RING_CHANNELS 2
/// Bytes AudioRingRead can write: packed 24-bit stereo.
#define AUDIO_RING_SLOT_BYTES (AUDIO_RING_SLOT_FRAMES * AUDIO_RING_CHANNELS * 3)

typedef struct AudioRing *AudioRingRef;

AudioRingRef _Nonnull AudioRingCreate(double sampleRate);

/// Realtime thread. hostTime is when the first frame is due at the output.
/// Audio that does not fit is counted and dropped.
void AudioRingWrite(AudioRingRef _Nonnull ring, const float *_Nonnull stereo, uint32_t frames, uint64_t hostTime);

/// Consumer thread. Writes one slot as little-endian 24-bit PCM and returns its frames, 0 when empty.
uint32_t AudioRingRead(AudioRingRef _Nonnull ring, uint8_t *_Nonnull out, uint64_t *_Nonnull hostTime, bool *_Nonnull silent);

/// Consumer thread. Discards everything queued.
void AudioRingClear(AudioRingRef _Nonnull ring);

uint64_t AudioRingDroppedFrames(AudioRingRef _Nonnull ring);
