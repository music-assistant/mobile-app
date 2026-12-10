package io.music_assistant.client.data.model.server

import io.music_assistant.sendspin.api.WireVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EncryptedSendspinSupportTest {
    @Test
    fun requiresSchema45OrNewer() {
        assertFalse(supportsEncryptedSendspin(null))
        assertFalse(supportsEncryptedSendspin(44))
        assertTrue(supportsEncryptedSendspin(45))
        assertTrue(supportsEncryptedSendspin(59))
    }

    @Test
    fun theSchemaAndTheServerVersionPickTheWire() {
        listOf(
            Triple(null, null, WireVersion.LEGACY_9),
            Triple(65, "2.10.6", WireVersion.LEGACY_9),
            // 2.10.7 to 2.10.13 ship aiosendspin 10.x (spec 1.0.0-rc1)
            Triple(65, "2.10.7", WireVersion.SPEC_1_0),
            Triple(65, "2.10.13", WireVersion.SPEC_1_0),
            Triple(null, "2.10.7", WireVersion.SPEC_1_0),
            // 2.10.14 ships aiosendspin 11.0.0 (spec 1.0.0-rc2)
            Triple(65, "2.10.14", WireVersion.SPEC_1_0_RC2),
            Triple(65, "2.10.15", WireVersion.SPEC_1_0_RC2),
            // a source build reports "0.0.0"
            Triple(65, "0.0.0", WireVersion.LEGACY_9),
            // 2.11.0b1-b3 ship aiosendspin 9.x at a schema below SERVER_2_11_SCHEMA
            Triple(91, "2.11.0b3", WireVersion.LEGACY_9),
            // 2.11.0b4-b11 ship aiosendspin 10.x; b12 and the release candidates ship 11.x and newer
            Triple(SERVER_2_11_SCHEMA, "2.11.0b11", WireVersion.SPEC_1_0),
            Triple(SERVER_2_11_SCHEMA, "2.11.0b12", WireVersion.SPEC_1_0_RC2),
            Triple(SERVER_2_11_SCHEMA, "2.11.0rc5", WireVersion.SPEC_1_0_RC2),
            Triple(SERVER_2_11_SCHEMA, "2.11.0", WireVersion.SPEC_1_0_RC2),
            Triple(SERVER_2_11_SCHEMA, "2.11.0.dev2026101703", WireVersion.SPEC_1_0_RC2),
            Triple(SERVER_2_11_SCHEMA, null, WireVersion.SPEC_1_0_RC2),
        ).forEach { (schema, version, wire) ->
            assertEquals(wire, sendspinWireFor(schema, version), "schema $schema, version $version")
        }
    }
}
