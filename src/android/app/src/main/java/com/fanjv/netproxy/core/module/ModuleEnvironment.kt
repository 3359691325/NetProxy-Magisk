package com.fanjv.netproxy.core.module

import android.app.ActivityManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fanjv.netproxy.core.api.ModuleApiClient
import com.fanjv.netproxy.core.api.ModuleApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin

internal enum class ModuleConnectionState { READY, UNAVAILABLE, UNTRUSTED }
internal data class ModuleAvailability(val state: ModuleConnectionState) {
    val available: Boolean get() = state == ModuleConnectionState.READY
}

internal interface ModuleEnvironment {
    val totalMemoryBytes: Long
    suspend fun availability(): ModuleAvailability
    suspend fun reconnect(address: String)
    suspend fun migrationNotice(): ConfigMigrationNotice? = null
    suspend fun dismissMigrationNotice() {}
}

internal class ModuleAccessViewModel(
    private val environment: ModuleEnvironment,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val _state = MutableStateFlow<ModuleAvailability?>(null)
    val state = _state.asStateFlow()
    private val _migrationNotice = MutableStateFlow<ConfigMigrationNotice?>(null)
    val migrationNotice = _migrationNotice.asStateFlow()
    private var refreshJob: Job? = null
    private var noticeJob: Job? = null

    suspend fun reconnect(address: String) {
        refreshJob?.cancelAndJoin()
        environment.reconnect(address)
        _state.value = ModuleAvailability(ModuleConnectionState.READY)
        fetchMigrationNotice()
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            val next = try {
                environment.availability()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                ModuleAvailability(ModuleConnectionState.UNAVAILABLE)
            }
            _state.value = next
            if (next.available) {
                fetchMigrationNotice()
            }
        }
    }

    fun dismissMigrationNotice() {
        _migrationNotice.value = null
        viewModelScope.launch {
            try {
                environment.dismissMigrationNotice()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
            }
        }
    }

    private fun fetchMigrationNotice() {
        if (noticeJob?.isActive == true || _migrationNotice.value != null) return
        noticeJob = viewModelScope.launch {
            val pending = try {
                environment.migrationNotice()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            if (pending != null && pending.changes.isNotEmpty()) {
                _migrationNotice.value = pending
            }
        }
    }
}

internal class AndroidModuleEnvironment(
    context: Context,
    private val client: ModuleApiClient
) : ModuleEnvironment {
    override val totalMemoryBytes: Long = ActivityManager.MemoryInfo().also { info ->
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.getMemoryInfo(info)
    }.totalMem

    override suspend fun availability(): ModuleAvailability {
        return try {
            client.get("/info")
            ModuleAvailability(ModuleConnectionState.READY)
        } catch (error: CancellationException) { throw error }
        catch (error: ModuleApiException) {
            ModuleAvailability(if (error.resultCode == "api.unauthorized") ModuleConnectionState.UNTRUSTED else ModuleConnectionState.UNAVAILABLE)
        }
    }

    override suspend fun reconnect(address: String) = client.reconnect(address)

    override suspend fun migrationNotice(): ConfigMigrationNotice? {
        val envelope = client.read<ConfigMigrationNoticeEnvelope>("/config/migration-notice")
        return if (envelope.pending && envelope.notice != null && envelope.notice.changes.isNotEmpty()) {
            envelope.notice
        } else {
            null
        }
    }

    override suspend fun dismissMigrationNotice() {
        client.delete("/config/migration-notice")
    }
}
