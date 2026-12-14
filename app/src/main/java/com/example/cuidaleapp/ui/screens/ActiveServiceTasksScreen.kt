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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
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
    val otherUid = if (isRepresentative) solicitud.cuidadorUid ?: "" else solicitud.representanteUid

    var elegirTipoDeRegistro by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf<TipoTarea?>(null) }
    var mostrarPlan by remember { mutableStateOf(false) }
    var plantillaEditada by remember { mutableStateOf<Tarea?>(null) }
    var mostrarMedicamentos by remember { mutableStateOf(false) }
    var guardandoMedicamento by remember { mutableStateOf(false) }
    var editingRegistro by remember { mutableStateOf<RegistroTarea?>(null) }
    var taskToConfirm by remember { mutableStateOf<RegistroTarea?>(null) }
    var taskToPostpone by remember { mutableStateOf<RegistroTarea?>(null) }
    var postponeReason by remember { mutableStateOf("") }
    var showCobroDialog by remember { mutableStateOf(false) }
    var mostrarHorario by remember(solicitud.id) { mutableStateOf(false) }
    val horarioContrato by observarHorarioContrato(solicitud.id)
    var estadoTurno by remember(solicitud.id) { mutableStateOf("") }
    var fechaTurno by remember(solicitud.id) { mutableStateOf("") }
    val turnoIniciado = estadoTurno == "en_curso"
    val diaLibre = horarioContrato.esDiaLibre(solicitud, HorarioUtils.hoyChile()) && !turnoIniciado
    var registrandoTurno by remember(solicitud.id) { mutableStateOf(false) }
    var comentarioCierre by remember(solicitud.id) { mutableStateOf("") }
    
    var isSelectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var showMassPostponeDialog by remember { mutableStateOf(false) }
    var showMassConfirmDialog by remember { mutableStateOf(false) }

    val isCreatingTask = showCreateDialog != null || editingRegistro != null || plantillaEditada != null

    val scope = rememberCoroutineScope()

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(solicitud.id, isRepresentative, isOnline, horarioContrato.turnos) {
        if (!isRepresentative && isOnline) {
            try {
                val turno = FirebaseFunctionsApi.registrarTurno(solicitud.id, "consultar")
                estadoTurno = turno.estado
                fechaTurno = turno.fecha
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
                val uploaded = tareasViewModel.subirFotoEvidencia(context, uri)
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
    LaunchedEffect(solicitud.id, diaLibre) {
        if (diaLibre) return@LaunchedEffect
        tareasViewModel.cargarTareasServicio(solicitud.id)
        tareasViewModel.generarInstanciasParaHoy(solicitud.id, solicitud.pacienteFichaId)
        tareasViewModel.cargarTareasDelDia(solicitud.id)
        tareasViewModel.iniciarMonitoreoTareas(context)
        tareasViewModel.limpiarEvidenciasViejas(solicitud.id)
        tareasViewModel.cargarTareasAtrasadas(solicitud.id)
    }
    LaunchedEffect(solicitud.id, turnoIniciado, fechaTurno) {
        if (turnoIniciado && fechaTurno.isNotBlank()) tareasViewModel.cargarTareasDelDia(solicitud.id, fechaTurno)
    }

    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            tareasViewModel.clearError()
        }
    }

    androidx.activity.compose.BackHandler(enabled = mostrarMedicamentos || isCreatingTask) {
        if (guardandoMedicamento) return@BackHandler
        if (isCreatingTask) {
            showCreateDialog = null
            editingRegistro = null
            plantillaEditada = null
        } else mostrarMedicamentos = false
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
                                    showCreateDialog == TipoTarea.MEDICACION -> "Nuevo medicamento"
                                    plantillaEditada?.tipo == TipoTarea.MEDICACION -> "Editar medicamento"
                                    mostrarMedicamentos -> "Medicamentos"
                                    isCreatingTask -> (if (editingRegistro != null) stringResource(R.string.task_edit_title) else stringResource(R.string.task_new_title))
                                    isSelectionMode -> stringResource(R.string.tareas_seleccionadas_count, selectedIds.size)
                                    else -> "Seguimiento diario"
                                },
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (isCreatingTask && showCreateDialog != TipoTarea.MEDICACION && plantillaEditada?.tipo != TipoTarea.MEDICACION) {
                                Text(
                                    if (editingRegistro != null) "Edita los detalles de la tarea" else "Nueva tarea para ${solicitud.nombrePaciente}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else if (!isSelectionMode) {
                                Text(solicitud.nombrePaciente, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(enabled = !guardandoMedicamento, onClick = {
                            if (isSelectionMode) {
                                isSelectionMode = false
                                selectedIds.clear()
                            } else if (isCreatingTask) {
                                showCreateDialog = null
                                editingRegistro = null
                                plantillaEditada = null
                            } else if (mostrarMedicamentos) {
                                mostrarMedicamentos = false
                            } else {
                                onNavigateBack()
                            }
                        }) {
                            Icon(if (isSelectionMode) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack, null, tint = MaterialTheme.colorScheme.onSurface)
                        }
                    },
                    actions = {
                        if (isRepresentative && !isSelectionMode && tareasHoy.isNotEmpty() && isOnline && !isCreatingTask && !mostrarMedicamentos) {
                            IconButton(onClick = { isSelectionMode = true }) {
                                Icon(Icons.Default.Checklist, stringResource(R.string.tareas_cd_seleccionar), tint = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (isSelectionMode && selectedIds.isNotEmpty() && isOnline) {
                            IconButton(onClick = { showMassConfirmDialog = true }) {
                                Icon(Icons.Default.CheckCircle, stringResource(R.string.tareas_cd_finalizar), tint = MaterialTheme.colorScheme.onSurface)
                            }
                            IconButton(onClick = { showMassPostponeDialog = true }) {
                                Icon(Icons.Default.Schedule, stringResource(R.string.tareas_cd_postergar), tint = MaterialTheme.colorScheme.onSurface)
                            }
                            IconButton(onClick = {
                                val selectedRegistros = tareasHoy.filter { selectedIds.contains(it.id) }
                                val tareaIds = selectedRegistros.map { it.tareaId }.distinct()
                                
                                tareasViewModel.eliminarTareasSeleccionadas(solicitud.id, tareaIds)

                                isSelectionMode = false
                                selectedIds.clear()
                            }) {
                                Icon(Icons.Default.Delete, stringResource(R.string.tareas_cd_eliminar), tint = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
                if (!isSelectionMode && !isCreatingTask && !mostrarMedicamentos) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isRepresentative) {
                            AccesoSeguimiento("Plan", Icons.AutoMirrored.Filled.FormatListBulleted,
                                Modifier.weight(1f), MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer) { mostrarPlan = true }
                        }
                        AccesoSeguimiento("Medicamentos", Icons.Default.Medication,
                            Modifier.weight(1.4f), MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer) { mostrarMedicamentos = true }
                        AccesoSeguimiento("Horarios", Icons.Default.DateRange,
                            Modifier.weight(1f), MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer) { onNavigateToHorarios(solicitud) }
                    }
                }
            }
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (!diaLibre && !isRepresentative && !isSelectionMode && isOnline && !isCreatingTask && !mostrarMedicamentos && (turnoIniciado || estadoTurno == "programado")) {
                    val todasTareasListas = tareasHoy.isNotEmpty() && tareasHoy.all { it.completada }
                    ExtendedFloatingActionButton(
                        onClick = {
                            if (!registrandoTurno) {
                                when {
                                    !turnoIniciado -> {
                                        scope.launch {
                                            registrandoTurno = true
                                            try {
                                                val turno = FirebaseFunctionsApi.registrarTurno(solicitud.id, "iniciar")
                                                estadoTurno = turno.estado
                                                fechaTurno = turno.fecha
                                            } catch (e: Exception) {
                                                if (e is kotlinx.coroutines.CancellationException) throw e
                                                snackbarHostState.showSnackbar(e.message ?: "No se pudo iniciar el turno.")
                                            } finally {
                                                registrandoTurno = false
                                            }
                                        }
                                    }
                                    todasTareasListas -> {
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
                            !turnoIniciado -> "Iniciar turno"
                            turnoIniciado && todasTareasListas -> "Finalizar y cobrar turno"
                            else -> "Ver horario"
                        }) }
                    )
                }
                if (isRepresentative && !isSelectionMode && isOnline && !isCreatingTask && !mostrarMedicamentos) {
                    FloatingActionButton(
                        onClick = { elegirTipoDeRegistro = true },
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



            if (mostrarMedicamentos && !isCreatingTask) {
                val hoy = HorarioUtils.hoyChile().toString()
                val medicamentos = tareasPlantilla.mapNotNull { tarea ->
                    if (!isRepresentative && tarea.vigenteDesde > hoy) tarea.versionAnterior else tarea
                }.filter { it.activa && it.tipo == TipoTarea.MEDICACION }.sortedBy { it.horarioInicio }
                val crearMedicamento = { showCreateDialog = TipoTarea.MEDICACION }
                if (medicamentos.isEmpty()) {
                    if (!isOnline) {
                        OfflinePlaceholder(subtitle = stringResource(R.string.tareas_offline_subtitle))
                    } else {
                        CuidalePlaceholder(
                            title = "Sin medicamentos planificados",
                            subtitle = if (isRepresentative) {
                                "Añade un medicamento para programar sus tomas."
                            } else {
                                "Aquí aparecerán los medicamentos programados para el cuidado."
                            },
                            icon = Icons.Default.Medication,
                            actionText = if (isRepresentative) "Añadir medicamento" else null,
                            onActionClick = if (isRepresentative) crearMedicamento else null
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (isRepresentative) item {
                            Button(
                                enabled = isOnline,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = crearMedicamento
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Añadir medicamento")
                            }
                        }
                        items(medicamentos, key = { it.id }) { med ->
                            val dosis = listOf(med.dosis, med.unidades)
                                .filter { it.isNotBlank() }.joinToString(" ")
                            val horas = (listOf(med.horarioInicio) + med.horariosAdicionales)
                                .filter { it.isNotBlank() }.distinct().sorted().joinToString(" · ")
                            Surface(
                                color = CuidaleThemeExtras.requestSurface,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder)
                            ) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    headlineContent = { Text(med.titulo, fontWeight = FontWeight.SemiBold) },
                                    leadingContent = {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                        ) {
                                            Icon(Icons.Default.Medication, null, Modifier.padding(12.dp))
                                        }
                                    },
                                    supportingContent = {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            if (dosis.isNotBlank()) Text(dosis)
                                            if (horas.isNotBlank()) {
                                                Text(horas, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                            }
                                            Text(getFrecuenciaText(med))
                                            if (med.descripcion.isNotBlank()) Text(med.descripcion)
                                        }
                                    },
                                    trailingContent = if (isRepresentative) {
                                        {
                                            IconButton(enabled = isOnline, onClick = { plantillaEditada = med }) {
                                                Icon(Icons.Default.Edit, "Editar ${med.titulo}")
                                            }
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                }
            } else if (diaLibre && !isCreatingTask) {
                DiaLibreSeguimiento(
                    cantidadTareas = tareasPlantilla.count { it.activa && it.tipo != TipoTarea.MEDICACION },
                    puedePlanificar = isRepresentative,
                    onPlan = { mostrarPlan = true },
                    onAgenda = { onNavigateToHorarios(solicitud) }
                )
            } else if (isCreatingTask) {
                val initialTarea = plantillaEditada ?: editingRegistro?.let {
                    tareasPlantilla.find { tarea -> tarea.id == it.tareaId } ?:
                    Tarea(id = it.tareaId, titulo = it.titulo, tipo = it.tipo, horarioInicio = it.horarioPrevisto, descripcion = it.descripcion, frecuencia = it.frecuencia, exigirFoto = it.exigirFoto)
                }
                val plantillas by tareasViewModel.tareasPlantilla.collectAsState()
                if (initialTarea?.tipo == TipoTarea.MEDICACION || showCreateDialog == TipoTarea.MEDICACION) {
                    FormularioMedicamento(
                        inicial = initialTarea,
                        puedeGuardar = isOnline,
                        guardando = guardandoMedicamento,
                        onCancelar = {
                            showCreateDialog = null
                            editingRegistro = null
                            plantillaEditada = null
                        },
                        onGuardar = { medicamento ->
                            if (!guardandoMedicamento) {
                                guardandoMedicamento = true
                                tareasViewModel.agregarTareaAServicio(solicitud.id, medicamento) { guardado ->
                                    guardandoMedicamento = false
                                    if (guardado) {
                                        showCreateDialog = null
                                        editingRegistro = null
                                        plantillaEditada = null
                                    }
                                }
                            }
                        }
                    )
                } else TaskCreationScreen(
                    onCancel = { showCreateDialog = null; editingRegistro = null; plantillaEditada = null },
                    onConfirm = { nuevaTarea ->
                        tareasViewModel.agregarTareaAServicio(solicitud.id, nuevaTarea)
                        plantillaEditada = null
                        showCreateDialog = null
                        editingRegistro = null
                    },
                    accentColor = MaterialTheme.colorScheme.primary,
                    defaultType = showCreateDialog ?: editingRegistro?.tipo ?: TipoTarea.OTRO,
                    initialTarea = initialTarea,
                    existingTasks = plantillas,
                    mostrarCategoriaMedicamento = false
                )
            } else if (!isOnline && tareasHoy.isEmpty()) {
                OfflinePlaceholder(subtitle = stringResource(R.string.tareas_offline_subtitle))
            } else if (tareasHoy.isEmpty()) {
                EmptyPlaceholder(stringResource(R.string.tareas_vacio_hoy))
            } else {
                Column {
                    if (!isRepresentative && !turnoIniciado) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    when (estadoTurno) {
                                        "cerrado" -> "Salida registrada para hoy."
                                        "programado" -> "Tu turno de hoy está confirmado."
                                        else -> "Esperando turno aceptado para hoy."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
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
                            SeguimientoDiarioTurnoCard(solicitud = solicitud, tareasHoy = tareasHoy)
                        }

                        val completadas = tareasHoy.filter { it.completada }
                        val pospuestas = tareasHoy.filter { it.postergada && !it.completada }
                        val pendientes = tareasHoy.filter { !it.completada && !it.postergada }

                        if (tareasAtrasadas.isNotEmpty()) {
                            item {
                                TaskExpandableSection(
                                    title = stringResource(R.string.tareas_seccion_atrasadas),
                                    count = tareasAtrasadas.size,
                                    tasks = tareasAtrasadas,
                                    solicitud = solicitud,
                                    currentUserId = currentUserId,
                                    otherUid = otherUid,
                                    isRepresentative = isRepresentative,
                                    isSelectionMode = isSelectionMode,
                                    selectedIds = selectedIds,
                                    isOnline = isOnline,
                                    tareasViewModel = tareasViewModel,
                                    onNavigateToChat = onNavigateToChat,
                                    onConfirmTask = { taskToConfirm = it },
                                    onPostponeTask = { taskToPostpone = it },
                                    onEditTask = { editingRegistro = it },
                                    onToggleSelection = { id ->
                                        if (selectedIds.contains(id)) selectedIds.remove(id)
                                        else selectedIds.add(id)
                                    },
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
                                title = stringResource(R.string.chat_task_pending),
                                count = pendientes.size,
                                tasks = pendientes,
                                solicitud = solicitud,
                                currentUserId = currentUserId,
                                otherUid = otherUid,
                                isRepresentative = isRepresentative,
                                isSelectionMode = isSelectionMode,
                                selectedIds = selectedIds,
                                isOnline = isOnline,
                                tareasViewModel = tareasViewModel,
                                onNavigateToChat = onNavigateToChat,
                                onConfirmTask = { taskToConfirm = it },
                                onPostponeTask = { taskToPostpone = it },
                                onEditTask = { editingRegistro = it },
                                onToggleSelection = { id ->
                                    if (selectedIds.contains(id)) selectedIds.remove(id)
                                    else selectedIds.add(id)
                                },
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
                                title = stringResource(R.string.chat_task_completed),
                                count = completadas.size,
                                tasks = completadas,
                                solicitud = solicitud,
                                currentUserId = currentUserId,
                                otherUid = otherUid,
                                isRepresentative = isRepresentative,
                                isSelectionMode = isSelectionMode,
                                selectedIds = selectedIds,
                                isOnline = isOnline,
                                tareasViewModel = tareasViewModel,
                                onNavigateToChat = onNavigateToChat,
                                onConfirmTask = { taskToConfirm = it },
                                onPostponeTask = { taskToPostpone = it },
                                onEditTask = { editingRegistro = it },
                                onToggleSelection = { id ->
                                    if (selectedIds.contains(id)) selectedIds.remove(id)
                                    else selectedIds.add(id)
                                },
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
                                title = stringResource(R.string.chat_task_postponed),
                                count = pospuestas.size,
                                tasks = pospuestas,
                                solicitud = solicitud,
                                currentUserId = currentUserId,
                                otherUid = otherUid,
                                isRepresentative = isRepresentative,
                                isSelectionMode = isSelectionMode,
                                selectedIds = selectedIds,
                                isOnline = isOnline,
                                tareasViewModel = tareasViewModel,
                                onNavigateToChat = onNavigateToChat,
                                onConfirmTask = { taskToConfirm = it },
                                onPostponeTask = { taskToPostpone = it },
                                onEditTask = { editingRegistro = it },
                                onToggleSelection = { id ->
                                    if (selectedIds.contains(id)) selectedIds.remove(id)
                                    else selectedIds.add(id)
                                },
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

        if (showMassConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showMassConfirmDialog = false },
                title = { Text(stringResource(R.string.tareas_confirm_finalizar_titulo)) },
                text = { Text(stringResource(R.string.tareas_confirm_finalizar_mensaje, selectedIds.size)) },
                confirmButton = {
                    Button(onClick = {
                        tareasViewModel.completarMultiplesTareas(solicitud.id, selectedIds.toList(), currentUserId, otherUid)
                        isSelectionMode = false
                        selectedIds.clear()
                        showMassConfirmDialog = false
                    }) { Text(stringResource(R.string.tareas_confirm_si_finalizar)) }
                },
                dismissButton = {
                    TextButton(onClick = { showMassConfirmDialog = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            )
        }

        if (showMassPostponeDialog) {
            var massPostponeReason by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showMassPostponeDialog = false },
                title = { Text(stringResource(R.string.tareas_postergar_seleccion_titulo)) },
                text = {
                    Column {
                        Text(stringResource(R.string.tareas_postergar_seleccion_mensaje, selectedIds.size))
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = massPostponeReason,
                            onValueChange = { massPostponeReason = it },
                            placeholder = { Text(stringResource(R.string.tareas_postergar_placeholder_masiva)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            tareasViewModel.postergarMultiplesTareas(solicitud.id, selectedIds.toList(), massPostponeReason, currentUserId, otherUid)
                            isSelectionMode = false
                            selectedIds.clear()
                            showMassPostponeDialog = false
                        },
                        enabled = massPostponeReason.isNotBlank()
                    ) { Text(stringResource(R.string.tareas_postergar_todas)) }
                },
                dismissButton = {
                    TextButton(onClick = { showMassPostponeDialog = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            )
        }

        if (elegirTipoDeRegistro && isRepresentative) {
            AlertDialog(
                onDismissRequest = { elegirTipoDeRegistro = false },
                title = { Text("Agregar al plan") },
                text = {
                    Column {
                        TextButton(onClick = {
                            elegirTipoDeRegistro = false
                            showCreateDialog = TipoTarea.OTRO
                        }) { Text("Nueva tarea") }
                        TextButton(onClick = {
                            elegirTipoDeRegistro = false
                            showCreateDialog = TipoTarea.MEDICACION
                        }) { Text("Nuevo medicamento") }
                    }
                },
                confirmButton = { TextButton(onClick = { elegirTipoDeRegistro = false }) { Text("Cancelar") } }
            )
        }

        if (mostrarPlan && isRepresentative) {
            AlertDialog(
                onDismissRequest = { mostrarPlan = false },
                title = { Text("Plan de tareas") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (tareasPlantilla.isEmpty()) Text("Aún no hay tareas planificadas.")
                        tareasPlantilla.filter { it.activa }.sortedBy { it.titulo }.forEach { tarea ->
                            TextButton(enabled = isOnline, onClick = {
                                plantillaEditada = tarea
                                mostrarPlan = false
                            }) { Text(tarea.titulo) }
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = isOnline, onClick = {
                        mostrarPlan = false
                        elegirTipoDeRegistro = true
                    }) { Text("Nueva tarea") }
                },
                dismissButton = { TextButton(onClick = { mostrarPlan = false }) { Text("Cerrar") } }
            )
        }

        if (taskToConfirm != null) {
            val fotoRequerida = (taskToConfirm?.exigirFoto == true) || solicitud.exigirFotoTareas
            AlertDialog(
                onDismissRequest = {
                    taskToConfirm = null
                    photoEvidenceUri = null
                    photoEvidenceUrl = null
                    photoEvidencePath = null
                },
                title = { Text(stringResource(R.string.tareas_finalizar_tarea_titulo)) },
                text = {
                    Column {
                        Text(stringResource(R.string.tareas_finalizar_tarea_mensaje, taskToConfirm?.titulo ?: ""))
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
                    ) { Text(stringResource(R.string.tareas_confirm_si_finalizar)) }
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

        if (taskToPostpone != null) {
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
                                estadoTurno = "cerrado"
                                tareasViewModel.generarInformeFinal(solicitud.id, currentUserId, comentarioCierre, otherUid, turno.fecha) {}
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
fun TaskExpandableSection(
    title: String,
    count: Int,
    tasks: List<RegistroTarea>,
    solicitud: SolicitudCuidado,
    currentUserId: String,
    otherUid: String,
    isRepresentative: Boolean,
    isSelectionMode: Boolean,
    selectedIds: List<String>,
    isOnline: Boolean,
    tareasViewModel: TareasViewModel,
    onNavigateToChat: (String, String, String?) -> Unit,
    onConfirmTask: (RegistroTarea) -> Unit,
    onPostponeTask: (RegistroTarea) -> Unit,
    onEditTask: (RegistroTarea) -> Unit,
    onToggleSelection: (String) -> Unit = {},
    onShareInChat: (RegistroTarea) -> Unit = {}
) {
    val fallbackTarea = stringResource(R.string.tareas_fallback_tarea)
    var expanded by remember { mutableStateOf(title == "PENDIENTES") }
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
                            isSelected = selectedIds.contains(registro.id),
                            isSelectionMode = isSelectionMode,
                            isOnline = isOnline,
                            isRepresentative = isRepresentative,
                            onToggleSelection = { onToggleSelection(registro.id) },
                            onToggleStatus = { completed ->
                                if (isOnline) {
                                    if (completed) onConfirmTask(registro)
                                    else tareasViewModel.marcarTareaCompletada(solicitud.id, registro.id, false, currentUserId)
                                }
                            },
                            onPostpone = if (!isRepresentative && isOnline) { { onPostponeTask(registro) } } else null,
                            onEdit = if (isRepresentative && isOnline) { 
                                if (registro.completada) null else { { onEditTask(registro) } }
                            } else null,
                            onAsk = {
                                if (otherUid.isNotBlank()) {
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
                                }
                            },
                            onShareInChat = { onShareInChat(registro) },
                            onAddObservation = { text, isRep ->
                                tareasViewModel.guardarObservacionTarea(solicitud.id, registro.id, text, isRep)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DailyTaskCard(
    registro: RegistroTarea,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    isOnline: Boolean = true,
    isRepresentative: Boolean = false,
    onToggleSelection: () -> Unit,
    onToggleStatus: (Boolean) -> Unit,
    onPostpone: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onAsk: (() -> Unit)? = null,
    onShareInChat: (() -> Unit)? = null,
    onAddObservation: ((String, Boolean) -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    var showObservationDialog by remember { mutableStateOf(false) }
    var observationInput by remember { mutableStateOf("") }

    val statusColor = when {
        registro.completada -> Color(0xFF4CAF50)
        registro.postergada -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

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
            if (isSelected) 2.dp else 1.dp,
            if (isSelected) statusColor else CuidaleThemeExtras.requestBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { 
                if (isSelectionMode) onToggleSelection() else expanded = !expanded 
            }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isSelectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelection() },
                        colors = CheckboxDefaults.colors(checkedColor = statusColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }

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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.tareas_horario, registro.horarioPrevisto),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (registro.completada && registro.postergada) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.tareas_estado_con_retraso),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFFA000),
                                fontWeight = FontWeight.Bold
                            )
                        } else if (registro.postergada) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.tareas_estado_postergada),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.Red,
                                fontWeight = FontWeight.Bold
                            )
                        } else if (!registro.completada) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.tareas_estado_pendiente),
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (!isSelectionMode) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                        Checkbox(
                            checked = registro.completada,
                            onCheckedChange = if (isOnline) onToggleStatus else null,
                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFF4CAF50)),
                            enabled = isOnline,
                            modifier = Modifier.size(24.dp)
                        )
                    }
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

                    if (registro.postergada && registro.motivoPostergacion.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Schedule, null, tint = Color.Red, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.tareas_postergada_a_las, registro.fechaPostergacion?.toDate()?.let {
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
                        if (onEdit != null) {
                            TextButton(onClick = onEdit) {
                                Icon(Icons.Default.Edit, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.tareas_editar))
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

@Composable
fun SeguimientoDiarioTurnoCard(
    solicitud: SolicitudCuidado,
    tareasHoy: List<RegistroTarea>,
    modifier: Modifier = Modifier
) {
    val customColors = CuidaleThemeExtras.customColors
    val isDark = customColors.isDark
    val shadowPalette = CuidaleThemeExtras.shadows
    
    val hoyStr = remember {
        java.time.LocalDate.now().format(
            java.time.format.DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", java.util.Locale("es", "ES"))
        ).replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale("es", "ES")) else it.toString() }
    }

    val totalTareas = tareasHoy.size
    val completadasCount = tareasHoy.count { it.completada }
    val pospuestasCount = tareasHoy.count { it.postergada && !it.completada }
    val pendientesCount = tareasHoy.count { !it.completada && !it.postergada }
    val progreso = if (totalTareas > 0) completadasCount.toFloat() / totalTareas else 0f
    val porcentajeInt = (progreso * 100).toInt()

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Seguimiento Diario de Turno",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    // Badge de estado global del día
                    val (badgeText, badgeBg, badgeFg) = when {
                        totalTareas == 0 -> Triple("Sin tareas", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                        completadasCount == totalTareas -> Triple("Completado", customColors.success.copy(alpha = 0.15f), customColors.success)
                        completadasCount > 0 -> Triple("En curso", MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), MaterialTheme.colorScheme.primary)
                        else -> Triple("Pendiente", customColors.warning.copy(alpha = 0.15f), customColors.warning)
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = badgeBg,
                        border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = badgeText,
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

        // --- TARJETAS DE MÉTRICAS RÁPIDAS (RESUMEN EN CHIPS) ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SeguimientoStatMiniChip(
                label = "Total",
                count = totalTareas,
                icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            SeguimientoStatMiniChip(
                label = "Listas",
                count = completadasCount,
                icon = Icons.Default.CheckCircle,
                accentColor = customColors.success,
                modifier = Modifier.weight(1f)
            )
            SeguimientoStatMiniChip(
                label = "Pendientes",
                count = pendientesCount,
                icon = Icons.Default.Schedule,
                accentColor = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f)
            )
            SeguimientoStatMiniChip(
                label = "Pospuestas",
                count = pospuestasCount,
                icon = Icons.Default.Update,
                accentColor = customColors.warning,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(16.dp))

        // --- BARRA DE PROGRESO MODERNA Y MENSAJE INFORMATIVO ---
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
                        tint = if (completadasCount == totalTareas && totalTareas > 0) customColors.success else MaterialTheme.colorScheme.primary,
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
                    color = if (completadasCount == totalTareas && totalTareas > 0) customColors.success.copy(alpha = 0.15f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = "$porcentajeInt%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (completadasCount == totalTareas && totalTareas > 0) customColors.success else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = { progreso },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (completadasCount == totalTareas && totalTareas > 0) customColors.success else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            )

            Spacer(Modifier.height(6.dp))

            val motivacionTexto = when {
                totalTareas == 0 -> "No hay tareas programadas para el día de hoy."
                completadasCount == totalTareas -> "¡Excelente! Has completado todas las tareas del turno."
                completadasCount > 0 -> "Completadas $completadasCount de $totalTareas tareas del turno."
                else -> "Turno iniciado. Completa o posterga las tareas según corresponda."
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
                items(tareasHoy.sortedBy { it.horarioPrevisto }) { tarea ->
                    SeguimientoTareaBloqueCard(tarea = tarea)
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
private fun SeguimientoStatMiniChip(
    label: String,
    count: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accentColor.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SeguimientoTareaBloqueCard(
    tarea: RegistroTarea,
    modifier: Modifier = Modifier
) {
    val customColors = CuidaleThemeExtras.customColors
    val estadoColor = when {
        tarea.completada -> customColors.success
        tarea.postergada -> customColors.warning
        else -> MaterialTheme.colorScheme.primary
    }

    val estadoTexto = when {
        tarea.completada -> "Completada"
        tarea.postergada -> "Pospuesta"
        else -> "Pendiente"
    }

    val estadoIcono = when {
        tarea.completada -> Icons.Default.Check
        tarea.postergada -> Icons.Default.History
        else -> Icons.Default.Schedule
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
                        text = tarea.horarioPrevisto.ifEmpty { "09:00" },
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
                        text = estadoTexto,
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
private fun DiaLibreSeguimiento(
    cantidadTareas: Int,
    puedePlanificar: Boolean,
    onPlan: () -> Unit,
    onAgenda: () -> Unit
) {
    val colores = MaterialTheme.colorScheme
    val hoy = HorarioUtils.hoyChile()
    val fecha = hoy.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es-CL")))
        .replaceFirstChar { it.uppercase() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 90.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(colores.primaryContainer, colores.surfaceContainerHigh)))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = colores.surface, contentColor = colores.primary) {
                    Column(Modifier.width(60.dp).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.DateRange, null, Modifier.size(17.dp))
                        Text(hoy.dayOfMonth.toString(), style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(fecha, style = MaterialTheme.typography.labelLarge, color = colores.onPrimaryContainer)
                    Text("Día libre", style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold, color = colores.onPrimaryContainer)
                }
            }
            Text("Hoy no hay turno programado.", color = colores.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onAgenda) {
                Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Ver agenda")
            }
        }
        if (puedePlanificar) {
            OutlinedCard(onClick = onPlan, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                ListItem(
                    headlineContent = { Text("Plan de tareas") },
                    supportingContent = {
                        Text(when (cantidadTareas) {
                            0 -> "Sin tareas planificadas"
                            1 -> "1 tarea planificada"
                            else -> "$cantidadTareas tareas planificadas"
                        })
                    },
                    leadingContent = { Icon(Icons.AutoMirrored.Filled.FormatListBulleted, null, tint = colores.primary) },
                    trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }
    }
}
