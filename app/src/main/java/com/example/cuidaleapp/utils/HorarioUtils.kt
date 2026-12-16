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
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToLong

data class VigenciaContrato(val inicio: LocalDate? = null, val fin: LocalDate? = null) {
    operator fun contains(dia: LocalDate): Boolean =
        (inicio == null || dia >= inicio) && (fin == null || dia <= fin)
}

data class FeriadoInfo(
    val fecha: LocalDate,
    val nombre: String,
    val irrenunciable: Boolean
)

enum class EstadoTurnoProyectado {
    PROGRAMADO,
    FERIADO_BLOQUEADO,
    FERIADO_NORMAL,
    FERIADO_ESPECIAL,
    MODIFICADO,
    CANCELADO
}

enum class OrigenTurno {
    PUNTUAL,
    PATRON_BASE,
    NUEVO_PATRON_PERMANENTE,
    SEMANA_ESPECIAL,
    DIA_PUNTUAL,
    FERIADO_CONFIGURADO
}

data class TurnoProyectado(
    val fecha: LocalDate,
    val horaEntrada: String,
    val horaSalida: String,
    val horas: Double,
    val estado: EstadoTurnoProyectado,
    val origen: OrigenTurno,
    val feriadoInfo: FeriadoInfo? = null,
    val motivoModificacion: String? = null
) {
    val esLaborable: Boolean
        get() = estado != EstadoTurnoProyectado.FERIADO_BLOQUEADO && estado != EstadoTurnoProyectado.CANCELADO
}

data class DetalleDiaResumen(
    val fecha: LocalDate,
    val horasPlanificadas: Double,
    val horasTrabajadas: Double,
    val montoPlanificado: Long,
    val montoReal: Long,
    val estado: EstadoTurnoProyectado
)

data class ResumenHorarioPeriodo(
    val desde: LocalDate,
    val hasta: LocalDate,
    val diasProgramados: Int,
    val diasTrabajadosReales: Int,
    val diasFeriadosBloqueados: Int,
    val diasCancelados: Int,
    val horasPlanificadas: Double,
    val horasTrabajadasReales: Double,
    val montoBaseEstimado: Long,
    val montoRealAcumulado: Long,
    val ajustePorFeriadosYCambios: Long,
    val proyeccionProximoCiclo: Long,
    val etiquetaProximoCiclo: String,
    val detalleDiario: List<DetalleDiaResumen>
)

object HorarioUtils {

    val ZONA_CHILE: ZoneId = ZoneId.of("America/Santiago")
    const val SEMANAS_PROMEDIO_MES = 4.33
    val DIAS_SEMANA_CORTOS = listOf(
        1 to "L",
        2 to "M",
        3 to "X",
        4 to "J",
        5 to "V",
        6 to "S",
        7 to "D"
    )
    val DIAS_SEMANA_NOMBRES = mapOf(
        1 to "Lunes",
        2 to "Martes",
        3 to "Miércoles",
        4 to "Jueves",
        5 to "Viernes",
        6 to "Sábado",
        7 to "Domingo"
    )

    fun hoyChile(): LocalDate = LocalDate.now(ZONA_CHILE)

    fun millisToLocalDate(millis: Long?): LocalDate? = millis?.let {
        Instant.ofEpochMilli(it).atZone(ZONA_CHILE).toLocalDate()
    }

    /** El DatePicker de Material trabaja con la medianoche UTC del día elegido (no con la de Chile). */
    fun fechaDePicker(utcMillis: Long?): LocalDate? =
        utcMillis?.let { Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() }

    fun millisParaPicker(fecha: LocalDate): Long =
        fecha.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()

    fun timestampToLocalDate(ts: com.google.firebase.Timestamp?): LocalDate? =
        ts?.toDate()?.toInstant()?.atZone(ZONA_CHILE)?.toLocalDate()

    /**
     * Calcula la fecha de Pascua de Resurrección (algoritmo gregoriano)
     * para determinar Viernes Santo y Sábado Santo en Chile.
     */
    private fun calcularDomingoPascua(anio: Int): LocalDate {
        val a = anio % 19
        val b = anio / 100
        val c = anio % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val mes = (h + l - 7 * m + 114) / 31
        val dia = ((h + l - 7 * m + 114) % 31) + 1
        return LocalDate.of(anio, mes, dia)
    }

