#include "RemoteAudioDevice.h"
#include <CoreAudio/AudioServerPlugIn.h>
#include <mach/mach_time.h>
#include <os/log.h>
#include <stdatomic.h>
#include <string.h>

enum {
    kPlugIn = kAudioObjectPlugInObject,
    kDevice = 2,
    kStream = 3,
};

// The iOS SDK does not declare these two selectors. The values are the ones of the macOS SDK.
enum {
    kStreamConfiguration = 'slay',
    kPreferredChannelLayout = 'srnd',
};

#define SAMPLE_RATE 48000.0
#define CHANNELS AUDIO_RING_CHANNELS
// The header asks for 10923 or more.
#define ZERO_TIMESTAMP_PERIOD 16384
#define SAFETY_OFFSET 512

static CFStringRef gUID;
static CFStringRef gName;
static UInt32 gLatencyFrames;
static _Atomic(AudioRingRef) gRing;
static atomic_bool gRunning;
static atomic_uint gRefCount = 1;

// The timeline of the device. The realtime thread moves it while IO runs, and StartIO sets it
// back before IO runs. The seed tells the host that the timeline is a new one. It must not change
// while IO runs: the host then syncs again each time, and later activations fail.
static _Atomic UInt64 gTimelineSeed = 1;
static _Atomic UInt64 gAnchorHostTime;
static _Atomic UInt64 gPeriods;

static AudioServerPlugInDriverInterface gInterface; // Its functions are at the end of the file.
static AudioServerPlugInDriverInterface *gInterfacePointer = &gInterface;
static AudioServerPlugInDriverRef gDriver = &gInterfacePointer;

static os_log_t Log(void) {
    static os_log_t log;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ log = os_log_create("io.music-assistant.system-audio-output", "device"); });
    return log;
}

// MARK: - Properties

/// The value of one property. HasProperty, GetPropertyDataSize and GetPropertyData all read it, so
/// they cannot disagree.
typedef struct {
    UInt32 size;
    /// A list gives as many elements as fit. Another value must fit.
    Boolean isList;
    /// The caller releases a string.
    Boolean isString;
    union {
        UInt32 number;
        Float64 rate;
        CFStringRef string;
        UInt32 pair[2];
        AudioValueRange range;
        AudioStreamBasicDescription format;
        AudioStreamRangedDescription rangedFormat;
        AudioBufferList buffers;
        AudioChannelLayout layout;
    } as;
} Value;

static Boolean Number(Value *value, UInt32 number) {
    value->size = sizeof(UInt32);
    value->as.number = number;
    return true;
}

static Boolean String(Value *value, CFStringRef string) {
    value->size = sizeof(CFStringRef);
    value->isString = true;
    value->as.string = string;
    return true;
}

/// One object, or none.
static Boolean ObjectList(Value *value, AudioObjectID object) {
    value->isList = true;
    value->size = object == kAudioObjectUnknown ? 0 : sizeof(AudioObjectID);
    value->as.number = object;
    return true;
}

static AudioStreamBasicDescription Format(void) {
    return (AudioStreamBasicDescription){
        .mSampleRate = SAMPLE_RATE,
        .mFormatID = kAudioFormatLinearPCM,
        .mFormatFlags = kAudioFormatFlagIsFloat | kAudioFormatFlagIsPacked,
        .mBytesPerPacket = sizeof(float) * CHANNELS,
        .mFramesPerPacket = 1,
        .mBytesPerFrame = sizeof(float) * CHANNELS,
        .mChannelsPerFrame = CHANNELS,
        .mBitsPerChannel = 32,
    };
}

static Boolean PlugInValue(AudioObjectPropertySelector selector, Value *value) {
    switch (selector) {
        case kAudioObjectPropertyBaseClass: return Number(value, kAudioObjectClassID);
        case kAudioObjectPropertyClass: return Number(value, kAudioPlugInClassID);
        case kAudioObjectPropertyOwner: return Number(value, kAudioObjectUnknown);
        case kAudioObjectPropertyManufacturer: return String(value, CFSTR("Music Assistant"));
        case kAudioObjectPropertyOwnedObjects:
        case kAudioPlugInPropertyDeviceList: return ObjectList(value, kDevice);
        // GetPropertyData looks at the UID.
        case kAudioPlugInPropertyTranslateUIDToDevice: return Number(value, kAudioObjectUnknown);
        default: return false;
    }
}

