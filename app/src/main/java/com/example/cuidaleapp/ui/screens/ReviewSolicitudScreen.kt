package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import coil3.compose.AsyncImage
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.EstadoAtencionFeriado
import com.example.cuidaleapp.utils.DateUtils
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.models.TipoDuracion
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.ErrorCodes
import com.example.cuidaleapp.utils.ErrorMessages
import com.example.cuidaleapp.utils.EstadoTurnoProyectado
import com.example.cuidaleapp.utils.HorarioUtils
import com.example.cuidaleapp.utils.MontoUtils
import com.example.cuidaleapp.viewmodel.SolicitudViewModel
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private fun calcularHorasTotales(solicitud: SolicitudCuidado): Double {
    val patron = solicitud.patronSemanal
    val (entrada, salida) = if (patron != null) {
        patron.horaEntrada to patron.horaSalida
    } else {
        HorarioUtils.extraerHorasDeHorarioStr(solicitud.horarioStr)
    }
    return HorarioUtils.calcularHorasTurno(entrada, salida).takeIf { it > 0.0 } ?: 8.0
}

@Composable
fun CancelContractDialogWithLongPress(
    onDismiss: () -> Unit,
    onConfirmCancel: () -> Unit
) {
    var progress by remember { mutableStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("ADVERTENCIA DE CANCELACIÓN", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.error)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Estás a punto de cancelar este contrato y servicio activo. Esta acción es irreversible, finalizará el acuerdo actual, cancelará los turnos programados y notificará a la otra parte de inmediato.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Para confirmar la cancelación, mantén presionado el botón inferior durante exactamente 5 segundos sin soltar.",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                
                if (isHolding) {
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)),
                        color = MaterialTheme.colorScheme.error,
                        trackColor = MaterialTheme.colorScheme.error.copy(alpha = 0.2f)
                    )
                    Text(
                        text = "Cancelando... ${(progress * 5).toInt()}s / 5s",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        },
        confirmButton = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Button(
                    onClick = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    isHolding = true
                                    progress = 0f
                                    val startTime = System.currentTimeMillis()
                                    val durationMs = 5000L
                                    var completed = false
                                    try {
                                        while (currentCoroutineContext()[Job]?.isActive == true) {
                                            val elapsed = System.currentTimeMillis() - startTime
                                            progress = (elapsed.toFloat() / durationMs).coerceIn(0f, 1f)
                                            if (elapsed >= durationMs) {
                                                completed = true
                                                break
                                            }
                                            delay(50)
                                        }
                                    } catch (_: Exception) {}
                                    isHolding = false
                                    if (completed) {
                                        onConfirmCancel()
                                    } else {
                                        progress = 0f
                                    }
                                }
                            )
                        },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Lock, null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isHolding) "Mantén presionado (5s)..." else "MANTENER PRESIONADO 5s PARA CANCELAR",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Volver / No cancelar", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun ShiftHistoryDialog(
    solicitudId: String,
    onDismiss: () -> Unit
) {
    var viewMode by remember { mutableStateOf("dia") } // "dia" or "semana"
    var historyItems by remember { mutableStateOf<List<Map<String, Any>>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(solicitudId) {
        try {
            val db = FirebaseFirestore.getInstance()
            val snapshot = db.collection("historial_turnos")
                .whereEqualTo("solicitudId", solicitudId)
                .get().await()
            historyItems = snapshot.documents.map { it.data ?: emptyMap() }
        } catch (_: Exception) {
        } finally {
            isLoading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Historial de Turnos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = viewMode == "dia",
                        onClick = { viewMode = "dia" },
                        label = { Text("Por Día") }
                    )
                    FilterChip(
                        selected = viewMode == "semana",
                        onClick = { viewMode = "semana" },
                        label = { Text("Por Semana") }
                    )
                }
            }
        },
        text = {
            Box(modifier = Modifier.fillMaxWidth().height(400.dp)) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                } else if (historyItems.isEmpty()) {
                    Text("No hay turnos registrados aún en el historial.", modifier = Modifier.align(Alignment.Center), color = Color.Gray)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                        items(historyItems) { item ->
                            val fecha = item["fecha"]?.toString() ?: "Fecha N/A"
                            val entrada = item["entrada"]?.toString() ?: "09:00"
                            val salida = item["salida"]?.toString() ?: "18:00"
                            val acciones = (item["acciones"] as? List<*>)?.mapNotNull { it?.toString() } ?: listOf("Sin acciones registradas")

                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("Fecha: $fecha", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Entrada: $entrada — Salida: $salida", style = MaterialTheme.typography.bodySmall)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Acciones realizadas:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    acciones.forEach { accion ->
                                        Text("• $accion", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSolicitudScreen(
    solicitud: SolicitudCuidado,
    viewModel: SolicitudViewModel,
    isAccepted: Boolean = false,
    onNavigateBack: () -> Unit,
    onViewFullFicha: (String) -> Unit,
    onRedirectToRequests: () -> Unit,
    onNavigateToChat: ((String, String) -> Unit)? = null,
    onNavigateToHistorial: () -> Unit = {}
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var patientFicha by remember { mutableStateOf<Map<String, Any>?>(null) }
    var patientTareas by remember { mutableStateOf<List<com.example.cuidaleapp.models.Tarea>>(emptyList()) }
    var isLoadingFicha by remember { mutableStateOf(true) }
    var showCancelContractConfirm by remember { mutableStateOf(false) }
    var showShiftHistoryDialog by remember { mutableStateOf(false) }

    val customColors = CuidaleThemeExtras.customColors
    val isDark = customColors.isDark
    val textColor = MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary

    val currentUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
    val isRepresentative = currentUid == solicitud.representanteUid

    LaunchedEffect(solicitud.pacienteFichaId) {
        try {
            val db = FirebaseFirestore.getInstance()
            val doc = db.collection("fichas")
                .document(solicitud.pacienteFichaId).get().await()
            patientFicha = doc.data
            
            val tasksSnapshot = db.collection("fichas")
                .document(solicitud.pacienteFichaId)
                .collection("tareas_plantilla")
                .whereEqualTo("activa", true)
                .get().await()
            patientTareas = tasksSnapshot.toObjects(com.example.cuidaleapp.models.Tarea::class.java)
        } catch (_: Exception) {
            snackbarHostState.showSnackbar(ErrorMessages.resolve(context, ErrorCodes.Database.GENERIC))
        } finally {
            isLoadingFicha = false
        }
    }

    if (showCancelContractConfirm) {
        CancelContractDialogWithLongPress(
            onDismiss = { showCancelContractConfirm = false },
            onConfirmCancel = {
                viewModel.cancelarPostulacion(solicitud.id)
                showCancelContractConfirm = false
                onNavigateBack()
            }
        )
    }

    if (showShiftHistoryDialog) {
        ShiftHistoryDialog(
            solicitudId = solicitud.id,
            onDismiss = { showShiftHistoryDialog = false }
        )
    }

    val totalHoras = calcularHorasTotales(solicitud)
    val valorTurnoEstimado = totalHoras * solicitud.tarifaHora

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Surface(
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isAccepted) {
                        OutlinedButton(
                            onClick = { showCancelContractConfirm = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.Cancel, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Cancelar Contrato (Mantener 5s)", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (!isAccepted) {
                        HardShadowButton(
                            text = "Aceptar Solicitud / Propuesta",
                            containerColor = primaryColor,
                            contentColor = Color.White,
                            enabled = true,
                            icon = Icons.Default.CheckCircle,
                            onClick = {
                                viewModel.aceptarPrecio(solicitud.id, if (isRepresentative) "representante" else "cuidador") {
                                    onRedirectToRequests()
                                }
                            }
                        )
                    }
                }
            }
        },
        topBar = {
            TopAppBar(
                title = { 
                    Column {
                        Text(if (isAccepted) "Servicio Activo y Definido" else "Propuesta de Servicio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                        Text(if (isAccepted) "Horarios, turnos y detalles del contrato" else "Revisión de propuesta y paciente", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isLoadingFicha) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (patientFicha != null) {
                
                // 1. HEADER: Paciente
                Box(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            modifier = Modifier.size(100.dp),
                            shape = CircleShape,
                            color = Color.White,
                            shadowElevation = 6.dp,
                            border = BorderStroke(3.dp, primaryColor.copy(alpha = 0.5f))
                        ) {
                            if (solicitud.fotoPaciente.isNotEmpty()) {
                                AsyncImage(
                                    model = solicitud.fotoPaciente, 
                                    contentDescription = null, 
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .blur(if (isAccepted) 0.dp else 15.dp),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(Icons.Default.Person, null, modifier = Modifier.padding(20.dp), tint = Color.LightGray)
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        val displayName = if (solicitud.nombrePaciente.isBlank() || solicitud.nombrePaciente == "n/a") stringResource(R.string.historial_paciente) else solicitud.nombrePaciente
                        Text(displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = if (isDark) Color.White else Color.Black)
                        
                        Surface(
                            color = primaryColor.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            Text(
                                text = if (isAccepted) "Servicio Activo" else "Propuesta Pendiente",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = primaryColor
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // BOTÓN DE HISTORIAL DE TURNOS (SÓLO SI ESTÁ ACEPATDO)
                if (isAccepted) {
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                        Button(
                            onClick = { showShiftHistoryDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CuidaleThemeExtras.customColors.buttonHistorialContainer, contentColor = CuidaleThemeExtras.customColors.buttonHistorialContent)
                        ) {
                            Icon(Icons.Default.History, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Ver Historial de Turnos", fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // 3. TARJETA: CONTRATO, HORAS, VALOR Y CALENDARIO
                HardShadowPanel(
                    backgroundColor = if (isDark) customColors.panelBackground else Color.White,
                    shadowColor = Color.Black.copy(alpha = 0.05f),
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Filled.EventNote, null, tint = primaryColor, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isAccepted) "Detalles del Contrato Activo" else "Detalles de Propuesta y Contratación", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = primaryColor)
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        
                        val tipoDur = solicitud.resolvedTipoDuracion()
                        val patron = solicitud.patronSemanal
                        CuidaleDetailRow(Icons.AutoMirrored.Filled.Assignment, "Modalidad", HorarioUtils.labelTipoDuracion(tipoDur.name))

                        if (tipoDur != TipoDuracion.INDEFINIDO && solicitud.fechaFin != null) {
                            val fechaFinLocal = HorarioUtils.timestampToLocalDate(solicitud.fechaFin)
                            val hoyLocal = HorarioUtils.hoyChile()
                            val diasRestantes = if (fechaFinLocal != null) ChronoUnit.DAYS.between(hoyLocal, fechaFinLocal) else 0L
                            val tiempoRestanteTxt = if (diasRestantes >= 0) "Quedan $diasRestantes días (Vence el ${DateUtils.formatDate(solicitud.fechaFin?.toDate()?.time)})" else "Plazo vencido"
                            CuidaleDetailRow(Icons.Default.Timer, "Tiempo Restante", tiempoRestanteTxt)
                        }

                        if (solicitud.fechaInicio != null) {
                            CuidaleDetailRow(Icons.Default.CalendarToday, "Inicio de Contratación", DateUtils.formatDate(solicitud.fechaInicio?.toDate()?.time))
                        }
                        if (tipoDur != TipoDuracion.INDEFINIDO && solicitud.fechaFin != null) {
                            CuidaleDetailRow(Icons.Default.Event, "Término de Contratación", DateUtils.formatDate(solicitud.fechaFin?.toDate()?.time))
                        }

                        if (tipoDur != TipoDuracion.TEMPORAL_CORTO && patron != null && patron.diasSemana.isNotEmpty()) {
                            CuidaleDetailRow(
                                Icons.Default.DateRange,
                                "Patrón Semanal",
                                HorarioUtils.formatDiasSemana(patron.diasSemana)
                            )
                        }

                        // Contenedor dedicado para horas de trabajo estimadas para evitar cortes de texto
                        Spacer(modifier = Modifier.height(4.dp))
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Schedule, null, modifier = Modifier.size(16.dp), tint = Color.Gray)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Horas de Trabajo (Estimadas)", style = MaterialTheme.typography.bodySmall, color = Color.Gray, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            val resumenPatronTxt = if (tipoDur != TipoDuracion.TEMPORAL_CORTO && patron != null && patron.diasSemana.isNotEmpty()) {
                                val (hrsSem, hrsMes, _) = HorarioUtils.estimacionMensualPatron(patron, solicitud.tarifaHora)
                                "${solicitud.horarioStr} (${MontoUtils.formatHoras(totalHoras)}h/turno · ~${MontoUtils.formatHoras(hrsSem)}h/sem · ~${MontoUtils.formatHoras(hrsMes)}h/mes)"
                            } else {
                                "${solicitud.horarioStr} (Total: ${MontoUtils.formatHoras(totalHoras)} horas/turno)"
                            }
                            Text(
                                text = resumenPatronTxt,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                modifier = Modifier.padding(start = 24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))

                        val freqNota = when {
                            solicitud.frecuenciaPagoPropuesta != null ->
                                "${HorarioUtils.labelFrecuenciaPago(solicitud.frecuenciaPago)} (propuesto cambio a ${HorarioUtils.labelFrecuenciaPago(solicitud.frecuenciaPagoPropuesta)})"
                            !solicitud.frecuenciaPagoAceptadaCuidador ->
                                "${HorarioUtils.labelFrecuenciaPago(solicitud.frecuenciaPago)} (por confirmar)"
                            else -> HorarioUtils.labelFrecuenciaPago(solicitud.frecuenciaPago)
                        }
                        CuidaleDetailRow(Icons.Default.Payments, "Frecuencia de Pago", freqNota)

                        if (solicitud.tarifaHora > 0L) {
                            CuidaleDetailRow(Icons.Default.AttachMoney, "Valor por Hora", MontoUtils.formatClp(solicitud.tarifaHora))
                            CuidaleDetailRow(Icons.Default.MonetizationOn, "Valor Estimado de Turno", MontoUtils.formatClp(valorTurnoEstimado.toLong()))
                            if (tipoDur != TipoDuracion.TEMPORAL_CORTO && patron != null && patron.diasSemana.isNotEmpty()) {
                                val (_, _, montoMes) = HorarioUtils.estimacionMensualPatron(patron, solicitud.tarifaHora)
                                CuidaleDetailRow(Icons.Default.AccountBalanceWallet, "Estimado Mensual", "${MontoUtils.formatClp(montoMes)} / mes")
                            }
                        }

                        if (solicitud.configuracionFeriados.isNotEmpty()) {
                            val trabajan = solicitud.configuracionFeriados.values.count {
                                it.estadoAtencion != EstadoAtencionFeriado.NO_TRABAJA.name
                            }
                            val descansos = solicitud.configuracionFeriados.size - trabajan
                            CuidaleDetailRow(
                                Icons.Default.Celebration,
                                "Feriados en Chile",
                                "$trabajan con atención · $descansos descanso"
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = Color.Gray.copy(alpha = 0.2f))
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            if (isAccepted) "Horario Proyectado del Mes (Turnos Asignados)" else "Calendario Estimado de Trabajo",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        var referenciaCalendario by remember { mutableStateOf(HorarioUtils.hoyChile()) }
                        val mesInicio = remember(referenciaCalendario) { YearMonth.from(referenciaCalendario).atDay(1) }
                        val mesFin = remember(referenciaCalendario) { YearMonth.from(referenciaCalendario).atEndOfMonth() }
                        val proyectadosMes = remember(solicitud, mesInicio, mesFin) {
                            HorarioUtils.proyectarTurnos(solicitud, mesInicio, mesFin)
                        }
                        val diasSeleccionados = remember(proyectadosMes) {
                            proyectadosMes.filter { it.esLaborable }.map { it.fecha }.toSet()
                        }
                        val diasModificados = remember(proyectadosMes) {
                            proyectadosMes.filter {
                                it.estado == EstadoTurnoProyectado.MODIFICADO ||
                                    it.estado == EstadoTurnoProyectado.FERIADO_ESPECIAL
                            }.map { it.fecha }.toSet()
                        }
                        val diasCancelados = remember(proyectadosMes) {
                            proyectadosMes.filter {
                                it.estado == EstadoTurnoProyectado.CANCELADO ||
                                    it.estado == EstadoTurnoProyectado.FERIADO_BLOQUEADO
                            }.map { it.fecha }.toSet()
                        }

                        val descTexto = when (tipoDur) {
                            TipoDuracion.INDEFINIDO ->
                                "Contrato indefinido (${HorarioUtils.formatDiasSemana(patron?.diasSemana.orEmpty())}). Este mes contempla ${diasSeleccionados.size} turno(s) programado(s) (${solicitud.horarioStr})."
                            TipoDuracion.PLAZO_FIJO ->
                                "Contrato a plazo fijo (${HorarioUtils.formatDiasSemana(patron?.diasSemana.orEmpty())}). Este mes contempla ${diasSeleccionados.size} turno(s) programado(s) (${solicitud.horarioStr})."
                            TipoDuracion.TEMPORAL_CORTO ->
                                "Contrato eventual (< 1 mes): ${solicitud.diasPlanificados.size} día(s) planificado(s). Este mes muestra ${diasSeleccionados.size} turno(s)."
                        }
                        Text(
                            text = descTexto,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        CalendarioPlan(
                            referencia = referenciaCalendario,
                            semanal = false,
                            seleccion = diasSeleccionados,
                            onMover = { delta -> referenciaCalendario = referenciaCalendario.plusMonths(delta) },
                            onDia = {},
                            habilitado = { false },
                            diasModificados = diasModificados,
                            diasCancelados = diasCancelados,
                            mostrarFeriadosChile = true
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        CalendarioLeyenda()
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 4. TARJETA: INFORMACIÓN DEL PACIENTE (DIRECCIÓN NORMAL)
                HardShadowPanel(
                    backgroundColor = customColors.panelBackground,
                    shadowColor = Color.Black.copy(alpha = 0.05f),
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.MedicalServices, null, tint = primaryColor, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Información del Paciente", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = primaryColor)
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        
                        val edad = patientFicha!!["edad"]?.toString() ?: patientFicha!!["fecha_nacimiento"]?.toString() ?: "N/A"
                        val genero = patientFicha!!["genero"]?.toString() ?: "No especificado"
                        val direccion = patientFicha!!["direccion"]?.toString() ?: patientFicha!!["comuna"]?.toString() ?: "No especificada"
                        val enfermedades = (patientFicha!!["enfermedades"] as? List<*>)?.joinToString(", ") ?: "Ninguna"
                        val movilidad = patientFicha!!["movilidad"]?.toString() ?: "No especificada"
                        val observaciones = patientFicha!!["condiciones"]?.toString() ?: "Sin observaciones"
                        val alergias = patientFicha!!["alergias"]?.toString() ?: "Ninguna"
                        val medicamentos = patientFicha!!["medicamentos"]?.toString() ?: "Ninguno"

                        CuidaleDetailRow(Icons.Default.Person, "Nombre completo", solicitud.nombrePaciente)
                        CuidaleDetailRow(Icons.Default.Cake, "Edad / Fecha Nac.", edad)
                        CuidaleDetailRow(Icons.Default.Wc, "Género", genero)
                        CuidaleDetailRow(Icons.Default.Place, "Dirección", direccion)
                        CuidaleDetailRow(Icons.Default.HealthAndSafety, "Enfermedades", enfermedades)
                        CuidaleDetailRow(Icons.Default.Accessibility, "Movilidad", movilidad)
                        CuidaleDetailRow(Icons.Default.Medication, "Medicamentos", medicamentos)
                        CuidaleDetailRow(Icons.Default.Warning, "Alergias", alergias)
                        
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = Color.Gray.copy(alpha = 0.1f))
                        Spacer(modifier = Modifier.height(12.dp))
                        
                        Text("Observaciones y Cuidados Especiales", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.Gray)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(observaciones, style = MaterialTheme.typography.bodySmall, color = if (isDark) Color.LightGray else Color.DarkGray)
                    }
                }

                if (patientTareas.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Filled.ListAlt, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.caregiver_view_regimen_tareas), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = secondaryTextColor)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        patientTareas.forEach { tarea ->
                            TaskItemCardInView(tarea, MaterialTheme.colorScheme.primary, textColor, secondaryTextColor)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(80.dp))
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.ErrorOutline, null, modifier = Modifier.size(64.dp), tint = Color.Gray)
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.review_solicitud_error_cargar_info), color = Color.Gray)
                    }
                }
            }
        }
    }
}