    /**
     * Feriados oficiales de Chile (incluye los 5 irrenunciables por Art. 2 Ley 19.973
     * y feriados civiles/religiosos fijos y móviles).
     */
    fun obtenerFeriadosChile(anio: Int): List<FeriadoInfo> {
        val pascua = calcularDomingoPascua(anio)
        val viernesSanto = pascua.minusDays(2)
        val sabadoSanto = pascua.minusDays(1)
        return listOf(
            FeriadoInfo(LocalDate.of(anio, 1, 1), "Año Nuevo", true),
            FeriadoInfo(viernesSanto, "Viernes Santo", false),
            FeriadoInfo(sabadoSanto, "Sábado Santo", false),
            FeriadoInfo(LocalDate.of(anio, 5, 1), "Día del Trabajador", true),
            FeriadoInfo(LocalDate.of(anio, 5, 21), "Día de las Glorias Navales", false),
            FeriadoInfo(LocalDate.of(anio, 6, 20), "Día Nacional de los Pueblos Indígenas", false),
            FeriadoInfo(LocalDate.of(anio, 6, 29), "San Pedro y San Pablo", false),
            FeriadoInfo(LocalDate.of(anio, 7, 16), "Día de la Virgen del Carmen", false),
            FeriadoInfo(LocalDate.of(anio, 8, 15), "Asunción de la Virgen", false),
            FeriadoInfo(LocalDate.of(anio, 9, 18), "Independencia Nacional", true),
            FeriadoInfo(LocalDate.of(anio, 9, 19), "Día de las Glorias del Ejército", true),
            FeriadoInfo(LocalDate.of(anio, 10, 12), "Encuentro de Dos Mundos", false),
            FeriadoInfo(LocalDate.of(anio, 10, 31), "Día de las Iglesias Evangélicas", false),
            FeriadoInfo(LocalDate.of(anio, 11, 1), "Día de Todos los Santos", false),
            FeriadoInfo(LocalDate.of(anio, 12, 8), "Inmaculada Concepción", false),
            FeriadoInfo(LocalDate.of(anio, 12, 25), "Navidad", true)
        ).sortedBy { it.fecha }
    }

    fun getFeriadoInfo(dia: LocalDate): FeriadoInfo? =
        obtenerFeriadosChile(dia.year).find { it.fecha == dia }

    fun obtenerFeriadosEnRango(desde: LocalDate, hasta: LocalDate): List<FeriadoInfo> {
        if (hasta.isBefore(desde)) return emptyList()
        val anios = (desde.year..hasta.year).toList()
        return anios.flatMap { obtenerFeriadosChile(it) }
            .filter { !it.fecha.isBefore(desde) && !it.fecha.isAfter(hasta) }
            .sortedBy { it.fecha }
    }

    /**
     * Determina si un rango [inicio, fin] corresponde a un contrato corto (< 1 mes).
     */
    fun esRangoCortoMenorUnMes(inicio: LocalDate, fin: LocalDate): Boolean {
        if (fin.isBefore(inicio)) return true
        return fin.isBefore(inicio.plusMonths(1))
    }

    /**
     * Frecuencias de pago que caben en el período del servicio (ambos días incluidos):
     * semanal desde 7 días, quincenal desde 15 días y mensual desde 1 mes.
     * Sin fecha de término (indefinido) se permiten todas.
     */
    fun frecuenciaPermitida(frecuencia: FrecuenciaPago, inicio: LocalDate?, fin: LocalDate?): Boolean {
        if (inicio == null || fin == null) return true
        val dias = ChronoUnit.DAYS.between(inicio, fin) + 1
        return when (frecuencia) {
            FrecuenciaPago.SEMANAL -> dias >= 7
            FrecuenciaPago.QUINCENAL -> dias >= 15
            FrecuenciaPago.MENSUAL -> !esRangoCortoMenorUnMes(inicio, fin)
            else -> true
        }
    }

