import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable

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

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        // The iOS tests link in ktor-client-webrtc, whose cinterop references the native
        // WebRTC.framework, so the test executable needs the framework slice on its search
        // path to link and a copy beside the binary so the simulator can load it at launch.
        // Mirrors the block in composeApp/build.gradle.kts.
        val webRtcSlice = if (iosTarget.name == "iosSimulatorArm64") {
            "ios-arm64_x86_64-simulator"
        } else {
            "ios-arm64"
        }
        iosTarget.binaries.withType<TestExecutable>().configureEach {
            linkerOpts("-F${project.rootDir}/iosApp/Frameworks/WebRTC.xcframework/$webRtcSlice")
        }

        val copyWebRtcForTests = tasks.register<Copy>("copyWebRtcFor${iosTarget.name.replaceFirstChar { it.uppercase() }}Tests") {
            description = "Copies the WebRTC framework slice for ${iosTarget.name} into the test build dir so the simulator can load it."
            from("${project.rootDir}/iosApp/Frameworks/WebRTC.xcframework/$webRtcSlice/WebRTC.framework")
            into(layout.buildDirectory.dir("bin/${iosTarget.name}/debugTest/Frameworks/WebRTC.framework"))
        }
        tasks.matching { it.name == "${iosTarget.name}Test" }.configureEach {
            dependsOn(copyWebRtcForTests)
        }
    }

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
