package io.music_assistant.client.settings

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import co.touchlab.kermit.Logger
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-GCM with a key that the Android Keystore holds. The key never leaves the Keystore, and a
 * backup or a device transfer cannot carry it, so a sealed value is bound to this device.
 *
 * The key needs no user authentication and no unlocked device, so a reconnect during background
 * playback can read the token. A key that the Keystore lost, for example after a restore, is
 * made again at [create]: the old values then read as absent and the user signs in again. A
 * stored key is never replaced, because a new key makes every other sealed value unreadable.
 * A Keystore failure on a seal, which some devices report once in a while, drops that write.
 * A value that another key sealed, or that changed, fails its tag check and reads as absent.
 * Any other failure to open is a Keystore error: [open] tries once more, then throws, so the
 * error never reads as a missing value.
 */
class KeystoreSecretCipher private constructor(private val key: SecretKey) : SecretCipher {
    override fun seal(plain: ByteArray): ByteArray? = runCatching {
        Cipher.getInstance(TRANSFORMATION).run {
            init(Cipher.ENCRYPT_MODE, key)
            iv + doFinal(plain)
        }
    }.onFailure { log.w(it) { "Keystore refused to seal a value" } }.getOrNull()

    override fun open(sealed: ByteArray): ByteArray? {
        if (sealed.size <= IV_BYTES) return null
        return try {
            decryptOnceMore(sealed)
        } catch (e: AEADBadTagException) {
            log.w(e) { "A value was sealed with another key or changed, so it reads as absent" }
            null
        }
    }

    /** A Keystore error other than a failed tag check can pass, so this tries once more, then throws. */
    private fun decryptOnceMore(sealed: ByteArray): ByteArray = runCatching { decrypt(sealed) }.getOrElse { failure ->
        if (failure is AEADBadTagException) throw failure
        log.w(failure) { "Keystore refused to open a value, trying once more" }
        decrypt(sealed)
    }

    private fun decrypt(sealed: ByteArray): ByteArray = Cipher.getInstance(TRANSFORMATION).run {
        init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
        doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    companion object {
        private val log = Logger.withTag("KeystoreSecretCipher")
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "app_secrets"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val KEY_BITS = 256

        /** The cipher over the stored key, or a new key. Null if the Keystore refuses both. */
        fun create(): KeystoreSecretCipher? = runCatching {
            KeystoreSecretCipher(loadKey() ?: generateKey())
        }.onFailure { log.w(it) { "Keystore unavailable" } }.getOrNull()

        private fun loadKey(): SecretKey? = KeyStore.getInstance(KEYSTORE).run {
            load(null)
            (getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        }

        private fun generateKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply {
                init(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(KEY_BITS)
                        .build(),
                )
            }
            .generateKey()
    }
}
