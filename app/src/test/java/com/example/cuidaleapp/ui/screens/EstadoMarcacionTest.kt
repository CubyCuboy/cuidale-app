package com.example.cuidaleapp.ui.screens

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class EstadoMarcacionTest {
    private val dia = LocalDate.of(2026, 12, 16)
    private val zona = ZoneId.of("America/Santiago")

    @Test
    fun cambiaEstadoConElHorarioYLaMarcacion() {
        val turno = TurnoProgramado(entrada = "08:00", salida = "16:15")
        assertEquals(EstadoMarcacion.PENDIENTE, turno.estadoMarcacion(dia, dia.atTime(8, 0).atZone(zona)))
        assertEquals(EstadoMarcacion.ATRASADO, turno.estadoMarcacion(dia, dia.atTime(8, 1).atZone(zona)))
        val salida = dia.atTime(16, 15).atZone(zona)
        assertEquals(EstadoMarcacion.PERDIDO, turno.estadoMarcacion(dia, salida))
        assertEquals(EstadoMarcacion.EN_TURNO, turno.estadoMarcacion(dia, salida, "en_curso"))
        assertEquals(EstadoMarcacion.TERMINADO, turno.estadoMarcacion(dia, salida, "cerrado"))
    }

    @Test
    fun elAtrasoSinEntradaSeDetieneALaSalidaInclusoEnUnTurnoNocturno() {
        val turno = TurnoProgramado(entrada = "22:00", salida = "06:15")
        val manana = dia.plusDays(1)
        val ahora = manana.atTime(8, 30).atZone(zona)
        assertEquals("8 h 15 min", formatoAtraso(turno.minutosDeAtraso(dia, ahora)))
        val entradaReal = dia.atTime(23, 35).atZone(zona)
        assertEquals("1 h 35 min", formatoAtraso(turno.minutosDeAtraso(dia, ahora, entradaReal)))
    }
}
