package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.example.cuidaleapp.utils.HorarioUtils
import com.example.cuidaleapp.utils.FirebaseFunctionsApi
import com.google.firebase.firestore.FirebaseFirestore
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
    onViewSolicitud: (String) -> Unit
) {
    val historial by viewModel.historial.collectAsState()
    
    var sortOrder by remember { mutableStateOf("fecha_desc") }
    var showSortMenu by remember { mutableStateOf(false) }

    var turnos by remember(userData.uid) { mutableStateOf<Map<String, List<TurnoHistorico>>?>(null) }
    var errorTurnos by remember { mutableStateOf(false) }
    var intento by remember { mutableIntStateOf(0) }
    DisposableEffect(userData.uid, userData.rol, intento) {
        val campo = if (userData.rol == "representante") "representanteUid" else "cuidadorUid"
        val registro = FirebaseFirestore.getInstance().collection("turnos").whereEqualTo(campo, userData.uid)
            .addSnapshotListener { snap, error ->
                errorTurnos = error != null
                if (snap != null) turnos = snap.documents.mapNotNull { doc ->
                    val id = doc.getString("solicitudId") ?: return@mapNotNull null
                    val horas = (doc.get("horasTrabajadas") as? Number ?: doc.get("horas") as? Number)
                        ?.toDouble() ?: return@mapNotNull null
                    id to TurnoHistorico(doc.get("fecha") as? String, kotlin.math.round(horas * 60).toInt())
                }.groupBy({ it.first }, { it.second })
            }
        onDispose { registro.remove() }
    }

    val sortedHistorial = remember(historial, sortOrder) {
        when (sortOrder) {
            "fecha_desc" -> historial.sortedByDescending { it.fechaTermino }
            "fecha_asc" -> historial.sortedBy { it.fechaTermino }
            else -> historial
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.historial_titulo), fontWeight = FontWeight.Bold)
                        Text(
                            "Historial de solicitudes completadas",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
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
                            onViewProfile = onViewProfile,
                            onViewSolicitud = { onViewSolicitud(item.solicitudId.ifBlank { item.id }) },
                            modifier = Modifier.animateItem(),
                            viewModel = viewModel,
                            turnos = turnos?.get(item.id) ?: if (turnos != null) emptyList() else null,
                            errorTurnos = errorTurnos,
                            reintentar = { errorTurnos = false; intento++ }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorialCard(
    item: HistorialServicio,
    role: String,
    onViewProfile: (String) -> Unit,
    onViewSolicitud: () -> Unit,
    viewModel: SolicitudViewModel,
    turnos: List<TurnoHistorico>?,
    errorTurnos: Boolean,
    reintentar: () -> Unit,
    modifier: Modifier = Modifier
) {
    var detalle by remember(item.id) { mutableStateOf(false) }
    val rep = role == "representante"
    val original = if (item.fechaInicio == null) {
        remember(item.id) { viewModel.observarSolicitud(item.id) }.collectAsState(initial = null).value
    } else null
    val inicio = HorarioUtils.timestampToLocalDate(item.fechaInicio ?: original?.fechaInicio)?.toString()
        ?: original?.diasPlanificados?.minOrNull()
    val primerTurno = turnos?.mapNotNull { it.fecha }?.minOrNull()
    val aceptacion = HorarioUtils.timestampToLocalDate(item.aceptadoAt ?: original?.aceptadoAt)?.toString()
    val inicioVisible = inicio ?: primerTurno ?: aceptacion
    val etiqueta = when {
        inicio != null -> "Inicio"
        primerTurno != null -> "Primer turno"
        aceptacion != null -> "Aceptación"
        else -> "Inicio"
    }
    val fin = item.fechaEfectivaTermino ?: HorarioUtils.timestampToLocalDate(item.fechaTermino)?.toString()
    val causa = when (item.causalTermino) {
        "mutuo_acuerdo" -> "Mutuo acuerdo"
        "unilateral" -> "Término anticipado"
        "vencimiento" -> "Fin del período"
        "bloqueo" -> "Bloqueo"
        else -> "Cierre registrado"
    }
    Box(modifier.fillMaxWidth()) {
        BaseSolicitudCard(
            title = item.pacienteNombre.ifBlank { "Servicio de cuidado" },
            subtitle = causa,
            imageUrl = "",
            status = "Finalizado",
            statusColor = CuidaleThemeExtras.customColors.success
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(etiqueta to inicioVisible, "Término" to fin).forEach { (nombre, valor) ->
                    Column(Modifier.weight(1f)) {
                        Text(nombre, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(fechaLocal(valor), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            HorizontalDivider(color = CuidaleThemeExtras.requestBorder)
            Text("Representante · ${item.representanteNombre.ifBlank { "Sin nombre" }}")
            Text("Cuidador · ${item.cuidadorNombre.ifBlank { "Sin nombre" }}")
            if (errorTurnos) TextButton(onClick = reintentar) { Text("No se pudieron cargar las horas. Reintentar") }
            else Text(when {
                turnos == null -> "Consultando horas…"
                turnos.isEmpty() -> "Sin horas registradas"
                else -> "${duracion(turnos.sumOf { it.minutos })} trabajadas · ${turnos.size} turnos"
            }, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { detalle = !detalle }) { Text(if (detalle) "Ocultar detalle" else "Ver más detalles") }
            if (detalle) {
                HorizontalDivider()
                if (item.horarioStr.isNotBlank()) Text("Horario · ${item.horarioStr}")
                if (item.tarifaHora > 0) Text("Tarifa por hora · ${pesos(item.tarifaHora)}")
                if (item.frecuenciaPago.isNotBlank()) Text("Frecuencia · " + item.frecuenciaPago.replace('_', ' ').lowercase())
                turnos.orEmpty().sortedBy { it.fecha }.forEach { turno ->
                    Text("${fechaLocal(turno.fecha)}  ·  ${duracion(turno.minutos)}", style = MaterialTheme.typography.bodySmall)
                }
                PagosContrato(item)
                TextButton(onClick = onViewSolicitud) { Text("Ver solicitud") }
                TextButton(onClick = { onViewProfile(if (rep) item.cuidadorUid else item.representanteUid) }) {
                    Text(if (rep) "Ver perfil del cuidador" else "Ver perfil del representante")
                }
            }
            HorizontalDivider()
            ResenaContrato(item.id, item.cuidadorUid, item.representanteUid, rep, viewModel)
        }
    }
}

private data class TurnoHistorico(val fecha: String?, val minutos: Int)
private fun duracion(min: Int) = "${min / 60} h ${min % 60} min"
private fun pesos(valor: Long) = java.text.NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-CL")).format(valor)
private fun fechaLocal(valor: String?) = runCatching {
    java.time.LocalDate.parse(valor).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))
}.getOrDefault("Sin fecha")

@Composable
private fun PagosContrato(item: HistorialServicio) {
    val id = item.id
    var pagos by remember(id) { mutableStateOf<FirebaseFunctionsApi.ResumenTermino?>(null) }
    var error by remember(id) { mutableStateOf(false) }
    var intento by remember(id) { mutableIntStateOf(0) }
    LaunchedEffect(id, intento) {
        error = false
        try {
            pagos = FirebaseFunctionsApi.gestionarTermino(id)
            error = pagos == null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = true
        }
    }
    if (item.motivoTermino.isNotBlank()) Text("Motivo del cierre · ${item.motivoTermino}")
    Text("Detalle de pagos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    if (error) {
        TextButton(onClick = { intento++ }) { Text("No se pudieron cargar los pagos. Reintentar") }
        return
    }
    val p = pagos
    if (p == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    if (item.motivoTermino.isBlank() && p.motivo.isNotBlank()) Text("Motivo del cierre · ${p.motivo}")

    val totalDeuda = p.pendiente + p.vencido

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Resumen general de pagos", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text("Pagado · ${pesos(p.pagado)}", style = MaterialTheme.typography.bodyMedium)
            if (p.enRevision > 0L) {
                Text("En revisión · ${pesos(p.enRevision)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (totalDeuda > 0L) {
                Surface(
                    color = Color(0xFFFFF3E0),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                ) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, tint = Color(0xFFE65100), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Deuda pendiente total: ${pesos(totalDeuda)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE65100),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Text("Deuda pendiente · Sin deuda", style = MaterialTheme.typography.bodyMedium, color = Color(0xFF4CAF50))
            }
        }
    }

    Spacer(Modifier.height(8.dp))

    val cobrosPorMes = p.cobros.groupBy { c ->
        if (c.vencimiento.isBlank()) "Sin fecha"
        else runCatching {
            val d = java.time.LocalDate.parse(c.vencimiento)
            val m = d.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.forLanguageTag("es-CL")).replaceFirstChar { it.uppercase() }
            "$m ${d.year}"
        }.getOrDefault("Sin fecha")
    }

    if (cobrosPorMes.isNotEmpty()) {
        Text("Desglose mensual de pagos", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        cobrosPorMes.forEach { (mesAnno, listaCobros) ->
            val deudaMes = listaCobros.filter { it.estado == "pendiente" || it.estado == "vencido" }.sumOf { it.monto }
            val pagadoMes = listaCobros.filter { it.estado == "pagado" }.sumOf { it.monto }
            Surface(
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(mesAnno, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Pagado: ${pesos(pagadoMes)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF4CAF50))
                        if (deudaMes > 0L) {
                            Text("Deuda: ${pesos(deudaMes)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFE65100), fontWeight = FontWeight.Bold)
                        } else {
                            Text("Al día", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                        }
                    }
                    listaCobros.sortedBy { it.vencimiento }.forEach { c ->
                        val estadoText = when (c.estado) {
                            "enRevision" -> "En revisión"
                            "pagado" -> "Pagado"
                            "pendiente" -> "Pendiente"
                            "vencido" -> "Vencido"
                            else -> c.estado
                        }
                        val vencText = if (c.vencimiento.isBlank()) "" else " · Vence ${fechaLocal(c.vencimiento)}"
                        Text(
                            "• ${pesos(c.monto)} — $estadoText$vencText",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (c.estado == "pendiente" || c.estado == "vencido") Color(0xFFE65100) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ResenaContrato(
    contratoId: String, cuidadorUid: String, representanteUid: String,
    puedeEditar: Boolean, viewModel: SolicitudViewModel
) {
    if (cuidadorUid.isBlank() || representanteUid.isBlank()) return
    var actual by remember(cuidadorUid, representanteUid) { mutableStateOf<com.example.cuidaleapp.models.CalificacionPublica?>(null) }
    var lista by remember(cuidadorUid, representanteUid) { mutableStateOf(false) }
    var fallo by remember { mutableStateOf(false) }
    var intento by remember { mutableIntStateOf(0) }
    var editar by remember(contratoId) { mutableStateOf(false) }
    val historial by viewModel.historial.collectAsState()
    val anteriores = remember(historial, cuidadorUid, representanteUid) {
        historial.filter { it.cuidadorUid == cuidadorUid && it.representanteUid == representanteUid }
    }
    DisposableEffect(cuidadorUid, representanteUid, intento, anteriores) {
        val registro = FirebaseFirestore.getInstance().collection("fichas").document(cuidadorUid)
            .collection("resenas")
            .addSnapshotListener { snap, error ->
                fallo = error != null
                if (snap != null) {
                    val ids = anteriores.map { it.id }.toSet() + contratoId
                    actual = snap.documents.mapNotNull { doc ->
                        val resena = leerResena(doc) ?: return@mapNotNull null
                        when {
                            resena.autorUid.isNotBlank() -> resena.takeIf { it.autorUid == representanteUid }
                            doc.getString("historialId") in ids -> resena
                            else -> null
                        }
                    }.maxByOrNull { it.fecha?.seconds ?: 0L }
                        ?: anteriores.firstOrNull { it.calificacion != null }?.let {
                            com.example.cuidaleapp.models.CalificacionPublica(
                                calificacion = it.calificacion ?: 0.0,
                                observacion = it.observacionCalificacion,
                                autorUid = representanteUid
                            )
                        }
                    lista = true
                }
            }
        onDispose { registro.remove() }
    }
    if (fallo) {
        TextButton(onClick = { fallo = false; intento++ }) { Text("No se pudo leer la reseña. Reintentar") }
        return
    }
    if (!lista) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }

    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        actual?.let { r ->
            Surface(
                color = Color(0xFFFFF8E1),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (puedeEditar) "Tu reseña" else "Reseña recibida",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFB47800)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RatingStars(rating = r.calificacion, starSize = 14.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                String.format("%.1f", r.calificacion),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFB47800)
                            )
                        }
                    }
                    DesgloseResena(r)
                    if (r.observacion.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(r.observacion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (!puedeEditar) {
            if (actual == null) Text("Sin reseña recibida", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Button(
                onClick = { editar = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (actual == null) Color(0xFFFFB300) else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (actual == null) Color.Black else MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Icon(
                    imageVector = if (actual == null) Icons.Default.Star else Icons.Default.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(if (actual == null) "Calificar al servicio" else "Editar mi reseña", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (!editar) return
    var notas by remember { mutableStateOf(actual?.notas.orEmpty()) }
    var texto by remember { mutableStateOf(actual?.observacion.orEmpty()) }
    var guardando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val completa = criteriosResena.keys.all { notas[it] in 1..5 }
    val promedioCalculado = if (completa) notas.values.average() else 0.0

    AlertDialog(
        onDismissRequest = { if (!guardando) editar = false },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Star, null, tint = Color(0xFFFFB300), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (actual == null) "Calificar servicio" else "Editar reseña",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Tu reseña es pública y ayuda a otros usuarios en la comunidad. Omite datos privados.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (actual != null && actual?.notas.isNullOrEmpty()) {
                    Text(
                        "Calificación anterior: ${actual?.calificacion} / 5. Completa las 4 notas para actualizar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        criteriosResena.forEach { (clave, nombre) ->
                            Column {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(nombre, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    notas[clave]?.let { nota ->
                                        Text("$nota/5", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = Color(0xFFB47800))
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    for (n in 1..5) {
                                        val activa = n <= (notas[clave] ?: 0)
                                        IconButton(
                                            onClick = { notas = notas + (clave to n) },
                                            enabled = !guardando,
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (activa) Icons.Default.Star else Icons.Default.StarBorder,
                                                contentDescription = "$nombre $n de 5",
                                                tint = if (activa) Color(0xFFFFB300) else MaterialTheme.colorScheme.outline
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (completa) {
                    Surface(
                        color = Color(0xFFFFF8E1),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text("Promedio: ", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(String.format("%.2f", promedioCalculado), fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium, color = Color(0xFFB47800))
                            Spacer(Modifier.width(8.dp))
                            RatingStars(rating = promedioCalculado, starSize = 18.dp)
                        }
                    }
                } else {
                    Text(
                        "Selecciona una calificación de 1 a 5 para las cuatro categorías",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it.take(500) },
                    enabled = !guardando,
                    label = { Text("Comentario u observación (opcional)") },
                    minLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("${texto.length}/500") }
                )

                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = completa && !guardando,
                onClick = {
                    guardando = true
                    viewModel.calificarServicio(contratoId, notas, texto) { resultado ->
                        guardando = false
                        error = resultado
                        if (resultado == null) editar = false
                    }
                },
                shape = RoundedCornerShape(8.dp)
            ) {
                if (guardando) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (guardando) "Guardando…" else if (actual == null) "Publicar reseña" else "Guardar cambios")
            }
        },
        dismissButton = {
            TextButton(enabled = !guardando, onClick = { editar = false }) {
                Text("Cancelar")
            }
        }
    )
}
