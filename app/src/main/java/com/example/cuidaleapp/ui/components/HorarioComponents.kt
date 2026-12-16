package com.example.cuidaleapp.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.models.EstadoAtencionFeriado
import com.example.cuidaleapp.models.FeriadoConfig
import com.example.cuidaleapp.models.FrecuenciaPago
import com.example.cuidaleapp.models.TipoDuracion
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.FeriadoInfo
import com.example.cuidaleapp.utils.HorarioUtils
import com.example.cuidaleapp.utils.MontoUtils
import androidx.compose.ui.platform.LocalContext
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ModalidadServicioCard(
    title: String,
    badge: String,
    description: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    val container = if (selected) {
        if (customColors.isDark) colors.primary.copy(alpha = 0.2f) else colors.primaryContainer.copy(alpha = 0.55f)
    } else {
        CuidaleThemeExtras.requestSurface
    }
    val border = if (selected) colors.primary else CuidaleThemeExtras.requestBorder

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = BorderStroke(if (selected) 2.dp else 1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(12.dp),
                color = if (selected) colors.primary else colors.surfaceVariant
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) colors.primary.copy(alpha = 0.15f) else colors.surfaceVariant
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            color = if (selected) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            RadioButton(selected = selected, onClick = null)
        }
    }
}

enum class PatronPreset(val label: String, val dias: List<Int>) {
    LUN_A_VIE("Lun a Vie", listOf(1, 2, 3, 4, 5)),
    FINES_DE_SEMANA("Fin de semana", listOf(6, 7)),
    ALTERNADOS("Lun · Mié · Vie", listOf(1, 3, 5)),
    PERSONALIZADO("Personalizado", emptyList())
}

@Composable
fun PresetsPatronRow(
    diasActuales: List<Int>,
    onSelectPreset: (List<Int>) -> Unit,
    modifier: Modifier = Modifier
) {
    val sorted = remember(diasActuales) { diasActuales.distinct().sorted() }
    val activePreset = when (sorted) {
        PatronPreset.LUN_A_VIE.dias -> PatronPreset.LUN_A_VIE
        PatronPreset.FINES_DE_SEMANA.dias -> PatronPreset.FINES_DE_SEMANA
        PatronPreset.ALTERNADOS.dias -> PatronPreset.ALTERNADOS
        else -> PatronPreset.PERSONALIZADO
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PatronPreset.entries.forEach { preset ->
            val selected = activePreset == preset
            FilterChip(
                selected = selected,
                onClick = {
                    if (preset.dias.isNotEmpty()) {
                        onSelectPreset(preset.dias)
                    }
                },
                leadingIcon = if (selected) {
                    { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                } else if (preset != PatronPreset.PERSONALIZADO) {
                    { Icon(Icons.Default.Bolt, null, Modifier.size(16.dp)) }
                } else {
                    { Icon(Icons.Default.Tune, null, Modifier.size(16.dp)) }
                },
                label = { Text(preset.label, maxLines = 1) }
            )
        }
    }
}

@Composable
fun DiaSemanaSelector(
    diasSeleccionados: List<Int>,
    onToggleDia: (Int) -> Unit,
    onMaxDiasAlcanzado: () -> Unit = {},
    modifier: Modifier = Modifier,
    maxDias: Int = 6
) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HorarioUtils.DIAS_SEMANA_CORTOS.forEach { (diaNum, corto) ->
                val isSelected = diaNum in diasSeleccionados
                val nombreDia = HorarioUtils.DIAS_SEMANA_NOMBRES[diaNum] ?: corto
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .semantics {
                            contentDescription = "$nombreDia ${if (isSelected) "seleccionado" else "no seleccionado"}"
                        }
                        .clickable {
                            if (!isSelected && diasSeleccionados.distinct().size >= maxDias) {
                                onMaxDiasAlcanzado()
                            } else {
                                onToggleDia(diaNum)
                            }
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) colors.primary else (if (customColors.isDark) colors.surfaceVariant else Color.White),
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.5.dp,
                        color = if (isSelected) colors.primary else colors.outline.copy(alpha = 0.85f)
                    )
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = corto,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) colors.onPrimary else colors.onSurface
                        )
                        if (isSelected) {
                            Box(
                                Modifier
                                    .padding(top = 2.dp)
                                    .size(5.dp)
                                    .background(colors.onPrimary, CircleShape)
                            )
                        }
                    }
                }
            }
        }
        val cantidad = diasSeleccionados.distinct().size
        Text(
            text = when {
                cantidad == 0 -> "Selecciona al menos 1 día de trabajo (máximo 6 por semana; 1 día de descanso obligatorio)."
                cantidad >= 6 -> "6 de 6 días: ${HorarioUtils.formatDiasSemana(diasSeleccionados)}. Llegaste al máximo; el día restante queda como descanso."
                else -> "$cantidad de 6 días: ${HorarioUtils.formatDiasSemana(diasSeleccionados)}"
            },
            style = MaterialTheme.typography.labelSmall,
            color = if (cantidad == 0) colors.error else colors.primary
        )
    }
}

