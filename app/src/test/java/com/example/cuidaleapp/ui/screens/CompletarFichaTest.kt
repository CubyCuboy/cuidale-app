package com.example.cuidaleapp.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletarFichaTest {
    @Test
    fun elCuidadorNecesitaUnDocumentoGuardadoParaCompletarTodosLosPasos() {
        val ficha = mapOf(
            "especializacion" to "Cuidador",
            "descripcion" to "Presentación de ejemplo",
            "comunas" to listOf("Santiago"),
            "horarios" to listOf("Mañana")
        )
        val pasos = pasosCompletarFicha("cuidador", ficha + ("certificados" to listOf(mapOf("nombre" to "Curso"))))
        assertEquals(3, pasos.count { it.completo })
        assertTrue(pasos.single { !it.completo }.certificado)

        val conDocumento = ficha + ("certificados" to listOf(mapOf("storagePath" to "ruta-de-ejemplo")))
        assertTrue(pasosCompletarFicha("cuidador", conDocumento).all { it.completo })
    }

    @Test
    fun elRepresentanteCompletaLaFichaDelFamiliarSinCertificados() {
        val ficha = mapOf(
            "nombre_completo" to "Ejemplo", "edad" to "70", "genero" to "Otro",
            "region" to "Metropolitana", "comuna" to "Santiago", "calle" to "Ejemplo", "numero" to "1",
            "nivel_dependencia" to "Independiente", "movilidad" to "Normal", "comunicacion" to "Normal"
        )
        val pasos = pasosCompletarFicha("representante", ficha)
        assertEquals(3, pasos.size)
        assertTrue(pasos.all { it.completo && !it.certificado })
        assertTrue(pasosCompletarFicha("representante", null).none { it.completo })
    }
}
