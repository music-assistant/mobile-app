package io.music_assistant.client.feature

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
        getKoin().loadModules(listOf(module { single<QrScanner> { FakeQrScanner } }))

        launchApp(composeTestRule)
            .selectRemoteAccess()
            .assertQrScanButton(shown = true)
    }

    @Test
    fun `hides the scan button without a scanner`() {
        launchApp(composeTestRule)
            .selectRemoteAccess()
            .assertQrScanButton(shown = false)
    }

    private object FakeQrScanner : QrScanner {
        @Composable
        override fun Preview(modifier: Modifier, onScanned: (String) -> Unit) = Unit
    }
}
