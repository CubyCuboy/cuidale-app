package com.example.cuidaleapp.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.EstadoAtencionFeriado
import com.example.cuidaleapp.models.FeriadoConfig
import com.example.cuidaleapp.models.FrecuenciaPago
import com.example.cuidaleapp.models.PatronSemanal
import com.example.cuidaleapp.models.PlantillaSolicitud
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.models.TipoDuracion
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.DateUtils
import com.example.cuidaleapp.utils.ErrorMessages
import com.example.cuidaleapp.utils.HorarioUtils
import com.example.cuidaleapp.utils.MontoUtils
import com.example.cuidaleapp.viewmodel.FichaState
import com.example.cuidaleapp.viewmodel.FichaViewModel
import com.example.cuidaleapp.viewmodel.SolicitudViewModel
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateSolicitudScreen(
    requestId: String? = null,
    cuidadorUid: String? = null,
    cuidadorNombre: String = "",
    cuidadorFoto: String = "",
    valorReferencial: Long = 0L,
    viewModel: SolicitudViewModel,
    fichaViewModel: FichaViewModel,
    onNavigateBack: () -> Unit,
    onSaved: () -> Unit = onNavigateBack
) {
    val context = LocalContext.current
    val fichaState by fichaViewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val customColors = CuidaleThemeExtras.customColors

    // Pasos del asistente: 1 (Modalidad y Fechas), 2 (Agenda, Patrón y Feriados), 3 (Tarifa, Pago y Resumen)
    var currentStep by remember { mutableIntStateOf(1) }
    val scrollState = key(currentStep) { rememberScrollState() }

    val hoy = remember { HorarioUtils.hoyChile() }
    val minDateMillis = remember(hoy) { hoy.atStartOfDay(HorarioUtils.ZONA_CHILE).toInstant().toEpochMilli() }

    var tipoDuracion by remember { mutableStateOf(TipoDuracion.TEMPORAL_CORTO) }
    var startDate by remember { mutableStateOf<Long?>(minDateMillis) }
    var endDate by remember { mutableStateOf<Long?>(null) }

    // Horario del turno
    var startHourStr by remember { mutableStateOf("09:00") }
    var endHourStr by remember { mutableStateOf("18:00") }

    // Para TEMPORAL_CORTO (< 1 mes)
    var diasPlanificados by remember { mutableStateOf(setOf<LocalDate>()) }
    var mesPlanificado by remember { mutableStateOf(YearMonth.from(hoy)) }

    // Para PLAZO_FIJO e INDEFINIDO
    var diasSemanaPatron by remember { mutableStateOf(listOf(1, 2, 3, 4, 5)) }
    var mostrarCalendarioPreview by remember { mutableStateOf(true) }

    // Feriados configurados por fecha ("YYYY-MM-DD" -> FeriadoConfig)
    var configuracionFeriados by remember { mutableStateOf<Map<String, FeriadoConfig>>(emptyMap()) }

    // Tarifa, frecuencia de pago y evidencia
    var tarifaTextFieldValue by remember { mutableStateOf(TextFieldValue()) }
    val tarifaStr = tarifaTextFieldValue.text
    var frecuenciaPago by remember { mutableStateOf(FrecuenciaPago.SEMANAL) }
    var exigirFotoTareas by remember { mutableStateOf(false) }
    var pruebaActiva by remember { mutableStateOf(false) }
    var pruebaEtiqueta by remember { mutableStateOf("2 semanas") }
    var plantillaAplicada by remember { mutableStateOf<PlantillaSolicitud?>(null) }

    LaunchedEffect(cuidadorUid, valorReferencial) {
        if (requestId == null && tarifaStr.isBlank() && valorReferencial > 0L) {
            val texto = valorReferencial.toString()
        tarifaTextFieldValue = TextFieldValue(texto, TextRange(texto.length))
        }
    }

    var showStartDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }

    var isLoadingExisting by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = currentStep > 1 && !isSaving) { currentStep-- }

    // Cargar datos si es edición
    LaunchedEffect(requestId) {
        if (requestId != null) {
            isLoadingExisting = true
            try {
                val doc = FirebaseFirestore.getInstance().collection("solicitudes").document(requestId).get().await()
                val sol = doc.toObject(SolicitudCuidado::class.java)
                if (sol != null && sol.estado == "cerrada") {
                    // Contrato activo: el horario no se edita aquí, se propone a la otra parte
                    // desde "Horarios y turnos".
                    android.widget.Toast.makeText(context, "Esta solicitud ya tiene cuidador: el horario se cambia desde Horarios y turnos.", android.widget.Toast.LENGTH_LONG).show()
                    onNavigateBack()
                    return@LaunchedEffect
                }
                if (sol != null) {
                    tipoDuracion = sol.resolvedTipoDuracion()
                    val (hIn, hOut) = HorarioUtils.extraerHorasDeHorarioStr(sol.horarioStr)
                    startHourStr = sol.patronSemanal?.horaEntrada ?: hIn
                    endHourStr = sol.patronSemanal?.horaSalida ?: hOut
                    diasPlanificados = sol.diasPlanificados.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
                    diasPlanificados.minOrNull()?.let { mesPlanificado = YearMonth.from(it) }
                    if (sol.patronSemanal != null && sol.patronSemanal.diasSemana.isNotEmpty()) {
                        diasSemanaPatron = sol.patronSemanal.diasSemana
                    }
                    configuracionFeriados = sol.configuracionFeriados
                    exigirFotoTareas = sol.exigirFotoTareas
                    sol.periodoPrueba?.let { config ->
                        pruebaActiva = config.activo
                        pruebaEtiqueta = config.etiqueta
                    }
                    val tarifaGuardada = if (sol.tarifaHora > 0) sol.tarifaHora.toString() else ""
                tarifaTextFieldValue = TextFieldValue(tarifaGuardada, TextRange(tarifaGuardada.length))
                    frecuenciaPago = FrecuenciaPago.fromString(sol.frecuenciaPago)
                    startDate = sol.fechaInicio?.toDate()?.time ?: minDateMillis
                    endDate = if (tipoDuracion == TipoDuracion.INDEFINIDO) null else sol.fechaFin?.toDate()?.time
                }
            } catch (e: Exception) {
                scope.launch { snackbarHostState.showSnackbar(ErrorMessages.get(context, e.message)) }
            } finally {
                isLoadingExisting = false
            }
        }
    }

    val startLocalDate = HorarioUtils.millisToLocalDate(startDate) ?: hoy
    val endLocalDate = if (tipoDuracion == TipoDuracion.INDEFINIDO) null else HorarioUtils.millisToLocalDate(endDate)
    LaunchedEffect(startLocalDate, endLocalDate, tipoDuracion, frecuenciaPago) {
        if (!HorarioUtils.frecuenciaPermitida(frecuenciaPago, startLocalDate, endLocalDate)) {
            frecuenciaPago = FrecuenciaPago.POR_TURNO
        }
    }

    // Pickers de fecha
    val startDateState = rememberDatePickerState(
        initialSelectedDateMillis = localAPickerUtc(startDate),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = !pickerUtcAFecha(utcTimeMillis).isBefore(hoy)
        }
    )
    val endDateState = rememberDatePickerState(
        initialSelectedDateMillis = localAPickerUtc(endDate ?: startDate),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                !pickerUtcAFecha(utcTimeMillis).isBefore(HorarioUtils.millisToLocalDate(startDate) ?: hoy)
        }
    )

    if (showStartDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showStartDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    startDate = pickerUtcALocal(startDateState.selectedDateMillis)
                    val nuevaStart = HorarioUtils.millisToLocalDate(startDate) ?: hoy
                    mesPlanificado = YearMonth.from(nuevaStart)
                    diasPlanificados = diasPlanificados.filter { day ->
                        !day.isBefore(nuevaStart) && (endLocalDate == null || !day.isAfter(endLocalDate))
                    }.toSet()
                    showStartDatePicker = false
                }) { Text(stringResource(R.string.crear_solicitud_aceptar)) }
            },
            dismissButton = {
                TextButton(onClick = { showStartDatePicker = false }) { Text(stringResource(R.string.crear_solicitud_cancelar)) }
            }
        ) { DatePicker(state = startDateState) }
    }

    if (showEndDatePicker && tipoDuracion != TipoDuracion.INDEFINIDO) {
        DatePickerDialog(
            onDismissRequest = { showEndDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    endDate = pickerUtcALocal(endDateState.selectedDateMillis)
                    val nuevaEnd = HorarioUtils.millisToLocalDate(endDate)
                    if (nuevaEnd != null) {
                        diasPlanificados = diasPlanificados.filter { day ->
                            !day.isBefore(startLocalDate) && !day.isAfter(nuevaEnd)
                        }.toSet()
                    }
                    showEndDatePicker = false
                }) { Text(stringResource(R.string.crear_solicitud_aceptar)) }
            },
            dismissButton = {
                TextButton(onClick = { showEndDatePicker = false }) { Text(stringResource(R.string.crear_solicitud_cancelar)) }
            }
        ) { DatePicker(state = endDateState) }
    }

    if (showStartTimePicker) {
        val (h, m) = startHourStr.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 9) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        LaunchedEffect(Unit) {
            android.app.TimePickerDialog(
                context,
                { _, hourOfDay, minute ->
                    startHourStr = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                    showStartTimePicker = false
                },
                h, m, true
            ).apply {
                setOnCancelListener { showStartTimePicker = false }
                setOnDismissListener { showStartTimePicker = false }
            }.show()
        }
    }

    if (showEndTimePicker) {
        val (h, m) = endHourStr.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 18) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        LaunchedEffect(Unit) {
            android.app.TimePickerDialog(
                context,
                { _, hourOfDay, minute ->
                    endHourStr = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                    showEndTimePicker = false
                },
                h, m, true
            ).apply {
                setOnCancelListener { showEndTimePicker = false }
                setOnDismissListener { showEndTimePicker = false }
            }.show()
        }
    }

    val hoursStr = remember(startHourStr, endHourStr) { HorarioUtils.formatearHorarioStr(startHourStr, endHourStr) }
    val horasPorTurno = remember(startHourStr, endHourStr) { HorarioUtils.calcularHorasTurno(startHourStr, endHourStr) }
    val horarioTurnoValido = remember(startHourStr, endHourStr) { HorarioUtils.esHorarioTurnoValido(startHourStr, endHourStr) }
    val selectedPeriods = remember(startHourStr, endHourStr) { HorarioUtils.detectarPeriodos(startHourStr, endHourStr) }
    val patronActual = remember(diasSemanaPatron, startHourStr, endHourStr) {
        PatronSemanal(diasSemana = diasSemanaPatron.distinct().sorted(), horaEntrada = startHourStr, horaSalida = endHourStr)
    }

    // Feriados detectados relevantes al plan
    val feriadosDetectados = remember(tipoDuracion, startLocalDate, endLocalDate, diasPlanificados, diasSemanaPatron) {
        if (tipoDuracion == TipoDuracion.TEMPORAL_CORTO) {
            diasPlanificados.mapNotNull { HorarioUtils.getFeriadoInfo(it) }.sortedBy { it.fecha }
        } else {
            val limite = endLocalDate?.takeIf { !it.isAfter(startLocalDate.plusDays(60)) } ?: startLocalDate.plusDays(60)
            HorarioUtils.obtenerFeriadosEnRango(startLocalDate, limite)
                .filter { it.fecha.dayOfWeek.value in diasSemanaPatron }
        }
    }

    // Asegurar configuración por defecto para feriados irrenunciables (NO_TRABAJA)
    LaunchedEffect(feriadosDetectados) {
        val updated = configuracionFeriados.toMutableMap()
        var changed = false
        feriadosDetectados.forEach { f ->
            val key = f.fecha.toString()
            if (key !in updated) {
                updated[key] = FeriadoConfig(
                    fecha = key,
                    nombre = f.nombre,
                    esIrrenunciable = f.irrenunciable,
                    estadoAtencion = if (f.irrenunciable) EstadoAtencionFeriado.NO_TRABAJA.name
                    else EstadoAtencionFeriado.TRABAJA_HORARIO_NORMAL.name
                )
                changed = true
            }
        }
        if (changed) configuracionFeriados = updated
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(CuidaleThemeExtras.screenBackground),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (requestId == null) stringResource(R.string.crear_solicitud_crear_solicitud) else stringResource(R.string.crear_solicitud_editar_solicitud),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = when (currentStep) {
                                1 -> "Paso 1 de 3 · Modalidad y período"
                                2 -> "Paso 2 de 3 · Horario, agenda y feriados"
                                else -> "Paso 3 de 3 · Tarifa, pago y resumen"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (currentStep > 1 && !isSaving) currentStep-- else onNavigateBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.crear_solicitud_volver))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        if (isLoadingExisting) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (val fs = fichaState) {
                    is FichaState.Loading -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    is FichaState.View -> {
                        val patientName = fs.data["nombre_completo"]?.toString() ?: stringResource(R.string.crear_solicitud_mi_paciente)
                        val patientPhoto = (fs.data["fotos"] as? List<*>)?.firstOrNull()?.toString()
                            ?: fs.data["fotoUrl"]?.toString()
                            ?: ""

                        // Encabezado del paciente / cuidador dirigido
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = CuidaleThemeExtras.requestSurface,
                            border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.size(46.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    if (patientPhoto.isNotBlank()) {
                                        AsyncImage(
                                            model = patientPhoto,
                                            contentDescription = null,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Icon(Icons.Default.Person, null, modifier = Modifier.padding(10.dp), tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.crear_solicitud_solicitud_para, patientName),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (cuidadorUid != null && cuidadorNombre.isNotBlank()) {
                                        Text(
                                            text = "Dirigida a: $cuidadorNombre",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    } else {
                                        Text(
                                            text = "Publicación abierta para cuidadores postulantes",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Barra de progreso de Cuidale
                        CuidaleStepProgressBar(
                            steps = listOf("Modalidad", "Agenda", "Pago y Resumen"),
                            currentStepIndex = currentStep - 1
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        when (currentStep) {
                            // =========================================================================
                            // PASO 1: MODALIDAD DE CONTRATACIÓN Y FECHAS
                            // =========================================================================
                            1 -> {
                                val plantillas by viewModel.plantillasSolicitud.collectAsState()
                                var showPlantillasDialog by remember { mutableStateOf(false) }

                                if (plantillas.isNotEmpty()) {
                                    OutlinedCard(
                                        onClick = { showPlantillasDialog = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.outlinedCardColors(
                                            containerColor = CuidaleThemeExtras.requestSurface
                                        )
                                    ) {
                                        Row(
                                            Modifier.padding(16.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ) {
                                                Icon(Icons.Default.ContentCopy, null, Modifier.padding(10.dp))
                                            }
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text("Usar una solicitud anterior", style = MaterialTheme.typography.titleSmall)
                                                val aplicada = plantillaAplicada
                                                Text(
                                                    if (aplicada == null) {
                                                        "Elige una configuración guardada y revísala antes de cargarla."
                                                    } else {
                                                        "Cargada: ${nombrePlantilla(aplicada)}"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(16.dp))
                                }

                                if (showPlantillasDialog) {
                                    SelectorSolicitudAnterior(
                                        plantillas = plantillas,
                                        idAplicada = plantillaAplicada?.id,
                                        onCerrar = { showPlantillasDialog = false },
                                        onCargar = { plantilla ->
                                            val modalidad = if (plantilla.esIndefinido) TipoDuracion.INDEFINIDO
                                                else TipoDuracion.fromString(plantilla.tipoDuracion)
                                            if (tipoDuracion != modalidad) diasPlanificados = emptySet()
                                            tipoDuracion = modalidad
                                            if (modalidad == TipoDuracion.INDEFINIDO) endDate = null
                                            val (entrada, salida) = HorarioUtils.extraerHorasDeHorarioStr(plantilla.horarioStr)
                                            startHourStr = plantilla.patronSemanal?.horaEntrada?.ifBlank { entrada } ?: entrada
                                            endHourStr = plantilla.patronSemanal?.horaSalida?.ifBlank { salida } ?: salida
                                            diasSemanaPatron = plantilla.patronSemanal?.diasSemana
                                                ?.takeIf { it.isNotEmpty() } ?: listOf(1, 2, 3, 4, 5)
                                            frecuenciaPago = FrecuenciaPago.fromString(plantilla.frecuenciaPago)
                                            exigirFotoTareas = plantilla.exigirFotoTareas
                                            configuracionFeriados = configuracionFeriados + plantilla.configuracionFeriados.filterKeys { clave ->
                                                val fecha = runCatching { LocalDate.parse(clave) }.getOrNull()
                                                fecha != null && !fecha.isBefore(startLocalDate) &&
                                                    (modalidad == TipoDuracion.INDEFINIDO || endLocalDate?.let { !fecha.isAfter(it) } != false)
                                            }
                                            plantillaAplicada = plantilla
                                            showPlantillasDialog = false
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Configuración cargada. Revisa las fechas y la agenda.")
                                            }
                                        }
                                    )
                                }


                                InputFieldLabel("1. ¿Qué modalidad de servicio necesitas?", modifier = Modifier.fillMaxWidth())

                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ModalidadServicioCard(
                                        title = "Eventual / Corto plazo",
                                        badge = "<\u00A01\u00A0mes",
                                        description = "Marca los días puntuales que necesitas en el calendario. Ideal para reemplazos o apoyos breves.",
                                        icon = Icons.Default.Today,
                                        selected = tipoDuracion == TipoDuracion.TEMPORAL_CORTO,
                                        onClick = {
                                            tipoDuracion = TipoDuracion.TEMPORAL_CORTO
                                        }
                                    )
                                    ModalidadServicioCard(
                                        title = "Plazo fijo / Largo plazo",
                                        badge = "≥\u00A01\u00A0mes",
                                        description = "Define un patrón semanal recurrente (ej. Lun, Mié, Vie) hasta una fecha límite.",
                                        icon = Icons.Default.DateRange,
                                        selected = tipoDuracion == TipoDuracion.PLAZO_FIJO,
                                        onClick = {
                                            tipoDuracion = TipoDuracion.PLAZO_FIJO
                                            if (frecuenciaPago == FrecuenciaPago.PAGO_TOTAL) {
                                                frecuenciaPago = FrecuenciaPago.SEMANAL
                                            }
                                            if (endLocalDate == null || HorarioUtils.esRangoCortoMenorUnMes(startLocalDate, endLocalDate)) {
                                                val suggestedEnd = startLocalDate.plusMonths(3)
                                                endDate = suggestedEnd.atStartOfDay(HorarioUtils.ZONA_CHILE).toInstant().toEpochMilli()
                                            }
                                        }
                                    )
                                    ModalidadServicioCard(
                                        title = "Indefinido",
                                        badge = "Continuo",
                                        description = "Patrón semanal recurrente sin fecha de término, con ciclos de pago acordados.",
                                        icon = Icons.Default.AllInclusive,
                                        selected = tipoDuracion == TipoDuracion.INDEFINIDO,
                                        onClick = {
                                            tipoDuracion = TipoDuracion.INDEFINIDO
                                            endDate = null
                                            if (frecuenciaPago == FrecuenciaPago.PAGO_TOTAL) {
                                                frecuenciaPago = FrecuenciaPago.MENSUAL
                                            }
                                        }
                                    )
                                }

                                Spacer(modifier = Modifier.height(20.dp))
                                InputFieldLabel("2. Período del servicio", modifier = Modifier.fillMaxWidth())

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedCard(
                                        onClick = { showStartDatePicker = true },
                                        modifier = Modifier.weight(1f),
                                        colors = CardDefaults.outlinedCardColors(containerColor = customColors.inputBackground),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Column(Modifier.padding(14.dp)) {
                                            Text("Fecha de inicio", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Spacer(Modifier.height(4.dp))
                                            Text(DateUtils.formatDate(startDate), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                        }
                                    }

                                    val finDisabled = tipoDuracion == TipoDuracion.INDEFINIDO
                                    OutlinedCard(
                                        onClick = { if (!finDisabled) showEndDatePicker = true },
                                        modifier = Modifier.weight(1f),
                                        colors = CardDefaults.outlinedCardColors(
                                            containerColor = if (finDisabled) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f) else customColors.inputBackground
                                        ),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Column(Modifier.padding(14.dp)) {
                                            Text(
                                                text = when (tipoDuracion) {
                                                    TipoDuracion.INDEFINIDO -> "Término (No aplica)"
                                                    TipoDuracion.PLAZO_FIJO -> "Fecha tope"
                                                    TipoDuracion.TEMPORAL_CORTO -> "Fecha de término"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (finDisabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = if (finDisabled) "Sin fecha límite" else DateUtils.formatDate(endDate),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (finDisabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }

                                // Validación inteligente < 1 mes vs >= 1 mes
                                val rangoInvalidoCorto = tipoDuracion == TipoDuracion.TEMPORAL_CORTO &&
                                    endLocalDate != null && !HorarioUtils.esRangoCortoMenorUnMes(startLocalDate, endLocalDate)
                                val rangoInvalidoLargo = tipoDuracion == TipoDuracion.PLAZO_FIJO &&
                                    endLocalDate != null && HorarioUtils.esRangoCortoMenorUnMes(startLocalDate, endLocalDate)

                                AnimatedVisibility(visible = rangoInvalidoCorto) {
                                    Surface(
                                        color = customColors.warningContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                                    ) {
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                "El rango elegido dura 1 mes o más. Para contratos largos es más cómodo usar un Patrón Semanal en Plazo Fijo.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            FilledTonalButton(onClick = {
                                                tipoDuracion = TipoDuracion.PLAZO_FIJO
                                                if (frecuenciaPago == FrecuenciaPago.PAGO_TOTAL) frecuenciaPago = FrecuenciaPago.SEMANAL
                                            }) {
                                                Text("Cambiar a Plazo Fijo (Patrón Semanal)")
                                            }
                                        }
                                    }
                                }

                                AnimatedVisibility(visible = rangoInvalidoLargo) {
                                    Surface(
                                        color = customColors.warningContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                                    ) {
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                "El rango dura menos de 1 mes. Para servicios breves se seleccionan días específicos en Eventual / Corto plazo.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            FilledTonalButton(onClick = {
                                                tipoDuracion = TipoDuracion.TEMPORAL_CORTO
                                            }) {
                                                Text("Cambiar a Eventual / Corto plazo")
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(24.dp))

                                val step1Valid = startDate != null &&
                                    (tipoDuracion == TipoDuracion.INDEFINIDO || endDate != null) &&
                                    !rangoInvalidoCorto && !rangoInvalidoLargo

                                if (!step1Valid && !rangoInvalidoCorto && !rangoInvalidoLargo) {
                                    Text(
                                        text = "Selecciona la fecha de término para continuar.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                    )
                                }

                                HardShadowButton(
                                    text = "Continuar a Agenda",
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    enabled = step1Valid,
                                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                                    onClick = { currentStep = 2 }
                                )
                            }

                            // =========================================================================
                            // PASO 2: HORARIO, DÍAS/PATRÓN Y FERIADOS DE CHILE
                            // =========================================================================
                            2 -> {
                                // Horario del turno
                                HardShadowPanel(
                                    backgroundColor = CuidaleThemeExtras.requestSurface,
                                    shadowColor = Color.Transparent
                                ) {
                                    InputFieldLabel(stringResource(R.string.crear_solicitud_horario_servicio))
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        OutlinedCard(
                                            onClick = { showStartTimePicker = true },
                                            modifier = Modifier.weight(1f),
                                            colors = CardDefaults.outlinedCardColors(containerColor = customColors.inputBackground),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Column(Modifier.padding(12.dp)) {
                                                Text(stringResource(R.string.crear_solicitud_desde), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(startHourStr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                            }
                                        }
                                        OutlinedCard(
                                            onClick = { showEndTimePicker = true },
                                            modifier = Modifier.weight(1f),
                                            colors = CardDefaults.outlinedCardColors(containerColor = customColors.inputBackground),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Column(Modifier.padding(12.dp)) {
                                                Text(stringResource(R.string.crear_solicitud_hasta), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(endHourStr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "$hoursStr · ${MontoUtils.formatHoras(horasPorTurno)} h/turno",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (horarioTurnoValido) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            selectedPeriods.forEach { periodo ->
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = MaterialTheme.colorScheme.primaryContainer
                                                ) {
                                                    Text(
                                                        text = periodLabel(periodo),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (!horarioTurnoValido) {
                                        Text(
                                            text = "La hora de salida debe ser posterior a la de entrada (turno de al menos 1 hora dentro del mismo día).",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                if (tipoDuracion == TipoDuracion.TEMPORAL_CORTO) {
                                    // Selección puntual en calendario (< 1 mes)
                                    HardShadowPanel(
                                        backgroundColor = CuidaleThemeExtras.requestSurface,
                                        shadowColor = Color.Transparent
                                    ) {
                                        Text(
                                            "Selecciona los días exactos a trabajar",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "Mínimo 1 día libre por semana (máx. 6 días laborales por semana).",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))

                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            AssistChip(
                                                onClick = {
                                                    val fin = endLocalDate ?: startLocalDate.plusDays(14)
                                                    val diasHabiles = (0..ChronoUnit.DAYS.between(startLocalDate, fin).toInt().coerceAtMost(29))
                                                        .map { startLocalDate.plusDays(it.toLong()) }
                                                        .filter { it.dayOfWeek.value in 1..5 && HorarioUtils.getFeriadoInfo(it)?.irrenunciable != true }
                                                        .take(30)
                                                        .toSet()
                                                    diasPlanificados = diasHabiles
                                                },
                                                label = { Text("Lun a Vie del rango") },
                                                leadingIcon = { Icon(Icons.Default.Bolt, null, Modifier.size(16.dp)) }
                                            )
                                            if (diasPlanificados.isNotEmpty()) {
                                                AssistChip(
                                                    onClick = { diasPlanificados = emptySet() },
                                                    label = { Text("Limpiar") },
                                                    leadingIcon = { Icon(Icons.Default.Clear, null, Modifier.size(16.dp)) }
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(8.dp))
                                        CalendarioLeyenda()
                                        Spacer(modifier = Modifier.height(10.dp))

                                        CalendarioPlan(
                                            referencia = mesPlanificado.atDay(1),
                                            semanal = false,
                                            primeraFecha = maxOf(startLocalDate, hoy),
                                            vigencia = com.example.cuidaleapp.utils.VigenciaContrato(startLocalDate, endLocalDate),
                                            seleccion = diasPlanificados,
                                            onMover = { delta ->
                                                val nuevoMes = mesPlanificado.plusMonths(delta)
                                                val sMonth = YearMonth.from(startLocalDate)
                                                val currentMonth = YearMonth.from(hoy)
                                                val minMonth = if (sMonth.isAfter(currentMonth)) sMonth else currentMonth
                                                val eMonth = endLocalDate?.let { YearMonth.from(it) }
                                                if (delta > 0) {
                                                    if (eMonth == null || !nuevoMes.isAfter(eMonth)) {
                                                        mesPlanificado = nuevoMes
                                                    }
                                                } else {
                                                    if (!nuevoMes.isBefore(minMonth)) {
                                                        mesPlanificado = nuevoMes
                                                    }
                                                }
                                            },
                                            onDia = { dia ->
                                                if (!dia.isBefore(hoy)) {
                                                    val inRange = !dia.isBefore(startLocalDate) && (endLocalDate == null || !dia.isAfter(endLocalDate))
                                                    if (inRange) {
                                                        if (dia in diasPlanificados) {
                                                            diasPlanificados = diasPlanificados - dia
                                                        } else {
                                                            val lunes = dia.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                                                            val domingo = dia.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                                                            val diasEnSemana = diasPlanificados.count { d -> !d.isBefore(lunes) && !d.isAfter(domingo) }
                                                            if (diasEnSemana >= 6) {
                                                                scope.launch { snackbarHostState.showSnackbar("Debe haber al menos 1 día libre por semana (máximo 6 días de trabajo).") }
                                                            } else if (diasPlanificados.size >= 30) {
                                                                scope.launch { snackbarHostState.showSnackbar("Para más de 30 días usa la modalidad Plazo Fijo.") }
                                                            } else {
                                                                diasPlanificados = diasPlanificados + dia
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                            habilitado = { dia ->
                                                !dia.isBefore(hoy) && !dia.isBefore(startLocalDate) && (endLocalDate == null || !dia.isAfter(endLocalDate))
                                            },
                                            configuracionFeriados = configuracionFeriados
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = "${diasPlanificados.size} día(s) seleccionado(s)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                } else {
                                    // Patrón Semanal Recurrente (PLAZO_FIJO o INDEFINIDO)
                                    HardShadowPanel(
                                        backgroundColor = CuidaleThemeExtras.requestSurface,
                                        shadowColor = Color.Transparent
                                    ) {
                                        Text(
                                            "Patrón Semanal de Trabajo",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "Tú eliges los días de trabajo según lo que necesites: puedes usar una plantilla o marcar cualquier combinación de lunes a domingo, con un máximo de 6 días por semana (1 día de descanso obligatorio). Los turnos se proyectan automáticamente.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))

                                        PresetsPatronRow(
                                            diasActuales = diasSemanaPatron,
                                            onSelectPreset = { dias -> diasSemanaPatron = dias }
                                        )

                                        Spacer(modifier = Modifier.height(12.dp))

                                        DiaSemanaSelector(
                                            diasSeleccionados = diasSemanaPatron,
                                            onToggleDia = { d ->
                                                diasSemanaPatron = if (d in diasSemanaPatron) {
                                                    diasSemanaPatron - d
                                                } else {
                                                    (diasSemanaPatron + d).sorted()
                                                }
                                            },
                                            onMaxDiasAlcanzado = {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Por descanso semanal obligatorio, máximo 6 días laborales por semana.")
                                                }
                                            }
                                        )

                                        if (diasSemanaPatron.isNotEmpty() && horasPorTurno >= 1.0) {
                                            val (hSem, hMes, _) = HorarioUtils.estimacionMensualPatron(patronActual, 0L)
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(Icons.Default.Schedule, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                    Text(
                                                        text = "${diasSemanaPatron.size} días/sem (${MontoUtils.formatHoras(hSem)} hrs/sem) · ~${MontoUtils.formatHoras(hMes)} hrs/mes",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(12.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Vista previa del calendario", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                            TextButton(onClick = { mostrarCalendarioPreview = !mostrarCalendarioPreview }) {
                                                Text(if (mostrarCalendarioPreview) "Ocultar" else "Ver calendario")
                                            }
                                        }

                                        AnimatedVisibility(visible = mostrarCalendarioPreview) {
                                            val inicioMes = mesPlanificado.atDay(1)
                                            val finMes = mesPlanificado.atEndOfMonth()
                                            val proyectadosMes = remember(tipoDuracion, startLocalDate, endLocalDate, patronActual, configuracionFeriados, mesPlanificado) {
                                                HorarioUtils.proyectarTurnosPreview(
                                                    tipo = tipoDuracion,
                                                    inicioContrato = startLocalDate,
                                                    finContrato = endLocalDate,
                                                    diasPuntuales = emptySet(),
                                                    patronBase = patronActual,
                                                    configuracionFeriados = configuracionFeriados,
                                                    horarioEntradaFallback = startHourStr,
                                                    horarioSalidaFallback = endHourStr,
                                                    desde = inicioMes,
                                                    hasta = finMes
                                                )
                                            }
                                            val seleccionPreview = proyectadosMes.filter { it.esLaborable }.map { it.fecha }.toSet()
                                            val bloqueadosPreview = proyectadosMes.filter { !it.esLaborable }.map { it.fecha }.toSet()

                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                CalendarioLeyenda()
                                                CalendarioPlan(
                                                    referencia = inicioMes,
                                                    semanal = false,
                                                    primeraFecha = startLocalDate,
                                                    vigencia = com.example.cuidaleapp.utils.VigenciaContrato(startLocalDate, endLocalDate),
                                                    seleccion = seleccionPreview,
                                                    diasCancelados = bloqueadosPreview,
                                                    onMover = { delta ->
                                                        val nuevoMes = mesPlanificado.plusMonths(delta)
                                                        val sMonth = YearMonth.from(startLocalDate)
                                                        val eMonth = endLocalDate?.let { YearMonth.from(it) }
                                                        val afterStart = !nuevoMes.isBefore(sMonth)
                                                        val beforeEnd = eMonth == null || !nuevoMes.isAfter(eMonth)
                                                        if (afterStart && beforeEnd) mesPlanificado = nuevoMes
                                                    },
                                                    onDia = {},
                                                    habilitado = { false }
                                                )
                                            }
                                        }
                                    }
                                }

                                // Feriados detectados en Chile
                                if (feriadosDetectados.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(16.dp))
                                    InputFieldLabel("Feriados en Chile detectados (${feriadosDetectados.size})", modifier = Modifier.fillMaxWidth())
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        feriadosDetectados.forEach { feriado ->
                                            val key = feriado.fecha.toString()
                                            FeriadoConfigCard(
                                                feriado = feriado,
                                                config = configuracionFeriados[key],
                                                puedeEditar = true,
                                                onConfigChange = { nuevaCfg ->
                                                    configuracionFeriados = configuracionFeriados + (key to nuevaCfg)
                                                }
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(24.dp))

                                val agendaValida = if (tipoDuracion == TipoDuracion.TEMPORAL_CORTO) {
                                    diasPlanificados.isNotEmpty() && HorarioUtils.semanasConMasDe6Dias(diasPlanificados).isEmpty()
                                } else {
                                    HorarioUtils.validarPatronMax6Dias(diasSemanaPatron)
                                }
                                val step2Valid = agendaValida && horarioTurnoValido

                                if (!step2Valid) {
                                    Text(
                                        text = when {
                                            !horarioTurnoValido -> "Revisa el horario: la salida debe ser posterior a la entrada."
                                            tipoDuracion == TipoDuracion.TEMPORAL_CORTO -> "Selecciona al menos 1 día de trabajo en el calendario."
                                            else -> "Selecciona al menos 1 día de la semana en el patrón."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                    )
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedButton(
                                        modifier = Modifier.weight(1f).height(46.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = { currentStep = 1 }
                                    ) {
                                        Text("Anterior")
                                    }
                                    HardShadowButton(
                                        modifier = Modifier.weight(1f).height(46.dp),
                                        text = "Siguiente",
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                        enabled = step2Valid,
                                        onClick = { currentStep = 3 }
                                    )
                                }
                            }

                            // =========================================================================
                            // PASO 3: TARIFA, ACUERDO DE PAGO Y RESUMEN EJECUTIVO
                            // =========================================================================
                            else -> {
                                HardShadowPanel(
                                    backgroundColor = CuidaleThemeExtras.requestSurface,
                                    shadowColor = Color.Transparent
                                ) {
                                    InputFieldLabel(stringResource(R.string.crear_solicitud_valor_hora))
                                    OutlinedTextField(
                                        value = tarifaTextFieldValue,
                                        onValueChange = { newValue ->
                                            val digits = newValue.text.filter { c -> c.isDigit() }
                                            val longVal = digits.toLongOrNull() ?: 0L
                                            if (longVal <= 100_000L) { // No extreme limits (max 100,000 CLP/h)
                                                val formatted = if (digits.isNotEmpty()) {
                                                    longVal.toString().reversed().chunked(3).joinToString(".").reversed()
                                                } else {
                                                    ""
                                                }
                                                val cursorIndex = newValue.selection.end
                                                val digitsBeforeCursor = newValue.text.take(cursorIndex).count { it.isDigit() }

                                                var newCursor = formatted.length
                                                if (digitsBeforeCursor < digits.length) {
                                                    var countedDigits = 0
                                                    for (i in formatted.indices) {
                                                        if (formatted[i].isDigit()) {
                                                            countedDigits++
                                                            if (countedDigits == digitsBeforeCursor) {
                                                                newCursor = i + 1
                                                                break
                                                            }
                                                        }
                                                    }
                                                }
                                                tarifaTextFieldValue = if (formatted == newValue.text) newValue
                                                else TextFieldValue(formatted, TextRange(newCursor.coerceIn(0, formatted.length)))
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        textStyle = LocalTextStyle.current.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        placeholder = {
                                            Text(
                                                text = stringResource(R.string.crear_solicitud_valor_hora_placeholder),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Default.AttachMoney, null, tint = MaterialTheme.colorScheme.primary) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = customColors.inputBackground,
                                            unfocusedContainerColor = customColors.inputBackground,
                                            disabledContainerColor = customColors.inputBackground,
                                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                        )
                                    )
                                    if (cuidadorUid != null && valorReferencial > 0L) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = stringResource(R.string.crear_solicitud_valor_referencial_hint, MontoUtils.formatClp(valorReferencial)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                val opcionesPrueba = remember(
                                    tipoDuracion, startLocalDate, endLocalDate, diasPlanificados,
                                    patronActual, configuracionFeriados, horarioTurnoValido
                                ) {
                                    val duracionContratoDias = endLocalDate?.let {
                                        ChronoUnit.DAYS.between(startLocalDate, it) + 1
                                    }
                                    val ventanaMaxima = PeriodoPrueba.ventanas.maxOf { it.second }
                                    val ultimoDia = endLocalDate ?: startLocalDate.plusDays(ventanaMaxima - 1L)
                                    val fechasConTurno = if (horarioTurnoValido && !ultimoDia.isBefore(startLocalDate)) {
                                        HorarioUtils.proyectarTurnosPreview(
                                            tipo = tipoDuracion,
                                            inicioContrato = startLocalDate,
                                            finContrato = endLocalDate,
                                            diasPuntuales = diasPlanificados,
                                            patronBase = patronActual,
                                            configuracionFeriados = configuracionFeriados,
                                            horarioEntradaFallback = patronActual.horaEntrada,
                                            horarioSalidaFallback = patronActual.horaSalida,
                                            desde = startLocalDate,
                                            hasta = ultimoDia
                                        ).filter { it.esLaborable && it.horas > 0 }.map { it.fecha }
                                    } else emptyList()
                                    PeriodoPrueba.calcularOpciones(
                                        contarTurnos = { dias ->
                                            val limite = startLocalDate.plusDays(dias.toLong())
                                            fechasConTurno.count { it.isBefore(limite) }
                                        },
                                        turnosContrato = fechasConTurno.size,
                                        duracionContratoDias = duracionContratoDias
                                    )
                                }
                                val opcionPrueba = opcionesPrueba.firstOrNull { it.etiqueta == pruebaEtiqueta && it.valida }
                                    ?: opcionesPrueba.firstOrNull { it.valida }
                                val pruebaConfigurada = opcionPrueba?.takeIf { pruebaActiva }?.let {
                                    com.example.cuidaleapp.models.PeriodoPruebaConfig(true, "turnos", it.turnos, it.etiqueta)
                                }
                                HardShadowPanel(
                                    backgroundColor = CuidaleThemeExtras.requestSurface,
                                    shadowColor = Color.Transparent
                                ) {
                                    com.example.cuidaleapp.ui.components.PeriodoPruebaSelector(
                                        activo = pruebaConfigurada != null,
                                        etiqueta = opcionPrueba?.etiqueta.orEmpty(),
                                        opciones = opcionesPrueba,
                                        onChange = { activo, opcion ->
                                            pruebaActiva = activo && opcion != null
                                            if (opcion != null) pruebaEtiqueta = opcion.etiqueta
                                        }
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                HardShadowPanel(
                                    backgroundColor = CuidaleThemeExtras.requestSurface,
                                    shadowColor = Color.Transparent
                                ) {
                                    InputFieldLabel("Frecuencia de pago sugerida")
                                    Text(
                                        text = "Se propondrá al cuidador para acordarla de mutuo acuerdo.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    FrecuenciaPagoSelector(
                                        tipoDuracion = tipoDuracion,
                                        seleccionada = frecuenciaPago,
                                        onSelect = { frecuenciaPago = it },
                                        inicio = startLocalDate,
                                        fin = endLocalDate
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                // Opción de fotografía en tareas
                                Surface(
                                    color = CuidaleThemeExtras.requestSurface,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(Icons.Default.CameraAlt, null, tint = MaterialTheme.colorScheme.primary)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                stringResource(R.string.crear_solicitud_pedir_foto),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                stringResource(R.string.crear_solicitud_recomendado),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(checked = exigirFotoTareas, onCheckedChange = { exigirFotoTareas = it })
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                // RESUMEN EJECUTIVO FINAL
                                val tarifa = MontoUtils.parseMonto(tarifaStr) ?: 0L
                                val tarifaValida = MontoUtils.validarTarifaHora(tarifa) && tarifa <= 100_000L
                                // Una solicitud dirigida siempre es una propuesta: el cuidador debe aceptarla.
                                val esNegociacion = requestId == null && cuidadorUid != null && tarifaValida && tarifa > 0L

                                HardShadowPanel(
                                    backgroundColor = MaterialTheme.colorScheme.surface,
                                    shadowColor = CuidaleThemeExtras.shadows.hardShadowPrimary.copy(alpha = 0.25f)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Default.Summarize, null, tint = MaterialTheme.colorScheme.primary)
                                        Text("Resumen de tu contratación", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                                    Spacer(Modifier.height(10.dp))

                                    ResumenFinancieroRow("Modalidad", HorarioUtils.labelTipoDuracion(tipoDuracion.name))
                                    ResumenFinancieroRow(
                                        "Período",
                                        if (tipoDuracion == TipoDuracion.INDEFINIDO) "Desde ${DateUtils.formatDate(startDate)} (Indefinido)"
                                        else "${DateUtils.formatDate(startDate)} al ${DateUtils.formatDate(endDate)}"
                                    )
                                    ResumenFinancieroRow("Horario por turno", "$hoursStr (${MontoUtils.formatHoras(horasPorTurno)} h)")
                                    ResumenFinancieroRow("Frecuencia de pago", HorarioUtils.labelFrecuenciaPago(frecuenciaPago.name))
                                    if (pruebaConfigurada != null) {
                                        ResumenFinancieroRow(
                                            "Período de prueba",
                                            PeriodoPrueba.duracion(pruebaConfigurada.etiqueta, pruebaConfigurada.cantidad)
                                        )
                                    }

                                    if (tipoDuracion == TipoDuracion.TEMPORAL_CORTO) {
                                        val diasEfectivos = HorarioUtils.generarDiasPlanificadosIniciales(
                                            tipo = tipoDuracion,
                                            inicio = startLocalDate,
                                            fin = endLocalDate,
                                            diasPuntuales = diasPlanificados,
                                            patron = null,
                                            configuracionFeriados = configuracionFeriados
                                        ).size
                                        val totalHoras = diasEfectivos * horasPorTurno
                                        val costoTotal = Math.round(totalHoras * tarifa)
                                        ResumenFinancieroRow("Turnos efectivos", "$diasEfectivos día(s) (${MontoUtils.formatHoras(totalHoras)} hrs totales)")
                                        if (tarifaValida) {
                                            ResumenFinancieroRow("Valor por turno", MontoUtils.formatClp(Math.round(horasPorTurno * tarifa)))
                                            ResumenFinancieroRow("Total estimado del período", MontoUtils.formatClp(costoTotal), highlight = true)
                                        }
                                    } else {
                                        val (hSem, hMes, montoMes) = HorarioUtils.estimacionMensualPatron(patronActual, tarifa)
                                        val montoSem = Math.round(hSem * tarifa)
                                        ResumenFinancieroRow("Patrón semanal", "${HorarioUtils.formatDiasSemana(diasSemanaPatron)} (${MontoUtils.formatHoras(hSem)} h/sem)")
                                        if (tarifaValida) {
                                            ResumenFinancieroRow("Valor por turno", MontoUtils.formatClp(Math.round(horasPorTurno * tarifa)))
                                            ResumenFinancieroRow("Estimado semanal", MontoUtils.formatClp(montoSem))
                                            ResumenFinancieroRow("Estimado mensual (~${MontoUtils.formatHoras(hMes)} h)", MontoUtils.formatClp(montoMes), highlight = true)
                                        }
                                    }

                                    if (esNegociacion) {
                                        Spacer(Modifier.height(8.dp))
                                        Surface(
                                            color = customColors.warningContainer,
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                if (tarifa != valorReferencial) "Tu tarifa difiere del valor referencial. Se enviará como propuesta al chat del cuidador y él deberá aceptarla."
                                                else "Se enviará como propuesta al chat del cuidador. El contrato comienza cuando él la acepte.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(20.dp))

                                if (!tarifaValida) {
                                    Text(
                                        text = "Ingresa un valor por hora válido (mayor a $0).",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                    )
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedButton(
                                        modifier = Modifier.weight(1f).height(48.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        enabled = !isSaving,
                                        onClick = { currentStep = 2 }
                                    ) {
                                        Text("Anterior")
                                    }
                                    HardShadowButton(
                                        modifier = Modifier.weight(1f).height(48.dp),
                                        text = when {
                                            isSaving -> stringResource(R.string.crear_solicitud_procesando)
                                            requestId != null -> stringResource(R.string.crear_solicitud_guardar_cambios)
                                            esNegociacion -> "Enviar propuesta"
                                            else -> stringResource(R.string.crear_solicitud_crear_solicitud)
                                        },
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                        enabled = tarifaValida && !isSaving,
                                        isLoading = isSaving,
                                        onClick = {
                                            isSaving = true
                                            val patronFinal = if (tipoDuracion == TipoDuracion.TEMPORAL_CORTO) null else patronActual
                                            val diasFinales = HorarioUtils.generarDiasPlanificadosIniciales(
                                                tipo = tipoDuracion,
                                                inicio = startLocalDate,
                                                fin = endLocalDate,
                                                diasPuntuales = diasPlanificados,
                                                patron = patronFinal,
                                                configuracionFeriados = configuracionFeriados
                                            )
                                            val esIndefinidoFinal = tipoDuracion == TipoDuracion.INDEFINIDO
                                            val fechaFinTs = if (esIndefinidoFinal) null else endDate?.let { Timestamp(Date(it)) }

                                            if (requestId == null) {
                                                viewModel.crearSolicitud(
                                                    pacienteFichaId = FirebaseAuth.getInstance().currentUser?.uid ?: "",
                                                    nombrePaciente = patientName,
                                                    fotoPaciente = patientPhoto,
                                                    fechaInicio = startDate?.let { Timestamp(Date(it)) },
                                                    fechaFin = fechaFinTs,
                                                    esIndefinido = esIndefinidoFinal,
                                                    horarioStr = hoursStr,
                                                    periodos = selectedPeriods,
                                                    exigirFotoTareas = exigirFotoTareas,
                                                    tarifaHora = tarifa,
                                                    cuidadorUid = cuidadorUid,
                                                    cuidadorNombre = cuidadorNombre,
                                                    cuidadorFoto = cuidadorFoto,
                                                    tarifaHoraReferencia = if (valorReferencial > 0L) valorReferencial else null,
                                                    estadoAcuerdo = if (esNegociacion) "negociando" else "acordado",
                                                    propuestaPrecio = if (esNegociacion) tarifa else null,
                                                    diasPlanificados = diasFinales,
                                                    tipoDuracion = tipoDuracion.name,
                                                    patronSemanal = patronFinal,
                                                    frecuenciaPago = frecuenciaPago.name,
                                                    configuracionFeriados = configuracionFeriados,
                                                    periodoPrueba = pruebaConfigurada,
                                                    onSuccess = {
                                                        isSaving = false
                                                        onSaved()
                                                    },
                                                    onError = { error ->
                                                        isSaving = false
                                                        scope.launch { snackbarHostState.showSnackbar(ErrorMessages.get(context, error)) }
                                                    }
                                                )
                                            } else {
                                                viewModel.actualizarSolicitud(
                                                    requestId = requestId,
                                                    horarioStr = hoursStr,
                                                    periodos = selectedPeriods,
                                                    esIndefinido = esIndefinidoFinal,
                                                    fechaInicio = startDate?.let { Timestamp(Date(it)) },
                                                    fechaFin = fechaFinTs,
                                                    exigirFotoTareas = exigirFotoTareas,
                                                    tarifaHora = tarifa,
                                                    diasPlanificados = diasFinales,
                                                    tipoDuracion = tipoDuracion.name,
                                                    patronSemanal = patronFinal,
                                                    frecuenciaPago = frecuenciaPago.name,
                                                    configuracionFeriados = configuracionFeriados,
                                                    periodoPrueba = pruebaConfigurada,
                                                    onSuccess = {
                                                        isSaving = false
                                                        onSaved()
                                                    },
                                                    onError = { error ->
                                                        isSaving = false
                                                        scope.launch { snackbarHostState.showSnackbar(ErrorMessages.get(context, error)) }
                                                    }
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        TextButton(onClick = onNavigateBack, enabled = !isSaving) {
                            Text(stringResource(R.string.crear_solicitud_cancelar), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                    is FichaState.NotFound -> {
                        Text(stringResource(R.string.crear_solicitud_requiere_ficha), textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = onNavigateBack) { Text(stringResource(R.string.crear_solicitud_regresar)) }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun periodLabel(period: String): String = when (period) {
    "Mañana" -> stringResource(R.string.crear_solicitud_periodo_manana)
    "Tarde" -> stringResource(R.string.crear_solicitud_periodo_tarde)
    "Noche" -> stringResource(R.string.crear_solicitud_periodo_noche)
    else -> period
}

// El DatePicker de Material entrega y espera la medianoche UTC del día elegido.
// La app guarda la medianoche de Chile; sin esta conversión el día elegido quedaba como el día anterior.
private fun pickerUtcAFecha(utcMillis: Long): LocalDate =
    java.time.Instant.ofEpochMilli(utcMillis).atZone(java.time.ZoneOffset.UTC).toLocalDate()

private fun pickerUtcALocal(utcMillis: Long?): Long? =
    utcMillis?.let { pickerUtcAFecha(it).atStartOfDay(HorarioUtils.ZONA_CHILE).toInstant().toEpochMilli() }

private fun localAPickerUtc(millis: Long?): Long? =
    HorarioUtils.millisToLocalDate(millis)?.atStartOfDay(java.time.ZoneOffset.UTC)?.toInstant()?.toEpochMilli()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectorSolicitudAnterior(
    plantillas: List<PlantillaSolicitud>,
    idAplicada: String?,
    onCerrar: () -> Unit,
    onCargar: (PlantillaSolicitud) -> Unit
) {
    var idSeleccionada by remember { mutableStateOf(idAplicada) }
    val seleccionada = plantillas.firstOrNull { it.id == idSeleccionada }
    val colores = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Solicitudes anteriores", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Elige una para cargar su modalidad, horario, frecuencia de pago y requisito de fotos. Completa las fechas de esta solicitud en el formulario.",
                style = MaterialTheme.typography.bodyMedium,
                color = colores.onSurfaceVariant
            )
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(plantillas, key = { it.id }) { plantilla ->
                    val seleccion = plantilla.id == idSeleccionada
                    val modalidad = if (plantilla.esIndefinido) TipoDuracion.INDEFINIDO
                        else TipoDuracion.fromString(plantilla.tipoDuracion)
                    val nombreModalidad = when (modalidad) {
                        TipoDuracion.TEMPORAL_CORTO -> "Eventual"
                        TipoDuracion.PLAZO_FIJO -> "Plazo fijo"
                        TipoDuracion.INDEFINIDO -> "Indefinido"
                    }
                    val fecha = Instant.ofEpochMilli(plantilla.createdAt).atZone(HorarioUtils.ZONA_CHILE)
                        .format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    val (entrada, salida) = HorarioUtils.extraerHorasDeHorarioStr(plantilla.horarioStr)
                    val horas = HorarioUtils.formatearHorarioStr(
                        plantilla.patronSemanal?.horaEntrada?.ifBlank { entrada } ?: entrada,
                        plantilla.patronSemanal?.horaSalida?.ifBlank { salida } ?: salida
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (seleccion) colores.primaryContainer else colores.surfaceContainerLow,
                        border = BorderStroke(1.dp, if (seleccion) colores.primary else colores.outlineVariant)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = seleccion,
                                onClick = { idSeleccionada = plantilla.id },
                                role = Role.RadioButton
                            ).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(selected = seleccion, onClick = null)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(nombrePlantilla(plantilla), style = MaterialTheme.typography.titleSmall)
                                Text("$nombreModalidad · $horas", style = MaterialTheme.typography.bodyMedium)
                                plantilla.patronSemanal?.diasSemana?.takeIf { it.isNotEmpty() }?.let { dias ->
                                    Text(dias.distinct().sorted().map { dayToName(it) }.joinToString(", "),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                val pago = HorarioUtils.labelFrecuenciaPago(FrecuenciaPago.fromString(plantilla.frecuenciaPago).name)
                                Text("$pago · Guardada el $fecha", style = MaterialTheme.typography.bodySmall,
                                    color = colores.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Button(
                onClick = { seleccionada?.let(onCargar) },
                enabled = seleccionada != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Cargar configuración") }
        }
    }
}

private fun nombrePlantilla(plantilla: PlantillaSolicitud): String =
    plantilla.titulo.ifBlank { plantilla.nombrePaciente.ifBlank { "Solicitud de cuidado" } }