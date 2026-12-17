package com.example.cuidaleapp.ui.screens

import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.ui.components.TEXTO_FOTO_CUIDADOR
import com.example.cuidaleapp.ui.components.requisitosFicha
import com.example.cuidaleapp.ui.components.requisitosPerfil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompletarFichaTest {
    @Test
    fun fotoEspecialidadYCertificadoSonObligatorios() {
        val ficha = mapOf(
            "especializacion" to "Cuidador", "valorHoraReferencial" to 6000,
            "comunas" to listOf("Santiago"), "horarios" to listOf("Mañana"), "experiencia" to "Ejemplo"
        )
        val cuidador = UserData(rol = "cuidador")
        val sinFoto = requisitosFicha(cuidador, ficha)
        assertTrue(requisitosPerfil(cuidador).pendientes.any { it.texto == TEXTO_FOTO_CUIDADOR && it.critico })
        assertTrue(sinFoto.accionesNecesarias.any { it.texto == TEXTO_FOTO_CUIDADOR })
        assertEquals(100, sinFoto.informacionOpcional.progreso)

        val conFoto = cuidador.copy(fotoUrl = "foto-ejemplo")
        assertTrue(requisitosPerfil(conFoto).pendientes.none { it.texto == TEXTO_FOTO_CUIDADOR })
        val certificadoIncompleto = ficha + ("certificados" to listOf(mapOf("nombre" to "Ejemplo")))
        assertEquals(1, requisitosFicha(conFoto, certificadoIncompleto).accionesNecesarias.size)

        val conDocumento = ficha + ("certificados" to listOf(mapOf("storagePath" to "documento-ejemplo")))
        assertTrue(requisitosFicha(conFoto, conDocumento).accionesNecesarias.isEmpty())
        assertEquals(1, requisitosFicha(conFoto, conDocumento - "especializacion").accionesNecesarias.size)
        val sinOpcionales = conDocumento.filterKeys { it in listOf("especializacion", "certificados") }
        val estado = requisitosFicha(conFoto, sinOpcionales)
        assertTrue(estado.accionesNecesarias.isEmpty())
        assertEquals(0, estado.informacionOpcional.progreso)
    }

    @Test
    fun laFichaFamiliarNoRequiereFotoDePerfilNiCertificados() {
        val ficha = mapOf(
            "nombre_completo" to "Ejemplo", "edad" to "70", "genero" to "Otro",
            "region" to "Metropolitana", "comuna" to "Santiago", "calle" to "Ejemplo", "numero" to "1",
            "nivel_dependencia" to "Independiente", "movilidad" to "Normal", "comunicacion" to "Normal"
        )
        val representante = UserData(rol = "representante")
        assertEquals(100, requisitosFicha(representante, ficha).informacionOpcional.progreso)
        assertEquals(0, requisitosFicha(representante, null).informacionOpcional.progreso)
    }

    @Test
    fun nombreEdadComunaDireccionYDependenciaDelFamiliarSonObligatorios() {
        val representante = UserData(rol = "representante")
        val base = mapOf(
            "nombre_completo" to "Ejemplo", "edad" to "0", "region" to "Metropolitana",
            "comuna" to "Santiago", "calle" to "Ejemplo", "numero" to "1",
            "nivel_dependencia" to "Independiente"
        )
        val camposObligatorios = listOf("nombre_completo", "edad", "comuna", "calle", "numero", "nivel_dependencia")
        val estado = requisitosFicha(representante, base)
        assertTrue(estado.accionesNecesarias.isEmpty())
        assertEquals(0, estado.informacionOpcional.progreso)
        for (campo in camposObligatorios) {
            assertEquals(campo, 1, requisitosFicha(representante, base - campo).accionesNecesarias.size)
        }
        assertEquals(5, requisitosFicha(representante, null).accionesNecesarias.size)
    }
}
