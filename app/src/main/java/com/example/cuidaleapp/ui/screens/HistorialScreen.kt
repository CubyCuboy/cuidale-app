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
    onViewProfile: (String) -> Unit
) {
    val historial by viewModel.historial.collectAsState()
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    
    var sortOrder by remember { mutableStateOf("fecha_desc") }
    var showSortMenu by remember { mutableStateOf(false) }
    var filterMode by remember { mutableStateOf("todos") } // "todos", "dia", "semana"

    LaunchedEffect(Unit) { viewModel.migrarCalificacionesHistoricas() }

    val sortedHistorial = remember(historial, sortOrder, filterMode) {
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
            // Filtros por Día / Semana / Todos
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = filterMode == "todos",
                        onClick = { filterMode = "todos" },
                        label = { Text("Todos", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = filterMode == "dia",
                        onClick = { filterMode = "dia" },
                        label = { Text("Por Día", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = filterMode == "semana",
                        onClick = { filterMode = "semana" },
                        label = { Text("Por Semana", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (sortedHistorial.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    com.example.cuidaleapp.ui.components.CuidalePlaceholder(
                        stringResource(R.string.historial_vacio), "", Icons.Default.History
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(sortedHistorial, key = { it.id }) { item ->
                        HistorialCard(
                            item = item,
                            role = userData.rol,
                            filterMode = filterMode,
                            onDelete = { viewModel.eliminarDelHistorial(item.id, userData.rol) },
                            onViewProfile = { uid -> onViewProfile(uid) },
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
    filterMode: String,
    onDelete: () -> Unit,
    onViewProfile: (String) -> Unit,
    onRate: (Double, String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var showRatingDialog by remember { mutableStateOf(false) }
    var ratingVal by remember { mutableStateOf(item.calificacion ?: 5.0) }
    var obsVal by remember { mutableStateOf(item.observacionCalificacion) }

    if (showRatingDialog) {
        AlertDialog(
            onDismissRequest = { showRatingDialog = false },
            title = { Text(stringResource(R.string.historial_dialogo_titulo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.historial_dialogo_pregunta))
                    OutlinedTextField(
                        value = ratingVal.toString(),
                        onValueChange = { ratingVal = it.toDoubleOrNull() ?: 5.0 },
                        label = { Text("Calificación (1.0 a 7.0)") },
                        singleLine = true
                    )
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
        backgroundColor = CuidaleThemeExtras.customColors.panelBackground,
        shadowColor = Color.Black.copy(alpha = 0.05f)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.TaskAlt, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val dateTermino = DateUtils.formatDate(item.fechaTermino?.toDate()?.time)
                    val dateInicio = DateUtils.formatDate(item.fechaInicio?.toDate()?.time)
                    
                    Text("Inicio de Contrato: $dateInicio", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    Text(stringResource(R.string.historial_periodo_formato, dateInicio, dateTermino), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, null, tint = colors.error.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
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

            // Registro completo de turnos hechos y acciones (según filtro Día / Semana)
            Surface(
                color = colors.surfaceVariant.copy(alpha = 0.3f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = when (filterMode) {
                            "dia" -> "📅 Registro detallado por Día (Turnos hechos y horas)"
                            "semana" -> "📊 Resumen agrupado por Semana"
                            else -> "📋 Registro completo de turnos y acciones"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "• Inicio de contrato registrado con éxito.\n• Turnos hechos y ejecutados durante el periodo.\n• Acciones de cuidado y tareas completadas registradas.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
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
                                text = if (item.calificacion != null) {
                                    stringResource(R.string.historial_calificacion_formato, item.calificacion.toString())
                                } else {
                                    stringResource(R.string.historial_sin_calificacion)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (role == "representante") {
                            TextButton(onClick = { showRatingDialog = true }) {
                                Text(if (item.calificacion == null) stringResource(R.string.historial_calificar) else stringResource(R.string.historial_editar))
                            }
                        }
                    }
                    if (item.observacionCalificacion.isNotEmpty()) {
                        Text(
                            text = item.observacionCalificacion,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
