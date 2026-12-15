package com.example.cuidaleapp.censorship.data.repository

import com.example.cuidaleapp.censorship.data.local.CensorshipCacheStore
import com.example.cuidaleapp.censorship.data.model.CensoredWord
import com.example.cuidaleapp.censorship.data.model.CensorshipMetadata
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Repositorio para la gestión y sincronización de datos de censura entre Firestore y el almacenamiento local.
 */
class CensorshipRepository(
    private val firestore: FirebaseFirestore,
    private val cacheStore: CensorshipCacheStore
) {

    /**
     * Obtiene el documento de metadatos remoto desde Firestore (`censored_metadata/summary`).
     */
    suspend fun fetchRemoteMetadata(): CensorshipMetadata {
        val doc = firestore.collection("censored_metadata")
            .document("summary")
            .get()
            .await()

        if (!doc.exists()) {
            return CensorshipMetadata()
        }

        return CensorshipMetadata(
            hash = doc.getString("hash") ?: "",
            totalCount = doc.getLong("totalCount")?.toInt() ?: 0,
            version = doc.getLong("version") ?: 0L,
            lastUpdated = doc.getTimestamp("lastUpdated")
        )
    }

    /**
     * Descarga únicamente las modificaciones (deltas) ocurridas desde [sinceVersion].
     */
    suspend fun fetchDeltas(sinceVersion: Long): List<CensoredWord> {
        val snapshot = firestore.collection("censored_content")
            .whereGreaterThan("version", sinceVersion)
            .get()
            .await()

        return snapshot.documents.mapNotNull { doc ->
            val word = doc.getString("word") ?: return@mapNotNull null
            CensoredWord(
                id = doc.id,
                word = word,
                category = doc.getString("category") ?: "profanity",
                severity = doc.getString("severity") ?: "HIGH",
                version = doc.getLong("version") ?: 1L,
                isDeleted = doc.getBoolean("isDeleted") ?: false,
                updatedAt = doc.getTimestamp("updatedAt")
            )
        }
    }

    /**
     * Descarga la base de datos completa de palabras censuradas desde Firestore.
     */
    suspend fun fetchFullDatabase(): List<CensoredWord> {
        val snapshot = firestore.collection("censored_content")
            .get()
            .await()

        return snapshot.documents.mapNotNull { doc ->
            val word = doc.getString("word") ?: return@mapNotNull null
            CensoredWord(
                id = doc.id,
                word = word,
                category = doc.getString("category") ?: "profanity",
                severity = doc.getString("severity") ?: "HIGH",
                version = doc.getLong("version") ?: 1L,
                isDeleted = doc.getBoolean("isDeleted") ?: false,
                updatedAt = doc.getTimestamp("updatedAt")
            )
        }
    }

    /**
     * Obtiene las palabras censuradas almacenadas localmente.
     */
    fun getLocalWords(): List<CensoredWord> {
        return cacheStore.getWords()
    }

    /**
     * Obtiene el hash local almacenado.
     */
    fun getLocalHash(): String {
        return cacheStore.localHash
    }

    /**
     * Obtiene la versión local almacenada.
     */
    fun getLocalVersion(): Long {
        return cacheStore.localVersion
    }

    /**
     * Guarda la lista limpia en caché local y actualiza los metadatos.
     */
    fun saveLocalCache(words: List<CensoredWord>, newHash: String, version: Long) {
        cacheStore.saveWords(words, newHash, version)
    }

    /**
     * Calcula el hash SHA-256 local sobre un conjunto de palabras.
     */
    fun calculateHash(words: List<String>): String {
        return cacheStore.computeHash(words)
    }
}
