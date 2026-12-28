//  Offers the Music Assistant players in the AirPlay menu (iOS 27+).
//
//  iOS runs this media device extension while the menu is open and while a player is selected.
//  It sends the audio of the whole phone to the server. SystemAudioOutputKit (the Kotlin module
//  :system-audio-output) talks to the server.
//
//  Based on satomasahiro2005/ios27-media-device-passthrough (MIT-0).

import CryptoKit
import ExtensionFoundation
import Foundation
import MediaDevice
import Network
import SystemAudioOutputKit
import UniformTypeIdentifiers
import os

private let logger = Logger(subsystem: "io.music-assistant.system-audio-output", category: "extension")

@main
@available(iOS 27.0, *)
final class SystemAudioOutputExtension: MediaDeviceExtension, RealtimeSampleHandling {
    /// The time from the output of a sample until the user hears it: 1 s at 48 kHz. The server does
    /// not report it (https://github.com/Sendspin/spec/issues/420). Three starts through server
    /// 2.11.1 to one player gave 977 to 1031 ms.
    private static let latencyFrames: UInt32 = 48_000
    /// iOS sets a volume of its own on an activation. A new route must not change the loudness.
    private static let volumeGuard: Duration = .milliseconds(1_500)
    /// A switch deactivates one player and then activates the next one. The stream lives on meanwhile.
    private static let switchTime: Duration = .seconds(1)
    private static let goodbyeSeconds = 1.5
    private static let storeCheckInterval: Duration = .seconds(1)

    /// `media-device-protocol.<bundle id of the app>`, as in the entitlement and in the Info.plist.
    private static func info(_ key: String) -> String {
        Bundle.main.object(forInfoDictionaryKey: key) as? String ?? ""
    }

    var protocolType: UTType { UTType(exportedAs: Self.info("MAMediaDeviceProtocol")) }
    var supportsSimultaneousSessions: Bool { false }
    lazy var routingManager: MediaDeviceRoutingManager = .routingManager(for: self)

    /// What the app and the extension share.
    private let store = AudioOutputStore.companion.keychain(accessGroup: info("MASharedKeychainGroup"))
    /// What the app wrote when `output` was made.
    private var server: AudioOutputServer?
    private var allowsGrouping = false
    /// Null while the feature is off, or while the app is not signed in to a server on a direct connection.
    private var output: AudioOutput?
    private var players: [Route] = []
    private var active: Set<UUID> = []
    private var activatedAt = ContinuousClock.now
    /// Looks for a change by the app while iOS searches for devices.
    private var discovery: Task<Void, Never>?
    /// The devices of the last menu. The first ones are from the process before this one.
    private lazy var announced: [MediaOutputDevice] = store.menu.map {
        Self.devices($0.players.map(Route.init), host: $0.host, port: $0.port)
    } ?? []
    /// iOS starts and stops the delivery for each player, but one stream has the audio of all.
    private var deliveries = 0
    private var shutdown: Task<Void, Never>?
    private let ring: AudioRingRef = AudioRingCreate(48_000)
    private var pump: AudioPump?

    required init() {
        // As in the app: the lines are readable in the system log of a debug build only.
        AudioOutput.companion.logTo { line in
            #if DEBUG
            logger.notice("\(line, privacy: .public)")
            #else
            logger.notice("\(line, privacy: .private)")
            #endif
        }
    }

    // MARK: Discovery

    func startDeviceDiscovery() {
        discovery?.cancel()
        discovery = Task {
            while (try? await Task.sleep(for: Self.storeCheckInterval)) != nil { refreshAfterChange() }
        }
        refresh(isNewDiscovery: true)
    }

    func stopDeviceDiscovery() {
        discovery?.cancel()
        discovery = nil
    }

    /// iOS can keep one discovery for several openings of the menu, and starts no other one after a
    /// sign-in or a sign-out in the app. The sandbox of the extension refuses Darwin notifications, so
    /// the extension looks for the change.
    private func refreshAfterChange() {
        guard active.isEmpty, shutdown == nil,
              store.server != server || store.allowsGrouping != allowsGrouping else { return }
        logger.notice("The app changed the server")
        refresh()
    }

    private func refresh(isNewDiscovery: Bool = false) {
        // While a switch is under way, the stream of the last player still uses the output.
        if active.isEmpty, shutdown == nil { connect() }
        announce(isNewDiscovery: isNewDiscovery)
        if output == nil { store.menu = nil }
        loadPlayers()
    }

