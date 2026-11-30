package com.example.cuidaleapp.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cuidaleapp.ui.components.LocalMainTabHeader
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.Notification
import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.ui.components.GrupoNotificacion
import com.example.cuidaleapp.ui.components.estiloNotificacion
import com.example.cuidaleapp.ui.components.grupoNotificacion
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.NotificationTemplates
import com.example.cuidaleapp.viewmodel.NotificationsViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class FiltroBandeja(val titulo: String, val grupo: GrupoNotificacion? = null) {
    TODAS("Todas"), PAGOS("Pagos", GrupoNotificacion.PAGOS),
    TURNOS("Turnos y tareas", GrupoNotificacion.TURNOS),
    MENSAJES("Mensajes", GrupoNotificacion.MENSAJES), ACTIVIDAD("Actividad", GrupoNotificacion.ACTIVIDAD)
}

private data class FilaBandeja(val clave: String, val avisos: List<Notification>) {
    val ultimo get() = avisos.first()
    val sinLeer get() = avisos.count { !it.leida }
}

private val formatoDiaBandeja = DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es-CL"))
private val formatoHoraBandeja = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationsScreen(
    onNotificationClick: (Notification) -> Unit,
    menuButton: @Composable () -> Unit,
    notificationsViewModel: NotificationsViewModel = viewModel()
) {
    val avisos by notificationsViewModel.notifications.collectAsState()
    val usuarios by notificationsViewModel.users.collectAsState()
    val sinLeer by notificationsViewModel.unreadCount.collectAsState()
    val cargando by notificationsViewModel.loading.collectAsState()
    val errorCarga by notificationsViewModel.loadError.collectAsState()
    val errorAccion by notificationsViewModel.actionError.collectAsState()
    val snackbars = remember { SnackbarHostState() }
    var filtro by rememberSaveable { mutableStateOf(FiltroBandeja.TODAS) }
    var soloNoLeidas by rememberSaveable { mutableStateOf(false) }
    var borrar by remember { mutableStateOf<Notification?>(null) }
    var borrarTodas by remember { mutableStateOf<List<String>?>(null) }
    var salientes by remember { mutableStateOf(setOf<String>()) }
    val zona = ZoneId.systemDefault()
    val hoy = LocalDate.now(zona)
    LaunchedEffect(errorAccion) {
        errorAccion?.let {
            salientes = emptySet()
            snackbars.showSnackbar(it)
            notificationsViewModel.clearActionError()
        }
    }
    LaunchedEffect(avisos) {
        if (salientes.isNotEmpty()) salientes = salientes.intersect(avisos.map(Notification::id).toSet())
    }
    fun eliminarConTransicion(ids: List<String>) {
        salientes = salientes + ids
        notificationsViewModel.deleteNotifications(ids, delayMillis = 320)
    }
    val secciones = remember(avisos, filtro, soloNoLeidas, zona) {
        avisos.asSequence().filter {
            (!soloNoLeidas || !it.leida) &&
                (filtro.grupo == null || grupoNotificacion(it.tipo) == filtro.grupo)
        }.sortedByDescending { it.timestamp }.groupBy { aviso ->
            val chat = aviso.data["chatId"]
            if (aviso.tipo == "nuevo_mensaje" && !chat.isNullOrBlank()) "chat:$chat" else "aviso:${aviso.id}"
        }.map { (clave, grupo) -> FilaBandeja(clave, grupo) }
            .groupBy { Instant.ofEpochMilli(it.ultimo.timestamp).atZone(zona).toLocalDate() }
    }

    val colores = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxSize().background(CuidaleThemeExtras.screenBackground),
        color = Color.Transparent,
        contentColor = colores.onSurface
    ) {
        Column(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        ) {
            if (!LocalMainTabHeader.current || sinLeer > 0) Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    if (!LocalMainTabHeader.current) Text(
                        text = stringResource(R.string.notif_tray_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (sinLeer > 0) Text(
                        if (sinLeer == 1) "1 sin leer" else "$sinLeer sin leer",
                        color = CuidaleThemeExtras.notificationSecondaryText
                    )
                }
                menuButton()
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "filtro") {
                    SelectorBandeja(filtro, soloNoLeidas) { categoria, noLeidas ->
                        filtro = categoria
                        soloNoLeidas = noLeidas
                    }
                }
                if (avisos.isNotEmpty()) item(key = "acciones_bandeja") {
                    Row(
                        Modifier.fillMaxWidth().background(colores.surface, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (sinLeer > 0) {
                            TextButton(
                                onClick = notificationsViewModel::markAllAsRead,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp)
                            ) { Text("Marcar todas como leídas", modifier = Modifier.fillMaxWidth()) }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        TextButton(
                            onClick = { borrarTodas = avisos.map(Notification::id) },
                            colors = ButtonDefaults.textButtonColors(contentColor = CuidaleThemeExtras.notificationDestructiveText),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) { Text("Eliminar todas") }
                    }
                }

                when {
                    cargando && avisos.isEmpty() -> item(key = "cargando") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    errorCarga && avisos.isEmpty() -> item(key = "error") {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("No se pudieron cargar las notificaciones.")
                            TextButton(onClick = notificationsViewModel::retry) { Text("Reintentar") }
                        }
                    }
                    secciones.isEmpty() -> item(key = "vacia") {
                        com.example.cuidaleapp.ui.components.CuidalePlaceholder(
                            title = stringResource(R.string.notif_empty),
                            subtitle = if (filtro != FiltroBandeja.TODAS || soloNoLeidas) "No hay avisos en este filtro." else "Aquí verás todas tus notificaciones y avisos importantes de forma organizada.",
                            icon = Icons.Default.NotificationsNone,
                            iconColor = colores.primary,
                            actionText = if (filtro != FiltroBandeja.TODAS || soloNoLeidas) "Ver todas" else null,
                            onActionClick = if (filtro != FiltroBandeja.TODAS || soloNoLeidas) {
                                {
                                    filtro = FiltroBandeja.TODAS
                                    soloNoLeidas = false
                                }
                            } else null
                        )
                    }
                    else -> secciones.forEach { (dia, filas) ->
                        item(key = "fecha:$dia") {
                            Text(
                                when (dia) {
                                    hoy -> "Hoy"
                                    hoy.minusDays(1) -> "Ayer"
                                    else -> dia.format(formatoDiaBandeja) + if (dia.year != hoy.year) " ${dia.year}" else ""
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = CuidaleThemeExtras.notificationSecondaryText,
                                modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp)
                            )
                        }
                        items(filas, key = { it.clave }) { fila ->
                            val visible = fila.ultimo.id !in salientes
                            val visibilidad = remember { androidx.compose.animation.core.MutableTransitionState(visible) }
                            LaunchedEffect(visible) { visibilidad.targetState = visible }
                            AnimatedVisibility(
                                visibleState = visibilidad,
                                modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = tween(230)),
                                enter = EnterTransition.None,
                                exit = fadeOut(tween(260)) + slideOutHorizontally(tween(260)) { it / 3 } +
                                    shrinkVertically(tween(300))
                            ) {
                                TarjetaNotificacion(
                                    fila = fila,
                                    remitente = usuarios[fila.ultimo.emisor],
                                    hora = Instant.ofEpochMilli(fila.ultimo.timestamp).atZone(zona).format(formatoHoraBandeja),
                                    abrir = {
                                        notificationsViewModel.markNotificationsAsRead(fila.avisos)
                                        onNotificationClick(fila.ultimo)
                                    },
                                    marcar = { notificationsViewModel.markNotificationsAsRead(fila.avisos) },
                                    eliminar = { borrar = fila.ultimo }
                                )
                            }
                        }
                    }
                }
            }
            SnackbarHost(snackbars, Modifier.fillMaxWidth())
        }
    }
    borrar?.let { aviso ->
        AlertDialog(
            onDismissRequest = { borrar = null },
            title = { Text("Eliminar notificación") },
            text = { Text("Se quitará este aviso de la bandeja.") },
            confirmButton = { TextButton(onClick = {
                eliminarConTransicion(listOf(aviso.id))
                borrar = null
            }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { borrar = null }) { Text("Cancelar") } }
        )
    }
    borrarTodas?.let { ids ->
        AlertDialog(
            onDismissRequest = { borrarTodas = null },
            title = { Text("Eliminar todas las notificaciones") },
            text = { Text("Se eliminarán ${ids.size} avisos de la bandeja, incluidos los que estén fuera del filtro actual.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        eliminarConTransicion(ids)
                        borrarTodas = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = CuidaleThemeExtras.notificationDestructiveText)
                ) { Text("Eliminar todas") }
            },
            dismissButton = { TextButton(onClick = { borrarTodas = null }) { Text("Cancelar") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectorBandeja(
    filtro: FiltroBandeja,
    soloNoLeidas: Boolean,
    seleccionar: (FiltroBandeja, Boolean) -> Unit
) {
    var abierto by remember { mutableStateOf(false) }
    val colores = MaterialTheme.colorScheme
    Surface(
        onClick = { abierto = true },
        modifier = Modifier.fillMaxWidth(),
        color = CuidaleThemeExtras.notificationSurface,
        contentColor = colores.onSurface,
        border = BorderStroke(1.dp, colores.outlineVariant),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.FilterList, null, tint = colores.primary)
            Column(Modifier.weight(1f)) {
                Text("Filtrar notificaciones", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (soloNoLeidas) "${filtro.titulo} · No leídas" else filtro.titulo,
                    style = MaterialTheme.typography.bodySmall,
                    color = CuidaleThemeExtras.notificationSecondaryText
                )
            }
            Icon(Icons.Default.ExpandMore, null, tint = colores.onSurfaceVariant)
        }
    }
    if (abierto) {
        var categoria by remember { mutableStateOf(filtro) }
        var noLeidas by remember { mutableStateOf(soloNoLeidas) }
        ModalBottomSheet(
            onDismissRequest = { abierto = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = CuidaleThemeExtras.notificationSurface,
            contentColor = colores.onSurface
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text("Filtrar notificaciones", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                FiltroBandeja.entries.forEach { opcion ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(categoria == opcion, role = Role.RadioButton, onClick = { categoria = opcion }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = categoria == opcion, onClick = null)
                        Text(opcion.titulo)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Solo no leídas", Modifier.weight(1f))
                    Switch(checked = noLeidas, onCheckedChange = { noLeidas = it })
                }
                Button(
                    onClick = { seleccionar(categoria, noLeidas); abierto = false },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)
                ) { Text("Aplicar filtros") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TarjetaNotificacion(
    fila: FilaBandeja,
    remitente: UserData?,
    hora: String,
    abrir: () -> Unit,
    marcar: () -> Unit,
    eliminar: () -> Unit
) {
    val aviso = fila.ultimo
    val estilo = estiloNotificacion(aviso.tipo)
    val contexto = LocalContext.current
    val contenido = NotificationTemplates.resolve(contexto, aviso.tipo, aviso.data)
    val chat = aviso.tipo == "nuevo_mensaje"
    val nombre = aviso.data["emisorNombre"] ?: remitente?.nombre
    val titulo = if (chat && !nombre.isNullOrBlank()) nombre else contenido.title
    val noLeida = fila.sinLeer > 0
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (noLeida) "Sin leer" else "Leída" },
        shape = RoundedCornerShape(14.dp),
        color = CuidaleThemeExtras.notificationSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(42.dp).background(estilo.color.copy(alpha = .13f), CircleShape),
                    contentAlignment = Alignment.Center
                ) { Icon(estilo.icono, null, Modifier.size(23.dp), tint = estilo.color) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (noLeida) Box(Modifier.size(7.dp).background(estilo.color, CircleShape))
                        Text(titulo, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = if (noLeida) FontWeight.Bold else FontWeight.Medium)
                    }
                    Text(
                        contenido.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = CuidaleThemeExtras.notificationSecondaryText
                    )
                    Text(
                        if (chat && fila.avisos.size > 1) "$hora · ${fila.avisos.size} mensajes · ${fila.sinLeer} sin leer"
                        else "$hora · ${estilo.grupo.titulo}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CuidaleThemeExtras.notificationSecondaryText
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = abrir,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) { Text("Abrir") }
                Spacer(Modifier.weight(1f))
                if (noLeida) TextButton(
                    onClick = marcar,
                    modifier = Modifier.weight(4f, fill = false),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) { Text("Marcar como leída", textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                TextButton(
                    onClick = eliminar,
                    modifier = Modifier.weight(3f, fill = false),
                    colors = ButtonDefaults.textButtonColors(contentColor = CuidaleThemeExtras.notificationDestructiveText),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Text(
                        if (fila.avisos.size > 1) "Eliminar último aviso" else "Eliminar",
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}
