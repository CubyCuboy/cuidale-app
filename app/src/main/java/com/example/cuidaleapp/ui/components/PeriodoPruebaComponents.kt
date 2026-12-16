package com.example.cuidaleapp.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.models.PeriodoPruebaConfig
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.models.TipoDuracion
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.HorarioUtils
import com.example.cuidaleapp.viewmodel.SolicitudViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Opción de duración del período de prueba, ya convertida a turnos según el horario del contrato. */
data class OpcionPrueba(val etiqueta: String, val turnos: Int, val valida: Boolean)

object PeriodoPrueba {
    const val MIN_TURNOS = 3
    const val MAX_TURNOS = 78 // equivalente a 3 meses con 6 días por semana

    /** Ventanas de tiempo que se ofrecen; se traducen a la cantidad de turnos que caben en ellas. */
    val ventanas = listOf("1 semana" to 7, "2 semanas" to 14, "1 mes" to 30, "2 meses" to 60, "3 meses" to 90)

    val causalesRepresentante = listOf(
        "no_cumple_expectativas" to "No cumple mis expectativas",
        "no_requerido" to "Ya no necesito el servicio",
        "motivo_representante" to "Otro motivo (descríbelo)"
    )
    val causalesCuidador = listOf("motivo_cuidador" to "Motivo personal (descríbelo)")

    /**
     * Opciones para crear la solicitud: "3 turnos" o una ventana de tiempo convertida a turnos.
     * No puede superar la duración del contrato ni los turnos que este tiene.
     */
    fun calcularOpciones(contarTurnos: (Int) -> Int, turnosContrato: Int?, duracionContratoDias: Long?): List<OpcionPrueba> {
        val lista = mutableListOf(OpcionPrueba("3 turnos", MIN_TURNOS, turnosContrato == null || turnosContrato >= MIN_TURNOS))
        ventanas.forEach { (etiqueta, dias) ->
            val turnos = contarTurnos(dias).coerceAtMost(MAX_TURNOS)
            val cabe = duracionContratoDias == null || dias <= duracionContratoDias
            lista += OpcionPrueba(etiqueta, turnos, cabe && turnos >= MIN_TURNOS && (turnosContrato == null || turnos <= turnosContrato))
        }
        return lista
    }

    fun duracion(etiqueta: String, cantidad: Int): String =
        if (etiqueta.isBlank() || etiqueta.endsWith("turnos")) "$cantidad turnos" else "$etiqueta ($cantidad turnos)"

    fun causal(clave: String): String =
        (causalesRepresentante + causalesCuidador).firstOrNull { it.first == clave }?.second?.substringBefore(" (") ?: clave

    fun fecha(iso: String?): String = iso?.takeIf { it.isNotBlank() }?.let {
        runCatching { LocalDate.parse(it).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }.getOrDefault(it)
    } ?: "-"
}

