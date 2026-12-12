package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.HistorialServicio
import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.viewmodel.SolicitudViewModel
import com.example.cuidaleapp.utils.DateUtils
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorialScreen(
    viewModel: SolicitudViewModel,
    userData: UserData,
    onNavigateBack: () -> Unit,
    onViewProfile: (String) -> Unit,
    onViewAgenda: (HistorialServicio) -> Unit
) {
    val historial by viewModel.historial.collectAsState()
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    
    var sortOrder by remember { mutableStateOf("fecha_desc") }
    var showSortMenu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.migrarCalificacionesHistoricas() }

    val sortedHistorial = remember(historial, sortOrder) {
        when (sortOrder) {
            "fecha_desc" -> historial.sortedByDescending { it.fechaTermino }
            "fecha_asc" -> historial.sortedBy { it.fechaTermino }
            "calificacion" -> historial.sortedByDescending { it.calificacion ?: 0.0 }
            "paciente_alf" -> historial.sortedBy { it.pacienteNombre }
            "aceptacion" -> historial.sortedByDescending { it.aceptadoAt }
            else -> historial
        }
    }

    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDialog = false },
            title = { Text(stringResource(R.string.historial_borrar_todo_titulo)) },
            text = { Text(stringResource(R.string.historial_borrar_todo_mensaje)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.borrarTodoElHistorial(userData.rol)
                    showDeleteAllDialog = false
                }) { Text(stringResource(R.string.historial_borrar_todo_accion), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.historial_titulo), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.Default.Sort, stringResource(R.string.historial_ordenar))
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.historial_orden_recientes)) },
                                onClick = { sortOrder = "fecha_desc"; showSortMenu = false },
                                leadingIcon = { Icon(Icons.Default.History, null) }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.historial_orden_antiguos)) },
                                onClick = { sortOrder = "fecha_asc"; showSortMenu = false },
                                leadingIcon = { Icon(Icons.Default.Update, null) }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.historial_orden_calificacion)) },
                                onClick = { sortOrder = "calificacion"; showSortMenu = false },
                                leadingIcon = { Icon(Icons.Default.Star, null) }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.historial_orden_paciente)) },
                                onClick = { sortOrder = "paciente_alf"; showSortMenu = false },
                                leadingIcon = { Icon(Icons.Default.SortByAlpha, null) }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.historial_orden_aceptacion)) },
                                onClick = { sortOrder = "aceptacion"; showSortMenu = false },
                                leadingIcon = { Icon(Icons.Default.CheckCircle, null) }
                            )
                        }
                    }
                    if (historial.isNotEmpty()) {
                        IconButton(onClick = { showDeleteAllDialog = true }) {
                            Icon(Icons.Default.DeleteSweep, stringResource(R.string.historial_borrar_todo), tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {

            Box(Modifier.fillMaxSize()) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = sortedHistorial.isEmpty(),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    com.example.cuidaleapp.ui.components.CuidaleEmptyState(
                        title = stringResource(R.string.historial_vacio),
                        subtitle = "",
                        icon = Icons.Default.History,
                        containerColor = Color.Transparent
                    )
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(sortedHistorial, key = { it.id }) { item ->
                        HistorialCard(
                            item = item,
                            role = userData.rol,
                            onDelete = { viewModel.eliminarDelHistorial(item.id, userData.rol) },
                            onViewProfile = { uid -> onViewProfile(uid) },
                            onViewAgenda = { onViewAgenda(item) },
                            modifier = Modifier.animateItem(),
                            onRate = { rating, obs ->
                                viewModel.calificarServicio(item.id, rating, obs)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HistorialCard(
    item: HistorialServicio,
    role: String,
    onDelete: () -> Unit,
    onViewProfile: (String) -> Unit,
    onRate: (Double, String) -> Unit,
    onViewAgenda: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val estadoFinal = item.estadoFinal ?: if (item.montoPagado != null || item.cobroId != null) "pagada" else "finalizada"
    val (estado, indicador, fondoEstado) = when (estadoFinal) {
        "pagada", "pagado" -> Triple("Pagada", CuidaleThemeExtras.customColors.success, CuidaleThemeExtras.successContainer)
        "cancelada", "rechazada" -> Triple(estadoFinal.replaceFirstChar { it.uppercase() }, colors.error, colors.errorContainer)
        "finalizada", "completada" -> Triple("Finalizada", colors.primary, colors.primaryContainer)
        else -> Triple(estadoFinal.replaceFirstChar { it.uppercase() }, colors.onSurfaceVariant, colors.surfaceVariant)
    }
    val currentRating = if (role == "representante") item.calificacion else item.calificacionCuidador
    val currentObs = if (role == "representante") item.observacionCalificacion else item.observacionCuidador
    var showRatingDialog by remember { mutableStateOf(false) }
    var ratingVal by remember { mutableStateOf(currentRating ?: 5.0) }
    var obsVal by remember { mutableStateOf(currentObs) }

    if (showRatingDialog) {
        AlertDialog(
            onDismissRequest = { showRatingDialog = false },
            title = { Text(stringResource(R.string.historial_dialogo_titulo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.historial_dialogo_pregunta))
                    Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                        (1..5).forEach { estrella ->
                            IconButton(onClick = { ratingVal = estrella.toDouble() }) {
                                Icon(
                                    if (estrella <= ratingVal) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = "$estrella estrellas",
                                    tint = Color(0xFFFFB300),
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                    }
                    Text("La reseña es pública y no se puede editar después.", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    OutlinedTextField(
                        value = obsVal,
                        onValueChange = { obsVal = it },
                        label = { Text(stringResource(R.string.historial_dialogo_observaciones)) }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRate(ratingVal, obsVal)
                    showRatingDialog = false
                }) { Text(stringResource(R.string.historial_guardar)) }
            },
            dismissButton = {
                TextButton(onClick = { showRatingDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    HardShadowPanel(
        modifier = modifier,
        backgroundColor = CuidaleThemeExtras.customColors.panelBackground,
        shadowColor = Color.Black.copy(alpha = 0.05f)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (estadoFinal == "cancelada" || estadoFinal == "rechazada") Icons.Default.Cancel else Icons.Default.TaskAlt,
                    null,
                    tint = indicador,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val dateTermino = item.fechaEfectivaTermino?.let { fecha ->
                        runCatching {
                            java.time.LocalDate.parse(fecha).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        }.getOrNull()
                    } ?: DateUtils.formatDate(item.fechaTermino?.toDate()?.time)
                    val dateInicio = DateUtils.formatDate(item.fechaInicio?.toDate()?.time)
                    
                    Text("Inicio de Contrato: $dateInicio", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    Text(stringResource(R.string.historial_periodo_formato, dateInicio, dateTermino), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, null, tint = colors.error.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                }
            }
            
            Spacer(modifier = Modifier.height(8.dp))
            CuidaleStatusBadge(text = estado, indicator = indicador, container = fondoEstado)
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = colors.onSurface.copy(alpha = 0.05f))
            Spacer(modifier = Modifier.height(16.dp))

            CuidaleDetailRow(Icons.Default.FamilyRestroom, stringResource(R.string.historial_paciente), stringResource(R.string.historial_paciente_con_edad, item.pacienteNombre, item.pacienteEdad))
            CuidaleDetailRow(Icons.Default.Person, stringResource(R.string.historial_representante), item.representanteNombre)
            
            if (role == "representante") {
                CuidaleDetailRow(Icons.Default.MedicalServices, stringResource(R.string.historial_cuidador), item.cuidadorNombre)
                CuidaleDetailRow(Icons.Default.School, stringResource(R.string.historial_especialidad), item.cuidadorEspecialidad)
            } else {
                val censoredPhone = if (item.representanteTelefono.length >= 4) {
                    "*******" + item.representanteTelefono.takeLast(4)
                } else if (item.representanteTelefono.isNotEmpty()) {
                    item.representanteTelefono
                } else stringResource(R.string.historial_no_registrado)
                
                if (item.representanteTelefono.isNotEmpty()) {
                    CuidaleDetailRow(Icons.Default.Phone, stringResource(R.string.historial_telefono), censoredPhone)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (item.solicitudId.isNotBlank()) {
                OutlinedButton(onClick = onViewAgenda, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.DateRange, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Ver días y turnos")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                color = colors.primary.copy(alpha = 0.05f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Star, null, tint = Color(0xFFFFB300), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (currentRating != null) {
                                    stringResource(R.string.historial_calificacion_formato, currentRating.toString())
                                } else {
                                    stringResource(R.string.historial_sin_calificacion)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (currentRating == null) {
                            TextButton(onClick = { showRatingDialog = true }) {
                                Text(stringResource(R.string.historial_calificar))
                            }
                        }
                    }
                    if (currentObs.isNotEmpty()) {
                        Text(
                            text = currentObs,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    val otherRating = if (role == "representante") item.calificacionCuidador else item.calificacion
                    val otherObs = if (role == "representante") item.observacionCuidador else item.observacionCalificacion
                    val otherTitle = if (role == "representante") "Calificación del cuidador hacia ti:" else "Calificación del representante:"

                    if (otherRating != null || otherObs.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = colors.onSurface.copy(alpha = 0.05f))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(otherTitle, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.primary)
                        if (otherRating != null) {
                            Text("Puntuación: $otherRating ★", style = MaterialTheme.typography.bodySmall)
                        }
                        if (otherObs.isNotEmpty()) {
                            Text("Observación: $otherObs", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                        }
                    }
                }
            }
        }
    }
}