static Boolean DeviceValue(AudioObjectPropertySelector selector, Boolean input, Value *value) {
    switch (selector) {
        case kAudioObjectPropertyBaseClass: return Number(value, kAudioObjectClassID);
        case kAudioObjectPropertyClass: return Number(value, kAudioDeviceClassID);
        case kAudioObjectPropertyOwner: return Number(value, kPlugIn);
        case kAudioObjectPropertyName: return String(value, gName);
        case kAudioObjectPropertyManufacturer: return String(value, CFSTR("Music Assistant"));
        case kAudioDevicePropertyDeviceUID: return String(value, gUID);
        case kAudioDevicePropertyModelUID: return String(value, CFSTR("io.music-assistant.system-audio-output"));
        // The registration fails with a type that is not a remote one.
        case kAudioDevicePropertyTransportType: return Number(value, kAudioDeviceTransportTypeRemoteStreaming);
        case kAudioDevicePropertyRelatedDevices: return ObjectList(value, kDevice);
        case kAudioDevicePropertyClockDomain: return Number(value, 0);
        case kAudioDevicePropertyDeviceIsAlive: return Number(value, 1);
        case kAudioDevicePropertyDeviceIsRunning: return Number(value, atomic_load(&gRunning));
        // Only the route picker selects the device. As a default device it would also get the
        // audio of sessions that start on another route.
        case kAudioDevicePropertyDeviceCanBeDefaultDevice:
        case kAudioDevicePropertyDeviceCanBeDefaultSystemDevice: return Number(value, 0);
        case kAudioDevicePropertyLatency: return Number(value, input ? 0 : gLatencyFrames);
        case kAudioDevicePropertySafetyOffset: return Number(value, SAFETY_OFFSET);
        case kAudioDevicePropertyIsHidden: return Number(value, 0);
        case kAudioDevicePropertyZeroTimeStampPeriod: return Number(value, ZERO_TIMESTAMP_PERIOD);
        case kAudioObjectPropertyOwnedObjects:
        case kAudioDevicePropertyStreams: return ObjectList(value, input ? kAudioObjectUnknown : kStream);
        case kAudioObjectPropertyControlList: return ObjectList(value, kAudioObjectUnknown);
        case kAudioDevicePropertyNominalSampleRate:
            value->size = sizeof(Float64);
            value->as.rate = SAMPLE_RATE;
            return true;
        case kAudioDevicePropertyAvailableNominalSampleRates:
            value->isList = true;
            value->size = sizeof(AudioValueRange);
            value->as.range = (AudioValueRange){SAMPLE_RATE, SAMPLE_RATE};
            return true;
        case kAudioDevicePropertyPreferredChannelsForStereo:
            value->size = sizeof(value->as.pair);
            value->as.pair[0] = 1;
            value->as.pair[1] = 2;
            return true;
        case kStreamConfiguration:
            value->size = offsetof(AudioBufferList, mBuffers) + (input ? 0 : sizeof(AudioBuffer));
            value->as.buffers.mNumberBuffers = input ? 0 : 1;
            value->as.buffers.mBuffers[0] = (AudioBuffer){.mNumberChannels = CHANNELS};
            return true;
        case kPreferredChannelLayout:
            value->size = offsetof(AudioChannelLayout, mChannelDescriptions);
            value->as.layout.mChannelLayoutTag = kAudioChannelLayoutTag_Stereo;
            return true;
        default: return false;
    }
}

