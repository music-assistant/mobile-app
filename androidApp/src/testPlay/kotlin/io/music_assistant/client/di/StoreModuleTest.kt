package io.music_assistant.client.di

import io.music_assistant.client.ui.compose.common.QrScanner
import org.junit.Test
import org.koin.dsl.koinApplication
import kotlin.test.assertNotNull

class StoreModuleTest {
    /** The connect screen shows its scan button only while a [QrScanner] is bound. */
    @Test
    fun `the play flavor binds a QR scanner`() {
        val koin = koinApplication { modules(storeModule()) }.koin
        assertNotNull(koin.getOrNull<QrScanner>())
    }
}
