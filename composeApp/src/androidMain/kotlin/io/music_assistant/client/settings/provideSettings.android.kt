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
// start, and the file then stays empty. On a device whose Keystore refuses a key, the plain
// store stays in use, so the app still works there.
actual fun provideSecretSettings(): Settings {
    val plain = SharedPreferencesSettings(sharedPreferences("AppSecrets"))
    val cipher = KeystoreSecretCipher.create() ?: run {
        Logger.withTag("Settings").w { "Secrets stay in the plain store" }
        return plain
    }
    return EncryptedSettings(SharedPreferencesSettings(sharedPreferences("AppVault")), cipher)
        .also { moveSecrets(from = plain, to = it) }
}
