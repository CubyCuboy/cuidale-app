package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import java.util.UUID
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.ui.components.DiaSemanaSelector
import com.example.cuidaleapp.models.FrecuenciaTarea
import com.example.cuidaleapp.models.Tarea
import com.example.cuidaleapp.models.TipoTarea
import com.example.cuidaleapp.utils.HorarioUtils
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FormularioMedicamento(
    inicial: Tarea?,
    onCancelar: () -> Unit,
    puedeGuardar: Boolean,
    guardando: Boolean,
    onGuardar: (Tarea) -> Unit
) {
    var nombre by rememberSaveable(inicial?.id) { mutableStateOf(inicial?.titulo.orEmpty()) }
    var dosis by rememberSaveable(inicial?.id) { mutableStateOf(inicial?.dosis.orEmpty()) }
    var unidades by rememberSaveable(inicial?.id) { mutableStateOf(inicial?.unidades.orEmpty()) }
    var notas by rememberSaveable(inicial?.id) { mutableStateOf(inicial?.descripcion.orEmpty()) }
    var frecuencia by rememberSaveable(inicial?.id) {
        mutableStateOf(inicial?.frecuencia ?: FrecuenciaTarea.DIARIA)
    }
    val puntual = frecuencia == FrecuenciaTarea.UNA_VEZ
    var fecha by rememberSaveable(inicial?.id) { mutableStateOf(inicial?.fechaEspecifica.orEmpty()) }
    var horas by rememberSaveable(inicial?.id) {
        mutableStateOf(inicial?.let {
            (listOf(it.horarioInicio) + it.horariosAdicionales).filter(String::isNotBlank).joinToString(", ")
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
    val horasElegidas = horas.split(',').mapNotNull {
        runCatching { LocalTime.parse(it.trim()) }.getOrNull()
    }.distinct().sorted().map { it.format(formatoHora) }
    val calendarioValido = when (frecuencia) {
        FrecuenciaTarea.UNA_VEZ -> runCatching { LocalDate.parse(fecha) }.isSuccess
        FrecuenciaTarea.DIARIA -> true
        FrecuenciaTarea.SEMANAL -> dias != 0
        FrecuenciaTarea.MENSUAL -> true
    }

    Column(
        Modifier.fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SeccionMedicamento("Datos del medicamento") {
            OutlinedTextField(nombre, { nombre = it }, Modifier.fillMaxWidth(),
                label = { Text("Nombre del medicamento") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(dosis, { dosis = it }, Modifier.weight(1f),
                    label = { Text("Dosis") }, singleLine = true, shape = RoundedCornerShape(16.dp))
                OutlinedTextField(unidades, { unidades = it }, Modifier.weight(1f),
                    label = { Text("Unidad") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            }
        }
        SeccionMedicamento("Horas de toma") {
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
                Text("Añade al menos una hora de toma.", style = MaterialTheme.typography.bodyMedium)
            }
            horasElegidas.forEach { hora ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(hora, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { elegirHora(hora) }) {
                            Icon(Icons.Default.Edit, "Editar hora de las $hora")
                        }
                        IconButton(onClick = { horas = (horasElegidas - hora).joinToString(",") }) {
                            Icon(Icons.Default.Close, "Eliminar hora de las $hora")
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = { elegirHora(null) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Añadir hora")
            }
        }
        SeccionMedicamento("Frecuencia") {
            val opciones = buildList {
                add(FrecuenciaTarea.DIARIA to "Diaria")
                add(FrecuenciaTarea.SEMANAL to "Semanal")
                add(FrecuenciaTarea.UNA_VEZ to "Una vez")
                if (inicial?.frecuencia == FrecuenciaTarea.MENSUAL) {
                    add(FrecuenciaTarea.MENSUAL to "Mensual")
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                opciones.forEach { (opcion, etiqueta) ->
                    FilterChip(
                        selected = frecuencia == opcion,
                        onClick = { frecuencia = opcion },
                        label = { Text(etiqueta) }
                    )
                }
            }
            if (puntual) {
                val seleccion = runCatching { LocalDate.parse(fecha) }.getOrNull()
                OutlinedButton(
                    onClick = {
                        val inicialCalendario = seleccion ?: HorarioUtils.hoyChile()
                        DatePickerDialog(contexto, { _, anio, mes, dia ->
                            fecha = LocalDate.of(anio, mes + 1, dia).toString()
                        }, inicialCalendario.year, inicialCalendario.monthValue - 1, inicialCalendario.dayOfMonth).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val formato = DateTimeFormatter.ofPattern("dd/MM/yyyy")
                    Text(seleccion?.format(formato) ?: "Seleccionar fecha")
                }
            } else if (frecuencia == FrecuenciaTarea.SEMANAL) {
                DiaSemanaSelector(
                    diasSeleccionados = (1..7).filter { (dias and (1 shl (it - 1))) != 0 },
                    onToggleDia = { dia -> dias = dias xor (1 shl (dia - 1)) },
                    maxDias = 7
                )
                TextButton(onClick = { dias = if (dias == 127) 0 else 127 }) {
                    Text(if (dias == 127) "Quitar selección" else "Todos los días")
                }
            }
        }
        SeccionMedicamento("Instrucciones") {
            OutlinedTextField(
                value = notas,
                onValueChange = { notas = it },
                modifier = Modifier.fillMaxWidth()
                    .bringIntoViewRequester(solicitudNotas)
                    .onFocusChanged { notasEnFoco = it.isFocused },
                label = { Text("Notas (opcional)") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp)
            )
        }
        val aviso = when {
            !puedeGuardar -> "Conéctate a internet para guardar."
            nombre.isBlank() -> "Escribe el nombre del medicamento para guardar."
            horasElegidas.isEmpty() -> "Añade una hora de toma para guardar."
            !calendarioValido && puntual -> "Selecciona la fecha de la toma."
            !calendarioValido -> "Selecciona al menos un día de la semana."
            else -> null
        }
        if (aviso != null && !guardando) {
            Text(aviso, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancelar, enabled = !guardando) { Text("Cancelar") }
            Button(
                enabled = aviso == null && !guardando,
                onClick = {
                    onGuardar((inicial ?: Tarea(id = idMedicamento)).copy(
                        titulo = nombre.trim(),
                        tipo = TipoTarea.MEDICACION,
                        descripcion = notas.trim(),
                        dosis = dosis.trim(),
                        unidades = unidades.trim(),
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
            ) { Text(if (guardando) "Guardando…" else "Guardar medicamento") }
        }
    }
}

@Composable
private fun SeccionMedicamento(titulo: String, contenido: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = CuidaleThemeExtras.requestSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium)
            contenido()
        }
    }
}
