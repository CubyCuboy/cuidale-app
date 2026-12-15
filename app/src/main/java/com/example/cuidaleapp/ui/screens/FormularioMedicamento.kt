package com.example.cuidaleapp.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.models.FrecuenciaTarea
import com.example.cuidaleapp.models.OpcionesClinicas
import com.example.cuidaleapp.models.Tarea
import com.example.cuidaleapp.models.TipoTarea
import com.example.cuidaleapp.ui.components.AccionesFormulario
import com.example.cuidaleapp.ui.components.CabeceraFormulario
import com.example.cuidaleapp.ui.components.CampoNumerico
import com.example.cuidaleapp.ui.components.ChipsSeleccion
import com.example.cuidaleapp.ui.components.DiaSemanaSelector
import com.example.cuidaleapp.ui.components.EtiquetaCampo
import com.example.cuidaleapp.ui.components.SeccionFormulario
import com.example.cuidaleapp.ui.components.formatearNumero
import com.example.cuidaleapp.ui.components.numeroDeMedida
import com.example.cuidaleapp.ui.components.numeroPositivo
import com.example.cuidaleapp.utils.HorarioUtils
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** Presentación de un medicamento guardado antes de existir el campo (se deduce de la unidad). */
private fun presentacionInicial(tarea: Tarea?): String = when {
    tarea == null -> ""
    tarea.presentacion in OpcionesClinicas.PRESENTACIONES -> tarea.presentacion
    tarea.dosis.trim().endsWith("ml", ignoreCase = true) -> OpcionesClinicas.JARABE
    else -> ""
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FormularioMedicamento(
    inicial: Tarea?,
    onCancelar: () -> Unit,
    puedeGuardar: Boolean,
    guardando: Boolean,
    fechaVigencia: LocalDate?,
    onGuardar: (Tarea) -> Unit
) {
    var nombre by rememberSaveable(inicial?.id) { mutableStateOf(inicial?.titulo.orEmpty()) }
    var presentacion by rememberSaveable(inicial?.id) { mutableStateOf(presentacionInicial(inicial)) }
    // Jarabe: dosis en ml. Pastilla o cápsula: concentración en gramos y cantidad en unidades.
    var dosis by rememberSaveable(inicial?.id) { mutableStateOf(numeroDeMedida(inicial?.dosis.orEmpty())) }
    var cantidad by rememberSaveable(inicial?.id) { mutableStateOf(numeroDeMedida(inicial?.unidades.orEmpty())) }
    var condicion by rememberSaveable(inicial?.id) {
        mutableStateOf(inicial?.condicionAlimentos?.takeIf { it in OpcionesClinicas.CONDICIONES_ALIMENTOS }.orEmpty())
    }
    var notas by rememberSaveable(inicial?.id) { mutableStateOf(inicial?.descripcion.orEmpty()) }
    var frecuencia by rememberSaveable(inicial?.id) {
        mutableStateOf(inicial?.frecuencia ?: FrecuenciaTarea.DIARIA)
    }
    val puntual = frecuencia == FrecuenciaTarea.UNA_VEZ
    var fecha by rememberSaveable(inicial?.id) { mutableStateOf(inicial?.fechaEspecifica.orEmpty()) }
    var horas by rememberSaveable(inicial?.id) {
        mutableStateOf(inicial?.let {
            (listOf(it.horarioInicio) + it.horariosAdicionales).filter(String::isNotBlank).joinToString(",")
        }.orEmpty())
    }
    var dias by rememberSaveable(inicial?.id) {
        mutableIntStateOf(when (inicial?.frecuencia) {
            FrecuenciaTarea.DIARIA -> 127
            FrecuenciaTarea.SEMANAL -> inicial.diasSeleccionados
                .filter { it in 1..7 }.fold(0) { mascara, dia -> mascara or (1 shl (dia - 1)) }
            else -> 0
        })
    }
    val contexto = LocalContext.current
    val idMedicamento = rememberSaveable(inicial?.id) { inicial?.id ?: UUID.randomUUID().toString() }
    val solicitudNotas = remember { BringIntoViewRequester() }
    var notasEnFoco by remember { mutableStateOf(false) }
    val tecladoVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(notasEnFoco, tecladoVisible) {
        if (notasEnFoco && tecladoVisible) solicitudNotas.bringIntoView()
    }
    val formatoHora = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT) }
    val formatoFecha = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val horasElegidas = horas.split(',').mapNotNull {
        runCatching { LocalTime.parse(it.trim()) }.getOrNull()
    }.distinct().sorted().map { it.format(formatoHora) }
    val calendarioValido = when (frecuencia) {
        FrecuenciaTarea.UNA_VEZ -> runCatching { LocalDate.parse(fecha) }.isSuccess
        FrecuenciaTarea.DIARIA -> true
        FrecuenciaTarea.SEMANAL -> dias != 0
        FrecuenciaTarea.MENSUAL -> true
    }
    val esJarabe = presentacion == OpcionesClinicas.JARABE
    val esSolido = presentacion.isNotBlank() && !esJarabe

    Column(
        Modifier.fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CabeceraFormulario(
            titulo = if (inicial == null) "Nuevo medicamento" else "Editar medicamento",
            subtitulo = "Indica qué tomar, cuánto, cuándo y cómo, para que el cuidador lo administre sin dudas.",
            icono = Icons.Default.Medication,
            medicamento = true
        )

        SeccionFormulario("Medicamento", Icons.Default.Medication, medicamento = true) {
            OutlinedTextField(
                nombre, { nombre = it }, Modifier.fillMaxWidth(),
                label = { Text("Nombre del medicamento *") },
                placeholder = { Text("Ej: Paracetamol") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            EtiquetaCampo("Presentación", obligatorio = true)
            ChipsSeleccion(
                opciones = OpcionesClinicas.PRESENTACIONES,
                seleccionada = presentacion,
                onSeleccion = { nueva ->
                    if (nueva != presentacion) {
                        presentacion = nueva
                        dosis = ""
                        cantidad = ""
                    }
                },
                iconos = mapOf(
                    OpcionesClinicas.JARABE to Icons.Default.LocalPharmacy,
                    "Pastilla" to Icons.Default.Medication,
                    "Cápsula" to Icons.Default.Medication
                )
            )
            if (esJarabe) {
                CampoNumerico(
                    valor = dosis, onCambio = { dosis = it },
                    etiqueta = "Dosis *", sufijo = "ml",
                    modifier = Modifier.fillMaxWidth(),
                    ayuda = "Cantidad de jarabe por toma. Puedes usar coma o punto."
                )
            } else if (esSolido) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CampoNumerico(
                        valor = dosis, onCambio = { dosis = it },
                        etiqueta = "Medida *", sufijo = "g",
                        modifier = Modifier.weight(1f),
                        ayuda = "Ej: 0,5"
                    )
                    CampoNumerico(
                        valor = cantidad, onCambio = { cantidad = it },
                        etiqueta = "Cantidad *", sufijo = "unid.",
                        modifier = Modifier.weight(1f),
                        ayuda = "Por toma"
                    )
                }
            } else {
                Text(
                    "Elige la presentación para indicar la dosis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SeccionFormulario(
            "Relación con las comidas", Icons.Default.Restaurant,
            detalle = "Cómo debe tomarse respecto de los alimentos.", medicamento = true
        ) {
            ChipsSeleccion(
                opciones = OpcionesClinicas.CONDICIONES_ALIMENTOS,
                seleccionada = condicion,
                onSeleccion = { condicion = it },
                iconos = mapOf("Con alimentos" to Icons.Default.Restaurant, "En ayunas" to Icons.Default.LocalDrink)
            )
        }

        SeccionFormulario(
            "Horas de toma", Icons.Default.Schedule,
            detalle = if (horasElegidas.isEmpty()) "Elige a qué hora se debe administrar."
                else "${horasElegidas.size} ${if (horasElegidas.size == 1) "hora programada" else "horas programadas"}",
            medicamento = true
        ) {
            val elegirHora: (String?) -> Unit = { horaEditada ->
                val inicialReloj = LocalTime.parse(horaEditada ?: horasElegidas.lastOrNull() ?: "08:00")
                TimePickerDialog(contexto, { _, hora, minuto ->
                    val elegida = LocalTime.of(hora, minuto).format(formatoHora)
                    if (elegida == horaEditada || elegida !in horasElegidas) {
                        horas = (horasElegidas.filterNot { it == horaEditada } + elegida).sorted().joinToString(",")
                    } else {
                        android.widget.Toast.makeText(contexto, "Esa hora ya está programada", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }, inicialReloj.hour, inicialReloj.minute, true).show()
            }
            if (horasElegidas.isEmpty()) {
                Text(
                    "Puedes añadir más de una hora para el mismo medicamento.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            horasElegidas.forEach { hora ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Schedule, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = { elegirHora(hora) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            Text(hora, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth())
                        }
                        IconButton(onClick = { elegirHora(hora) }) {
                            Icon(Icons.Default.Edit, "Editar hora de las $hora")
                        }
                        IconButton(onClick = { horas = (horasElegidas - hora).joinToString(",") }) {
                            Icon(Icons.Default.Close, "Eliminar hora de las $hora")
                        }
                    }
                }
            }
            FilledTonalButton(
                onClick = { elegirHora(null) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (horasElegidas.isEmpty()) "Añadir primera hora" else "Añadir otra hora")
            }
        }

        SeccionFormulario("Días de administración", Icons.Default.DateRange, medicamento = true) {
            val opciones = buildList {
                add(FrecuenciaTarea.DIARIA to "Todos los días")
                add(FrecuenciaTarea.SEMANAL to "Algunos días")
                add(FrecuenciaTarea.UNA_VEZ to "Una sola vez")
                if (inicial?.frecuencia == FrecuenciaTarea.MENSUAL) add(FrecuenciaTarea.MENSUAL to "Mensual")
            }
            ChipsSeleccion(
                opciones = opciones.map { it.second },
                seleccionada = opciones.firstOrNull { it.first == frecuencia }?.second.orEmpty(),
                onSeleccion = { etiqueta -> opciones.firstOrNull { it.second == etiqueta }?.let { frecuencia = it.first } }
            )
            if (puntual) {
                val seleccion = runCatching { LocalDate.parse(fecha) }.getOrNull()
                OutlinedButton(
                    onClick = {
                        val inicialCalendario = seleccion ?: HorarioUtils.hoyChile()
                        DatePickerDialog(contexto, { _, anio, mes, dia ->
                            fecha = LocalDate.of(anio, mes + 1, dia).toString()
                        }, inicialCalendario.year, inicialCalendario.monthValue - 1, inicialCalendario.dayOfMonth).show()
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Event, null)
                    Spacer(Modifier.width(8.dp))
                    Text(seleccion?.format(formatoFecha) ?: "Seleccionar fecha")
                }
            } else if (frecuencia == FrecuenciaTarea.SEMANAL) {
                DiaSemanaSelector(
                    diasSeleccionados = (1..7).filter { (dias and (1 shl (it - 1))) != 0 },
                    onToggleDia = { dia -> dias = dias xor (1 shl (dia - 1)) },
                    maxDias = 7
                )
                TextButton(onClick = { dias = if (dias == 127) 0 else 127 }) {
                    Text(if (dias == 127) "Quitar selección" else "Marcar todos los días")
                }
            }
        }

        SeccionFormulario("Instrucciones", Icons.Default.Notes, detalle = "Opcional", medicamento = true) {
            OutlinedTextField(
                value = notas,
                onValueChange = { notas = it },
                modifier = Modifier.fillMaxWidth()
                    .bringIntoViewRequester(solicitudNotas)
                    .onFocusChanged { notasEnFoco = it.isFocused },
                placeholder = { Text("Ej: tomar con un vaso de agua") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp)
            )
        }

        fechaVigencia?.let {
            Text("El cambio se aplica desde el ${it.format(formatoFecha)}.", style = MaterialTheme.typography.bodySmall)
        }
        val aviso = when {
            !puedeGuardar -> "Conéctate a internet para guardar."
            nombre.isBlank() -> "Escribe el nombre del medicamento."
            presentacion.isBlank() -> "Elige la presentación del medicamento."
            numeroPositivo(dosis) == null -> if (esJarabe) "Indica la dosis en ml." else "Indica la medida en gramos."
            esSolido && numeroPositivo(cantidad) == null -> "Indica cuántas unidades se toman."
            condicion.isBlank() -> "Indica si se toma en ayunas, sin ayunas o con alimentos."
            horasElegidas.isEmpty() -> "Añade una hora de toma."
            !calendarioValido && puntual -> "Selecciona la fecha de la toma."
            !calendarioValido -> "Selecciona al menos un día de la semana."
            else -> null
        }
        AccionesFormulario(
            aviso = aviso,
            textoGuardar = if (inicial == null) "Guardar medicamento" else "Guardar cambios",
            guardando = guardando,
            onCancelar = onCancelar,
            onGuardar = {
                val numeroCantidad = formatearNumero(cantidad)
                onGuardar((inicial ?: Tarea(id = idMedicamento)).copy(
                    titulo = nombre.trim(),
                    tipo = TipoTarea.MEDICACION,
                    descripcion = notas.trim(),
                    presentacion = presentacion,
                    dosis = "${formatearNumero(dosis)} ${if (esJarabe) "ml" else "g"}",
                    unidades = if (esJarabe) "" else "$numeroCantidad ${if (numeroCantidad == "1") "unidad" else "unidades"}",
                    viaAdministracion = "Oral",
                    condicionAlimentos = condicion,
                    horarioInicio = horasElegidas.first(),
                    horariosAdicionales = horasElegidas.drop(1),
                    frecuencia = frecuencia,
                    diasSeleccionados = when (frecuencia) {
                        FrecuenciaTarea.SEMANAL -> (1..7).filter { (dias and (1 shl (it - 1))) != 0 }
                        FrecuenciaTarea.MENSUAL -> inicial?.diasSeleccionados.orEmpty()
                        else -> emptyList()
                    },
                    mesesSeleccionados = if (frecuencia == FrecuenciaTarea.MENSUAL) {
                        inicial?.mesesSeleccionados.orEmpty()
                    } else emptyList(),
                    fechaEspecifica = fecha.takeIf { puntual }
                ))
            }
        )
        Spacer(Modifier.height(8.dp))
    }
}
