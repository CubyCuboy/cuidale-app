package com.example.cuidaleapp.censorship.domain.usecase

import com.example.cuidaleapp.censorship.data.model.CensoredWord
import com.example.cuidaleapp.censorship.data.model.CensorshipSyncResult
import com.example.cuidaleapp.censorship.data.repository.CensorshipRepository
import kotlinx.coroutines.delay

/**
 * Caso de uso para la sincronización robusta de la base de datos de censura.
 * Estrategia de Fallback en 3 Niveles:
 *  1. Sincronización Firebase Firestore por Hash SHA-256 + Deltas / Descarga Completa.
 *  2. Fallback a la última versión local válida guardada en disco si Firebase falla o se ha borrado la BD remota.
 *  3. Fallback a Verificación Exclusiva de Datos Sensibles (RUT, Teléfono, Email, Dirección) si no existe base local previa.
 */
class SyncCensorshipRulesUseCase(
    private val repository: CensorshipRepository
) {
    private val backoffDelaysMs = listOf(1000L, 3000L, 5000L)

    suspend operator fun invoke(): CensorshipSyncResult {
        val localWords = repository.getLocalWords()
        val localHash = repository.getLocalHash()

        return try {
            // 1. Obtener metadatos remotos desde Firebase Firestore
            val remoteMetadata = repository.fetchRemoteMetadata()

            // Si la colección remota fue borrada o no tiene registros
            if (remoteMetadata.hash.isBlank() && remoteMetadata.totalCount == 0) {
                return if (localWords.isNotEmpty()) {
                    // Fallback a versión local más reciente existente
                    CensorshipSyncResult.FallbackToCache(
                        lastValidHash = localHash,
                        totalWords = localWords.size,
                        errorMessage = "Base de datos remota vacía. Usando copia local en disco."
                    )
                } else {
                    // Fallback a Verificación Exclusiva de Datos Sensibles
                    CensorshipSyncResult.FallbackToSensitiveDataOnly(
                        reason = "Sin base de datos local ni remota. Validando únicamente datos sensibles (RUT, Teléfono, Email, Dirección)."
                    )
                }
            }

            // 2. Si los hashes coinciden y tenemos caché local -> Ahorro de ancho de banda
            if (remoteMetadata.hash.isNotBlank() && remoteMetadata.hash == localHash && localWords.isNotEmpty()) {
                return CensorshipSyncResult.UpToDate(
                    hash = localHash,
                    totalWords = localWords.size
                )
            }

            val localVersion = repository.getLocalVersion()
            var syncSuccess = false
            var finalWords = localWords.toMutableList()
            var calculatedHash = ""

            // 3. Intentar sincronización DELTA (hasta 3 intentos con exponential backoff)
            for (attempt in 0 until 3) {
                try {
                    val deltas = repository.fetchDeltas(localVersion)
                    finalWords = applyDeltas(localWords, deltas)
                    calculatedHash = repository.calculateHash(finalWords.map { it.word })

                    if (calculatedHash == remoteMetadata.hash) {
                        repository.saveLocalCache(finalWords, calculatedHash, remoteMetadata.version)
                        syncSuccess = true
                        return CensorshipSyncResult.Success(
                            newHash = calculatedHash,
                            wordsUpdatedCount = deltas.size,
                            isDelta = true
                        )
                    }
                } catch (_: Exception) {
                    // Reintentar en siguiente ciclo
                }

                if (attempt < backoffDelaysMs.size) {
                    delay(backoffDelaysMs[attempt])
                }
            }

            // 4. Si el delta falló o no coincide -> Intentar Descarga Completa desde Firebase
            if (!syncSuccess) {
                for (attempt in 0 until 3) {
                    try {
                        val fullList = repository.fetchFullDatabase()
                        val activeWords = fullList.filter { !it.isDeleted }
                        calculatedHash = repository.calculateHash(activeWords.map { it.word })

                        if (remoteMetadata.hash.isBlank() || calculatedHash == remoteMetadata.hash) {
                            repository.saveLocalCache(activeWords, calculatedHash, remoteMetadata.version)
                            return CensorshipSyncResult.Success(
                                newHash = calculatedHash,
                                wordsUpdatedCount = activeWords.size,
                                isDelta = false
                            )
                        }
                    } catch (_: Exception) {
                        // Reintentar
                    }

                    if (attempt < backoffDelaysMs.size) {
                        delay(backoffDelaysMs[attempt])
                    }
                }
            }

            // 5. Fallback si fallaron los reintentos
            if (localWords.isNotEmpty()) {
                CensorshipSyncResult.FallbackToCache(
                    lastValidHash = localHash,
                    totalWords = localWords.size,
                    errorMessage = "No se pudo sincronizar con Firebase. Usando última versión local válida."
                )
            } else {
                CensorshipSyncResult.FallbackToSensitiveDataOnly(
                    reason = "Fallo de sincronización sin caché previo. Validando datos sensibles por defecto."
                )
            }

        } catch (e: Exception) {
            // Manejo de modo offline o error de conexión
            if (localWords.isNotEmpty()) {
                CensorshipSyncResult.FallbackToCache(
                    lastValidHash = localHash,
                    totalWords = localWords.size,
                    errorMessage = "Modo offline: usando base de datos local en disco."
                )
            } else {
                CensorshipSyncResult.FallbackToSensitiveDataOnly(
                    reason = "Modo offline sin base de datos previa: validando datos sensibles por defecto (RUT, Teléfono, Email, Dirección)."
                )
            }
        }
    }

    private fun applyDeltas(local: List<CensoredWord>, deltas: List<CensoredWord>): MutableList<CensoredWord> {
        val wordMap = local.associateBy { it.id }.toMutableMap()
        deltas.forEach { delta ->
            if (delta.isDeleted) {
                wordMap.remove(delta.id)
            } else {
                wordMap[delta.id] = delta
            }
        }
        return wordMap.values.filter { !it.isDeleted }.toMutableList()
    }
}
