package io.music_assistant.client.feature

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.launchApp
import io.music_assistant.client.support.rules.createTestRuleChain
import io.music_assistant.client.ui.compose.common.QrScanner
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.koin.java.KoinJavaComponent.getKoin
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class QrScanTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `shows the scan button when a scanner is bound`() {
        setCameraAvailable(true)
        getKoin().loadModules(listOf(module { single<QrScanner> { FakeQrScanner } }))

        launchApp(composeTestRule)
            .selectRemoteAccess()
            .assertQrScanButton(shown = true)
    }

    @Test
    fun `hides the scan button on a device without a camera`() {
        setCameraAvailable(false)
        getKoin().loadModules(listOf(module { single<QrScanner> { FakeQrScanner } }))

        launchApp(composeTestRule)
            .selectRemoteAccess()
            .assertQrScanButton(shown = false)
    }

    @Test
    fun `hides the scan button without a scanner`() {
        setCameraAvailable(true)

        launchApp(composeTestRule)
            .selectRemoteAccess()
            .assertQrScanButton(shown = false)
    }

    private fun setCameraAvailable(available: Boolean) {
        val packageManager = ApplicationProvider.getApplicationContext<Context>().packageManager
        shadowOf(packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, available)
    }

    private object FakeQrScanner : QrScanner {
        @Composable
        override fun Preview(modifier: Modifier, onScanned: (String) -> Unit) = Unit
    }
}