static Boolean StreamValue(AudioObjectPropertySelector selector, Value *value) {
    switch (selector) {
        case kAudioObjectPropertyBaseClass: return Number(value, kAudioObjectClassID);
        case kAudioObjectPropertyClass: return Number(value, kAudioStreamClassID);
        case kAudioObjectPropertyOwner: return Number(value, kDevice);
        case kAudioStreamPropertyIsActive: return Number(value, 1);
        case kAudioStreamPropertyDirection: return Number(value, 0); // Output.
        case kAudioStreamPropertyTerminalType: return Number(value, kAudioStreamTerminalTypeSpeaker);
        case kAudioStreamPropertyStartingChannel: return Number(value, 1);
        case kAudioStreamPropertyLatency: return Number(value, 0);
        case kAudioStreamPropertyVirtualFormat:
        case kAudioStreamPropertyPhysicalFormat:
            value->size = sizeof(AudioStreamBasicDescription);
            value->as.format = Format();
            return true;
        case kAudioStreamPropertyAvailableVirtualFormats:
        case kAudioStreamPropertyAvailablePhysicalFormats:
            value->isList = true;
            value->size = sizeof(AudioStreamRangedDescription);
            value->as.rangedFormat = (AudioStreamRangedDescription){Format(), {SAMPLE_RATE, SAMPLE_RATE}};
            return true;
        default: return false;
    }
}

static Boolean GetValue(AudioObjectID object, const AudioObjectPropertyAddress *address, Value *value) {
    memset(value, 0, sizeof(*value));
    switch (object) {
        case kPlugIn: return PlugInValue(address->mSelector, value);
        case kDevice: return DeviceValue(address->mSelector, address->mScope == kAudioObjectPropertyScopeInput, value);
        case kStream: return StreamValue(address->mSelector, value);
        default: return false;
    }
}

static Boolean HasProperty(AudioServerPlugInDriverRef driver, AudioObjectID object, pid_t client,
                           const AudioObjectPropertyAddress *address) {
    Value value;
    return address && GetValue(object, address, &value);
}

static OSStatus GetPropertyDataSize(AudioServerPlugInDriverRef driver, AudioObjectID object, pid_t client,
                                    const AudioObjectPropertyAddress *address, UInt32 qualifierSize,
                                    const void *qualifier, UInt32 *outSize) {
    Value value;
    if (!address || !outSize) return kAudioHardwareIllegalOperationError;
    if (!GetValue(object, address, &value)) return kAudioHardwareUnknownPropertyError;
    *outSize = value.size;
    return noErr;
}

static OSStatus GetPropertyData(AudioServerPlugInDriverRef driver, AudioObjectID object, pid_t client,
                                const AudioObjectPropertyAddress *address, UInt32 qualifierSize,
                                const void *qualifier, UInt32 size, UInt32 *outSize, void *outData) {
    Value value;
    if (!address || !outSize || !outData) return kAudioHardwareIllegalOperationError;
    if (!GetValue(object, address, &value)) return kAudioHardwareUnknownPropertyError;
    if (object == kPlugIn && address->mSelector == kAudioPlugInPropertyTranslateUIDToDevice) {
        if (qualifierSize != sizeof(CFStringRef) || !qualifier) return kAudioHardwareBadPropertySizeError;
        CFStringRef uid = *(const CFStringRef *)qualifier;
        if (uid && gUID && CFEqual(uid, gUID)) value.as.number = kDevice;
    }
    if (size < value.size) {
        if (!value.isList) return kAudioHardwareBadPropertySizeError;
        value.size = 0; // Each list has one element at most.
    }
    if (value.isString) CFRetain(value.as.string);
    memcpy(outData, &value.as, value.size);
    *outSize = value.size;
    return noErr;
}

static Boolean IsSampleRate(AudioObjectID object, const AudioObjectPropertyAddress *address) {
    return object == kDevice && address->mSelector == kAudioDevicePropertyNominalSampleRate;
}

static Boolean IsStreamActivation(AudioObjectID object, const AudioObjectPropertyAddress *address) {
    return object == kStream && address->mSelector == kAudioStreamPropertyIsActive;
}

static OSStatus IsPropertySettable(AudioServerPlugInDriverRef driver, AudioObjectID object, pid_t client,
                                   const AudioObjectPropertyAddress *address, Boolean *outSettable) {
    if (!address || !outSettable) return kAudioHardwareIllegalOperationError;
    *outSettable = IsSampleRate(object, address) || IsStreamActivation(object, address);
    return noErr;
}

