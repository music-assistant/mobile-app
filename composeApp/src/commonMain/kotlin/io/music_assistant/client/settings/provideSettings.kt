package io.music_assistant.client.settings

import com.russhwolf.settings.Settings

/** General preferences. Safe to include in a platform backup. */
expect fun provideSettings(): Settings

/**
 * Secrets store: access tokens, server addresses, and connection history.
 *
 * On iOS it is the Keychain. On Android it is a preferences file whose values a Keystore key
 * seals ([EncryptedSettings]), and which `backup_rules.xml` and `data_extraction_rules.xml`
 * exclude. So the data stays on the device on both platforms. Each platform moves the secrets
 * of its plain store of older versions into it on the first start ([moveSecrets]).
 *
 * Put a key here if it identifies the user's server or authenticates to it, and add it to the
 * key sets of `SecretsMove.kt`.
 */
expect fun provideSecretSettings(): Settings
