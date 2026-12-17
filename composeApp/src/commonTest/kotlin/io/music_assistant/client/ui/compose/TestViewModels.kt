package io.music_assistant.client.ui.compose

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking

/**
 * The ViewModels of one test. No test clears them, so their scopes outlive the test.
 * Call [clear] before `Dispatchers.resetMain`: a `flowOn` producer that ends on another
 * thread after the reset resumes its collector on a missing Main and fails a later test.
 */
class TestViewModels {
    private val created = mutableListOf<ViewModel>()

    fun <T : ViewModel> add(viewModel: T): T = viewModel.also { created += it }

    fun clear() = runBlocking {
        created.forEach { it.viewModelScope.coroutineContext[Job]?.cancelAndJoin() }
        created.clear()
    }
}
