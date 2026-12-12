package io.music_assistant.client.settings

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EncryptedSettingsTest {
    /** Reverses the bytes behind a key byte, so a sealed value is not the plain one. */
    private class ReversingCipher(
        private val key: Byte = 7,
        var canSeal: Boolean = true,
        var canOpen: Boolean = true,
    ) : SecretCipher {
        var opens = 0

        override fun seal(plain: ByteArray): ByteArray? =
            (byteArrayOf(key) + plain.reversedArray()).takeIf { canSeal }

        override fun open(sealed: ByteArray): ByteArray? {
            opens++
            check(canOpen) { "The key store failed" }
            return sealed.takeIf { it.isNotEmpty() && it[0] == key }?.drop(1)?.reversed()?.toByteArray()
        }
    }

    @Test
    fun everyTypeReadsBackAndIsSealedInTheDelegate() {
        val delegate = MapSettings()
        val settings = EncryptedSettings(delegate, ReversingCipher())

        settings.putString("s", "secret")
        settings.putInt("i", 8095)
        settings.putLong("l", 1L shl 40)
        settings.putFloat("f", 1.5f)
        settings.putDouble("d", 2.25)
        settings.putBoolean("b", true)

        assertEquals("secret", settings.getStringOrNull("s"))
        assertEquals(8095, settings.getIntOrNull("i"))
        assertEquals(1L shl 40, settings.getLongOrNull("l"))
        assertEquals(1.5f, settings.getFloatOrNull("f"))
        assertEquals(2.25, settings.getDoubleOrNull("d"))
        assertEquals(true, settings.getBooleanOrNull("b"))
        assertTrue(delegate.getStringOrNull("s")?.contains("secret") != true, "The delegate holds a sealed value")
        assertEquals(setOf("s", "i", "l", "f", "d", "b"), settings.keys)
    }

    @Test
    fun aValueOfAnotherTypeOrAnotherKeyReadsAsAbsent() {
        val delegate = MapSettings()
        EncryptedSettings(delegate, ReversingCipher(key = 1)).putString("s", "secret")

        val sameKey = EncryptedSettings(delegate, ReversingCipher(key = 1))
        assertNull(sameKey.getIntOrNull("s"), "A string is not an int")
        assertEquals("secret", sameKey.getString("s", "default"))

        val otherKey = EncryptedSettings(delegate, ReversingCipher(key = 2))
        assertNull(otherKey.getStringOrNull("s"), "A value sealed by another key cannot be read")
        assertEquals("default", otherKey.getString("s", "default"))
        assertTrue(otherKey.hasKey("s"), "The sealed value is still there")
    }

    @Test
    fun aChangedValueReadsAsAbsent() {
        val delegate = MapSettings()
        val settings = EncryptedSettings(delegate, ReversingCipher())
        settings.putString("s", "secret")
        delegate.putString("s", "not base64 !!")

        assertNull(EncryptedSettings(delegate, ReversingCipher()).getStringOrNull("s"))
    }

    @Test
    fun aWriteThatTheCipherCannotSealIsDroppedAndTheOldValueStays() {
        val delegate = MapSettings()
        val cipher = ReversingCipher()
        val settings = EncryptedSettings(delegate, cipher)
        settings.putString("s", "secret")

        cipher.canSeal = false
        settings.putString("s", "changed")
        settings.putInt("i", 1)

        assertEquals("secret", settings.getStringOrNull("s"), "The old value stays")
        assertEquals("secret", EncryptedSettings(delegate, ReversingCipher()).getStringOrNull("s"))
        assertTrue(!settings.hasKey("i"), "A dropped write leaves no key behind")
    }

    @Test
    fun aKeyStoreFailureAtTheStartThrowsInsteadOfReadingAsAbsent() {
        val delegate = MapSettings()
        EncryptedSettings(delegate, ReversingCipher()).putString("known_users", "{\"srv\":[]}")

        assertFailsWith<IllegalStateException> { EncryptedSettings(delegate, ReversingCipher(canOpen = false)) }
    }

    @Test
    fun aReadNeverCallsTheCipherSoALaterKeyStoreFailureChangesNothing() {
        val delegate = MapSettings()
        EncryptedSettings(delegate, ReversingCipher()).putString("s", "secret")
        val cipher = ReversingCipher()
        val settings = EncryptedSettings(delegate, cipher)
        val opensAtStart = cipher.opens

        cipher.canOpen = false
        settings.putString("t", "new")

        assertEquals("secret", settings.getStringOrNull("s"))
        assertEquals("new", settings.getStringOrNull("t"))
        assertEquals(opensAtStart, cipher.opens, "Only the constructor opens values")
    }

    @Test
    fun removeAndClearForgetTheCachedValue() {
        val delegate = MapSettings()
        val settings = EncryptedSettings(delegate, ReversingCipher())
        settings.putString("s", "secret")
        settings.putString("t", "other")
        assertEquals("secret", settings.getStringOrNull("s"))

        settings.remove("s")
        assertNull(settings.getStringOrNull("s"))
        assertTrue(!delegate.hasKey("s"))

        settings.putString("s", "again")
        assertEquals("again", settings.getStringOrNull("s"), "A new value replaces the old one")

        settings.clear()
        assertNull(settings.getStringOrNull("t"))
        assertEquals(0, settings.size)
    }
}
