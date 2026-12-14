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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
    val gradient = CuidaleThemeExtras.gradient
    val isRepresentative = currentUserId == solicitud.representanteUid
    val otherUid = if (isRepresentative) solicitud.cuidadorUid ?: "" else solicitud.representanteUid

    var showCreateDialog by remember { mutableStateOf<TipoTarea?>(null) }
    var mostrarMedicamentos by remember { mutableStateOf(false) }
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

    val isCreatingTask = showCreateDialog != null || editingRegistro != null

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

    Scaffold(
        modifier = Modifier.background(CuidaleThemeExtras.screenBackground),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = { 
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                when {
                                    isCreatingTask -> (if (editingRegistro != null) stringResource(R.string.task_edit_title) else stringResource(R.string.task_new_title))
                                    isSelectionMode -> stringResource(R.string.tareas_seleccionadas_count, selectedIds.size)
                                    else -> stringResource(R.string.tareas_titulo_seguimiento_diario)
                                },
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            if (isCreatingTask) {
                                Text(
                                    if (editingRegistro != null) "Edita los detalles de la tarea" else "Nueva tarea para ${solicitud.nombrePaciente}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                            } else if (!isSelectionMode) {
                                Text(solicitud.nombrePaciente, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            if (isSelectionMode) {
                                isSelectionMode = false
                                selectedIds.clear()
                            } else {
                                onNavigateBack()
                            }
                        }) {
                            Icon(if (isSelectionMode) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White)
                        }
                    },
                    actions = {
                        if (!isSelectionMode && !isCreatingTask) {
                            IconButton(onClick = { mostrarMedicamentos = true }) {
                                Icon(Icons.Default.Medication, "Medicamentos", tint = Color.White)
                            }
                        }
                        if (!isSelectionMode && !isCreatingTask) {
                            IconButton(onClick = { onNavigateToHorarios(solicitud) }) {
                                Icon(Icons.Default.DateRange, "Horario del contrato", tint = Color.White)
                            }
                        }
                        if (isRepresentative && !isSelectionMode && tareasHoy.isNotEmpty() && isOnline && !isCreatingTask) {
                            IconButton(onClick = { isSelectionMode = true }) {
                                Icon(Icons.Default.Checklist, stringResource(R.string.tareas_cd_seleccionar), tint = Color.White)
                            }
                        }
                        if (isSelectionMode && selectedIds.isNotEmpty() && isOnline) {
                            IconButton(onClick = { showMassConfirmDialog = true }) {
                                Icon(Icons.Default.CheckCircle, stringResource(R.string.tareas_cd_finalizar), tint = Color.White)
                            }
                            IconButton(onClick = { showMassPostponeDialog = true }) {
                                Icon(Icons.Default.Schedule, stringResource(R.string.tareas_cd_postergar), tint = Color.White)
                            }
                            IconButton(onClick = {
                                val selectedRegistros = tareasHoy.filter { selectedIds.contains(it.id) }
                                val tareaIds = selectedRegistros.map { it.tareaId }.distinct()
                                
                                tareasViewModel.eliminarTareasSeleccionadas(solicitud.id, tareaIds)

                                isSelectionMode = false
                                selectedIds.clear()
                            }) {
                                Icon(Icons.Default.Delete, stringResource(R.string.tareas_cd_eliminar), tint = Color.White)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            }
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (!diaLibre && !isRepresentative && !isSelectionMode && isOnline && !isCreatingTask && (turnoIniciado || estadoTurno == "programado")) {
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
                        containerColor = if (turnoIniciado && todasTareasListas) Color(0xFFE91E63) else Color(0xFF4CAF50),
                        contentColor = Color.White,
                        icon = { Icon(Icons.Default.AssignmentTurnedIn, null) },
                        text = { Text(when {
                            !turnoIniciado -> "Iniciar turno"
                            turnoIniciado && todasTareasListas -> "Finalizar y cobrar turno"
                            else -> "Ver horario"
                        }) }
                    )
                }
                if (!diaLibre && isRepresentative && !isSelectionMode && isOnline && !isCreatingTask) {
                    FloatingActionButton(
                        onClick = { showCreateDialog = TipoTarea.OTRO },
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
                .background(Brush.verticalGradient(listOf(gradient.top, gradient.bottom)))
                .padding(innerPadding)
        ) {



            if (diaLibre) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CuidaleEmptyState(
                        title = "Día libre",
                        subtitle = "Hoy no hay un turno programado para este servicio.",
                        icon = Icons.Default.DateRange
                    )
                }
            } else if (isCreatingTask) {
                val initialTarea = editingRegistro?.let {
                    Tarea(id = it.tareaId, titulo = it.titulo, tipo = it.tipo, horarioInicio = it.horarioPrevisto, descripcion = it.descripcion, frecuencia = it.frecuencia, exigirFoto = it.exigirFoto)
                }
                val plantillas by tareasViewModel.tareasPlantilla.collectAsState()
                TaskCreationScreen(
                    onCancel = { showCreateDialog = null; editingRegistro = null },
                    onConfirm = { nuevaTarea ->
                        if (editingRegistro != null) {
                            val tareaParaActualizar = nuevaTarea.copy(id = editingRegistro!!.tareaId)
                            val updates = mapOf(
                                "titulo" to tareaParaActualizar.titulo,
                                "tipo" to tareaParaActualizar.tipo.name,
                                "horarioPrevisto" to tareaParaActualizar.horarioInicio,
                                "descripcion" to tareaParaActualizar.descripcion,
                                "frecuencia" to tareaParaActualizar.frecuencia.name
                            )
                            com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                .collection("solicitudes").document(solicitud.id)
                                .collection("registros_tareas").document(editingRegistro!!.id)
                                .update(updates)
                            if (tareaParaActualizar.id.isNotEmpty()) {
                                tareasViewModel.agregarTareaAServicio(solicitud.id, tareaParaActualizar)
                            }
                        } else {
                            tareasViewModel.agregarTareaAServicio(solicitud.id, nuevaTarea)
                        }
                        showCreateDialog = null
                        editingRegistro = null
                    },
                    accentColor = MaterialTheme.colorScheme.primary,
                    defaultType = showCreateDialog ?: editingRegistro?.tipo ?: TipoTarea.OTRO,
                    initialTarea = initialTarea,
                    existingTasks = plantillas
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

        if (mostrarMedicamentos) {
            val medicamentos = tareasPlantilla.filter { it.tipo == TipoTarea.MEDICACION }
            AlertDialog(
                onDismissRequest = { mostrarMedicamentos = false },
                title = { Text("Plan de medicamentos") },
                text = {
                    if (medicamentos.isEmpty()) Text("Aún no hay medicamentos planificados para este servicio.")
                    else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        medicamentos.sortedBy { it.horarioInicio }.forEach { med ->
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(med.titulo, fontWeight = FontWeight.Bold)
                                    Text("Dosis: ${med.dosis.ifBlank { "Según indicación" }} ${med.unidades}")
                                    Text("Horario: ${(listOf(med.horarioInicio) + med.horariosAdicionales).filter { it.isNotBlank() }.joinToString(", ")}")
                                    Text(com.example.cuidaleapp.ui.components.getFrecuenciaText(med), style = MaterialTheme.typography.bodySmall)
                                    if (med.descripcion.isNotBlank()) Text(med.descripcion, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { mostrarMedicamentos = false }) { Text("Cerrar") } }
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
        "POSPUESTAS" -> Color.Red
        else -> MaterialTheme.colorScheme.primary
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = { expanded = !expanded },
            color = Color.White.copy(alpha = 0.05f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp, 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    null,
                    tint = Color.White
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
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
        registro.postergada -> Color.Red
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
