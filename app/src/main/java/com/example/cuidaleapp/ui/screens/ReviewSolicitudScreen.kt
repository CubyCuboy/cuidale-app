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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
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
import com.example.cuidaleapp.models.Tarea
import com.example.cuidaleapp.models.tiposCuidadosEspeciales
import com.example.cuidaleapp.utils.normalizarAlergias
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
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


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewSolicitudScreen(
    solicitud: SolicitudCuidado,
    viewModel: SolicitudViewModel,
    isAccepted: Boolean = false,
    rolUsuario: String = "",
    onNavigateBack: () -> Unit,
    onViewFullFicha: (String) -> Unit,
    onRedirectToRequests: () -> Unit,
    onNavigateToChat: ((String, String) -> Unit)? = null,
    onNavigateToHistorial: () -> Unit = {},
    onNavigateToTurnos: () -> Unit = {},
    onTerminarContrato: () -> Unit = {}
) {
    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }
    var patientFicha by remember(solicitud.pacienteFichaId) { mutableStateOf<Map<String, Any>?>(null) }
    var patientTareas by remember(solicitud.pacienteFichaId) { mutableStateOf<List<com.example.cuidaleapp.models.Tarea>>(emptyList()) }
    var isLoadingFicha by remember(solicitud.pacienteFichaId) { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    val customColors = CuidaleThemeExtras.customColors
    val colors = MaterialTheme.colorScheme
    val textColor = colors.onSurface
    val secondaryTextColor = colors.onSurfaceVariant
    val primaryColor = colors.primary

    val currentUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
    val isRepresentative = currentUid != null && currentUid == solicitud.representanteUid
    val isAssignedCaregiver = currentUid != null && currentUid == solicitud.cuidadorUid
    // El contrato queda aceptado por ambas partes cuando la solicitud está cerrada.
    val hayContratoAceptado = solicitud.estado == "cerrada" || solicitud.estado == "finalizada"
    // Los datos clínicos (alergias, enfermedades, medicamentos) los ve el titular y el cuidador
    // con el contrato aceptado: quien cuida al paciente necesita saberlos. El resto los ve censurados.
    // Coincide con las reglas de Firestore (accesos_salud) y con el perfil del representante.
    val puedeVerSalud = isRepresentative || (isAccepted && isAssignedCaregiver)
    // La dirección: el titular y el cuidador asignado, solo con el contrato aceptado.
    val puedeVerDireccion = isRepresentative || (hayContratoAceptado && isAssignedCaregiver)
    var saludPrivada by remember(solicitud.pacienteFichaId, currentUid) { mutableStateOf<Map<String, Any>?>(null) }
    var cuidadosEspecialesDelPlan by remember(solicitud.id, puedeVerSalud) { mutableStateOf<List<Tarea>>(emptyList()) }

    // Los datos de salud solo los ven el representante y el cuidador con el contrato activo.
    LaunchedEffect(solicitud.pacienteFichaId, currentUid, puedeVerSalud) {
        saludPrivada = if (puedeVerSalud) com.example.cuidaleapp.utils.SaludPrivada.cargar(solicitud.pacienteFichaId) else null
    }
    DisposableEffect(solicitud.id, puedeVerSalud, isRepresentative) {
        val listener = if (puedeVerSalud) {
            FirebaseFirestore.getInstance().collection("solicitudes").document(solicitud.id)
                .collection("tareas_servicio").whereIn("tipo", tiposCuidadosEspeciales.map { it.name })
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot != null) cuidadosEspecialesDelPlan = snapshot.toObjects(Tarea::class.java)
                }
        } else null
        onDispose { listener?.remove() }
    }
    var aceptando by remember(solicitud.id) { mutableStateOf(false) }
    var mostrarContraoferta by remember(solicitud.id) { mutableStateOf(false) }
    var enviandoContraoferta by remember(solicitud.id) { mutableStateOf(false) }
    var montoContraoferta by remember(solicitud.id) { mutableStateOf("") }
    val negociando = !isAccepted && solicitud.estado == "abierta" && solicitud.estadoAcuerdo == "negociando"
    val puedeContraofertar = negociando && isAssignedCaregiver
    if (mostrarContraoferta && puedeContraofertar) {
        val monto = montoContraoferta.toLongOrNull()
        AlertDialog(
            onDismissRequest = { if (!enviandoContraoferta) mostrarContraoferta = false },
            title = { Text("Contraoferta de valor por hora") },
            text = {
                OutlinedTextField(
                    value = montoContraoferta,
                    onValueChange = { montoContraoferta = it.filter(Char::isDigit).take(7) },
                    enabled = !enviandoContraoferta,
                    label = { Text("Valor por hora en pesos") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    )
                )
            },
            confirmButton = {
                TextButton(enabled = monto != null && monto > 0 && !enviandoContraoferta, onClick = {
                    val valor = monto ?: return@TextButton
                    enviandoContraoferta = true
                    viewModel.proponerPrecio(solicitud.id, valor, solicitud.cuidadorNombre, solicitud.cuidadorFoto,
                        onReady = {
                            enviandoContraoferta = false
                            mostrarContraoferta = false
                            scope.launch { snackbarHostState.showSnackbar("Contraoferta enviada al representante.") }
                        },
                        onError = { mensaje ->
                            enviandoContraoferta = false
                            scope.launch { snackbarHostState.showSnackbar(mensaje) }
                        }
                    )
                }) { Text("Enviar contraoferta") }
            },
            dismissButton = {
                TextButton(enabled = !enviandoContraoferta, onClick = { mostrarContraoferta = false }) { Text("Cancelar") }
            }
        )
    }
    // Una solicitud abierta sin cuidador asignado se postula; el representante elige entre los postulantes.
    val puedePostular = !isRepresentative && rolUsuario == "cuidador" &&
        solicitud.estado == "abierta" && solicitud.cuidadorUid.isNullOrBlank()
    var yaPostulado by remember(solicitud.id) { mutableStateOf<Boolean?>(null) }
    var postulando by remember(solicitud.id) { mutableStateOf(false) }
    LaunchedEffect(solicitud.id, currentUid, puedePostular) {
        if (puedePostular && currentUid != null) {
            yaPostulado = try {
                !FirebaseFirestore.getInstance().collection("postulaciones")
                    .whereEqualTo("solicitudId", solicitud.id)
                    .whereEqualTo("cuidadorUid", currentUid)
                    .get().await().isEmpty
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                false
            }
        }
    }

    LaunchedEffect(solicitud.pacienteFichaId) {
        try {
            if (solicitud.pacienteFichaId.isNotBlank()) {
                val doc = FirebaseFirestore.getInstance().collection("fichas")
                    .document(solicitud.pacienteFichaId).get().await()
                patientFicha = doc.data
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        } finally {
            isLoadingFicha = false
        }
        if (patientFicha != null) {
            try {
                val tasksSnapshot = FirebaseFirestore.getInstance().collection("fichas")
                    .document(solicitud.pacienteFichaId).collection("tareas_plantilla")
                    .whereEqualTo("activa", true).get().await()
                patientTareas = tasksSnapshot.toObjects(com.example.cuidaleapp.models.Tarea::class.java)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
    }

    val totalHoras = calcularHorasTotales(solicitud)
    val valorTurnoEstimado = totalHoras * solicitud.tarifaHora
    val tipoDur = solicitud.resolvedTipoDuracion()
    val patron = solicitud.patronSemanal
    val tienePatron = tipoDur != TipoDuracion.TEMPORAL_CORTO && patron != null && patron.diasSemana.isNotEmpty()
    // Solo contratos aceptados (activos) o ya finalizados; una propuesta pendiente no tiene término que gestionar.
    val tieneContrato = isAccepted || solicitud.estado == "finalizada"
    val mostrarCancelar = tieneContrato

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
                                    onClick = onTerminarContrato,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
                                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.6f))
                                ) {
                                    Icon(Icons.Default.EventBusy, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    val textoTermino = when (solicitud.estado) {
                                        "cerrada" -> "Terminar contrato / Cierre"
                                        "finalizada" -> "Ver cierre y pagos"
                                        else -> "Término de contrato"
                                    }
                                    Text(textoTermino, fontWeight = FontWeight.Bold)
                                }
                            }
                            val puedeAceptar = negociando && if (isRepresentative) {
                                solicitud.acuerdoAceptadoCuidador && !solicitud.acuerdoAceptadoRepresentante
                            } else {
                                isAssignedCaregiver && !solicitud.acuerdoAceptadoCuidador
                            }
                            if (puedeContraofertar) {
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !aceptando && !enviandoContraoferta,
                                    onClick = {
                                        montoContraoferta = solicitud.tarifaHora.toString()
                                        mostrarContraoferta = true
                                    }
                                ) { Text("Contraofertar valor por hora") }
                            }
                            if (!isAccepted && puedeAceptar) {
                                HardShadowButton(
                                    text = when {
                                        aceptando -> "Aceptando…"
                                        isAssignedCaregiver && solicitud.periodoPrueba?.activo == true -> "Aceptar propuesta y período de prueba"
                                        else -> "Aceptar propuesta"
                                    },
                                    containerColor = primaryColor,
                                    contentColor = Color.White,
                                    enabled = !aceptando,
                                    icon = Icons.Default.CheckCircle,
                                    onClick = {
                                        aceptando = true
                                        viewModel.aceptarPrecio(
                                            solicitud.id,
                                            tarifaEsperada = solicitud.tarifaHora,
                                            onReady = {
                                                aceptando = false
                                                onRedirectToRequests()
                                            },
                                            onError = { mensaje ->
                                                aceptando = false
                                                scope.launch { snackbarHostState.showSnackbar(mensaje) }
                                            }
                                        )
                                    }
                                )
                            }
                            if (!isAccepted && isRepresentative && !solicitud.cuidadorUid.isNullOrBlank() &&
                                solicitud.estadoAcuerdo == "negociando" && solicitud.acuerdoAceptadoRepresentante
                            ) {
                                Text(
                                    "Esperando que ${solicitud.cuidadorNombre.ifBlank { "el cuidador" }} acepte la propuesta.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryTextColor,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (puedePostular) {
                                HardShadowButton(
                                    text = when {
                                        postulando -> "Enviando…"
                                        yaPostulado == true -> "Postulación enviada"
                                        else -> "Postular a esta solicitud"
                                    },
                                    containerColor = primaryColor,
                                    contentColor = Color.White,
                                    enabled = !postulando && yaPostulado == false,
                                    icon = Icons.Default.CheckCircle,
                                    onClick = {
                                        postulando = true
                                        viewModel.postularASolicitud(solicitud) { error ->
                                            postulando = false
                                            if (error == null) yaPostulado = true
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    error ?: "Postulación enviada. El representante debe aceptarte para iniciar el servicio."
                                                )
                                            }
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
                            if (isAccepted) "Servicio activo" else "Detalle de la solicitud",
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
                                    .clip(CircleShape),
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

            // Período de prueba: panel propio, distinto del contrato
            val configPrueba = solicitud.periodoPrueba?.takeIf { it.activo }
            if (configPrueba != null) {
                if (isAccepted || solicitud.estado == "finalizada") {
                    PeriodoPruebaPanel(solicitudInicial = solicitud, currentUid = currentUid.orEmpty(), viewModel = viewModel)
                } else {
                    PeriodoPruebaResumen(configPrueba)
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
                    mostrarFeriadosChile = true,
                    vigencia = HorarioUtils.vigenciaContrato(solicitud)
                )
                Spacer(Modifier.height(8.dp))
                CalendarioLeyenda()
            }

            // 6. INFORMACIÓN DEL PACIENTE
            val ficha = patientFicha?.let { publica ->
                publica.filterKeys { it !in com.example.cuidaleapp.utils.SaludPrivada.CAMPOS } + (saludPrivada ?: emptyMap())
            }
            if (ficha != null) HardShadowPanel(
                backgroundColor = CuidaleThemeExtras.requestSurface,
                shadowColor = Color.Transparent
            ) {
                SeccionTitulo(Icons.Default.MedicalServices, "Información del paciente")
                Spacer(Modifier.height(12.dp))

                val edad = ficha["edad"]?.toString() ?: ficha["fecha_nacimiento"]?.toString() ?: "No especificada"
                val genero = ficha["genero"]?.toString() ?: "No especificado"
                val comuna = ficha["comuna"]?.toString().orEmpty()

                // La dirección exacta solo se libera con el contrato aceptado por ambas partes.
                val direccionReal = listOfNotNull(
                    ficha["calle"]?.toString()?.takeIf { it.isNotBlank() },
                    ficha["numero"]?.toString()?.takeIf { it.isNotBlank() },
                    ficha["depto"]?.toString()?.takeIf { it.isNotBlank() },
                    comuna.takeIf { it.isNotBlank() }
                ).joinToString(", ")

                val enfermedades = (ficha["enfermedades"] as? List<*>)?.joinToString(", ")
                    ?.ifBlank { null } ?: "Ninguna"
                val movilidad = ficha["movilidad"]?.toString() ?: "No especificada"
                val observaciones = ficha["condiciones"]?.toString()?.ifBlank { null } ?: "Sin observaciones"
                val alergias = normalizarAlergias(ficha["alergias"])

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        InfoLinea(Icons.Default.Cake, "Edad / Fecha nac.", edad, Modifier.weight(1f))
                        InfoLinea(Icons.Default.Wc, "Género", genero, Modifier.weight(1f))
                    }
                    InfoLinea(Icons.Default.Accessibility, "Movilidad", movilidad)
                    // La dirección no es un dato clínico: se muestra apenas el contrato está aceptado.
                    if (puedeVerDireccion && direccionReal.isNotBlank()) {
                        InfoLinea(Icons.Default.Place, "Dirección", direccionReal)
                    }
                }

                Spacer(Modifier.height(14.dp))

                PrivacidadPanel(
                    accentColor = primaryColor,
                    isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
                    bloqueado = !puedeVerSalud
                ) {
                    if (!puedeVerSalud) {
                        FilaCensurada("Enfermedades", "enfermedades", true, primaryColor, secondaryTextColor)
                        FilaCensurada("Alergias", "alergias", true, primaryColor, secondaryTextColor)
                        FilaCensurada("Observaciones", "condiciones", true, primaryColor, secondaryTextColor)
                        if (!puedeVerDireccion) {
                            FilaCensurada("Dirección", "direccion", true, primaryColor, secondaryTextColor)
                        }
                    } else {
                        FilaCensurada("Enfermedades", "enfermedades", false, primaryColor, secondaryTextColor, enfermedades)
                        FilaCensurada(
                            "Alergias", "alergias", false, primaryColor, secondaryTextColor,
                            if (alergias.isEmpty()) "Sin alergias registradas"
                            else alergias.joinToString("\n") { "• $it" }
                        )
                        FilaCensurada("Observaciones", "condiciones", false, primaryColor, secondaryTextColor, observaciones)
                        if (!puedeVerDireccion) {
                            Text(
                                "La dirección se comparte cuando el servicio queda aceptado por ambas partes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = secondaryTextColor.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            if (ficha == null) {
                ListItem(
                    leadingContent = { Icon(Icons.Default.MedicalServices, contentDescription = null) },
                    headlineContent = { Text("Ficha del paciente") },
                    supportingContent = {
                        Text(if (isLoadingFicha) "Cargando información de la ficha…"
                            else "La ficha del paciente no está disponible para esta solicitud.")
                    }
                )
            }

            HardShadowPanel(
                backgroundColor = CuidaleThemeExtras.requestSurface,
                shadowColor = Color.Transparent
            ) {
                SeccionTitulo(Icons.Default.Medication, "Cuidados especiales")
                Spacer(Modifier.height(8.dp))
                if (puedeVerSalud) {
                    val hoy = HorarioUtils.hoyChile().toString()
                    val medicamentos = if (cuidadosEspecialesDelPlan.isNotEmpty()) {
                        cuidadosEspecialesDelPlan.mapNotNull { tarea ->
                            if (tarea.vigenteDesde > hoy) tarea.versionAnterior else tarea
                        }.filter { it.activa }
                    } else {
                        patientTareas.filter { it.tipo in tiposCuidadosEspeciales }
                    }
                    medicamentos.sortedBy { it.horarioInicio }.forEach { medicamento ->
                        TaskItemCardInView(medicamento, primaryColor, textColor, secondaryTextColor)
                    }
                    if (medicamentos.isEmpty()) {
                        val textoAnterior = ficha?.get("medicamentos")
                        val nombres = when (textoAnterior) {
                            is String -> listOf(textoAnterior.trim()).filter(String::isNotBlank)
                            is List<*> -> textoAnterior.filterIsInstance<String>().filter(String::isNotBlank)
                            else -> emptyList()
                        }
                        if (nombres.isEmpty() || cuidadosEspecialesDelPlan.isNotEmpty()) {
                            Text("Sin cuidados especiales programados.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            nombres.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                } else {
                    // Cuidado especial censurado: filas con relleno desenfocado.
                    PrivacidadPanel(
                        accentColor = primaryColor,
                        isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
                        bloqueado = true
                    ) {
                        FilaCensurada("Medicamentos", "medicamentos", true, primaryColor, secondaryTextColor)
                        FilaCensurada("Cuidados especiales", "cuidados", true, primaryColor, secondaryTextColor)
                    }
                }
            }

            val otrosCuidados = patientTareas.filter { it.tipo !in tiposCuidadosEspeciales }
            if (otrosCuidados.isNotEmpty()) {
                Column {
                    SeccionTitulo(Icons.AutoMirrored.Filled.ListAlt, "Otros cuidados")
                    Spacer(Modifier.height(12.dp))
                    otrosCuidados.forEach { tarea ->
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
