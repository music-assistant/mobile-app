rootProject.name = "MusicAssistantClient"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

include(":composeApp")
include(":androidApp")
include(":shared-icons")
include(":nav")
include(":ui-utils")
include(":settings-ui")
include(":room-correction")

// The phone-to-watch wire format. Pure Kotlin, consumed by :composeApp so the phone can hand
// its server and token to the watch apps. The watch apps live on their own branches and add
// their own includes there: the Wear OS app (:wearApp) with its :watchShared data layer
// ("Add Wear OS companion app (Android-only)" #1459), and the watchOS app (:watchApp).
include(":watch-contract")

include(":sendspin-kmp")

// The Music Assistant client layer (session, requests, server DTOs), extracted from
// :composeApp. UI-, Compose- and Koin-free, so the phone app and the watch can share one
// implementation of the protocol instead of maintaining two.
include(":client")

// The Kotlin side of the iOS media device extension, which offers the players in the AirPlay
// menu. iOS only.
include(":system-audio-output")
