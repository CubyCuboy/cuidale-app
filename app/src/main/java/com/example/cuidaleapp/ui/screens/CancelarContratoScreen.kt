package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.models.TipoDuracion
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.FirebaseFunctionsApi
import com.example.cuidaleapp.utils.HorarioUtils
import com.example.cuidaleapp.utils.MontoUtils
import com.example.cuidaleapp.viewmodel.ChatViewModel
import com.example.cuidaleapp.viewmodel.SolicitudViewModel
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CancelarContratoScreen(
    solicitud: SolicitudCuidado,
    viewModel: SolicitudViewModel,
    chatViewModel: ChatViewModel? = null,
    onNavigateBack: () -> Unit,
    onRedirectToRequests: () -> Unit,
    onCrearSolicitudConPlantilla: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }
    val customColors = CuidaleThemeExtras.customColors
    val colors = MaterialTheme.colorScheme

    val currentUid = FirebaseAuth.getInstance().currentUser?.uid ?: ""
    val isRepresentative = currentUid == solicitud.representanteUid
    val otherName = if (isRepresentative) solicitud.cuidadorNombre else solicitud.representanteNombre
    val otherFoto = if (isRepresentative) solicitud.cuidadorFoto else solicitud.representanteFoto

    // Verificar si aplica la extensión de contrato:
    // Aplica si el contrato es de duración definida (corto o plazo fijo) y la fecha fin ha concluido,
    // o si la solicitud ya está en estado finalizada/cancelada.
    val hoy = remember { HorarioUtils.hoyChile() }
    val fechaFinLocalDate = remember(solicitud.fechaFin) {
        solicitud.fechaFin?.toDate()?.toInstant()?.atZone(HorarioUtils.ZONA_CHILE)?.toLocalDate()
    }
    val tipoResuelto = solicitud.resolvedTipoDuracion()
    val esPlazoFijo = tipoResuelto == TipoDuracion.PLAZO_FIJO
    val esDefinido = tipoResuelto != TipoDuracion.INDEFINIDO
    // La extensión se propone mientras el contrato sigue activo; la otra parte debe aceptarla.
    val mostrarOpcionExtension = esDefinido && solicitud.estado == "cerrada"
    val baseExtensionMillis = remember(fechaFinLocalDate) {
        val base = if (fechaFinLocalDate != null && fechaFinLocalDate.isAfter(hoy)) fechaFinLocalDate else hoy
        base.atTime(12, 0).atZone(HorarioUtils.ZONA_CHILE).toInstant().toEpochMilli()
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Término / Cancelación, 1: Extensión

    var motivoSeleccionado by remember { mutableStateOf("Término de fecha de acuerdo") }
    var motivoDetalle by remember { mutableStateOf("") }

    // Ejecución del término: "PROGRAMADO" (por defecto) o "INMEDIATO"
    var tipoProgramacion by remember { mutableStateOf("PROGRAMADO") }
    val hoyStr = remember { hoy.format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) }
    var fechaTerminoPersonalizada by remember { mutableStateOf(hoyStr) }

    val horaFinDefault = remember(solicitud.horarioStr) {
        HorarioUtils.extraerHorasDeHorarioStr(solicitud.horarioStr).second
    }
    var horaTerminoStr by remember { mutableStateOf(horaFinDefault) }

    val motivosPredefinidos = listOf(
        "Término de fecha de acuerdo",
        "Término anticipado de contrato",
        "Cambio de planes de atención",
        "Incompatibilidad de horarios",
        "Otro motivo"
    )

    var terminoEjecutado by remember { mutableStateOf(solicitud.estado in listOf("finalizada", "cancelada")) }
    var extensionExitosa by remember { mutableStateOf(false) }

    var calificacionRating by remember { mutableFloatStateOf(5f) }
    var resenaTexto by remember { mutableStateOf("") }
    var resenaEnviada by remember { mutableStateOf(false) }

    var isProcessingAction by remember { mutableStateOf(false) }

    var resumenTermino by remember { mutableStateOf<FirebaseFunctionsApi.ResumenTermino?>(null) }
    var isLoadingResumen by remember { mutableStateOf(true) }

    // Opciones de extensión
    var tipoExtension by remember { mutableStateOf(if (esPlazoFijo) "1_MES" else "DIAS_PUNTUALES") } // "1_SEMANA", "1_MES", "3_MESES", "CUSTOM", "DIAS_PUNTUALES", "INDEFINIDO"
    var fechaExtensionMillis by remember { mutableStateOf<Long?>(baseExtensionMillis + (30L * 24L * 3600L * 1000L)) }
    var recarga by remember { mutableIntStateOf(0) }
    var showConfirmInmediato by remember { mutableStateOf(false) }
    var nuevosDiasTexto by remember { mutableStateOf("") }

    var showExtensionDatePicker by remember { mutableStateOf(false) }

    val extensionDatePickerState = rememberDatePickerState(
        initialSelectedDateMillis = fechaExtensionMillis ?: System.currentTimeMillis()
    )

    if (showExtensionDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showExtensionDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val selectedMillis = extensionDatePickerState.selectedDateMillis
                    HorarioUtils.fechaDePicker(selectedMillis)?.let { fecha ->
                        // Mediodía de Chile del día elegido: evita que la fecha se corra un día por zona horaria.
                        fechaExtensionMillis = fecha.atTime(12, 0).atZone(HorarioUtils.ZONA_CHILE).toInstant().toEpochMilli()
                    }
                    showExtensionDatePicker = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = { showExtensionDatePicker = false }) { Text("Cancelar") }
            }
        ) {
            DatePicker(state = extensionDatePickerState)
        }
    }

    LaunchedEffect(solicitud.id, recarga) {
        isLoadingResumen = true
        try {
            val r = FirebaseFunctionsApi.gestionarTermino(solicitud.id)
            resumenTermino = r
            if (r != null && !r.contratoActivo) terminoEjecutado = true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        } finally {
            isLoadingResumen = false
        }
    }

    val motivoFinal = remember(motivoSeleccionado, motivoDetalle, tipoProgramacion, horaTerminoStr) {
        val base = if (motivoDetalle.isNotBlank()) "$motivoSeleccionado: ${motivoDetalle.trim()}" else motivoSeleccionado
        (if (tipoProgramacion == "PROGRAMADO") "$base (hora referencial $horaTerminoStr)" else base).take(300)
    }

    if (showConfirmInmediato) {
        AlertDialog(
            onDismissRequest = { showConfirmInmediato = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = colors.error) },
            title = { Text("¿Terminar el contrato hoy?") },
            text = {
                Text(
                    "El contrato termina de inmediato sin esperar la aceptación de $otherName y queda registrado como " +
                        "término unilateral con tu motivo. Los turnos ya realizados y los cobros pendientes se conservan. " +
                        "Si hay un turno en curso, primero debe cerrarse."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmInmediato = false
                    isProcessingAction = true
                    viewModel.terminarContrato(
                        solicitud = solicitud,
                        inmediato = true,
                        fecha = hoyStr,
                        motivo = motivoFinal,
                        onSuccess = {
                            isProcessingAction = false
                            terminoEjecutado = true
                            recarga++
                        },
                        onError = { errorMsg ->
                            isProcessingAction = false
                            scope.launch { snackbarHostState.showSnackbar(errorMsg) }
                        }
                    )
                }) { Text("Terminar hoy", color = colors.error, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showConfirmInmediato = false }) { Text("Volver") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (terminoEjecutado) "Contrato Finalizado" else "Gestión y Término de Contrato",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    titleContentColor = colors.onSurface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Target User & Patient Header Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant.copy(alpha = 0.5f)),
                border = BorderStroke(1.dp, colors.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (otherFoto.isNotBlank()) {
                        AsyncImage(
                            model = otherFoto,
                            contentDescription = otherName,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(colors.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = colors.onPrimaryContainer)
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = otherName.ifBlank { "Contacto de servicio" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Paciente: ${solicitud.nombrePaciente}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = "Tarifa: ${MontoUtils.formatClp(solicitud.tarifaHora)}/hr",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (terminoEjecutado) colors.errorContainer else colors.tertiaryContainer
                    ) {
                        Text(
                            text = if (terminoEjecutado) "FINALIZADO" else "ACTIVO",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (terminoEjecutado) colors.onErrorContainer else colors.onTertiaryContainer,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            val resumenActual = resumenTermino
            if (!terminoEjecutado && resumenActual != null) {
                PropuestasPendientesContrato(
                    resumen = resumenActual,
                    currentUid = currentUid,
                    otherName = otherName,
                    ocupado = isProcessingAction,
                    onResponderTermino = { acepta, motivo ->
                        isProcessingAction = true
                        viewModel.responderTermino(
                            solicitudId = solicitud.id,
                            propuestaId = resumenActual.propuestaId,
                            acepta = acepta,
                            motivo = motivo,
                            onSuccess = { isProcessingAction = false; recarga++ },
                            onError = { err -> isProcessingAction = false; scope.launch { snackbarHostState.showSnackbar(err) } }
                        )
                    },
                    onResponderExtension = { acepta ->
                        val ext = resumenActual.extension ?: return@PropuestasPendientesContrato
                        isProcessingAction = true
                        viewModel.responderExtension(
                            solicitudId = solicitud.id,
                            propuestaId = ext.id,
                            acepta = acepta,
                            onSuccess = {
                                isProcessingAction = false
                                recarga++
                                scope.launch {
                                    snackbarHostState.showSnackbar(if (acepta) "Extensión aceptada. El contrato se actualizó." else "Extensión rechazada.")
                                }
                            },
                            onError = { err -> isProcessingAction = false; scope.launch { snackbarHostState.showSnackbar(err) } }
                        )
                    }
                )
            }

            val terminoEnTramite = resumenActual?.estado == "acordado" ||
                (resumenActual?.estado == "propuesto")
            if (!terminoEjecutado && !extensionExitosa && !terminoEnTramite) {
                // Selector de pestañas si cumple las condiciones de extensión
                if (mostrarOpcionExtension) {
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = colors.surface,
                        contentColor = colors.primary
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Término / Cancelación", fontWeight = FontWeight.Bold) },
                            icon = { Icon(Icons.Default.Cancel, contentDescription = null) }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Extensión de Contrato", fontWeight = FontWeight.Bold) },
                            icon = { Icon(Icons.Default.Update, contentDescription = null) }
                        )
                    }
                }

                if (selectedTab == 0 || !mostrarOpcionExtension) {
                    // TAB 0: TÉRMINO / CANCELACIÓN
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = colors.surface),
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Event, contentDescription = null, tint = colors.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Motivo de término",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Text(
                                text = "Selecciona la razón principal para finalizar o cancelar el contrato:",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                motivosPredefinidos.forEach { motivo ->
                                    FilterChip(
                                        selected = motivoSeleccionado == motivo,
                                        onClick = {
                                            motivoSeleccionado = motivo
                                            // Al seleccionar un motivo se mantiene por defecto PROGRAMADO
                                            tipoProgramacion = "PROGRAMADO"
                                        },
                                        label = { Text(motivo, style = MaterialTheme.typography.bodySmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = colors.errorContainer,
                                            selectedLabelColor = colors.onErrorContainer
                                        )
                                    )
                                }
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                            // Pregunta sobre la aplicación del término: Programado vs Inmediato
                            Text(
                                text = "¿Cuándo se aplicará el término del servicio?",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val isProgramado = tipoProgramacion == "PROGRAMADO"
                                OutlinedCard(
                                    onClick = { tipoProgramacion = "PROGRAMADO" },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.outlinedCardColors(
                                        containerColor = if (isProgramado) colors.primaryContainer.copy(alpha = 0.4f) else colors.surface
                                    ),
                                    border = BorderStroke(
                                        width = if (isProgramado) 2.dp else 1.dp,
                                        color = if (isProgramado) colors.primary else colors.outlineVariant
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isProgramado,
                                            onClick = { tipoProgramacion = "PROGRAMADO" }
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Column {
                                            Text(
                                                text = "Programado",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isProgramado) colors.primary else colors.onSurface
                                            )
                                            Text(
                                                text = "Fecha acordada",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                val isInmediato = tipoProgramacion == "INMEDIATO"
                                OutlinedCard(
                                    onClick = {
                                        tipoProgramacion = "INMEDIATO"
                                        fechaTerminoPersonalizada = hoyStr
                                        horaTerminoStr = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.outlinedCardColors(
                                        containerColor = if (isInmediato) colors.errorContainer.copy(alpha = 0.4f) else colors.surface
                                    ),
                                    border = BorderStroke(
                                        width = if (isInmediato) 2.dp else 1.dp,
                                        color = if (isInmediato) colors.error else colors.outlineVariant
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isInmediato,
                                            onClick = {
                                                tipoProgramacion = "INMEDIATO"
                                                fechaTerminoPersonalizada = hoyStr
                                                horaTerminoStr = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Column {
                                            Text(
                                                text = "Inmediato",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isInmediato) colors.error else colors.onSurface
                                            )
                                            Text(
                                                text = "En este momento",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            if (tipoProgramacion == "PROGRAMADO") {
                                val fechaTerminoParsed = remember(fechaTerminoPersonalizada) {
                                    runCatching { LocalDate.parse(fechaTerminoPersonalizada) }.getOrNull() ?: hoy
                                }

                                val context = androidx.compose.ui.platform.LocalContext.current
                                val (horaActual, minutoActual) = remember(horaTerminoStr) {
                                    val partes = horaTerminoStr.split(":")
                                    val h = partes.getOrNull(0)?.toIntOrNull() ?: 18
                                    val m = partes.getOrNull(1)?.toIntOrNull() ?: 0
                                    h to m
                                }

                                fun abrirTimePicker() {
                                    android.app.TimePickerDialog(
                                        context,
                                        { _, hourOfDay, minute ->
                                            horaTerminoStr = String.format(Locale.getDefault(), "%02d:%02d", hourOfDay, minute)
                                        },
                                        horaActual,
                                        minutoActual,
                                        true
                                    ).show()
                                }

                                // Calendario interactivo con diseño exacto a CalendarioPlan
                                CalendarioTerminoContrato(
                                    solicitud = solicitud,
                                    hoy = hoy,
                                    fechaTerminoSeleccionada = fechaTerminoParsed,
                                    onFechaSeleccionada = { nuevaFecha ->
                                        fechaTerminoPersonalizada = nuevaFecha.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
                                    }
                                )

                                OutlinedCard(
                                    onClick = { abrirTimePicker() },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colors.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.AccessTime, contentDescription = null, tint = colors.primary)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Hora referencial de término (queda en el motivo):",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant
                                            )
                                            Text(
                                                text = horaTerminoStr,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.primary
                                            )
                                        }
                                        TextButton(onClick = { abrirTimePicker() }) {
                                            Text("Seleccionar hora")
                                        }
                                    }
                                }

                                // Estado explicativo del calendario tras la fecha elegida
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant.copy(alpha = 0.4f)),
                                    border = BorderStroke(1.dp, colors.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Estado del calendario de trabajo tras la fecha elegida:",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Días hasta $fechaTerminoPersonalizada $horaTerminoStr: Programados y cobrables",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Block, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Días posteriores a $fechaTerminoPersonalizada: Apagados (desactivados)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.error
                                            )
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = motivoDetalle,
                                onValueChange = { motivoDetalle = it },
                                label = { Text("Detalle u observaciones adicionales (opcional)") },
                                placeholder = { Text("Añade justificación o detalles si aplica...") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }

                    // Settlement Summary Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = colors.surface),
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = colors.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Resumen de cobros y liquidación",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (isLoadingResumen) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            } else {
                                val r = resumenTermino
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Monto pagado a la fecha:", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        MontoUtils.formatClp(r?.pagado ?: 0L),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Monto pendiente regularizable:", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        MontoUtils.formatClp(r?.pendiente ?: 0L),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if ((r?.pendiente ?: 0L) > 0) colors.error else colors.onSurface
                                    )
                                }
                            }
                        }
                    }

                    // Notice card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer.copy(alpha = 0.3f)),
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.2f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Programado: $otherName debe aceptar la fecha; si no está de acuerdo, el término queda en revisión.", style = MaterialTheme.typography.bodySmall)
                            Text("Los turnos realizados, los cobros pendientes y el historial se conservan.", style = MaterialTheme.typography.bodySmall)
                            Text("Al cerrar, se eliminan las fotos, videos y documentos del chat por privacidad; el texto queda como registro.", style = MaterialTheme.typography.bodySmall)
                            if (isRepresentative) Text("Se guarda la plantilla de horario para contrataciones futuras.", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Button(
                        onClick = {
                            if (tipoProgramacion == "INMEDIATO") {
                                showConfirmInmediato = true
                            } else {
                                isProcessingAction = true
                                viewModel.terminarContrato(
                                    solicitud = solicitud,
                                    inmediato = false,
                                    fecha = fechaTerminoPersonalizada,
                                    motivo = motivoFinal,
                                    onSuccess = {
                                        isProcessingAction = false
                                        recarga++
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Propuesta enviada. $otherName debe aceptar la fecha de término.")
                                        }
                                    },
                                    onError = { errorMsg ->
                                        isProcessingAction = false
                                        scope.launch { snackbarHostState.showSnackbar(errorMsg) }
                                    }
                                )
                            }
                        },
                        enabled = !isProcessingAction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError
                        )
                    ) {
                        if (isProcessingAction) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.onError)
                        } else {
                            Icon(Icons.Default.Cancel, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (tipoProgramacion == "INMEDIATO") "Terminar contrato hoy" else "Proponer fecha de término", fontWeight = FontWeight.Bold)
                        }
                    }

                } else {
                    // TAB 1: EXTENSIÓN DE CONTRATO (SÓLO VISIBLE SI CUMPLE CONDICIÓN)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = colors.surface),
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Update, contentDescription = null, tint = colors.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Extender período de contrato",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Text(
                                text = "Configura el nuevo período o rango adicional para continuar el servicio con $otherName:",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (esPlazoFijo) FilterChip(
                                    selected = tipoExtension == "1_SEMANA",
                                    onClick = {
                                        tipoExtension = "1_SEMANA"
                                        fechaExtensionMillis = baseExtensionMillis + (7L * 24L * 3600L * 1000L)
                                    },
                                    label = { Text("+ 1 Semana") }
                                )
                                if (esPlazoFijo) FilterChip(
                                    selected = tipoExtension == "1_MES",
                                    onClick = {
                                        tipoExtension = "1_MES"
                                        fechaExtensionMillis = baseExtensionMillis + (30L * 24L * 3600L * 1000L)
                                    },
                                    label = { Text("+ 1 Mes") }
                                )
                                if (esPlazoFijo) FilterChip(
                                    selected = tipoExtension == "3_MESES",
                                    onClick = {
                                        tipoExtension = "3_MESES"
                                        fechaExtensionMillis = baseExtensionMillis + (90L * 24L * 3600L * 1000L)
                                    },
                                    label = { Text("+ 3 Meses") }
                                )
                                if (esPlazoFijo) FilterChip(
                                    selected = tipoExtension == "CUSTOM",
                                    onClick = {
                                        tipoExtension = "CUSTOM"
                                        showExtensionDatePicker = true
                                    },
                                    label = { Text("Fecha Personalizada") },
                                    leadingIcon = { Icon(Icons.Default.CalendarToday, contentDescription = null) }
                                )
                                if (!esPlazoFijo) FilterChip(
                                    selected = tipoExtension == "DIAS_PUNTUALES",
                                    onClick = {
                                        tipoExtension = "DIAS_PUNTUALES"
                                    },
                                    label = { Text("Añadir Días Puntuales") },
                                    leadingIcon = { Icon(Icons.Default.EditCalendar, contentDescription = null) }
                                )
                                if (esPlazoFijo) FilterChip(
                                    selected = tipoExtension == "INDEFINIDO",
                                    onClick = {
                                        tipoExtension = "INDEFINIDO"
                                        fechaExtensionMillis = null
                                    },
                                    label = { Text("Hacer Indefinido") }
                                )
                            }

                            if (tipoExtension == "CUSTOM") {
                                val fechaFormat = remember(fechaExtensionMillis) {
                                    if (fechaExtensionMillis != null) {
                                        SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(fechaExtensionMillis!!))
                                    } else "Seleccionar fecha"
                                }
                                OutlinedCard(
                                    onClick = { showExtensionDatePicker = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colors.primary)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.CalendarToday, contentDescription = null, tint = colors.primary)
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Fecha límite personalizada:", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                            Text(fechaFormat, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.primary)
                                        }
                                        TextButton(onClick = { showExtensionDatePicker = true }) {
                                            Text("Elegir Fecha")
                                        }
                                    }
                                }
                            } else if (tipoExtension == "DIAS_PUNTUALES") {
                                OutlinedTextField(
                                    value = nuevosDiasTexto,
                                    onValueChange = { nuevosDiasTexto = it },
                                    label = { Text("Fechas adicionales a agregar (YYYY-MM-DD)") },
                                    placeholder = { Text("Ej: 2025-05-15, 2025-05-16") },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    trailingIcon = { Icon(Icons.Default.EditCalendar, contentDescription = null) }
                                )
                            }

                            if (tipoExtension != "INDEFINIDO" && tipoExtension != "DIAS_PUNTUALES" && fechaExtensionMillis != null) {
                                val fechaFormat = remember(fechaExtensionMillis) {
                                    SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(fechaExtensionMillis!!))
                                }
                                Text(
                                    text = "Nueva fecha límite proyectada: $fechaFormat",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primary
                                )
                            } else if (tipoExtension == "INDEFINIDO") {
                                Text(
                                    text = "El contrato continuará de forma indefinida con ciclos periódicos.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primary
                                )
                            }

                            Button(
                                onClick = {
                                    isProcessingAction = true
                                    val listaDiasNuevos = nuevosDiasTexto.split(",")
                                        .map { it.trim() }
                                        .filter { it.isNotBlank() }

                                    val tipoBackend = when (tipoExtension) {
                                        "INDEFINIDO" -> "indefinido"
                                        "DIAS_PUNTUALES" -> "dias"
                                        else -> "fecha"
                                    }
                                    val fechaPropuesta = fechaExtensionMillis?.let {
                                        java.time.Instant.ofEpochMilli(it).atZone(HorarioUtils.ZONA_CHILE).toLocalDate().toString()
                                    }
                                    viewModel.proponerExtension(
                                        solicitudId = solicitud.id,
                                        tipo = tipoBackend,
                                        fecha = if (tipoBackend == "fecha") fechaPropuesta else null,
                                        dias = if (tipoBackend == "dias") listaDiasNuevos else emptyList(),
                                        motivo = "",
                                        onSuccess = {
                                            isProcessingAction = false
                                            extensionExitosa = true
                                            recarga++
                                        },
                                        onError = { err ->
                                            isProcessingAction = false
                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                        }
                                    )
                                },
                                enabled = !isProcessingAction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (isProcessingAction) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.onPrimary)
                                } else {
                                    Icon(Icons.Default.Check, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Enviar propuesta de extensión", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

            } else if (extensionExitosa) {
                // EXTENSION SUCCESS VIEW
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.primaryContainer.copy(alpha = 0.4f)),
                    border = BorderStroke(1.dp, colors.primary)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Propuesta de extensión enviada",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary
                        )
                        Text(
                            text = "El contrato se actualizará cuando $otherName acepte la extensión. Te avisaremos con una notificación.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Button(
                            onClick = onNavigateBack,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Volver al Contrato Activo")
                        }
                    }
                }

            } else {
                // RESULT SECTION AFTER CANCELLATION
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.errorContainer.copy(alpha = 0.3f)),
                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = colors.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "El contrato ha sido finalizado / cancelado",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.error
                        )
                        Text(
                            text = if (isRepresentative) "El contrato quedó cerrado y su configuración se guardó en tus plantillas." else "El contrato quedó cerrado. Los cobros pendientes se mantienen en tu billetera.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                // Chat & Contact Status Summary Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Estado de contactos y chat",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Contacto mantenido en lista activa de ambas partes.", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CleaningServices, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Fotos, videos y documentos del chat eliminados por privacidad (si no hay otro contrato activo entre ustedes). El texto se conserva como registro.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                // Interactive Rating & Review Section
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Star, contentDescription = null, tint = customColors.warning)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Deja una reseña a $otherName",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (resenaEnviada) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = colors.primary)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isRepresentative) "Reseña publicada. Tu solicitud volvió a quedar publicada sin cuidador."
                                        else "Reseña publicada. El trabajo quedó en tu historial.",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primary
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Evalúa el desempeño o trato durante este contrato:",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )

                            // 5-Star Rating Selector
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                (1..5).forEach { starIndex ->
                                    val isSelected = starIndex <= calificacionRating
                                    IconButton(onClick = { calificacionRating = starIndex.toFloat() }) {
                                        Icon(
                                            imageVector = if (isSelected) Icons.Default.Star else Icons.Default.StarBorder,
                                            contentDescription = "Estrella $starIndex",
                                            tint = if (isSelected) customColors.warning else colors.outline,
                                            modifier = Modifier.size(36.dp)
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = resenaTexto,
                                onValueChange = { resenaTexto = it },
                                label = { Text("Escribe tu reseña o comentario") },
                                placeholder = { Text("Comenta aspectos positivos o a mejorar...") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp)
                            )

                            Button(
                                enabled = !isProcessingAction,
                                onClick = {
                                    isProcessingAction = true
                                    viewModel.calificarServicio(solicitud.id, calificacionRating.toDouble(), resenaTexto) { error ->
                                        isProcessingAction = false
                                        if (error == null) resenaEnviada = true
                                        else scope.launch { snackbarHostState.showSnackbar(error) }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Guardar Reseña")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Bottom Action Buttons: Go back / Reuse template
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isRepresentative) Button(
                        onClick = { onCrearSolicitudConPlantilla(solicitud.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Iniciar Nueva Contratación con esta Plantilla", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onRedirectToRequests,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Volver a Mis Solicitudes")
                    }
                }
            }
        }
    }
}

