package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.FirebaseFunctionsApi
import com.example.cuidaleapp.utils.MontoUtils
import com.google.firebase.functions.FirebaseFunctionsException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HorariosScreen(
    solicitud: SolicitudCuidado,
    currentUserId: String,
    isRepresentative: Boolean,
    onNavigateBack: () -> Unit,
    onNavigateToChat: (chatId: String, otherUid: String, initialMessage: String?) -> Unit
) {
    val horario by observarHorarioContrato(solicitud.id)
    val hoy = LocalDate.now(ZoneId.of("America/Santiago"))
    var referencia by remember { mutableStateOf(hoy) }
    var semanal by remember { mutableStateOf(true) }
    var editando by remember { mutableStateOf(false) }
    var frecuencia by remember { mutableStateOf("turno") }
    var seleccion by remember { mutableStateOf<Map<LocalDate, HorasPlan>>(emptyMap()) }
    var ocupado by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val propuesta = horario.propuesta
    val inicio = inicioCalendario(referencia, semanal)
    val fin = if (semanal) inicio.plusWeeks(1) else inicio.plusMonths(1)

    val semanasSinDescanso = remember(horario.turnos, seleccion, inicio, fin, hoy) {
        val vigentes = horario.turnos.keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .filter { it < hoy || it < inicio || it >= fin }
        val fechas = (vigentes + seleccion.keys).toSet()
        val semanasEditadas = seleccion.keys.map { inicioCalendario(it, true) }.toSet()
        fechas.groupingBy { inicioCalendario(it, true) }.eachCount()
            .filter { (semana, dias) -> semana in semanasEditadas && dias > 6 }
            .keys.sorted()
    }

    fun ejecutar(accion: suspend () -> Unit) {
        if (ocupado) return
        ocupado = true
        error = ""
        scope.launch {
            try {
                accion()
            } catch (e: FirebaseFunctionsException) {
                error = e.message ?: "No se pudo actualizar el horario."
            } finally {
                ocupado = false
            }
        }
    }

    val turnosAceptados = horario.turnos.values.filter { it.dia >= inicio.toString() && it.dia < fin.toString() }.sortedBy { it.dia }
    val turnosPasadosRealizados = turnosAceptados.map { LocalDate.parse(it.dia) }.filter { it.isBefore(hoy) }.toSet()

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.background(CuidaleThemeExtras.screenBackground),
        topBar = {
            TopAppBar(
                title = { Text("Horarios y turnos", style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            if (editando) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { editando = false },
                            enabled = !ocupado,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancelar")
                        }
                        Button(
                            onClick = {
                                ejecutar {
                                    FirebaseFunctionsApi.proponerHorario(solicitud.id, referencia.toString(), if (semanal) "semana" else "mes",
                                        frecuencia, seleccion.toSortedMap().map { (dia, h) ->
                                            mapOf("dia" to dia.toString(), "entrada" to h.entrada, "salida" to h.salida)
                                        })
                                    val otherUidTarget = if (currentUserId == solicitud.representanteUid) solicitud.cuidadorUid else solicitud.representanteUid
                                    if (!otherUidTarget.isNullOrBlank()) {
                                        val chatIdVal = if (currentUserId < otherUidTarget) "${currentUserId}_$otherUidTarget" else "${otherUidTarget}_$currentUserId"
                                        val rolStr = if (isRepresentative) "representante" else "cuidador"
                                        val mensajePropuesta = "He propuesto/actualizado el horario del contrato (${seleccion.size} días) como $rolStr. Revisa y acepta o propone cambios."
                                        editando = false
                                        onNavigateToChat(chatIdVal, otherUidTarget, mensajePropuesta)
                                    } else {
                                        editando = false
                                    }
                                }
                            },
                            enabled = !ocupado && seleccion.isNotEmpty() && semanasSinDescanso.isEmpty() && seleccion.values.all {
                                horaValida.matches(it.entrada) && horaValida.matches(it.salida) && duracionValida(it.entrada, it.salida)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (ocupado) "Enviando..." else "Enviar propuesta")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header / Status Card
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Estado del Contrato", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = when {
                                propuesta != null -> "Propuesta ${propuesta.estado} (${propuesta.turnos.size} turnos)"
                                turnosAceptados.isNotEmpty() -> "Horario activo (${turnosAceptados.size} turnos en este período)"
                                else -> "Sin turnos definidos aún"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (solicitud.horarioStr.isNotBlank()) {
                            Text("Horario referencial: ${solicitud.horarioStr}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // View vs Edit toggle / Proponer button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(true to "Semana", false to "Mes").forEach { (semana, nombre) ->
                            FilterChip(
                                selected = semanal == semana,
                                onClick = { semanal = semana },
                                label = { Text(nombre) }
                            )
                        }
                    }
                    if (!editando) {
                        Button(onClick = {
                            val horas = Regex("(\\d{2}:\\d{2}).*?(\\d{2}:\\d{2})").find(solicitud.horarioStr)?.groupValues
                            val entradaDef = horas?.get(1) ?: "09:00"
                            val salidaDef = horas?.get(2) ?: "18:00"
                            val vigentes = horario.turnos.values.filter { runCatching { LocalDate.parse(it.dia) }.getOrNull()?.let { !it.isBefore(hoy) } == true }
                            seleccion = if (vigentes.isNotEmpty()) {
                                vigentes.associate { LocalDate.parse(it.dia) to HorasPlan(it.entrada, it.salida) }
                            } else {
                                solicitud.diasPlanificados.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
                                    .filter { !it.isBefore(hoy) }
                                    .associateWith { HorasPlan(entradaDef, salidaDef) }
                            }
                            frecuencia = vigentes.firstOrNull()?.frecuencia?.takeIf { it in frecuencias } ?: frecuencia
                            editando = true
                        }) {
                            Text(if (isRepresentative) "Proponer horario" else "Proponer cambios de horario")
                        }
                    }
                }
            }

            // Calendar & Editing Section
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (editando) "Selecciona días y ajusta horas" else "Calendario de turnos aceptados",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (editando) {
                            Text("Deja al menos un día sin turno por semana (máximo 6 días por semana). Cada turno requiere al menos 1 hora de duración.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        val horasRef = Regex("(\\d{2}:\\d{2}).*?(\\d{2}:\\d{2})").find(solicitud.horarioStr)?.groupValues
                        val entradaDef = horasRef?.get(1) ?: "09:00"
                        val salidaDef = horasRef?.get(2) ?: "18:00"

                        CalendarioPlan(
                            referencia = referencia,
                            semanal = semanal,
                            seleccion = if (editando) seleccion.keys else turnosAceptados.map { LocalDate.parse(it.dia) }.toSet(),
                            onMover = { delta ->
                                referencia = if (semanal) referencia.plusWeeks(delta) else referencia.plusMonths(delta)
                            },
                            onDia = { dia ->
                                if (editando) {
                                    seleccion = if (dia in seleccion) seleccion - dia else seleccion + (dia to HorasPlan(entradaDef, salidaDef))
                                }
                            },
                            habilitado = { dia ->
                                if (!editando) {
                                    false
                                } else if (dia.isBefore(hoy)) {
                                    false
                                } else if (dia in seleccion) {
                                    true
                                } else {
                                    val inicioSemana = dia.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                                    val finSemana = inicioSemana.plusDays(6)
                                    val diasEnSemana = seleccion.keys.count { d -> !d.isBefore(inicioSemana) && !d.isAfter(finSemana) }
                                    diasEnSemana < 6
                                }
                            },
                            turnosPasadosRealizados = turnosPasadosRealizados,
                            hoy = hoy
                        )

                        if (editando && semanasSinDescanso.isNotEmpty()) {
                            Text(
                                "Deja un día libre en la semana del ${semanasSinDescanso.first().format(formatoDia)}.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // Edit Independent Hours Section (when editando is true)
            if (editando) {
                item {
                    Text("Horas independientes por día seleccionado (${seleccion.size} días)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                items(seleccion.keys.sorted().toList()) { dia ->
                    val horas = seleccion[dia] ?: HorasPlan("09:00", "18:00")
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(dia.format(formatoDia), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = horas.entrada,
                                    onValueChange = { valor ->
                                        seleccion = seleccion + (dia to horas.copy(entrada = valor.take(5)))
                                    },
                                    modifier = Modifier.weight(1f),
                                    label = { Text("Entrada (HH:mm)") },
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = horas.salida,
                                    onValueChange = { valor ->
                                        seleccion = seleccion + (dia to horas.copy(salida = valor.take(5)))
                                    },
                                    modifier = Modifier.weight(1f),
                                    label = { Text("Salida (HH:mm)") },
                                    singleLine = true
                                )
                            }
                        }
                    }
                }

                item {
                    Text("Frecuencia de pago", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    frecuencias.entries.chunked(2).forEach { fila ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            fila.forEach { (clave, texto) ->
                                FilterChip(
                                    selected = frecuencia == clave,
                                    onClick = { frecuencia = clave },
                                    label = { Text(texto) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            } else {
                // View Mode: Accepted turns list & Propuesta details
                item {
                    Text("Turnos actuales aceptados (${turnosAceptados.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                if (turnosAceptados.isEmpty()) {
                    item {
                        com.example.cuidaleapp.ui.components.CuidaleEmptyState(
                            "No hay turnos aceptados en este período.", "", Icons.Default.DateRange
                        )
                    }
                } else {
                    items(turnosAceptados) { turno ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(detalleTurno(turno), modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                if (propuesta != null) {
                    item {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Propuesta de Horario (${propuesta.estado})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Pago ${frecuencias[propuesta.frecuencia]?.lowercase().orEmpty()}")
                                if (propuesta.tarifaHora > 0) Text("Tarifa: ${MontoUtils.formatClp(propuesta.tarifaHora)} por hora")
                                propuesta.turnos.forEach { turno ->
                                    Text(detalleTurno(turno), style = MaterialTheme.typography.bodySmall)
                                }
                                if (propuesta.estado == "pendiente") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                        Button(
                                            enabled = !ocupado,
                                            onClick = {
                                                ejecutar { FirebaseFunctionsApi.responderHorario(solicitud.id, propuesta.id, true) }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Aceptar") }
                                        OutlinedButton(
                                            enabled = !ocupado,
                                            onClick = {
                                                ejecutar { FirebaseFunctionsApi.responderHorario(solicitud.id, propuesta.id, false) }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Rechazar") }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (error.isNotBlank()) {
                item {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