/** Selector que se muestra al crear la solicitud. */
@Composable
fun PeriodoPruebaSelector(
    activo: Boolean,
    etiqueta: String,
    opciones: List<OpcionPrueba>,
    onChange: (activo: Boolean, opcion: OpcionPrueba?) -> Unit
) {
    val colores = MaterialTheme.colorScheme
    val disponibles = opciones.filter { it.valida }
    val elegida = disponibles.firstOrNull { it.etiqueta == etiqueta } ?: disponibles.firstOrNull()
    var mostrarDuraciones by remember { mutableStateOf(false) }
    var mostrarCondiciones by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colores.tertiaryContainer,
                contentColor = colores.onTertiaryContainer
            ) {
                Icon(Icons.Default.HourglassTop, null, Modifier.padding(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("Período de prueba", style = MaterialTheme.typography.titleMedium)
                Text("Opcional", style = MaterialTheme.typography.bodySmall, color = colores.onSurfaceVariant)
            }
            Switch(
                checked = activo,
                enabled = elegida != null,
                onCheckedChange = { onChange(it, elegida) },
                thumbContent = {
                    if (activo) Icon(Icons.Default.Check, null, Modifier.size(SwitchDefaults.IconSize))
                },
                modifier = Modifier.semantics { contentDescription = "Incluir período de prueba" }
            )
        }
        Text(
            if (elegida == null) "Tu agenda debe incluir al menos 3 turnos para activar la prueba."
            else "Permite probar el servicio antes de confirmar al cuidador.",
            style = MaterialTheme.typography.bodyMedium,
            color = colores.onSurfaceVariant
        )
        if (activo && elegida != null) {
            HorizontalDivider(color = colores.outlineVariant)
            Text("Duración de la prueba", style = MaterialTheme.typography.labelLarge)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val ancho = maxWidth
                OutlinedButton(
                    onClick = { mostrarDuraciones = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(PeriodoPrueba.duracion(elegida.etiqueta, elegida.turnos), Modifier.weight(1f))
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(
                    expanded = mostrarDuraciones,
                    onDismissRequest = { mostrarDuraciones = false },
                    modifier = Modifier.width(ancho)
                ) {
                    disponibles.forEach { opcion ->
                        DropdownMenuItem(
                            text = { Text(PeriodoPrueba.duracion(opcion.etiqueta, opcion.turnos)) },
                            trailingIcon = if (opcion == elegida) {
                                { Icon(Icons.Default.Check, contentDescription = "Seleccionada") }
                            } else null,
                            onClick = {
                                onChange(true, opcion)
                                mostrarDuraciones = false
                            }
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colores.tertiaryContainer,
                contentColor = colores.onTertiaryContainer
            ) {
                Text(
                    "Según tu agenda, la prueba requiere ${elegida.turnos} turnos realizados.",
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            TextButton(onClick = { mostrarCondiciones = !mostrarCondiciones }) {
                Text(if (mostrarCondiciones) "Ocultar condiciones" else "Cómo funciona la prueba")
                Spacer(Modifier.width(4.dp))
                Icon(if (mostrarCondiciones) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            if (mostrarCondiciones) {
                Text(
                    "La prueba comienza cuando el cuidador acepta sus condiciones. Cualquiera de las partes puede cancelarla. " +
                        "Si se completan los turnos sin que confirmes al cuidador, el contrato termina y la solicitud vuelve a publicarse.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colores.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun PruebaBadge(solicitud: SolicitudCuidado) {
    val config = solicitud.periodoPrueba?.takeIf { it.activo } ?: return
    val prueba = solicitud.prueba
    val colors = MaterialTheme.colorScheme
    val (texto, color) = when {
        solicitud.estado == "abierta" -> "Con prueba: ${PeriodoPrueba.duracion(config.etiqueta, config.cantidad)}" to colors.tertiary
        solicitud.estado == "cerrada" && prueba == null -> "Prueba por aceptar" to CuidaleThemeExtras.customColors.warning
        prueba != null && prueba.estado == "en_curso" && prueba.cancelacion != null ->
            (if (prueba.cancelacion.fecha.isNotBlank()) "Prueba cancelada · termina ${PeriodoPrueba.fecha(prueba.cancelacion.fecha)}"
            else "Prueba cancelada · termina al último turno") to colors.error
        prueba != null && prueba.estado == "en_curso" -> "En prueba · ${prueba.realizados}/${prueba.cantidad} turnos" to colors.tertiary
        prueba?.estado == "superada" -> "Prueba superada" to CuidaleThemeExtras.customColors.success
        else -> return
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.HourglassTop, null, tint = color, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            Text(texto, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

/** Condiciones de la prueba cuando el contrato aún no está aceptado (propuestas). */
@Composable
fun PeriodoPruebaResumen(config: PeriodoPruebaConfig, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.tertiary.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.4f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.HourglassTop, null, tint = colors.tertiary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Incluye período de prueba de ${PeriodoPrueba.duracion(config.etiqueta, config.cantidad)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            ReglasPrueba()
        }
    }
}

@Composable
private fun ReglasPrueba() {
    val reglas = listOf(
        "Parte cuando el cuidador acepta las condiciones.",
        "Cualquiera de las partes puede cancelarla sin esperar la aceptación de la otra.",
        "Se mide en turnos realizados y avisa antes del último. Si se completan sin confirmación, el contrato termina.",
        "Los turnos se pagan igual que en el contrato."
    )
    reglas.forEach { regla ->
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(14.dp).padding(top = 2.dp))
            Spacer(Modifier.width(6.dp))
            Text(regla, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Panel del período de prueba dentro del contrato. Se diferencia del contrato normal por su color, su barra de
 * avance, sus reglas visibles y por las decisiones propias de la prueba (confirmar, extender, cancelar).
 */
@Composable
fun PeriodoPruebaPanel(
    solicitudInicial: SolicitudCuidado,
    currentUid: String,
    viewModel: SolicitudViewModel,
    modifier: Modifier = Modifier
) {
    val solViva by remember(solicitudInicial.id) { viewModel.observarSolicitud(solicitudInicial.id) }
        .collectAsState(initial = solicitudInicial)
    val sol = solViva ?: solicitudInicial
    val config = sol.periodoPrueba?.takeIf { it.activo } ?: return
    val prueba = sol.prueba
    val esRep = currentUid == sol.representanteUid
    val otro = if (esRep) sol.cuidadorNombre.ifBlank { "el cuidador" } else sol.representanteNombre.ifBlank { "el representante" }
    val colors = MaterialTheme.colorScheme
    val acento = colors.tertiary
    val context = LocalContext.current
    val hoy = remember { HorarioUtils.hoyChile() }

    var ocupado by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var dialogo by remember { mutableStateOf<String?>(null) }

    fun ejecutar(accion: String, extra: Map<String, Any?> = emptyMap(), exito: String) {
        ocupado = true
        error = null
        viewModel.accionPrueba(
            solicitudId = sol.id,
            accion = accion,
            extra = extra,
            onSuccess = {
                ocupado = false
                dialogo = null
                Toast.makeText(context, exito, Toast.LENGTH_LONG).show()
            },
            onError = { mensaje ->
                ocupado = false
                error = mensaje
            }
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = acento.copy(alpha = 0.08f),
        border = BorderStroke(1.5.dp, acento.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(10.dp), color = acento.copy(alpha = 0.15f), modifier = Modifier.size(36.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.HourglassTop, null, tint = acento, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Período de prueba", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        PeriodoPrueba.duracion(prueba?.etiqueta ?: config.etiqueta, prueba?.cantidad ?: config.cantidad) +
                            (if ((prueba?.extensiones ?: 0) > 0) " · extendida ${prueba!!.extensiones} vez/veces" else ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                PruebaBadge(sol)
            }

            if (prueba != null && prueba.cantidad > 0) {
                LinearProgressIndicator(
                    progress = { (prueba.realizados.toFloat() / prueba.cantidad).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = acento,
                    trackColor = acento.copy(alpha = 0.15f)
                )
                Text(
                    "${prueba.realizados} de ${prueba.cantidad} turnos realizados" +
                        (prueba.finEstimado?.let { " · último turno estimado: ${PeriodoPrueba.fecha(it)}" } ?: "") +
                        " · desde ${PeriodoPrueba.fecha(prueba.inicio)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
                Text(
                    "Solo cuentan los turnos realizados; los días sin turno o los turnos que no se hicieron no suman.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }

            when {
                prueba == null && sol.estado == "cerrada" -> {
                    ReglasPrueba()
                    if (esRep) {
                        Text("Esperando que $otro acepte las condiciones de la prueba.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(
                            "Para comenzar a trabajar, revisa y acepta las condiciones de la prueba.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !ocupado,
                                onClick = { dialogo = "aceptar" },
                                colors = ButtonDefaults.buttonColors(containerColor = acento)
                            ) { Text("Aceptar condiciones") }
                            OutlinedButton(enabled = !ocupado, onClick = { dialogo = "rechazar" }) { Text("Rechazar") }
                        }
                    }
                }
                prueba != null && prueba.estado == "en_curso" -> {
                    prueba.cancelacion?.let { c ->
                        AvisoPrueba(
                            color = colors.error,
                            texto = "Prueba cancelada por ${if (c.autorUid == currentUid) "ti" else otro}: " +
                                "${PeriodoPrueba.causal(c.causal)}. " +
                                (if (c.fecha.isNotBlank()) "El contrato termina el ${PeriodoPrueba.fecha(c.fecha)}"
                                else "El contrato termina al cerrar el último turno de prueba") +
                                (if (c.motivo.isNotBlank()) ". Motivo: ${c.motivo}" else ".")
                        )
                    }
                    val ext = prueba.extension?.takeIf { it.estado == "propuesta" }
                    if (ext != null) {
                        AvisoPrueba(
                            color = acento,
                            texto = "Extensión propuesta: ${ext.turnos} turnos más" +
                                (ext.finEstimado?.let { " (último turno estimado: ${PeriodoPrueba.fecha(it)})" } ?: "") +
                                (ext.patron?.let { " con nuevo horario: ${HorarioUtils.formatDiasSemana(it.diasSemana)}, ${it.horaEntrada} a ${it.horaSalida}" } ?: "") +
                                (if (ext.diasExtra.isNotEmpty()) " (${ext.diasExtra.size} días adicionales)" else "") + "."
                        )
                        if (ext.autorUid != currentUid) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !ocupado,
                                    colors = ButtonDefaults.buttonColors(containerColor = acento),
                                    onClick = {
                                        ejecutar("responder_extension_prueba", mapOf("propuestaId" to ext.id, "acepta" to true), "Extensión aceptada.")
                                    }
                                ) { Text("Aceptar extensión") }
                                OutlinedButton(
                                    enabled = !ocupado,
                                    onClick = {
                                        ejecutar("responder_extension_prueba", mapOf("propuestaId" to ext.id, "acepta" to false), "Extensión rechazada.")
                                    }
                                ) { Text("Rechazar") }
                            }
                        } else {
                            Text("Esperando la respuesta de $otro.", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                    if (esRep && (prueba.cancelacion == null || prueba.cancelacion.autorUid == currentUid)) {
                        Button(
                            enabled = !ocupado,
                            onClick = { dialogo = "confirmar" },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = CuidaleThemeExtras.customColors.success)
                        ) {
                            Icon(Icons.Default.Verified, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (prueba.cancelacion != null) "Anular cancelación y confirmar"
                                else "Confirmar a ${sol.cuidadorNombre.ifBlank { "este cuidador" }}"
                            )
                        }
                    }
                    if (prueba.cancelacion == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            if (esRep) OutlinedButton(
                                enabled = !ocupado && ext == null,
                                onClick = { dialogo = "extender" },
                                modifier = Modifier.weight(1f)
                            ) { Text("Extender prueba") }
                            OutlinedButton(
                                enabled = !ocupado,
                                onClick = { dialogo = "cancelar" },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                                border = BorderStroke(1.dp, colors.error.copy(alpha = 0.6f))
                            ) { Text("Cancelar prueba") }
                        }
                    }
                }
                prueba?.estado == "superada" -> AvisoPrueba(
                    color = CuidaleThemeExtras.customColors.success,
                    texto = if (esRep) "Confirmaste a ${sol.cuidadorNombre}. El contrato sigue según lo pactado."
                    else "¡Superaste el período de prueba! El contrato sigue según lo pactado."
                )
                prueba?.estado == "cancelada" -> AvisoPrueba(colors.error, "El período de prueba fue cancelado y el contrato terminó.")
                prueba?.estado == "vencida" -> AvisoPrueba(colors.onSurfaceVariant, "El período de prueba venció sin confirmación y el contrato terminó.")
            }

            error?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = colors.error) }
        }
    }

    when (dialogo) {
        "aceptar" -> AlertDialog(
            onDismissRequest = { dialogo = null },
            title = { Text("Aceptar período de prueba") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Duración: ${PeriodoPrueba.duracion(config.etiqueta, config.cantidad)}. Solo cuentan los turnos realizados.", fontWeight = FontWeight.SemiBold)
                    ReglasPrueba()
                }
            },
            confirmButton = {
                TextButton(enabled = !ocupado, onClick = {
                    val inicio = maxOf(HorarioUtils.timestampToLocalDate(sol.fechaInicio) ?: hoy, hoy)
                    val finEstimado = HorarioUtils.proyectarTurnos(sol, inicio, inicio.plusDays(91))
                        .filter { it.esLaborable }
                        .getOrNull(config.cantidad - 1)?.fecha
                    ejecutar("aceptar_prueba", mapOf("finEstimado" to finEstimado?.toString()), "Período de prueba iniciado.")
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { dialogo = null }) { Text("Volver") } }
        )
        "rechazar" -> MotivoPruebaDialog(
            titulo = "Rechazar condiciones de prueba",
            descripcion = "La solicitud volverá a quedar abierta para otros cuidadores.",
            accion = "Rechazar",
            ocupado = ocupado,
            onDismiss = { dialogo = null },
            onConfirmar = { motivo -> ejecutar("rechazar_prueba", mapOf("motivo" to motivo), "Condiciones rechazadas.") }
        )
        "confirmar" -> AlertDialog(
            onDismissRequest = { dialogo = null },
            icon = { Icon(Icons.Default.Verified, null, tint = CuidaleThemeExtras.customColors.success) },
            title = { Text("Confirmar a ${sol.cuidadorNombre.ifBlank { "este cuidador" }}") },
            text = {
                val fin = HorarioUtils.timestampToLocalDate(sol.fechaFin)
                Text(
                    "Dejará de estar en prueba y seguirá trabajando contigo " +
                        (if (sol.resolvedTipoDuracion() == TipoDuracion.INDEFINIDO || fin == null) "de forma indefinida."
                        else "hasta el ${fin.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}, como pactaron.") +
                        (if (prueba?.cancelacion != null) " Se anulará la cancelación que habías programado." else "")
                )
            },
            confirmButton = {
                TextButton(enabled = !ocupado, onClick = { ejecutar("confirmar_prueba", exito = "Cuidador confirmado.") }) { Text("Confirmar") }
            },
            dismissButton = { TextButton(onClick = { dialogo = null }) { Text("Volver") } }
        )
        "cancelar" -> if (prueba != null) CancelarPruebaDialog(
            esRepresentante = esRep,
            limiteFecha = HorarioUtils.timestampToLocalDate(sol.fechaFin)?.takeIf { sol.resolvedTipoDuracion() != TipoDuracion.INDEFINIDO }
                ?: hoy.plusDays(92),
            ocupado = ocupado,
            onDismiss = { dialogo = null },
            onConfirmar = { extra -> ejecutar("cancelar_prueba", extra, "Cancelación registrada.") }
        )
        "extender" -> if (esRep && prueba != null) ExtenderPruebaDialog(
            solicitud = sol,
            finEstimado = prueba.finEstimado,
            ocupado = ocupado,
            onDismiss = { dialogo = null },
            onConfirmar = { extra -> ejecutar("proponer_extension_prueba", extra, "Propuesta de extensión enviada a $otro.") }
        )
    }
}

@Composable
private fun AvisoPrueba(color: Color, texto: String) {
    Surface(shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.10f), modifier = Modifier.fillMaxWidth()) {
        Text(texto, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
    }
}

@Composable
private fun MotivoPruebaDialog(
    titulo: String,
    descripcion: String,
    accion: String,
    ocupado: Boolean,
    onDismiss: () -> Unit,
    onConfirmar: (String) -> Unit
) {
    var motivo by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(descripcion, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it.take(300) },
                    label = { Text("Motivo (obligatorio)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !ocupado && motivo.trim().length >= 5, onClick = { onConfirmar(motivo.trim()) }) { Text(accion) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Volver") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CancelarPruebaDialog(
    esRepresentante: Boolean,
    limiteFecha: LocalDate,
    ocupado: Boolean,
    onDismiss: () -> Unit,
    onConfirmar: (Map<String, Any?>) -> Unit
) {
    val causales = if (esRepresentante) PeriodoPrueba.causalesRepresentante else PeriodoPrueba.causalesCuidador
    val hoy = remember { HorarioUtils.hoyChile() }
    var causal by remember { mutableStateOf(causales.first().first) }
    var momento by remember { mutableStateOf("al_terminar_turno") }
    var fecha by remember { mutableStateOf(hoy) }
    var motivo by remember { mutableStateOf("") }
    var mostrarCalendario by remember { mutableStateOf(false) }
    val requiereMotivo = causal.startsWith("motivo_")
    val valido = !requiereMotivo || motivo.trim().length >= 5

    if (mostrarCalendario) {
        val estado = rememberDatePickerState(
            initialSelectedDateMillis = HorarioUtils.millisParaPicker(fecha),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val dia = HorarioUtils.fechaDePicker(utcTimeMillis) ?: return false
                    return !dia.isBefore(hoy) && !dia.isAfter(limiteFecha)
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { mostrarCalendario = false },
            confirmButton = {
                TextButton(onClick = {
                    HorarioUtils.fechaDePicker(estado.selectedDateMillis)?.let { fecha = it }
                    mostrarCalendario = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { mostrarCalendario = false }) { Text("Cancelar") } }
        ) { DatePicker(state = estado) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("Cancelar período de prueba") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Durante la prueba no necesitas la aceptación de la otra parte. Los turnos realizados se pagan igual.",
                    style = MaterialTheme.typography.bodySmall)
                Text("Causa", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                causales.forEach { (clave, texto) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = causal == clave, onClick = { causal = clave })
                        Text(texto, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("¿Cuándo termina?", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                listOf(
                    "al_terminar_turno" to "Al terminar el turno (hoy mismo si no hay uno en curso)",
                    "fecha" to "En una fecha: ${fecha.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}",
                    "fin_periodo" to "Al cerrar el último turno de prueba"
                ).forEach { (clave, texto) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = momento == clave, onClick = {
                            momento = clave
                            if (clave == "fecha") mostrarCalendario = true
                        })
                        Text(texto, style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it.take(300) },
                    label = { Text(if (requiereMotivo) "Describe el motivo (obligatorio)" else "Comentario (opcional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !ocupado && valido, onClick = {
                onConfirmar(
                    mapOf(
                        "causal" to causal,
                        "momento" to momento,
                        "fecha" to if (momento == "fecha") fecha.toString() else null,
                        "motivo" to motivo.trim()
                    )
                )
            }) { Text("Cancelar prueba", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Volver") } }
    )
}

/** Campo de hora con reloj nativo (sin escribir a mano). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HoraCampo(etiqueta: String, hora: String, onCambio: (String) -> Unit, modifier: Modifier = Modifier) {
    var abierto by remember { mutableStateOf(false) }
    OutlinedCard(onClick = { abierto = true }, modifier = modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(etiqueta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(hora, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
    if (abierto) {
        val partes = hora.split(":")
        val estado = rememberTimePickerState(
            initialHour = partes.getOrNull(0)?.toIntOrNull() ?: 9,
            initialMinute = partes.getOrNull(1)?.toIntOrNull() ?: 0,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { abierto = false },
            confirmButton = {
                TextButton(onClick = {
                    onCambio(String.format(java.util.Locale.ROOT, "%02d:%02d", estado.hour, estado.minute))
                    abierto = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { abierto = false }) { Text("Cancelar") } },
            text = { TimePicker(state = estado) }
        )
    }
}

/**
 * Extensión de la prueba, también medida en turnos: "3 turnos" o una ventana de tiempo convertida a los turnos
 * que caben según el horario elegido (el actual o uno nuevo). Si el nuevo horario se acepta, la agenda se ajusta sola.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtenderPruebaDialog(
    solicitud: SolicitudCuidado,
    finEstimado: String?,
    ocupado: Boolean,
    onDismiss: () -> Unit,
    onConfirmar: (Map<String, Any?>) -> Unit
) {
    val hoy = remember { HorarioUtils.hoyChile() }
    val esEventual = solicitud.resolvedTipoDuracion() == TipoDuracion.TEMPORAL_CORTO
    val existentes = remember(solicitud.diasPlanificados) {
        solicitud.diasPlanificados.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
    }
    val base = remember(finEstimado, existentes) {
        val ultimo = listOfNotNull(finEstimado?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, existentes.maxOrNull()).maxOrNull()
        maxOf(ultimo ?: hoy, hoy)
    }
    var etiqueta by remember { mutableStateOf("3 turnos") }
    var nuevoHorario by remember { mutableStateOf(false) }
    val patronActual = solicitud.patronSemanal
    var diasSemana by remember { mutableStateOf(patronActual?.diasSemana.orEmpty().ifEmpty { listOf(1, 2, 3, 4, 5) }) }
    var entrada by remember { mutableStateOf(patronActual?.horaEntrada ?: "09:00") }
    var salida by remember { mutableStateOf(patronActual?.horaSalida ?: "18:00") }
    var motivo by remember { mutableStateOf("") }

    // Días de la semana que se usan para contar los turnos de la extensión.
    val semana = if (esEventual) existentes.map { it.dayOfWeek.value }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5) }
    else if (nuevoHorario) diasSemana.toSet() else patronActual?.diasSemana.orEmpty().toSet().ifEmpty { setOf(1, 2, 3, 4, 5) }
    fun diasCandidatos(): Sequence<LocalDate> = generateSequence(base.plusDays(1)) { it.plusDays(1) }
        .take(400)
        .filter { it.dayOfWeek.value in semana && it !in existentes }
    val opciones = remember(semana, base, existentes) {
        listOf(OpcionPrueba("3 turnos", PeriodoPrueba.MIN_TURNOS, true)) + PeriodoPrueba.ventanas.map { (et, dias) ->
            val tope = base.plusDays(dias.toLong())
            val n = diasCandidatos().takeWhile { !it.isAfter(tope) }.count().coerceAtMost(PeriodoPrueba.MAX_TURNOS)
            OpcionPrueba(et, n, n >= PeriodoPrueba.MIN_TURNOS)
        }
    }
    val opcion = opciones.firstOrNull { it.etiqueta == etiqueta && it.valida } ?: opciones.first()
    val diasNuevos = remember(opcion, semana, base) { diasCandidatos().take(opcion.turnos).toList() }
    val finNuevo = diasNuevos.lastOrNull()
    val finContrato = HorarioUtils.timestampToLocalDate(solicitud.fechaFin)
    val extiendeContrato = solicitud.resolvedTipoDuracion() != TipoDuracion.INDEFINIDO &&
        finContrato != null && finNuevo != null && finNuevo.isAfter(finContrato)
    val horasValidas = HorarioUtils.esHorarioTurnoValido(entrada, salida)
    val valido = diasNuevos.size >= PeriodoPrueba.MIN_TURNOS && (esEventual || !nuevoHorario || (diasSemana.isNotEmpty() && horasValidas))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Extender período de prueba") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("La otra parte debe aceptar la extensión. Se cuentan solo turnos realizados.", style = MaterialTheme.typography.bodySmall)
                if (!esEventual) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = !nuevoHorario, onClick = { nuevoHorario = false })
                        Text("Mantener el horario actual", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = nuevoHorario, onClick = { nuevoHorario = true })
                        Text("Probar con otro horario", style = MaterialTheme.typography.bodySmall)
                    }
                    if (nuevoHorario) {
                        DiaSemanaSelector(
                            diasSeleccionados = diasSemana,
                            onToggleDia = { d -> diasSemana = if (d in diasSemana) diasSemana - d else (diasSemana + d).sorted() },
                            onMaxDiasAlcanzado = {}
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HoraCampo("Entrada", entrada, { entrada = it }, Modifier.weight(1f))
                            HoraCampo("Salida", salida, { salida = it }, Modifier.weight(1f))
                        }
                        if (!horasValidas) {
                            Text("La salida debe ser posterior a la entrada.", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error)
                        }
                        Text("Si se acepta, los turnos futuros de la agenda se ajustan solos a este horario.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    opciones.forEach { o ->
                        FilterChip(
                            selected = o.etiqueta == opcion.etiqueta,
                            enabled = o.valida,
                            onClick = { etiqueta = o.etiqueta },
                            label = { Text(if (o.etiqueta.endsWith("turnos")) o.etiqueta else "${o.etiqueta} · ${o.turnos}") }
                        )
                    }
                }
                Text(
                    "Se suman ${diasNuevos.size} turnos" +
                        (finNuevo?.let { " · último turno estimado: ${it.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (extiendeContrato) {
                    Text("El contrato también se extenderá hasta esa fecha.", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary)
                }
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it.take(300) },
                    label = { Text("Comentario (opcional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !ocupado && valido, onClick = {
                onConfirmar(
                    mapOf(
                        "turnos" to diasNuevos.size,
                        "etiqueta" to opcion.etiqueta,
                        "finEstimado" to finNuevo?.toString(),
                        "patron" to if (!esEventual && nuevoHorario) mapOf(
                            "diasSemana" to diasSemana, "horaEntrada" to entrada, "horaSalida" to salida
                        ) else null,
                        "diasExtra" to if (esEventual) diasNuevos.map { it.toString() } else emptyList<String>(),
                        "motivo" to motivo.trim()
                    )
                )
            }) { Text("Proponer extensión") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Volver") } }
    )
}
