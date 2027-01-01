package io.music_assistant.client.ui.compose

import com.russhwolf.settings.MapSettings
import io.music_assistant.client.settings.SettingsRepository
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SendspinOnboardingDecisionTest {
    @Test
    fun `a manual sign-in opens the local player settings while Sendspin is off`() {
        assertTrue(
            opensSendspinSettingsAfterSignIn(
                wasAutoLogin = false,
                sendspinEnabled = false,
                onboardingSeen = false,
            ),
        )
    }

    @Test
    fun `an enabled local player goes straight to Discover`() {
        assertFalse(
            opensSendspinSettingsAfterSignIn(
                wasAutoLogin = false,
                sendspinEnabled = true,
                onboardingSeen = false,
            ),
        )
        assertFalse(
            opensSendspinSettingsAfterSignIn(
                wasAutoLogin = true,
                sendspinEnabled = true,
                onboardingSeen = false,
            ),
        )
    }

    @Test
    fun `a saved auto sign-in does not show the onboarding again`() {
        assertFalse(
            opensSendspinSettingsAfterSignIn(
                wasAutoLogin = true,
                sendspinEnabled = false,
                onboardingSeen = false,
            ),
        )
    }

    @Test
    fun `the onboarding is remembered for each server separately`() {
        val settings = SettingsRepository(MapSettings(), MapSettings())
        assertFalse(settings.sendspinOnboardingSeen("server-a"))

        settings.markSendspinOnboardingSeen("server-a")

        assertTrue(settings.sendspinOnboardingSeen("server-a"))
        assertFalse(settings.sendspinOnboardingSeen("server-b"))
    }

    @Test
    fun `a server that already offered the onboarding does not open it again`() {
        assertFalse(
            opensSendspinSettingsAfterSignIn(
                wasAutoLogin = false,
                sendspinEnabled = false,
                onboardingSeen = true,
            ),
        )
    }
}