    /**
     * Parsea "HH:mm" a minutos desde medianoche.
     */
    fun parseMinutos(hora: String): Int? {
        val parts = hora.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    /**
     * Calcula las horas de un turno dada horaEntrada y horaSalida (HH:mm).
     * Soporta cruce de medianoche (ej: 20:00 a 08:00 = 12.0h).
     */
    fun calcularHorasTurno(entrada: String, salida: String): Double {
        val minIn = parseMinutos(entrada) ?: return 0.0
        val minOut = parseMinutos(salida) ?: return 0.0
        var diff = minOut - minIn
        if (diff <= 0) diff += 24 * 60
        val horas = diff / 60.0
        return Math.round(horas * 10.0) / 10.0
    }

    /**
     * Un turno nuevo es válido si la salida es posterior a la entrada el mismo día
     * y dura al menos 1 hora (ej: 12:00 a 11:59 no es válido).
     */
    fun esHorarioTurnoValido(entrada: String, salida: String): Boolean {
        val minIn = parseMinutos(entrada) ?: return false
        val minOut = parseMinutos(salida) ?: return false
        return minOut - minIn >= 60
    }

    fun formatearHorarioStr(entrada: String, salida: String): String =
        "De $entrada a $salida"

    fun extraerHorasDeHorarioStr(horarioStr: String): Pair<String, String> {
        val match = Regex("""(\d{1,2}:\d{2}).*?(\d{1,2}:\d{2})""").find(horarioStr)
        val e = match?.groupValues?.getOrNull(1)?.padStart(5, '0') ?: "09:00"
        val s = match?.groupValues?.getOrNull(2)?.padStart(5, '0') ?: "18:00"
        return e to s
    }

    fun detectarPeriodos(entrada: String, salida: String): List<String> {
        val startHour = parseMinutos(entrada)?.div(60) ?: return emptyList()
        val endHour = parseMinutos(salida)?.div(60) ?: return emptyList()
        val periods = linkedSetOf<String>()
        if (startHour in 5..11 || endHour in 5..11) periods.add("Mañana")
        if (startHour in 12..19 || endHour in 12..19) periods.add("Tarde")
        if (startHour >= 20 || startHour <= 4 || endHour >= 20 || endHour <= 4) periods.add("Noche")
        return periods.toList()
    }

    fun semanasConMasDe6Dias(dias: Set<LocalDate>): List<LocalDate> {
        return dias.groupBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
            .filter { (_, lista) -> lista.size > 6 }
            .keys
            .sorted()
    }

    fun validarPatronMax6Dias(diasSemana: Collection<Int>): Boolean =
        diasSemana.distinct().count { it in 1..7 } in 1..6

    /**
     * Obtiene el patrón semanal vigente en una fecha dada, considerando
     * modificaciones aceptadas de tipo NUEVO_PATRON_PERMANENTE.
     */
    fun patronVigenteEnFecha(
        fecha: LocalDate,
        patronBase: PatronSemanal?,
        modificacionesAceptadas: List<ModificacionHorario>
    ): PatronSemanal? {
        val cambiosPermanentes = modificacionesAceptadas
            .filter { it.estado == "ACEPTADO" && it.tipo == TipoModificacionHorario.NUEVO_PATRON_PERMANENTE.name }
            .mapNotNull { mod ->
                val inicioVigencia = runCatching {
                    LocalDate.parse(mod.fechaAplicacionNuevoPatron ?: mod.fechaAfectada)
                }.getOrNull() ?: return@mapNotNull null
                inicioVigencia to mod
            }
            .filter { (inicioVigencia, _) -> !fecha.isBefore(inicioVigencia) }
            .sortedBy { it.first }

        val ultimoCambio = cambiosPermanentes.lastOrNull()?.second
        return if (ultimoCambio != null) {
            PatronSemanal(
                diasSemana = ultimoCambio.diasSemana.ifEmpty { patronBase?.diasSemana ?: emptyList() },
                horaEntrada = ultimoCambio.nuevoHorarioEntrada ?: patronBase?.horaEntrada ?: "09:00",
                horaSalida = ultimoCambio.nuevoHorarioSalida ?: patronBase?.horaSalida ?: "18:00"
            )
        } else {
            patronBase
        }
    }

    /**
     * Proyecta los turnos efectivos de una solicitud para el rango [desde, hasta]
     * integrando:
     * 1. Modalidad (<1 mes puntual vs patrón semanal permanente).
     * 2. Modificaciones aceptadas (NUEVO_PATRON_PERMANENTE -> SEMANA_ESPECIAL -> DIA_PUNTUAL).
     * 3. Reglas de feriados en Chile (irrenunciables bloqueados por defecto, comunes configurables).
     */
    fun vigenciaContrato(solicitud: SolicitudCuidado): VigenciaContrato {
        val tipo = solicitud.resolvedTipoDuracion()
        val dias = if (tipo == TipoDuracion.TEMPORAL_CORTO) {
            solicitud.diasPlanificados.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        } else emptyList()
        val inicio = timestampToLocalDate(solicitud.fechaInicio) ?: dias.minOrNull()
        val fin = solicitud.fechaEfectivaTermino?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: if (tipo == TipoDuracion.INDEFINIDO) null else timestampToLocalDate(solicitud.fechaFin) ?: dias.maxOrNull()
        return VigenciaContrato(inicio, fin)
    }

    fun proyectarTurnos(
        solicitud: SolicitudCuidado,
        desde: LocalDate,
        hasta: LocalDate
    ): List<TurnoProyectado> {
        if (hasta.isBefore(desde)) return emptyList()
        val tipo = solicitud.resolvedTipoDuracion()
        val (inicioContrato, finContrato) = vigenciaContrato(solicitud)
        val (defEntrada, defSalida) = extraerHorasDeHorarioStr(solicitud.horarioStr)
        val patronBase = solicitud.patronSemanal ?: PatronSemanal(emptyList(), defEntrada, defSalida)
        val modsAceptadas = solicitud.modificaciones.filter { it.estado == "ACEPTADO" }
        val diasPuntualesBase = solicitud.diasPlanificados
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .toSet()

        return proyectarTurnosCore(
            tipo = tipo,
            inicioContrato = inicioContrato,
            finContrato = finContrato,
            diasPuntualesBase = diasPuntualesBase,
            patronBase = patronBase,
            modsAceptadas = modsAceptadas,
            configuracionFeriados = solicitud.configuracionFeriados,
            desde = desde,
            hasta = hasta
        )
    }

    fun proyectarTurnosPreview(
        tipo: TipoDuracion,
        inicioContrato: LocalDate?,
        finContrato: LocalDate?,
        diasPuntuales: Set<LocalDate>,
        patronBase: PatronSemanal?,
        configuracionFeriados: Map<String, FeriadoConfig>,
        horarioEntradaFallback: String,
        horarioSalidaFallback: String,
        desde: LocalDate,
        hasta: LocalDate
    ): List<TurnoProyectado> {
        val patron = patronBase ?: PatronSemanal(emptyList(), horarioEntradaFallback, horarioSalidaFallback)
        return proyectarTurnosCore(
            tipo = tipo,
            inicioContrato = inicioContrato,
            finContrato = if (tipo == TipoDuracion.INDEFINIDO) null else finContrato,
            diasPuntualesBase = diasPuntuales,
            patronBase = patron,
            modsAceptadas = emptyList(),
            configuracionFeriados = configuracionFeriados,
            desde = desde,
            hasta = hasta
        )
    }

    private fun proyectarTurnosCore(
        tipo: TipoDuracion,
        inicioContrato: LocalDate?,
        finContrato: LocalDate?,
        diasPuntualesBase: Set<LocalDate>,
        patronBase: PatronSemanal,
        modsAceptadas: List<ModificacionHorario>,
        configuracionFeriados: Map<String, FeriadoConfig>,
        desde: LocalDate,
        hasta: LocalDate
    ): List<TurnoProyectado> {
        val resultado = mutableListOf<TurnoProyectado>()
        val diasTotal = ChronoUnit.DAYS.between(desde, hasta).toInt().coerceAtLeast(0)

        val semanasEspeciales = modsAceptadas
            .filter { it.tipo == TipoModificacionHorario.SEMANA_ESPECIAL.name }
            .mapNotNull { mod ->
                val ref = runCatching { LocalDate.parse(mod.fechaAfectada) }.getOrNull() ?: return@mapNotNull null
                val lunes = ref.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                lunes to mod
            }

        val diasPuntualesMods = modsAceptadas
            .filter { it.tipo == TipoModificacionHorario.DIA_PUNTUAL.name }
            .associateBy { it.fechaAfectada }

        for (offset in 0..diasTotal) {
            val fecha = desde.plusDays(offset.toLong())
            if (inicioContrato != null && fecha.isBefore(inicioContrato)) continue
            if (finContrato != null && fecha.isAfter(finContrato)) continue

            val fechaStr = fecha.toString()
            val modDia = diasPuntualesMods[fechaStr]

            // 1. Determinar turno base según modalidad o modificación semanal/permanente
            var tieneTurnoBase = false
            var entrada = patronBase.horaEntrada
            var salida = patronBase.horaSalida
            var origen = if (tipo == TipoDuracion.TEMPORAL_CORTO) OrigenTurno.PUNTUAL else OrigenTurno.PATRON_BASE
            var motivo: String? = null

            if (tipo == TipoDuracion.TEMPORAL_CORTO) {
                if (fecha in diasPuntualesBase) {
                    tieneTurnoBase = true
                    entrada = patronBase.horaEntrada
                    salida = patronBase.horaSalida
                    origen = OrigenTurno.PUNTUAL
                }
            } else {
                val patronVigente = patronVigenteEnFecha(fecha, patronBase, modsAceptadas) ?: patronBase
                val esNuevoPatron = patronVigente != patronBase
                val lunesSemana = fecha.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val modSemana = semanasEspeciales.lastOrNull { it.first == lunesSemana }?.second

                if (modSemana != null) {
                    val diasSem = modSemana.diasSemana.ifEmpty { patronVigente.diasSemana }
                    if (fecha.dayOfWeek.value in diasSem) {
                        tieneTurnoBase = true
                        entrada = modSemana.nuevoHorarioEntrada ?: patronVigente.horaEntrada
                        salida = modSemana.nuevoHorarioSalida ?: patronVigente.horaSalida
                        origen = OrigenTurno.SEMANA_ESPECIAL
                        motivo = modSemana.motivo
                    }
                } else {
                    if (fecha.dayOfWeek.value in patronVigente.diasSemana) {
                        tieneTurnoBase = true
                        entrada = patronVigente.horaEntrada
                        salida = patronVigente.horaSalida
                        origen = if (esNuevoPatron) OrigenTurno.NUEVO_PATRON_PERMANENTE else OrigenTurno.PATRON_BASE
                    }
                }
            }

            // 2. Aplicar modificación de día puntual (puede cancelar, modificar horario o agregar turno extra)
            if (modDia != null) {
                if (modDia.cancelaTurno) {
                    if (tieneTurnoBase) {
                        resultado.add(
                            TurnoProyectado(
                                fecha = fecha,
                                horaEntrada = entrada,
                                horaSalida = salida,
                                horas = 0.0,
                                estado = EstadoTurnoProyectado.CANCELADO,
                                origen = OrigenTurno.DIA_PUNTUAL,
                                feriadoInfo = getFeriadoInfo(fecha),
                                motivoModificacion = modDia.motivo
                            )
                        )
                    }
                    continue
                } else {
                    tieneTurnoBase = true
                    entrada = modDia.nuevoHorarioEntrada ?: entrada
                    salida = modDia.nuevoHorarioSalida ?: salida
                    origen = OrigenTurno.DIA_PUNTUAL
                    motivo = modDia.motivo
                }
            }

            if (!tieneTurnoBase) continue

            // 3. Evaluar feriados en Chile
            val feriado = getFeriadoInfo(fecha)
            if (feriado != null) {
                val config = configuracionFeriados[fechaStr]
                if (feriado.irrenunciable) {
                    val trabajaExcepcional = config != null &&
                        config.estadoAtencion != EstadoAtencionFeriado.NO_TRABAJA.name &&
                        config.recargoAcordado
                    if (!trabajaExcepcional) {
                        resultado.add(
                            TurnoProyectado(
                                fecha = fecha,
                                horaEntrada = entrada,
                                horaSalida = salida,
                                horas = 0.0,
                                estado = EstadoTurnoProyectado.FERIADO_BLOQUEADO,
                                origen = OrigenTurno.FERIADO_CONFIGURADO,
                                feriadoInfo = feriado,
                                motivoModificacion = "Feriado irrenunciable (Art. 2 Ley 19.973)"
                            )
                        )
                        continue
                    } else {
                        val hIn = if (config.estadoAtencion == EstadoAtencionFeriado.HORARIO_ESPECIAL.name) {
                            config.horaEntradaEspecial ?: entrada
                        } else entrada
                        val hOut = if (config.estadoAtencion == EstadoAtencionFeriado.HORARIO_ESPECIAL.name) {
                            config.horaSalidaEspecial ?: salida
                        } else salida
                        resultado.add(
                            TurnoProyectado(
                                fecha = fecha,
                                horaEntrada = hIn,
                                horaSalida = hOut,
                                horas = calcularHorasTurno(hIn, hOut),
                                estado = EstadoTurnoProyectado.FERIADO_ESPECIAL,
                                origen = OrigenTurno.FERIADO_CONFIGURADO,
                                feriadoInfo = feriado,
                                motivoModificacion = "Atención indispensable acordada en feriado irrenunciable"
                            )
                        )
                        continue
                    }
                } else {
                    // Feriado común / religioso: por defecto trabaja normal si fue seleccionado puntualmente,
                    // o según configuración (si no hay config en patrón semanal, asumimos trabaja normal pero alertamos;
                    // si configuró NO_TRABAJA, se bloquea).
                    when (EstadoAtencionFeriado.fromString(config?.estadoAtencion)) {
                        EstadoAtencionFeriado.NO_TRABAJA -> {
                            if (config != null) {
                                resultado.add(
                                    TurnoProyectado(
                                        fecha = fecha,
                                        horaEntrada = entrada,
                                        horaSalida = salida,
                                        horas = 0.0,
                                        estado = EstadoTurnoProyectado.FERIADO_BLOQUEADO,
                                        origen = OrigenTurno.FERIADO_CONFIGURADO,
                                        feriadoInfo = feriado,
                                        motivoModificacion = "Descanso acordado por feriado (${feriado.nombre})"
                                    )
                                )
                                continue
                            } else {
                                resultado.add(
                                    TurnoProyectado(
                                        fecha = fecha,
                                        horaEntrada = entrada,
                                        horaSalida = salida,
                                        horas = calcularHorasTurno(entrada, salida),
                                        estado = EstadoTurnoProyectado.FERIADO_NORMAL,
                                        origen = origen,
                                        feriadoInfo = feriado,
                                        motivoModificacion = motivo
                                    )
                                )
                                continue
                            }
                        }
                        EstadoAtencionFeriado.TRABAJA_HORARIO_NORMAL -> {
                            resultado.add(
                                TurnoProyectado(
                                    fecha = fecha,
                                    horaEntrada = entrada,
                                    horaSalida = salida,
                                    horas = calcularHorasTurno(entrada, salida),
                                    estado = EstadoTurnoProyectado.FERIADO_NORMAL,
                                    origen = OrigenTurno.FERIADO_CONFIGURADO,
                                    feriadoInfo = feriado,
                                    motivoModificacion = "Feriado (${feriado.nombre}) en horario normal"
                                )
                            )
                            continue
                        }
                        EstadoAtencionFeriado.HORARIO_ESPECIAL -> {
                            val hIn = config?.horaEntradaEspecial ?: entrada
                            val hOut = config?.horaSalidaEspecial ?: salida
                            resultado.add(
                                TurnoProyectado(
                                    fecha = fecha,
                                    horaEntrada = hIn,
                                    horaSalida = hOut,
                                    horas = calcularHorasTurno(hIn, hOut),
                                    estado = EstadoTurnoProyectado.FERIADO_ESPECIAL,
                                    origen = OrigenTurno.FERIADO_CONFIGURADO,
                                    feriadoInfo = feriado,
                                    motivoModificacion = "Horario especial por feriado (${feriado.nombre})"
                                )
                            )
                            continue
                        }
                    }
                }
            }

            val estadoFinal = if (modDia != null || origen == OrigenTurno.SEMANA_ESPECIAL) {
                EstadoTurnoProyectado.MODIFICADO
            } else {
                EstadoTurnoProyectado.PROGRAMADO
            }

            resultado.add(
                TurnoProyectado(
                    fecha = fecha,
                    horaEntrada = entrada,
                    horaSalida = salida,
                    horas = calcularHorasTurno(entrada, salida),
                    estado = estadoFinal,
                    origen = origen,
                    feriadoInfo = null,
                    motivoModificacion = motivo
                )
            )
        }

        return resultado
    }

    /**
     * Genera hasta 30 fechas planificadas (YYYY-MM-DD) para guardar en `diasPlanificados`
     * cumpliendo con la regla de Firestore (1..30 fechas únicas).
     */
    fun generarDiasPlanificadosIniciales(
        tipo: TipoDuracion,
        inicio: LocalDate,
        fin: LocalDate?,
        diasPuntuales: Set<LocalDate>,
        patron: PatronSemanal?,
        configuracionFeriados: Map<String, FeriadoConfig>,
        modificaciones: List<ModificacionHorario> = emptyList()
    ): List<String> {
        if (tipo == TipoDuracion.TEMPORAL_CORTO) {
            return diasPuntuales
                .filter { d ->
                    val f = getFeriadoInfo(d)
                    if (f != null && f.irrenunciable) {
                        val cfg = configuracionFeriados[d.toString()]
                        cfg != null && cfg.estadoAtencion != EstadoAtencionFeriado.NO_TRABAJA.name && cfg.recargoAcordado
                    } else {
                        val cfg = configuracionFeriados[d.toString()]
                        cfg == null || cfg.estadoAtencion != EstadoAtencionFeriado.NO_TRABAJA.name
                    }
                }
                .sorted()
                .take(30)
                .map { it.toString() }
        }

        val patronSeguro = patron ?: return emptyList()
        if (patronSeguro.diasSemana.isEmpty()) return emptyList()
        val hastaBusqueda = fin?.takeIf { !it.isAfter(inicio.plusDays(90)) } ?: inicio.plusDays(90)
        val proyectados = proyectarTurnosCore(
            tipo = tipo,
            inicioContrato = inicio,
            finContrato = if (tipo == TipoDuracion.INDEFINIDO) null else fin,
            diasPuntualesBase = emptySet(),
            patronBase = patronSeguro,
            modsAceptadas = modificaciones.filter { it.estado == "ACEPTADO" },
            configuracionFeriados = configuracionFeriados,
            desde = inicio,
            hasta = hastaBusqueda
        )
        val laborables = proyectados.filter { it.esLaborable }.take(30).map { it.fecha.toString() }
        if (laborables.isNotEmpty()) return laborables
        // Fallback por seguridad si todo el rango inicial cayó en feriado
        return listOf(inicio.toString())
    }

    /**
     * Calcula resumen completo de tiempos y gastos para un período dado,
     * combinando turnos proyectados y turnos reales registrados en Firestore (`turnos`).
     */
    fun calcularResumenPeriodo(
        solicitud: SolicitudCuidado,
        desde: LocalDate,
        hasta: LocalDate,
        turnosReales: List<Turno> = emptyList()
    ): ResumenHorarioPeriodo {
        val proyectados = proyectarTurnos(solicitud, desde, hasta)
        val tarifa = solicitud.tarifaHora
        val realesPorFecha = turnosReales
            .filter { it.estado != "rechazado" }
            .groupBy { it.fecha }

        val detalleDiario = mutableListOf<DetalleDiaResumen>()
        var diasProgramados = 0
        var diasTrabajadosReales = 0
        var diasFeriadosBloqueados = 0
        var diasCancelados = 0
        var horasPlanificadas = 0.0
        var horasTrabajadasReales = 0.0
        var montoRealAcumulado = 0L

        val porFechaProy = proyectados.associateBy { it.fecha }
        val todasFechas = (porFechaProy.keys + realesPorFecha.keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() })
            .filter { !it.isBefore(desde) && !it.isAfter(hasta) }
            .sorted()

        for (fecha in todasFechas) {
            val proy = porFechaProy[fecha]
            val reales = realesPorFecha[fecha.toString()].orEmpty()
            val hPlan = if (proy != null && proy.esLaborable) proy.horas else 0.0
            val mPlan = Math.round(hPlan * tarifa)
            val hReal = reales.sumOf { it.horasTrabajadas }
            val mReal = reales.sumOf { it.montoCalculado }

            when (proy?.estado) {
                EstadoTurnoProyectado.FERIADO_BLOQUEADO -> diasFeriadosBloqueados++
                EstadoTurnoProyectado.CANCELADO -> diasCancelados++
                null -> Unit
                else -> diasProgramados++
            }
            if (reales.isNotEmpty()) diasTrabajadosReales++

            horasPlanificadas += hPlan
            horasTrabajadasReales += hReal
            montoRealAcumulado += mReal

            detalleDiario.add(
                DetalleDiaResumen(
                    fecha = fecha,
                    horasPlanificadas = Math.round(hPlan * 10.0) / 10.0,
                    horasTrabajadas = Math.round(hReal * 10.0) / 10.0,
                    montoPlanificado = mPlan,
                    montoReal = mReal,
                    estado = proy?.estado ?: EstadoTurnoProyectado.PROGRAMADO
                )
            )
        }

        val montoBaseEstimado = Math.round(horasPlanificadas * tarifa)

        // Calcular ajuste respecto al patrón base sin feriados/cancelaciones
        val patronBase = solicitud.patronSemanal
        var horasSinExcepciones = horasPlanificadas
        if (patronBase != null && solicitud.resolvedTipoDuracion() != TipoDuracion.TEMPORAL_CORTO) {
            val diasSinExcepciones = (0..ChronoUnit.DAYS.between(desde, hasta).toInt().coerceAtLeast(0))
                .map { desde.plusDays(it.toLong()) }
                .count { it.dayOfWeek.value in patronBase.diasSemana }
            horasSinExcepciones = diasSinExcepciones * calcularHorasTurno(patronBase.horaEntrada, patronBase.horaSalida)
        }
        val ajustePorFeriados = Math.round((horasPlanificadas - horasSinExcepciones) * tarifa)

        // Proyección del próximo ciclo según frecuencia de pago o patrón semanal
        val horasSemanales = if (patronBase != null && patronBase.diasSemana.isNotEmpty()) {
            patronBase.diasSemana.distinct().size * calcularHorasTurno(patronBase.horaEntrada, patronBase.horaSalida)
        } else {
            horasPlanificadas
        }
        val (proyeccionCiclo, etiquetaCiclo) = when (FrecuenciaPago.fromString(solicitud.frecuenciaPago)) {
            FrecuenciaPago.POR_TURNO -> {
                val hTurno = if (patronBase != null) calcularHorasTurno(patronBase.horaEntrada, patronBase.horaSalida)
                else extraerHorasDeHorarioStr(solicitud.horarioStr).let { calcularHorasTurno(it.first, it.second) }
                Math.round(hTurno * tarifa) to "Próximo turno estimado"
            }
            FrecuenciaPago.PAGO_TOTAL -> montoBaseEstimado to "Total del período"
            FrecuenciaPago.SEMANAL -> Math.round(horasSemanales * tarifa) to "Estimado próxima semana"
            FrecuenciaPago.QUINCENAL -> Math.round(horasSemanales * 2.165 * tarifa) to "Estimado próxima quincena"
            FrecuenciaPago.MENSUAL -> Math.round(horasSemanales * SEMANAS_PROMEDIO_MES * tarifa) to "Estimado próximo mes"
        }

        return ResumenHorarioPeriodo(
            desde = desde,
            hasta = hasta,
            diasProgramados = diasProgramados,
            diasTrabajadosReales = diasTrabajadosReales,
            diasFeriadosBloqueados = diasFeriadosBloqueados,
            diasCancelados = diasCancelados,
            horasPlanificadas = Math.round(horasPlanificadas * 10.0) / 10.0,
            horasTrabajadasReales = Math.round(horasTrabajadasReales * 10.0) / 10.0,
            montoBaseEstimado = montoBaseEstimado,
            montoRealAcumulado = montoRealAcumulado,
            ajustePorFeriadosYCambios = ajustePorFeriados,
            proyeccionProximoCiclo = proyeccionCiclo,
            etiquetaProximoCiclo = etiquetaCiclo,
            detalleDiario = detalleDiario
        )
    }

