package com.example.cuidaleapp.utils

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

internal fun normalizarAlergias(valor: Any?): List<String> {
    val entradas = when (valor) {
        is List<*> -> valor.filterIsInstance<String>()
        is String -> valor.split(',', ';', '\n')
        else -> emptyList()
    }
    return entradas.map(String::trim).filter(String::isNotBlank).distinctBy { it.lowercase() }
}

/**
 * Datos de salud del paciente. Se guardan en fichas_salud_privada/{uid}, que solo puede leer el titular
 * y el cuidador con un contrato activo con él; nunca en la ficha pública.
 */
internal object SaludPrivada {
    // Datos de salud y la dirección exacta del domicilio (calle, número, depto): solo los ve el titular
    // y el cuidador con contrato activo. La comuna y la región siguen siendo públicas.
    val CAMPOS = setOf(
        "alergias", "enfermedades", "enfermedad_otro", "discapacidades", "discapacidad_otro", "condiciones", "medicamentos",
        "calle", "numero", "depto"
    )

    private fun ref(uid: String) = FirebaseFirestore.getInstance()
        .collection("fichas").document(uid)
        .collection("salud_privada").document("actual")

    /** Devuelve los datos de salud, o null si el usuario no tiene permiso para verlos. */
    suspend fun cargar(uid: String): Map<String, Any>? {
        if (uid.isBlank()) return null
        return try {
            val doc = ref(uid).get().await()
            (doc.data ?: emptyMap()).filterKeys { it in CAMPOS }
        } catch (e: FirebaseFirestoreException) {
            null
        }
    }

    /** Mezcla los datos privados en la ficha y quita de ella cualquier dato de salud antiguo si no hay permiso. */
    suspend fun completarFicha(uid: String, ficha: Map<String, Any>): Map<String, Any> {
        val privados = cargar(uid) ?: return ficha.filterKeys { it !in CAMPOS }
        return ficha + privados
    }

    /** Mueve a la ficha privada los datos de salud que fichas anteriores guardaban en la ficha pública. */
    suspend fun migrar(uid: String, ficha: Map<String, Any>) {
        val antiguos = ficha.filterKeys { it in CAMPOS }
        if (antiguos.isEmpty()) return
        val db = FirebaseFirestore.getInstance()
        val existentes = cargar(uid) ?: emptyMap()
        // Lo que ya está en la ficha privada es más reciente que la copia antigua de la ficha pública.
        val privados = antiguos.filterKeys { it !in existentes }.toMutableMap<String, Any>()
        privados["alergias"]?.let { privados["alergias"] = normalizarAlergias(it) }
        val batch = db.batch()
        batch.set(ref(uid), privados, SetOptions.merge())
        batch.update(db.collection("fichas").document(uid), antiguos.keys.associateWith { FieldValue.delete() })
        batch.commit().await()
    }
}
