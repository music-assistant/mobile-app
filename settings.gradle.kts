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

// The phone-to-watch wire format. Pure Kotlin, shared by :composeApp and :wearApp so the
// Wear app does not have to depend on the whole phone module to speak the link protocol.
// The watchOS app (:watchApp) lives on its own branch and adds its own include there.
include(":watch-contract")

include(":sendspin-kmp")
include(":wearApp")

// The watch MA client data layer (session, repository, DTOs, models), shared by :wearApp.
// A separate module so the data layer carries no Compose or Android UI and is host-tested.
include(":watchShared")
