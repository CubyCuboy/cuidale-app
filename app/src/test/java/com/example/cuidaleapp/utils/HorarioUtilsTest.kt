package com.example.cuidaleapp.utils

import com.example.cuidaleapp.models.EstadoAtencionFeriado
import com.example.cuidaleapp.models.FeriadoConfig
import com.example.cuidaleapp.models.FrecuenciaPago
import com.example.cuidaleapp.models.ModificacionHorario
import com.example.cuidaleapp.models.PatronSemanal
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.models.TipoDuracion
import com.example.cuidaleapp.models.TipoModificacionHorario
import com.example.cuidaleapp.models.Turno
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Date

class HorarioUtilsTest {

    private fun ts(date: LocalDate): Timestamp =
        Timestamp(Date.from(date.atStartOfDay(HorarioUtils.ZONA_CHILE).toInstant()))

    @Test
    fun vigenciaIncluyeLosLimitesYRespetaElTerminoEfectivo() {
        val inicio = LocalDate.of(2026, 6, 10)
        val fin = inicio.plusMonths(2)
        val corto = SolicitudCuidado(
            tipoDuracion = TipoDuracion.TEMPORAL_CORTO.name,
            diasPlanificados = listOf(inicio.toString(), inicio.plusDays(2).toString())
        )
        val largo = SolicitudCuidado(
            tipoDuracion = TipoDuracion.PLAZO_FIJO.name,
            fechaInicio = ts(inicio),
            fechaFin = ts(fin)
        )
        assertFalse(inicio.minusDays(1) in HorarioUtils.vigenciaContrato(corto))
        assertTrue(inicio.plusDays(2) in HorarioUtils.vigenciaContrato(corto))
        assertFalse(inicio.plusDays(3) in HorarioUtils.vigenciaContrato(corto))

        assertTrue(inicio in HorarioUtils.vigenciaContrato(largo))
        assertTrue(fin in HorarioUtils.vigenciaContrato(largo))
        assertFalse(fin.plusDays(1) in HorarioUtils.vigenciaContrato(largo))
        val termino = inicio.plusDays(5)
        val cerrado = largo.copy(fechaEfectivaTermino = termino.toString())
        assertTrue(termino in HorarioUtils.vigenciaContrato(cerrado))
        assertFalse(termino.plusDays(1) in HorarioUtils.vigenciaContrato(cerrado))
        val indefinido = largo.copy(tipoDuracion = TipoDuracion.INDEFINIDO.name, esIndefinido = true)
        assertTrue(fin.plusYears(1) in HorarioUtils.vigenciaContrato(indefinido))
    }