    fun labelTipoDuracion(tipo: String): String = when (TipoDuracion.fromString(tipo)) {
        TipoDuracion.TEMPORAL_CORTO -> "Eventual / Corto plazo"
        TipoDuracion.PLAZO_FIJO -> "Plazo fijo"
        TipoDuracion.INDEFINIDO -> "Indefinido"
    }

    fun labelCortoTipoDuracion(tipo: String): String = when (TipoDuracion.fromString(tipo)) {
        TipoDuracion.TEMPORAL_CORTO -> "Corto plazo"
        TipoDuracion.PLAZO_FIJO -> "Plazo fijo"
        TipoDuracion.INDEFINIDO -> "Indefinido"
    }

    fun labelFrecuenciaPago(frecuencia: String): String = when (FrecuenciaPago.fromString(frecuencia)) {
        FrecuenciaPago.POR_TURNO -> "Por turno completado"
        FrecuenciaPago.PAGO_TOTAL -> "Pago total del período"
        FrecuenciaPago.SEMANAL -> "Semanal"
        FrecuenciaPago.QUINCENAL -> "Quincenal"
        FrecuenciaPago.MENSUAL -> "Mensual"
    }

    fun descripcionFrecuenciaPago(frecuencia: String): String = when (FrecuenciaPago.fromString(frecuencia)) {
        FrecuenciaPago.POR_TURNO -> "Se libera al finalizar cada turno individual."
        FrecuenciaPago.PAGO_TOTAL -> "Ideal para reemplazos o servicios menores a 1 mes."
        FrecuenciaPago.SEMANAL -> "Consolidado al cierre de cada semana."
        FrecuenciaPago.QUINCENAL -> "Consolidado los días 15 y fin de mes."
        FrecuenciaPago.MENSUAL -> "Pago consolidado mensual."
    }