/**
 * Componente de calendario interactivo para seleccionar la fecha de término del contrato.
 * Muestra los días de trabajo del contrato, días libres y feriados.
 * Desactiva la selección de días pasados y marca de forma visual ("apagados") los días posteriores
 * a la fecha de término elegida.
 */
@Composable
private fun CalendarioTerminoContrato(
    solicitud: SolicitudCuidado,
    hoy: LocalDate,
    fechaTerminoSeleccionada: LocalDate,
    onFechaSeleccionada: (LocalDate) -> Unit
) {
    var referenciaMes by remember { mutableStateOf(YearMonth.from(fechaTerminoSeleccionada)) }
    val inicioMes = remember(referenciaMes) { referenciaMes.atDay(1) }
    val finMes = remember(referenciaMes) { referenciaMes.atEndOfMonth() }

    val turnosProyectados = remember(solicitud, referenciaMes) {
        HorarioUtils.proyectarTurnos(solicitud, inicioMes, finMes).associateBy { it.fecha }
    }

    val formatoMes = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("es-CL")) }
    val diasCortos = remember { listOf("Lu", "Ma", "Mi", "Ju", "Vi", "Sá", "Do") }

    val vacios = inicioMes.dayOfWeek.value - 1
    val totalDias = referenciaMes.lengthOfMonth()
    val celdas = remember(referenciaMes) {
        val list = mutableListOf<LocalDate?>()
        repeat(vacios) { list.add(null) }
        for (d in 1..totalDias) list.add(referenciaMes.atDay(d))
        while (list.size % 7 != 0) list.add(null)
        list
    }

    val mesHoy = remember(hoy) { YearMonth.from(hoy) }
    val puedeRetroceder = referenciaMes.isAfter(mesHoy)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Calendario de Horario Actual",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Selecciona en el calendario el día de término. Los días futuros sin seleccionar quedarán apagados.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Controles de navegación de mes
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { if (puedeRetroceder) referenciaMes = referenciaMes.minusMonths(1) },
                    enabled = puedeRetroceder
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Mes anterior",
                        tint = if (puedeRetroceder) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    )
                }

                Text(
                    text = referenciaMes.format(formatoMes).replaceFirstChar { it.uppercase() },
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                IconButton(
                    onClick = { referenciaMes = referenciaMes.plusMonths(1) }
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Mes siguiente",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Encabezados de días de la semana
            Row(modifier = Modifier.fillMaxWidth()) {
                diasCortos.forEach { diaStr ->
                    Text(
                        text = diaStr,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Grilla de días del mes
            celdas.chunked(7).forEach { semana ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    semana.forEach { dia ->
                        if (dia == null) {
                            Spacer(modifier = Modifier.weight(1f).height(46.dp))
                        } else {
                            val esPasado = dia.isBefore(hoy)
                            val esHoy = dia == hoy
                            val esFechaTermino = dia == fechaTerminoSeleccionada
                            val esPosteriorATermino = dia.isAfter(fechaTerminoSeleccionada)
                            val turno = turnosProyectados[dia]
                            val esDiaTrabajo = turno?.esLaborable == true
                            val esFeriado = turno?.feriadoInfo != null

                            val colors = MaterialTheme.colorScheme
                            val customColors = CuidaleThemeExtras.customColors

                            val (colorFondo, colorTexto, colorBorde) = when {
                                esFechaTermino -> Triple(
                                    colors.primary,
                                    colors.onPrimary,
                                    colors.primary
                                )
                                esPosteriorATermino && esDiaTrabajo -> Triple(
                                    if (customColors.isDark) colors.errorContainer.copy(alpha = 0.45f) else Color(0xFFFFCDD2),
                                    colors.error,
                                    colors.error
                                )
                                esPosteriorATermino -> Triple(
                                    colors.surfaceVariant.copy(alpha = 0.35f),
                                    colors.onSurfaceVariant.copy(alpha = 0.5f),
                                    colors.outlineVariant.copy(alpha = 0.5f)
                                )
                                esPasado -> Triple(
                                    colors.surfaceVariant.copy(alpha = 0.55f),
                                    colors.onSurfaceVariant,
                                    colors.outlineVariant.copy(alpha = 0.5f)
                                )
                                esFeriado -> Triple(
                                    if (customColors.isDark) customColors.warningContainer else Color(0xFFFFF3E0),
                                    colors.onSurface,
                                    customColors.warning
                                )
                                esDiaTrabajo -> Triple(
                                    if (customColors.isDark) Color(0xFF154D3F) else Color(0xFFCBEFDC),
                                    colors.onSurface,
                                    customColors.success
                                )
                                esHoy -> Triple(
                                    if (customColors.isDark) colors.primaryContainer else Color(0xFFE0F2FE),
                                    colors.primary,
                                    colors.primary
                                )
                                else -> Triple(
                                    if (customColors.isDark) colors.surfaceVariant.copy(alpha = 0.6f) else Color.White,
                                    colors.onSurface,
                                    colors.outline.copy(alpha = 0.85f)
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable(enabled = !esPasado) {
                                        onFechaSeleccionada(dia)
                                    },
                                shape = MaterialTheme.shapes.small,
                                color = colorFondo,
                                border = BorderStroke(
                                    width = if (esFechaTermino || esHoy || esFeriado) 1.5.dp else 1.dp,
                                    color = colorBorde
                                )
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Text(
                                        text = dia.dayOfMonth.toString(),
                                        color = colorTexto,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (esFechaTermino || esHoy) FontWeight.Bold else FontWeight.Normal
                                    )

                                    // Indicadores de estado en esquina superior derecha
                                    if (esFeriado && !esFechaTermino && !esPasado) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(3.dp)
                                                .size(6.dp)
                                                .background(customColors.warning, CircleShape)
                                        )
                                    } else if (esDiaTrabajo && !esFechaTermino && !esPosteriorATermino && !esPasado) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(3.dp)
                                                .size(6.dp)
                                                .background(customColors.success, CircleShape)
                                        )
                                    } else if (esPosteriorATermino && esDiaTrabajo) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(3.dp)
                                                .size(6.dp)
                                                .background(colors.error, CircleShape)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Leyenda de referencias
            LeyendaCalendarioTermino()
        }
    }
}

@Composable
private fun LeyendaCalendarioTermino() {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 4.dp)
    ) {
        Text(
            text = "Referencias del calendario:",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ItemLeyendaTermino(color = colors.primary, label = "Fecha de término")
            ItemLeyendaTermino(color = customColors.success, label = "Día de trabajo activo")
            ItemLeyendaTermino(color = customColors.warning, label = "Feriado legal")
            ItemLeyendaTermino(color = colors.error.copy(alpha = 0.6f), label = "Día posterior (apagado)")
        }
    }
}

@Composable
private fun ItemLeyendaTermino(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, CircleShape)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Muestra la propuesta de término o de extensión vigente y permite responderla a la otra parte. */
@Composable
private fun PropuestasPendientesContrato(
    resumen: FirebaseFunctionsApi.ResumenTermino,
    currentUid: String,
    otherName: String,
    ocupado: Boolean,
    onResponderTermino: (acepta: Boolean, motivo: String) -> Unit,
    onResponderExtension: (acepta: Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var motivoRevision by remember(resumen.propuestaId) { mutableStateOf("") }

    @Composable
    fun Tarjeta(titulo: String, contenido: @Composable ColumnScope.() -> Unit) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = colors.secondaryContainer.copy(alpha = 0.45f)),
            border = BorderStroke(1.dp, colors.secondary.copy(alpha = 0.4f))
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                contenido()
            }
        }
    }

    when (resumen.estado) {
        "propuesto" -> Tarjeta("Propuesta de término") {
            Text("Fecha propuesta: ${resumen.fecha}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (resumen.motivo.isNotBlank()) Text("Motivo: ${resumen.motivo}", style = MaterialTheme.typography.bodySmall)
            if (resumen.autorUid == currentUid) {
                Text("Esperando la respuesta de $otherName.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            } else {
                OutlinedTextField(
                    value = motivoRevision,
                    onValueChange = { motivoRevision = it.take(300) },
                    label = { Text("Motivo si pides revisión") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 3
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !ocupado, onClick = { onResponderTermino(true, "") }) { Text("Aceptar término") }
                    OutlinedButton(
                        enabled = !ocupado && motivoRevision.trim().length >= 5,
                        onClick = { onResponderTermino(false, motivoRevision) }
                    ) { Text("Pedir revisión") }
                }
            }
        }
        "en_revision" -> Tarjeta("Término en revisión") {
            Text("La propuesta para el ${resumen.fecha} no fue aceptada.", style = MaterialTheme.typography.bodySmall)
            if (resumen.motivoRespuesta.isNotBlank()) Text("Motivo: ${resumen.motivoRespuesta}", style = MaterialTheme.typography.bodySmall)
            Text("Pueden conversarlo y enviar una nueva fecha.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        "acordado" -> Tarjeta("Término acordado") {
            Text(
                "El contrato termina el ${resumen.fecha}. Se cerrará automáticamente ese día, después del último turno.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    val ext = resumen.extension
    if (ext != null && ext.estado == "propuesta") {
        val detalle = when (ext.tipo) {
            "fecha" -> "Nueva fecha de término: ${ext.fecha}"
            "indefinido" -> "Pasar el contrato a indefinido"
            else -> "Días adicionales: ${ext.dias.joinToString(", ")}"
        }
        Tarjeta("Propuesta de extensión") {
            Text(detalle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (ext.autorUid == currentUid) {
                Text("Esperando la respuesta de $otherName.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !ocupado, onClick = { onResponderExtension(true) }) { Text("Aceptar extensión") }
                    OutlinedButton(enabled = !ocupado, onClick = { onResponderExtension(false) }) { Text("Rechazar") }
                }
            }
        }
    }
}
