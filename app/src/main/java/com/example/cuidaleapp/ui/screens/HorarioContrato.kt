package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.models.FeriadoConfig
import com.example.cuidaleapp.models.EstadoAtencionFeriado
import com.example.cuidaleapp.utils.FirebaseFunctionsApi
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.MontoUtils
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.functions.FirebaseFunctionsException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.coroutines.launch

@IgnoreExtraProperties
data class TurnoProgramado(
    val dia: String = "",
    val entrada: String = "",
    val salida: String = "",
    val frecuencia: String = ""
)

@IgnoreExtraProperties
data class PropuestaHorario(
    val id: String = "",
    val estado: String = "",
    val alcance: String = "",
    val frecuencia: String = "",
    val tarifaHora: Long = 0,
    val turnos: List<TurnoProgramado> = emptyList()
)

@IgnoreExtraProperties
data class HorarioContrato(
    val turnos: Map<String, TurnoProgramado> = emptyMap(),
    val propuesta: PropuestaHorario? = null
)

internal fun HorarioContrato.tieneAgendaAprobada() = turnos.isNotEmpty() || propuesta?.estado == "aceptada"

internal fun HorarioContrato.esDiaLibre(solicitud: SolicitudCuidado, dia: LocalDate): Boolean {
    if (tieneAgendaAprobada()) return dia.toString() !in turnos
    return com.example.cuidaleapp.utils.HorarioUtils.proyectarTurnos(solicitud, dia, dia).none { it.esLaborable }
}

private val diasCortos = listOf("Lu", "Ma", "Mi", "Ju", "Vi", "Sá", "Do")
private val formatoMes = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("es-CL"))
internal val formatoDia = DateTimeFormatter.ofPattern("EEE d MMM", Locale.forLanguageTag("es-CL"))
internal val horaValida = Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$")
internal val frecuencias = mapOf("turno" to "Por turno", "dia" to "Por día", "semana" to "Por semana", "mes" to "Por mes")

internal fun inicioCalendario(fecha: LocalDate, semanal: Boolean): LocalDate =
    if (semanal) fecha.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) else fecha.withDayOfMonth(1)