/// The device has one rate and one stream that is always active. So it accepts the values that it
/// has already: the host does not start IO after an error here.
static OSStatus SetPropertyData(AudioServerPlugInDriverRef driver, AudioObjectID object, pid_t client,
                                const AudioObjectPropertyAddress *address, UInt32 qualifierSize,
                                const void *qualifier, UInt32 size, const void *data) {
    if (!address) return kAudioHardwareIllegalOperationError;
    if (IsStreamActivation(object, address)) return noErr;
    if (!IsSampleRate(object, address)) return kAudioHardwareUnknownPropertyError;
    if (!data || size < sizeof(Float64)) return kAudioHardwareBadPropertySizeError;
    return *(const Float64 *)data == SAMPLE_RATE ? noErr : kAudioHardwareIllegalOperationError;
}

// MARK: - IO

static OSStatus StartIO(AudioServerPlugInDriverRef driver, AudioObjectID device, UInt32 client) {
    if (device != kDevice) return kAudioHardwareBadObjectError;
    atomic_store(&gAnchorHostTime, 0);
    atomic_store(&gPeriods, 0);
    atomic_fetch_add(&gTimelineSeed, 1);
    atomic_store(&gRunning, true);
    os_log(Log(), "IO started");
    return noErr;
}

static OSStatus StopIO(AudioServerPlugInDriverRef driver, AudioObjectID device, UInt32 client) {
    if (device != kDevice) return kAudioHardwareBadObjectError;
    atomic_store(&gRunning, false);
    os_log(Log(), "IO stopped");
    return noErr;
}

/// Realtime thread. The device has no hardware, so its clock is the clock of the phone.
static OSStatus GetZeroTimeStamp(AudioServerPlugInDriverRef driver, AudioObjectID device, UInt32 client,
                                 Float64 *outSampleTime, UInt64 *outHostTime, UInt64 *outSeed) {
    if (device != kDevice) return kAudioHardwareBadObjectError;
    static mach_timebase_info_data_t timebase;
    if (timebase.denom == 0) mach_timebase_info(&timebase);
    const Float64 ticksPerPeriod = ZERO_TIMESTAMP_PERIOD * 1e9 / SAMPLE_RATE * timebase.denom / timebase.numer;

    UInt64 now = mach_absolute_time();
    UInt64 anchor = atomic_load(&gAnchorHostTime);
    if (anchor == 0) {
        anchor = now;
        atomic_store(&gAnchorHostTime, anchor);
    }
    UInt64 periods = atomic_load(&gPeriods);
    if (anchor + (UInt64)((periods + 1) * ticksPerPeriod) <= now) atomic_store(&gPeriods, ++periods);

    *outSampleTime = (Float64)(periods * ZERO_TIMESTAMP_PERIOD);
    *outHostTime = anchor + (UInt64)(periods * ticksPerPeriod);
    *outSeed = atomic_load(&gTimelineSeed);
    return noErr;
}

/// The host mixes the apps. The device takes the final mix only.
static OSStatus WillDoIOOperation(AudioServerPlugInDriverRef driver, AudioObjectID device, UInt32 client,
                                  UInt32 operation, Boolean *outWillDo, Boolean *outWillDoInPlace) {
    if (device != kDevice) return kAudioHardwareBadObjectError;
    if (outWillDo) *outWillDo = operation == kAudioServerPlugInIOOperationWriteMix;
    if (outWillDoInPlace) *outWillDoInPlace = true;
    return noErr;
}

static OSStatus BeginOrEndIOOperation(AudioServerPlugInDriverRef driver, AudioObjectID device, UInt32 client,
                                      UInt32 operation, UInt32 frames, const AudioServerPlugInIOCycleInfo *cycle) {
    return noErr;
}

/// Realtime thread: no lock, no allocation.
static OSStatus DoIOOperation(AudioServerPlugInDriverRef driver, AudioObjectID device, AudioObjectID stream,
                              UInt32 client, UInt32 operation, UInt32 frames,
                              const AudioServerPlugInIOCycleInfo *cycle, void *mainBuffer, void *secondaryBuffer) {
    if (device != kDevice) return kAudioHardwareBadObjectError;
    if (operation != kAudioServerPlugInIOOperationWriteMix || !mainBuffer || !cycle) return noErr;
    AudioRingRef ring = atomic_load_explicit(&gRing, memory_order_acquire);
    if (ring) AudioRingWrite(ring, mainBuffer, frames, cycle->mOutputTime.mHostTime);
    return noErr;
}

