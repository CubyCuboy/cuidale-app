package com.example.cuidaleapp.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.platform.LocalContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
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
    solicitudViewModel: SolicitudViewModel = viewModel(),
    fechaInicial: LocalDate? = null,
    abrirPropuesta: Boolean = false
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

    var selectedTab by remember { mutableIntStateOf(if (abrirPropuesta) 1 else 0) } // 0: Agenda, 1: Cambios, 2: Resumen
    var referencia by remember(sol.id, fechaInicial) { mutableStateOf(fechaInicial ?: hoy) }
    var semanal by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf(false) }

    // Día tocado en calendario para inspeccionar / pedir modificación
    var diaInspeccionado by remember(sol.id, fechaInicial) { mutableStateOf(fechaInicial) }

    // Dialog de propuesta de modificación
    var showProponerModDialog by remember { mutableStateOf(false) }
    var modFechaInicial by remember { mutableStateOf(hoy) }
    var proponerSoloDia by remember { mutableStateOf(false) }
    var showProponerFrecuenciaDialog by remember { mutableStateOf(false) }
    var proponerPatron by remember { mutableStateOf(false) }

    // Al llegar desde "Editar horario" de una solicitud activa, se abre directo la propuesta de cambio.
    LaunchedEffect(sol.id, abrirPropuesta) {
        if (abrirPropuesta && sol.estado == "cerrada") {
            modFechaInicial = hoy
            proponerSoloDia = false
            proponerPatron = true
            showProponerModDialog = true
        }
    }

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
    val fechasActivasCal = remember(turnosProyectadosCal, horario, inicioCal, finCal) {
        val proyActivos = turnosProyectadosCal.filter { it.esLaborable }.map { it.fecha }.toSet()
        val contratoActivos = horario.turnos.keys
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .filter { !it.isBefore(inicioCal) && !it.isAfter(finCal) }
            .toSet()
        if (horario.tieneAgendaAprobada()) contratoActivos else proyActivos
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
        reales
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
                                        proponerSoloDia = false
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
                                val startLocalDateCal = HorarioUtils.timestampToLocalDate(sol.fechaInicio) ?: hoy
                                val minMonthCal = YearMonth.from(startLocalDateCal)
                                CalendarioPlan(
                                    referencia = referencia,
                                    semanal = semanal,
                                    seleccion = fechasActivasCal,
                                    diasModificados = fechasModificadasCal,
                                    diasCancelados = fechasCanceladasCal,
                                    turnosPasadosRealizados = turnosPasadosRealizados,
                                    hoy = hoy,
                                    onMover = { delta ->
                                        val nuevaRef = if (semanal) referencia.plusWeeks(delta) else referencia.plusMonths(delta)
                                        if (delta > 0 || !YearMonth.from(nuevaRef).isBefore(minMonthCal)) {
                                            referencia = nuevaRef
                                        }
                                    },
                                    onDia = { dia -> diaInspeccionado = dia },
                                    habilitado = { true },
                                    minMes = minMonthCal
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
                            val turnosVisibles = (fechasActivasCal + fechasCanceladasCal + turnosPasadosRealizados)
                                .filter { it >= inicioCal && it <= finCal }.sorted()
                            Text(
                                text = "Turnos del período (${fechasActivasCal.size} programados)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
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
                                    turnosVisibles.forEach { fecha ->
                                        val proy = proyPorFecha[fecha]
                                        val (hIn, hOut) = HorarioUtils.extraerHorasDeHorarioStr(sol.horarioStr)
                                        val turnoObj = proy ?: com.example.cuidaleapp.utils.TurnoProyectado(
                                            fecha = fecha,
                                            horaEntrada = horario.turnos[fecha.toString()]?.entrada ?: hIn,
                                            horaSalida = horario.turnos[fecha.toString()]?.salida ?: hOut,
                                            horas = HorarioUtils.calcularHorasTurno(horario.turnos[fecha.toString()]?.entrada ?: hIn, horario.turnos[fecha.toString()]?.salida ?: hOut),
                                            estado = if (horario.esDiaLibre(sol, fecha)) EstadoTurnoProyectado.CANCELADO else EstadoTurnoProyectado.PROGRAMADO,
                                            origen = com.example.cuidaleapp.utils.OrigenTurno.PATRON_BASE
                                        )
                                        val tieneRegistro = fecha in turnosPasadosRealizados
                                        TurnoProyectadoRow(
                                            turno = turnoObj,
                                            tieneRegistroRealizado = tieneRegistro,
                                            onClick = { diaInspeccionado = fecha }
                                        )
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
                                        Text("Acuerdo de frecuencia de pago", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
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
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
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
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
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
                                compareBy<ModificacionHorario> { it.estado != "PENDIENTE" }
                                    .thenBy { it.solicitadoPorRol != "representante" }
                                    .thenByDescending { it.createdAt }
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
                                    val startLocalDateRes = HorarioUtils.timestampToLocalDate(sol.fechaInicio) ?: hoy
                                    val minMonthResumen = YearMonth.from(startLocalDateRes)
                                    val anteriorRef = when (tipoResumen) {
                                        ResumenPeriodoTipo.SEMANA -> refResumen.minusWeeks(1)
                                        ResumenPeriodoTipo.QUINCENA -> refResumen.minusDays(15)
                                        ResumenPeriodoTipo.MES -> refResumen.minusMonths(1)
                                        ResumenPeriodoTipo.CONTRATO -> refResumen
                                    }
                                    val puedeRetrocederResumen = !YearMonth.from(anteriorRef).isBefore(minMonthResumen)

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
                                            IconButton(
                                                onClick = { if (puedeRetrocederResumen) refResumen = anteriorRef },
                                                enabled = puedeRetrocederResumen
                                            ) {
                                                Text(
                                                    "‹",
                                                    style = MaterialTheme.typography.titleLarge,
                                                    color = if (puedeRetrocederResumen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                                )
                                            }
                                            Text(tituloRes, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                            IconButton(onClick = {
                                                refResumen = when (tipoResumen) {
                                                    ResumenPeriodoTipo.SEMANA -> refResumen.plusWeeks(1)
                                                    ResumenPeriodoTipo.QUINCENA -> refResumen.plusDays(15)
                                                    ResumenPeriodoTipo.MES -> refResumen.plusMonths(1)
                                                    ResumenPeriodoTipo.CONTRATO -> refResumen
                                                }
                                            }) {
                                                Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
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
                                Text("Desglose financiero del período", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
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

                        // Detalle diario por turno
                        item {
                            Text(
                                text = "Detalle de días y turnos (${resumen.detalleDiario.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        items(resumen.detalleDiario, key = { "resumen_${it.fecha}" }) { detalleDia ->
                            val proy = proyPorFecha[detalleDia.fecha]
                            val (hIn, hOut) = HorarioUtils.extraerHorasDeHorarioStr(sol.horarioStr)
                            val turnoObj = proy ?: com.example.cuidaleapp.utils.TurnoProyectado(
                                fecha = detalleDia.fecha,
                                horaEntrada = hIn,
                                horaSalida = hOut,
                                horas = detalleDia.horasPlanificadas,
                                estado = detalleDia.estado,
                                origen = com.example.cuidaleapp.utils.OrigenTurno.PATRON_BASE
                            )
                            TurnoProyectadoRow(
                                turno = turnoObj,
                                onClick = { diaInspeccionado = detalleDia.fecha }
                            )
                        }

                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }

    // =========================================================================
    // MODAL NAVEGABLE Y DESLIZABLE DE TURNOS (PAGER INTELIGENTE DE INSPECCIÓN)
    // =========================================================================
    diaInspeccionado?.let { diaInicial ->
        val listDiasPager: List<LocalDate> = remember(sol.id, diaInicial) {
            val start = HorarioUtils.timestampToLocalDate(sol.fechaInicio) ?: hoy.minusDays(30)
            val end = HorarioUtils.timestampToLocalDate(sol.fechaFin) ?: hoy.plusDays(90)
            val minD = if (diaInicial.isBefore(start)) diaInicial else start
            val maxD = if (diaInicial.isAfter(end)) diaInicial else end
            (0..ChronoUnit.DAYS.between(minD, maxD).toInt().coerceIn(0, 365))
                .map { minD.plusDays(it.toLong()) }
        }
        val initialPageIndex = remember(diaInicial, listDiasPager) {
            listDiasPager.indexOf(diaInicial).coerceAtLeast(0)
        }
        val pagerState = rememberPagerState(initialPage = initialPageIndex, pageCount = { listDiasPager.size })

        AlertDialog(
            onDismissRequest = { diaInspeccionado = null },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .heightIn(max = 620.dp),
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            title = null,
            text = {
                val diaActual: LocalDate = listDiasPager.getOrElse(pagerState.currentPage) { diaInicial }
                val coroutineScope = rememberCoroutineScope()

                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Encabezado navegable con flechas y contador de páginas
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = {
                                if (pagerState.currentPage > 0) {
                                    coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                }
                            },
                            enabled = pagerState.currentPage > 0
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronLeft,
                                contentDescription = "Día anterior",
                                tint = if (pagerState.currentPage > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                            )
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            Text(
                                text = diaActual.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy", Locale.forLanguageTag("es-CL"))).replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Día ${pagerState.currentPage + 1} de ${listDiasPager.size} · Desliza para navegar",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = {
                                if (pagerState.currentPage < listDiasPager.size - 1) {
                                    coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                }
                            },
                            enabled = pagerState.currentPage < listDiasPager.size - 1
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Día siguiente",
                                tint = if (pagerState.currentPage < listDiasPager.size - 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

                    // Pager horizontal con soporte para deslizamiento izquierda / derecha
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) { page ->
                        val colors = MaterialTheme.colorScheme
                        val dia: LocalDate = listDiasPager[page]
                        val proy = proyPorFecha[dia]
                        val feriado = HorarioUtils.getFeriadoInfo(dia)
                        val aprobado = horario.turnos[dia.toString()]
                        val tieneTurno = !horario.esDiaLibre(sol, dia)
                        var detalle by remember(sol.id, dia) { mutableStateOf<FirebaseFunctionsApi.DetalleDia?>(null) }
                        var errorDetalle by remember(sol.id, dia) { mutableStateOf(false) }
                        var reintento by remember(sol.id, dia, page) { mutableIntStateOf(0) }

                        LaunchedEffect(sol.id, dia, reintento, turnosReales) {
                            errorDetalle = false
                            try {
                                detalle = FirebaseFunctionsApi.detalleDia(sol.id, dia.toString())
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                errorDetalle = true
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (feriado != null) {
                                CuidaleStatusBadge(
                                    text = if (feriado.irrenunciable) "Feriado Irrenunciable: ${feriado.nombre}" else "Feriado Legal: ${feriado.nombre}",
                                    indicator = if (feriado.irrenunciable) MaterialTheme.colorScheme.error else customColors.warning,
                                    container = if (feriado.irrenunciable) MaterialTheme.colorScheme.errorContainer else customColors.warningContainer
                                )
                            }

                            val registro = detalle
                            val (estadoTxt, estadoIndicator, estadoContainer) = when {
                                registro?.enCurso == true -> Triple("Turno en curso", colors.primary, colors.primaryContainer.copy(alpha = 0.4f))
                                registro?.realizado == true || (registro != null && registro.horas > 0) -> Triple("Turno realizado (Con registro)", customColors.success, CuidaleThemeExtras.successContainer)
                                tieneTurno && dia.isBefore(hoy) -> Triple("Turno no realizado (Sin registro)", colors.error, colors.errorContainer.copy(alpha = 0.35f))
                                tieneTurno -> Triple("Turno programado (Aún no realizado)", colors.primary, colors.primaryContainer.copy(alpha = 0.35f))
                                else -> Triple("Día libre (Sin atención)", colors.onSurfaceVariant, colors.surfaceVariant)
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = estadoContainer,
                                border = BorderStroke(1.dp, estadoIndicator.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(estadoTxt, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.onSurface)
                                        val entrada = aprobado?.entrada ?: proy?.horaEntrada
                                        val salida = aprobado?.salida ?: proy?.horaSalida
                                        if (tieneTurno && !entrada.isNullOrBlank() && !salida.isNullOrBlank()) {
                                            Text(
                                                "Horario previsto: $entrada a $salida (${MontoUtils.formatHoras(proy?.horas ?: 8.0)} h)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant
                                            )
                                        }
                                    }
                                    CuidaleStatusBadge(text = if (tieneTurno) "Agendado" else "Libre", indicator = estadoIndicator, container = colors.surface)
                                }
                            }

                            proy?.motivoModificacion?.takeIf { it.isNotBlank() }?.let {
                                Text("Ajuste acordado: $it", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }

                            when {
                                errorDetalle -> {
                                    CuidaleEmptyState(
                                        title = "Sin conexión a internet",
                                        subtitle = "No se pudieron obtener los datos de este turno. Verifica tu conexión a internet e inténtalo de nuevo.",
                                        icon = Icons.Default.CloudOff,
                                        tint = colors.error,
                                        actionText = "Reintentar",
                                        onActionClick = { reintento++ },
                                        compact = true
                                    )
                                }
                                registro == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                registro.realizado || registro.enCurso || registro.inicioMs > 0 -> {
                                    DetalleRegistroDia(registro, tieneTurno)
                                }
                                else -> {
                                    CuidaleEmptyState(
                                        title = if (dia.isBefore(hoy)) "Sin registro de turno" else "Turno agendado (Pendiente)",
                                        subtitle = if (dia.isBefore(hoy)) {
                                            "No se registraron tareas ni marcaciones de entrada o salida para este día en el sistema."
                                        } else {
                                            "Este turno se realizará el ${dia.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-CL")))}. Cuando el cuidador inicie y cierre la jornada, las tareas y fotos aparecerán aquí."
                                        },
                                        icon = if (dia.isBefore(hoy)) Icons.Default.EventBusy else Icons.Default.EventAvailable,
                                        tint = if (dia.isBefore(hoy)) colors.onSurfaceVariant else colors.primary,
                                        compact = true
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                val diaActual: LocalDate = listDiasPager.getOrElse(pagerState.currentPage) { diaInicial }
                val tieneTurnoActual = !horario.esDiaLibre(sol, diaActual)
                if (tieneTurnoActual && !diaActual.isBefore(hoy) && sol.estado == "cerrada") {
                    Button(onClick = {
                        modFechaInicial = diaActual
                        proponerSoloDia = true
                        diaInspeccionado = null
                        showProponerModDialog = true
                    }) {
                        Text("Pedir cambio para este día")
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
            soloDia = proponerSoloDia,
            tipoContrato = tipoDur,
            diasPatronActual = sol.patronSemanal?.diasSemana.orEmpty().ifEmpty { listOf(1, 2, 3, 4, 5) },
            entradaActual = defEntrada,
            salidaActual = defSalida,
            tipoInicial = if (proponerPatron && tipoDur != TipoDuracion.TEMPORAL_CORTO) {
                TipoModificacionHorario.NUEVO_PATRON_PERMANENTE
            } else {
                TipoModificacionHorario.DIA_PUNTUAL
            },
            onDismiss = { showProponerModDialog = false; proponerPatron = false },
            onSubmit = { mod ->
                showProponerModDialog = false
                proponerPatron = false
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
    // =========================================================================
    // DIALOG: CAMBIAR FRECUENCIA DE PAGO
    // =========================================================================
    if (showProponerFrecuenciaDialog) {
        var freqElegida by remember { mutableStateOf(FrecuenciaPago.fromString(sol.frecuenciaPago)) }
        AlertDialog(
            onDismissRequest = { showProponerFrecuenciaDialog = false },
            title = { Text("Proponer frecuencia de pago", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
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
private fun DetalleRegistroDia(registro: FirebaseFunctionsApi.DetalleDia, tieneTurno: Boolean) {
    val colors = MaterialTheme.colorScheme
    val hora = DateTimeFormatter.ofPattern("HH:mm").withZone(HorarioUtils.ZONA_CHILE)
    fun formato(ms: Long) = hora.format(java.time.Instant.ofEpochMilli(ms))

    val entrada = if (registro.inicioMs > 0) formato(registro.inicioMs) else registro.entradaHistorica
    val salida = if (registro.cierreMs > 0) formato(registro.cierreMs) else registro.salidaHistorica
    if (entrada.isNotBlank()) Text("Entrada registrada: $entrada", color = colors.onSurface)
    if (salida.isNotBlank()) Text("Salida registrada: $salida", color = colors.onSurface)
    if (registro.acciones.isNotEmpty()) {
        Text("Acciones registradas", style = MaterialTheme.typography.titleSmall, color = colors.onSurface, fontWeight = FontWeight.Bold)
        registro.acciones.forEach { Text(it, color = colors.onSurfaceVariant) }
    }
    if (registro.horas > 0) Text("Horas trabajadas: ${MontoUtils.formatHoras(registro.horas)} h", color = colors.onSurface, fontWeight = FontWeight.SemiBold)
    if (registro.observaciones.isNotEmpty()) {
        Text("Observaciones del turno", style = MaterialTheme.typography.titleSmall, color = colors.onSurface, fontWeight = FontWeight.Bold)
        registro.observaciones.forEach { Text(it, color = colors.onSurfaceVariant) }
    }

    val tareas = if (tieneTurno && !registro.realizado) registro.tareas + registro.previstas else registro.tareas
    if (tieneTurno || registro.realizado || tareas.isNotEmpty()) {
        HorizontalDivider(color = colors.outline.copy(alpha = 0.3f))
        Text("Tareas", style = MaterialTheme.typography.titleSmall, color = colors.onSurface, fontWeight = FontWeight.Bold)
        if (tareas.isEmpty()) Text("Sin tareas registradas para este día.", color = colors.onSurfaceVariant)
        tareas.sortedBy { it.horario }.forEach { tarea ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tarea.titulo, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                Text(
                    listOf(tarea.estado, tarea.horario).filter { it.isNotBlank() }.joinToString(" · "),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
                if (tarea.descripcion.isNotBlank()) Text(tarea.descripcion, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                if (tarea.completadaMs > 0) Text("Registrada a las ${formato(tarea.completadaMs)}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                if (tarea.notas.isNotBlank()) Text("Notas: ${tarea.notas}", color = colors.onSurface, style = MaterialTheme.typography.bodySmall)
                if (tarea.fotoUrl.isNotBlank()) {
                    coil3.compose.AsyncImage(
                        model = tarea.fotoUrl,
                        contentDescription = "Evidencia de ${tarea.titulo}",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TurnoProyectadoRow(
    turno: com.example.cuidaleapp.utils.TurnoProyectado,
    tieneRegistroRealizado: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    val hoy = remember { HorarioUtils.hoyChile() }

    val (badgeText, badgeColor, containerColor) = when {
        tieneRegistroRealizado -> Triple("Realizado (Con registro)", customColors.success, CuidaleThemeExtras.successContainer)
        turno.estado == EstadoTurnoProyectado.PROGRAMADO && turno.fecha.isBefore(hoy) -> Triple("No realizado", colors.error, colors.errorContainer.copy(alpha = 0.4f))
        turno.estado == EstadoTurnoProyectado.PROGRAMADO -> Triple("Programado", colors.primary, colors.primaryContainer.copy(alpha = 0.4f))
        turno.estado == EstadoTurnoProyectado.FERIADO_BLOQUEADO -> Triple("Feriado (No trabaja)", colors.error, colors.errorContainer.copy(alpha = 0.3f))
        turno.estado == EstadoTurnoProyectado.FERIADO_NORMAL -> Triple("Feriado (Normal)", customColors.warning, customColors.warningContainer.copy(alpha = 0.5f))
        turno.estado == EstadoTurnoProyectado.FERIADO_ESPECIAL -> Triple("Feriado (Especial)", colors.primary, colors.primaryContainer.copy(alpha = 0.5f))
        turno.estado == EstadoTurnoProyectado.MODIFICADO -> Triple("Modificado", colors.primary, colors.primaryContainer.copy(alpha = 0.5f))
        turno.estado == EstadoTurnoProyectado.CANCELADO -> Triple("Cancelado", colors.error, colors.errorContainer.copy(alpha = 0.3f))
        else -> Triple("Programado", colors.primary, colors.primaryContainer.copy(alpha = 0.4f))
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
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Text(
                    text = if (turno.esLaborable) "${turno.horaEntrada} – ${turno.horaSalida} (${MontoUtils.formatHoras(turno.horas)}h)"
                    else turno.motivoModificacion ?: "Sin atención",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            CuidaleStatusBadge(
                text = badgeText,
                indicator = badgeColor,
                container = containerColor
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
    soloDia: Boolean,
    tipoContrato: TipoDuracion,
    diasPatronActual: List<Int>,
    entradaActual: String,
    salidaActual: String,
    tipoInicial: TipoModificacionHorario = TipoModificacionHorario.DIA_PUNTUAL,
    onDismiss: () -> Unit,
    onSubmit: (ModificacionHorario) -> Unit
) {
    val hoy = remember { HorarioUtils.hoyChile() }
    var tipoMod by remember { mutableStateOf(tipoInicial) }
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
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            android.app.TimePickerDialog(
                context,
                { _, hourOfDay, minute ->
                    entrada = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                    showInPicker = false
                },
                h, m, true
            ).apply {
                setOnCancelListener { showInPicker = false }
                setOnDismissListener { showInPicker = false }
            }.show()
        }
    }

    if (showOutPicker) {
        val (h, m) = salida.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 18) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            android.app.TimePickerDialog(
                context,
                { _, hourOfDay, minute ->
                    salida = String.format(Locale.US, "%02d:%02d", hourOfDay, minute)
                    showOutPicker = false
                },
                h, m, true
            ).apply {
                setOnCancelListener { showOutPicker = false }
                setOnDismissListener { showOutPicker = false }
            }.show()
        }
    }

    val horasValidas = cancelaTurno || HorarioUtils.esHorarioTurnoValido(entrada, salida)
    val diasValidos = tipoMod == TipoModificacionHorario.DIA_PUNTUAL || HorarioUtils.validarPatronMax6Dias(diasSemana)
    val motivoValido = motivo.trim().length >= 5
    val canSubmit = horasValidas && diasValidos && motivoValido

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp)
            .heightIn(max = 640.dp),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Proponer cambio de horario", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!soloDia) Text("Tipo de modificación", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                if (!soloDia) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

                OutlinedCard(onClick = { showDatePicker = true }, enabled = !soloDia, modifier = Modifier.fillMaxWidth()) {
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
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (tipoMod == TipoModificacionHorario.DIA_PUNTUAL) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("¿Suspender / cancelar turno ese día?", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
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
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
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
                                Text("Entrada", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(entrada, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        OutlinedCard(onClick = { showOutPicker = true }, modifier = Modifier.weight(1f)) {
                            Column(Modifier.padding(10.dp)) {
                                Text("Salida", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(salida, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                if (!horasValidas) {
                    Text(
                        text = "La hora de salida debe ser posterior a la de entrada (turno de al menos 1 hora dentro del mismo día).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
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
                            else "${motivo.length}/250 caracteres · Visible para ambas partes.",
                            textAlign = TextAlign.Start
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // Resumen de la propuesta en vivo
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text("Resumen de propuesta", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        val resumenTxt = when (tipoMod) {
                            TipoModificacionHorario.DIA_PUNTUAL -> {
                                if (cancelaTurno) "Suspender turno del ${fechaSeleccionada.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-CL")))}"
                                else "Ajuste puntual el ${fechaSeleccionada.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-CL")))}: $entrada a $salida"
                            }
                            TipoModificacionHorario.SEMANA_ESPECIAL -> "Semana especial: ${HorarioUtils.formatDiasSemana(diasSemana)} · $entrada a $salida"
                            TipoModificacionHorario.NUEVO_PATRON_PERMANENTE -> "Nuevo patrón desde ${fechaSeleccionada.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-CL")))}: ${HorarioUtils.formatDiasSemana(diasSemana)} · $entrada a $salida"
                        }
                        Text(resumenTxt, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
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
