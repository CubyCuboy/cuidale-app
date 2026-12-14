package com.example.cuidaleapp.utils

internal fun normalizarAlergias(valor: Any?): List<String> {
    val entradas = when (valor) {
        is List<*> -> valor.filterIsInstance<String>()
        is String -> valor.split(',', ';', '\n')
        else -> emptyList()
    }
    return entradas.map(String::trim).filter(String::isNotBlank).distinctBy { it.lowercase() }
}