    @Test
    fun `obtenerFeriadosChile incluye los 5 irrenunciables y Viernes Santo`() {
        val feriados2026 = HorarioUtils.obtenerFeriadosChile(2026)
        val irrenunciables = feriados2026.filter { it.irrenunciable }.map { it.fecha }

        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 5, 1),
                LocalDate.of(2026, 9, 18),
                LocalDate.of(2026, 9, 19),
                LocalDate.of(2026, 12, 25)
            ),
            irrenunciables
        )
        // Pascua 2026 es 5 de abril -> Viernes Santo es 3 de abril
        val viernesSanto = feriados2026.find { it.nombre == "Viernes Santo" }
        assertNotNull(viernesSanto)
        assertEquals(LocalDate.of(2026, 4, 3), viernesSanto?.fecha)
        assertFalse(viernesSanto?.irrenunciable ?: true)
    }

    @Test
    fun `esRangoCortoMenorUnMes clasifica correctamente`() {
        val inicio = LocalDate.of(2026, 6, 1)
        assertTrue(HorarioUtils.esRangoCortoMenorUnMes(inicio, LocalDate.of(2026, 6, 30)))
        assertFalse(HorarioUtils.esRangoCortoMenorUnMes(inicio, LocalDate.of(2026, 7, 1)))
        assertFalse(HorarioUtils.esRangoCortoMenorUnMes(inicio, LocalDate.of(2026, 9, 1)))
    }

    @Test
    fun `calcularHorasTurno soporta horario diurno y nocturno con cruce de medianoche`() {
        assertEquals(9.0, HorarioUtils.calcularHorasTurno("08:00", "17:00"), 0.01)
        assertEquals(12.0, HorarioUtils.calcularHorasTurno("20:00", "08:00"), 0.01)
        assertFalse(HorarioUtils.esHorarioTurnoValido("08:00", "08:30"))
        assertTrue(HorarioUtils.esHorarioTurnoValido("08:00", "09:00"))
    }

    @Test
    fun `frecuencias de pago se ofrecen segun la duracion del servicio`() {
        val inicio = LocalDate.of(2026, 12, 12)
        // 2 días: solo por turno y pago total
        assertTrue(HorarioUtils.frecuenciaPermitida(FrecuenciaPago.POR_TURNO, inicio, inicio.plusDays(1)))
        assertTrue(HorarioUtils.frecuenciaPermitida(FrecuenciaPago.PAGO_TOTAL, inicio, inicio.plusDays(1)))
        assertFalse(HorarioUtils.frecuenciaPermitida(FrecuenciaPago.SEMANAL, inicio, inicio.plusDays(1)))
        // 7 días: semanal sí, quincenal no
        assertTrue(HorarioUtils.frecuenciaPermitida(FrecuenciaPago.SEMANAL, inicio, inicio.plusDays(6)))
        assertFalse(HorarioUtils.frecuenciaPermitida(FrecuenciaPago.QUINCENAL, inicio, inicio.plusDays(6)))
        // 15 días: quincenal sí, mensual no
        assertTrue(HorarioUtils.frecuenciaPermitida(FrecuenciaPago.QUINCENAL, inicio, inicio.plusDays(14)))
        assertFalse(HorarioUtils.frecuenciaPermitida(FrecuenciaPago.MENSUAL, inicio, inicio.plusDays(14)))
        // 1 mes o más: mensual sí; sin término (indefinido) todo se permite
        assertTrue(HorarioUtils.frecuenciaPermitida(FrecuenciaPago.MENSUAL, inicio, inicio.plusMonths(1)))
        assertTrue(HorarioUtils.frecuenciaPermitida(FrecuenciaPago.MENSUAL, inicio, null))
    }

    @Test
    fun `esHorarioTurnoValido rechaza salida igual o anterior a la entrada`() {
        assertFalse(HorarioUtils.esHorarioTurnoValido("12:00", "11:59"))
        assertFalse(HorarioUtils.esHorarioTurnoValido("12:00", "12:00"))
        assertFalse(HorarioUtils.esHorarioTurnoValido("20:00", "08:00"))
        assertTrue(HorarioUtils.esHorarioTurnoValido("12:00", "20:00"))
    }

    @Test
    fun `validarPatronMax6Dias respeta regla de descanso obligatorio`() {
        assertFalse(HorarioUtils.validarPatronMax6Dias(emptyList()))
        assertTrue(HorarioUtils.validarPatronMax6Dias(listOf(1, 2, 3, 4, 5, 6)))
        assertFalse(HorarioUtils.validarPatronMax6Dias(listOf(1, 2, 3, 4, 5, 6, 7)))

        val semanaFull = (0..6).map { LocalDate.of(2026, 6, 1).plusDays(it.toLong()) }.toSet()
        assertEquals(1, HorarioUtils.semanasConMasDe6Dias(semanaFull).size)
    }

    @Test
    fun `proyectarTurnos aplica semana especial y vuelve al patron base luego`() {
        val inicio = LocalDate.of(2026, 6, 1) // Lunes
        val sol = SolicitudCuidado(
            id = "sol-1",
            tipoDuracion = TipoDuracion.PLAZO_FIJO.name,
            fechaInicio = ts(inicio),
            fechaFin = ts(LocalDate.of(2026, 7, 31)),
            horarioStr = "De 08:00 a 16:00",
            patronSemanal = PatronSemanal(
                diasSemana = listOf(1, 3, 5), // Lun, Mie, Vie
                horaEntrada = "08:00",
                horaSalida = "16:00"
            ),
            modificaciones = listOf(
                ModificacionHorario(
                    id = "m1",
                    tipo = TipoModificacionHorario.SEMANA_ESPECIAL.name,
                    fechaAfectada = "2026-06-08", // Semana del 8 al 14 de junio
                    motivo = "Control médico semanal",
                    estado = "ACEPTADO",
                    diasSemana = listOf(2, 4), // Mar, Jue
                    nuevoHorarioEntrada = "10:00",
                    nuevoHorarioSalida = "14:00"
                )
            )
        )

        val turnos = HorarioUtils.proyectarTurnos(sol, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 21))

        // Semana 1 (patron base): Lun 1, Mie 3, Vie 5
        assertTrue(turnos.any { it.fecha == LocalDate.of(2026, 6, 1) && it.horaEntrada == "08:00" })
        // Semana 2 (semana especial): Mar 9 y Jue 11 de 10:00 a 14:00, NO Lun 8
        assertFalse(turnos.any { it.fecha == LocalDate.of(2026, 6, 8) })
        val mar9 = turnos.find { it.fecha == LocalDate.of(2026, 6, 9) }
        assertNotNull(mar9)
        assertEquals(EstadoTurnoProyectado.MODIFICADO, mar9?.estado)
        assertEquals(4.0, mar9?.horas ?: 0.0, 0.01)
        // Semana 3 (regresa al patron base): Lun 15
        val lun15 = turnos.find { it.fecha == LocalDate.of(2026, 6, 15) }
        assertEquals(EstadoTurnoProyectado.PROGRAMADO, lun15?.estado)
        assertEquals("08:00", lun15?.horaEntrada)
    }

    @Test
    fun `proyectarTurnos aplica nuevo patron permanente y dia puntual cancelado`() {
        val sol = SolicitudCuidado(
            id = "sol-2",
            tipoDuracion = TipoDuracion.INDEFINIDO.name,
            esIndefinido = true,
            fechaInicio = ts(LocalDate.of(2026, 6, 1)),
            patronSemanal = PatronSemanal(listOf(1, 2, 3, 4, 5), "09:00", "18:00"),
            modificaciones = listOf(
                ModificacionHorario(
                    id = "m-perm",
                    tipo = TipoModificacionHorario.NUEVO_PATRON_PERMANENTE.name,
                    fechaAfectada = "2026-06-15",
                    fechaAplicacionNuevoPatron = "2026-06-15",
                    motivo = "Cambio definitivo de jornada",
                    estado = "ACEPTADO",
                    diasSemana = listOf(1, 3, 5),
                    nuevoHorarioEntrada = "07:00",
                    nuevoHorarioSalida = "15:00"
                ),
                ModificacionHorario(
                    id = "m-cancel",
                    tipo = TipoModificacionHorario.DIA_PUNTUAL.name,
                    fechaAfectada = "2026-06-17",
                    motivo = "Viaje familiar",
                    estado = "ACEPTADO",
                    cancelaTurno = true
                )
            )
        )

        val turnos = HorarioUtils.proyectarTurnos(sol, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 21))

        // Antes del 15 de junio: Martes 9 trabaja 09:00-18:00
        assertEquals("09:00", turnos.find { it.fecha == LocalDate.of(2026, 6, 9) }?.horaEntrada)
        // Desde 15 de junio: Lunes 15 trabaja 07:00-15:00, Martes 16 no trabaja
        assertEquals("07:00", turnos.find { it.fecha == LocalDate.of(2026, 6, 15) }?.horaEntrada)
        assertFalse(turnos.any { it.fecha == LocalDate.of(2026, 6, 16) })
        // Miércoles 17 cancelado puntualmente
        val mie17 = turnos.find { it.fecha == LocalDate.of(2026, 6, 17) }
        assertEquals(EstadoTurnoProyectado.CANCELADO, mie17?.estado)
        assertFalse(mie17?.esLaborable ?: true)
    }

    @Test
    fun `feriado irrenunciable se bloquea por defecto y se habilita solo con acuerdo excepcional`() {
        val septiembre18 = LocalDate.of(2026, 9, 18) // Viernes
        val solBloqueado = SolicitudCuidado(
            id = "sol-fer-1",
            tipoDuracion = TipoDuracion.INDEFINIDO.name,
            esIndefinido = true,
            fechaInicio = ts(LocalDate.of(2026, 9, 1)),
            patronSemanal = PatronSemanal(listOf(5), "09:00", "17:00")
        )
        val turnoBloq = HorarioUtils.proyectarTurnos(solBloqueado, septiembre18, septiembre18).single()
        assertEquals(EstadoTurnoProyectado.FERIADO_BLOQUEADO, turnoBloq.estado)
        assertFalse(turnoBloq.esLaborable)

        val solExcepcional = solBloqueado.copy(
            configuracionFeriados = mapOf(
                "2026-09-18" to FeriadoConfig(
                    fecha = "2026-09-18",
                    nombre = "Independencia Nacional",
                    esIrrenunciable = true,
                    estadoAtencion = EstadoAtencionFeriado.HORARIO_ESPECIAL.name,
                    horaEntradaEspecial = "10:00",
                    horaSalidaEspecial = "14:00",
                    recargoAcordado = true
                )
            )
        )
        val turnoAcordado = HorarioUtils.proyectarTurnos(solExcepcional, septiembre18, septiembre18).single()
        assertEquals(EstadoTurnoProyectado.FERIADO_ESPECIAL, turnoAcordado.estado)
        assertTrue(turnoAcordado.esLaborable)
        assertEquals(4.0, turnoAcordado.horas, 0.01)
    }

    @Test
    fun `feriado comun respeta configuracion de descanso o horario especial`() {
        val mayo21 = LocalDate.of(2026, 5, 21) // Jueves
        val base = SolicitudCuidado(
            id = "sol-fer-comun",
            tipoDuracion = TipoDuracion.INDEFINIDO.name,
            esIndefinido = true,
            fechaInicio = ts(LocalDate.of(2026, 5, 1)),
            patronSemanal = PatronSemanal(listOf(4), "08:00", "16:00")
        )

        val conDescanso = base.copy(
            configuracionFeriados = mapOf(
                "2026-05-21" to FeriadoConfig(
                    fecha = "2026-05-21",
                    nombre = "Día de las Glorias Navales",
                    esIrrenunciable = false,
                    estadoAtencion = EstadoAtencionFeriado.NO_TRABAJA.name
                )
            )
        )
        assertEquals(
            EstadoTurnoProyectado.FERIADO_BLOQUEADO,
            HorarioUtils.proyectarTurnos(conDescanso, mayo21, mayo21).single().estado
        )

        val conEspecial = base.copy(
            configuracionFeriados = mapOf(
                "2026-05-21" to FeriadoConfig(
                    fecha = "2026-05-21",
                    nombre = "Día de las Glorias Navales",
                    esIrrenunciable = false,
                    estadoAtencion = EstadoAtencionFeriado.HORARIO_ESPECIAL.name,
                    horaEntradaEspecial = "09:00",
                    horaSalidaEspecial = "13:00"
                )
            )
        )
        val resEspecial = HorarioUtils.proyectarTurnos(conEspecial, mayo21, mayo21).single()
        assertEquals(EstadoTurnoProyectado.FERIADO_ESPECIAL, resEspecial.estado)
        assertEquals(4.0, resEspecial.horas, 0.01)
    }

    @Test
    fun `generarDiasPlanificadosIniciales nunca supera 30 elementos`() {
        val dias = HorarioUtils.generarDiasPlanificadosIniciales(
            tipo = TipoDuracion.INDEFINIDO,
            inicio = LocalDate.of(2026, 6, 1),
            fin = null,
            diasPuntuales = emptySet(),
            patron = PatronSemanal(listOf(1, 2, 3, 4, 5, 6), "08:00", "16:00"),
            configuracionFeriados = emptyMap()
        )
        assertEquals(30, dias.size)
        assertEquals(dias.distinct().size, dias.size)
    }

    @Test
    fun `calcularResumenPeriodo calcula horas planificadas, reales y proyeccion semanal`() {
        val sol = SolicitudCuidado(
            id = "sol-resumen",
            tipoDuracion = TipoDuracion.INDEFINIDO.name,
            esIndefinido = true,
            fechaInicio = ts(LocalDate.of(2026, 6, 1)),
            tarifaHora = 5_000L,
            frecuenciaPago = FrecuenciaPago.SEMANAL.name,
            patronSemanal = PatronSemanal(listOf(1, 3, 5), "08:00", "16:00") // 24h/semana
        )
        val turnosReales = listOf(
            Turno(id = "t1", fecha = "2026-06-01", horasTrabajadas = 8.0, montoCalculado = 40_000L, estado = "completado"),
            Turno(id = "t2", fecha = "2026-06-03", horasTrabajadas = 7.5, montoCalculado = 37_500L, estado = "completado")
        )

        val resumen = HorarioUtils.calcularResumenPeriodo(
            solicitud = sol,
            desde = LocalDate.of(2026, 6, 1),
            hasta = LocalDate.of(2026, 6, 7),
            turnosReales = turnosReales
        )

        assertEquals(3, resumen.diasProgramados)
        assertEquals(2, resumen.diasTrabajadosReales)
        assertEquals(24.0, resumen.horasPlanificadas, 0.01)
        assertEquals(15.5, resumen.horasTrabajadasReales, 0.01)
        assertEquals(120_000L, resumen.montoBaseEstimado)
        assertEquals(77_500L, resumen.montoRealAcumulado)
        assertEquals(120_000L, resumen.proyeccionProximoCiclo)
    }
}
