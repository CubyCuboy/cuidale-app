package com.example.cuidaleapp.censorship.data.model

import com.google.firebase.Timestamp

/**
 * Modelo de datos para un término o regla de censura en Firestore.
 */
data class CensoredWord(
    val id: String = "",
    val word: String = "",
    val category: String = "profanity", // profanity, sensitive, custom
    val severity: String = "HIGH",      // HIGH, MEDIUM, LOW
    val version: Long = 1L,
    val isDeleted: Boolean = false,
    val updatedAt: Timestamp? = null
)

/**
 * Metadata global almacenada en el documento Firestore `censored_metadata/summary`.
 * Permite al cliente verificar el estado del hash sin descargar toda la colección.
 */
data class CensorshipMetadata(
    val hash: String = "",
    val totalCount: Int = 0,
    val version: Long = 0L,
    val lastUpdated: Timestamp? = null
)

/**
 * Resultado de la sincronización de reglas de censura.
 */
sealed class CensorshipSyncResult {
    data class UpToDate(val hash: String, val totalWords: Int) : CensorshipSyncResult()
    data class Success(val newHash: String, val wordsUpdatedCount: Int, val isDelta: Boolean) : CensorshipSyncResult()
    data class FallbackToCache(val lastValidHash: String, val totalWords: Int, val errorMessage: String) : CensorshipSyncResult()
    data class FallbackToSensitiveDataOnly(val reason: String) : CensorshipSyncResult()
    data class Error(val exception: Throwable) : CensorshipSyncResult()
}

/**
 * Tipos de violaciones de censura y privacidad.
 */
enum class ViolationType(val title: String) {
    PROFANITY("Palabra No Permitida"),
    RUT("RUT Chileno Detectado"),
    PHONE("Número Telefónico Detectado"),
    EMAIL("Correo Electrónico Detectado"),
    ADDRESS("Dirección Postal Detectada")
}

/**
 * Representación de un segmento violatorio dentro del texto ingresado.
 */
data class TextViolation(
    val start: Int,
    val end: Int,
    val textSegment: String,
    val type: ViolationType,
    val explanation: String
)
