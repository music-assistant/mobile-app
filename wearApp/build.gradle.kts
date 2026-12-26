import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

// Shared with the phone app and iOS through version.properties, so the watch never drifts
// behind a release. androidApp/build.gradle.kts reads the same file.
val appVersionName: String = providers
    .fileContents(rootProject.layout.projectDirectory.file("version.properties"))
    .asText.get()
    .let { text -> Properties().apply { load(text.reader()) } }
    .getProperty("APP_VERSION_NAME")
    ?: error("APP_VERSION_NAME is missing in version.properties")

android {
    namespace = "io.music_assistant.client.wear"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        // Shared with the phone app on purpose: Play pairs a watch APK to its phone app by
        // application id. The version code is offset so the two never collide in a release.
        applicationId = "io.music_assistant.client"
        minSdk = 33
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1019
        versionName = appVersionName
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    signingConfigs {
        create("selfSigned") {
            storeFile = file(System.getProperty("user.home") + "/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }

        // The same keystore the phone app signs with (androidApp/keystore.properties). The
        // Wearable Data Layer only links two apps signed by the same certificate, so a release
        // watch APK has to carry the phone's release signature to receive the server and token.
        create("release") {
            val props = Properties().apply {
                val file = rootProject.file("androidApp/keystore.properties")
                if (file.exists()) load(file.inputStream())
            }
            storeFile = props["storeFile"]?.let { file(it as String) }
            storePassword = props["storePassword"] as? String
            keyAlias = props["keyAlias"] as? String
            keyPassword = props["keyPassword"] as? String
        }
    }

    buildTypes {
        // Shrinking is off on both: the watch app is sideloaded, and an R8 pass would have to
        // keep the kotlinx-serialization models and the Compose runtime, where a stripped model
        // surfaces as an empty screen at runtime rather than a build failure.
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }

        // Signed with the debug keystore for local sideloading, which pairs with the phone's
        // own selfSignedRelease build. Mirrors androidApp so the two share a certificate.
        create("selfSignedRelease") {
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("selfSigned")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildToolsVersion = "36.0.0"
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // The MA client data layer (session, repository, DTOs, models) lives in :watchShared;
    // the Wear UI reaches it through the Wear* typealiases in wear/data/WearAliases.kt.
    // :watch-contract (the phone link wire format) comes in transitively, but is named
    // directly for the Data Layer parsing in PhoneLinkStore.
    implementation(projects.watchShared)
    implementation(projects.watchContract)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.lifecycle.runtime.compose.android)
    implementation(libs.androidx.lifecycle.viewmodel.compose.android)

    implementation(libs.material.icons.core)
    implementation(libs.material.icons.extended)

    implementation(libs.androidx.wear)
    implementation(libs.androidx.wear.ongoing)
    // The phone app sends the server and the token through the Data Layer (`PhoneLinkStore`).
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.navigation)

    implementation(libs.coil.compose)

    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.websockets)
    implementation(libs.ktor.client.json)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.material.color.utilities)
    implementation(libs.kermit)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test.junit)
}