// MARK: - Life of the driver

static HRESULT QueryInterface(void *driver, REFIID uuid, LPVOID *outInterface) {
    if (driver != gDriver || !outInterface) return kAudioHardwareBadObjectError;
    CFUUIDRef wanted = CFUUIDCreateFromUUIDBytes(NULL, uuid);
    Boolean known = CFEqual(wanted, IUnknownUUID) || CFEqual(wanted, kAudioServerPlugInDriverInterfaceUUID);
    CFRelease(wanted);
    if (!known) return E_NOINTERFACE;
    atomic_fetch_add(&gRefCount, 1);
    *outInterface = gDriver;
    return S_OK;
}

static ULONG AddRef(void *driver) { return atomic_fetch_add(&gRefCount, 1) + 1; }

/// The driver is static, so the count frees nothing.
static ULONG Release(void *driver) { return atomic_fetch_sub(&gRefCount, 1) - 1; }

static OSStatus Initialize(AudioServerPlugInDriverRef driver, AudioServerPlugInHostRef host) { return noErr; }

static OSStatus CreateDevice(AudioServerPlugInDriverRef driver, CFDictionaryRef description,
                             const AudioServerPlugInClientInfo *client, AudioObjectID *outDevice) {
    return kAudioHardwareUnsupportedOperationError;
}

static OSStatus DestroyDevice(AudioServerPlugInDriverRef driver, AudioObjectID device) {
    return kAudioHardwareUnsupportedOperationError;
}

static OSStatus AddOrRemoveDeviceClient(AudioServerPlugInDriverRef driver, AudioObjectID device,
                                        const AudioServerPlugInClientInfo *client) {
    return device == kDevice ? noErr : kAudioHardwareBadObjectError;
}

/// The device never asks for a change.
static OSStatus DeviceConfigurationChange(AudioServerPlugInDriverRef driver, AudioObjectID device,
                                          UInt64 action, void *info) {
    return noErr;
}

static AudioServerPlugInDriverInterface gInterface = {
    .QueryInterface = QueryInterface,
    .AddRef = AddRef,
    .Release = Release,
    .Initialize = Initialize,
    .CreateDevice = CreateDevice,
    .DestroyDevice = DestroyDevice,
    .AddDeviceClient = AddOrRemoveDeviceClient,
    .RemoveDeviceClient = AddOrRemoveDeviceClient,
    .PerformDeviceConfigurationChange = DeviceConfigurationChange,
    .AbortDeviceConfigurationChange = DeviceConfigurationChange,
    .HasProperty = HasProperty,
    .IsPropertySettable = IsPropertySettable,
    .GetPropertyDataSize = GetPropertyDataSize,
    .GetPropertyData = GetPropertyData,
    .SetPropertyData = SetPropertyData,
    .StartIO = StartIO,
    .StopIO = StopIO,
    .GetZeroTimeStamp = GetZeroTimeStamp,
    .WillDoIOOperation = WillDoIOOperation,
    .BeginIOOperation = BeginOrEndIOOperation,
    .DoIOOperation = DoIOOperation,
    .EndIOOperation = BeginOrEndIOOperation,
};

OSStatus RemoteAudioDevicePublish(CFStringRef uid, CFStringRef name, uint32_t latencyFrames) {
    // The audio server can still read the strings of the last player, so they are not released.
    gUID = CFStringCreateCopy(NULL, uid);
    gName = CFStringCreateCopy(NULL, name);
    gLatencyFrames = latencyFrames;
    OSStatus status = AudioServerPlugInRegisterMediaDeviceExtension(gDriver, ^{
        os_log_error(Log(), "Lost the audio server");
    });
    os_log(Log(), "Published, status %d", (int)status);
    return status;
}

void RemoteAudioDeviceSetRing(AudioRingRef ring) {
    atomic_store_explicit(&gRing, ring, memory_order_release);
}
