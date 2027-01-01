import AppIntents

/// Siri phrases that work with no setup. Play Media and Open Page need a value that a user does
/// not speak, so they are in the Shortcuts app only.
struct MusicAssistantShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: ControlPlaybackIntent(command: .playPause),
            phrases: ["Play or pause \(.applicationName)"],
            shortTitle: "Play or Pause",
            systemImageName: "playpause.fill"
        )
        AppShortcut(
            intent: ControlPlaybackIntent(command: .next),
            phrases: ["Next track in \(.applicationName)", "Skip in \(.applicationName)"],
            shortTitle: "Next Track",
            systemImageName: "forward.fill"
        )
        AppShortcut(
            intent: ControlPlaybackIntent(command: .previous),
            phrases: ["Previous track in \(.applicationName)"],
            shortTitle: "Previous Track",
            systemImageName: "backward.fill"
        )
    }
}
