package com.example.cuidaleapp.censorship.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.cuidaleapp.censorship.data.model.CensoredWord
import com.example.cuidaleapp.censorship.data.model.CensorshipSyncResult
import com.example.cuidaleapp.censorship.domain.usecase.SyncCensorshipRulesUseCase
import com.example.cuidaleapp.censorship.domain.usecase.ValidateChatMessageUseCase
import com.example.cuidaleapp.censorship.presentation.model.CensorshipInputState
import com.example.cuidaleapp.censorship.presentation.model.CensorshipSyncUIStatus
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel responsable de la gestión de reglas de censura, sincronización en segundo plano y
 * validación asíncrona del input en tiempo real con debounce de 300ms.
 */
@OptIn(FlowPreview::class)
class CensorshipViewModel(
    private val syncCensorshipRulesUseCase: SyncCensorshipRulesUseCase,
    private val validateChatMessageUseCase: ValidateChatMessageUseCase,
    initialCensoredWords: List<CensoredWord> = emptyList()
) : ViewModel() {

    private val _uiState = MutableStateFlow(CensorshipInputState())
    val uiState: StateFlow<CensorshipInputState> = _uiState.asStateFlow()

    private val _textInputFlow = MutableStateFlow("")
    private var cachedCensoredWords: List<CensoredWord> = initialCensoredWords

    init {
        // 1. Iniciar sincronización de reglas al instanciar
        syncRules()

        // 2. Observar cambios en el input con debounce de 300ms para no sobrecargar el hilo de UI
        viewModelScope.launch {
            _textInputFlow
                .debounce(300L)
                .distinctUntilChanged()
                .collect { text ->
                    validateInput(text)
                }
        }
    }

    /**
     * Actualiza el texto ingresado por el usuario de forma inmediata en la UI y desencadena
     * la validación debounced.
     */
    fun onInputTextChanged(newText: String) {
        _textInputFlow.value = newText
        _uiState.update { currentState ->
            currentState.copy(
                inputText = newText,
                isValidating = true,
                canSend = false,
                isWarningDismissed = if (newText.isEmpty()) false else currentState.isWarningDismissed
            )
        }
    }

    /**
     * Ejecuta la validación asíncrona del texto ingresado contra las reglas locales cargadas.
     */
    private fun validateInput(text: String) {
        val result = validateChatMessageUseCase(text, cachedCensoredWords)
        val wasValidBefore = _uiState.value.validationResult.isValid
        val isNewlyViolated = wasValidBefore && !result.isValid

        _uiState.update { currentState ->
            currentState.copy(
                isValidating = false,
                validationResult = result,
                canSend = result.isValid && text.isNotBlank(),
                newlyDetectedViolation = isNewlyViolated
            )
        }
    }

    /**
     * Permite al usuario descartar temporalmente la advertencia estilo Discord.
     */
    fun dismissWarning() {
        _uiState.update { it.copy(isWarningDismissed = true) }
    }

    /**
     * Limpia la marca de nueva violación tras activar el feedback háptico.
     */
    fun onHapticFeedbackHandled() {
        _uiState.update { it.copy(newlyDetectedViolation = false) }
    }

    /**
     * Inicia la sincronización de reglas de censura contra Firestore.
     */
    fun syncRules() {
        viewModelScope.launch {
            _uiState.update { it.copy(syncStatus = CensorshipSyncUIStatus.Syncing) }

            when (val result = syncCensorshipRulesUseCase()) {
                is CensorshipSyncResult.UpToDate -> {
                    _uiState.update {
                        it.copy(syncStatus = CensorshipSyncUIStatus.Success("Reglas al día (Hash verificado)"))
                    }
                }
                is CensorshipSyncResult.Success -> {
                    _uiState.update {
                        it.copy(syncStatus = CensorshipSyncUIStatus.Success("Sincronizadas ${result.wordsUpdatedCount} reglas"))
                    }
                }
                is CensorshipSyncResult.FallbackToCache -> {
                    _uiState.update {
                        it.copy(syncStatus = CensorshipSyncUIStatus.Fallback(result.errorMessage))
                    }
                }
                is CensorshipSyncResult.FallbackToSensitiveDataOnly -> {
                    cachedCensoredWords = emptyList()
                    _uiState.update {
                        it.copy(syncStatus = CensorshipSyncUIStatus.FallbackSensitiveDataOnly(result.reason))
                    }
                }
                is CensorshipSyncResult.Error -> {
                    _uiState.update {
                        it.copy(syncStatus = CensorshipSyncUIStatus.Error("Error al sincronizar: ${result.exception.message}"))
                    }
                }
            }

            // Re-validar el texto actual si las reglas cambiaron
            validateInput(_textInputFlow.value)
        }
    }
}
