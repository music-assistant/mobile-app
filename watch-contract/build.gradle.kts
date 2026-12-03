import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The phone-to-watch wire format, shared by the phone app (:composeApp) and the Wear OS app
// (:wearApp) so the two sides cannot drift. Deliberately pure Kotlin: no Compose, no Koin and
// no Android or platform dependencies, so the watch APK that consumes it carries nothing else.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    android {
        namespace = "io.music_assistant.client.watchlink"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    // :composeApp consumes this as a project dependency, so its code is linked into the app's own
    // Kotlin framework. We deliberately expose no framework of our own: a second static Kotlin
    // framework in the iOS app duplicates the runtime and is a problem we do not need.
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
    }
}
