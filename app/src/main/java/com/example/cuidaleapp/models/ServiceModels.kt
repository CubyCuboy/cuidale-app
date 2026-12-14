package com.example.cuidaleapp.models

import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties

enum class TipoDuracion {
    TEMPORAL_CORTO, // < 1 mes: días explícitos en calendario
    PLAZO_FIJO,     // >= 1 mes: fecha tope + patrón semanal
    INDEFINIDO;     // Sin fecha fin + patrón semanal

    companion object {
        fun fromString(value: String?): TipoDuracion = when (value) {
            PLAZO_FIJO.name -> PLAZO_FIJO
            INDEFINIDO.name -> INDEFINIDO
            else -> TEMPORAL_CORTO
        }
    }
}

enum class FrecuenciaPago {
    POR_TURNO,
    PAGO_TOTAL,
    SEMANAL,
    QUINCENAL,
    MENSUAL;

    companion object {
        fun fromString(value: String?): FrecuenciaPago = when (value) {
            POR_TURNO.name, "turno" -> POR_TURNO
            PAGO_TOTAL.name -> PAGO_TOTAL
            QUINCENAL.name -> QUINCENAL
            MENSUAL.name, "mes" -> MENSUAL
            else -> SEMANAL
        }
    }
}

enum class TipoModificacionHorario {
    DIA_PUNTUAL,
    SEMANA_ESPECIAL,
    NUEVO_PATRON_PERMANENTE;

    companion object {
        fun fromString(value: String?): TipoModificacionHorario = when (value) {
            SEMANA_ESPECIAL.name -> SEMANA_ESPECIAL
            NUEVO_PATRON_PERMANENTE.name -> NUEVO_PATRON_PERMANENTE
            else -> DIA_PUNTUAL
        }
    }
}

enum class EstadoAtencionFeriado {
    NO_TRABAJA,
    TRABAJA_HORARIO_NORMAL,
    HORARIO_ESPECIAL;

    companion object {
        fun fromString(value: String?): EstadoAtencionFeriado = when (value) {
            TRABAJA_HORARIO_NORMAL.name -> TRABAJA_HORARIO_NORMAL
            HORARIO_ESPECIAL.name -> HORARIO_ESPECIAL
            else -> NO_TRABAJA
        }
    }
}

@Immutable
@IgnoreExtraProperties
data class PatronSemanal(
    val diasSemana: List<Int> = emptyList(), // 1 = Lunes, 2 = Martes, ..., 7 = Domingo
    val horaEntrada: String = "09:00",
    val horaSalida: String = "18:00"
)

@Immutable
@IgnoreExtraProperties
data class ModificacionHorario(
    val id: String = "",
    val tipo: String = TipoModificacionHorario.DIA_PUNTUAL.name,
    val fechaAfectada: String = "", // "YYYY-MM-DD" (o lunes de inicio para SEMANA_ESPECIAL)
    val solicitadoPorUid: String = "",
    val solicitadoPorRol: String = "", // "representante" | "cuidador"
    val motivo: String = "", // Justificación obligatoria en texto (sin adjuntos)
    val estado: String = "PENDIENTE", // PENDIENTE, ACEPTADO, RECHAZADO
    val cancelaTurno: Boolean = false,
    val diasSemana: List<Int> = emptyList(), // Usado en SEMANA_ESPECIAL y NUEVO_PATRON_PERMANENTE
    val nuevoHorarioEntrada: String? = null,
    val nuevoHorarioSalida: String? = null,
    val fechaAplicacionNuevoPatron: String? = null,
    val createdAt: Long = 0L,
    val respondidoPorUid: String? = null,
    val respondidoAt: Long? = null,
    val motivoRespuesta: String? = null, // Explicación / motivo al responder o rechazar
    val parentId: String? = null,
    val cerradoPorUid: String? = null,
    val cerradoAt: Long? = null,
    val motivoCierre: String? = null
)

@Immutable
@IgnoreExtraProperties
data class FeriadoConfig(
    val fecha: String = "",
    val nombre: String = "",
    val esIrrenunciable: Boolean = false,
    val estadoAtencion: String = EstadoAtencionFeriado.NO_TRABAJA.name,
    val horaEntradaEspecial: String? = null,
    val horaSalidaEspecial: String? = null,
    val recargoAcordado: Boolean = false
)

/** Configuración del período de prueba que el representante define al crear la solicitud. */
@IgnoreExtraProperties
data class PeriodoPruebaConfig(
    val activo: Boolean = false,
    val tipo: String = "turnos", // la prueba se mide en turnos realizados
    val cantidad: Int = 0,
    val etiqueta: String = "" // cómo la eligió el representante, p. ej. "2 semanas"
)

@IgnoreExtraProperties
data class PruebaCancelacion(
    val causal: String = "",
    val momento: String = "",
    val fecha: String = "",
    val motivo: String = "",
    val autorUid: String = ""
)

@IgnoreExtraProperties
data class PruebaExtension(
    val id: String = "",
    val estado: String = "",
    val turnos: Int = 0,
    val finEstimado: String? = null,
    val etiqueta: String = "",
    val patron: PatronSemanal? = null,
    val diasExtra: List<String> = emptyList(),
    val motivo: String = "",
    val autorUid: String = ""
)

/** Estado del período de prueba en curso (lo escribe solo el backend). */
@IgnoreExtraProperties
data class PruebaContrato(
    val estado: String = "", // en_curso, superada, cancelada, vencida
    val cantidad: Int = 0, // turnos que debe durar la prueba
    val etiqueta: String = "",
    val realizados: Int = 0, // solo turnos efectivamente realizados
    val inicio: String = "",
    val finEstimado: String? = null, // fecha estimada del último turno de prueba
    val ultimoTurnoPrueba: String? = null,
    val extensiones: Int = 0,
    val avisos: List<String> = emptyList(),
    val cancelacion: PruebaCancelacion? = null,
    val extension: PruebaExtension? = null
)

