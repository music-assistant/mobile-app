package io.music_assistant.client.settings

/** Seals the values of [EncryptedSettings] with a key that only this device holds. */
interface SecretCipher {
    /**
     * The sealed form of [plain], or null if the key cannot seal now. It is never equal for two
     * calls, because each call gets a new nonce.
     */
    fun seal(plain: ByteArray): ByteArray?

    /** The plain form of [sealed], or null if the key cannot open it: another key, or a changed value. */
    fun open(sealed: ByteArray): ByteArray?
}
