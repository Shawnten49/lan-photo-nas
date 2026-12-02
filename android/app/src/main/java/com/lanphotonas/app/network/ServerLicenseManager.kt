package com.lanphotonas.app.network

import com.lanphotonas.app.network.BackendApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.lanphotonas.app.i18n.RuntimeI18n

data class ServerLicenseUiState(
    val status: ServerLicenseStatus = ServerLicenseStatus(),
    val loading: Boolean = false,
    val error: String = "",
)

/**
 * Device-wide license state is owned by the server, but the phone mirrors it
 * for upload and settings screens. Requests are serialized so rapid page
 * changes cannot leave an older response visible.
 */
class ServerLicenseManager(
    private val api: BackendApi,
) {
    private val refreshMutex = Mutex()
    private val _state = MutableStateFlow(ServerLicenseUiState())
    val state: StateFlow<ServerLicenseUiState> = _state.asStateFlow()

    suspend fun refresh(
        baseUrl: String,
        showLoading: Boolean = true,
    ): Unit = refreshMutex.withLock {
        if (baseUrl.isBlank()) return@withLock
        _state.value = _state.value.copy(
            loading = showLoading,
            error = "",
        )
        try {
            val status = api.getLicenseStatus(baseUrl)
            _state.value = ServerLicenseUiState(status = status)
        } catch (cancelled: CancellationException) {
            _state.value = _state.value.copy(loading = false)
            throw cancelled
        } catch (error: Exception) {
            _state.value = _state.value.copy(
                loading = false,
                error = error.message ?: RuntimeI18n.get("server.licenseFailed"),
            )
        }
    }

    fun reset() {
        _state.value = ServerLicenseUiState()
    }
}