@Composable
fun CalendarioLeyenda(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    Surface(
        color = colors.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Las fechas achuradas con un guion están fuera del contrato.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text("Referencias del calendario", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LeyendaItem(color = CuidaleThemeExtras.successContainer, borderColor = customColors.success, label = "Turno", dotColor = null)
                LeyendaItem(color = colors.primaryContainer, borderColor = colors.primary, label = "Hoy", dotColor = null)
                LeyendaItem(color = customColors.warningContainer, borderColor = customColors.warning, label = "Feriado", dotColor = customColors.warning)
                LeyendaItem(color = colors.errorContainer, borderColor = colors.error, label = "Irrenunciable", dotColor = colors.error)
            }
        }
    }
}

@Composable
private fun LeyendaItem(color: Color, borderColor: Color, label: String, dotColor: Color?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .background(color, RoundedCornerShape(4.dp))
                .clip(RoundedCornerShape(4.dp))
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(4.dp),
                color = color,
                border = BorderStroke(1.dp, borderColor)
            ) {}
            if (dotColor != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(1.5.dp)
                        .size(4.dp)
                        .background(dotColor, CircleShape)
                )
            }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeriadoConfigCard(
    feriado: FeriadoInfo,
    config: FeriadoConfig?,
    puedeEditar: Boolean,
    onConfigChange: (FeriadoConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    val formatoFecha = remember { DateTimeFormatter.ofPattern("EEE d 'de' MMM yyyy", Locale.forLanguageTag("es-CL")) }
    val currentConfig = config ?: FeriadoConfig(
        fecha = feriado.fecha.toString(),
        nombre = feriado.nombre,
        esIrrenunciable = feriado.irrenunciable,
        estadoAtencion = if (feriado.irrenunciable) EstadoAtencionFeriado.NO_TRABAJA.name else EstadoAtencionFeriado.TRABAJA_HORARIO_NORMAL.name
    )

    var showSpecialStartPicker by remember { mutableStateOf(false) }
    var showSpecialEndPicker by remember { mutableStateOf(false) }

    val specialStart = currentConfig.horaEntradaEspecial ?: "09:00"
    val specialEnd = currentConfig.horaSalidaEspecial ?: "14:00"

    if (showSpecialStartPicker) {
        val h = specialStart.split(":").getOrNull(0)?.toIntOrNull() ?: 9
        val m = specialStart.split(":").getOrNull(1)?.toIntOrNull() ?: 0
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            android.app.TimePickerDialog(
                context,
                { _, hourOfDay, minute ->
                    val nueva = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                    onConfigChange(currentConfig.copy(horaEntradaEspecial = nueva, horaSalidaEspecial = specialEnd))
                    showSpecialStartPicker = false
                },
                h, m, true
            ).apply {
                setOnCancelListener { showSpecialStartPicker = false }
                setOnDismissListener { showSpecialStartPicker = false }
            }.show()
        }
    }

    if (showSpecialEndPicker) {
        val h = specialEnd.split(":").getOrNull(0)?.toIntOrNull() ?: 14
        val m = specialEnd.split(":").getOrNull(1)?.toIntOrNull() ?: 0
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            android.app.TimePickerDialog(
                context,
                { _, hourOfDay, minute ->
                    val nueva = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                    onConfigChange(currentConfig.copy(horaEntradaEspecial = specialStart, horaSalidaEspecial = nueva))
                    showSpecialEndPicker = false
                },
                h, m, true
            ).apply {
                setOnCancelListener { showSpecialEndPicker = false }
                setOnDismissListener { showSpecialEndPicker = false }
            }.show()
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (feriado.irrenunciable) colors.errorContainer.copy(alpha = 0.45f) else customColors.warningContainer.copy(alpha = 0.65f),
        border = BorderStroke(
            1.dp,
            if (feriado.irrenunciable) colors.error.copy(alpha = 0.5f) else customColors.warning.copy(alpha = 0.6f)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (feriado.irrenunciable) Icons.Default.Gavel else Icons.Default.EventAvailable,
                    contentDescription = null,
                    tint = if (feriado.irrenunciable) colors.error else customColors.warning,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = feriado.nombre,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        text = feriado.fecha.format(formatoFecha).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                CuidaleStatusBadge(
                    text = if (feriado.irrenunciable) "Irrenunciable" else "Feriado legal",
                    indicator = if (feriado.irrenunciable) colors.error else customColors.warning,
                    container = if (feriado.irrenunciable) colors.errorContainer else colors.surface
                )
            }

            if (feriado.irrenunciable) {
                Text(
                    text = "Descanso obligatorio por ley en Chile (Art. 2 Ley 19.973). El turno se bloquea automáticamente salvo necesidad crítica acordada.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface
                )
                if (puedeEditar) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Atención indispensable (mutuo acuerdo)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Requiere confirmación y recargo legal acordado con el cuidador.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = currentConfig.recargoAcordado && currentConfig.estadoAtencion != EstadoAtencionFeriado.NO_TRABAJA.name,
                            onCheckedChange = { checked ->
                                onConfigChange(
                                    currentConfig.copy(
                                        estadoAtencion = if (checked) EstadoAtencionFeriado.HORARIO_ESPECIAL.name else EstadoAtencionFeriado.NO_TRABAJA.name,
                                        recargoAcordado = checked,
                                        horaEntradaEspecial = if (checked) specialStart else null,
                                        horaSalidaEspecial = if (checked) specialEnd else null
                                    )
                                )
                            }
                        )
                    }
                }
            } else {
                if (puedeEditar) {
                    Text(
                        text = "¿Cómo funcionará el servicio este feriado?",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val estado = EstadoAtencionFeriado.fromString(currentConfig.estadoAtencion)
                        FilterChip(
                            selected = estado == EstadoAtencionFeriado.NO_TRABAJA,
                            onClick = {
                                onConfigChange(currentConfig.copy(estadoAtencion = EstadoAtencionFeriado.NO_TRABAJA.name))
                            },
                            label = { Text("No se trabaja") }
                        )
                        FilterChip(
                            selected = estado == EstadoAtencionFeriado.TRABAJA_HORARIO_NORMAL,
                            onClick = {
                                onConfigChange(currentConfig.copy(estadoAtencion = EstadoAtencionFeriado.TRABAJA_HORARIO_NORMAL.name))
                            },
                            label = { Text("Horario normal") }
                        )
                        FilterChip(
                            selected = estado == EstadoAtencionFeriado.HORARIO_ESPECIAL,
                            onClick = {
                                onConfigChange(
                                    currentConfig.copy(
                                        estadoAtencion = EstadoAtencionFeriado.HORARIO_ESPECIAL.name,
                                        horaEntradaEspecial = specialStart,
                                        horaSalidaEspecial = specialEnd
                                    )
                                )
                            },
                            label = { Text("Horario especial") }
                        )
                    }
                } else {
                    val estadoTxt = when (EstadoAtencionFeriado.fromString(currentConfig.estadoAtencion)) {
                        EstadoAtencionFeriado.NO_TRABAJA -> "Sin servicio (Descanso)"
                        EstadoAtencionFeriado.TRABAJA_HORARIO_NORMAL -> "Se trabaja horario normal"
                        EstadoAtencionFeriado.HORARIO_ESPECIAL -> "Horario especial: $specialStart a $specialEnd"
                    }
                    Text(
                        text = "Decisión del representante: $estadoTxt",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            AnimatedVisibility(
                visible = EstadoAtencionFeriado.fromString(currentConfig.estadoAtencion) == EstadoAtencionFeriado.HORARIO_ESPECIAL &&
                    (!feriado.irrenunciable || currentConfig.recargoAcordado)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedCard(
                        onClick = { if (puedeEditar) showSpecialStartPicker = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text("Entrada especial", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            Text(specialStart, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedCard(
                        onClick = { if (puedeEditar) showSpecialEndPicker = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text("Salida especial", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            Text(specialEnd, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FrecuenciaPagoSelector(
    tipoDuracion: TipoDuracion,
    seleccionada: FrecuenciaPago,
    onSelect: (FrecuenciaPago) -> Unit,
    modifier: Modifier = Modifier,
    inicio: java.time.LocalDate? = null,
    fin: java.time.LocalDate? = null
) {
    val todas = remember(tipoDuracion) {
        if (tipoDuracion == TipoDuracion.TEMPORAL_CORTO) {
            listOf(
                FrecuenciaPago.POR_TURNO,
                FrecuenciaPago.PAGO_TOTAL,
                FrecuenciaPago.SEMANAL,
                FrecuenciaPago.QUINCENAL,
                FrecuenciaPago.MENSUAL
            )
        } else {
            listOf(
                FrecuenciaPago.POR_TURNO,
                FrecuenciaPago.SEMANAL,
                FrecuenciaPago.QUINCENAL,
                FrecuenciaPago.MENSUAL
            )
        }
    }
    // Solo se ofrecen las frecuencias que caben en la duración del servicio.
    val opciones = remember(todas, inicio, fin) { todas.filter { HorarioUtils.frecuenciaPermitida(it, inicio, fin) } }
    val ocultas = todas - opciones.toSet()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ocultas.isNotEmpty() && inicio != null && fin != null) {
            val dias = java.time.temporal.ChronoUnit.DAYS.between(inicio, fin) + 1
            Text(
                text = "El servicio dura $dias día(s), por eso no aparecen: " +
                    ocultas.joinToString(", ") { HorarioUtils.labelFrecuenciaPago(it.name) } + ".",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        opciones.forEach { freq ->
            val selected = freq == seleccionada
            val colors = MaterialTheme.colorScheme
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.RadioButton) { onSelect(freq) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) colors.primaryContainer.copy(alpha = 0.5f) else colors.surface,
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) colors.primary else colors.outline.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RadioButton(selected = selected, onClick = null)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = HorarioUtils.labelFrecuenciaPago(freq.name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                        Text(
                            text = HorarioUtils.descripcionFrecuenciaPago(freq.name),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ResumenFinancieroRow(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun ResumenHorarioMetricTile(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = CuidaleThemeExtras.requestSurface,
        border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
                Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun HorasBarChart(
    items: List<Triple<String, Double, Double>>, // label, planificadas, trabajadas
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    val maxHoras = (items.maxOfOrNull { maxOf(it.second, it.third) } ?: 1.0).coerceAtLeast(1.0)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(10.dp).background(colors.primary.copy(alpha = 0.35f), CircleShape))
                Text("Planificadas", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(10.dp).background(customColors.success, CircleShape))
                Text("Trabajadas", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }

        items.forEach { (label, plan, real) ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                    Text(
                        "${MontoUtils.formatHoras(real)}h / ${MontoUtils.formatHoras(plan)}h",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(colors.surfaceVariant)
                ) {
                    val planFraction = (plan / maxHoras).toFloat().coerceIn(0f, 1f)
                    val realFraction = (real / maxHoras).toFloat().coerceIn(0f, 1f)
                    if (planFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(planFraction)
                                .fillMaxHeight()
                                .background(colors.primary.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
                        )
                    }
                    if (realFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(realFraction)
                                .fillMaxHeight()
                                .background(customColors.success, RoundedCornerShape(5.dp))
                        )
                    }
                }
            }
        }
    }
}
