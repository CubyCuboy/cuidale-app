package com.example.cuidaleapp.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cuidaleapp.models.FrecuenciaPago
import com.example.cuidaleapp.models.ModificacionHorario
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.models.TipoDuracion
import com.example.cuidaleapp.models.TipoModificacionHorario
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.EstadoTurnoProyectado
import com.example.cuidaleapp.utils.FirebaseFunctionsApi
import com.example.cuidaleapp.utils.HorarioUtils
import com.example.cuidaleapp.utils.MontoUtils
import com.example.cuidaleapp.viewmodel.SolicitudViewModel
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private enum class ResumenPeriodoTipo(val label: String) {
    SEMANA("Semana"),
    QUINCENA("Quincena"),
    MES("Mes"),
    CONTRATO("Período total")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HorariosScreen(
    solicitud: SolicitudCuidado,
    currentUserId: String,
    isRepresentative: Boolean,
    onNavigateBack: () -> Unit,
    onNavigateToChat: (chatId: String, otherUid: String, initialMessage: String?) -> Unit,
    solicitudViewModel: SolicitudViewModel = viewModel()
) {
    val solicitudViva by remember(solicitud.id) {
        solicitudViewModel.observarSolicitud(solicitud.id)
    }.collectAsState(initial = solicitud)
    val sol = solicitudViva ?: solicitud

    val horario by observarHorarioContrato(sol.id)
    val turnosReales by remember(sol.id) {
        solicitudViewModel.observarTurnosContrato(sol.id)
    }.collectAsState(initial = emptyList())

    val hoy = remember { HorarioUtils.hoyChile() }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val customColors = CuidaleThemeExtras.customColors

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Agenda, 1: Cambios, 2: Resumen
    var referencia by remember { mutableStateOf(hoy) }
    var semanal by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf(false) }

    // Día tocado en calendario para inspeccionar / pedir modificación
    var diaInspeccionado by remember { mutableStateOf<LocalDate?>(null) }

    // Dialog de propuesta de modificación
    var showProponerModDialog by remember { mutableStateOf(false) }
    var modFechaInicial by remember { mutableStateOf(hoy) }
    var showProponerFrecuenciaDialog by remember { mutableStateOf(false) }

    val tipoDur = sol.resolvedTipoDuracion()
    val (defEntrada, defSalida) = remember(sol.horarioStr, sol.patronSemanal) {
        sol.patronSemanal?.let { it.horaEntrada to it.horaSalida } ?: HorarioUtils.extraerHorasDeHorarioStr(sol.horarioStr)
    }

    val inicioCal = inicioCalendario(referencia, semanal)
    val finCal = if (semanal) inicioCal.plusDays(6) else YearMonth.from(inicioCal).atEndOfMonth()

    val turnosProyectadosCal = remember(sol, inicioCal, finCal) {
        HorarioUtils.proyectarTurnos(sol, inicioCal, finCal)
    }
    val proyPorFecha = remember(turnosProyectadosCal) { turnosProyectadosCal.associateBy { it.fecha } }

    // Si hay turnos aceptados en `horarios_contrato`, los incluimos como activos para la visualización
    val fechasActivasCal = remember(turnosProyectadosCal, horario.turnos, inicioCal, finCal) {
        val proyActivos = turnosProyectadosCal.filter { it.esLaborable }.map { it.fecha }.toSet()
        val contratoActivos = horario.turnos.keys
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .filter { !it.isBefore(inicioCal) && !it.isAfter(finCal) }
            .toSet()
        proyActivos + contratoActivos
    }
    val fechasModificadasCal = remember(turnosProyectadosCal) {
        turnosProyectadosCal.filter {
            it.estado == EstadoTurnoProyectado.MODIFICADO || it.estado == EstadoTurnoProyectado.FERIADO_ESPECIAL
        }.map { it.fecha }.toSet()
    }
    val fechasCanceladasCal = remember(turnosProyectadosCal) {
        turnosProyectadosCal.filter { !it.esLaborable }.map { it.fecha }.toSet()
    }
    val turnosPasadosRealizados = remember(turnosReales, fechasActivasCal, hoy) {
        val reales = turnosReales.mapNotNull { runCatching { LocalDate.parse(it.fecha) }.getOrNull() }.toSet()
        (reales + fechasActivasCal.filter { it.isBefore(hoy) }).toSet()
    }

    // Feriados próximos en los siguientes 7 días (o en el período visible si es cercano)
    val feriadosProximos7Dias = remember(sol, hoy) {
        val proy7 = HorarioUtils.proyectarTurnos(sol, hoy, hoy.plusDays(7))
        val enProy = proy7.mapNotNull { it.feriadoInfo }.distinctBy { it.fecha }
        if (enProy.isNotEmpty()) enProy
        else HorarioUtils.obtenerFeriadosEnRango(hoy, hoy.plusDays(7))
    }

    val modificacionesPendientes = remember(sol.modificaciones) {
        sol.modificaciones.count { it.estado == "PENDIENTE" }
    }

    fun sincronizarTurnosParaMarcacion() {
        if (ocupado) return
        val diasParaSync = turnosProyectadosCal
            .filter { it.esLaborable && !it.fecha.isBefore(hoy) }
            .take(31)
        if (diasParaSync.isEmpty()) {
            scope.launch { snackbarHostState.showSnackbar("No hay turnos futuros laborables en este período para sincronizar.") }
            return
        }
        ocupado = true
        scope.launch {
            try {
                FirebaseFunctionsApi.proponerHorario(
                    solicitudId = sol.id,
                    fecha = inicioCal.toString(),
                    alcance = if (semanal) "semana" else "mes",
                    frecuencia = HorarioUtils.mapFrecuenciaParaCloudFunction(sol.frecuenciaPago),
                    turnos = diasParaSync.map {
                        mapOf("dia" to it.fecha.toString(), "entrada" to it.horaEntrada, "salida" to it.horaSalida)
                    }
                )
                snackbarHostState.showSnackbar("Propuesta de turnos enviada para habilitar marcación.")
            } catch (e: FirebaseFunctionsException) {
                snackbarHostState.showSnackbar(e.message ?: "No se pudo sincronizar la propuesta de turnos.")
            } finally {
                ocupado = false
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        modifier = Modifier
            .fillMaxSize()
            .background(CuidaleThemeExtras.screenBackground),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Horarios y turnos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                        Text(
                            text = "${sol.nombrePaciente} · ${HorarioUtils.labelCortoTipoDuracion(sol.tipoDuracion)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    val otherUid = if (currentUserId == sol.representanteUid) sol.cuidadorUid else sol.representanteUid
                    if (!otherUid.isNullOrBlank()) {
                        IconButton(onClick = {
                            val chatId = if (currentUserId < otherUid) "${currentUserId}_$otherUid" else "${otherUid}_$currentUserId"
                            onNavigateToChat(chatId, otherUid, null)
                        }) {
                            Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Ir al chat")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Agenda") },
                    icon = { Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Cambios")
                            if (modificacionesPendientes > 0) {
                                Badge { Text(modificacionesPendientes.toString()) }
                            }
                        }
                    },
                    icon = { Icon(Icons.Default.EditCalendar, null, Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Resumen") },
                    icon = { Icon(Icons.Default.Assessment, null, Modifier.size(18.dp)) }
                )
            }

            when (selectedTab) {
                // =========================================================================
                // PESTAÑA 0: AGENDA, FERIADOS Y CALENDARIO INTELIGENTE
                // =========================================================================
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Tarjeta de resumen del contrato
                        item {
                            HardShadowPanel(
                                backgroundColor = CuidaleThemeExtras.requestSurface,
                                shadowColor = Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            text = HorarioUtils.labelTipoDuracion(sol.tipoDuracion),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (tipoDur == TipoDuracion.TEMPORAL_CORTO) {
                                                "${sol.diasPlanificados.size} días planificados · ${sol.horarioStr}"
                                            } else {
                                                val patron = sol.patronSemanal
                                                if (patron != null && patron.diasSemana.isNotEmpty()) {
                                                    "${HorarioUtils.formatDiasSemana(patron.diasSemana)} · ${patron.horaEntrada} a ${patron.horaSalida}"
                                                } else {
                                                    sol.horarioStr
                                                }
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Pago: ${HorarioUtils.labelFrecuenciaPago(sol.frecuenciaPago)} · ${MontoUtils.formatClp(sol.tarifaHora)}/h",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    CuidaleStatusBadge(
                                        text = if (sol.estado == "cerrada") "Activo" else sol.estado,
                                        indicator = customColors.success,
                                        container = CuidaleThemeExtras.successContainer
                                    )
                                }
                            }
                        }

                        // Alerta de feriados próximos (7 días)
                        if (feriadosProximos7Dias.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Alerta de feriados próximos (7 días)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            items(feriadosProximos7Dias, key = { it.fecha.toString() }) { feriado ->
                                FeriadoConfigCard(
                                    feriado = feriado,
                                    config = sol.configuracionFeriados[feriado.fecha.toString()],
                                    puedeEditar = isRepresentative,
                                    onConfigChange = { cfg ->
                                        solicitudViewModel.guardarConfiguracionFeriado(
                                            solicitud = sol,
                                            config = cfg,
                                            onSuccess = {
                                                scope.launch { snackbarHostState.showSnackbar("Configuración del feriado guardada.") }
                                            },
                                            onError = { err ->
                                                scope.launch { snackbarHostState.showSnackbar(err) }
                                            }
                                        )
                                    }
                                )
                            }
                        }

                        // Selector Semana / Mes + botón solicitar cambio
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = semanal,
                                        onClick = { semanal = true },
                                        label = { Text("Semana") }
                                    )
                                    FilterChip(
                                        selected = !semanal,
                                        onClick = { semanal = false },
                                        label = { Text("Mes") }
                                    )
                                }
                                FilledTonalButton(
                                    onClick = {
                                        modFechaInicial = hoy
                                        showProponerModDialog = true
                                    }
                                ) {
                                    Icon(Icons.Default.EditCalendar, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pedir cambio")
                                }
                            }
                        }

                        // Calendario inteligente proyectado
                        item {
                            HardShadowPanel(
                                backgroundColor = MaterialTheme.colorScheme.surface,
                                shadowColor = Color.Transparent
                            ) {
                                Text(
                                    "Toca cualquier día para ver el detalle o solicitar un ajuste",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))
                                CalendarioLeyenda()
                                Spacer(Modifier.height(10.dp))
                                CalendarioPlan(
                                    referencia = referencia,
                                    semanal = semanal,
                                    seleccion = fechasActivasCal,
                                    diasModificados = fechasModificadasCal,
                                    diasCancelados = fechasCanceladasCal,
                                    turnosPasadosRealizados = turnosPasadosRealizados,
                                    hoy = hoy,
                                    onMover = { delta ->
                                        referencia = if (semanal) referencia.plusWeeks(delta) else referencia.plusMonths(delta)
                                    },
                                    onDia = { dia -> diaInspeccionado = dia },
                                    habilitado = { true }
                                )
                            }
                        }

                        // Propuesta de turnos pendiente en Cloud Function (`horarios_contrato`)
                        val prop = horario.propuesta
                        if (prop != null && prop.estado == "pendiente") {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "Confirmación de turnos para marcación (${prop.turnos.size} turnos)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        prop.turnos.take(5).forEach { t ->
                                            Text(detalleTurno(t), style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (prop.turnos.size > 5) {
                                            Text("...y ${prop.turnos.size - 5} turno(s) más", style = MaterialTheme.typography.labelSmall)
                                        }
                                        if (!isRepresentative) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(
                                                    enabled = !ocupado,
                                                    modifier = Modifier.weight(1f),
                                                    onClick = {
                                                        ocupado = true
                                                        scope.launch {
                                                            try {
                                                                FirebaseFunctionsApi.responderHorario(sol.id, prop.id, true)
                                                                snackbarHostState.showSnackbar("Turnos confirmados.")
                                                            } catch (e: FirebaseFunctionsException) {
                                                                snackbarHostState.showSnackbar(e.message ?: "Error al confirmar")
                                                            } finally {
                                                                ocupado = false
                                                            }
                                                        }
                                                    }
                                                ) { Text("Aceptar turnos") }
                                                OutlinedButton(
                                                    enabled = !ocupado,
                                                    modifier = Modifier.weight(1f),
                                                    onClick = {
                                                        ocupado = true
                                                        scope.launch {
                                                            try {
                                                                FirebaseFunctionsApi.responderHorario(sol.id, prop.id, false)
                                                            } catch (e: FirebaseFunctionsException) {
                                                                snackbarHostState.showSnackbar(e.message ?: "Error al rechazar")
                                                            } finally {
                                                                ocupado = false
                                                            }
                                                        }
                                                    }
                                                ) { Text("Rechazar") }
                                            }
                                        } else {
                                            Text("Esperando confirmación del cuidador.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }

                        // Lista de próximos turnos proyectados
                        item {
                            val turnosVisibles = turnosProyectadosCal.take(15)
                            Text(
                                text = "Turnos del período (${turnosProyectadosCal.count { it.esLaborable }} activos)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            if (turnosVisibles.isEmpty()) {
                                CuidaleEmptyState(
                                    title = "Sin turnos en este rango",
                                    subtitle = "Cambia de semana/mes o propone un nuevo patrón.",
                                    icon = Icons.Default.DateRange,
                                    compact = true
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    turnosVisibles.forEach { t ->
                                        TurnoProyectadoRow(t, onClick = { diaInspeccionado = t.fecha })
                                    }
                                }
                            }
                        }

                        // Sincronización para check-in de turnos en backend (solo representante)
                        if (isRepresentative && sol.estado == "cerrada") {
                            item {
                                OutlinedButton(
                                    onClick = { sincronizarTurnosParaMarcacion() },
                                    enabled = !ocupado,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Sync, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (ocupado) "Sincronizando..." else "Sincronizar turnos del período para marcación")
                                }
                            }
                        }

                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }

                // =========================================================================
                // PESTAÑA 1: MODIFICACIONES CON MOTIVO Y ACUERDO DE FRECUENCIA DE PAGO
                // =========================================================================
                1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            HardShadowButton(
                                text = "Proponer cambio de horario o patrón",
                                icon = Icons.Default.AddCircleOutline,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                onClick = {
                                    modFechaInicial = hoy
                                    showProponerModDialog = true
                                }
                            )
                        }

                        // Acuerdo de frecuencia de pago
                        item {
                            HardShadowPanel(
                                backgroundColor = CuidaleThemeExtras.requestSurface,
                                shadowColor = Color.Transparent
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Acuerdo de frecuencia de pago", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "Actual: ${HorarioUtils.labelFrecuenciaPago(sol.frecuenciaPago)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = HorarioUtils.descripcionFrecuenciaPago(sol.frecuenciaPago),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = { showProponerFrecuenciaDialog = true }) {
                                        Text("Cambiar")
                                    }
                                }

                                val propFreq = sol.frecuenciaPagoPropuesta
                                if (!propFreq.isNullOrBlank()) {
                                    Spacer(Modifier.height(10.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                                    Spacer(Modifier.height(10.dp))
                                    val faltaMiConfirmacion = if (isRepresentative) !sol.frecuenciaPagoAceptadaRepresentante else !sol.frecuenciaPagoAceptadaCuidador
                                    Text(
                                        text = "Propuesta pendiente: ${HorarioUtils.labelFrecuenciaPago(propFreq)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (faltaMiConfirmacion) {
                                        Spacer(Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                modifier = Modifier.weight(1f),
                                                onClick = { solicitudViewModel.responderFrecuenciaPago(sol, true) }
                                            ) { Text("Aceptar") }
                                            OutlinedButton(
                                                modifier = Modifier.weight(1f),
                                                onClick = { solicitudViewModel.responderFrecuenciaPago(sol, false) }
                                            ) { Text("Rechazar") }
                                        }
                                    } else {
                                        Text("Esperando respuesta de la contraparte.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }

                        // Lista de modificaciones solicitadas
                        item {
                            Text(
                                text = "Solicitudes de cambio y ajustes (${sol.modificaciones.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (sol.modificaciones.isEmpty()) {
                            item {
                                CuidaleEmptyState(
                                    title = "Sin modificaciones registradas",
                                    subtitle = "Cualquiera de las partes puede proponer cambios de un día, una semana especial o un nuevo patrón permanente indicando el motivo.",
                                    icon = Icons.Default.HistoryEdu,
                                    compact = true
                                )
                            }
                        } else {
                            val ordenadas = sol.modificaciones.sortedWith(
                                compareBy<ModificacionHorario> { it.estado != "PENDIENTE" }.thenByDescending { it.createdAt }
                            )
                            items(ordenadas, key = { it.id }) { mod ->
                                ModificacionItemCard(
                                    mod = mod,
                                    currentUserId = currentUserId,
                                    onAceptar = {
                                        solicitudViewModel.responderModificacionHorario(
                                            solicitud = sol,
                                            modificacionId = mod.id,
                                            acepta = true,
                                            onSuccess = { scope.launch { snackbarHostState.showSnackbar("Cambio aceptado y aplicado a la agenda.") } },
                                            onError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
                                        )
                                    },
                                    onRechazar = {
                                        solicitudViewModel.responderModificacionHorario(
                                            solicitud = sol,
                                            modificacionId = mod.id,
                                            acepta = false,
                                            onSuccess = { scope.launch { snackbarHostState.showSnackbar("Cambio rechazado.") } },
                                            onError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
                                        )
                                    }
                                )
                            }
                        }

                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }

                // =========================================================================
                // PESTAÑA 2: RESUMEN DE GASTOS, INGRESOS Y HORAS POR PERÍODO
                // =========================================================================
                else -> {
                    var tipoResumen by remember(tipoDur) {
                        mutableStateOf(
                            if (tipoDur == TipoDuracion.TEMPORAL_CORTO) ResumenPeriodoTipo.CONTRATO
                            else ResumenPeriodoTipo.MES
                        )
                    }
                    var refResumen by remember { mutableStateOf(hoy) }

                    val (desdeRes, hastaRes, tituloRes) = remember(tipoResumen, refResumen, sol) {
                        when (tipoResumen) {
                            ResumenPeriodoTipo.SEMANA -> {
                                val ini = refResumen.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                                val fin = ini.plusDays(6)
                                Triple(ini, fin, "${ini.format(formatoDia)} – ${fin.format(formatoDia)}")
                            }
                            ResumenPeriodoTipo.QUINCENA -> {
                                val ym = YearMonth.from(refResumen)
                                if (refResumen.dayOfMonth <= 15) {
                                    Triple(ym.atDay(1), ym.atDay(15), "1ª Quincena ${ym.monthValue}/${ym.year}")
                                } else {
                                    Triple(ym.atDay(16), ym.atEndOfMonth(), "2ª Quincena ${ym.monthValue}/${ym.year}")
                                }
                            }
                            ResumenPeriodoTipo.MES -> {
                                val ym = YearMonth.from(refResumen)
                                val fmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("es-CL"))
                                Triple(ym.atDay(1), ym.atEndOfMonth(), ym.format(fmt).replaceFirstChar { it.uppercase() })
                            }
                            ResumenPeriodoTipo.CONTRATO -> {
                                val ini = HorarioUtils.timestampToLocalDate(sol.fechaInicio) ?: hoy
                                val fin = HorarioUtils.timestampToLocalDate(sol.fechaFin) ?: ini.plusDays(30)
                                Triple(ini, fin, "${ini.format(formatoDia)} al ${fin.format(formatoDia)}")
                            }
                        }
                    }

                    val resumen = remember(sol, desdeRes, hastaRes, turnosReales) {
                        HorarioUtils.calcularResumenPeriodo(sol, desdeRes, hastaRes, turnosReales)
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Selector de período
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ResumenPeriodoTipo.entries.forEach { tipo ->
                                        FilterChip(
                                            selected = tipoResumen == tipo,
                                            onClick = { tipoResumen = tipo },
                                            label = { Text(tipo.label, maxLines = 1) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                if (tipoResumen != ResumenPeriodoTipo.CONTRATO) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            IconButton(onClick = {
                                                refResumen = when (tipoResumen) {
                                                    ResumenPeriodoTipo.SEMANA -> refResumen.minusWeeks(1)
                                                    ResumenPeriodoTipo.QUINCENA -> refResumen.minusDays(15)
                                                    ResumenPeriodoTipo.MES -> refResumen.minusMonths(1)
                                                    ResumenPeriodoTipo.CONTRATO -> refResumen
                                                }
                                            }) {
                                                Text("‹", style = MaterialTheme.typography.titleLarge)
                                            }
                                            Text(tituloRes, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            IconButton(onClick = {
                                                refResumen = when (tipoResumen) {
                                                    ResumenPeriodoTipo.SEMANA -> refResumen.plusWeeks(1)
                                                    ResumenPeriodoTipo.QUINCENA -> refResumen.plusDays(15)
                                                    ResumenPeriodoTipo.MES -> refResumen.plusMonths(1)
                                                    ResumenPeriodoTipo.CONTRATO -> refResumen
                                                }
                                            }) {
                                                Text("›", style = MaterialTheme.typography.titleLarge)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // KPIs (2x2 Grid)
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    ResumenHorarioMetricTile(
                                        title = "Horas planificadas",
                                        value = "${MontoUtils.formatHoras(resumen.horasPlanificadas)} h",
                                        subtitle = "Real: ${MontoUtils.formatHoras(resumen.horasTrabajadasReales)} h",
                                        icon = Icons.Default.Schedule,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ResumenHorarioMetricTile(
                                        title = "Días / Turnos",
                                        value = "${resumen.diasTrabajadosReales} / ${resumen.diasProgramados}",
                                        subtitle = "${resumen.diasFeriadosBloqueados + resumen.diasCancelados} libres/feriados",
                                        icon = Icons.Default.EventAvailable,
                                        tint = customColors.success,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    ResumenHorarioMetricTile(
                                        title = if (isRepresentative) "Gasto estimado" else "Ingreso estimado",
                                        value = MontoUtils.formatClp(resumen.montoBaseEstimado),
                                        subtitle = "Acumulado real: ${MontoUtils.formatClp(resumen.montoRealAcumulado)}",
                                        icon = Icons.Default.AttachMoney,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ResumenHorarioMetricTile(
                                        title = resumen.etiquetaProximoCiclo,
                                        value = MontoUtils.formatClp(resumen.proyeccionProximoCiclo),
                                        subtitle = HorarioUtils.labelFrecuenciaPago(sol.frecuenciaPago),
                                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                                        tint = customColors.warning,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // Gráfico de Horas Planificadas vs Trabajadas
                        item {
                            HardShadowPanel(
                                backgroundColor = MaterialTheme.colorScheme.surface,
                                shadowColor = Color.Transparent
                            ) {
                                Text("Horas planificadas vs. trabajadas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(10.dp))
                                if (resumen.detalleDiario.isEmpty()) {
                                    Text(
                                        "No hay turnos planificados o registrados en este rango.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    val chartItems = if (resumen.detalleDiario.size <= 10) {
                                        resumen.detalleDiario.map {
                                            Triple(it.fecha.format(formatoDia), it.horasPlanificadas, it.horasTrabajadas)
                                        }
                                    } else {
                                        // Agrupar por semana si hay más de 10 días
                                        resumen.detalleDiario.groupBy {
                                            it.fecha.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                                        }.entries.sortedBy { it.key }.map { (semana, lista) ->
                                            Triple("Sem ${semana.format(DateTimeFormatter.ofPattern("d/MM"))}", lista.sumOf { it.horasPlanificadas }, lista.sumOf { it.horasTrabajadas })
                                        }
                                    }
                                    HorasBarChart(items = chartItems)
                                }
                            }
                        }

                        // Desglose financiero
                        item {
                            HardShadowPanel(
                                backgroundColor = CuidaleThemeExtras.requestSurface,
                                shadowColor = Color.Transparent
                            ) {
                                Text("Desglose financiero del período", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                ResumenFinancieroRow("Tarifa horaria acordada", "${MontoUtils.formatClp(sol.tarifaHora)}/h")
                                ResumenFinancieroRow("Estimado por turnos activos", MontoUtils.formatClp(resumen.montoBaseEstimado))
                                if (resumen.ajustePorFeriadosYCambios != 0L) {
                                    ResumenFinancieroRow(
                                        "Ajuste por feriados / cambios",
                                        MontoUtils.formatClp(resumen.ajustePorFeriadosYCambios)
                                    )
                                }
                                ResumenFinancieroRow("Realizado y cerrado en turnos", MontoUtils.formatClp(resumen.montoRealAcumulado))
                                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                                ResumenFinancieroRow(resumen.etiquetaProximoCiclo, MontoUtils.formatClp(resumen.proyeccionProximoCiclo), highlight = true)
                            }
                        }

                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }

    // =========================================================================
    // DIALOG: INSPECCIÓN DE UN DÍA EN EL CALENDARIO
    // =========================================================================
    diaInspeccionado?.let { dia ->
        val proy = proyPorFecha[dia]
        val feriado = HorarioUtils.getFeriadoInfo(dia)
        val esPasado = dia.isBefore(hoy)

        AlertDialog(
            onDismissRequest = { diaInspeccionado = null },
            title = {
                Text(
                    dia.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es-CL")))
                        .replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (feriado != null) {
                        CuidaleStatusBadge(
                            text = if (feriado.irrenunciable) "Feriado Irrenunciable: ${feriado.nombre}" else "Feriado: ${feriado.nombre}",
                            indicator = if (feriado.irrenunciable) MaterialTheme.colorScheme.error else customColors.warning,
                            container = if (feriado.irrenunciable) MaterialTheme.colorScheme.errorContainer else customColors.warningContainer
                        )
                    }
                    if (proy != null) {
                        val estadoTxt = when (proy.estado) {
                            EstadoTurnoProyectado.PROGRAMADO -> "Turno programado: ${proy.horaEntrada} a ${proy.horaSalida} (${MontoUtils.formatHoras(proy.horas)}h)"
                            EstadoTurnoProyectado.FERIADO_BLOQUEADO -> "Sin turno por feriado (${proy.motivoModificacion ?: "Descanso"})"
                            EstadoTurnoProyectado.FERIADO_NORMAL -> "Turno en feriado (horario normal): ${proy.horaEntrada} a ${proy.horaSalida}"
                            EstadoTurnoProyectado.FERIADO_ESPECIAL -> "Turno en feriado (horario especial): ${proy.horaEntrada} a ${proy.horaSalida}"
                            EstadoTurnoProyectado.MODIFICADO -> "Turno modificado: ${proy.horaEntrada} a ${proy.horaSalida}"
                            EstadoTurnoProyectado.CANCELADO -> "Turno cancelado por acuerdo (${proy.motivoModificacion ?: ""})"
                        }
                        Text(estadoTxt, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        if (!proy.motivoModificacion.isNullOrBlank()) {
                            Text("Detalle: ${proy.motivoModificacion}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        Text("Día libre (sin turno programado).", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                if (!esPasado) {
                    Button(onClick = {
                        modFechaInicial = dia
                        diaInspeccionado = null
                        showProponerModDialog = true
                    }) {
                        Text("Solicitar cambio")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { diaInspeccionado = null }) { Text("Cerrar") }
            }
        )
    }

    // =========================================================================
    // DIALOG: PROPONER MODIFICACIÓN (DÍA PUNTUAL, SEMANA ESPECIAL, NUEVO PATRÓN)
    // =========================================================================
    if (showProponerModDialog) {
        ProponerModificacionDialog(
            fechaInicial = modFechaInicial,
            tipoContrato = tipoDur,
            diasPatronActual = sol.patronSemanal?.diasSemana.orEmpty().ifEmpty { listOf(1, 2, 3, 4, 5) },
            entradaActual = defEntrada,
            salidaActual = defSalida,
            onDismiss = { showProponerModDialog = false },
            onSubmit = { mod ->
                showProponerModDialog = false
                solicitudViewModel.proponerModificacionHorario(
                    solicitud = sol,
                    modificacion = mod,
                    onSuccess = {
                        scope.launch {
                            snackbarHostState.showSnackbar("Solicitud de cambio enviada para aprobación.")
                        }
                    },
                    onError = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err) }
                    }
                )
            }
        )
    }

    // =========================================================================
    // DIALOG: CAMBIAR FRECUENCIA DE PAGO
    // =========================================================================
    if (showProponerFrecuenciaDialog) {
        var freqElegida by remember { mutableStateOf(FrecuenciaPago.fromString(sol.frecuenciaPago)) }
        AlertDialog(
            onDismissRequest = { showProponerFrecuenciaDialog = false },
            title = { Text("Proponer frecuencia de pago", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    FrecuenciaPagoSelector(
                        tipoDuracion = tipoDur,
                        seleccionada = freqElegida,
                        onSelect = { freqElegida = it }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showProponerFrecuenciaDialog = false
                    solicitudViewModel.proponerFrecuenciaPago(
                        solicitud = sol,
                        nuevaFrecuencia = freqElegida.name,
                        onSuccess = { scope.launch { snackbarHostState.showSnackbar("Propuesta de frecuencia enviada.") } },
                        onError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
                    )
                }) { Text("Proponer") }
            },
            dismissButton = {
                TextButton(onClick = { showProponerFrecuenciaDialog = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun TurnoProyectadoRow(turno: com.example.cuidaleapp.utils.TurnoProyectado, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    val badgeInfo = when (turno.estado) {
        EstadoTurnoProyectado.PROGRAMADO -> "Programado" to customColors.success
        EstadoTurnoProyectado.FERIADO_BLOQUEADO -> "Feriado (No trabaja)" to colors.error
        EstadoTurnoProyectado.FERIADO_NORMAL -> "Feriado (Normal)" to customColors.warning
        EstadoTurnoProyectado.FERIADO_ESPECIAL -> "Feriado (Especial)" to colors.primary
        EstadoTurnoProyectado.MODIFICADO -> "Modificado" to colors.primary
        EstadoTurnoProyectado.CANCELADO -> "Cancelado" to colors.error
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = CuidaleThemeExtras.requestSurface,
        border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = turno.fecha.format(formatoDia).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (turno.esLaborable) "${turno.horaEntrada} – ${turno.horaSalida} (${MontoUtils.formatHoras(turno.horas)}h)"
                    else turno.motivoModificacion ?: "Sin atención",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            CuidaleStatusBadge(
                text = badgeInfo.first,
                indicator = badgeInfo.second,
                container = colors.surface
            )
        }
    }
}

@Composable
private fun ModificacionItemCard(
    mod: ModificacionHorario,
    currentUserId: String,
    onAceptar: () -> Unit,
    onRechazar: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    val esPendiente = mod.estado == "PENDIENTE"
    val esDeContraparte = mod.solicitadoPorUid != currentUserId

    val statusColor = when (mod.estado) {
        "ACEPTADO" -> customColors.success
        "RECHAZADO" -> colors.error
        else -> customColors.warning
    }
    val statusBg = when (mod.estado) {
        "ACEPTADO" -> CuidaleThemeExtras.successContainer
        "RECHAZADO" -> colors.errorContainer
        else -> customColors.warningContainer
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (esPendiente) statusColor.copy(alpha = 0.6f) else colors.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = HorarioUtils.labelTipoModificacion(mod.tipo),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary
                )
                CuidaleStatusBadge(
                    text = mod.estado.lowercase().replaceFirstChar { it.uppercase() },
                    indicator = statusColor,
                    container = statusBg
                )
            }

            val rolSolicitante = if (mod.solicitadoPorRol == "representante") "Representante" else "Cuidador"
            Text(
                text = "Solicitado por: $rolSolicitante · Fecha ref.: ${mod.fechaAfectada}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
            )

            val detalleCambio = when (TipoModificacionHorario.fromString(mod.tipo)) {
                TipoModificacionHorario.DIA_PUNTUAL -> {
                    if (mod.cancelaTurno) "Suspender / cancelar turno de ese día"
                    else "Horario propuesto: ${mod.nuevoHorarioEntrada ?: "--"} a ${mod.nuevoHorarioSalida ?: "--"}"
                }
                TipoModificacionHorario.SEMANA_ESPECIAL -> {
                    "Días esa semana: ${HorarioUtils.formatDiasSemana(mod.diasSemana)} · ${mod.nuevoHorarioEntrada ?: "--"} a ${mod.nuevoHorarioSalida ?: "--"}"
                }
                TipoModificacionHorario.NUEVO_PATRON_PERMANENTE -> {
                    "Nuevo patrón desde ${mod.fechaAplicacionNuevoPatron ?: mod.fechaAfectada}: ${HorarioUtils.formatDiasSemana(mod.diasSemana)} · ${mod.nuevoHorarioEntrada ?: "--"} a ${mod.nuevoHorarioSalida ?: "--"}"
                }
            }
            Text(detalleCambio, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colors.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(10.dp)) {
                    Text("Motivo / Justificación:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.onSurfaceVariant)
                    Text(mod.motivo, style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
                }
            }

            if (esPendiente && esDeContraparte) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Button(onClick = onAceptar, modifier = Modifier.weight(1f)) {
                        Text("Aceptar")
                    }
                    OutlinedButton(onClick = onRechazar, modifier = Modifier.weight(1f)) {
                        Text("Rechazar")
                    }
                }
            } else if (esPendiente) {
                Text(
                    "Esperando aprobación de la otra parte.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProponerModificacionDialog(
    fechaInicial: LocalDate,
    tipoContrato: TipoDuracion,
    diasPatronActual: List<Int>,
    entradaActual: String,
    salidaActual: String,
    onDismiss: () -> Unit,
    onSubmit: (ModificacionHorario) -> Unit
) {
    val hoy = remember { HorarioUtils.hoyChile() }
    var tipoMod by remember { mutableStateOf(TipoModificacionHorario.DIA_PUNTUAL) }
    var fechaSeleccionada by remember { mutableStateOf(if (fechaInicial.isBefore(hoy)) hoy else fechaInicial) }
    var cancelaTurno by remember { mutableStateOf(false) }
    var diasSemana by remember { mutableStateOf(diasPatronActual) }
    var entrada by remember { mutableStateOf(entradaActual) }
    var salida by remember { mutableStateOf(salidaActual) }
    var motivo by remember { mutableStateOf("") }

    var showDatePicker by remember { mutableStateOf(false) }
    var showInPicker by remember { mutableStateOf(false) }
    var showOutPicker by remember { mutableStateOf(false) }

    if (showDatePicker) {
        val minMillis = hoy.atStartOfDay(HorarioUtils.ZONA_CHILE).toInstant().toEpochMilli()
        val initMillis = fechaSeleccionada.atStartOfDay(HorarioUtils.ZONA_CHILE).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= minMillis
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    HorarioUtils.millisToLocalDate(pickerState.selectedDateMillis)?.let { fechaSeleccionada = it }
                    showDatePicker = false
                }) { Text("Aceptar") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancelar") }
            }
        ) { DatePicker(state = pickerState) }
    }

    if (showInPicker) {
        val (h, m) = entrada.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 9) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        val st = rememberTimePickerState(initialHour = h, initialMinute = m)
        CuidaleTimePickerDialog(
            onDismiss = { showInPicker = false },
            onConfirm = {
                entrada = String.format(Locale.US, "%02d:%02d", st.hour, st.minute)
                showInPicker = false
            }
        ) { TimePicker(state = st) }
    }

    if (showOutPicker) {
        val (h, m) = salida.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 18) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        val st = rememberTimePickerState(initialHour = h, initialMinute = m)
        CuidaleTimePickerDialog(
            onDismiss = { showOutPicker = false },
            onConfirm = {
                salida = String.format(Locale.US, "%02d:%02d", st.hour, st.minute)
                showOutPicker = false
            }
        ) { TimePicker(state = st) }
    }

    val horasValidas = cancelaTurno || HorarioUtils.esHorarioTurnoValido(entrada, salida)
    val diasValidos = tipoMod == TipoModificacionHorario.DIA_PUNTUAL || HorarioUtils.validarPatronMax6Dias(diasSemana)
    val motivoValido = motivo.trim().length >= 5
    val canSubmit = horasValidas && diasValidos && motivoValido

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Proponer cambio de horario", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Tipo de modificación", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val tiposDisponibles = if (tipoContrato == TipoDuracion.TEMPORAL_CORTO) {
                        listOf(TipoModificacionHorario.DIA_PUNTUAL, TipoModificacionHorario.SEMANA_ESPECIAL)
                    } else {
                        TipoModificacionHorario.entries
                    }
                    tiposDisponibles.forEach { t ->
                        val selected = tipoMod == t
                        FilterChip(
                            selected = selected,
                            onClick = { tipoMod = t },
                            label = {
                                Text(
                                    when (t) {
                                        TipoModificacionHorario.DIA_PUNTUAL -> "Día especial / puntual"
                                        TipoModificacionHorario.SEMANA_ESPECIAL -> "Semana especial (temporal)"
                                        TipoModificacionHorario.NUEVO_PATRON_PERMANENTE -> "Nuevo patrón permanente"
                                    }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                OutlinedCard(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            text = when (tipoMod) {
                                TipoModificacionHorario.DIA_PUNTUAL -> "Fecha afectada"
                                TipoModificacionHorario.SEMANA_ESPECIAL -> "Día dentro de la semana especial"
                                TipoModificacionHorario.NUEVO_PATRON_PERMANENTE -> "Aplicar nuevo patrón desde"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = fechaSeleccionada.format(DateTimeFormatter.ofPattern("EEE d 'de' MMM yyyy", Locale.forLanguageTag("es-CL"))),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (tipoMod == TipoModificacionHorario.DIA_PUNTUAL) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("¿Suspender / cancelar turno ese día?", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = cancelaTurno, onCheckedChange = { cancelaTurno = it })
                    }
                } else {
                    Text(
                        if (tipoMod == TipoModificacionHorario.SEMANA_ESPECIAL) {
                            "Días para esa semana (al terminar vuelve al patrón normal):"
                        } else {
                            "Días del nuevo patrón permanente:"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    DiaSemanaSelector(
                        diasSeleccionados = diasSemana,
                        onToggleDia = { d ->
                            diasSemana = if (d in diasSemana) diasSemana - d else (diasSemana + d).sorted()
                        },
                        onMaxDiasAlcanzado = {}
                    )
                }

                AnimatedVisibility(visible = !(tipoMod == TipoModificacionHorario.DIA_PUNTUAL && cancelaTurno)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedCard(onClick = { showInPicker = true }, modifier = Modifier.weight(1f)) {
                            Column(Modifier.padding(10.dp)) {
                                Text("Entrada", style = MaterialTheme.typography.labelSmall)
                                Text(entrada, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedCard(onClick = { showOutPicker = true }, modifier = Modifier.weight(1f)) {
                            Column(Modifier.padding(10.dp)) {
                                Text("Salida", style = MaterialTheme.typography.labelSmall)
                                Text(salida, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it.take(250) },
                    label = { Text("Motivo del cambio (obligatorio)") },
                    placeholder = { Text("Ej: Control médico, permiso acordado, ajuste de rutina...") },
                    minLines = 2,
                    maxLines = 4,
                    isError = motivo.isNotEmpty() && !motivoValido,
                    supportingText = {
                        Text(
                            if (motivo.isNotEmpty() && !motivoValido) "Escribe al menos 5 caracteres explicando el motivo."
                            else "Visible para ambas partes. No requiere adjuntar documentos.",
                            textAlign = TextAlign.Start
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = canSubmit,
                onClick = {
                    val fechaLunes = if (tipoMod == TipoModificacionHorario.SEMANA_ESPECIAL) {
                        fechaSeleccionada.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
                    } else {
                        fechaSeleccionada.toString()
                    }
                    onSubmit(
                        ModificacionHorario(
                            tipo = tipoMod.name,
                            fechaAfectada = fechaLunes,
                            motivo = motivo.trim(),
                            cancelaTurno = (tipoMod == TipoModificacionHorario.DIA_PUNTUAL && cancelaTurno),
                            diasSemana = if (tipoMod == TipoModificacionHorario.DIA_PUNTUAL) emptyList() else diasSemana,
                            nuevoHorarioEntrada = if (tipoMod == TipoModificacionHorario.DIA_PUNTUAL && cancelaTurno) null else entrada,
                            nuevoHorarioSalida = if (tipoMod == TipoModificacionHorario.DIA_PUNTUAL && cancelaTurno) null else salida,
                            fechaAplicacionNuevoPatron = if (tipoMod == TipoModificacionHorario.NUEVO_PATRON_PERMANENTE) fechaSeleccionada.toString() else null
                        )
                    )
                }
            ) { Text("Enviar propuesta") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
