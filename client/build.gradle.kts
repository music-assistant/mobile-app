import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidMultiplatformLibrary)
}

// The Music Assistant client layer: the connection session, the request surface and the
// server DTOs, extracted from :composeApp. It carries no Compose, no Koin and no UI, so both
// the phone app (:composeApp) and the watch data layer can depend on one implementation of
// the protocol. Android + iOS targets, host-tested on the JVM.
kotlin {
    android {
        namespace = "io.music_assistant.client.core"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        withHostTest {}
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            // WireVersion, named by the server-capability helper sendspinWireFor.
            implementation(project(":sendspin-kmp"))
            // Public API types: StateFlow / Flow (session state, events), HttpClient
            // (HttpClientFactory) and WebRtcClient (service-client constructor).
            api(libs.kotlinx.coroutines.core)
            api(libs.ktor.client.core)
            api(libs.ktor.client.webrtc)
            implementation(libs.ktor.client.websockets)
            // Not used as a WebSocket content converter here; it brings kotlinx-serialization-json
            // as an api dependency, which is how every other module in this build gets it.
            implementation(libs.ktor.client.json)
            implementation(libs.kotlinx.atomicfu)
            implementation(libs.kermit)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            // MockEngine, for the transport/HTTP-proxy tests.
            implementation(libs.ktor.client.mock)
        }

        androidMain.dependencies {
            // OkHttp engine + mTLS socket factory for AndroidHttpClientFactory.
            implementation(libs.ktor.client.okhttp)
        }

        iosMain.dependencies {
            // Darwin engine for IosHttpClientFactory.
            implementation(libs.ktor.client.darwin)
        }
    }
}
