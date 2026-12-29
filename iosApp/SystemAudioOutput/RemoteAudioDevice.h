//  The audio device that gets the system audio.
//
//  The extension gives the audio server one virtual output device (an AudioServerPlugIn, see
//  CoreAudio/AudioServerPlugIn.h). iOS plays the mix of all apps on it, and the device puts the
//  mix in an AudioRing.
//
//  Based on satomasahiro2005/ios27-media-device-passthrough (MIT-0).

#pragma once
#include "AudioRing.h"
#include <CoreFoundation/CoreFoundation.h>
#include <stdint.h>

CF_ASSUME_NONNULL_BEGIN

/// Gives the device to the audio server. Call it in the activation: iOS ends an activation
/// without an audio device after about 1.5 s.
///
/// CoreAudio has no call that takes a device back. A switch to another player can publish again
/// at once, but an activation after a pause fails in the same process, so the process must end
/// after the last player.
///
/// @param uid The id of the MediaOutputDevice, as CoreAudio needs.
/// @param latencyFrames The time from the output time of a sample until the user hears it. iOS
///     holds the picture of a video back for this time.
OSStatus RemoteAudioDevicePublish(CFStringRef uid, CFStringRef name, uint32_t latencyFrames)
    API_AVAILABLE(ios(27.0));

/// Puts the audio in `ring` from now on. NULL drops the audio. The ring must live as long as the process.
void RemoteAudioDeviceSetRing(AudioRingRef _Nullable ring);

CF_ASSUME_NONNULL_END