@Immutable
@IgnoreExtraProperties
data class SolicitudCuidado(
    val id: String = "",
    val representanteUid: String = "",
    val representanteNombre: String = "",
    val representanteRut: String = "",
    val representanteTelefono: String = "",
    val representanteFoto: String = "",
    val pacienteFichaId: String = "",
    val nombrePaciente: String = "",
    val fotoPaciente: String = "",
    val fechaInicio: Timestamp? = null,
    val fechaFin: Timestamp? = null,
    val esIndefinido: Boolean = false,
    val horarioStr: String = "",
    val periodos: List<String> = emptyList(),
    val estado: String = "abierta",
    val cuidadorUid: String? = null,
    val cuidadorNombre: String = "",
    val cuidadorFoto: String = "",
    val aceptadoAt: Timestamp? = null,
    val exigirFotoTareas: Boolean = false,
    val tarifaHora: Long = 0L,
    val tarifaHoraReferencia: Long? = null,
    val estadoAcuerdo: String = "acordado",
    val propuestaPrecio: Long? = null,
    val acuerdoAceptadoRepresentante: Boolean = false,
    val acuerdoAceptadoCuidador: Boolean = false,
    val horarioAcuerdo: Map<String, Boolean> = emptyMap(),
    val cobroEstado: String? = null,
    val createdAt: Timestamp? = null,
    val diasPlanificados: List<String> = emptyList(),
    // Modelo avanzado de horarios, feriados y pagos
    val tipoDuracion: String = TipoDuracion.TEMPORAL_CORTO.name,
    val patronSemanal: PatronSemanal? = null,
    val modificaciones: List<ModificacionHorario> = emptyList(),
    val configuracionFeriados: Map<String, FeriadoConfig> = emptyMap(),
    val frecuenciaPago: String = FrecuenciaPago.SEMANAL.name,
    val frecuenciaPagoPropuesta: String? = null,
    val frecuenciaPagoAceptadaRepresentante: Boolean = true,
    val frecuenciaPagoAceptadaCuidador: Boolean = false,
    val fechaEfectivaTermino: String? = null,
    // Cierre del contrato (los escribe solo el backend)
    val causalTermino: String = "",
    val resenaPendienteRepresentante: Boolean = false,
    val resenaPendienteCuidador: Boolean = false,
    val periodoPrueba: PeriodoPruebaConfig? = null,
    val prueba: PruebaContrato? = null,
    val reabiertaDe: String? = null,
    val reabiertaComo: String? = null
) {
    fun resolvedTipoDuracion(): TipoDuracion = when {
        esIndefinido -> TipoDuracion.INDEFINIDO
        tipoDuracion == TipoDuracion.PLAZO_FIJO.name -> TipoDuracion.PLAZO_FIJO
        tipoDuracion == TipoDuracion.INDEFINIDO.name -> TipoDuracion.INDEFINIDO
        patronSemanal != null && patronSemanal.diasSemana.isNotEmpty() -> TipoDuracion.PLAZO_FIJO
        else -> TipoDuracion.TEMPORAL_CORTO
    }
}

@Immutable
data class PostulacionCuidado(
    val id: String = "",
    val solicitudId: String = "",
    val cuidadorUid: String = "",
    val cuidadorNombre: String = "",
    val cuidadorFoto: String = "",
    val estado: String = "pendiente",
    val timestamp: Timestamp? = null
)

@Immutable
data class HistorialServicio(
    val id: String = "",
    val solicitudId: String = "",
    val representanteUid: String = "",
    val representanteNombre: String = "",
    val representanteTelefono: String = "",
    val pacienteNombre: String = "",
    val pacienteEdad: String = "",
    val cuidadorUid: String = "",
    val cuidadorNombre: String = "",
    val cuidadorEspecialidad: String = "",
    val fechaInicio: Timestamp? = null,
    val fechaTermino: Timestamp? = null,
    val aceptadoAt: Timestamp? = null,
    val calificacion: Double? = null,
    val observacionCalificacion: String = "",
    val calificacionCuidador: Double? = null,
    val observacionCuidador: String = "",
    val montoPagado: Long? = null,
    val cobroId: String? = null,
    val turnoId: String? = null,
    val eliminadoPorRepresentante: Boolean = false,
    val eliminadoPorCuidador: Boolean = false,
    val estadoFinal: String? = null,
    val causalTermino: String = "",
    val motivoTermino: String = "",
    val horarioStr: String = "",
    val tarifaHora: Long = 0,
    val frecuenciaPago: String = "",
    val fechaEfectivaTermino: String? = null
)

@Immutable
@IgnoreExtraProperties
data class PlantillaSolicitud(
    val id: String = "",
    val titulo: String = "",
    val representanteUid: String = "",
    val pacienteFichaId: String = "",
    val nombrePaciente: String = "",
    val fotoPaciente: String = "",
    val tipoDuracion: String = TipoDuracion.TEMPORAL_CORTO.name,
    val patronSemanal: PatronSemanal? = null,
    val esIndefinido: Boolean = false,
    val horarioStr: String = "",
    val periodos: List<String> = emptyList(),
    val diasPlanificados: List<String> = emptyList(),
    val frecuenciaPago: String = FrecuenciaPago.SEMANAL.name,
    val configuracionFeriados: Map<String, FeriadoConfig> = emptyMap(),
    val exigirFotoTareas: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

