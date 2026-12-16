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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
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
import com.example.cuidaleapp.models.TipoTarea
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
    initialTab: Int = 0,
    modificacionInicialId: String? = null,
    abrirTerminoInicial: Boolean = false,
    onVerCobroTermino: (String) -> Unit = {},
    abrirPropuesta: Boolean = false,
    onNavigateToCancelarContrato: (SolicitudCuidado) -> Unit = {}
) {
    val solicitudViva by remember(solicitud.id) {
        solicitudViewModel.observarSolicitud(solicitud.id)
    }.collectAsState(initial = solicitud)
    val contrato = solicitudViva ?: solicitud
    val historialCambios by remember(contrato.id) {
        solicitudViewModel.observarHistorialCambios(contrato.id)
    }.collectAsState(initial = null)
    val sol = historialCambios?.let { contrato.copy(modificaciones = it) } ?: contrato
    val cuidadorAsignado = sol.cuidadorUid?.takeIf { it.isNotBlank() && it != sol.representanteUid }
    val contraparteUid = when {
        cuidadorAsignado == null -> null
        currentUserId == sol.representanteUid -> cuidadorAsignado
        currentUserId == cuidadorAsignado -> sol.representanteUid.takeIf(String::isNotBlank)
        else -> null
    }
    val puedeProponerCambios = contraparteUid != null && sol.estado == "cerrada"

    LaunchedEffect(abrirTerminoInicial, contraparteUid) {
        if (abrirTerminoInicial && contraparteUid != null) {
            onNavigateToCancelarContrato(sol)
        }
    }

    val vigencia = HorarioUtils.vigenciaContrato(sol)
    val horario by observarHorarioContrato(sol.id)
    val turnosReales by remember(sol.id, sol.representanteUid, sol.cuidadorUid, currentUserId) {
        solicitudViewModel.observarTurnosContrato(sol)
    }.collectAsState(initial = emptyList())

    val ahora = recordarHoraChile()
    val hoy = ahora.toLocalDate()
    val jornada = observarJornada(sol.id)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val customColors = CuidaleThemeExtras.customColors

    var selectedTab by remember(initialTab, abrirPropuesta) { mutableIntStateOf(if (abrirPropuesta) 1 else initialTab) } // 0: Agenda, 1: Cambios, 2: Resumen
    var modificacionEnfocada by remember(sol.id, modificacionInicialId) { mutableStateOf(modificacionInicialId) }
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
    LaunchedEffect(sol.id, abrirPropuesta, puedeProponerCambios) {
        if (abrirPropuesta && puedeProponerCambios) {
            modFechaInicial = hoy
            proponerSoloDia = false
            proponerPatron = true
            showProponerModDialog = true
        }
    }
    var modARechazar by remember { mutableStateOf<ModificacionHorario?>(null) }
    var cerrarHilo by remember { mutableStateOf(false) }
    var modAContraproponer by remember { mutableStateOf<ModificacionHorario?>(null) }
    LaunchedEffect(sol.id, puedeProponerCambios) {
        if (!puedeProponerCambios) {
            showProponerModDialog = false
            showProponerFrecuenciaDialog = false
            modARechazar = null
            modAContraproponer = null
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
    val fechasActivasCal = remember(turnosProyectadosCal, horario, inicioCal, finCal, vigencia) {
        val proyActivos = turnosProyectadosCal.filter { it.esLaborable }.map { it.fecha }.toSet()
        val contratoActivos = horario.turnos.keys
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .filter { it in vigencia && !it.isBefore(inicioCal) && !it.isAfter(finCal) }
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

    val estadosTurno = if (jornada == null) emptyMap() else fechasActivasCal.mapNotNull { dia ->
        val fecha = dia.toString()
        val marca = when {
            dia in turnosPasadosRealizados -> "cerrado"
            else -> jornada.estadoDelDia(dia)
        }
        val estado = horario.turnos[fecha]?.estadoMarcacion(dia, ahora, marca)
        estado?.let { dia to it }
    }.toMap()
    val diasNoTrabajados = estadosTurno.filterValues { it == EstadoMarcacion.PERDIDO }.keys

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
        if (ocupado || !puedeProponerCambios) return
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
                    val otherUid = contraparteUid
                    if (otherUid != null) {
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
                        if (sol.estado in listOf("activa", "acordada", "cerrada", "finalizada") &&
                            (currentUserId == sol.representanteUid || currentUserId == sol.cuidadorUid)) {
                            item {
                            }
                        }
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
                                    enabled = puedeProponerCambios,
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
                                    habilitado = { true },
                                    vigencia = vigencia,
                                    consultarPasados = true,
                                    diasNoTrabajados = diasNoTrabajados,
                                    estadosTurno = estadosTurno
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
                                    subtitle = if (puedeProponerCambios) "Cambia de semana o mes, o propone un nuevo patrón."
                                        else "Cambia de semana o mes para consultar la agenda.",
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
                                            estadoMarcacion = estadosTurno[fecha],
                                            onClick = { diaInspeccionado = fecha }
                                        )
                                    }
                                }
                            }
                        }

                        // Sincronización para check-in de turnos en backend (solo representante)
                        if (isRepresentative && puedeProponerCambios) {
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
                    val hilosModificacion = remember(sol.modificaciones, modificacionEnfocada) {
                        val porId = sol.modificaciones.associateBy { it.id }
                        sol.modificaciones.groupBy { mod ->
                            var raiz = mod
                            val visitados = mutableSetOf(mod.id)
                            while (true) {
                                val padre = porId[raiz.parentId] ?: break
                                if (!visitados.add(padre.id)) break
                                raiz = padre
                            }
                            raiz.id
                        }.values.map { hilo -> hilo.sortedBy { it.createdAt } }.sortedWith(
                            compareByDescending<List<ModificacionHorario>> { hilo ->
                                modificacionEnfocada != null && hilo.any { it.id == modificacionEnfocada }
                            }.thenByDescending { it.last().estado == "PENDIENTE" }
                                .thenByDescending { it.last().createdAt }
                        )
                    }
                    val listaCambios = androidx.compose.foundation.lazy.rememberLazyListState()
                    val hiloEnfocado = hilosModificacion.firstOrNull()?.takeIf { hilo ->
                        modificacionEnfocada != null && hilo.any { it.id == modificacionEnfocada }
                    }?.first()?.id
                    LaunchedEffect(hiloEnfocado, modificacionEnfocada) {
                        if (hiloEnfocado != null) listaCambios.scrollToItem(3)
                    }
                    LazyColumn(
                        state = listaCambios,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            HardShadowButton(
                                text = "Proponer cambio de horario o patrón",
                                enabled = puedeProponerCambios,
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
                                    TextButton(
                                        onClick = { showProponerFrecuenciaDialog = true },
                                        enabled = puedeProponerCambios
                                    ) {
                                        Text("Cambiar")
                                    }
                                }

                                val propFreq = sol.frecuenciaPagoPropuesta
                                if (puedeProponerCambios && !propFreq.isNullOrBlank()) {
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

                        // Lista de modificaciones solicitadas en Hilos de negociación
                        item {
                            Text(
                                text = "Solicitudes de cambio y ajustes (${sol.modificaciones.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }



                        if (hilosModificacion.isEmpty()) {
                            item {
                                CuidaleEmptyState(
                                    title = "Sin modificaciones registradas",
                                    subtitle = when {
                                        cuidadorAsignado == null -> "Podrás proponer cambios cuando haya un cuidador asignado y el servicio esté confirmado."
                                        puedeProponerCambios -> "Puedes proponer cambios para un día, una semana o el horario habitual."
                                        else -> "Las propuestas están disponibles durante un servicio confirmado."
                                    },
                                    icon = Icons.Default.HistoryEdu,
                                    compact = true
                                )
                            }
                        } else {
                            items(hilosModificacion, key = { hilo -> hilo.first().id }) { hilo ->
                                ModificacionThreadCard(
                                    hilo = hilo,
                                    currentUserId = currentUserId,
                                    esParticipante = puedeProponerCambios,
                                    onAceptar = { mod ->
                                        solicitudViewModel.responderModificacionHorario(
                                            solicitud = sol,
                                            modificacionId = mod.id,
                                            acepta = true,
                                            onSuccess = { scope.launch { snackbarHostState.showSnackbar("Cambio aceptado y aplicado a la agenda.") } },
                                            onError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
                                        )
                                    },
                                    onContraproponer = { mod ->
                                        modAContraproponer = mod
                                    },
                                    onCancelar = { mod ->
                                        cerrarHilo = false
                                        modARechazar = mod
                                    },
                                    onCerrar = { mod ->
                                        cerrarHilo = true
                                        modARechazar = mod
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
                                    val anteriorRef = desdeRes.minusDays(1)
                                    val puedeRetrocederResumen = anteriorRef >= startLocalDateRes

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
                                            if (puedeRetrocederResumen) {
                                                IconButton(onClick = { refResumen = anteriorRef }) {
                                                    Icon(Icons.Default.ChevronLeft, contentDescription = "Período anterior")
                                                }
                                            } else {
                                                Spacer(Modifier.size(48.dp))
                                            }
                                            Text(tituloRes, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                            IconButton(onClick = { refResumen = hastaRes.plusDays(1) }) {
                                                Icon(Icons.Default.ChevronRight, contentDescription = "Período siguiente")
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
            val minD = maxOf(minOf(start, diaInicial), diaInicial.minusDays(182))
            val maxD = maxOf(end, diaInicial)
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
                        if (pagerState.currentPage > 0) {
                            IconButton(onClick = {
                                coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                            }) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Día anterior")
                            }
                        } else {
                            Spacer(Modifier.size(48.dp))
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
                        val cambioAplicado = remember(sol.modificaciones, dia) {
                            cambioAplicadoDelDia(sol.modificaciones, dia)
                        }
                        val proy = remember(sol, dia, proyPorFecha) {
                            proyPorFecha[dia] ?: HorarioUtils.proyectarTurnos(sol, dia, dia).firstOrNull()
                        }
                        val feriado = HorarioUtils.getFeriadoInfo(dia)
                        val aprobado = horario.turnos[dia.toString()]
                        val fueraContrato = dia !in vigencia
                        val tieneTurno = !fueraContrato && !horario.esDiaLibre(sol, dia)
                        var detalle by remember(currentUserId, sol.id, dia) {
                            mutableStateOf(com.example.cuidaleapp.utils.AppDiskCacheStore.loadDetalleDia(sol.id, dia.toString()))
                        }
                        var errorDetalle by remember(sol.id, dia) { mutableStateOf(false) }
                        var reintento by remember(sol.id, dia, page) { mutableIntStateOf(0) }

                        LaunchedEffect(sol.id, dia, reintento, turnosReales, jornada, fueraContrato) {
                            if (fueraContrato) return@LaunchedEffect
                            errorDetalle = false
                            try {
                                detalle = FirebaseFunctionsApi.detalleDia(sol.id, dia.toString())
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                if (e is com.google.firebase.functions.FirebaseFunctionsException &&
                                    e.code in setOf(com.google.firebase.functions.FirebaseFunctionsException.Code.PERMISSION_DENIED,
                                        com.google.firebase.functions.FirebaseFunctionsException.Code.UNAUTHENTICATED)
                                ) detalle = null
                                errorDetalle = detalle == null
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
                                fueraContrato -> Triple("Fuera del contrato", colors.onSurfaceVariant, colors.surfaceVariant)
                                registro?.enCurso == true -> Triple("En turno", colors.primary, colors.primaryContainer.copy(alpha = 0.4f))
                                registro?.realizado == true || (registro != null && registro.horas > 0) -> Triple("Turno terminado", customColors.success, CuidaleThemeExtras.successContainer)
                                tieneTurno && dia in diasNoTrabajados -> Triple("Turno no trabajado", colors.error, colors.errorContainer.copy(alpha = 0.35f))
                                estadosTurno[dia] != null -> {
                                    val estado = estadosTurno.getValue(dia)
                                    Triple(estado.etiqueta, estado.color(), colors.surfaceVariant)
                                }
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
                                    CuidaleStatusBadge(text = if (fueraContrato) "Sin contrato" else if (tieneTurno) "Agendado" else "Libre", indicator = estadoIndicator, container = colors.surface)
                                }
                            }

                            if (cambioAplicado != null) {
                                ResultadoCambioDia(
                                    resultado = when {
                                        tieneTurno -> {
                                            val entrada = aprobado?.entrada ?: proy?.horaEntrada
                                            val salida = aprobado?.salida ?: proy?.horaSalida
                                            if (entrada != null && salida != null) "Horario vigente: $entrada a $salida"
                                            else "Turno agendado"
                                        }
                                        cambioAplicado.cancelaTurno -> "Turno suspendido"
                                        else -> "Sin turno programado"
                                    },
                                    onVerDetalle = {
                                        diaInspeccionado = null
                                        modificacionEnfocada = cambioAplicado.id
                                        selectedTab = 1
                                    }
                                )
                            }

                            when {
                                fueraContrato -> CuidaleEmptyState(
                                    title = "Fuera del contrato",
                                    subtitle = "El contrato no cubre esta fecha.",
                                    icon = Icons.Default.EventBusy,
                                    tint = colors.onSurfaceVariant,
                                    compact = true
                                )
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
                                tieneTurno -> {
                                    DetalleRegistroDia(
                                        registro = registro,
                                        tieneTurno = true,
                                        solicitud = sol,
                                        fecha = dia,
                                        horaEntradaPrevista = aprobado?.entrada ?: proy?.horaEntrada ?: "",
                                        horaSalidaPrevista = aprobado?.salida ?: proy?.horaSalida ?: ""
                                    )
                                }
                                else -> {
                                    CuidaleEmptyState(
                                        title = "Día libre (Sin atención)",
                                        subtitle = "No hay un turno programado para este día.",
                                        icon = Icons.Default.EventAvailable,
                                        tint = colors.onSurfaceVariant,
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
                val tieneTurnoActual = diaActual in vigencia && !horario.esDiaLibre(sol, diaActual)
                if (tieneTurnoActual && !diaActual.isBefore(hoy) && puedeProponerCambios) {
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
    if (puedeProponerCambios && showProponerModDialog) {
        ProponerModificacionDialog(
            fechaInicial = modFechaInicial,
            soloDia = proponerSoloDia,
            tipoContrato = tipoDur,
            vigencia = vigencia,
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
    if (puedeProponerCambios && modARechazar != null) {
        val targetMod = modARechazar!!
        MotivoCambioDialog(
            cerrar = cerrarHilo,
            onDismiss = { modARechazar = null },
            onConfirm = { motivoRechazo ->
                solicitudViewModel.responderModificacionHorario(
                    solicitud = sol,
                    modificacionId = targetMod.id,
                    acepta = false,
                    motivoRespuesta = motivoRechazo,
                    cerrarHilo = cerrarHilo,
                    onSuccess = {
                        modARechazar = null
                        scope.launch { snackbarHostState.showSnackbar(if (cerrarHilo) "Hilo cerrado definitivamente." else "Propuesta cancelada.") }
                    },
                    onError = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err) }
                    }
                )
            }
        )
    }

    if (puedeProponerCambios && modAContraproponer != null) {
        val targetMod = modAContraproponer!!
        ProponerModificacionDialog(
            fechaInicial = runCatching { LocalDate.parse(targetMod.fechaAfectada) }.getOrDefault(hoy),
            soloDia = false,
            tipoContrato = tipoDur,
            vigencia = vigencia,
            diasPatronActual = sol.patronSemanal?.diasSemana.orEmpty(),
            entradaActual = defEntrada,
            salidaActual = defSalida,
            modificacionBase = targetMod,
            onDismiss = { modAContraproponer = null },
            onSubmit = { contraMod ->
                solicitudViewModel.proponerModificacionHorario(
                    solicitud = sol,
                    modificacion = contraMod,
                    onSuccess = {
                        modAContraproponer = null
                        scope.launch { snackbarHostState.showSnackbar("Propuesta enviada al hilo.") }
                    },
                    onError = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err) }
                    }
                )
            }
        )
    }

    // DIALOG: CAMBIAR FRECUENCIA DE PAGO
    // =========================================================================
    if (puedeProponerCambios && showProponerFrecuenciaDialog) {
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

private fun cambioAplicadoDelDia(cambios: List<ModificacionHorario>, dia: LocalDate): ModificacionHorario? {
    val aceptados = cambios.filter { it.estado == "ACEPTADO" }
    val fecha = dia.toString()
    val lunes = dia.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
    return aceptados.lastOrNull { it.tipo == TipoModificacionHorario.DIA_PUNTUAL.name && it.fechaAfectada == fecha }
        ?: aceptados.lastOrNull { it.tipo == TipoModificacionHorario.SEMANA_ESPECIAL.name && it.fechaAfectada == lunes }
        ?: aceptados.filter { it.tipo == TipoModificacionHorario.NUEVO_PATRON_PERMANENTE.name }
            .mapNotNull { cambio ->
                val inicio = runCatching {
                    LocalDate.parse(cambio.fechaAplicacionNuevoPatron ?: cambio.fechaAfectada)
                }.getOrNull() ?: return@mapNotNull null
                if (inicio <= dia) inicio to cambio else null
            }
            .sortedBy { it.first }
            .lastOrNull()?.second
}

@Composable
private fun TerminoContratoDialog(
    solicitudId: String,
    currentUserId: String,
    estadoContrato: String,
    onDismiss: () -> Unit,
    onVerCobro: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val hoy = HorarioUtils.hoyChile().toString()
    var resumen by remember { mutableStateOf<FirebaseFunctionsApi.ResumenTermino?>(null) }
    var fecha by remember { mutableStateOf(hoy) }
    var motivo by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }

    suspend fun consultar() {
        resumen = checkNotNull(FirebaseFunctionsApi.gestionarTermino(solicitudId)) {
            "No se pudo obtener el resumen."
        }
    }
    fun ejecutar(accion: String) {
        if (ocupado) return
        ocupado = true
        error = null
        scope.launch {
            try {
                if (accion != "consultar_termino") {
                    FirebaseFunctionsApi.gestionarTermino(solicitudId, accion, fecha, motivo, resumen?.propuestaId.orEmpty())
                    motivo = ""
                }
                consultar()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.localizedMessage ?: "No se pudo actualizar el término."
            } finally {
                ocupado = false
            }
        }
    }
    LaunchedEffect(solicitudId, estadoContrato) { ejecutar("consultar_termino") }

    AlertDialog(
        onDismissRequest = { if (!ocupado) onDismiss() },
        title = { Text("Término del contrato") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (ocupado) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    if (resumen == null) TextButton(onClick = { ejecutar("consultar_termino") }) { Text("Reintentar") }
                }
                resumen?.let { info ->
                    Text(
                        when (info.estado) {
                            "propuesto" -> "Propuesta pendiente"
                            "en_revision" -> "Término en revisión"
                            "acordado" -> "Término acordado"
                            "finalizado" -> if (info.pendiente > 0 || info.vencido > 0 || info.enRevision > 0)
                                "Finalizado · Cobros pendientes" else "Contrato finalizado"
                            else -> if (info.contratoActivo) "Contrato activo" else "Contrato finalizado"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    info.finPactado?.let { Text("Fin pactado: $it") }
                    if (info.fecha.isNotBlank()) Text("Último día de servicio: ${info.fecha}")
                    if (info.turnoEnCurso) Text("Hay un turno en curso. Registra la salida y la entrega del cuidado antes del cierre.")
                    else if (info.ultimoTurno.isNotBlank()) Text("Último turno registrado: ${info.ultimoTurno}")
                    if (info.motivo.isNotBlank()) Text("Motivo: ${info.motivo}")
                    if (info.motivoRespuesta.isNotBlank()) Text("Respuesta: ${info.motivoRespuesta}")
                    HorizontalDivider()
                    Text("Resumen de cobros registrados", fontWeight = FontWeight.SemiBold)
                    Text("Pagado: ${MontoUtils.formatClp(info.pagado)}")
                    Text("Pendiente: ${MontoUtils.formatClp(info.pendiente)}")
                    Text("Vencido: ${MontoUtils.formatClp(info.vencido)}")
                    Text("En revisión: ${MontoUtils.formatClp(info.enRevision)}")
                    if (info.precioGlobal) {
                        Text("Precio global: revisen el importe pactado y los abonos antes de liquidar el saldo.")
                    }
                    info.cobros.filter { it.estado != "pagado" }.forEach { cobro ->
                        val etiqueta = when (cobro.estado) {
                            "vencido" -> "Vencido"
                            "enRevision" -> "En revisión"
                            else -> "Pendiente"
                        }
                        Text(listOf(etiqueta, MontoUtils.formatClp(cobro.monto), cobro.vencimiento).filter { it.isNotBlank() }.joinToString(" · "))
                        TextButton(onClick = { onVerCobro(cobro.id) }) { Text("Ver cobro") }
                    }
                    if (info.contratoActivo && info.estado != "acordado") {
                        HorizontalDivider()
                        val puedeResponder = info.estado == "propuesto" && info.autorUid != currentUserId
                        OutlinedTextField(
                            value = fecha,
                            onValueChange = { fecha = it.take(10) },
                            label = { Text("Último día (AAAA-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = motivo,
                            onValueChange = { motivo = it.take(300) },
                            label = { Text("Motivo") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (puedeResponder) {
                            Button(enabled = !ocupado, onClick = { ejecutar("aceptar_termino") }) { Text("Aceptar término") }
                            TextButton(enabled = !ocupado && motivo.trim().length >= 5, onClick = { ejecutar("revisar_termino") }) {
                                Text("Solicitar revisión")
                            }
                        }
                        OutlinedButton(enabled = !ocupado && motivo.trim().length >= 5, onClick = { ejecutar("proponer_termino") }) {
                            Text(if (puedeResponder) "Proponer otra fecha" else "Proponer término")
                        }
                    }
                    Text(
                        "Los cobros conservan sus vencimientos. Si existe una relación laboral, tramiten el término y el finiquito por la vía que corresponda.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = { TextButton(enabled = !ocupado, onClick = onDismiss) { Text("Cerrar") } }
    )
}

@Composable
private fun ResultadoCambioDia(resultado: String, onVerDetalle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val acento = CuidaleThemeExtras.customColors.success
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = androidx.compose.ui.graphics.lerp(colors.surface, CuidaleThemeExtras.successContainer, 0.35f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.5.dp, acento.copy(alpha = 0.75f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = acento, modifier = Modifier.size(20.dp))
                Text("Cambio aplicado", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Text(resultado, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onVerDetalle) { Text("Ver en detalle") }
        }
    }
}

private fun calcularAtrasoTurno(
    horario: TurnoProgramado,
    inicioMs: Long,
    fecha: LocalDate,
    ahora: java.time.ZonedDateTime
): String {
    val salida = horario.termino(fecha, ahora.zone)
    val inicioReal = if (inicioMs > 0) java.time.Instant.ofEpochMilli(inicioMs).atZone(ahora.zone) else null
    val minutos = horario.minutosDeAtraso(fecha, ahora, inicioReal)
    return when {
        inicioReal == null && salida != null && ahora >= salida -> "Atraso al cierre: ${formatoAtraso(minutos)} · Sin entrada"
        minutos <= 0L -> "Sin atraso"
        inicioReal != null -> "Atraso al iniciar: ${formatoAtraso(minutos)}"
        else -> "Atraso acumulado: ${formatoAtraso(minutos)}"
    }
}

private fun resolverTipoTarea(tipoStr: String, tituloStr: String): TipoTarea {
    runCatching { TipoTarea.valueOf(tipoStr) }.getOrNull()?.let { return it }
    val tituloLower = tituloStr.lowercase()
    return when {
        "medicam" in tituloLower || "remedio" in tituloLower || "pildora" in tituloLower || "pastilla" in tituloLower || "dosis" in tituloLower || "fármaco" in tituloLower -> TipoTarea.MEDICACION
        "inyec" in tituloLower || "vacuna" in tituloLower -> TipoTarea.INYECCION
        "suero" in tituloLower -> TipoTarea.CAMBIO_SUERO
        "postura" in tituloLower || "posicion" in tituloLower || "rotar" in tituloLower -> TipoTarea.CAMBIO_POSTURA
        "comida" in tituloLower || "almuerzo" in tituloLower || "desayuno" in tituloLower || "cena" in tituloLower -> TipoTarea.COMIDA
        "aseo" in tituloLower || "baño" in tituloLower || "ducha" in tituloLower || "higiene" in tituloLower -> TipoTarea.HIGIENE
        "actividad" in tituloLower || "paseo" in tituloLower || "camin" in tituloLower -> TipoTarea.ACTIVIDAD
        else -> TipoTarea.OTRO
    }
}

@Composable
private fun resolverEstadoColor(estadoStr: String): Pair<String, Color> {
    val isDark = CuidaleThemeExtras.customColors.isDark
    return when {
        estadoStr.equals("Completada", ignoreCase = true) || estadoStr.equals("Realizada", ignoreCase = true) ->
            "Realizada" to (if (isDark) Color(0xFF6ADE96) else Color(0xFF187842))
        estadoStr.equals("No administrada", ignoreCase = true) ->
            "No administrada" to (if (isDark) Color(0xFFFF8798) else Color(0xFFB9233B))
        estadoStr.equals("Pospuesta", ignoreCase = true) || estadoStr.equals("Postergada", ignoreCase = true) ->
            "Pospuesta" to (if (isDark) Color(0xFFC8ADFF) else Color(0xFF6946B6))
        estadoStr.equals("Atrasada", ignoreCase = true) ->
            "Atrasada" to (if (isDark) Color(0xFFFFC076) else Color(0xFFA75509))
        else ->
            (if (estadoStr.isNotBlank()) estadoStr else "Programada") to (if (isDark) Color(0xFF78C9FF) else Color(0xFF0069A6))
    }
}

@Composable
private fun TareaItemCardInDialog(tarea: FirebaseFunctionsApi.TareaDelDia) {
    val colors = MaterialTheme.colorScheme
    val (statusLabel, statusColor) = resolverEstadoColor(tarea.estado)
    val tipoTarea = resolverTipoTarea(tarea.tipo, tarea.titulo)
    val icon = getIconForTaskType(tipoTarea)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CuidaleThemeExtras.requestSurface,
        border = BorderStroke(1.dp, CuidaleThemeExtras.requestBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = statusColor.copy(alpha = 0.12f),
                    shape = CircleShape,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tarea.titulo,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (tarea.horario.isNotBlank()) {
                            Text(
                                text = "Horario: ${tarea.horario}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Text(
                text = "Indicaciones",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Black,
                color = statusColor
            )
            Text(
                text = if (tarea.descripcion.isNotBlank()) tarea.descripcion else "Sin indicaciones específicas.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )

            if (tarea.estado.equals("Postergada", ignoreCase = true) || tarea.estado.equals("No administrada", ignoreCase = true)) {
                if (tarea.notas.isNotBlank()) {
                    Text(
                        text = "Motivo:",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        color = Color.Red
                    )
                    Text(
                        text = tarea.notas,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            if (tarea.completadaMs > 0) {
                val horaFmt = DateTimeFormatter.ofPattern("HH:mm").withZone(HorarioUtils.ZONA_CHILE)
                    .format(java.time.Instant.ofEpochMilli(tarea.completadaMs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.History, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Realizada a las $horaFmt",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF4CAF50),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            val obsCuidador = tarea.observacionCuidador.ifBlank { tarea.notas }
            val obsRep = tarea.observacionRepresentante

            if (obsCuidador.isNotBlank() && !tarea.estado.equals("Postergada", ignoreCase = true)) {
                Text(
                    text = "Observación del Cuidador:",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    color = statusColor
                )
                Text(
                    text = obsCuidador,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface
                )
            }

            if (obsRep.isNotBlank()) {
                Text(
                    text = "Observación del Representante:",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    color = colors.primary
                )
                Text(
                    text = obsRep,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface
                )
            }

            if (tarea.sinEvidenciaFotografica) {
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

            if (tarea.fotoUrl.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.05f))
                ) {
                    coil3.compose.AsyncImage(
                        model = tarea.fotoUrl,
                        contentDescription = "Evidencia de ${tarea.titulo}",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun DetalleRegistroDia(
    registro: FirebaseFunctionsApi.DetalleDia,
    tieneTurno: Boolean,
    solicitud: SolicitudCuidado,
    fecha: LocalDate,
    horaEntradaPrevista: String,
    horaSalidaPrevista: String
) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    val horaFmt = DateTimeFormatter.ofPattern("HH:mm").withZone(HorarioUtils.ZONA_CHILE)
    fun formato(ms: Long) = if (ms > 0) horaFmt.format(java.time.Instant.ofEpochMilli(ms)) else ""

    val hayCuidador = !solicitud.cuidadorUid.isNullOrBlank()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (hayCuidador) colors.surfaceVariant.copy(alpha = 0.4f) else colors.errorContainer.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, if (hayCuidador) colors.outline.copy(alpha = 0.25f) else colors.error.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    imageVector = if (hayCuidador) Icons.Default.Person else Icons.Default.PersonOff,
                    contentDescription = null,
                    tint = if (hayCuidador) colors.primary else colors.error,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (hayCuidador) "Cuidador asignado: ${solicitud.cuidadorNombre.ifBlank { "Asignado" }}" else "Sin cuidador asignado",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (hayCuidador) colors.onSurface else colors.error
                )
            }

            if (hayCuidador && tieneTurno) {
                val entradaReal = formato(registro.inicioMs).ifBlank { registro.entradaHistorica }
                val salidaReal = formato(registro.cierreMs).ifBlank { registro.salidaHistorica }
                val ahora = recordarHoraChile()
                val atrasoTexto = calcularAtrasoTurno(
                    TurnoProgramado(entrada = horaEntradaPrevista, salida = horaSalidaPrevista), registro.inicioMs, fecha, ahora
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Inicio de turno", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Text(
                            text = if (entradaReal.isNotBlank()) "Entrada: $entradaReal" else "Previsto: ${horaEntradaPrevista.ifBlank { "Sin hora" }}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Término de turno", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Text(
                            text = if (salidaReal.isNotBlank()) "Salida: $salidaReal" else "Previsto: ${horaSalidaPrevista.ifBlank { "Sin hora" }}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.AccessTime, null, tint = if (atrasoTexto.contains("Atraso")) colors.error else customColors.success, modifier = Modifier.size(14.dp))
                    Text(
                        text = atrasoTexto,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (atrasoTexto.contains("Atraso")) colors.error else customColors.success
                    )
                }
            } else if (!hayCuidador) {
                Text(
                    text = "No hay un cuidador asignado a esta solicitud. No se registra atraso ni marcaciones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }

    if (registro.horas > 0) {
        Text("Horas trabajadas: ${MontoUtils.formatHoras(registro.horas)} h", color = colors.onSurface, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
    if (registro.observaciones.isNotEmpty()) {
        Text("Observaciones del turno:", style = MaterialTheme.typography.titleSmall, color = colors.onSurface, fontWeight = FontWeight.Bold)
        registro.observaciones.forEach { Text("• $it", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
    }

    if (tieneTurno) {
        val todasTareas = (registro.tareas + registro.previstas).distinctBy { 
            if (it.id.isNotBlank()) it.id else "${it.titulo}_${it.horario}" 
        }
        HorizontalDivider(color = colors.outline.copy(alpha = 0.3f))
        Text("Tareas del turno", style = MaterialTheme.typography.titleSmall, color = colors.onSurface, fontWeight = FontWeight.Bold)
        if (todasTareas.isEmpty()) {
            Text("Sin tareas registradas para este día.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                todasTareas.sortedBy { it.horario }.forEach { tarea ->
                    TareaItemCardInDialog(tarea)
                }
            }
        }
    }
}

@Composable
private fun TurnoProyectadoRow(
    turno: com.example.cuidaleapp.utils.TurnoProyectado,
    tieneRegistroRealizado: Boolean = false,
    estadoMarcacion: EstadoMarcacion? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    val hoy = remember { HorarioUtils.hoyChile() }

    val (badgeText, badgeColor, containerColor) = when {
        tieneRegistroRealizado -> Triple("Realizado (Con registro)", customColors.success, CuidaleThemeExtras.successContainer)
        estadoMarcacion == EstadoMarcacion.PERDIDO -> Triple("Turno no trabajado", colors.error, colors.errorContainer.copy(alpha = 0.4f))
        estadoMarcacion != null -> Triple(estadoMarcacion.etiqueta, estadoMarcacion.color(), colors.surfaceVariant)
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



@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProponerModificacionDialog(
    fechaInicial: LocalDate,
    soloDia: Boolean,
    tipoContrato: TipoDuracion,
    vigencia: com.example.cuidaleapp.utils.VigenciaContrato,
    diasPatronActual: List<Int>,
    entradaActual: String,
    salidaActual: String,
    tipoInicial: TipoModificacionHorario = TipoModificacionHorario.DIA_PUNTUAL,
    modificacionBase: ModificacionHorario? = null,
    onDismiss: () -> Unit,
    onSubmit: (ModificacionHorario) -> Unit
) {
    val hoy = remember { HorarioUtils.hoyChile() }
    var tipoMod by remember(modificacionBase) {
        mutableStateOf(
            modificacionBase?.let { TipoModificacionHorario.fromString(it.tipo) } ?: tipoInicial
        )
    }
    var fechaSeleccionada by remember(modificacionBase, fechaInicial) {
        mutableStateOf(
            modificacionBase?.let { runCatching { LocalDate.parse(it.fechaAfectada) }.getOrNull() }
                ?: (if (fechaInicial.isBefore(hoy)) hoy else fechaInicial)
        )
    }
    var cancelaTurno by remember(modificacionBase) { mutableStateOf(modificacionBase?.cancelaTurno ?: false) }
    var diasSemana by remember(modificacionBase, diasPatronActual) {
        mutableStateOf(modificacionBase?.diasSemana?.ifEmpty { diasPatronActual } ?: diasPatronActual)
    }
    var entrada by remember(modificacionBase, entradaActual) {
        mutableStateOf(modificacionBase?.nuevoHorarioEntrada ?: entradaActual)
    }
    var salida by remember(modificacionBase, salidaActual) {
        mutableStateOf(modificacionBase?.nuevoHorarioSalida ?: salidaActual)
    }
    var motivo by remember { mutableStateOf("") }

    var showDatePicker by remember { mutableStateOf(false) }
    var showInPicker by remember { mutableStateOf(false) }
    var showOutPicker by remember { mutableStateOf(false) }

    if (showDatePicker) {
        val minMillis = hoy.atStartOfDay(HorarioUtils.ZONA_CHILE).toInstant().toEpochMilli()
        val initMillis = HorarioUtils.millisParaPicker(fechaSeleccionada)
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    HorarioUtils.fechaDePicker(utcTimeMillis)?.let { it >= hoy && it in vigencia } == true
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    HorarioUtils.fechaDePicker(pickerState.selectedDateMillis)?.let { fechaSeleccionada = it }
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
    val canSubmit = horasValidas && diasValidos && motivoValido && fechaSeleccionada in vigencia

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = 592.dp)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(if (modificacionBase == null) "Proponer cambio de horario" else "Contrapropuesta de horario", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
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
                    supportingText = { Text("Entre 5 y 250 caracteres") },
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
                            fechaAplicacionNuevoPatron = if (tipoMod == TipoModificacionHorario.NUEVO_PATRON_PERMANENTE) fechaSeleccionada.toString() else null,
                            parentId = modificacionBase?.id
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


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModificacionThreadCard(
    hilo: List<ModificacionHorario>,
    currentUserId: String,
    esParticipante: Boolean,
    onAceptar: (ModificacionHorario) -> Unit,
    onContraproponer: (ModificacionHorario) -> Unit,
    onCancelar: (ModificacionHorario) -> Unit,
    onCerrar: (ModificacionHorario) -> Unit
) {
    val ultima = hilo.last()
    val cerrado = ultima.cerradoPorUid != null
    val pendiente = ultima.estado == "PENDIENTE"
    val cancelado = ultima.estado == "RECHAZADO"
    val puedeResponder = esParticipante && pendiente && ultima.solicitadoPorUid != currentUserId
    val puedeCerrar = esParticipante && cancelado && !cerrado &&
        (ultima.respondidoPorUid ?: ultima.solicitadoPorUid) != currentUserId
    val colors = MaterialTheme.colorScheme
    val customColors = CuidaleThemeExtras.customColors
    val (estado, indicador, fondoEstado) = when {
        cerrado -> Triple("Hilo cerrado", colors.outline, colors.surfaceVariant)
        pendiente -> Triple("Pendiente", customColors.warning, customColors.warningContainer)
        cancelado -> Triple("Cancelada", colors.error, colors.errorContainer)
        ultima.estado == "ACEPTADO" -> Triple("Aceptada", customColors.success, CuidaleThemeExtras.successContainer)
        else -> Triple("Con contrapropuesta", colors.primary, colors.primaryContainer)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = androidx.compose.ui.graphics.lerp(colors.surface, fondoEstado, 0.3f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.5.dp, indicador.copy(alpha = 0.75f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = HorarioUtils.labelTipoModificacion(ultima.tipo),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                    modifier = Modifier.weight(1f, fill = true).widthIn(min = 112.dp).align(Alignment.CenterVertically)
                )
                CuidaleStatusBadge(text = estado, indicator = indicador, container = fondoEstado)
            }
            DetallePropuestaHorario(ultima, currentUserId)

            if (pendiente && !puedeResponder) {
                Text(
                    "Esperando respuesta de la otra parte.",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant
                )
            }
            if (puedeResponder) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(onClick = { onAceptar(ultima) }) { Text("Aceptar cambio") }
                    OutlinedButton(onClick = { onContraproponer(ultima) }) { Text("Contraproponer") }
                }
                TextButton(onClick = { onCancelar(ultima) }) { Text("Cancelar propuesta") }
            }
            if (esParticipante && cancelado && !cerrado) {
                OutlinedButton(onClick = { onContraproponer(ultima) }) {
                    Text("Retomar con otra propuesta")
                }
            }
            if (puedeCerrar) {
                TextButton(onClick = { onCerrar(ultima) }) {
                    Text("Cerrar hilo definitivamente", color = colors.error)
                }
            }

            if (hilo.size > 1) {
                HorizontalDivider(color = colors.outlineVariant)
                Text("Historial del hilo", style = MaterialTheme.typography.titleSmall)
                hilo.dropLast(1).forEach { propuesta ->
                    val estadoAnterior = when (propuesta.estado) {
                        "REEMPLAZADO" -> "Con contrapropuesta"
                        "RECHAZADO" -> "Cancelada"
                        "ACEPTADO" -> "Aceptada"
                        else -> "Pendiente"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "${HorarioUtils.labelTipoModificacion(propuesta.tipo)} · $estadoAnterior",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant
                        )
                        DetallePropuestaHorario(propuesta, currentUserId)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetallePropuestaHorario(propuesta: ModificacionHorario, currentUserId: String) {
    val colors = MaterialTheme.colorScheme
    val autor = when {
        propuesta.solicitadoPorUid == currentUserId -> "Tú"
        propuesta.solicitadoPorRol == "representante" -> "Representante"
        else -> "Cuidador"
    }
    val fecha = runCatching {
        LocalDate.parse(propuesta.fechaAfectada)
            .format(DateTimeFormatter.ofPattern("d 'de' MMMM yyyy", Locale.forLanguageTag("es-CL")))
    }.getOrDefault(propuesta.fechaAfectada)
    Text(
        "$autor · $fecha",
        style = MaterialTheme.typography.labelMedium,
        color = colors.onSurfaceVariant
    )

    val horario = listOfNotNull(propuesta.nuevoHorarioEntrada, propuesta.nuevoHorarioSalida).joinToString(" a ")
    val dias = propuesta.diasSemana.takeIf { it.isNotEmpty() }?.let(HorarioUtils::formatDiasSemana)
    val detalle = if (propuesta.cancelaTurno) "Suspender el turno" else listOfNotNull(
        dias,
        horario.takeIf { it.isNotBlank() }
    ).joinToString(" · ")
    if (detalle.isNotBlank()) {
        Text(detalle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }

    val motivos = listOfNotNull(
        propuesta.motivo.takeIf { it.isNotBlank() }?.let { "Motivo de la propuesta" to it },
        propuesta.motivoRespuesta?.takeIf { it.isNotBlank() }?.let { "Motivo de la respuesta" to it },
        propuesta.motivoCierre?.takeIf { it.isNotBlank() }?.let { "Motivo del cierre" to it }
    )
    if (motivos.isNotEmpty()) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = colors.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                motivos.forEach { (titulo, motivo) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(titulo, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        Text(motivo, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun MotivoCambioDialog(
    cerrar: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var motivo by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (cerrar) "Cerrar hilo definitivamente" else "Cancelar propuesta") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(if (cerrar) "El historial seguirá visible. El cierre es definitivo."
                    else "Ambas partes podrán retomar el hilo con una nueva propuesta.")
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { if (it.length <= 250) motivo = it },
                    label = { Text("Motivo") },
                    supportingText = { Text("Entre 5 y 250 caracteres") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(enabled = motivo.trim().length >= 5, onClick = { onConfirm(motivo.trim()) }) {
                Text(if (cerrar) "Cerrar hilo" else "Cancelar propuesta")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Volver") } }
    )
}
