package io.music_assistant.client.settings

import co.touchlab.kermit.Logger
import com.russhwolf.settings.Settings
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.io.encoding.Base64

/**
 * A [Settings] store that keeps every value sealed with [cipher] in [delegate]. The keys stay
 * plain, so a key must not hold a secret. A value that the cipher cannot open reads as absent,
 * so a store that comes from another device, or that a lost key left behind, is empty and the
 * user signs in again. A write that the cipher cannot seal is dropped, so a store failure never
 * reaches a caller: the store keeps its old value, and the log has the reason.
 *
 * Each value is one string: a type tag, then the text of the value. The constructor opens every
 * value once, and the reads come from that cache, so a read never calls [cipher]. A failure of
 * the key store during the run then cannot look like a missing value. The constructor throws if
 * [cipher] cannot open the values now, and the caller then uses another store for the run.
 */
@OptIn(ExperimentalAtomicApi::class)
class EncryptedSettings(
    private val delegate: Settings,
    private val cipher: SecretCipher,
) : Settings {
    // A value that the cipher cannot open is cached as an empty string, which has no type tag.
    private val cache = AtomicReference(delegate.keys.associateWith { decode(it).orEmpty() })

    override val keys: Set<String>
        get() = delegate.keys

    override val size: Int
        get() = delegate.size

    override fun clear() {
        delegate.clear()
        cache.store(emptyMap())
    }

    override fun remove(key: String) {
        delegate.remove(key)
        cache.change { it - key }
    }

    override fun hasKey(key: String): Boolean = delegate.hasKey(key)

    override fun putInt(key: String, value: Int) = write(key, INT, value.toString())
    override fun getInt(key: String, defaultValue: Int): Int = getIntOrNull(key) ?: defaultValue
    override fun getIntOrNull(key: String): Int? = read(key, INT)?.toIntOrNull()

    override fun putLong(key: String, value: Long) = write(key, LONG, value.toString())
    override fun getLong(key: String, defaultValue: Long): Long = getLongOrNull(key) ?: defaultValue
    override fun getLongOrNull(key: String): Long? = read(key, LONG)?.toLongOrNull()

    override fun putString(key: String, value: String) = write(key, STRING, value)
    override fun getString(key: String, defaultValue: String): String = getStringOrNull(key) ?: defaultValue
    override fun getStringOrNull(key: String): String? = read(key, STRING)

    override fun putFloat(key: String, value: Float) = write(key, FLOAT, value.toString())
    override fun getFloat(key: String, defaultValue: Float): Float = getFloatOrNull(key) ?: defaultValue
    override fun getFloatOrNull(key: String): Float? = read(key, FLOAT)?.toFloatOrNull()

    override fun putDouble(key: String, value: Double) = write(key, DOUBLE, value.toString())
    override fun getDouble(key: String, defaultValue: Double): Double = getDoubleOrNull(key) ?: defaultValue
    override fun getDoubleOrNull(key: String): Double? = read(key, DOUBLE)?.toDoubleOrNull()

    override fun putBoolean(key: String, value: Boolean) = write(key, BOOLEAN, value.toString())
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean = getBooleanOrNull(key) ?: defaultValue
    override fun getBooleanOrNull(key: String): Boolean? = read(key, BOOLEAN)?.toBooleanStrictOrNull()

    private fun write(key: String, tag: Char, value: String) {
        val tagged = "$tag$value"
        val sealed = cipher.seal(tagged.encodeToByteArray()) ?: run {
            log.w { "Dropped the write of '$key': the cipher cannot seal it" }
            return
        }
        delegate.putString(key, Base64.encode(sealed))
        cache.change { it + (key to tagged) }
    }

    /** The value under [key] if it has [tag]. Another tag is a type mismatch and reads as absent. */
    private fun read(key: String, tag: Char): String? =
        cache.load()[key]?.takeIf { it.firstOrNull() == tag }?.drop(1)

    /** Null for a value that is not sealed text. A key store failure in [SecretCipher.open] throws. */
    private fun decode(key: String): String? = runCatching { delegate.getStringOrNull(key) }.getOrNull()
        ?.let { runCatching { Base64.decode(it) }.getOrNull() }
        ?.let(cipher::open)
        ?.decodeToString()

    private inline fun AtomicReference<Map<String, String>>.change(block: (Map<String, String>) -> Map<String, String>) {
        while (true) {
            val current = load()
            if (compareAndSet(current, block(current))) return
        }
    }

    private companion object {
        val log = Logger.withTag("EncryptedSettings")
        const val INT = 'i'
        const val LONG = 'l'
        const val STRING = 's'
        const val FLOAT = 'f'
        const val DOUBLE = 'd'
        const val BOOLEAN = 'b'
    }
}
