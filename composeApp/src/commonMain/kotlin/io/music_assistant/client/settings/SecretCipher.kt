package io.music_assistant.client.settings

/** Seals the values of [EncryptedSettings] with a key that only this device holds. */
interface SecretCipher {
    /**
     * The sealed form of [plain], or null if the key cannot seal now. It is never equal for two
     * calls, because each call gets a new nonce.
     */
    fun seal(plain: ByteArray): ByteArray?

    /**
     * The plain form of [sealed], or null if it was sealed with another key or changed. Throws if
     * the key cannot open values now, so a failure of the key store never reads as a missing value.
     */
    fun open(sealed: ByteArray): ByteArray?
}