    /// The process can live longer than the server that the app is connected to.
    private func connect() {
        output?.close()
        server = store.server
        allowsGrouping = store.allowsGrouping
        output = AudioOutput.companion.create(store: store)
        players = output?.knownPlayers().map(Route.init) ?? []
    }

    private func loadPlayers() {
        output?.loadPlayers { [weak self] found in
            guard let self, let found else { return }
            let routes = found.map(Route.init)
            // An active player stays in the list also when the server does not give it for a moment.
            players = routes + players.filter { old in self.active.contains(old.id) && !routes.contains { $0.id == old.id } }
            announce()
        }
    }

    /// iOS ignores an update of a device that it does not know from `foundDevice`.
    ///
    /// It starts each menu with the devices of the last one, from a cache of its own. It takes such a
    /// device out only if this discovery found it before it lost it. So a new discovery also finds the
    /// devices that are gone, for example all of them after a sign-out.
    private func announce(isNewDiscovery: Bool = false) {
        guard discovery != nil else { return }
        let devices = devices
        let current = Set(devices.map(\.id))
        let gone = announced.filter { !current.contains($0.id) }
        if isNewDiscovery { gone.forEach(routingManager.foundDevice) }
        gone.forEach(routingManager.lostDevice)
        let known = isNewDiscovery ? [] : Set(announced.map(\.id))
        devices.filter { !known.contains($0.id) }.forEach(routingManager.foundDevice)
        routingManager.updateDevices(devices)
        announced = devices
        logger.notice("\(devices.count) players in the menu, \(gone.count) taken out")
    }

    private var devices: [MediaOutputDevice] {
        guard let output else { return [] }
        return Self.devices(players, host: output.host, port: output.port, allowsGrouping: output.allowsGrouping)
    }

    private static func devices(
        _ routes: [Route], host: String, port: Int32, allowsGrouping: Bool = false
    ) -> [MediaOutputDevice] {
        // iOS checks that it can reach the endpoint, and drops the route if it cannot.
        guard let port = NWEndpoint.Port(rawValue: UInt16(clamping: port)) else { return [] }
        let endpoint = NWEndpoint.hostPort(host: NWEndpoint.Host(host), port: port)
        return routes.compactMap { route in
            MediaOutputDevice(
                id: route.id,
                displayName: route.displayName,
                capabilities: [.realtimeAudioStreaming],
                // With true, a tap on a second player always adds it, and never switches to it.
                canGroupWithCurrentlyActivatedDevices: allowsGrouping,
                deviceType: route.deviceType,
                volumeControl: route.volume == nil ? .none : .absolute,
                canMute: route.muted != nil,
                requiredNetworkEndpoints: [endpoint]
            )
        }
    }

    // MARK: Activation

    func activateDevice(
        _ device: MediaOutputDevice,
        session: MediaOutputSession,
        for deviceFeatures: MediaOutputDevice.Capabilities
    ) {
        if output == nil { connect() }
        guard let output, let route = players.first(where: { $0.id == device.id }) else {
            fail(device, session)
            return
        }
        logger.notice("Activate, \(self.active.count) active")
        let isSwitch = shutdown != nil
        shutdown?.cancel()
        shutdown = nil
        let isFirst = active.isEmpty
        activatedAt = .now
        active.insert(route.id)
        output.select(playerId: route.player.id)
        startPump(output)
        // One audio device has the sound for the whole group.
        if isFirst {
            let status = RemoteAudioDevicePublish(
                device.id.uuidString as CFString, device.displayName as CFString, Self.latencyFrames
            )
            guard status == noErr else {
                logger.error("Publish failed: \(status), switch \(isSwitch)")
                fail(device, session)
                active.remove(route.id)
                quit()
                return
            }
        }
        routingManager.activatedDevice(device, session: session)
    }

    private func fail(_ device: MediaOutputDevice, _ session: MediaOutputSession) {
        routingManager.failedToActivateDevice(device, session: session, error: MediaDeviceError(.connectionFailed))
    }

    func connectUsingPairingCode(_ pairingCode: String?, to device: MediaOutputDevice, session: MediaOutputSession) {
        routingManager.activatedDevice(device, session: session)
    }

    func deactivateDevice(_ device: MediaOutputDevice, session: MediaOutputSession) {
        logger.notice("Deactivate")
        active.remove(device.id)
        if let route = players.first(where: { $0.id == device.id }) { output?.deselect(playerId: route.player.id) }
        if active.isEmpty { quit() }
    }

