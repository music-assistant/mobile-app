package io.music_assistant.client.ui.compose.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.music_assistant.client.logging.InMemoryLogWriter
import io.music_assistant.client.logging.LogSharer
import io.music_assistant.client.utils.FileSharer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LogsViewModel(
    private val logSharer: LogSharer,
    private val fileSharer: FileSharer,
) : ViewModel() {
    private val _hasCrashLog = MutableStateFlow(logSharer.hasCrashLog())
    val hasCrashLog: StateFlow<Boolean> = _hasCrashLog

    private val _isPreparingShare = MutableStateFlow(false)
    val isPreparingShare: StateFlow<Boolean> = _isPreparingShare

    fun shareLogs(chooserTitle: String) {
        if (_isPreparingShare.value) return
        viewModelScope.launch {
            _isPreparingShare.value = true
            try {
                val path = withContext(Dispatchers.Default) {
                    logSharer.prepareLogShareFile(InMemoryLogWriter.getLogText())
                }
                fileSharer.share(path, LOG_MIME_TYPE, chooserTitle)
            } finally {
                _isPreparingShare.value = false
            }
        }
    }

    fun shareCrashLog(chooserTitle: String) {
        if (_isPreparingShare.value) return
        viewModelScope.launch {
            _isPreparingShare.value = true
            try {
                val path = withContext(Dispatchers.Default) {
                    logSharer.prepareCrashLogShareFile()
                }
                if (path != null) fileSharer.share(path, LOG_MIME_TYPE, chooserTitle)
            } finally {
                _isPreparingShare.value = false
            }
        }
    }

    fun deleteCrashLog() {
        logSharer.deleteCrashLog()
        _hasCrashLog.value = false
    }

    companion object {
        private const val LOG_MIME_TYPE = "text/plain"
    }
}