@Composable
internal fun CalendarioPlan(
    referencia: LocalDate,
    semanal: Boolean,
    seleccion: Set<LocalDate>,
    onMover: (Long) -> Unit,
    onDia: (LocalDate) -> Unit,
    habilitado: (LocalDate) -> Boolean = { !it.isBefore(LocalDate.now(ZoneId.of("America/Santiago"))) },
    turnosPasadosRealizados: Set<LocalDate> = emptySet(),
    hoy: LocalDate = LocalDate.now(ZoneId.of("America/Santiago")),
    diasModificados: Set<LocalDate> = emptySet(),
    diasCancelados: Set<LocalDate> = emptySet(),
    mostrarFeriadosChile: Boolean = true,
    configuracionFeriados: Map<String, FeriadoConfig> = emptyMap(),
    primeraFecha: LocalDate? = null
) {
    val inicio = inicioCalendario(referencia, semanal)
    val dias = if (semanal) 7 else YearMonth.from(inicio).lengthOfMonth()
    val vacios = inicio.dayOfWeek.value - 1
    val celdas = (0 until (vacios + dias + 6) / 7 * 7).map { indice ->
        (indice - vacios).takeIf { it in 0 until dias }?.let { inicio.plusDays(it.toLong()) }
    }
    val puedeRetroceder = primeraFecha == null || inicio.isAfter(primeraFecha)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (puedeRetroceder) {
                IconButton(onClick = { onMover(-1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Período anterior")
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }
            Text(
                if (semanal) "${inicio.format(formatoDia)} – ${inicio.plusDays(6).format(formatoDia)}"
                else inicio.format(formatoMes).replaceFirstChar { it.uppercase() },
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(onClick = { onMover(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Período siguiente")
            }
        }
        Row(Modifier.fillMaxWidth()) {
            diasCortos.forEach {
                Text(
                    it,
                    Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        celdas.chunked(7).forEach { semana ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                semana.forEach { dia ->
                    if (dia == null) {
                        Spacer(Modifier.weight(1f).height(44.dp))
                    } else {
                        val esHoy = dia == hoy
                        val esPasado = dia.isBefore(hoy)
                        val marcado = dia in seleccion
                        val modificado = dia in diasModificados
                        val cancelado = dia in diasCancelados
                        val pasadoRealizado = esPasado && dia in turnosPasadosRealizados
                        val feriado = if (mostrarFeriadosChile) com.example.cuidaleapp.utils.HorarioUtils.getFeriadoInfo(dia) else null

                        val cfg = configuracionFeriados[dia.toString()]
                        val esNoTrabaja = feriado != null && (cfg?.estadoAtencion == EstadoAtencionFeriado.NO_TRABAJA.name || (cfg == null && feriado.irrenunciable))

                        val colors = MaterialTheme.colorScheme
                        val customColors = CuidaleThemeExtras.customColors
                        val (colorFondo, colorTexto) = when {
                            esNoTrabaja -> (if (customColors.isDark) colors.errorContainer.copy(alpha = 0.35f) else Color(0xFFFFEBEE)) to colors.onSurface
                            cancelado -> (if (customColors.isDark) colors.errorContainer.copy(alpha = 0.45f) else Color(0xFFFFCDD2)) to colors.onSurface
                            pasadoRealizado -> (if (customColors.isDark) Color(0xFF154D3F) else Color(0xFFCBEFDC)) to colors.onSurface
                            esPasado -> colors.surfaceVariant.copy(alpha = 0.55f) to colors.onSurfaceVariant
                            feriado != null && !marcado -> (if (customColors.isDark) customColors.warningContainer else Color(0xFFFFF3E0)) to colors.onSurface
                            esHoy && marcado -> colors.primary to colors.onPrimary
                            marcado -> (if (customColors.isDark) Color(0xFF154D3F) else Color(0xFFCBEFDC)) to colors.onSurface
                            esHoy -> (if (customColors.isDark) colors.primaryContainer else Color(0xFFE0F2FE)) to colors.primary
                            else -> (if (customColors.isDark) colors.surfaceVariant.copy(alpha = 0.6f) else Color.White) to colors.onSurface
                        }
                        val borderColor = when {
                            esNoTrabaja -> colors.error
                            cancelado -> colors.error
                            feriado?.irrenunciable == true -> colors.error
                            feriado != null -> customColors.warning
                            esHoy -> colors.primary
                            marcado || pasadoRealizado -> customColors.success
                            else -> colors.outline.copy(alpha = 0.85f)
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .selectable(marcado, habilitado(dia) && !esPasado, Role.Checkbox) {
                                    if (!dia.isBefore(hoy)) onDia(dia)
                                },
                            shape = MaterialTheme.shapes.small,
                            color = colorFondo,
                            border = androidx.compose.foundation.BorderStroke(
                                width = if (marcado || esHoy || feriado != null) 1.5.dp else 1.dp,
                                color = borderColor
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Text(
                                    text = dia.dayOfMonth.toString(),
                                    color = colorTexto,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                // Indicadores no solo dependientes del color (punto superior derecho / inferior)
                                if (feriado != null) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(3.dp)
                                            .size(6.dp)
                                            .background(
                                                if (feriado.irrenunciable) colors.error else customColors.warning,
                                                CircleShape
                                            )
                                    )
                                }
                                if (modificado) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 3.dp)
                                            .size(width = 12.dp, height = 2.5.dp)
                                            .background(
                                                colors.primary,
                                                CircleShape
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun observarHorarioContrato(solicitudId: String): State<HorarioContrato> {
    val initial = remember(solicitudId) {
        if (solicitudId.isBlank()) HorarioContrato()
        else com.example.cuidaleapp.utils.AppDiskCacheStore.loadHorarioContrato(solicitudId) ?: HorarioContrato()
    }
    val horario = remember(solicitudId) { mutableStateOf(initial) }
    DisposableEffect(solicitudId) {
        if (solicitudId.isBlank()) return@DisposableEffect onDispose {}
        val listener = FirebaseFirestore.getInstance().collection("horarios_contrato")
            .document(solicitudId).addSnapshotListener { snap, _ ->
                val result = snap?.toObject(HorarioContrato::class.java) ?: HorarioContrato()
                horario.value = result
                com.example.cuidaleapp.utils.AppDiskCacheStore.saveHorarioContrato(solicitudId, result)
            }
        onDispose { listener.remove() }
    }
    return horario
}

internal data class HorasPlan(val entrada: String, val salida: String)

@Composable
internal fun HorarioContratoDialog(
    solicitud: SolicitudCuidado,
    horario: HorarioContrato,
    representante: Boolean,
    onNavigateToChat: (chatId: String, otherUid: String, initialMessage: String?) -> Unit = { _, _, _ -> },
    onCerrar: () -> Unit
) {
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

    AlertDialog(
        onDismissRequest = { if (!ocupado) onCerrar() },
        title = { Text("Horario del contrato", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(Modifier.heightIn(max = 580.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(true to "Semana", false to "Mes").forEach { (semana, nombre) ->
                        FilterChip(semanal == semana, {
                            semanal = semana
                        }, label = { Text(nombre) })
                    }
                }
                if (editando) {
                    Text("Hora de entrada y salida en formato de 24 horas (HH:mm).", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Deja al menos un día sin turno por semana, de lunes a domingo.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("La propuesta reemplaza los turnos futuros del período cuando el cuidador la acepte.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val horasReferencia = Regex("(\\d{2}:\\d{2}).*?(\\d{2}:\\d{2})").find(solicitud.horarioStr)?.groupValues
                    val entradaDef = horasReferencia?.get(1) ?: "09:00"
                    val salidaDef = horasReferencia?.get(2) ?: "18:00"
                    CalendarioPlan(referencia, semanal, seleccion.keys, { delta ->
                        referencia = if (semanal) referencia.plusWeeks(delta) else referencia.plusMonths(delta)
                    }, { dia ->
                        seleccion = if (dia in seleccion) seleccion - dia else seleccion +
                            (dia to HorasPlan(entradaDef, salidaDef))
                    }, { dia ->
                        if (dia.isBefore(hoy)) {
                            false
                        } else if (dia in seleccion) {
                            true
                        } else {
                            val inicioSemana = dia.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                            val finSemana = inicioSemana.plusDays(6)
                            val diasEnSemana = seleccion.keys.count { d -> !d.isBefore(inicioSemana) && !d.isAfter(finSemana) }
                            diasEnSemana < 6
                        }
                    })
                    if (semanasSinDescanso.isNotEmpty()) {
                        Text(
                            "Deja un día libre en la semana del ${semanasSinDescanso.first().format(formatoDia)}.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    seleccion.toSortedMap().forEach { (dia, horas) ->
                        Text(dia.format(formatoDia), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(horas.entrada, { valor ->
                                seleccion = seleccion + (dia to horas.copy(entrada = valor.take(5)))
                            }, Modifier.weight(1f), label = { Text("Entrada") }, singleLine = true)
                            OutlinedTextField(horas.salida, { valor ->
                                seleccion = seleccion + (dia to horas.copy(salida = valor.take(5)))
                            }, Modifier.weight(1f), label = { Text("Salida") }, singleLine = true)
                        }
                    }
                    Text("Frecuencia de pago", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    frecuencias.entries.chunked(2).forEach { fila ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            fila.forEach { (clave, texto) ->
                                FilterChip(frecuencia == clave, { frecuencia = clave }, label = { Text(texto) })
                            }
                        }
                    }
                } else {
                    val turnos = horario.turnos.values.filter { it.dia >= inicio.toString() && it.dia < fin.toString() }.sortedBy { it.dia }
                    val turnosPasadosRealizados = turnos.map { LocalDate.parse(it.dia) }.filter { it.isBefore(hoy) }.toSet()
                    Text("Turnos aceptados", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    CalendarioPlan(referencia, semanal, turnos.map { LocalDate.parse(it.dia) }.toSet(), { delta ->
                        referencia = if (semanal) referencia.plusWeeks(delta) else referencia.plusMonths(delta)
                    }, {}, { false }, turnosPasadosRealizados)
                    if (turnos.isEmpty()) Text("No hay turnos aceptados en este período.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    turnos.forEach { turno -> Text(detalleTurno(turno), color = MaterialTheme.colorScheme.onSurface) }
                    if (propuesta != null) {
                        HorizontalDivider()
                        Text("Propuesta ${propuesta.estado}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text("Pago ${frecuencias[propuesta.frecuencia]?.lowercase().orEmpty()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (propuesta.tarifaHora > 0) Text("Tarifa acordada: ${MontoUtils.formatClp(propuesta.tarifaHora)} por hora", color = MaterialTheme.colorScheme.onSurface)
                        propuesta.turnos.forEach { turno -> Text(detalleTurno(turno), color = MaterialTheme.colorScheme.onSurface) }
                        if (!representante && propuesta.estado == "pendiente") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(enabled = !ocupado, onClick = {
                                    ejecutar { FirebaseFunctionsApi.responderHorario(solicitud.id, propuesta.id, true) }
                                }) { Text("Aceptar") }
                                OutlinedButton(enabled = !ocupado, onClick = {
                                    ejecutar { FirebaseFunctionsApi.responderHorario(solicitud.id, propuesta.id, false) }
                                }) { Text("Rechazar") }
                            }
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            if (editando) {
                Button(
                    enabled = !ocupado && seleccion.isNotEmpty() && semanasSinDescanso.isEmpty() && seleccion.values.all {
                        horaValida.matches(it.entrada) && horaValida.matches(it.salida) && duracionValida(it.entrada, it.salida)
                    },
                    onClick = {
                        ejecutar {
                            FirebaseFunctionsApi.proponerHorario(solicitud.id, referencia.toString(), if (semanal) "semana" else "mes",
                                frecuencia, seleccion.toSortedMap().map { (dia, h) ->
                                    mapOf("dia" to dia.toString(), "entrada" to h.entrada, "salida" to h.salida)
                                })
                            val myUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
                            val otherUidTarget = if (myUid == solicitud.representanteUid) solicitud.cuidadorUid else solicitud.representanteUid
                            if (!otherUidTarget.isNullOrBlank()) {
                                val chatIdVal = if (myUid < otherUidTarget) "${myUid}_$otherUidTarget" else "${otherUidTarget}_$myUid"
                                val rolStr = if (representante) "representante" else "cuidador"
                                val mensajePropuesta = "He propuesto/actualizado el horario del contrato (${seleccion.size} días) como $rolStr. Revisa y acepta o propone cambios."
                                editando = false
                                onCerrar()
                                onNavigateToChat(chatIdVal, otherUidTarget, mensajePropuesta)
                            } else {
                                editando = false
                                onCerrar()
                            }
                        }
                    }
                ) { Text("Enviar propuesta") }
            } else {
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
                }) { Text(if (representante) "Proponer horario" else "Proponer cambios de horario") }
            }
        },
        dismissButton = {
            TextButton(enabled = !ocupado, onClick = { if (editando) editando = false else onCerrar() }) {
                Text(if (editando) "Volver" else "Cerrar")
            }
        }
    )
}

internal fun detalleTurno(turno: TurnoProgramado): String =
    "${LocalDate.parse(turno.dia).format(formatoDia)} · ${turno.entrada}–${turno.salida} · ${frecuencias[turno.frecuencia].orEmpty()}"

internal fun duracionValida(entrada: String, salida: String): Boolean {
    val inParts = entrada.split(":")
    val outParts = salida.split(":")
    if (inParts.size != 2 || outParts.size != 2) return false
    val inMin = (inParts[0].toIntOrNull() ?: return false) * 60 + (inParts[1].toIntOrNull() ?: return false)
    val outMin = (outParts[0].toIntOrNull() ?: return false) * 60 + (outParts[1].toIntOrNull() ?: return false)
    return (outMin - inMin) >= 60 // at least 1 hour
}
