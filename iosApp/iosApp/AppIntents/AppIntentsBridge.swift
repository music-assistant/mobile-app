import AppIntents
import ComposeApp

/// A Music Assistant player that a shortcut can name. The id of the built-in player is
/// `local`, because its player id is different on each install.
struct PlayerEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Player"
    static let defaultQuery = PlayerQuery()

    let id: String
    let name: String

    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(name)") }
}

struct PlayerQuery: EntityQuery {
    /// Resolves the saved players of a shortcut without waiting for the session: the intent
    /// waits for it when it runs. A player that is not listed now keeps its id as its name.
    func entities(for identifiers: [PlayerEntity.ID]) async throws -> [PlayerEntity] {
        let known = await AppIntentsBridge.players(waitForSession: false)
        return identifiers.map { id in known.first { $0.id == id } ?? PlayerEntity(id: id, name: id) }
    }

    func suggestedEntities() async throws -> [PlayerEntity] {
        await AppIntentsBridge.players(waitForSession: true)
    }
}

/// The failures that Shortcuts shows to the user.
enum MusicAssistantIntentError: Error, CustomLocalizedStringResourceConvertible {
    case notConnected
    case noPlayerSelected
    case playerNotFound
    case invalidMedia
    case rejected

    var localizedStringResource: LocalizedStringResource {
        switch self {
        case .notConnected: return "Music Assistant is not connected to a server."
        case .noPlayerSelected: return "No player is selected. Choose a player in the shortcut."
        case .playerNotFound: return "Music Assistant did not find the player."
        case .rejected: return "The player did not accept the command."
        case .invalidMedia: return "Use a media URI, such as library://radio/12, or a play link."
        }
    }
}

/// Swift side of `AppIntentsHelper`. The Kotlin completions arrive on the main thread.
@MainActor
enum AppIntentsBridge {
    static func players(waitForSession: Bool) async -> [PlayerEntity] {
        guard KmpState.isReady else { return [] }
        return await withCheckedContinuation { continuation in
            AppIntentsHelper.shared.players(waitForSession: waitForSession) { players in
                continuation.resume(returning: players.map { PlayerEntity(id: $0.id, name: $0.name) })
            }
        }
    }

    static func play(media: String, player: String?, option: QueueOption?) async throws {
        guard KmpState.isReady else { throw MusicAssistantIntentError.notConnected }
        let outcome = await withCheckedContinuation { continuation in
            AppIntentsHelper.shared.play(media: media, player: player, option: option) {
                continuation.resume(returning: $0)
            }
        }
        try check(outcome)
    }

    static func control(player: String?, command: IntentPlayerCommand) async throws {
        guard KmpState.isReady else { throw MusicAssistantIntentError.notConnected }
        let outcome = await withCheckedContinuation { continuation in
            AppIntentsHelper.shared.control(player: player, command: command) {
                continuation.resume(returning: $0)
            }
        }
        try check(outcome)
    }

    /// Opens a page through the deep-link bus, like a
    /// `musicassistant://app/<route>[?player=<player>]` link.
    static func open(route: String, player: String?) {
        guard KmpState.isReady else { return }
        // `.urlQueryAllowed` keeps "&" and "+", and the link parser reads them as a separator and a space.
        let query = player?.addingPercentEncoding(withAllowedCharacters: .alphanumerics).map { "?player=\($0)" } ?? ""
        KmpHelper.shared.handleDeepLink(urlString: "musicassistant://app/\(route)\(query)")
    }

    private static func check(_ outcome: IntentOutcome) throws {
        switch outcome {
        case .done: return
        case .notConnected: throw MusicAssistantIntentError.notConnected
        case .noPlayerSelected: throw MusicAssistantIntentError.noPlayerSelected
        case .playerNotFound: throw MusicAssistantIntentError.playerNotFound
        case .invalidMedia: throw MusicAssistantIntentError.invalidMedia
        case .rejected: throw MusicAssistantIntentError.rejected
        default: throw MusicAssistantIntentError.notConnected
        }
    }
}
