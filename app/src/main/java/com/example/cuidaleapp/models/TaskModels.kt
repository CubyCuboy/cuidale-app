package com.example.cuidaleapp.models

import com.google.firebase.Timestamp
import java.util.UUID

enum class TipoTarea {
    COMIDA, MEDICACION, HIGIENE, ACTIVIDAD, INYECCION, CAMBIO_SUERO, CAMBIO_POSTURA, OTRO
}

internal val tiposCuidadosEspeciales = listOf(
    TipoTarea.MEDICACION, TipoTarea.INYECCION, TipoTarea.CAMBIO_SUERO, TipoTarea.CAMBIO_POSTURA
)

enum class FrecuenciaTarea {
    UNA_VEZ, DIARIA, SEMANAL, MENSUAL
}

data class Tarea(
    val id: String = UUID.randomUUID().toString(),
    val solicitudId: String = "",
    val titulo: String = "",
    val descripcion: String = "",
    val tipo: TipoTarea = TipoTarea.OTRO,
    val horarioInicio: String = "",
    val horariosAdicionales: List<String> = emptyList(),
    val vigenteDesde: String = "",
    val versionAnterior: Tarea? = null,
    val horarioFin: String? = null,
    val frecuencia: FrecuenciaTarea = FrecuenciaTarea.DIARIA,
    val diasSeleccionados: List<Int> = emptyList(),
    val mesesSeleccionados: List<Int> = emptyList(),
    val dosis: String = "",
    val unidades: String = "",
    val viaAdministracion: String = "",
    // Detalle clínico según el tipo de cuidado (medicamento, inyección o suero).
    val presentacion: String = "",
    val condicionAlimentos: String = "",
    val zonaAplicacion: String = "",
    val tipoSolucion: String = "",
    val velocidadInfusion: String = "",
    val fechaEspecifica: String? = null,
    val exigirFoto: Boolean = false,
    val activa: Boolean = true,
    val creadaPor: String = "",
    val fechaCreacion: Timestamp = Timestamp.now()
)

data class RegistroTarea(
    val id: String = UUID.randomUUID().toString(),
    val tareaId: String = "",
    val solicitudId: String = "",
    val fecha: String = "",
    val completada: Boolean = false,
    val completadaPor: String = "",
    val fechaCompletado: Timestamp? = null,
    val postergada: Boolean = false,
    val tomaNoAdministrada: Boolean = false,
    val motivoPostergacion: String = "",
    val fechaPostergacion: Timestamp? = null,
    val notas: String = "",
    val fotoUrl: String = "",
    val fotoStoragePath: String = "",
    val exigirFoto: Boolean = false,
    val sinEvidenciaFotografica: Boolean = false,
    val descripcion: String = "",
    val frecuencia: FrecuenciaTarea = FrecuenciaTarea.DIARIA,
    val horarioPrevisto: String = "",
    val titulo: String = "",
    val tipo: TipoTarea = TipoTarea.OTRO,
    val dosis: String = "",
    val unidades: String = "",
    val viaAdministracion: String = "",
    // Detalle clínico según el tipo de cuidado (medicamento, inyección o suero).
    val presentacion: String = "",
    val condicionAlimentos: String = "",
    val zonaAplicacion: String = "",
    val tipoSolucion: String = "",
    val velocidadInfusion: String = "",
    val observacionCuidador: String = "",
    val observacionRepresentante: String = ""
)

data class InformeTurno(
    val id: String = UUID.randomUUID().toString(),
    val solicitudId: String = "",
    val fecha: String = "",
    val cuidadorUid: String = "",
    val resumenTareas: List<RegistroTarea> = emptyList(),
    val observacionesGenerales: String = "",
    val generadoAt: Timestamp = Timestamp.now()
)

/** Opciones clínicas de los formularios de cuidados especiales. Se guardan como texto legible. */
object OpcionesClinicas {
    const val JARABE = "Jarabe"
    val PRESENTACIONES = listOf(JARABE, "Pastilla", "Cápsula")
    val CONDICIONES_ALIMENTOS = listOf("En ayunas", "Sin ayunas", "Con alimentos")
    val VIAS_INYECCION = listOf("Intramuscular", "Subcutánea", "Intravenosa", "Intradérmica")
    val ZONAS_INYECCION = listOf("Brazo (deltoides)", "Glúteo", "Muslo", "Abdomen")
    val UNIDADES_INYECCION = listOf("ml", "frasco(s)")
    val SOLUCIONES_SUERO = listOf("Fisiológico 0,9 %", "Glucosado 5 %", "Ringer lactato", "Glucosalino")
    val VIAS_SUERO = listOf("Intravenosa periférica", "Intravenosa central", "Subcutánea (hipodermoclisis)")
}

/** Resumen de una línea con la dosis y la forma de administración, para tarjetas y registros del turno. */
fun resumenClinico(
    tipo: TipoTarea, dosis: String, unidades: String, via: String, presentacion: String,
    condicionAlimentos: String, zonaAplicacion: String, tipoSolucion: String, velocidadInfusion: String
): String = when (tipo) {
    TipoTarea.MEDICACION -> listOf(presentacion, dosis, unidades, condicionAlimentos)
    TipoTarea.INYECCION -> listOf(dosis, via, zonaAplicacion)
    TipoTarea.CAMBIO_SUERO -> listOf(
        tipoSolucion, dosis, velocidadInfusion.takeIf(String::isNotBlank)?.let { "$it ml/h" }.orEmpty(), via
    )
    else -> listOf(dosis, unidades)
}.filter(String::isNotBlank).joinToString(" · ")

val Tarea.resumenClinico: String
    get() = resumenClinico(tipo, dosis, unidades, viaAdministracion, presentacion, condicionAlimentos,
        zonaAplicacion, tipoSolucion, velocidadInfusion)

val RegistroTarea.resumenClinico: String
    get() = resumenClinico(tipo, dosis, unidades, viaAdministracion, presentacion, condicionAlimentos,
        zonaAplicacion, tipoSolucion, velocidadInfusion)
