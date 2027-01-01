import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    explicitApi()

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    android {
        namespace = "io.music_assistant.client.roomcorrection"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        // The tests link in ktor-client-webrtc through :client. Mirrors the block in client/build.gradle.kts.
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
        androidMain.dependencies {
            implementation(libs.koin.android)
        }

        commonMain.dependencies {
            // Public API types: OverflowMenuEntry.
            api(project(":ui-utils"))
            implementation(project(":client"))

            // Public API types: @Composable.
            api(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.material)
            implementation(libs.material.icons.core)
            implementation(libs.material.icons.extended)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.lifecycle.runtime.compose)
            // Brings navigationevent-compose, as in composeApp.
            implementation(libs.androidx.navigation3.ui)

            // Public API types: Flow, StateFlow.
            api(libs.kotlinx.coroutines.core)
            // Brings kotlinx-serialization-json, as in the other modules.
            implementation(libs.ktor.client.json)
            implementation(libs.kermit)

            // Public API types: Module.
            api(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.turbine)
        }
    }
}

dependencies {
    add("androidHostTestImplementation", libs.kotlin.test)
    add("androidHostTestImplementation", libs.junit)
}