    /// Ends the process after the last player. CoreAudio cannot take an audio device back, and iOS
    /// does not connect a second one from the same process.
    private func quit() {
        RemoteAudioDeviceSetRing(nil)
        shutdown?.cancel()
        shutdown = Task {
            guard (try? await Task.sleep(for: Self.switchTime)) != nil else { return }
            DispatchQueue.main.asyncAfter(deadline: .now() + Self.goodbyeSeconds) { exit(0) }
            pump?.stop()
            output?.stop { exit(0) }
        }
    }

    // MARK: Audio

    private func startPump(_ output: AudioOutput) {
        guard pump == nil else { return }
        pump = AudioPump(ring: ring) { bytes, count, hostMicros, isSilent in
            output.push(bytes: bytes, count: count, hostMicros: hostMicros, silent: isSilent)
        }
    }

    func startRealtimeSampleDelivery(session: MediaOutputSession) {
        deliveries += 1
        RemoteAudioDeviceSetRing(ring)
    }

    func stopRealtimeSampleDelivery(session: MediaOutputSession) {
        deliveries = max(deliveries - 1, 0)
        guard deliveries == 0 else { return }
        RemoteAudioDeviceSetRing(nil)
        logger.notice("Delivery stopped, \(AudioRingDroppedFrames(self.ring)) frames dropped")
    }

    // MARK: Volume

    func setVolume(_ volume: Float, for device: MediaOutputDevice) {
        guard active.contains(device.id), activatedAt.duration(to: .now) > Self.volumeGuard,
              let index = players.firstIndex(where: { $0.id == device.id }) else { return }
        let level = Int32((min(max(volume, 0), 1) * 100).rounded())
        players[index].volume = level
        output?.setVolume(playerId: players[index].player.id, volume: level)
        routingManager.volumeChanged(for: device)
    }

    func volume(for device: MediaOutputDevice) -> Float {
        Float(players.first { $0.id == device.id }?.volume ?? 100) / 100
    }

    func changeVolume(by increments: Int, for device: MediaOutputDevice) {
        setVolume(volume(for: device) + Float(increments) * 0.05, for: device)
    }

    func muteDevice(_ device: MediaOutputDevice) {
        guard let index = players.firstIndex(where: { $0.id == device.id }) else { return }
        let muted = !(players[index].muted ?? false)
        players[index].muted = muted
        output?.setMuted(playerId: players[index].player.id, muted: muted)
    }

    func isDeviceMuted(_ device: MediaOutputDevice) -> Bool {
        players.first { $0.id == device.id }?.muted ?? false
    }

    // MARK: Playback of a URL, which the extension does not offer. The protocol needs the functions.

    func startSession(_ session: MediaOutputSession, identifier: String?, url: URL) {
        routingManager.sessionFailed(session, error: MediaDeviceError(.sessionFailed))
    }

    func stopSession(_ session: MediaOutputSession) {}

    func sendData(_ data: Data, toApplication applicationIdentifier: String, session: MediaOutputSession) {}
}

/// One player in the menu.
@available(iOS 27.0, *)
private struct Route {
    let id: UUID
    let player: OutputPlayer
    /// 0 to 100. Nil if the player has no volume control.
    var volume: Int32?
    var muted: Bool?

    init(_ player: OutputPlayer) {
        self.player = player
        volume = player.volume?.int32Value
        muted = player.muted?.boolValue
        // iOS names a route by a UUID, and a player must have the same one each time.
        let hash = Array(SHA256.hash(data: Data("music-assistant:\(player.id)".utf8)))
        id = hash.withUnsafeBytes { UUID(uuid: $0.loadUnaligned(as: uuid_t.self)) }
    }

    /// iOS draws a group like one speaker, so the name tells it.
    var displayName: String {
        player.isGroup ? String(localized: "\(player.name) (group)") : player.name
    }

    /// iOS draws a route from a fixed list of types. This gives the nearest one to the icon in Music Assistant.
    var deviceType: MediaOutputDevice.DeviceType {
        switch player.icon {
        case "speakers": .hifiSpeakerTwo
        case "tv": .tv
        case "soundbar": .tvAndHifiSpeaker
        case "apple-tv": .tvAndMediabox
        case "cast": .mediaStick
        case "laptop": .laptopComputer
        case "mac", "monitor": .desktopComputer
        default: .hifiSpeaker
        }
    }
}
