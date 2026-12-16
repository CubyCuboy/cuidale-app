package com.example.cuidaleapp.models

data class ChatMessage(
    val id: String = "",
    val senderId: String = "",
    val text: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val pinned: Boolean = false,
    val imageUrl: String? = null,
    val videoUrl: String? = null,
    val fileUrl: String? = null,
    val fileName: String? = null,
    val replyToId: String? = null,
    val replyToText: String? = null,
    val replyToName: String? = null,
    val type: String = "text",
    val metadata: Map<String, String> = emptyMap(),
    val readBy: Map<String, Boolean> = emptyMap(),
    // Lo marca el servidor al borrar un mensaje con datos sensibles (functions/censura.js).
    val censura: String? = null
)

/**
 * Mensaje de aviso (se dibuja centrado, sin burbuja). Los registros de contrato los escribe el backend con
 * senderId "system". Los avisos que genera la app (fijar un mensaje, tareas masivas) van con el uid real del
 * autor y la marca metadata["aviso"], porque las reglas solo dejan escribir mensajes propios: así nadie puede
 * falsificar un registro del sistema.
 */
val ChatMessage.esAviso: Boolean
    get() = senderId == "system" || metadata["aviso"] == "true"
