package io.music_assistant.client.data.model.server

import io.music_assistant.sendspin.api.WireVersion

/** First MA schema guaranteeing complete encrypted Sendspin support. */
const val ENCRYPTED_SENDSPIN_MIN_SCHEMA = 45

fun supportsEncryptedSendspin(schemaVersion: Int?): Boolean =
    schemaVersion != null && schemaVersion >= ENCRYPTED_SENDSPIN_MIN_SCHEMA

/** First 2.10 patch release that ships aiosendspin 10.x; it keeps the 2.10 schema. */
private const val SPEC_1_0_FIRST_2_10_PATCH = 7

/** First 2.10 patch release that ships aiosendspin 11.x (spec 1.0.0-rc2). */
private const val RC2_FIRST_2_10_PATCH = 14

/** Last 2.11 beta that ships aiosendspin 10.x; 2.11.0b12 and the release candidates ship 11.x and newer. */
private const val SPEC_1_0_LAST_2_11_BETA = 11

private val SERVER_2_10_PATCH = Regex("""^2\.10\.(\d+)""")
private val SERVER_2_11_BETA = Regex("""^2\.11\.0b(\d+)""")

/**
 * The spec 1.0.0 wires follow aiosendspin: 10.x (spec 1.0.0-rc1) is [WireVersion.SPEC_1_0], and 11.x
 * and newer (spec 1.0.0-rc2) is [WireVersion.SPEC_1_0_RC2]. Server 2.10.7 to 2.10.13 and the 2.11
 * betas up to b11 ship 10.x; 2.10.14, 2.11.0b12 and every later server ship 11.x or newer. The
 * schema cannot tell a 2.10 patch release from another, so the server version does. An earlier 2.11
 * beta (b1-b3 ship 9.x), a source build ("0.0.0"), and an unknown server get the 9.x wire, which a
 * 10.x server still accepts while its `allow_legacy_clients` setting stays on.
 */
fun sendspinWireFor(schemaVersion: Int?, serverVersion: String?): WireVersion {
    val patch210 = serverVersion?.server210Patch()
    return when {
        schemaVersion != null && schemaVersion >= SERVER_2_11_SCHEMA -> when {
            (serverVersion?.server211Beta() ?: Int.MAX_VALUE) <= SPEC_1_0_LAST_2_11_BETA -> WireVersion.SPEC_1_0
            else -> WireVersion.SPEC_1_0_RC2
        }
        patch210 != null && patch210 >= RC2_FIRST_2_10_PATCH -> WireVersion.SPEC_1_0_RC2
        patch210 != null && patch210 >= SPEC_1_0_FIRST_2_10_PATCH -> WireVersion.SPEC_1_0
        else -> WireVersion.LEGACY_9
    }
}

/** The patch number of a 2.10 release ("2.10.7" -> 7), or null for any other version. */
private fun String.server210Patch(): Int? = SERVER_2_10_PATCH.find(this)?.groupValues?.get(1)?.toIntOrNull()

/** The beta number of a 2.11.0 beta ("2.11.0b9" -> 9), or null for any other version. */
private fun String.server211Beta(): Int? = SERVER_2_11_BETA.find(this)?.groupValues?.get(1)?.toIntOrNull()
