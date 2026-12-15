package com.example.cuidaleapp.censorship.presentation.model

import com.example.cuidaleapp.censorship.data.model.TextViolation
import com.example.cuidaleapp.censorship.domain.usecase.ValidationResult

/**
 * Estado visual de la sincronización de reglas.
 */
sealed class CensorshipSyncUIStatus {
    object Idle : CensorshipSyncUIStatus()
    object Syncing : CensorshipSyncUIStatus()
    data class Success(val message: String) : CensorshipSyncUIStatus()
    data class Fallback(val message: String) : CensorshipSyncUIStatus()
    data class FallbackSensitiveDataOnly(val message: String) : CensorshipSyncUIStatus()
    data class Error(val message: String) : CensorshipSyncUIStatus()
}

/**
 * Estado completo del input de chat con censura y validación en tiempo real.
 */
data class CensorshipInputState(
    val inputText: String = "",
    val isValidating: Boolean = false,
    val validationResult: ValidationResult = ValidationResult(
        isValid = true,
        violations = emptyList(),
        hasProfanity = false,
        hasSensitiveData = false
    ),
    val isWarningDismissed: Boolean = false,
    val canSend: Boolean = false,
    val syncStatus: CensorshipSyncUIStatus = CensorshipSyncUIStatus.Idle,
    val newlyDetectedViolation: Boolean = false
) {
    val hasViolations: Boolean
        get() = !validationResult.isValid

    val violations: List<TextViolation>
        get() = validationResult.violations
}
