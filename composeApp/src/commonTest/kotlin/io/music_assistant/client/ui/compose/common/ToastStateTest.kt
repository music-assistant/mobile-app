package io.music_assistant.client.ui.compose.common

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ToastStateTest {
    @Test
    fun `hideToast hides current toast`() {
        val toastState = ToastState()
        toastState.showToast("Rye")
        toastState.hideToast()
        assertNull(toastState.currentToast.value)
    }

    @Test
    fun `hideToast with ID hides that toast`() {
        val toastState = ToastState()
        val toast1Id = toastState.showToast("Rye")
        toastState.hideToast(toast1Id)
        assertNull(toastState.currentToast.value)
    }

    @Test
    fun `hideToast with ID does not hide a different toast`() {
        val toastState = ToastState()
        val toast1Id = toastState.showToast("Rye")

        toastState.showToast("Sourdough")
        toastState.hideToast(toast1Id)
        assertNotNull(toastState.currentToast.value)
    }
}
