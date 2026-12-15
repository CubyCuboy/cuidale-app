package com.example.cuidaleapp.censorship.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.cuidaleapp.censorship.data.model.CensoredWord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Almacenamiento local persistente para las palabras censuradas y metadatos de sincronización.
 * Utiliza SharedPreferences para metadatos (hash, versión) y archivo JSON en disco para la lista.
 */
class CensorshipCacheStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("censorship_prefs", Context.MODE_PRIVATE)

    private val cacheFile: File = File(context.filesDir, "censored_words_cache.json")

    companion object {
        private const val KEY_LOCAL_HASH = "key_local_hash"
        private const val KEY_LOCAL_VERSION = "key_local_version"
        private const val KEY_LAST_SYNC_TIME = "key_last_sync_time"
    }

    var localHash: String
        get() = prefs.getString(KEY_LOCAL_HASH, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LOCAL_HASH, value).apply()

    var localVersion: Long
        get() = prefs.getLong(KEY_LOCAL_VERSION, 0L)
        set(value) = prefs.edit().putLong(KEY_LOCAL_VERSION, value).apply()

    var lastSyncTime: Long
        get() = prefs.getLong(KEY_LAST_SYNC_TIME, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC_TIME, value).apply()

    /**
     * Guarda la lista completa de palabras censuradas en disco.
     */
    @Synchronized
    fun saveWords(words: List<CensoredWord>, newHash: String, version: Long) {
        runCatching {
            val jsonArray = JSONArray()
            words.forEach { word ->
                if (!word.isDeleted) {
                    val obj = JSONObject().apply {
                        put("id", word.id)
                        put("word", word.word)
                        put("category", word.category)
                        put("severity", word.severity)
                        put("version", word.version)
                    }
                    jsonArray.put(obj)
                }
            }
            cacheFile.writeText(jsonArray.toString())
            localHash = newHash
            localVersion = version
            lastSyncTime = System.currentTimeMillis()
        }
    }

    /**
     * Carga las palabras censuradas almacenadas localmente.
     */
    @Synchronized
    fun getWords(): List<CensoredWord> {
        if (!cacheFile.exists()) return emptyList()
        return runCatching {
            val content = cacheFile.readText()
            val jsonArray = JSONArray(content)
            val list = mutableListOf<CensoredWord>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    CensoredWord(
                        id = obj.optString("id"),
                        word = obj.optString("word"),
                        category = obj.optString("category", "profanity"),
                        severity = obj.optString("severity", "HIGH"),
                        version = obj.optLong("version", 1L),
                        isDeleted = false
                    )
                )
            }
            list
        }.getOrElse { emptyList() }
    }

    /**
     * Calcula el hash SHA-256 de una lista de palabras ordenadas alfabéticamente.
     */
    fun computeHash(words: List<String>): String {
        val sortedString = words.map { it.lowercase().trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
            .joinToString("|")

        val bytes = MessageDigest.getInstance("SHA-256").digest(sortedString.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
