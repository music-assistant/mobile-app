import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable

// The Kotlin side of the iOS media device extension (iosApp/SystemAudioOutput): it streams the
// system audio to the server and drives the players. The app uses the module too, to give the
// extension its server (AudioOutputStore).
//
// The extension is a process of its own and cannot load the app binary, so it needs a framework
// of its own. The app never links that framework: it gets this module through ComposeApp. So
// there is one Kotlin runtime in each process.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "SystemAudioOutputKit"
            isStatic = true
            binaryOption("bundleId", "io.music_assistant.client.audiooutput")
        }

        // The tests link in :client and so WebRTC.framework. See client/build.gradle.kts.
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
        iosMain.dependencies {
            api(projects.sendspinKmp)
            implementation(projects.client)
            implementation(libs.ktor.client.darwin)
            implementation(libs.settings.multiplatform)
            implementation(libs.kermit)
        }

        iosTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.settings.multiplatform.test)
        }
    }
}