    fun labelTipoModificacion(tipo: String): String = when (TipoModificacionHorario.fromString(tipo)) {
        TipoModificacionHorario.DIA_PUNTUAL -> "Día puntual"
        TipoModificacionHorario.SEMANA_ESPECIAL -> "Semana especial"
        TipoModificacionHorario.NUEVO_PATRON_PERMANENTE -> "Nuevo patrón permanente"
    }

    fun formatDiasSemana(dias: List<Int>): String {
        if (dias.isEmpty()) return "Sin días definidos"
        return dias.distinct().sorted().mapNotNull { DIAS_SEMANA_NOMBRES[it]?.take(3) }.joinToString(" · ")
    }

    fun estimacionMensualPatron(patron: PatronSemanal, tarifaHora: Long): Triple<Double, Double, Long> {
        val horasTurno = calcularHorasTurno(patron.horaEntrada, patron.horaSalida)
        val horasSemana = patron.diasSemana.distinct().size * horasTurno
        val horasMes = Math.round(horasSemana * SEMANAS_PROMEDIO_MES * 10.0) / 10.0
        val montoMes = (horasMes * tarifaHora).roundToLong()
        return Triple(horasSemana, horasMes, montoMes)
    }

    /**
     * Convierte FrecuenciaPago del modelo de negocio al parámetro `frecuencia`
     * aceptado por Cloud Function `proponer_horario` ("turno", "dia", "semana", "mes").
     */
    fun mapFrecuenciaParaCloudFunction(frecuencia: String): String = when (FrecuenciaPago.fromString(frecuencia)) {
        FrecuenciaPago.POR_TURNO, FrecuenciaPago.PAGO_TOTAL -> "turno"
        FrecuenciaPago.SEMANAL, FrecuenciaPago.QUINCENAL -> "semana"
        FrecuenciaPago.MENSUAL -> "mes"
    }
}
