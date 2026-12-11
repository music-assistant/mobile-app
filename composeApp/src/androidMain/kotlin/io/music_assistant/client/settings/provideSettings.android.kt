package io.music_assistant.client.settings

import android.content.Context
import android.content.SharedPreferences
import co.touchlab.kermit.Logger
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import org.koin.core.context.GlobalContext

private fun sharedPreferences(name: String): SharedPreferences {
    val context: Context = GlobalContext.get().get()
    return context.getSharedPreferences(name, Context.MODE_PRIVATE)
}

actual fun provideSettings(): Settings =
    SharedPreferencesSettings(sharedPreferences("AppPreferences"))

// The file names must stay "AppSecrets" and "AppVault". The backup rules exclude
// "AppSecrets.xml" and "AppVault.xml" by name. A rename here silently backs up the tokens again.
//
// "AppVault" holds each value sealed with a Keystore key (`KeystoreSecretCipher`). "AppSecrets"
// is the plain store of the versions before it: its secrets move into the vault on the first
// start. On a start whose Keystore refuses the key, or cannot open the vault, the plain store is
// in use, so the app still works. The next start that opens the vault moves what that run wrote.
actual fun provideSecretSettings(): Settings {
    val log = Logger.withTag("Settings")
    val plain = SharedPreferencesSettings(sharedPreferences("AppSecrets"))
    val vault = KeystoreSecretCipher.create()?.let { cipher ->
        runCatching { EncryptedSettings(SharedPreferencesSettings(sharedPreferences("AppVault")), cipher) }
            .onFailure { log.w(it) { "The Keystore cannot open the vault" } }
            .getOrNull()
    } ?: run {
        log.w { "Secrets stay in the plain store for this run" }
        return plain
    }
    return vault.also { moveSecrets(from = plain, to = it) }
}
