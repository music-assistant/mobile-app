import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    // Android only: the Wear OS app (:wearApp) shares this module's data layer (session,
    // repository, DTOs, models). It is a separate module, not part of :wearApp, so the data
    // layer carries no Compose or Android UI and is unit-tested on the JVM host.
    android {
        namespace = "io.music_assistant.client.watch"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        // Runs commonTest (MaSession, MaRepository, WatchModels, WatchServerConfig) on the JVM host.
        withHostTest {}
    }

    sourceSets {
        commonMain {
            dependencies {
                // The shared Music Assistant client layer: the server DTOs, the JSON config and
                // the image-proxy URL builders, so the watch speaks one wire format with the phone
                // instead of its own slim copy. The session and the repository stay watch-specific.
                implementation(project(":client"))
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.websockets)
                // Not used as a WebSocket content converter — the session frames its own
                // JSON. It is here because it brings kotlinx-serialization-json as an api
                // dependency, which is how every other module in this build gets it.
                implementation(libs.ktor.client.json)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kermit)
            }
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }

        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
    }
}
