package com.fanjv.netproxy.feature.kernel.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fanjv.netproxy.core.module.ServiceRepository
import com.fanjv.netproxy.core.api.ModuleApiException
import com.fanjv.netproxy.core.ui.userMessage
import com.fanjv.netproxy.core.config.ConfigRepository
import com.fanjv.netproxy.core.config.RemoteRuleUpdateResult
import com.fanjv.netproxy.feature.inbound.data.InboundRepository
import com.fanjv.netproxy.feature.inbound.data.InboundSwitchConfirmationRequired
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 通过 netproxyd 配置事务驱动 sing-box 配置工作台。 */
class SingBoxConfigViewModel(
    private val repository: ConfigRepository,
    private val serviceRepository: ServiceRepository,
    private val inboundRepository: InboundRepository,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val _state = MutableStateFlow(SingBoxConfigUiState())
    val state: StateFlow<SingBoxConfigUiState> = _state.asStateFlow()
    private var documentsRequest = 0L
    private var documentRequest = 0L
    private var documentsJob: Job? = null
    private var documentJob: Job? = null
    private val saveMutex = Mutex()
    private val dnsJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    fun refreshDocuments() {
        val request = ++documentsRequest
        documentsJob?.cancel()
        _state.update { it.copy(isLoadingDocuments = true, documentsError = false) }
        refreshRemoteRulesStatus()
        documentsJob = viewModelScope.launch {
            runCatching { repository.listDocuments() }
                .onSuccess { documents ->
                    ensureActive()
                    if (request != documentsRequest) return@onSuccess
                    _state.update {
                        it.copy(
                            documents = documents.map { document ->
                                SingBoxDocument(
                                    id = document.id,
                                    filename = document.filename,
                                    category = when {
                                        document.id == "inbound" || document.id.startsWith("inbound/") -> SingBoxDocumentCategory.Inbound
                                        document.category == "runtime" -> SingBoxDocumentCategory.Runtime
                                        else -> SingBoxDocumentCategory.Config
                                    },
                                    editable = document.editable,
                                    section = document.section
                                )
                            },
                            isLoadingDocuments = false,
                            documentsError = false
                        )
                    }
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    ensureActive()
                    if (request != documentsRequest) return@onFailure
                    _state.update {
                        it.copy(isLoadingDocuments = false, documentsError = true)
                    }
                }
        }
    }

    fun openDocument(id: String) {
        val request = ++documentRequest
        documentJob?.cancel()
        _state.update {
            it.copy(
                activeDocumentId = id,
                activeDocumentContent = "",
                activeDocumentRevision = "",
                isLoadingDocument = true,
                documentLoadError = false
            )
        }
        documentJob = viewModelScope.launch {
            runCatching { repository.readSnapshot(id) }
                .onSuccess { snapshot ->
                    ensureActive()
                    _state.update { state ->
                        if (request != documentRequest || state.activeDocumentId != id) state else state.copy(
                            activeDocumentContent = snapshot.content,
                            activeDocumentRevision = snapshot.revision,
                            isLoadingDocument = false,
                            documentLoadError = false
                        )
                    }
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    ensureActive()
                    _state.update { state ->
                        if (request != documentRequest || state.activeDocumentId != id) state else state.copy(
                            isLoadingDocument = false,
                            documentLoadError = true
                        )
                    }
                }
        }
    }

    fun saveDocument(
        id: String,
        content: String,
        expectedRevision: String,
        confirmBackendSwitch: Boolean = false,
        onComplete: (SingBoxDocumentSaveResult) -> Unit = {}
    ) {
        val request = ++documentRequest
        documentJob?.cancel()
        _state.update { it.copy(isLoadingDocument = false) }
        viewModelScope.launch {
            val result = runCatching {
                saveMutex.withLock {
                    ensureActive()
                    if (request != documentRequest) return@launch
                    val state = _state.value
                    check(state.activeDocumentId == id && expectedRevision.isNotEmpty())
                    if (id == "inbound" || id.startsWith("inbound/")) {
                        if (!confirmBackendSwitch && inboundRepository.requiresSwitchConfirmation(id, content)) {
                            ensureActive()
                            if (request == documentRequest) {
                                onComplete(SingBoxDocumentSaveResult(success = false, confirmationRequired = true))
                            }
                            return@launch
                        }
                        inboundRepository.apply(id, content, expectedRevision, confirmBackendSwitch).revision
                    } else repository.apply(id, content, expectedRevision)
                }
            }
            ensureActive()
            if (request != documentRequest) return@launch
            result
                .onSuccess { revision ->
                    _state.update { state ->
                        if (state.activeDocumentId != id) state else state.copy(
                            activeDocumentContent = content,
                            activeDocumentRevision = revision,
                            isLoadingDocument = false,
                            documentLoadError = false
                        )
                    }
                    onComplete(SingBoxDocumentSaveResult(success = true, revision = revision))
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    if (error is InboundSwitchConfirmationRequired) {
                        onComplete(SingBoxDocumentSaveResult(success = false, confirmationRequired = true))
                        return@onFailure
                    }
                    onComplete(
                        SingBoxDocumentSaveResult(
                            success = false,
                            errorMessage = error.userMessage(),
                            errorCode = (error as? ModuleApiException)?.resultCode.orEmpty(),
                            restored = false
                        )
                    )
                }
        }
    }

    fun checkConfig(onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val result = runCatching { repository.check() }
            ensureActive()
            result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            onComplete(result.isSuccess)
        }
    }

    fun refreshRemoteRulesStatus() {
        viewModelScope.launch {
            runCatching { repository.remoteRulesLastUpdated() }
                .onSuccess { updated ->
                    ensureActive()
                    _state.update { it.copy(remoteRulesLastUpdated = updated) }
                }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    fun updateRemoteRules(onComplete: (Result<RemoteRuleUpdateResult>) -> Unit = {}) {
        if (_state.value.isUpdatingRemoteRules) return
        _state.update { it.copy(isUpdatingRemoteRules = true) }
        viewModelScope.launch {
            val result = runCatching { repository.updateRemoteRules() }
            ensureActive()
            result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            val latest = runCatching { repository.remoteRulesLastUpdated() }.getOrNull()
            _state.update {
                it.copy(
                    isUpdatingRemoteRules = false,
                    remoteRulesLastUpdated = latest ?: it.remoteRulesLastUpdated,
                )
            }
            onComplete(result)
        }
    }

    fun refreshDnsStrategy() {
        viewModelScope.launch {
            runCatching {
                val snapshot = repository.readSnapshot(DNS_DOCUMENT_ID)
                val root = dnsJson.parseToJsonElement(snapshot.content).jsonObject
                root["dns"]?.jsonObject?.get("strategy")?.jsonPrimitive?.contentOrNull == "ipv4_only"
            }.onSuccess { ipv4Only ->
                ensureActive()
                _state.update {
                    it.copy(
                        ipv4OnlyDns = ipv4Only,
                        hasLoadedDnsStrategy = true,
                    )
                }
            }.onFailure { error ->
                if (error is CancellationException) throw error
            }
        }
    }

    fun setIpv4OnlyDns(enabled: Boolean, onComplete: (Result<Boolean>) -> Unit = {}) {
        if (_state.value.isUpdatingDnsStrategy) return
        _state.update { it.copy(isUpdatingDnsStrategy = true) }
        viewModelScope.launch {
            val result = runCatching {
                saveMutex.withLock {
                    val snapshot = repository.readSnapshot(DNS_DOCUMENT_ID)
                    val root = dnsJson.parseToJsonElement(snapshot.content).jsonObject
                    val currentDns = root["dns"]?.jsonObject ?: buildJsonObject {}
                    val updatedDns = JsonObject(
                        currentDns.toMutableMap().apply {
                            put("strategy", JsonPrimitive(if (enabled) "ipv4_only" else "prefer_ipv4"))
                        }
                    )
                    val updatedRoot = JsonObject(
                        root.toMutableMap().apply {
                            put("dns", updatedDns)
                        }
                    )
                    val updatedContent = dnsJson.encodeToString(JsonObject.serializer(), updatedRoot)
                    repository.apply(DNS_DOCUMENT_ID, updatedContent, snapshot.revision)
                    enabled
                }
            }
            ensureActive()
            result.onSuccess { applied ->
                _state.update {
                    it.copy(
                        ipv4OnlyDns = applied,
                        hasLoadedDnsStrategy = true,
                        isUpdatingDnsStrategy = false,
                    )
                }
                onComplete(Result.success(applied))
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _state.update { it.copy(isUpdatingDnsStrategy = false) }
                onComplete(Result.failure(error))
            }
        }
    }

    fun restartService() {
        viewModelScope.launch {
            runCatching { serviceRepository.action("restart") }
                .onFailure { if (it is CancellationException) throw it }
            ensureActive()
        }
    }

    companion object {
        private const val DNS_DOCUMENT_ID = "singbox/dns"
    }
}
