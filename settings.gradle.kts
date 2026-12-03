rootProject.name = "MusicAssistantClient"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev") {
            mavenContent {
                includeGroupAndSubgroups("org.jetbrains")
            }
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev") {
            mavenContent {
                includeGroupAndSubgroups("org.jetbrains")
            }
        }
    }
}

include(":composeApp")
include(":androidApp")
include(":shared-icons")
include(":nav")
include(":ui-utils")
include(":settings-ui")

// The phone-to-watch wire format. Pure Kotlin, consumed by :composeApp so the phone can hand
// its server and token to the watch apps. The watch apps live on their own branches and add
// their own includes there: the Wear OS app (:wearApp) with its :watchShared data layer
// ("Add Wear OS companion app (Android-only)" #1459), and the watchOS app (:watchApp).
include(":watch-contract")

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
