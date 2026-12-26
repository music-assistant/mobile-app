package io.music_assistant.client.settings

import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import io.music_assistant.client.utils.myJson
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
        "pending_sign_in" to "sign-in",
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
        assertEquals("sign-in", vault.getStringOrNull("pending_sign_in"))
        assertEquals("alias", vault.getStringOrNull("client_certificate_alias"))
        assertFalse(vault.hasKey("AppleLanguages"), "A key that is not a secret stays out of the vault")
        assertEquals(setOf("AppleLanguages"), plain.keys, "The plain store keeps only what is not a secret")
    }

    @Test
    fun aPlainValueReplacesTheVaultValueAndTheMoveRunsAgainWithoutChange() {
        // A run whose Keystore failed signed in through the plain store, so its token is newer.
        val plain = MapSettings("token_server-1_user-1" to "fallback-token")
        val vault = MapSettings("token_server-1_user-1" to "older-token", "host" to "nas.local")

        moveSecrets(plain, vault)
        assertEquals("fallback-token", vault.getStringOrNull("token_server-1_user-1"))
        assertFalse(plain.hasKey("token_server-1_user-1"), "The moved copy goes")
        assertEquals("nas.local", vault.getStringOrNull("host"), "A key that the plain store lacks stays")

        val before = vault.keys.associateWith { vault.getStringOrNull(it) }
        moveSecrets(plain, vault)
        assertEquals(before, vault.keys.associateWith { vault.getStringOrNull(it) })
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

    private fun direct(host: String, serverId: String, lastUsedAt: Long) =
        ConnectionHistoryEntry(ConnectionType.DIRECT, host, 8095, false, lastUsedAt = lastUsedAt, serverId = serverId)

    @Test
    fun theHistoryOfAFallbackRunIsMergedIntoTheVaultHistory() {
        // The fallback run started from an empty store, so its list holds only the server it added.
        val plain = MapSettings(
            "connection_history" to myJson.encodeToString(listOf(direct("cabin.local", "cabin", 3), direct("home.local", "home", 3))),
        )
        val vault = MapSettings(
            "connection_history" to myJson.encodeToString(listOf(direct("home.local", "home", 2), direct("office.local", "office", 1))),
        )

        moveSecrets(plain, vault)

        val history = myJson.decodeFromString<List<ConnectionHistoryEntry>>(vault.getString("connection_history", ""))
        assertEquals(listOf("cabin", "home", "office"), history.map { it.serverId }, "Newer first, then the vault")
        assertEquals(3, history.first { it.serverId == "home" }.lastUsedAt, "The newer copy of an entry wins")
        assertFalse(plain.hasKey("connection_history"))
    }

    @Test
    fun theKnownUsersOfAFallbackRunAreMergedIntoTheVaultUsers() {
        val plain = MapSettings(
            "known_users" to myJson.encodeToString(
                mapOf("home" to listOf(KnownUser("new", lastUsedAt = 3), KnownUser("old", role = "admin", lastUsedAt = 3))),
            ),
        )
        val vault = MapSettings(
            "known_users" to myJson.encodeToString(
                mapOf(
                    "home" to listOf(KnownUser("old", role = "user", lastUsedAt = 2), KnownUser("other", lastUsedAt = 1)),
                    "office" to listOf(KnownUser("boss", lastUsedAt = 1)),
                ),
            ),
        )

        moveSecrets(plain, vault)

        val users = myJson.decodeFromString<Map<String, List<KnownUser>>>(vault.getString("known_users", ""))
        assertEquals(listOf("new", "old", "other"), users.getValue("home").map { it.userId })
        assertEquals("admin", users.getValue("home").first { it.userId == "old" }.role, "The newer copy of a user wins")
        assertEquals(listOf("boss"), users.getValue("office").map { it.userId }, "A vault-only server stays")
    }

    @Test
    fun aListThatDoesNotDecodeIsReplacedByThePlainList() {
        val newer = myJson.encodeToString(listOf(direct("cabin.local", "cabin", 3)))
        val plain = MapSettings("connection_history" to newer)
        val vault = MapSettings("connection_history" to "not json")

        moveSecrets(plain, vault)

        assertEquals(newer, vault.getStringOrNull("connection_history"))
    }

    @Test
    fun aNewerSecretThatTheVaultDropsIsLeftInPlaceWhenTheVaultHasAnOlderOne() {
        val plain = MapSettings("token_server-1_user-1" to "fallback-token")
        val vault = object : Settings by MapSettings("token_server-1_user-1" to "older-token") {
            override fun putString(key: String, value: String) = Unit
        }

        moveSecrets(plain, vault)

        assertEquals("fallback-token", plain.getStringOrNull("token_server-1_user-1"), "The newer token is not lost")
    }
}
