package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.cuidaleapp.ui.components.fadingEdge
import com.example.cuidaleapp.models.PostulacionCuidado
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.models.TipoDuracion
import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.R
import com.example.cuidaleapp.viewmodel.SolicitudViewModel
import com.example.cuidaleapp.utils.ConnectivityObserver
import com.example.cuidaleapp.utils.HorarioUtils
import androidx.compose.ui.res.stringResource
import com.example.cuidaleapp.utils.FirebaseFunctionsApi
import com.example.cuidaleapp.utils.MarcacionTurno
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SolicitudesScreen(
    viewModel: SolicitudViewModel,
    userData: UserData,
    onCreateRequest: () -> Unit,
    onEditRequest: (String) -> Unit,
    onViewPatientDetails: (String) -> Unit,
    onViewCaregiverProfile: (String) -> Unit,
    onViewTasks: (SolicitudCuidado) -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToHorarios: (SolicitudCuidado) -> Unit,
    onViewActiveService: (SolicitudCuidado) -> Unit = {},
    onDarResena: (SolicitudCuidado) -> Unit = {},
    onNavigateToBilletera: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val deudaPrefs = remember(userData.uid) {
        context.getSharedPreferences("cuidale_deuda_prefs", android.content.Context.MODE_PRIVATE)
    }
    var tieneDeudaPendiente by remember(userData.uid) {
        mutableStateOf(deudaPrefs.getBoolean("deuda_pendiente_activa", false))
    }
    var showDeudaDialog by remember { mutableStateOf(false) }
    val isOnline by ConnectivityObserver.isOnline.collectAsState()
    val misSolicitudes by viewModel.misSolicitudes.collectAsState()
    val solicitudesAceptadas by viewModel.solicitudesAceptadas.collectAsState()
    val solicitudesDirigidas by viewModel.solicitudesDirigidas.collectAsState()
    val misPostulaciones by viewModel.misPostulaciones.collectAsState()
    val postulacionesRecibidas by viewModel.postulacionesRecibidas.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val representantesFotos by viewModel.representantesFotos.collectAsState()
    
    val pullToRefreshState = rememberPullToRefreshState()

    Column(modifier = Modifier.fillMaxSize().background(CuidaleThemeExtras.screenBackground).statusBarsPadding()) {

        PullToRefreshBox(
            state = pullToRefreshState,
            isRefreshing = isLoading,
            onRefresh = { if (isOnline) viewModel.refreshData() },
            modifier = Modifier.weight(1f)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { onNavigateToHistory() },
                        shape = RoundedCornerShape(10.dp),
                        color = CuidaleThemeExtras.buttonHistorialContainer.copy(alpha = 0.12f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CuidaleThemeExtras.buttonHistorialContainer.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                tint = CuidaleThemeExtras.buttonHistorialContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Historial",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = CuidaleThemeExtras.buttonHistorialContainer
                            )
                        }
                    }

                    if (!LocalMainTabHeader.current) {
                        Text(
                            text = stringResource(R.string.solicitudes_titulo),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    if (userData.rol == "representante") {
                        CreateRequestButton(isOnline) {
                            if (tieneDeudaPendiente) showDeudaDialog = true
                            else onCreateRequest()
                        }
                    }
                }

                if (!isOnline) {
                    Surface(
                        color = CuidaleThemeExtras.customColors.warningContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.WifiOff, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.solicitudes_offline_mensaje), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

    LaunchedEffect(userData.uid) {
        deudaPrefs.registerOnSharedPreferenceChangeListener { prefs, key ->
            if (key == "deuda_pendiente_activa") {
                tieneDeudaPendiente = prefs?.getBoolean(key, false) ?: false
            }
        }
    }

    if (showDeudaDialog) {
        AlertDialog(
            onDismissRequest = { showDeudaDialog = false },
            title = { Text("Deuda pendiente por regularizar", fontWeight = FontWeight.Bold) },
            text = {
                Text("Tienes un saldo pendiente por saldar de un contrato anterior. Debes saldar tu deuda en la billetera antes de crear o editar solicitudes.")
            },
            confirmButton = {
                Button(onClick = {
                    showDeudaDialog = false
                    onNavigateToBilletera()
                }) {
                    Text("Ir a Billetera")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeudaDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (userData.rol == "representante") {
        RepresentanteRequestsLayout(
            solicitudes = misSolicitudes,
            postulacionesMap = postulacionesRecibidas,
            isOnline = isOnline,
            onCreateRequest = null,
            onEdit = { id ->
                if (tieneDeudaPendiente) {
                    showDeudaDialog = true
                } else {
                    onEditRequest(id)
                }
            },
            onDelete = { if (isOnline) viewModel.eliminarSolicitud(it) },
            onAccept = { sol, post -> if (isOnline) viewModel.aceptarCuidador(sol, post) {} },
            onReject = { if (isOnline) viewModel.rechazarPostulacion(it) },
            onViewCaregiverProfile = onViewCaregiverProfile,
            onViewPatientDetails = onViewPatientDetails,
            onViewTasks = onViewTasks,
            onNavigateToHorarios = onNavigateToHorarios,
            onViewActiveService = onViewActiveService,
            onDarResena = onDarResena
        )
    } else {
                    CuidadorRequestsContent(
                        solicitudesAceptadas = solicitudesAceptadas,
                        solicitudesDirigidas = solicitudesDirigidas,
                        misPostulaciones = misPostulaciones,
                        representantesFotos = representantesFotos,
                        isOnline = isOnline,
                        onViewDetails = onViewActiveService,
                        onViewTasks = onViewTasks,
                        onCancelPostulacion = { if (isOnline) viewModel.eliminarPostulacionPorId(it) },
                        onNavigateToHorarios = onNavigateToHorarios,
                        onDarResena = onDarResena
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateRequestButton(isOnline: Boolean, onCreateRequest: () -> Unit) {
    Button(
        onClick = onCreateRequest,
        enabled = isOnline,
        modifier = Modifier.heightIn(min = 44.dp),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(Icons.Default.Add, null, Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(stringResource(R.string.solicitudes_crear_solicitud), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun RepresentanteRequestsContent(
    solicitudes: List<SolicitudCuidado>,
    postulacionesMap: Map<String, List<PostulacionCuidado>>,
    isOnline: Boolean = true,
    onCreateRequest: () -> Unit,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
    onAccept: (SolicitudCuidado, PostulacionCuidado) -> Unit,
    onReject: (PostulacionCuidado) -> Unit,
    onViewCaregiverProfile: (String) -> Unit,
    onViewPatientDetails: (String) -> Unit,
    onViewTasks: (SolicitudCuidado) -> Unit,
    onNavigateToHorarios: (SolicitudCuidado) -> Unit
) {
    RepresentanteRequestsLayout(
        solicitudes, postulacionesMap, isOnline, onCreateRequest, onEdit, onDelete,
        onAccept, onReject, onViewCaregiverProfile, onViewPatientDetails, onViewTasks, onNavigateToHorarios
    )
}

@Composable
private fun RepresentanteRequestsLayout(
    solicitudes: List<SolicitudCuidado>,
    postulacionesMap: Map<String, List<PostulacionCuidado>>,
    isOnline: Boolean = true,
    onCreateRequest: (() -> Unit)?,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
    onAccept: (SolicitudCuidado, PostulacionCuidado) -> Unit,
    onReject: (PostulacionCuidado) -> Unit,
    onViewCaregiverProfile: (String) -> Unit,
    onViewPatientDetails: (String) -> Unit,
    onViewTasks: (SolicitudCuidado) -> Unit,
    onNavigateToHorarios: (SolicitudCuidado) -> Unit,
    onViewActiveService: (SolicitudCuidado) -> Unit = {},
    onDarResena: (SolicitudCuidado) -> Unit = {}
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onCreateRequest != null) CreateRequestButton(isOnline, onCreateRequest)
        if (solicitudes.isEmpty()) {
            EmptyPlaceholder(stringResource(R.string.solicitudes_vacio_representante))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 100.dp)) {
                items(solicitudes, key = { it.id }) { sol ->
                    var perfilCuidador by remember(sol.cuidadorUid) { mutableStateOf<UserData?>(null) }
                    LaunchedEffect(sol.cuidadorUid, sol.estado) {
                        val uid = sol.cuidadorUid?.takeIf { sol.estado == "cerrada" && it.isNotBlank() }
                            ?: return@LaunchedEffect
                        if (sol.cuidadorNombre.isBlank() || sol.cuidadorFoto.isBlank()) {
                            runCatching {
                                val doc = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                    .collection("perfiles").document(uid).get().await()
                                perfilCuidador = doc.toObject(UserData::class.java)?.copy(uid = uid)
                            }
                        }
                    }
                    if (sol.estado == "finalizada") {
                        if (sol.resenaPendienteRepresentante) {
                            ResenaPendienteCard(
                                solicitud = sol,
                                contraparte = sol.cuidadorNombre.ifBlank { "el cuidador" },
                                nota = if (sol.reabiertaComo != null) "La solicitud quedó abierta sin cuidador." else "El servicio quedó en tu historial.",
                                enabled = isOnline,
                                onCalificar = { onDarResena(sol) }
                            )
                        }
                        BaseSolicitudCard(
                            title = sol.nombrePaciente,
                            subtitle = sol.horarioStr,
                            imageUrl = sol.fotoPaciente,
                            status = "Finalizada",
                            statusColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ) {
                            CompactRequestAction(
                                text = stringResource(R.string.solicitudes_detalles),
                                modifier = Modifier.fillMaxWidth(),
                                icon = Icons.Default.Info
                            ) { onViewActiveService(sol) }
                        }
                        return@items
                    }
                    val applicants = postulacionesMap[sol.id]?.filter { it.estado == "pendiente" } ?: emptyList()
                    val horario by observarHorarioContrato(if (sol.estado == "cerrada") sol.id else "")
                    val ahora = recordarHoraChile()
                    val hoy = ahora.toLocalDate()
                    val jornada = observarJornada(if (sol.estado == "cerrada") sol.id else "")
                    val estadoHoy = when (jornada?.estadoDelDia(hoy)) {
                        "en_curso" -> EstadoMarcacion.EN_TURNO
                        "cerrado" -> EstadoMarcacion.TERMINADO
                        else -> if (jornada == null) null else horario.turnos[hoy.toString()]?.estadoMarcacion(hoy, ahora)
                    }
                    val diaLibre = sol.estado == "cerrada" && horario.esDiaLibre(sol, hoy)
                    
                    BaseSolicitudCard(
                        title = HorarioUtils.labelTipoDuracion(sol.resolvedTipoDuracion().name),
                        subtitle = sol.horarioStr,
                        imageUrl = "",
                        status = when {
                            sol.estado == "abierta" -> stringResource(R.string.solicitudes_estado_pendiente)
                            sol.estado == "cerrada" && sol.periodoPrueba?.activo == true && sol.prueba == null -> "Prueba por aceptar"
                            sol.estado == "cerrada" && sol.estadoAcuerdo.isNotBlank() && sol.estadoAcuerdo != "acordado" -> "Acuerdo pendiente"
                            estadoHoy == EstadoMarcacion.EN_TURNO -> estadoHoy.etiqueta
                            sol.estado == "cerrada" && hoy !in HorarioUtils.vigenciaContrato(sol) -> "Fuera del contrato"
                            estadoHoy != null -> estadoHoy.etiqueta
                            sol.estado == "cerrada" && diaLibre -> "Día libre"
                            sol.estado == "cerrada" -> stringResource(R.string.solicitudes_estado_activa)
                            else -> sol.estado.replaceFirstChar { it.uppercase() }
                        },
                        statusColor = when {
                            sol.estado == "cerrada" && sol.periodoPrueba?.activo == true && sol.prueba == null -> CuidaleThemeExtras.customColors.warning
                            sol.estado == "abierta" || (sol.estado == "cerrada" &&
                                sol.estadoAcuerdo.isNotBlank() && sol.estadoAcuerdo != "acordado") -> CuidaleThemeExtras.customColors.warning
                            estadoHoy != null -> estadoHoy.color()
                            sol.estado == "cerrada" && diaLibre -> MaterialTheme.colorScheme.onSurfaceVariant
                            sol.estado == "cerrada" -> MaterialTheme.colorScheme.primary
                            sol.estado in setOf("cancelada", "rechazada") -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    ) {
                        if (sol.estado == "cerrada" && !sol.cuidadorUid.isNullOrBlank()) {
                            AssignedCaregiverRow(
                                name = sol.cuidadorNombre.ifBlank {
                                    listOfNotNull(perfilCuidador?.nombre, perfilCuidador?.apellido_pa)
                                        .joinToString(" ").trim().ifBlank { "Cuidador asignado" }
                                },
                                photo = sol.cuidadorFoto.ifBlank { perfilCuidador?.fotoUrl.orEmpty() },
                                onViewProfile = { sol.cuidadorUid?.let { onViewCaregiverProfile(it) } }
                            )
                        }

                        SolicitudHorarioResumenBadges(solicitud = sol)

                        if (sol.estado != "cerrada") {
                            CompactRequestAction(
                                text = stringResource(R.string.solicitudes_detalles),
                                modifier = Modifier.fillMaxWidth(),
                                icon = Icons.Default.Info,
                                primary = true
                            ) { onViewActiveService(sol) }
                        }
                        if (sol.estado == "abierta") {
                            CompactRequestAction(
                                text = "Seguimiento diario",
                                modifier = Modifier.fillMaxWidth(),
                                icon = Icons.AutoMirrored.Filled.Assignment
                            ) { onViewTasks(sol) }
                            CompactRequestAction(
                                text = "Ver agenda",
                                modifier = Modifier.fillMaxWidth(),
                                icon = Icons.Default.DateRange
                            ) { onNavigateToHorarios(sol) }
                        }

                        if (sol.estado == "cerrada") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                val acuerdoOk = sol.estadoAcuerdo.isBlank() || sol.estadoAcuerdo == "acordado"
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    CompactRequestAction(text = stringResource(R.string.solicitudes_tareas), modifier = Modifier.weight(1f), icon = Icons.AutoMirrored.Filled.Assignment, primary = true) { onViewTasks(sol) }
                                    CompactRequestAction(text = stringResource(R.string.solicitudes_detalles), modifier = Modifier.weight(1f), icon = Icons.Default.Info, containerColor = CuidaleThemeExtras.buttonDetallesContainer, contentColor = CuidaleThemeExtras.buttonDetallesContent) { onViewActiveService(sol) }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    CompactRequestAction(text = stringResource(R.string.solicitudes_editar_horario), modifier = Modifier.weight(1f), icon = Icons.Default.Edit, enabled = isOnline && !sol.cuidadorUid.isNullOrBlank(), containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant) { onEdit(sol.id) }
                                    CompactRequestAction(text = "Horarios y turnos", modifier = Modifier.weight(1f), icon = Icons.Default.Schedule, containerColor = CuidaleThemeExtras.buttonHorariosContainer, contentColor = CuidaleThemeExtras.buttonHorariosContent) {
                                        onNavigateToHorarios(sol)
                                    }
                                }
                                if (!acuerdoOk) {
                                    Text(
                                        stringResource(R.string.solicitudes_acuerdo_pendiente),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        } else {
                            val sinFechasVigentes = sol.estado == "abierta" &&
                                sol.resolvedTipoDuracion() == com.example.cuidaleapp.models.TipoDuracion.TEMPORAL_CORTO &&
                                sol.diasPlanificados.none { it >= HorarioUtils.hoyChile().toString() }
                            if (sol.reabiertaDe != null || sinFechasVigentes) {
                                Text(
                                    text = if (sinFechasVigentes) "Solicitud reabierta: edítala y elige nuevas fechas para recibir postulaciones."
                                    else "Solicitud reabierta tras el término del contrato anterior. Revisa las fechas antes de aceptar a alguien.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sinFechasVigentes) CuidaleThemeExtras.customColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ActionButton(text = stringResource(R.string.solicitudes_editar), icon = Icons.Default.Edit, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f), enabled = isOnline) { onEdit(sol.id) }
                                ActionOutlinedButton(text = stringResource(R.string.solicitudes_eliminar), icon = Icons.Default.Delete, color = MaterialTheme.colorScheme.error, enabled = isOnline) { onDelete(sol.id) }
                            }
                        }
                    }
                    
                    if (sol.estado == "abierta" && applicants.isNotEmpty()) {
                        Text(stringResource(R.string.solicitudes_postulantes_count, applicants.size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                        applicants.forEach { applicant ->
                            ApplicantMiniCard(applicant = applicant, isOnline = isOnline, onAccept = { onAccept(sol, applicant) }, onReject = { onReject(applicant) }, onViewProfile = { onViewCaregiverProfile(applicant.cuidadorUid) })
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun CuidadorRequestsContent(
    solicitudesAceptadas: List<SolicitudCuidado>,
    solicitudesDirigidas: List<SolicitudCuidado> = emptyList(),
    misPostulaciones: List<Pair<SolicitudCuidado, PostulacionCuidado>>,
    representantesFotos: Map<String, String> = emptyMap(),
    isOnline: Boolean = true,
    onViewDetails: (SolicitudCuidado) -> Unit,
    onViewTasks: (SolicitudCuidado) -> Unit,
    onCancelPostulacion: (String) -> Unit,
    onNavigateToHorarios: (SolicitudCuidado) -> Unit,
    onDarResena: (SolicitudCuidado) -> Unit = {}
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 100.dp)) {
        if (solicitudesAceptadas.isNotEmpty()) {
            item { Text(stringResource(R.string.solicitudes_servicios_activos), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground) }
            items(solicitudesAceptadas, key = { it.id }) { sol ->
                val horario by observarHorarioContrato(sol.id)
                val ahoraTurno = recordarHoraChile()
                val hoy = ahoraTurno.toLocalDate()
                val diaLibre = horario.esDiaLibre(sol, hoy)
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                var turno by remember(sol.id) { mutableStateOf<MarcacionTurno?>(null) }
                var iniciando by remember(sol.id) { mutableStateOf(false) }
                val acuerdoOk = sol.estadoAcuerdo.isBlank() || sol.estadoAcuerdo == "acordado"
                LaunchedEffect(sol.id, isOnline, acuerdoOk, horario.turnos, ahoraTurno) {
                    turno = if (isOnline && acuerdoOk) {
                        try {
                            FirebaseFunctionsApi.registrarTurno(sol.id, "consultar")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    } else null
                }
                val estadoMarcacion = when (turno?.estado) {
                    "en_curso" -> EstadoMarcacion.EN_TURNO
                    "cerrado" -> EstadoMarcacion.TERMINADO
                    "perdido" -> EstadoMarcacion.PERDIDO
                    else -> horario.turnos[hoy.toString()]?.estadoMarcacion(hoy, ahoraTurno)
                }
                val pruebaPendiente = sol.periodoPrueba?.activo == true && sol.prueba == null
                BaseSolicitudCard(
                    title = sol.nombrePaciente,
                    subtitle = sol.horarioStr,
                    imageUrl = sol.fotoPaciente,
                    representanteFoto = representantesFotos[sol.representanteUid] ?: "",
                    status = when {
                        !acuerdoOk -> "Acuerdo pendiente"
                        pruebaPendiente -> "Prueba por aceptar"
                        estadoMarcacion == EstadoMarcacion.EN_TURNO -> estadoMarcacion.etiqueta
                        hoy !in HorarioUtils.vigenciaContrato(sol) -> "Fuera del contrato"
                        estadoMarcacion != null -> estadoMarcacion.etiqueta
                        diaLibre -> "Día libre"
                        else -> "Pendiente de confirmar horario"
                    },
                    statusColor = when {
                        !acuerdoOk || pruebaPendiente -> CuidaleThemeExtras.customColors.warning
                        else -> estadoMarcacion?.color() ?: MaterialTheme.colorScheme.onSurfaceVariant
                    }
                ) {
                    if (estadoMarcacion == EstadoMarcacion.ATRASADO || estadoMarcacion == EstadoMarcacion.PERDIDO) {
                        horario.turnos[hoy.toString()]?.let { previsto ->
                            val atraso = formatoAtraso(previsto.minutosDeAtraso(hoy, ahoraTurno))
                            Text(
                                if (estadoMarcacion == EstadoMarcacion.PERDIDO) "Atraso al cierre: $atraso" else "Atraso: $atraso",
                                style = MaterialTheme.typography.labelMedium,
                                color = estadoMarcacion.color()
                            )
                        }
                    }
                    SolicitudHorarioResumenBadges(solicitud = sol)
                    if (sol.tarifaHora > 0L) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                            Icon(Icons.Default.AttachMoney, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = com.example.cuidaleapp.utils.MontoUtils.formatClp(sol.tarifaHora),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactRequestAction(text = stringResource(R.string.solicitudes_tareas), modifier = Modifier.weight(1f), icon = Icons.AutoMirrored.Filled.Assignment, primary = true, enabled = isOnline && acuerdoOk && (!diaLibre || turno?.estado == "en_curso")) { onViewTasks(sol) }
                        CompactRequestAction(text = stringResource(R.string.solicitudes_detalles), modifier = Modifier.weight(1f), icon = Icons.Default.Info, containerColor = CuidaleThemeExtras.buttonDetallesContainer, contentColor = CuidaleThemeExtras.buttonDetallesContent) { onViewDetails(sol) }
                    }
                    CompactRequestAction(text = "Horarios y turnos", modifier = Modifier.fillMaxWidth(), icon = Icons.Default.Schedule, containerColor = CuidaleThemeExtras.buttonHorariosContainer, contentColor = CuidaleThemeExtras.buttonHorariosContent) {
                        onNavigateToHorarios(sol)
                    }
                    if (!acuerdoOk) {
                        Text(
                            stringResource(R.string.solicitudes_acuerdo_pendiente),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (turno?.estado != "en_curso" && turno?.estado != "cerrado") {
                        val perdido = estadoMarcacion == EstadoMarcacion.PERDIDO
                        val fechaProgramada = turno?.takeIf { it.estado == "programado" }?.fecha
                        HardShadowButton(
                            text = stringResource(if (perdido) R.string.turno_perdido else R.string.turno_iniciar),
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shadowColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f),
                            icon = Icons.Default.PlayArrow,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            enabled = !perdido && !iniciando && !diaLibre && isOnline && acuerdoOk &&
                                fechaProgramada == hoy.toString() &&
                                (sol.periodoPrueba?.activo != true || sol.prueba != null),
                            onClick = {
                                if (fechaProgramada == HorarioUtils.hoyChile().toString()) {
                                    iniciando = true
                                    scope.launch {
                                        try {
                                            turno = FirebaseFunctionsApi.registrarTurno(
                                                sol.id, "iniciar", fechaEsperada = fechaProgramada
                                            )
                                            onViewTasks(sol)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            android.widget.Toast.makeText(context,
                                                e.localizedMessage ?: "No se pudo iniciar el turno.",
                                                android.widget.Toast.LENGTH_LONG).show()
                                        } finally {
                                            iniciando = false
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        val aceptadasIds = solicitudesAceptadas.map { it.id }.toSet()
        val dirigidasIds = solicitudesDirigidas.map { it.id }.toSet()

        if (solicitudesDirigidas.isNotEmpty()) {
            item {
                Text(stringResource(R.string.solicitudes_solicitudes_dirigidas), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            }
            items(solicitudesDirigidas, key = { it.id }) { sol ->
                BaseSolicitudCard(
                    title = sol.nombrePaciente,
                    subtitle = sol.horarioStr,
                    imageUrl = sol.fotoPaciente,
                    representanteFoto = representantesFotos[sol.representanteUid] ?: "",
                    status = stringResource(R.string.solicitudes_estado_pendiente),
                    statusColor = CuidaleThemeExtras.customColors.warning
                ) {
                    SolicitudHorarioResumenBadges(solicitud = sol)
                    if (sol.tarifaHora > 0L) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                            Icon(Icons.Default.AttachMoney, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = com.example.cuidaleapp.utils.MontoUtils.formatClp(sol.tarifaHora),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.solicitudes_acuerdo_pendiente),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ActionButton(
                        text = stringResource(R.string.solicitudes_detalles),
                        icon = Icons.Default.Info,
                        color = CuidaleThemeExtras.buttonDetallesContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) { onViewDetails(sol) }
                }
            }
        }

        val postulacionesPendientes = misPostulaciones.filterNot {
            it.second.estado == "aceptada" || it.first.estado == "cerrada" || it.first.id in aceptadasIds || it.first.id in dirigidasIds
        }

        if (postulacionesPendientes.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text(stringResource(R.string.solicitudes_mis_postulaciones), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            }
            items(postulacionesPendientes, key = { it.second.id }) { (sol, post) ->
                PostulacionStatusCard(
                    solicitud = sol, 
                    estado = post.estado, 
                    representanteFoto = representantesFotos[sol.representanteUid] ?: "",
                    isOnline = isOnline,
                    onCancel = { onCancelPostulacion(post.id) },
                    onViewDetails = { onViewDetails(sol) }
                )
            }
        }

        if (solicitudesAceptadas.isEmpty() && postulacionesPendientes.isEmpty() && solicitudesDirigidas.isEmpty()) {
            item { EmptyPlaceholder(stringResource(R.string.solicitudes_vacio_cuidador)) }
        }
    }
}

@Composable
private fun RequestCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CuidaleThemeExtras.requestSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder)
    ) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun BaseSolicitudCard(
    title: String,
    subtitle: String,
    imageUrl: String,
    representanteFoto: String = "",
    status: String,
    statusColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    RequestCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val avatarUrl = representanteFoto.ifEmpty { imageUrl }
                if (avatarUrl.isNotEmpty()) {
                    Box(modifier = Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).border(1.5.dp, CuidaleThemeExtras.brand, CircleShape)) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(avatarUrl)
                                .crossfade(true)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .build(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                com.example.cuidaleapp.ui.components.CuidaleStatusBadge(
                    text = status,
                    indicator = statusColor,
                    container = when (statusColor) {
                        CuidaleThemeExtras.customColors.warning -> CuidaleThemeExtras.customColors.warningContainer
                        CuidaleThemeExtras.customColors.success -> CuidaleThemeExtras.successContainer
                        MaterialTheme.colorScheme.primary -> MaterialTheme.colorScheme.primaryContainer
                        MaterialTheme.colorScheme.error -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                )
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SolicitudHorarioResumenBadges(solicitud: SolicitudCuidado) {
    val tipoDur = solicitud.resolvedTipoDuracion()
    val modsPendientes = solicitud.modificaciones.count { it.estado == "PENDIENTE" }
    val feriadoProximo = remember(solicitud.id, solicitud.configuracionFeriados, solicitud.diasPlanificados, solicitud.patronSemanal) {
        if (solicitud.estado != "cerrada") null
        else {
            val hoy = HorarioUtils.hoyChile()
            HorarioUtils.proyectarTurnos(solicitud, hoy, hoy.plusDays(7))
                .firstOrNull { it.feriadoInfo != null && solicitud.configuracionFeriados[it.fecha.toString()] == null }
        }
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        ) {
            Text(
                text = HorarioUtils.labelCortoTipoDuracion(tipoDur.name),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                text = "Pago ${HorarioUtils.labelFrecuenciaPago(solicitud.frecuenciaPago).lowercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        PruebaBadge(solicitud)
        val patron = solicitud.patronSemanal
        if (tipoDur != TipoDuracion.TEMPORAL_CORTO && patron != null && patron.diasSemana.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = HorarioUtils.formatDiasSemana(patron.diasSemana),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        if (modsPendientes > 0) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CuidaleThemeExtras.customColors.warningContainer
            ) {
                Text(
                    text = "$modsPendientes cambio(s) pendiente(s)",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        if (feriadoProximo?.feriadoInfo != null) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
            ) {
                Text(
                    text = "Feriado próximo: ${feriadoProximo.feriadoInfo.nombre}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun AssignedCaregiverRow(name: String, photo: String, onViewProfile: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(model = photo, contentDescription = null, modifier = Modifier.size(36.dp).clip(CircleShape).border(1.5.dp, CuidaleThemeExtras.brand, CircleShape), contentScale = ContentScale.Crop)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.solicitudes_cuidador_asignado), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = onViewProfile) {
            Text(stringResource(R.string.solicitudes_ver_perfil), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
fun ActionButton(text: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.height(46.dp),
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun RowScope.ActionOutlinedButton(text: String, icon: ImageVector, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.weight(1f).height(46.dp),
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        border = BorderStroke(1.dp, color),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color)
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun ApplicantMiniCard(applicant: PostulacionCuidado, isOnline: Boolean = true, onAccept: () -> Unit, onReject: () -> Unit, onViewProfile: () -> Unit) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = CuidaleThemeExtras.requestSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (applicant.cuidadorFoto.isNotBlank()) {
                    AsyncImage(
                        model = applicant.cuidadorFoto,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    // Sin foto: un círculo con ícono en vez de un espacio vacío.
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Person, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(applicant.cuidadorNombre, style = MaterialTheme.typography.titleMedium)
                    com.example.cuidaleapp.ui.components.CuidaleStatusBadge(
                        stringResource(R.string.solicitudes_estado_pendiente),
                        CuidaleThemeExtras.customColors.warning,
                        CuidaleThemeExtras.customColors.warningContainer
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            // Dos filas para que los textos no se corten en pantallas angostas.
            CompactRequestAction(text = stringResource(R.string.solicitudes_ver_perfil), modifier = Modifier.fillMaxWidth(), icon = Icons.Default.Person, primary = true, onClick = onViewProfile)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactRequestAction(text = stringResource(R.string.solicitudes_aceptar), modifier = Modifier.weight(1f), icon = Icons.Default.Check, enabled = isOnline, containerColor = CuidaleThemeExtras.customColors.success, contentColor = Color.White, onClick = onAccept)
                OutlinedButton(
                    onClick = onReject,
                    enabled = isOnline,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Close, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.solicitudes_rechazar), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun PostulacionStatusCard(solicitud: SolicitudCuidado, estado: String, representanteFoto: String = "", isOnline: Boolean = true, onCancel: () -> Unit, onViewDetails: () -> Unit) {
    val context = LocalContext.current
    RequestCard {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) {
                    val avatarUrl = representanteFoto.ifEmpty { solicitud.fotoPaciente }
                    if (avatarUrl.isNotEmpty()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(avatarUrl)
                                .crossfade(true)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .build(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(Icons.Default.Person, null, modifier = Modifier.align(Alignment.Center), tint = Color.White)
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = solicitud.nombrePaciente,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Text(solicitud.horarioStr, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (solicitud.tarifaHora > 0L) {
                        Text(
                            text = com.example.cuidaleapp.utils.MontoUtils.formatClp(solicitud.tarifaHora),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            com.example.cuidaleapp.ui.components.CuidaleStatusBadge(
                text = if (estado == "pendiente") stringResource(R.string.solicitudes_estado_en_espera) else estado.uppercase(),
                indicator = when (estado) {
                    "aceptada" -> CuidaleThemeExtras.customColors.success
                    "rechazada" -> MaterialTheme.colorScheme.error
                    else -> CuidaleThemeExtras.customColors.warning
                },
                container = when (estado) {
                    "aceptada" -> CuidaleThemeExtras.successContainer
                    "rechazada" -> MaterialTheme.colorScheme.errorContainer
                    else -> CuidaleThemeExtras.customColors.warningContainer
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (estado == "pendiente") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(text = stringResource(R.string.solicitudes_ver_solicitud), icon = Icons.AutoMirrored.Filled.Assignment, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f), onClick = onViewDetails)
                    OutlinedButton(onClick = onCancel, enabled = isOnline, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Icon(Icons.Default.Close, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.solicitudes_cancelar), fontSize = 11.sp)
                    }
                }
            } else if (estado == "rechazada") {
                OutlinedButton(onClick = onCancel, enabled = isOnline, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Gray)) {
                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.solicitudes_quitar_listado), fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun EmptyPlaceholder(message: String) {
    com.example.cuidaleapp.ui.components.CuidalePlaceholder(message, "", Icons.Default.AssignmentLate)
}

@Composable
private fun CompactRequestAction(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val padding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
    val size = modifier.heightIn(min = 44.dp)

    val defaultBg = if (primary) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val defaultFg = if (primary) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    val bg = containerColor ?: defaultBg
    val fg = contentColor ?: defaultFg

    Button(
        onClick = onClick,
        modifier = size,
        enabled = enabled,
        shape = shape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        colors = ButtonDefaults.buttonColors(
            containerColor = bg,
            contentColor = fg,
            disabledContainerColor = bg.copy(alpha = 0.4f),
            disabledContentColor = fg.copy(alpha = 0.4f)
        ),
        contentPadding = padding
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

/** Contrato terminado con reseña pendiente: se mantiene en la lista hasta que la persona califique. */
@Composable
private fun ResenaPendienteCard(
    solicitud: SolicitudCuidado,
    contraparte: String,
    nota: String,
    enabled: Boolean,
    onCalificar: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    BaseSolicitudCard(
        title = solicitud.nombrePaciente.ifBlank { HorarioUtils.labelTipoDuracion(solicitud.resolvedTipoDuracion().name) },
        subtitle = solicitud.fechaEfectivaTermino?.let { "Contrato terminado el $it" } ?: "Contrato terminado",
        imageUrl = solicitud.fotoPaciente,
        status = "Reseña pendiente",
        statusColor = CuidaleThemeExtras.customColors.warning
    ) {
        Text(
            text = "Cuéntanos cómo fue el servicio con $contraparte. Tu reseña es pública y suma a su calificación.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        Text(text = nota, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Button(
            onClick = onCalificar,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        ) {
            Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Dar reseña", fontWeight = FontWeight.Bold)
        }
    }
}
