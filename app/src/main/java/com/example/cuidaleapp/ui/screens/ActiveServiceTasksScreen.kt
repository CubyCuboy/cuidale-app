package com.example.cuidaleapp.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.*
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.viewmodel.TareasViewModel
import com.example.cuidaleapp.utils.ConnectivityObserver
import com.example.cuidaleapp.utils.ErrorCodes
import com.example.cuidaleapp.utils.ErrorMessages
import com.example.cuidaleapp.utils.FirebaseFunctionsApi
import com.example.cuidaleapp.utils.HorarioUtils
import java.util.Locale
import kotlinx.coroutines.launch


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveServiceTasksScreen(
    solicitud: SolicitudCuidado,
    tareasViewModel: TareasViewModel,
    currentUserId: String,
    onNavigateBack: () -> Unit,
    onNavigateToChat: (String, String, String?) -> Unit,
    onNavigateToHorarios: (SolicitudCuidado) -> Unit
) {
    val isOnline by ConnectivityObserver.isOnline.collectAsState()
    val tareasHoy by tareasViewModel.tareasHoy.collectAsState()
    val tareasPlantilla by tareasViewModel.tareasPlantilla.collectAsState()
    val tareasAtrasadas by tareasViewModel.tareasAtrasadas.collectAsState()
    val error by tareasViewModel.error.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val isRepresentative = currentUserId == solicitud.representanteUid
    val puedeRegistrar = !isRepresentative && currentUserId.isNotBlank() && currentUserId == solicitud.cuidadorUid
    val otherUid = if (isRepresentative) solicitud.cuidadorUid ?: "" else solicitud.representanteUid

    var showCreateDialog by remember { mutableStateOf<TipoTarea?>(null) }
    var cuidadosEspecialesEnPlan by remember { mutableStateOf(false) }
    var cambioProgramacion by remember { mutableStateOf<Tarea?>(null) }
    var actualizandoProgramacion by remember { mutableStateOf(false) }
    var plantillaEditada by remember { mutableStateOf<Tarea?>(null) }
    var mostrarPlan by remember { mutableStateOf(false) }
    var guardandoPlan by remember { mutableStateOf(false) }
    var taskToConfirm by remember { mutableStateOf<RegistroTarea?>(null) }
    var notasToma by remember { mutableStateOf("") }
    LaunchedEffect(taskToConfirm?.id) { notasToma = "" }
    var taskToPostpone by remember { mutableStateOf<RegistroTarea?>(null) }
    var postponeReason by remember { mutableStateOf("") }
    var showCobroDialog by remember { mutableStateOf(false) }
    var mostrarHorario by remember(solicitud.id) { mutableStateOf(false) }
    val horarioContrato by observarHorarioContrato(solicitud.id)
    var marcacion by remember(solicitud.id, currentUserId) {
        mutableStateOf<com.example.cuidaleapp.utils.MarcacionTurno?>(null)
    }
    val jornada = observarJornada(solicitud.id.takeIf {
        solicitud.estado == "cerrada" && !solicitud.cuidadorUid.isNullOrBlank()
    }.orEmpty())
    val ahoraTurno = recordarHoraChile()
    val hoyTurno = ahoraTurno.toLocalDate().toString()
    val jornadaVisible = jornada?.takeIf { it.estado == "en_curso" || it.fecha == hoyTurno }
    val estadoTurno = marcacion?.estado ?: jornadaVisible?.estado.orEmpty()
    val fechaTurno = marcacion?.fecha ?: jornadaVisible?.fecha.orEmpty()
    val turnoIniciado = estadoTurno == "en_curso"
    val turnoPerdido = !turnoIniciado && estadoTurno != "cerrado" &&
        (estadoTurno == "perdido" || horarioContrato.turnos[hoyTurno]
            ?.termino(ahoraTurno.toLocalDate(), ahoraTurno.zone)?.let { ahoraTurno >= it } == true)
    val puedeIniciarTurno = !turnoPerdido && estadoTurno == "programado" && fechaTurno == hoyTurno
    val diaLibre = horarioContrato.esDiaLibre(solicitud, HorarioUtils.hoyChile()) && !turnoIniciado && estadoTurno != "cerrado"
    val estadoSeguimiento = when {
        solicitud.cuidadorUid.isNullOrBlank() -> "Sin cuidador asignado"
        solicitud.estado != "cerrada" -> "Servicio por confirmar"
        estadoTurno == "en_curso" -> "En curso"
        estadoTurno == "cerrado" -> "Turno finalizado"
        ahoraTurno.toLocalDate() !in HorarioUtils.vigenciaContrato(solicitud) -> "Fuera del contrato"
        turnoPerdido -> stringResource(R.string.turno_perdido)
        diaLibre || estadoTurno == "sin_turno" -> "Sin turno programado"
        else -> "Turno sin iniciar"
    }
    var registrandoTurno by remember(solicitud.id) { mutableStateOf(false) }
    var comentarioCierre by remember(solicitud.id) { mutableStateOf("") }
    

    val isCreatingTask = showCreateDialog != null || plantillaEditada != null

    val scope = rememberCoroutineScope()

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(solicitud.id, puedeRegistrar, isOnline, horarioContrato.turnos, ahoraTurno, solicitud.estado) {
        if (puedeRegistrar && isOnline && solicitud.estado == "cerrada") {
            try {
                val turno = FirebaseFunctionsApi.registrarTurno(solicitud.id, "consultar")
                marcacion = turno
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
    }
    val estadoCompletada = stringResource(R.string.tareas_estado_completada)
    val estadoPospuesta = stringResource(R.string.tareas_estado_pospuesta)
    val estadoPendiente = stringResource(R.string.tareas_estado_pendiente)
    val shareMensajeTemplate = stringResource(R.string.tareas_share_mensaje)

    var photoEvidenceUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var photoEvidenceUrl by remember { mutableStateOf<String?>(null) }
    var photoEvidencePath by remember { mutableStateOf<String?>(null) }
    var uploadingEvidence by remember { mutableStateOf(false) }

    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            photoEvidenceUri = uri
            uploadingEvidence = true
            scope.launch {
                val uploaded = tareasViewModel.subirFotoEvidencia(context, uri, solicitud.id)
                if (uploaded != null) {
                    photoEvidenceUrl = uploaded.first
                    photoEvidencePath = uploaded.second
                } else {
                    snackbarHostState.showSnackbar(ErrorMessages.resolve(context, ErrorCodes.Storage.UPLOAD_FAILED))
                }
                uploadingEvidence = false
            }
        }
    }
    LaunchedEffect(solicitud.id) {
        tareasViewModel.cargarTareasServicio(solicitud.id)
        tareasViewModel.iniciarMonitoreoTareas(context.applicationContext, solicitud.id)
        tareasViewModel.limpiarEvidenciasViejas(solicitud.id)
        tareasViewModel.cargarTareasAtrasadas(solicitud.id)
    }
    LaunchedEffect(solicitud.id, diaLibre, isOnline, hoyTurno, turnoIniciado) {
        if (isOnline && !diaLibre && (isRepresentative || puedeRegistrar)) tareasViewModel.generarInstanciasParaHoy(solicitud.id, solicitud.pacienteFichaId)
    }
    LaunchedEffect(solicitud.id, turnoIniciado, fechaTurno) {
        if (turnoIniciado && fechaTurno.isNotBlank()) {
            tareasViewModel.cargarTareasDelDia(solicitud.id, fechaTurno)
        } else {
            tareasViewModel.cargarTareasDelDia(solicitud.id)
        }
    }

    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            tareasViewModel.clearError()
        }
    }

    androidx.activity.compose.BackHandler(enabled = mostrarPlan || isCreatingTask) {
        if (guardandoPlan) return@BackHandler
        if (isCreatingTask) {
            showCreateDialog = null
            plantillaEditada = null
        } else mostrarPlan = false
    }

    Scaffold(
        modifier = Modifier.background(CuidaleThemeExtras.screenBackground),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = { 
                        Column {
                            Text(
                                when {
                                    showCreateDialog != null -> "Añadir al plan"
                                    plantillaEditada?.tipo == TipoTarea.MEDICACION -> "Editar medicamento"
                                    plantillaEditada?.tipo in tiposCuidadosEspeciales -> "Editar cuidado especial"
                                    isCreatingTask -> (if (plantillaEditada != null) stringResource(R.string.task_edit_title) else stringResource(R.string.task_new_title))
                                    mostrarPlan -> "Plan de cuidados"
                                    else -> "Hoy"
                                },
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (solicitud.nombrePaciente.isNotBlank()) {
                                Text(solicitud.nombrePaciente, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(enabled = !guardandoPlan, onClick = {
                            if (isCreatingTask) {
                                showCreateDialog = null
                                plantillaEditada = null
                            } else if (mostrarPlan) {
                                mostrarPlan = false
                            } else {
                                onNavigateBack()
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = MaterialTheme.colorScheme.onSurface)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
                if (showCreateDialog != null) {
                    val esCuidadoEspecial = showCreateDialog in tiposCuidadosEspeciales
                    PrimaryTabRow(selectedTabIndex = if (esCuidadoEspecial) 1 else 0) {
                        Tab(
                            selected = !esCuidadoEspecial,
                            onClick = { showCreateDialog = TipoTarea.OTRO },
                            enabled = !guardandoPlan,
                            text = { Text("Tarea") }
                        )
                        Tab(
                            selected = esCuidadoEspecial,
                            onClick = { showCreateDialog = TipoTarea.MEDICACION },
                            enabled = !guardandoPlan,
                            text = { Text("Cuidados especiales") }
                        )
                    }
                    if (esCuidadoEspecial) {
                        val opciones = tiposCuidadosEspeciales.map { getTipoTareaLabel(it) }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            CuidaleExposedDropdown(
                                label = "Tipo de cuidado",
                                options = opciones,
                                selectedOption = opciones[tiposCuidadosEspeciales.indexOf(showCreateDialog)],
                                enabled = !guardandoPlan,
                                onOptionSelected = { etiqueta ->
                                    val indice = opciones.indexOf(etiqueta)
                                    if (indice >= 0) showCreateDialog = tiposCuidadosEspeciales[indice]
                                }
                            )
                        }
                    }
                }
                if (!isCreatingTask && !mostrarPlan) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccesoSeguimiento("Plan de cuidados", Icons.AutoMirrored.Filled.FormatListBulleted,
                            Modifier.weight(1.7f), MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer) { mostrarPlan = true }
                        AccesoSeguimiento("Horarios", Icons.Default.DateRange,
                            Modifier.weight(1f), MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer) { onNavigateToHorarios(solicitud) }
                    }
                }
            }
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (puedeRegistrar && solicitud.estado == "cerrada" && isOnline && !isCreatingTask && !mostrarPlan &&
                    !turnoIniciado && (diaLibre || !puedeIniciarTurno) && estadoTurno != "cerrado"
                ) {
                    FilledTonalButton(onClick = {}, enabled = false) { Text(stringResource(if (turnoPerdido) R.string.turno_perdido else R.string.turno_iniciar)) }
                }
                if (puedeRegistrar && solicitud.estado == "cerrada" && isOnline && !isCreatingTask && !mostrarPlan &&
                    (turnoIniciado || (!diaLibre && puedeIniciarTurno))
                ) {
                    val todasTareasListas = tareasHoy.isNotEmpty() && tareasHoy.all { it.completada }
                    ExtendedFloatingActionButton(
                        onClick = {
                            if (!registrandoTurno) {
                                when {
                                    !turnoIniciado && puedeIniciarTurno && fechaTurno == HorarioUtils.hoyChile().toString() -> {
                                        scope.launch {
                                            registrandoTurno = true
                                            try {
                                                val turno = FirebaseFunctionsApi.registrarTurno(solicitud.id, "iniciar", fechaEsperada = fechaTurno)
                                                marcacion = turno
                                            } catch (e: Exception) {
                                                if (e is kotlinx.coroutines.CancellationException) throw e
                                                snackbarHostState.showSnackbar(e.message ?: "No se pudo iniciar el turno.")
                                            } finally {
                                                registrandoTurno = false
                                            }
                                        }
                                    }
                                    turnoIniciado && todasTareasListas -> {
                                        showCobroDialog = true
                                    }
                                    else -> {
                                        onNavigateToHorarios(solicitud)
                                    }
                                }
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        icon = { Icon(Icons.Default.AssignmentTurnedIn, null) },
                        text = { Text(when {
                            !turnoIniciado -> stringResource(R.string.turno_iniciar)
                            turnoIniciado && todasTareasListas -> "Finalizar y cobrar turno"
                            else -> "Ver horario"
                        }) }
                    )
                }
                if (isRepresentative && isOnline && !isCreatingTask && !mostrarPlan) {
                    FloatingActionButton(
                        onClick = {
                            mostrarPlan = true
                            showCreateDialog = TipoTarea.OTRO
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    ) {
                        Icon(Icons.Default.Add, stringResource(R.string.tareas_cd_agregar_tarea))
                    }
                }
            }
        },
        containerColor = Color.Transparent
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {



            if (mostrarPlan && !isCreatingTask) {
                val hoy = HorarioUtils.hoyChile().toString()
                val puedeGestionarTarea = isRepresentative || puedeRegistrar
                val plantillas = tareasPlantilla.mapNotNull { tarea ->
                    if (!isRepresentative && tarea.vigenteDesde > hoy) tarea.versionAnterior else tarea
                }.filter { (puedeGestionarTarea || it.activa) && (it.tipo in tiposCuidadosEspeciales) == cuidadosEspecialesEnPlan }
                    .sortedWith(compareByDescending<Tarea> { it.activa }.thenBy { it.horarioInicio }.thenBy { it.titulo })
                val etiquetaAnadir = "Añadir al plan"
                val crear = {
                    showCreateDialog = if (cuidadosEspecialesEnPlan) TipoTarea.MEDICACION else TipoTarea.OTRO
                }
                Column(Modifier.fillMaxSize()) {
                    PrimaryTabRow(selectedTabIndex = if (cuidadosEspecialesEnPlan) 1 else 0) {
                        Tab(!cuidadosEspecialesEnPlan, { cuidadosEspecialesEnPlan = false }, text = { Text("Tareas") })
                        Tab(cuidadosEspecialesEnPlan, { cuidadosEspecialesEnPlan = true }, text = { Text("Cuidados especiales") })
                    }
                    if (plantillas.isEmpty()) {
                        if (!isOnline) {
                            OfflinePlaceholder(subtitle = stringResource(R.string.tareas_offline_subtitle))
                        } else {
                            CuidalePlaceholder(
                                title = if (cuidadosEspecialesEnPlan) "Sin cuidados especiales planificados" else "Sin tareas planificadas",
                                subtitle = if (cuidadosEspecialesEnPlan) {
                                    "Aquí aparecen los medicamentos, inyecciones, cambios de suero y cambios de postura."
                                } else "Aquí aparece lo que está programado para el cuidado.",
                                icon = if (cuidadosEspecialesEnPlan) Icons.Default.Medication else Icons.Default.Checklist,
                                actionText = etiquetaAnadir.takeIf { puedeGestionarTarea },
                                onActionClick = crear.takeIf { puedeGestionarTarea }
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp, 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (puedeGestionarTarea) item {
                                Button(enabled = isOnline, modifier = Modifier.fillMaxWidth(), onClick = crear) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(etiquetaAnadir)
                                }
                            }
                            items(plantillas, key = { it.id }) { tarea ->
                                TarjetaPlanDeCuidados(
                                    tarea = tarea,
                                    vigenteHoy = tarea.vigenteDesde <= hoy,
                                    puedeGestionar = puedeGestionarTarea,
                                    habilitada = isOnline && !actualizandoProgramacion,
                                    onEditar = { plantillaEditada = tarea },
                                    onCambiarProgramacion = { cambioProgramacion = tarea }
                                )
                            }
                        }
                    }
                }

            } else if (isCreatingTask) {
                val inicial = plantillaEditada
                val tipoCuidado = inicial?.tipo ?: showCreateDialog ?: TipoTarea.OTRO
                val esMedicamento = tipoCuidado == TipoTarea.MEDICACION
                val esCuidadoEspecial = tipoCuidado in tiposCuidadosEspeciales
                val cerrarFormulario = {
                    if (!guardandoPlan) {
                        showCreateDialog = null
                        plantillaEditada = null
                    }
                }
                val guardar: (Tarea) -> Unit = { tarea ->
                    if (isOnline && !guardandoPlan) {
                        guardandoPlan = true
                        tareasViewModel.agregarTareaAServicio(solicitud.id, tarea) { guardado ->
                            guardandoPlan = false
                            if (guardado) {
                                cuidadosEspecialesEnPlan = tarea.tipo in tiposCuidadosEspeciales
                                cerrarFormulario()
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        when (tarea.tipo) {
                                            TipoTarea.MEDICACION -> "Medicamento guardado"
                                            in tiposCuidadosEspeciales -> "Cuidado guardado"
                                            else -> "Tarea guardada"
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                val borradores = rememberSaveableStateHolder()
                borradores.SaveableStateProvider(inicial?.id ?: tipoCuidado.name) {
                    if (esMedicamento) {
                        FormularioMedicamento(
                            inicial = inicial,
                            puedeGuardar = isOnline,
                            guardando = guardandoPlan,
                            fechaVigencia = if (turnoIniciado) {
                                val hoy = HorarioUtils.hoyChile()
                                val fecha = runCatching { java.time.LocalDate.parse(fechaTurno) }.getOrDefault(hoy)
                                maxOf(hoy, fecha).plusDays(1)
                            } else null,
                            onCancelar = cerrarFormulario,
                            onGuardar = guardar
                        )
                    } else {
                        TaskCreationScreen(
                            onCancel = cerrarFormulario,
                            onConfirm = guardar,
                            accentColor = MaterialTheme.colorScheme.primary,
                            defaultType = tipoCuidado,
                            initialTarea = inicial,
                            existingTasks = tareasPlantilla,
                            categorias = if (esCuidadoEspecial) listOf(tipoCuidado)
                                else TipoTarea.entries.filterNot { it in tiposCuidadosEspeciales },
                            puedeGuardar = isOnline,
                            guardando = guardandoPlan
                        )
                    }
                }
            } else {
                val ahora by produceState(LocalDateTime.now(HorarioUtils.ZONA_CHILE)) {
                    while (true) {
                        delay(60_000L - (System.currentTimeMillis() % 60_000L))
                        value = LocalDateTime.now(HorarioUtils.ZONA_CHILE)
                    }
                }
                val fechaSeguimiento = runCatching { LocalDate.parse(fechaTurno) }.getOrElse { ahora.toLocalDate() }
                val hayResponsable = solicitud.estado == "cerrada" && !solicitud.cuidadorUid.isNullOrBlank()
                val estados = (tareasHoy + tareasAtrasadas).associate { tarea ->
                    tarea.id to estadoProgresoDia(tarea, fechaSeguimiento, ahora, hayResponsable)
                }
                Column {
                    if (!isOnline) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.2f),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.WifiOff, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.tareas_offline_banner), color = Color.White, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 80.dp)
                    ) {
                        item {
                            SeguimientoDiarioTurnoCard(
                                solicitud = solicitud,
                                tareasHoy = tareasHoy,
                                estadoTurno = estadoSeguimiento,
                                fecha = fechaSeguimiento,
                                estados = estados
                            )
                        }
                        val completadas = tareasHoy.filter { it.completada }
                        val pospuestas = tareasHoy.filter { it.postergada && !it.completada }
                        val pendientes = tareasHoy.filter { !it.completada && !it.postergada }
                            .sortedWith(compareBy<RegistroTarea> { it.horarioPrevisto.isBlank() }.thenBy { it.horarioPrevisto })
                        val proxima = pendientes.firstOrNull { (estados[it.id] ?: estadoProgresoDia(it, fechaSeguimiento, ahora, hayResponsable)) == EstadoProgresoDia.PROXIMA }
                        (proxima ?: pendientes.firstOrNull())?.let { siguiente ->
                            val estado = estados[siguiente.id] ?: estadoProgresoDia(siguiente, fechaSeguimiento, ahora, hayResponsable)
                            item {
                                ListItem(
                                    overlineContent = {
                                        Text(when (estado) {
                                            EstadoProgresoDia.PROXIMA -> "Lo próximo"
                                            EstadoProgresoDia.ATRASADA -> "Atrasada"
                                            else -> "Pendiente de hoy"
                                        })
                                    },
                                    headlineContent = { Text(siguiente.titulo) },
                                    supportingContent = { Text(siguiente.horarioPrevisto.ifBlank { "Sin hora programada" }) },
                                    leadingContent = { Icon(getIconForTaskType(siguiente.tipo), null) },
                                    colors = ListItemDefaults.colors(
                                        containerColor = if (estado == EstadoProgresoDia.ATRASADA) {
                                            estado.color().copy(alpha = 0.14f)
                                        } else MaterialTheme.colorScheme.primaryContainer
                                    )
                                )
                            }
                        }


                        if (tareasAtrasadas.isNotEmpty()) {
                            item {
                                TaskExpandableSection(
                                    title = stringResource(R.string.tareas_seccion_atrasadas),
                                    count = tareasAtrasadas.size,
                                    tasks = tareasAtrasadas,
                                    estados = estados,
                                    solicitud = solicitud,
                                    currentUserId = currentUserId,
                                    fechaTurnoActivo = fechaTurno.takeIf { turnoIniciado },
                                    otherUid = otherUid,
                                    isRepresentative = isRepresentative,
                                    isOnline = isOnline,
                                    tareasViewModel = tareasViewModel,
                                    onNavigateToChat = onNavigateToChat,
                                    onConfirmTask = { taskToConfirm = it },
                                    onPostponeTask = { taskToPostpone = it },
                                    onShareInChat = { reg ->
                                        val estado = when {
                                            reg.completada -> estadoCompletada
                                            reg.postergada -> estadoPospuesta
                                            else -> estadoPendiente
                                        }
                                        val msg = String.format(shareMensajeTemplate, reg.titulo, reg.horarioPrevisto, estado)
                                        val chatId = if (currentUserId < otherUid) "${currentUserId}_$otherUid" else "${otherUid}_$currentUserId"
                                        onNavigateToChat(chatId, otherUid, msg)
                                    }
                                )
                            }
                        }

                        item {
                            TaskExpandableSection(
                                title = "Por hacer hoy",
                                expandidaAlInicio = true,
                                count = pendientes.size,
                                tasks = pendientes,
                                estados = estados,
                                solicitud = solicitud,
                                currentUserId = currentUserId,
                                fechaTurnoActivo = fechaTurno.takeIf { turnoIniciado },
                                otherUid = otherUid,
                                isRepresentative = isRepresentative,
                                isOnline = isOnline,
                                tareasViewModel = tareasViewModel,
                                onNavigateToChat = onNavigateToChat,
                                onConfirmTask = { taskToConfirm = it },
                                onPostponeTask = { taskToPostpone = it },
                                onShareInChat = { reg ->
                                    val estado = when {
                                        reg.completada -> estadoCompletada
                                        reg.postergada -> estadoPospuesta
                                        else -> estadoPendiente
                                    }
                                    val msg = String.format(shareMensajeTemplate, reg.titulo, reg.horarioPrevisto, estado)
                                    val chatId = if (currentUserId < otherUid) "${currentUserId}_$otherUid" else "${otherUid}_$currentUserId"
                                    onNavigateToChat(chatId, otherUid, msg)
                                }
                            )
                        }

                        item {
                            TaskExpandableSection(
                                title = "Ya realizado",
                                count = completadas.size,
                                tasks = completadas,
                                estados = estados,
                                solicitud = solicitud,
                                currentUserId = currentUserId,
                                fechaTurnoActivo = fechaTurno.takeIf { turnoIniciado },
                                otherUid = otherUid,
                                isRepresentative = isRepresentative,
                                isOnline = isOnline,
                                tareasViewModel = tareasViewModel,
                                onNavigateToChat = onNavigateToChat,
                                onConfirmTask = { taskToConfirm = it },
                                onPostponeTask = { taskToPostpone = it },
                                onShareInChat = { reg ->
                                    val estado = when {
                                        reg.completada -> estadoCompletada
                                        reg.postergada -> estadoPospuesta
                                        else -> estadoPendiente
                                    }
                                    val msg = String.format(shareMensajeTemplate, reg.titulo, reg.horarioPrevisto, estado)
                                    val chatId = if (currentUserId < otherUid) "${currentUserId}_$otherUid" else "${otherUid}_$currentUserId"
                                    onNavigateToChat(chatId, otherUid, msg)
                                }
                            )
                        }

                        item {
                            TaskExpandableSection(
                                title = if (pospuestas.any { it.tomaNoAdministrada }) {
                                    "Pospuestas y no administradas"
                                } else stringResource(R.string.chat_task_postponed),
                                count = pospuestas.size,
                                tasks = pospuestas,
                                estados = estados,
                                solicitud = solicitud,
                                currentUserId = currentUserId,
                                fechaTurnoActivo = fechaTurno.takeIf { turnoIniciado },
                                otherUid = otherUid,
                                isRepresentative = isRepresentative,
                                isOnline = isOnline,
                                tareasViewModel = tareasViewModel,
                                onNavigateToChat = onNavigateToChat,
                                onConfirmTask = { taskToConfirm = it },
                                onPostponeTask = { taskToPostpone = it },
                                onShareInChat = { reg ->
                                    val estado = when {
                                        reg.completada -> estadoCompletada
                                        reg.postergada -> estadoPospuesta
                                        else -> estadoPendiente
                                    }
                                    val msg = String.format(shareMensajeTemplate, reg.titulo, reg.horarioPrevisto, estado)
                                    val chatId = if (currentUserId < otherUid) "${currentUserId}_$otherUid" else "${otherUid}_$currentUserId"
                                    onNavigateToChat(chatId, otherUid, msg)
                                }
                            )
                        }
                    }
                }
            }
        }

        cambioProgramacion?.let { tarea ->
            AlertDialog(
                onDismissRequest = { cambioProgramacion = null },
                title = { Text(if (tarea.activa) "¿Pausar la programación?" else "¿Reanudar la programación?") },
                text = {
                    Text(if (tarea.activa) {
                        "Se pausará la programación de ${tarea.titulo}. Se conservarán los registros anteriores."
                    } else {
                        "${tarea.titulo} volverá a aparecer según su horario."
                    })
                },
                confirmButton = {
                    TextButton(onClick = {
                        cambioProgramacion = null
                        actualizandoProgramacion = true
                        tareasViewModel.agregarTareaAServicio(
                            solicitud.id, tarea, activa = !tarea.activa
                        ) { guardado ->
                            actualizandoProgramacion = false
                            if (guardado) scope.launch {
                                snackbarHostState.showSnackbar(if (tarea.activa) "Programación pausada" else "Programación reanudada")
                            }
                        }
                    }) { Text(if (tarea.activa) "Pausar" else "Reanudar") }
                },
                dismissButton = { TextButton(onClick = { cambioProgramacion = null }) { Text("Cancelar") } }
            )
        }


        if (puedeRegistrar && taskToConfirm != null) {
            val esToma = taskToConfirm?.tipo == TipoTarea.MEDICACION
            val fotoRequerida = (taskToConfirm?.exigirFoto == true) || solicitud.exigirFotoTareas
            AlertDialog(
                onDismissRequest = {
                    taskToConfirm = null
                    photoEvidenceUri = null
                    photoEvidenceUrl = null
                    photoEvidencePath = null
                },
                title = { Text(if (esToma) "Registrar toma" else stringResource(R.string.tareas_finalizar_tarea_titulo)) },
                text = {
                    Column {
                        if (esToma) {
                            Text(taskToConfirm?.titulo.orEmpty(), fontWeight = FontWeight.SemiBold)
                            val detalle = taskToConfirm?.let {
                                listOf(it.horarioPrevisto, it.resumenClinico)
                                    .filter(String::isNotBlank).joinToString(" · ")
                            }.orEmpty()
                            if (detalle.isNotBlank()) Text(detalle)
                            OutlinedTextField(
                                value = notasToma,
                                onValueChange = { notasToma = it },
                                label = { Text("Observación (opcional)") },
                                modifier = Modifier.fillMaxWidth(),
                                maxLines = 3
                            )
                            Row {
                                TextButton(onClick = {
                                    taskToConfirm?.let {
                                        tareasViewModel.postergarTarea(
                                            solicitud.id, it.id, notasToma.trim(), currentUserId,
                                            it.titulo, otherUid, tomaNoAdministrada = true
                                        )
                                    }
                                    taskToConfirm = null
                                    photoEvidenceUri = null
                                    photoEvidenceUrl = null
                                    photoEvidencePath = null
                                }, enabled = !uploadingEvidence) { Text("No administrado") }
                            }
                        } else {
                            Text(stringResource(R.string.tareas_finalizar_tarea_mensaje, taskToConfirm?.titulo ?: ""))
                        }
                        if (!isRepresentative) {
                            Spacer(Modifier.height(12.dp))
                            if (fotoRequerida && photoEvidenceUrl == null) {
                                Surface(
                                    color = Color(0xFFFFF3E0),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Warning, null, tint = Color(0xFFE65100), modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "Requisito: Esta tarea exige evidencia fotográfica por contrato",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFE65100)
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "Si finalizas sin foto, la tarea quedará registrada y notificada como 'Completada sin evidencia fotográfica'.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFE65100)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                            if (photoEvidenceUrl != null) {
                                coil3.compose.AsyncImage(
                                    model = photoEvidenceUrl,
                                    contentDescription = stringResource(R.string.tareas_cd_evidencia_fotografica),
                                    modifier = Modifier.fillMaxWidth().height(140.dp),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(Modifier.height(8.dp))
                            } else if (photoEvidenceUri != null && uploadingEvidence) {
                                Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator()
                                }
                            }
                            Button(
                                onClick = { photoPickerLauncher.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                enabled = !uploadingEvidence,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), contentColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (photoEvidenceUrl == null) stringResource(R.string.tareas_adjuntar_foto) else stringResource(R.string.tareas_cambiar_foto), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            taskToConfirm?.let {
                                tareasViewModel.marcarTareaCompletada(
                                    solicitud.id,
                                    it.id,
                                    true,
                                    currentUserId,
                                    notas = if (esToma) notasToma.trim() else it.notas,
                                    titulo = it.titulo,
                                    otherUid = otherUid,
                                    fotoUrl = photoEvidenceUrl.orEmpty(),
                                    fotoStoragePath = photoEvidencePath.orEmpty(),
                                    exigirFoto = fotoRequerida
                                )
                            }
                            taskToConfirm = null
                            photoEvidenceUri = null
                            photoEvidenceUrl = null
                            photoEvidencePath = null
                        },
                        enabled = !uploadingEvidence
                    ) { Text(if (esToma) "Administrado" else stringResource(R.string.tareas_confirm_si_finalizar)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        taskToConfirm = null
                        photoEvidenceUri = null
                        photoEvidenceUrl = null
                        photoEvidencePath = null
                    }) { Text(stringResource(R.string.action_cancel)) }
                }
            )
        }

        if (puedeRegistrar && taskToPostpone != null) {
            AlertDialog(
                onDismissRequest = { taskToPostpone = null },
                title = { Text(stringResource(R.string.tareas_postergar_tarea_titulo)) },
                text = {
                    Column {
                        Text(stringResource(R.string.tareas_postergar_tarea_mensaje))
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = postponeReason,
                            onValueChange = { postponeReason = it },
                            placeholder = { Text(stringResource(R.string.tareas_postergar_placeholder_ejemplo)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            taskToPostpone?.let {
                                tareasViewModel.postergarTarea(
                                    solicitud.id,
                                    it.id,
                                    postponeReason,
                                    currentUserId,
                                    it.titulo,
                                    otherUid
                                )
                            }
                            taskToPostpone = null
                            postponeReason = ""
                        },
                        enabled = postponeReason.isNotBlank()
                    ) { Text(stringResource(R.string.tareas_postergar)) }
                },
                dismissButton = {
                    TextButton(onClick = { 
                        taskToPostpone = null
                        postponeReason = ""
                    }) { Text(stringResource(R.string.action_cancel)) }
                }
            )
        }

        if (mostrarHorario) {
            onNavigateToHorarios(solicitud)
            mostrarHorario = false
        }
        if (showCobroDialog) {
            AlertDialog(
                onDismissRequest = { if (!registrandoTurno) showCobroDialog = false },
                title = { Text("Finalizar turno") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("El cobro se calculará con el tiempo registrado. Las tareas y fotos requeridas se incluirán en la revisión.")
                        OutlinedTextField(
                            value = comentarioCierre,
                            onValueChange = { comentarioCierre = it.take(300) },
                            label = { Text("Observaciones opcionales") }
                        )
                    }
                },
                confirmButton = {
                    Button(enabled = !registrandoTurno, onClick = {
                        registrandoTurno = true
                        scope.launch {
                            try {
                                val turno = FirebaseFunctionsApi.registrarTurno(solicitud.id, "cerrar", comentarioCierre)
                                showCobroDialog = false
                                marcacion = turno.copy(estado = "cerrado")
                                tareasViewModel.avisarCierreTurnoEnChat(currentUserId, otherUid, comentarioCierre)
                                snackbarHostState.showSnackbar("Turno cerrado. El representante puede revisar el cobro.")
                            } catch (e: Exception) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                snackbarHostState.showSnackbar(e.message ?: "No se pudo cerrar el turno.")
                            } finally {
                                registrandoTurno = false
                            }
                        }
                    }) { Text("Cerrar y enviar cobro") }
                },
                dismissButton = {
                    TextButton(enabled = !registrandoTurno, onClick = { showCobroDialog = false }) { Text("Cancelar") }
                }
            )
        }

    }
}

@Composable
private fun TaskExpandableSection(
    title: String,
    count: Int,
    tasks: List<RegistroTarea>,
    estados: Map<String, EstadoProgresoDia>,
    solicitud: SolicitudCuidado,
    currentUserId: String,
    fechaTurnoActivo: String?,
    otherUid: String,
    isRepresentative: Boolean,
    isOnline: Boolean,
    tareasViewModel: TareasViewModel,
    onNavigateToChat: (String, String, String?) -> Unit,
    onConfirmTask: (RegistroTarea) -> Unit,
    onPostponeTask: (RegistroTarea) -> Unit,
    onShareInChat: (RegistroTarea) -> Unit = {},
    expandidaAlInicio: Boolean = false
) {
    val fallbackTarea = stringResource(R.string.tareas_fallback_tarea)
    val puedeUsarChat = !solicitud.cuidadorUid.isNullOrBlank() && otherUid.isNotBlank() &&
        otherUid != currentUserId && (isRepresentative || currentUserId == solicitud.cuidadorUid)
    val puedeRegistrar = !isRepresentative && currentUserId.isNotBlank() && currentUserId == solicitud.cuidadorUid
    var expanded by remember { mutableStateOf(expandidaAlInicio) }
    val sectionColor = when(title) {
        "COMPLETADAS" -> Color(0xFF4CAF50)
        "POSPUESTAS" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = { expanded = !expanded },
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp, 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = sectionColor,
                    shape = CircleShape
                ) {
                    Text(
                        count.toString(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (tasks.isEmpty()) {
                    com.example.cuidaleapp.ui.components.CuidaleEmptyState(
                        stringResource(R.string.tareas_seccion_vacia), "", Icons.Default.ListAlt, compact = true
                    )
                } else {
                    tasks.forEach { registro ->
                        DailyTaskCard(
                            registro = registro,
                            estado = estados[registro.id] ?: EstadoProgresoDia.PROXIMA,
                            isOnline = isOnline,
                            isRepresentative = isRepresentative,
                            onToggleStatus = if (puedeRegistrar && registro.fecha == fechaTurnoActivo) ({ completed ->
                                if (isOnline) {
                                    if (completed) onConfirmTask(registro)
                                    else tareasViewModel.marcarTareaCompletada(solicitud.id, registro.id, false, currentUserId)
                                }
                            }) else null,
                            onPostpone = if (puedeRegistrar && registro.fecha == fechaTurnoActivo && isOnline) { { onPostponeTask(registro) } } else null,
                            onAsk = if (puedeUsarChat) ({
                                tareasViewModel.enviarConsultaTarea(
                                    myUid = currentUserId,
                                    otherUid = otherUid,
                                    titulo = registro.titulo.ifBlank { fallbackTarea },
                                    horario = registro.horarioPrevisto,
                                    descripcion = registro.descripcion,
                                    solicitudId = solicitud.id,
                                    registroId = registro.id
                                )
                                val chatId = if (currentUserId < otherUid) "${currentUserId}_$otherUid" else "${otherUid}_$currentUserId"
                                onNavigateToChat(chatId, otherUid, null)
                            }) else null,
                            onShareInChat = if (puedeUsarChat) ({ onShareInChat(registro) }) else null,
                            onAddObservation = if (puedeRegistrar && registro.fecha == fechaTurnoActivo) ({ text, isRep ->
                                tareasViewModel.guardarObservacionTarea(solicitud.id, registro.id, text, isRep)
                            }) else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyTaskCard(
    registro: RegistroTarea,
    estado: EstadoProgresoDia,
    isOnline: Boolean = true,
    isRepresentative: Boolean = false,
    onToggleStatus: ((Boolean) -> Unit)?,
    onPostpone: (() -> Unit)? = null,
    onAsk: (() -> Unit)? = null,
    onShareInChat: (() -> Unit)? = null,
    onAddObservation: ((String, Boolean) -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    var showObservationDialog by remember { mutableStateOf(false) }
    var observationInput by remember { mutableStateOf("") }

    val statusColor = estado.color()

    if (showObservationDialog) {
        val tituloRol = if (isRepresentative) "Observación del Representante" else "Observación del Cuidador"
        AlertDialog(
            onDismissRequest = { showObservationDialog = false },
            title = { Text(tituloRol) },
            text = {
                OutlinedTextField(
                    value = observationInput,
                    onValueChange = { observationInput = it },
                    label = { Text("Escribe tu observación...") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onAddObservation?.invoke(observationInput, isRepresentative)
                    showObservationDialog = false
                }) {
                    Text(stringResource(R.string.social_action_guardar))
                }
            },
            dismissButton = {
                TextButton(onClick = { showObservationDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CuidaleThemeExtras.requestSurface,
        border = BorderStroke(
            1.dp,
            CuidaleThemeExtras.requestBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {

                Surface(
                    color = statusColor.copy(alpha = 0.1f),
                    shape = CircleShape,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            getIconForTaskType(registro.tipo),
                            null,
                            tint = statusColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                
                Spacer(modifier = Modifier.width(16.dp))
                
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = registro.titulo,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (registro.tipo in tiposCuidadosEspeciales) {
                        val dosis = registro.resumenClinico
                        if (dosis.isNotBlank()) Text(dosis, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.tareas_horario, registro.horarioPrevisto),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (registro.completada && registro.postergada) {
                                stringResource(R.string.tareas_estado_con_retraso)
                            } else estado.etiquetaIndividual,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (onToggleStatus != null && registro.completada) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                        Checkbox(
                            checked = registro.completada,
                            onCheckedChange = if (isOnline) onToggleStatus else null,
                            colors = CheckboxDefaults.colors(checkedColor = EstadoProgresoDia.REALIZADA.color()),
                            enabled = isOnline,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            if (onToggleStatus != null && !registro.completada && isOnline) {
                TextButton(onClick = { onToggleStatus(true) }, modifier = Modifier.align(Alignment.End)) {
                    Text(if (registro.tipo == TipoTarea.MEDICACION) "Registrar toma" else "Marcar como hecha")
                }
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 16.dp)) {
                    HorizontalDivider(color = Color.Gray.copy(alpha = 0.1f))
                    Spacer(modifier = Modifier.height(12.dp))
                    
                    Text(
                        text = stringResource(R.string.tareas_indicaciones),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        color = statusColor
                    )
                    Text(
                        text = if (registro.descripcion.isNotBlank()) registro.descripcion else stringResource(R.string.tareas_sin_indicaciones),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (registro.postergada && (registro.tomaNoAdministrada || registro.motivoPostergacion.isNotBlank())) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Schedule, null, tint = statusColor, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(
                                    if (registro.tomaNoAdministrada) R.string.medication_not_administered_at else R.string.tareas_postergada_a_las,
                                    registro.fechaPostergacion?.toDate()?.let {
                                    java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(it)
                                } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.Red
                            )
                        }
                        Text(
                            text = stringResource(R.string.tareas_motivo, registro.motivoPostergacion),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val obsCuidador = registro.observacionCuidador.ifBlank { registro.notas }
                    val obsRepresentante = registro.observacionRepresentante

                    if (obsCuidador.isNotBlank() && !registro.postergada) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Observación del Cuidador:",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = statusColor
                        )
                        Text(
                            text = obsCuidador,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (obsRepresentante.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Observación del Representante:",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = obsRepresentante,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    val esSinEvidencia = registro.sinEvidenciaFotografica || (registro.completada && registro.exigirFoto && registro.fotoUrl.isBlank())
                    if (esSinEvidencia) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = Color(0xFFFFF3E0),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, null, tint = Color(0xFFE65100), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Completada sin evidencia fotográfica",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE65100),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (registro.completada) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.History, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.tareas_realizada_a_las, registro.fechaCompletado?.toDate()?.let {
                                    java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(it)
                                } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF4CAF50),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (registro.fotoUrl.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.tareas_evidencia_fotografica),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFF4CAF50)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        AsyncImage(
                            model = registro.fotoUrl,
                            contentDescription = stringResource(R.string.tareas_cd_foto_prueba),
                            modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onAddObservation != null && isOnline) {
                            val actualObs = if (isRepresentative) registro.observacionRepresentante else (registro.observacionCuidador.ifBlank { registro.notas })
                            TextButton(onClick = {
                                observationInput = actualObs
                                showObservationDialog = true
                            }) {
                                Icon(Icons.Default.Comment, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (actualObs.isBlank()) "Observación" else "Editar observación")
                            }
                        }
                        if (onPostpone != null && !registro.completada) {
                            TextButton(onClick = onPostpone, colors = ButtonDefaults.textButtonColors(contentColor = Color.Red)) {
                                Icon(Icons.Default.Schedule, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (registro.postergada) stringResource(R.string.tareas_re_postergar) else stringResource(R.string.tareas_postergar))
                            }
                        }
                        if (onAsk != null) {
                            Button(
                                onClick = onAsk,
                                enabled = isOnline,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = statusColor.copy(alpha = 0.1f), contentColor = statusColor)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Chat, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.tareas_preguntar), fontWeight = FontWeight.Bold)
                            }
                        }
                        if (onShareInChat != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(
                                onClick = onShareInChat,
                                modifier = Modifier.background(statusColor.copy(alpha = 0.1f), CircleShape).size(36.dp)
                            ) {
                                Icon(Icons.Default.Share, null, tint = statusColor, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class EstadoProgresoDia(
    val etiqueta: String,
    val etiquetaIndividual: String,
    private val claro: Color,
    private val oscuro: Color
) {
    REALIZADA("Realizadas", "Realizada", Color(0xFF187842), Color(0xFF6ADE96)),
    PROXIMA("Próximas", "Próxima", Color(0xFF0069A6), Color(0xFF78C9FF)),
    ATRASADA("Atrasadas", "Atrasada", Color(0xFFA75509), Color(0xFFFFC076)),
    NO_ADMINISTRADA("No administradas", "No administrada", Color(0xFFB9233B), Color(0xFFFF8798)),
    POSPUESTA("Pospuestas", "Pospuesta", Color(0xFF6946B6), Color(0xFFC8ADFF)),
    SIN_HORA("Sin hora", "Sin hora", Color(0xFF586970), Color(0xFFA8B7BC));

    @Composable
    fun color(): Color = if (CuidaleThemeExtras.customColors.isDark) oscuro else claro
}

private fun estadoProgresoDia(
    tarea: RegistroTarea,
    fechaSeguimiento: LocalDate,
    ahora: LocalDateTime,
    hayResponsable: Boolean
): EstadoProgresoDia {
    if (tarea.completada) return EstadoProgresoDia.REALIZADA
    if (tarea.tomaNoAdministrada) return EstadoProgresoDia.NO_ADMINISTRADA
    if (tarea.postergada) return EstadoProgresoDia.POSPUESTA
    val hora = runCatching { LocalTime.parse(tarea.horarioPrevisto) }.getOrNull()
        ?: return EstadoProgresoDia.SIN_HORA
    val fecha = runCatching { LocalDate.parse(tarea.fecha) }.getOrDefault(fechaSeguimiento)
    return if (hayResponsable && fecha.atTime(hora).isBefore(ahora.truncatedTo(ChronoUnit.MINUTES))) {
        EstadoProgresoDia.ATRASADA
    } else EstadoProgresoDia.PROXIMA
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeguimientoDiarioTurnoCard(
    solicitud: SolicitudCuidado,
    tareasHoy: List<RegistroTarea>,
    estadoTurno: String,
    fecha: LocalDate,
    estados: Map<String, EstadoProgresoDia>,
    modifier: Modifier = Modifier
) {
    val customColors = CuidaleThemeExtras.customColors
    val isDark = customColors.isDark
    val shadowPalette = CuidaleThemeExtras.shadows
    
    val locale = Locale.forLanguageTag("es-CL")
    val hoyStr = fecha.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", locale))
        .replaceFirstChar { it.titlecase(locale) }

    val totalTareas = tareasHoy.size
    val conteos = tareasHoy.groupingBy { estados[it.id] ?: EstadoProgresoDia.PROXIMA }.eachCount()
    val completadasCount = conteos[EstadoProgresoDia.REALIZADA] ?: 0
    val progreso = if (totalTareas > 0) completadasCount.toFloat() / totalTareas else 0f
    val porcentajeInt = completadasCount * 100 / totalTareas.coerceAtLeast(1)
    val colorRealizadas = EstadoProgresoDia.REALIZADA.color()

    val cardBg = if (isDark) customColors.panelBackground else MaterialTheme.colorScheme.surface
    val borderClr = if (isDark) MaterialTheme.colorScheme.outline.copy(alpha = 0.3f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)

    HardShadowPanel(
        backgroundColor = cardBg,
        shadowColor = shadowPalette.hardShadowPrimary.copy(alpha = if (isDark) 0.25f else 0.15f),
        cornerRadius = 20.dp,
        modifier = modifier.fillMaxWidth().padding(bottom = 12.dp),
        contentPadding = PaddingValues(16.dp)
    ) {
        // --- HEADER CON ICONO Y METADATOS ---
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Analytics,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Seguimiento Diario de Turno",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val (badgeBg, badgeFg) = when (estadoTurno) {
                        "En curso" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                        "Turno finalizado" -> customColors.success.copy(alpha = 0.15f) to customColors.success
                        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = badgeBg,
                        border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = estadoTurno,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Event,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = hoyStr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (solicitud.nombrePaciente.isNotBlank()) {
                        Text("•", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = solicitud.nombrePaciente,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))


        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isDark) Color.White.copy(alpha = 0.04f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                .border(1.dp, borderClr, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (completadasCount == totalTareas && totalTareas > 0) Icons.Default.TaskAlt else Icons.AutoMirrored.Filled.TrendingUp,
                        contentDescription = null,
                        tint = colorRealizadas,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Progreso del día",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorRealizadas.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = "$porcentajeInt% realizado",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = colorRealizadas,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progreso, 0f..1f) }
            ) {
                EstadoProgresoDia.entries.forEach { estado ->
                    val cantidad = conteos[estado] ?: 0
                    if (cantidad > 0) {
                        Box(Modifier.weight(cantidad.toFloat()).fillMaxHeight().background(estado.color()))
                    }
                }
            }
            if (totalTareas > 0) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EstadoProgresoDia.entries.forEach { estado ->
                        val cantidad = conteos[estado] ?: 0
                        if (cantidad > 0) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(8.dp).background(estado.color(), CircleShape))
                                Text("${estado.etiqueta} $cantidad", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            val motivacionTexto = when {
                estadoTurno == "Sin cuidador asignado" -> "Puedes preparar el plan de cuidados mientras asignas a un cuidador."
                estadoTurno == "Servicio por confirmar" -> "El seguimiento de los cuidados comenzará cuando se confirme el servicio y se inicie un turno."
                estadoTurno == "Sin turno programado" -> "Hoy no hay un turno programado. Puedes consultar la agenda."
                estadoTurno == "Turno sin iniciar" -> "El cuidador podrá registrar los cuidados cuando inicie el turno."
                totalTareas == 0 -> "No hay tareas programadas para el día de hoy."
                else -> "Completadas $completadasCount de $totalTareas tareas del turno."
            }
            Text(
                text = motivacionTexto,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // --- BLOQUES DEL DÍA (TIMELINE CAROUSEL) ---
        Spacer(Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ViewTimeline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Bloques Horarios de Hoy",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(Modifier.height(10.dp))

        if (tareasHoy.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                items(tareasHoy.sortedWith(compareBy<RegistroTarea> { it.horarioPrevisto.isBlank() }.thenBy { it.horarioPrevisto }), key = { it.id }) { tarea ->
                    SeguimientoTareaBloqueCard(tarea, estados[tarea.id] ?: EstadoProgresoDia.PROXIMA)
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDark) Color.White.copy(alpha = 0.03f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                border = BorderStroke(1.dp, borderClr),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.EventAvailable,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Sin tareas asignadas para la jornada.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}


@Composable
private fun SeguimientoTareaBloqueCard(
    tarea: RegistroTarea,
    estado: EstadoProgresoDia,
    modifier: Modifier = Modifier
) {
    val estadoColor = estado.color()
    val estadoIcono = when (estado) {
        EstadoProgresoDia.REALIZADA -> Icons.Default.Check
        EstadoProgresoDia.PROXIMA -> Icons.Default.Schedule
        EstadoProgresoDia.ATRASADA -> Icons.Default.Warning
        EstadoProgresoDia.NO_ADMINISTRADA -> Icons.Default.Close
        EstadoProgresoDia.POSPUESTA -> Icons.Default.History
        EstadoProgresoDia.SIN_HORA -> Icons.Default.Event
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, estadoColor.copy(alpha = 0.4f)),
        modifier = modifier.width(170.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Fila superior: Hora y tipo de tarea con icono
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = estadoColor.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = tarea.horarioPrevisto.ifBlank { "Sin hora" },
                        style = MaterialTheme.typography.labelSmall,
                        color = estadoColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = estadoColor.copy(alpha = 0.15f),
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = getIconForTaskType(tarea.tipo),
                            contentDescription = null,
                            tint = estadoColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Título de la tarea
            Text(
                text = tarea.titulo,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.heightIn(min = 36.dp)
            )

            // Chip de estado
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = estadoColor.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = estadoIcono,
                        contentDescription = null,
                        tint = estadoColor,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = estado.etiquetaIndividual,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = estadoColor
                    )
                }
            }
        }
    }
}


@Composable
private fun AccesoSeguimiento(
    titulo: String,
    icono: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier,
    fondo: Color,
    contenido: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 78.dp),
        shape = RoundedCornerShape(16.dp),
        color = fondo,
        contentColor = contenido
    ) {
        Column(
            Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)
        ) {
            Icon(icono, null, Modifier.size(23.dp))
            Text(titulo, style = MaterialTheme.typography.labelMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun TarjetaPlanDeCuidados(
    tarea: Tarea,
    vigenteHoy: Boolean,
    puedeGestionar: Boolean,
    habilitada: Boolean,
    onEditar: () -> Unit,
    onCambiarProgramacion: () -> Unit
) {
    val dosis = tarea.resumenClinico
    val horas = (listOf(tarea.horarioInicio) + tarea.horariosAdicionales)
        .filter { it.isNotBlank() }.distinct().sorted()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = CuidaleThemeExtras.requestSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder)
    ) {
        Column {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { Icon(getIconForTaskType(tarea.tipo), null) },
                headlineContent = { Text(tarea.titulo, fontWeight = FontWeight.SemiBold) },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (tarea.tipo in tiposCuidadosEspeciales) {
                            Text(getTipoTareaLabel(tarea.tipo), style = MaterialTheme.typography.labelMedium)
                        }
                        if (dosis.isNotBlank()) Text(dosis)
                        if (tarea.tipo !in tiposCuidadosEspeciales && horas.isNotEmpty()) {
                            Text(horas.joinToString(" · "), color = MaterialTheme.colorScheme.primary)
                        }
                        Text(getFrecuenciaText(tarea))
                        if (!vigenteHoy) {
                            val hasta = java.time.LocalDate.parse(tarea.vigenteDesde)
                                .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                            Text(if (tarea.activa) "Cambio desde el $hasta" else "Se pausa el $hasta")
                        } else if (!tarea.activa) {
                            Text("Programación pausada")
                        }
                        if (tarea.descripcion.isNotBlank()) Text(tarea.descripcion)
                    }
                }
            )
            if (tarea.tipo in tiposCuidadosEspeciales) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        if (tarea.tipo == TipoTarea.MEDICACION) "Horas de toma" else "Horario programado",
                        style = MaterialTheme.typography.labelLarge
                    )
                    HorasDeToma(horas)
                }
            }
            if (puedeGestionar) {
                Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onEditar, enabled = habilitada) { Text("Editar") }
                    TextButton(onClick = onCambiarProgramacion, enabled = habilitada) {
                        Text(if (tarea.activa) "Pausar" else "Reanudar")
                    }
                }
            }
        }
    }
}