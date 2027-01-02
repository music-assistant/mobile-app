package io.music_assistant.client.wear.data

import io.music_assistant.client.watch.data.WatchNowPlaying
import io.music_assistant.client.watch.data.WatchPlayer
import io.music_assistant.client.watch.data.WatchQueueItem
import io.music_assistant.client.watch.data.WatchQueueState
import io.music_assistant.client.watch.data.WatchServerConfig
import io.music_assistant.client.watch.data.MaRepository as SharedMaRepository
import io.music_assistant.client.watch.data.MaSession as SharedMaSession

/**
 * The Wear UI's data layer lives in `:watchShared` ([io.music_assistant.client.watch]), where the
 * types carry `Watch*` names; these aliases let the Wear UI read them in Wear terms.
 *
 * `PhoneLink` and `SessionState` have no alias on purpose: a typealias cannot reach a type's nested
 * members (Kotlin KT-13231), and those two are pattern-matched on their nested cases, so the few
 * files that do import `io.music_assistant.client.watch.data.{PhoneLink,SessionState}` directly.
 */
typealias WearPlayer = WatchPlayer
typealias WearQueueItem = WatchQueueItem
typealias NowPlaying = WatchNowPlaying
typealias QueueItemsState = WatchQueueState
typealias WearServerConfig = WatchServerConfig
typealias MaSession = SharedMaSession
typealias MaRepository = SharedMaRepository
