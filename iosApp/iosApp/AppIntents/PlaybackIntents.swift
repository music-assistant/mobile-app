import AppIntents
import ComposeApp

/// Plays a media item, like a play deep link. Runs without opening the app.
struct PlayMediaIntent: AudioPlaybackIntent {
    static let title: LocalizedStringResource = "Play Media"
    static let description = IntentDescription(
        "Plays a Music Assistant media item. Use a media URI, such as library://radio/12, or a link from Copy play link. Without a player, the selected player plays it."
    )

    @Parameter(title: "Media")
    var media: String

    @Parameter(title: "Player")
    var player: PlayerEntity?

    @Parameter(title: "Mode")
    var mode: QueueMode?

    static var parameterSummary: some ParameterSummary {
        Summary("Play \(\.$media) on \(\.$player)") {
            \.$mode
        }
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        try await AppIntentsBridge.play(media: media, player: player?.id, option: mode?.queueOption)
        return .result()
    }
}

/// Sends a transport command to a player. Runs without opening the app.
struct ControlPlaybackIntent: AudioPlaybackIntent {
    static let title: LocalizedStringResource = "Control Playback"
    static let description = IntentDescription(
        "Sends a playback command to a Music Assistant player. Without a player, the command goes to the selected player."
    )

    @Parameter(title: "Command")
    var command: PlaybackCommand

    @Parameter(title: "Player")
    var player: PlayerEntity?

    init() {}

    init(command: PlaybackCommand) {
        self.command = command
    }

    static var parameterSummary: some ParameterSummary {
        Summary("\(\.$command) on \(\.$player)")
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        try await AppIntentsBridge.control(player: player?.id, command: command.kotlinCommand)
        return .result()
    }
}

/// Opens a page of the app, like a page deep link.
struct OpenPageIntent: AppIntent {
    static let title: LocalizedStringResource = "Open Page"
    static let description = IntentDescription(
        "Opens a page of Music Assistant. With a player, it also selects that player."
    )
    static let openAppWhenRun = true

    @Parameter(title: "Page")
    var page: AppPage

    @Parameter(title: "Player")
    var player: PlayerEntity?

    static var parameterSummary: some ParameterSummary {
        Summary("Open \(\.$page)") {
            \.$player
        }
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        AppIntentsBridge.open(route: page.rawValue, player: player?.id)
        return .result()
    }
}

/// The queue options, with the labels of the app menus.
enum QueueMode: String, AppEnum {
    case playNow, addNextAndPlay, addNext, addNextAndReplace, addToQueue

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Mode"
    static let caseDisplayRepresentations: [QueueMode: DisplayRepresentation] = [
        .playNow: "Play now",
        .addNextAndPlay: "Add next and play",
        .addNext: "Add next",
        .addNextAndReplace: "Add next and replace the rest",
        .addToQueue: "Add to queue",
    ]

    var queueOption: QueueOption {
        switch self {
        case .playNow: return .replace
        case .addNextAndPlay: return .play
        case .addNext: return .next
        case .addNextAndReplace: return .replaceNext
        case .addToQueue: return .add
        }
    }
}

enum PlaybackCommand: String, AppEnum {
    case playPause, play, pause, stop, next, previous

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Command"
    static let caseDisplayRepresentations: [PlaybackCommand: DisplayRepresentation] = [
        .playPause: "Play or pause",
        .play: "Play",
        .pause: "Pause",
        .stop: "Stop",
        .next: "Next track",
        .previous: "Previous track",
    ]

    var kotlinCommand: IntentPlayerCommand {
        switch self {
        case .playPause: return .playPause
        case .play: return .play
        case .pause: return .pause
        case .stop: return .stop
        case .next: return .next
        case .previous: return .previous
        }
    }
}

/// The pages of the deep-link contract. The raw value is the route.
enum AppPage: String, AppEnum {
    case home, library, search, players

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Page"
    static let caseDisplayRepresentations: [AppPage: DisplayRepresentation] = [
        .home: "Home",
        .library: "Library",
        .search: "Search",
        .players: "Players",
    ]
}
