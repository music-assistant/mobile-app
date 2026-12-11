package io.music_assistant.client.settings

import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecretsMoveTest {
    private fun plainStore() = MapSettings(
        "host" to "nas.local",
        "port" to 8095,
        "isTls" to true,
        "basePath" to "/ma",
        "token_server-1_user-1" to "user-token",
        "token_server-1" to "server-token",
        "connection_history" to "[]",
        "known_users" to "{}",
        "client_certificate_alias" to "alias",
        // The iOS suite lists the global defaults too. They are not secrets.
        "AppleLanguages" to "en",
    )

    @Test
    fun movesEverySecretWithItsType() {
        val plain = plainStore()
        val vault = MapSettings()

        moveSecrets(plain, vault)

        assertEquals("nas.local", vault.getStringOrNull("host"))
        assertEquals(8095, vault.getIntOrNull("port"))
        assertEquals(true, vault.getBooleanOrNull("isTls"))
        assertEquals("/ma", vault.getStringOrNull("basePath"))
        assertEquals("user-token", vault.getStringOrNull("token_server-1_user-1"))
        assertEquals("server-token", vault.getStringOrNull("token_server-1"))
        assertEquals("alias", vault.getStringOrNull("client_certificate_alias"))
        assertFalse(vault.hasKey("AppleLanguages"), "A key that is not a secret stays out of the vault")
        assertEquals(setOf("AppleLanguages"), plain.keys, "The plain store keeps only what is not a secret")
    }

    @Test
    fun keepsTheNewerValueOfTheVaultAndRunsAgainWithoutChange() {
        val plain = plainStore()
        val vault = MapSettings("token_server-1_user-1" to "newer-token")

        moveSecrets(plain, vault)
        assertEquals("newer-token", vault.getStringOrNull("token_server-1_user-1"))
        assertFalse(plain.hasKey("token_server-1_user-1"), "The stale copy goes")

        val before = vault.keys.associateWith { vault.getStringOrNull(it) ?: vault.getIntOrNull(it) }
        moveSecrets(plain, vault)
        assertEquals(before, vault.keys.associateWith { vault.getStringOrNull(it) ?: vault.getIntOrNull(it) })
    }

    @Test
    fun aKeyOfAnUnexpectedTypeIsLeftInPlace() {
        val plain = MapSettings("host" to 42, "basePath" to "/ma")
        val vault = MapSettings()

        moveSecrets(plain, vault)

        assertTrue(plain.hasKey("host"), "An unreadable value is not lost")
        assertEquals("/ma", vault.getStringOrNull("basePath"), "The other keys still move")
    }

    @Test
    fun aSecretThatTheVaultDropsIsLeftInPlace() {
        val plain = MapSettings("host" to "nas.local", "port" to 8095)
        val vault = object : Settings by MapSettings() {
            override fun putString(key: String, value: String) = Unit
        }

        moveSecrets(plain, vault)

        assertTrue(plain.hasKey("host"), "A value that the vault did not keep is not lost")
        assertFalse(vault.hasKey("host"))
        assertEquals(8095, vault.getIntOrNull("port"), "The other keys still move")
        assertFalse(plain.hasKey("port"))
    }
}
