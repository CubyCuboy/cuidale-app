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
import kotlinx.coroutines.launch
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
    onConfirmCancel: (String) -> Unit
) {
    var progress by remember { mutableStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }
    var motivo by remember { mutableStateOf("") }
    val motivoValido = motivo.trim().length >= 5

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
                    "Estás a punto de cancelar este contrato y servicio activo. Esta acción es irreversible: finalizará el acuerdo actual, cancelará los turnos programados, quedará registrada en el historial y se notificará a la otra parte de inmediato.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it.take(300) },
                    label = { Text("Motivo de la cancelación (obligatorio)") },
                    placeholder = { Text("Ej: cambio de ciudad, ya no se requiere el servicio...") },
                    minLines = 2,
                    maxLines = 4,
                    isError = motivo.isNotEmpty() && !motivoValido,
                    supportingText = {
                        Text(if (motivo.isNotEmpty() && !motivoValido) "Escribe al menos 5 caracteres." else "La otra parte verá este motivo.")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    if (motivoValido) "Para confirmar, mantén presionado el botón inferior durante 5 segundos sin soltar."
                    else "Escribe el motivo para habilitar la confirmación.",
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
                        .pointerInput(motivoValido) {
                            if (!motivoValido) return@pointerInput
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
                                        onConfirmCancel(motivo.trim())
                                    } else {
                                        progress = 0f
                                    }
                                }
                            )
                        },
                    enabled = motivoValido,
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
    onNavigateToHistorial: () -> Unit = {},
    onNavigateToTurnos: () -> Unit = {}
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var patientFicha by remember { mutableStateOf<Map<String, Any>?>(null) }
    var patientTareas by remember { mutableStateOf<List<com.example.cuidaleapp.models.Tarea>>(emptyList()) }
    var isLoadingFicha by remember { mutableStateOf(true) }
    var showCancelContractConfirm by remember { mutableStateOf(false) }
    var cancelando by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val customColors = CuidaleThemeExtras.customColors
    val colors = MaterialTheme.colorScheme
    val textColor = colors.onSurface
    val secondaryTextColor = colors.onSurfaceVariant
    val primaryColor = colors.primary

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
            onConfirmCancel = { motivo ->
                showCancelContractConfirm = false
                cancelando = true
                viewModel.cancelarContrato(solicitud.id, motivo) { error ->
                    cancelando = false
                    if (error == null) {
                        android.widget.Toast.makeText(context, "Contrato cancelado. Se notificó a la otra parte.", android.widget.Toast.LENGTH_LONG).show()
                        onRedirectToRequests()
                    } else {
                        scope.launch { snackbarHostState.showSnackbar(error) }
                    }
                }
            }
        )
    }

    val totalHoras = calcularHorasTotales(solicitud)
    val valorTurnoEstimado = totalHoras * solicitud.tarifaHora
    val tipoDur = solicitud.resolvedTipoDuracion()
    val patron = solicitud.patronSemanal
    val tienePatron = tipoDur != TipoDuracion.TEMPORAL_CORTO && patron != null && patron.diasSemana.isNotEmpty()
    // Ambas partes pueden cancelar un contrato activo.
    val mostrarCancelar = isAccepted

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(CuidaleThemeExtras.screenBackground),
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (mostrarCancelar || !isAccepted) {
                Surface(
                    color = colors.background.copy(alpha = 0.97f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        HorizontalDivider(color = CuidaleThemeExtras.requestBorder.copy(alpha = 0.4f))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (mostrarCancelar) {
                                OutlinedButton(
                                    onClick = { showCancelContractConfirm = true },
                                    enabled = !cancelando,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
                                    border = BorderStroke(1.dp, colors.error.copy(alpha = 0.6f))
                                ) {
                                    if (cancelando) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.error)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Cancelando contrato...", fontWeight = FontWeight.Bold)
                                    } else {
                                        Icon(Icons.Default.Cancel, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Cancelar contrato", fontWeight = FontWeight.Bold)
                                        Text("  · mantener 5 s", style = MaterialTheme.typography.labelSmall)
                                    }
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
                }
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            if (isAccepted) "Servicio activo" else "Propuesta de servicio",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            if (isAccepted) "Contrato, horario y paciente" else "Revisión de propuesta y paciente",
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryTextColor
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = colors.onSurface,
                    navigationIconContentColor = colors.onSurface
                )
            )
        }
    ) { innerPadding ->
        if (isLoadingFicha) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        if (patientFicha == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.ErrorOutline, null, modifier = Modifier.size(64.dp), tint = secondaryTextColor)
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.review_solicitud_error_cargar_info), color = secondaryTextColor)
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. ENCABEZADO: paciente, estado y contraparte
            HardShadowPanel(
                backgroundColor = CuidaleThemeExtras.requestSurface,
                shadowColor = Color.Transparent
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.size(64.dp),
                        shape = CircleShape,
                        color = customColors.avatarBackground,
                        border = BorderStroke(2.dp, primaryColor.copy(alpha = 0.45f))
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
                            Icon(Icons.Default.Person, null, modifier = Modifier.padding(14.dp), tint = secondaryTextColor.copy(alpha = 0.6f))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Paciente", style = MaterialTheme.typography.labelSmall, color = secondaryTextColor)
                        val displayName = if (solicitud.nombrePaciente.isBlank() || solicitud.nombrePaciente == "n/a") stringResource(R.string.historial_paciente) else solicitud.nombrePaciente
                        Text(displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = textColor)
                        EstadoPill(
                            text = if (isAccepted) "Servicio activo" else "Propuesta pendiente",
                            color = if (isAccepted) customColors.success else customColors.warning,
                            container = if (isAccepted) CuidaleThemeExtras.successContainer else customColors.warningContainer
                        )
                    }
                }

                val contraparteNombre = if (isRepresentative) solicitud.cuidadorNombre else solicitud.representanteNombre
                if (isAccepted && contraparteNombre.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = CuidaleThemeExtras.requestBorder.copy(alpha = 0.35f))
                    Spacer(Modifier.height(12.dp))
                    val contraparteFoto = if (isRepresentative) solicitud.cuidadorFoto else solicitud.representanteFoto
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier.size(36.dp),
                            shape = CircleShape,
                            color = customColors.avatarBackground
                        ) {
                            if (contraparteFoto.isNotEmpty()) {
                                AsyncImage(
                                    model = contraparteFoto,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(Icons.Default.Person, null, modifier = Modifier.padding(7.dp), tint = secondaryTextColor.copy(alpha = 0.6f))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                if (isRepresentative) "Cuidador asignado" else "Representante",
                                style = MaterialTheme.typography.labelSmall,
                                color = secondaryTextColor
                            )
                            Text(contraparteNombre, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = textColor)
                        }
                    }
                }
            }

            // 2. ACCESO A HORARIOS Y TURNOS
            if (isAccepted) {
                Button(
                    onClick = onNavigateToTurnos,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CuidaleThemeExtras.buttonHorariosContainer,
                        contentColor = CuidaleThemeExtras.buttonHorariosContent
                    )
                ) {
                    Icon(Icons.Default.CalendarMonth, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Horarios y turnos", fontWeight = FontWeight.Bold)
                }
            }

            // 3. RESUMEN ECONÓMICO
            if (solicitud.tarifaHora > 0L) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricaTile("Valor hora", MontoUtils.formatClp(solicitud.tarifaHora), Modifier.weight(1f))
                    MetricaTile("Por turno", MontoUtils.formatClp(valorTurnoEstimado.toLong()), Modifier.weight(1f))
                    if (tienePatron) {
                        val (_, _, montoMes) = HorarioUtils.estimacionMensualPatron(patron!!, solicitud.tarifaHora)
                        MetricaTile("Mensual est.", MontoUtils.formatClp(montoMes), Modifier.weight(1f), destacado = true)
                    } else {
                        MetricaTile("Horas/turno", "${MontoUtils.formatHoras(totalHoras)} h", Modifier.weight(1f))
                    }
                }
            }

            // 4. DETALLES DEL CONTRATO
            HardShadowPanel(
                backgroundColor = CuidaleThemeExtras.requestSurface,
                shadowColor = Color.Transparent
            ) {
                SeccionTitulo(Icons.AutoMirrored.Filled.EventNote, if (isAccepted) "Detalles del contrato" else "Detalles de la propuesta")
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    InfoLinea(Icons.AutoMirrored.Filled.Assignment, "Modalidad", HorarioUtils.labelTipoDuracion(tipoDur.name))

                    if (solicitud.fechaInicio != null) {
                        InfoLinea(Icons.Default.CalendarToday, "Inicio", DateUtils.formatDate(solicitud.fechaInicio?.toDate()?.time))
                    }
                    if (tipoDur != TipoDuracion.INDEFINIDO && solicitud.fechaFin != null) {
                        val fechaFinLocal = HorarioUtils.timestampToLocalDate(solicitud.fechaFin)
                        val diasRestantes = if (fechaFinLocal != null) ChronoUnit.DAYS.between(HorarioUtils.hoyChile(), fechaFinLocal) else 0L
                        InfoLinea(Icons.Default.Event, "Término", DateUtils.formatDate(solicitud.fechaFin?.toDate()?.time))
                        InfoLinea(
                            Icons.Default.Timer,
                            "Tiempo restante",
                            if (diasRestantes >= 0) "Quedan $diasRestantes días" else "Plazo vencido"
                        )
                    }

                    if (tienePatron) {
                        InfoLinea(Icons.Default.DateRange, "Días de trabajo", HorarioUtils.formatDiasSemana(patron!!.diasSemana))
                    }

                    val horasTxt = if (tienePatron) {
                        val (hrsSem, hrsMes, _) = HorarioUtils.estimacionMensualPatron(patron!!, solicitud.tarifaHora)
                        "${MontoUtils.formatHoras(totalHoras)} h por turno · ~${MontoUtils.formatHoras(hrsSem)} h/semana · ~${MontoUtils.formatHoras(hrsMes)} h/mes"
                    } else {
                        "${MontoUtils.formatHoras(totalHoras)} h por turno"
                    }
                    InfoLinea(Icons.Default.Schedule, "Horario", solicitud.horarioStr, detalle = horasTxt)

                    val freqNota = when {
                        solicitud.frecuenciaPagoPropuesta != null ->
                            "Cambio propuesto a ${HorarioUtils.labelFrecuenciaPago(solicitud.frecuenciaPagoPropuesta)}"
                        !solicitud.frecuenciaPagoAceptadaCuidador -> "Por confirmar"
                        else -> null
                    }
                    InfoLinea(Icons.Default.Payments, "Frecuencia de pago", HorarioUtils.labelFrecuenciaPago(solicitud.frecuenciaPago), detalle = freqNota)

                    if (solicitud.configuracionFeriados.isNotEmpty()) {
                        val trabajan = solicitud.configuracionFeriados.values.count {
                            it.estadoAtencion != EstadoAtencionFeriado.NO_TRABAJA.name
                        }
                        val descansos = solicitud.configuracionFeriados.size - trabajan
                        InfoLinea(Icons.Default.Celebration, "Feriados", "$trabajan con atención · $descansos de descanso")
                    }
                }
            }

            // 5. CALENDARIO DEL MES
            HardShadowPanel(
                backgroundColor = CuidaleThemeExtras.requestSurface,
                shadowColor = Color.Transparent
            ) {
                SeccionTitulo(Icons.Default.CalendarMonth, if (isAccepted) "Turnos del mes" else "Calendario estimado")
                Spacer(Modifier.height(8.dp))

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
                    TipoDuracion.TEMPORAL_CORTO ->
                        "${solicitud.diasPlanificados.size} día(s) planificado(s) en total · ${diasSeleccionados.size} este mes."
                    else ->
                        "${diasSeleccionados.size} turno(s) programado(s) este mes · ${solicitud.horarioStr}."
                }
                Text(text = descTexto, style = MaterialTheme.typography.bodySmall, color = secondaryTextColor)
                Spacer(Modifier.height(8.dp))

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
                Spacer(Modifier.height(8.dp))
                CalendarioLeyenda()
            }

            // 6. INFORMACIÓN DEL PACIENTE
            val ficha = patientFicha!!
            HardShadowPanel(
                backgroundColor = CuidaleThemeExtras.requestSurface,
                shadowColor = Color.Transparent
            ) {
                SeccionTitulo(Icons.Default.MedicalServices, "Información del paciente")
                Spacer(Modifier.height(12.dp))

                val edad = ficha["edad"]?.toString() ?: ficha["fecha_nacimiento"]?.toString() ?: "No especificada"
                val genero = ficha["genero"]?.toString() ?: "No especificado"
                val direccion = ficha["direccion"]?.toString() ?: ficha["comuna"]?.toString() ?: "No especificada"
                val enfermedades = (ficha["enfermedades"] as? List<*>)?.joinToString(", ")?.ifBlank { null } ?: "Ninguna"
                val movilidad = ficha["movilidad"]?.toString() ?: "No especificada"
                val observaciones = ficha["condiciones"]?.toString()?.ifBlank { null } ?: "Sin observaciones"
                val alergias = ficha["alergias"]?.toString()?.ifBlank { null } ?: "Ninguna"
                val medicamentos = ficha["medicamentos"]?.toString()?.ifBlank { null } ?: "Ninguno"

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        InfoLinea(Icons.Default.Cake, "Edad / Fecha nac.", edad, Modifier.weight(1f))
                        InfoLinea(Icons.Default.Wc, "Género", genero, Modifier.weight(1f))
                    }
                    InfoLinea(Icons.Default.Place, "Dirección", direccion)
                    InfoLinea(Icons.Default.HealthAndSafety, "Enfermedades", enfermedades)
                    InfoLinea(Icons.Default.Accessibility, "Movilidad", movilidad)
                    InfoLinea(Icons.Default.Medication, "Medicamentos", medicamentos)
                    InfoLinea(Icons.Default.Warning, "Alergias", alergias, alerta = alergias != "Ninguna")
                }

                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.background.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Observaciones y cuidados especiales", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = secondaryTextColor)
                        Text(observaciones, style = MaterialTheme.typography.bodyMedium, color = textColor)
                    }
                }
            }

            // 7. RÉGIMEN DE TAREAS
            if (patientTareas.isNotEmpty()) {
                Column {
                    SeccionTitulo(Icons.AutoMirrored.Filled.ListAlt, stringResource(R.string.caregiver_view_regimen_tareas))
                    Spacer(Modifier.height(12.dp))
                    patientTareas.forEach { tarea ->
                        TaskItemCardInView(tarea, primaryColor, textColor, secondaryTextColor)
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SeccionTitulo(icon: androidx.compose.ui.graphics.vector.ImageVector, titulo: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            modifier = Modifier.size(30.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun InfoLinea(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    detalle: String? = null,
    alerta: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier = modifier, verticalAlignment = Alignment.Top) {
        Icon(
            icon, null,
            modifier = Modifier.size(18.dp).padding(top = 2.dp),
            tint = if (alerta) colors.error else colors.primary.copy(alpha = 0.8f)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (alerta) colors.error else colors.onSurface
            )
            if (!detalle.isNullOrBlank()) {
                Text(detalle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MetricaTile(label: String, valor: String, modifier: Modifier = Modifier, destacado: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (destacado) colors.primary else CuidaleThemeExtras.requestSurface,
        border = if (destacado) null else BorderStroke(1.dp, CuidaleThemeExtras.requestBorder.copy(alpha = 0.4f))
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (destacado) colors.onPrimary.copy(alpha = 0.85f) else colors.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Text(
                valor,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = if (destacado) colors.onPrimary else colors.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EstadoPill(text: String, color: Color, container: Color) {
    Surface(shape = RoundedCornerShape(50), color = container) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color)
        }
    }
}
