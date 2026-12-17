package com.example.cuidaleapp.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import com.example.cuidaleapp.R
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.ui.screens.*
import com.example.cuidaleapp.ui.theme.CuidaleAppTheme
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.viewmodel.*
import com.example.cuidaleapp.activities.MenuNavigation.*
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.utils.AppNavigationState
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

sealed class MenuNavigation {
    object Main : MenuNavigation()
    object Profile : MenuNavigation()
    object EditProfile : MenuNavigation()
    data class Ficha(val startInEditMode: Boolean = false, val returnTo: MenuNavigation = Profile) : MenuNavigation()
    object Search : MenuNavigation()
    data class Settings(val returnTo: MenuNavigation = Profile) : MenuNavigation()
    object Chats : MenuNavigation()
    object Notifications : MenuNavigation()
    object Requests : MenuNavigation()
    data class CreateRequest(
        val requestId: String? = null,
        val cuidadorUid: String? = null,
        val cuidadorNombre: String = "",
        val cuidadorFoto: String = "",
        val valorReferencial: Long = 0L,
        val returnTo: MenuNavigation = Requests
    ) : MenuNavigation()
    data class Cuentas(val returnTo: MenuNavigation = Main) : MenuNavigation()
    data class ManageApplications(val solicitudId: String) : MenuNavigation()
    data class ReviewRequest(val solicitud: SolicitudCuidado, val returnTo: MenuNavigation = Requests) : MenuNavigation()
    data class ActiveTasks(val solicitud: SolicitudCuidado) : MenuNavigation()
    data class ServiceReport(val informe: com.example.cuidaleapp.models.InformeTurno) : MenuNavigation()
    data class History(val returnTo: MenuNavigation = Requests) : MenuNavigation()
    object Billetera : MenuNavigation()
    object Transferencias : MenuNavigation()
    data class CobroDetalle(val cobroId: String, val returnTo: MenuNavigation = Main) : MenuNavigation()
    data class SocialManagement(val returnTo: MenuNavigation) : MenuNavigation()
    object MapaCuidadores : MenuNavigation()
    data class OtherFicha(val uid: String, val returnTo: MenuNavigation = Main) : MenuNavigation()
    data class Chat(val chatId: String, val otherUid: String, val otherUser: UserData? = null, val returnTo: MenuNavigation = Chats, val initialMessage: String? = null) : MenuNavigation()
    data class Horarios(
        val solicitud: SolicitudCuidado,
        val returnTo: MenuNavigation,
        val fechaInicial: java.time.LocalDate? = null,
        val initialTab: Int = 0,
        val modificacionId: String? = null,
        val abrirTermino: Boolean = false,
        val abrirPropuesta: Boolean = false
    ) : MenuNavigation()
    data class CancelarContrato(
        val solicitud: SolicitudCuidado,
        val returnTo: MenuNavigation = Requests
    ) : MenuNavigation()
}

class MenuActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        val chatViewModel = androidx.lifecycle.ViewModelProvider(this)[ChatViewModel::class.java]
        chatViewModel.setUserStatus(true)
        chatViewModel.reportActivity()
        android.util.Log.d("MenuActivity", "presence: online on resume")
    }

    override fun onPause() {
        super.onPause()
        val chatViewModel = androidx.lifecycle.ViewModelProvider(this)[ChatViewModel::class.java]
        chatViewModel.setUserStatus(false)
    }

    private var intentTrigger by mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentTrigger++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        enableEdgeToEdge()

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                androidx.core.app.ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        com.google.firebase.messaging.FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: return@addOnSuccessListener
            com.google.firebase.firestore.FirebaseFirestore.getInstance()
                .collection("usuarios").document(uid).update("fcmToken", token)
        }

        setContent {
            val menuViewModel: MenuViewModel = viewModel()
            val profileViewModel: ProfileViewModel = viewModel()
            val fichaViewModel: FichaViewModel = viewModel()
            val searchViewModel: SearchViewModel = viewModel()
            val vinculosViewModel: VinculosViewModel = viewModel()
            val favoritosViewModel: FavoritosViewModel = viewModel()
            val solicitudViewModel: SolicitudViewModel = viewModel()
            val chatViewModel: ChatViewModel = viewModel()
            val notificationsViewModel: NotificationsViewModel = viewModel()
            val billeteraViewModel: BilleteraViewModel = viewModel()

            // Presence: reflect app-wide visibility and detect inactivity.
            LaunchedEffect(Unit) {
                AppNavigationState.isAppVisible.collect { visible ->
                    chatViewModel.setUserStatus(visible)
                    if (visible) {
                        chatViewModel.reportActivity()
                    }
                }
            }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(60_000)
                    val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: continue
                    val manualStatus = chatViewModel.myManualStatus.value
                    if (manualStatus == "no_molestar" || manualStatus == "desconectado") continue
                    val lastActivity = chatViewModel.lastActivityTimestamp.value
                    val fiveMinutesAgo = System.currentTimeMillis() - 5 * 60 * 1000
                    if (lastActivity < fiveMinutesAgo) {
                        com.google.firebase.database.FirebaseDatabase.getInstance().reference
                            .child("status").child(uid).child("estado").setValue("inactivo")
                    }
                }
            }

            val isDark by menuViewModel.isDarkMode.collectAsState()
            val userData by menuViewModel.userData.collectAsState()
            val isLoggedOut by menuViewModel.isLoggedOut.collectAsState()

            LaunchedEffect(userData, isLoggedOut) {
                val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                if (isLoggedOut || currentUser == null || (userData.uid.isNotBlank() && currentUser.uid != userData.uid)) {
                    val loggedUid = currentUser?.uid ?: userData.uid
                    com.google.firebase.auth.FirebaseAuth.getInstance().signOut()
                    com.example.cuidaleapp.utils.AppCacheManager.clearAllExceptTheme(applicationContext)
                    if (loggedUid.isNotBlank()) com.example.cuidaleapp.utils.ChatCacheStore.clearForUser(loggedUid)
                    else com.example.cuidaleapp.utils.ChatCacheStore.clearAll()
                    val intent = Intent(this@MenuActivity, LoginActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
            }

            val fichaState by fichaViewModel.state.collectAsState()
            val searchState by searchViewModel.state.collectAsState()
            val isSearchRefreshing by searchViewModel.isRefreshing.collectAsState()

            val scope = rememberCoroutineScope()
            
            val unreadCount by chatViewModel.totalUnreadCount.collectAsState()
            val pendingNotifs by notificationsViewModel.unreadCount.collectAsState()
            val solicitudesAceptadas by solicitudViewModel.solicitudesAceptadas.collectAsState()

            val misPostulaciones by solicitudViewModel.misPostulaciones.collectAsState()
            val postulacionesRecibidas by solicitudViewModel.postulacionesRecibidas.collectAsState()
            val pendingRequests = if (userData.rol == "cuidador") misPostulaciones.size 
                                  else postulacionesRecibidas.values.flatten().count { it.estado == "pendiente" }

            var currentScreen by remember { mutableStateOf<MenuNavigation>(Main) }
            var cameFromMenu by remember { mutableStateOf(false) }
            fun abrirTurnoDesdeAviso(
                solicitudId: String?,
                initialTab: Int = 0,
                modificacionId: String? = null,
                volverA: MenuNavigation = Requests,
                abrirTermino: Boolean = false,
                abrirPrueba: Boolean = false
            ) {
                if (volverA == Requests) currentScreen = Requests
                if (solicitudId.isNullOrBlank() || '/' in solicitudId) return
                scope.launch {
                    val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: return@launch
                    try {
                        val solicitud = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                            .collection("solicitudes").document(solicitudId).get().await()
                            .toObject(SolicitudCuidado::class.java)
                        if (currentScreen != volverA) return@launch
                        if (solicitud != null && (solicitud.representanteUid == uid || solicitud.cuidadorUid == uid)) {
                            if (abrirPrueba) {
                                currentScreen = ReviewRequest(solicitud, returnTo = volverA)
                            } else if (abrirTermino) {
                                currentScreen = Horarios(solicitud, returnTo = volverA, abrirTermino = true)
                            } else if (initialTab == 1) {
                                currentScreen = Horarios(solicitud, returnTo = volverA, initialTab = 1, modificacionId = modificacionId)
                            } else if (solicitud.estado == "cerrada") {
                                currentScreen = ActiveTasks(solicitud)
                            } else {
                                currentScreen = Horarios(solicitud, returnTo = Requests)
                            }
                        } else if (volverA is Chat) {
                            android.widget.Toast.makeText(this@MenuActivity, R.string.chat_schedule_change_unavailable, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    } catch (_: com.google.firebase.firestore.FirebaseFirestoreException) {
                        if (volverA is Chat && currentScreen == volverA) {
                            android.widget.Toast.makeText(this@MenuActivity, R.string.chat_schedule_change_unavailable, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            var resaltarCalificaciones by remember { mutableStateOf(false) }
            val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

            LaunchedEffect(userData.rol, userData.region) {
                if (userData.rol.isNotEmpty()) {
                    searchViewModel.initSearch(userData.rol, userData.region)
                    chatViewModel.listenChats()
                }
            }

            LaunchedEffect(currentScreen) {
                val screenName = when(currentScreen) {
                    Main -> "MAIN"
                    Profile -> "PROFILE"
                    EditProfile -> "EDIT_PROFILE"
                    is Ficha -> "FICHA"
                    Search -> "SEARCH"
                    is Settings -> "SETTINGS"
                    Chats -> "CHATS"
                    Notifications -> "NOTIFICATIONS"
                    is SocialManagement -> "SOCIAL"
                    is History -> "HISTORY"
                    MapaCuidadores -> "MAPA_CUIDADORES"
                    is OtherFicha -> "OTHER_FICHA"
                    is Chat -> "CHAT"
                    Requests -> "REQUESTS"
                    is CreateRequest -> "CREATE_REQUEST"
                    is Cuentas -> "CUENTAS"
                    Billetera -> "BILLETERA"
                    Transferencias -> "TRANSFERENCIAS"
                    is CobroDetalle -> "COBRO_DETALLE"
                    is ManageApplications -> "MANAGE_APPLICATIONS"
                    is ReviewRequest -> "REVIEW_REQUEST"
                    is ActiveTasks -> "ACTIVE_TASKS"
                    is ServiceReport -> "SERVICE_REPORT"
                    is Horarios -> "HORARIOS"
                    is CancelarContrato -> "CANCELAR_CONTRATO"
                }
                AppNavigationState.setScreen(screenName)
            }

            LaunchedEffect(intentTrigger) {
                val target = intent.getStringExtra("TARGET_SCREEN")
                intent.getStringExtra("notifId")?.takeIf(String::isNotBlank)?.let(notificationsViewModel::markAsRead)
                val uid = intent.getStringExtra("USER_UID") ?: intent.getStringExtra("emisor") ?: ""
                val chatId = intent.getStringExtra("chatId") ?: ""

                when (target) {
                    "OTHER_FICHA" -> if (uid.isNotBlank() && target != null) currentScreen = OtherFicha(uid, returnTo = SocialManagement(currentScreen))
                    "CHATS" -> currentScreen = Chats
                    "NOTIFICATIONS" -> currentScreen = Notifications
                    "SOLICITUDES" -> currentScreen = Requests
                    "TURNO_CONTRATO" -> abrirTurnoDesdeAviso(
                        intent.getStringExtra("solicitudId"),
                        abrirTermino = intent.getStringExtra("abrirTermino") == "true",
                        abrirPrueba = intent.getStringExtra("abrirPrueba") == "true"
                    )
                    "CAMBIOS_HORARIO" -> abrirTurnoDesdeAviso(intent.getStringExtra("solicitudId"), 1, intent.getStringExtra("modificacionId"))
                    "BILLETERA" -> {
                        val pagoEstado = intent.getStringExtra("PAGO_ESTADO")
                        if (!pagoEstado.isNullOrBlank()) AppNavigationState.setPagoEstado(pagoEstado)
                        val cobroId = intent.getStringExtra("cobroId") ?: intent.getStringExtra("COBRO_ID")
                        if (!cobroId.isNullOrBlank()) currentScreen = CobroDetalle(cobroId, returnTo = Billetera)
                        else currentScreen = Billetera
                    }
                    "COBRO_DETALLE" -> {
                        val cobroId = intent.getStringExtra("cobroId") ?: intent.getStringExtra("COBRO_ID")
                        if (!cobroId.isNullOrBlank()) currentScreen = CobroDetalle(cobroId)
                        else currentScreen = Billetera
                    }
                    "PROFILE_CALIFICACIONES" -> {
                        resaltarCalificaciones = true
                        currentScreen = Profile
                    }
                    "CHAT_DETAIL" -> {
                        var targetUid = uid
                        if (targetUid.isBlank() && chatId.isNotBlank()) {
                            val myUid = userData.uid
                            if (myUid.isNotBlank()) {
                                targetUid = chatId.split("_").firstOrNull { it.isNotBlank() && it != myUid } ?: ""
                            }
                        }
                        if (!chatId.isNullOrBlank() && !targetUid.isNullOrBlank()) {
                            currentScreen = Chat(chatId, targetUid, returnTo = Chats)
                        } else {
                            currentScreen = Chats
                        }
                    }
                }
            }

            // Procesa el retorno del OAuth de Mercado Pago UNA sola vez (fuera
            // de la composición) y evita reprocesar al rotar/recomponer.
            val oauthEstado = intent.getStringExtra("OAUTH_MP_ESTADO")
            var oauthResultadoConsumido by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(oauthEstado, oauthResultadoConsumido) {
                if (!oauthEstado.isNullOrBlank() && !oauthResultadoConsumido) {
                    oauthResultadoConsumido = true
                    billeteraViewModel.mostrarResultadoOauthMp(oauthEstado)
                    currentScreen = Cuentas(returnTo = Billetera)
                }
            }

            BackHandler(enabled = drawerState.isOpen || currentScreen != Main) {
                if (drawerState.isOpen) {
                    scope.launch { drawerState.close() }
                    return@BackHandler
                }
                currentScreen = when (val cs = currentScreen) {
                    Profile -> Main
                    EditProfile -> Profile
                    is Ficha -> cs.returnTo
                    Search -> Main
                    is Settings -> cs.returnTo
                    Chats -> Main
                    Notifications -> Main
                    Requests -> Main
                    is History -> cs.returnTo
                    is CreateRequest -> cs.returnTo
                    is Cuentas -> cs.returnTo
                    is ManageApplications -> Requests
                    is ReviewRequest -> cs.returnTo
                    is ActiveTasks -> Requests
                    is Horarios -> cs.returnTo
                    is CancelarContrato -> cs.returnTo
                    is ServiceReport -> Requests
                    Billetera -> Main
                    Transferencias -> Billetera
                    is CobroDetalle -> cs.returnTo
                    is Chat -> cs.returnTo
                    is OtherFicha -> cs.returnTo
                    is SocialManagement -> cs.returnTo
                    MapaCuidadores -> Main
                    Main -> Main
                }
            }

            if (isLoggedOut) {
                LaunchedEffect(Unit) {
                    val intent = Intent(this@MenuActivity, LoginActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
            }

            CuidaleAppTheme(darkTheme = isDark) {
                val mainTabs = remember { listOf(Notifications, Requests, Main, Chats, Profile) }
                val tabIndex = mainTabs.indexOf(currentScreen)
                fun getScreenWeight(nav: MenuNavigation): Int {
                    val index = mainTabs.indexOf(nav)
                    if (index >= 0) return index
                    return when (nav) {
                        Billetera -> 5
                        is Settings -> 6
                        Transferencias -> 7
                        else -> 10
                    }
                }

                // Dirección del deslizamiento entre pantallas: true = se vuelve (la nueva entra desde la izquierda).
                // La usan el contenido y el título/subtítulo, para que se muevan juntos y hacia el mismo lado:
                // hacia una pestaña de la derecha (o deslizando el dedo a la izquierda) todo entra desde la derecha.
                fun esRegreso(initialS: MenuNavigation, targetS: MenuNavigation): Boolean {
                    val initialWeight = getScreenWeight(initialS)
                    val targetWeight = getScreenWeight(targetS)
                    return when {
                        initialS is SocialManagement && targetS == initialS.returnTo -> true
                        targetS is SocialManagement && initialS == targetS.returnTo -> false
                        initialS is Chat && targetS == Chats -> true
                        initialS is ReviewRequest && targetS == Requests -> true
                        initialS is OtherFicha && targetS == initialS.returnTo -> true
                        initialS == EditProfile && targetS == Profile -> true
                        initialS is Ficha && targetS == Profile -> true
                        initialS is Settings && targetS == Profile -> true
                        initialWeight != 10 && targetWeight != 10 -> targetWeight < initialWeight
                        initialWeight == 10 && targetWeight != 10 -> true
                        else -> false
                    }
                }
                // El título se desplaza la misma distancia que el contenido (ancho de pantalla) para ir sincronizado.
                val anchoPantallaPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                    androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.roundToPx()
                }

                val isAppReady = userData.uid.isNotEmpty() && userData.rol.isNotEmpty() && (searchState !is SearchState.Loading || isSearchRefreshing)
                val skipSplash = remember { intent.getBooleanExtra("SKIP_SPLASH", false) }
                var showSplash by remember { mutableStateOf(!skipSplash) }

                LaunchedEffect(isAppReady) {
                    if (isAppReady) {
                        if (!skipSplash) {
                            delay(1200)
                        } else {
                            delay(100)
                        }
                        showSplash = false
                    }
                }

                // Red de seguridad: si por cualquier motivo los datos no cargan,
                // el splash nunca debe dejar la app congelada.
                LaunchedEffect(Unit) {
                    if (showSplash) {
                        kotlinx.coroutines.delay(6000)
                        showSplash = false
                    }
                }

                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(CuidaleThemeExtras.gradient.top, CuidaleThemeExtras.gradient.bottom)))
                ) {
                    if (!showSplash) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                            ModalNavigationDrawer(
                                drawerState = drawerState,
                                drawerContent = {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        ModalDrawerSheet(
                                            modifier = Modifier.fillMaxHeight().width(320.dp),
                                            drawerShape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                                            drawerContainerColor = CuidaleThemeExtras.customColors.panelBackground,
                                            drawerTonalElevation = 0.dp
                                        ) {
                                            CuidaleDrawerContent(
                                                nombre = userData.nombre,
                                                apellido = userData.apellido_pa,
                                                fotoUrl = userData.fotoUrl,
                                                rol = userData.rol,
                                                isDark = isDark,
                                                onToggleTheme = { menuViewModel.toggleTheme() },
                                                onProfileClick = {
                                                    scope.launch { drawerState.close() }
                                                    cameFromMenu = true
                                                    currentScreen = Profile
                                                },
                                                onFichaClick = {
                                                    scope.launch { drawerState.close() }
                                                    currentScreen = Ficha(startInEditMode = false, returnTo = currentScreen)
                                                },
                                                onBilleteraClick = {
                                                    scope.launch { drawerState.close() }
                                                    currentScreen = Billetera
                                                },
                                                onSocialClick = {
                                                    scope.launch { drawerState.close() }
                                                    currentScreen = SocialManagement(currentScreen)
                                                },
                                                onMapClick = {
                                                    scope.launch { drawerState.close() }
                                                    currentScreen = MapaCuidadores
                                                },
                                                onSettingsClick = {
                                                    scope.launch { drawerState.close() }
                                                    currentScreen = Settings(returnTo = currentScreen)
                                                },
                                                onLogoutClick = {
                                                    scope.launch { drawerState.close() }
                                                    menuViewModel.logout()
                                                },
                                                onCloseClick = {
                                                    scope.launch { drawerState.close() }
                                                }
                                            )
                                        }
                                    }
                                },
                                gesturesEnabled = false
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Scaffold(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .pointerInput(Unit) {
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        awaitPointerEvent()
                                                        // Cualquier interacción cuenta como actividad para la presencia.
                                                        chatViewModel.reportActivity()
                                                    }
                                                }
                                            },
                                        topBar = {
                                            val title = when (currentScreen) {
                                                Main -> if (userData.rol == "cuidador") R.string.menu_title_patients else R.string.menu_title_caregivers
                                                Notifications -> R.string.notif_tray_title
                                                Requests -> R.string.solicitudes_titulo
                                                Chats -> R.string.chats_title
                                                Profile -> R.string.profile_my_profile_upper
                                                is SocialManagement -> R.string.nav_social
                                                else -> null
                                            }
                                            if (title != null) {
                                                Surface(color = MaterialTheme.colorScheme.surface) {
                                                    Row(
                                                        Modifier.fillMaxWidth()
                                                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                                            .heightIn(min = 72.dp)
                                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        val backTo = when (val screen = currentScreen) {
                                                            Profile -> if (cameFromMenu) Main else null
                                                            is SocialManagement -> screen.returnTo
                                                            else -> null
                                                        }
                                                        if (backTo != null) {
                                                            IconButton(onClick = { currentScreen = backTo }) {
                                                                Icon(Icons.Default.ArrowBack, stringResource(R.string.cd_back))
                                                            }
                                                        }
                                                        AnimatedContent(
                                                            targetState = currentScreen,
                                                            transitionSpec = {
                                                                // Mismo movimiento que el contenido de la pantalla (ver MenuNavigationAnimation).
                                                                val regreso = esRegreso(initialState, targetState)
                                                                slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) {
                                                                    if (regreso) -anchoPantallaPx else anchoPantallaPx
                                                                } togetherWith slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) {
                                                                    if (regreso) anchoPantallaPx else -anchoPantallaPx
                                                                }
                                                            },
                                                            label = "titleTransition",
                                                            modifier = Modifier.weight(1f).clipToBounds()
                                                        ) { screen ->
                                                            val tId = when (screen) {
                                                                Main -> if (userData.rol == "cuidador") R.string.menu_title_patients else R.string.menu_title_caregivers
                                                                Notifications -> R.string.notif_tray_title
                                                                Requests -> R.string.solicitudes_titulo
                                                                Chats -> R.string.chats_title
                                                                Profile -> R.string.profile_my_profile_upper
                                                                is SocialManagement -> R.string.nav_social
                                                                else -> R.string.menu_title_patients
                                                            }
                                                            Column(verticalArrangement = Arrangement.Center) {
                                                                Text(
                                                                    stringResource(tId),
                                                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                                                                )
                                                                val subtitle = when (screen) {
                                                                    Main -> if (userData.rol == "cuidador") "Pacientes disponibles en tu zona" else "Cuidadores calificados para contratar"
                                                                    Notifications -> "Avisos, pagos y actualizaciones en tiempo real"
                                                                    Requests -> "Administra postulaciones y solicitudes activas"
                                                                    Chats -> "Conversaciones privadas con tu red"
                                                                    Profile -> "Tu información personal y preferencias"
                                                                    is SocialManagement -> "Gestiona tus contactos y vínculos"
                                                                    else -> ""
                                                                }
                                                                if (subtitle.isNotEmpty()) {
                                                                    Text(
                                                                        subtitle,
                                                                        style = MaterialTheme.typography.bodySmall,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                        maxLines = 1,
                                                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        if (currentScreen == Profile) {
                                                            IconButton(onClick = { currentScreen = Settings() }) {
                                                                Icon(Icons.Default.Settings, stringResource(R.string.cd_settings))
                                                            }
                                                        } else if (tabIndex >= 0) {
                                                            CuidaleCircularMenuButton(
                                                                onClick = { scope.launch { drawerState.open() } }
                                                            ) {
                                                                Icon(Icons.Default.Menu, "Abrir menú", tint = MaterialTheme.colorScheme.onPrimary)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        bottomBar = {
                                            if (tabIndex >= 0) {
                                                CuidaleBottomBar(
                                                    selectedTab = when(currentScreen) {
                                                        Main -> "home"
                                                        Chats -> "chats"
                                                        Notifications -> "notifications"
                                                        Requests -> "requests"
                                                        Profile -> "profile"
                                                        else -> "none"
                                                    },
                                                    unreadCount = unreadCount,
                                                    pendingNotifs = pendingNotifs,
                                                    pendingRequests = pendingRequests,
                                                    onTabSelected = { tab ->
                                                        cameFromMenu = (tab == "profile")
                                                        currentScreen = when (tab) {
                                                            "chats" -> Chats
                                                            "notifications" -> Notifications
                                                            "requests" -> Requests
                                                            "home" -> Main
                                                            "profile" -> Profile
                                                            else -> currentScreen
                                                        }
                                                    }
                                                )
                                            }
                                        },
                                        containerColor = Color.Transparent,
                                        contentWindowInsets = WindowInsets(0, 0, 0, 0)
                                    ) { innerPadding ->
                                        Box(
                                            modifier = Modifier
                                                .padding(innerPadding)
                                                .fillMaxSize()
                                                .then(
                                                    if (tabIndex >= 0 && drawerState.isClosed) {
                                                        Modifier.pointerInput(tabIndex) {
                                                            var distance = 0f
                                                            detectHorizontalDragGestures(
                                                                onDragStart = { distance = 0f },
                                                                onDragEnd = {
                                                                    if (kotlin.math.abs(distance) >= 56.dp.toPx()) {
                                                                        val next = tabIndex + if (distance < 0f) 1 else -1
                                                                        mainTabs.getOrNull(next)?.let {
                                                                            cameFromMenu = false
                                                                            currentScreen = it
                                                                        }
                                                                    }
                                                                },
                                                                onHorizontalDrag = { _, amount -> distance += amount }
                                                            )
                                                        }
                                                    } else Modifier
                                                )
                                        ) {
                                            AnimatedContent(
                                                targetState = currentScreen,
                                                modifier = Modifier.fillMaxSize().clipToBounds(),
                                                transitionSpec = {
                                                        val duration = 280
                                                        val isGoingBack = esRegreso(initialState, targetState)

                                                        val enterTransition = slideInHorizontally(
                                                            tween(duration, easing = FastOutSlowInEasing)
                                                        ) { if (isGoingBack) -it else it }
                                                        val exitTransition = slideOutHorizontally(
                                                            tween(duration, easing = FastOutSlowInEasing)
                                                        ) { if (isGoingBack) it else -it }

                                                        enterTransition togetherWith exitTransition
                                                    },
                                                    label = "MenuNavigationAnimation"
                                                ) { cs ->
                                                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(CuidaleThemeExtras.gradient.top, CuidaleThemeExtras.gradient.bottom)))) {
                                                    CompositionLocalProvider(LocalMainTabHeader provides (cs in mainTabs || cs is SocialManagement)) {
                                                    when (cs) {
                                                        Main -> {
                                                            MenuScreen(
                                                                userData = userData,
                                                                searchViewModel = searchViewModel,
                                                                fichaState = fichaState,
                                                                onViewFicha = { currentScreen = Ficha(startInEditMode = false, returnTo = Main) },
                                                                onUserClick = { uid -> currentScreen = OtherFicha(uid, returnTo = Main) },
                                                                onGoToChat = { cuidadorUid ->
                                                                    val myUid = userData.uid
                                                                    val chatId = if (myUid < cuidadorUid) "${myUid}_$cuidadorUid" else "${cuidadorUid}_$myUid"
                                                                    currentScreen = Chat(chatId, cuidadorUid, returnTo = Main)
                                                                },
                                                                onMapClick = { currentScreen = MapaCuidadores }
                                                            )
                                                        }
                                                        MapaCuidadores -> {
                                                            MapaCuidadoresScreen(
                                                                onNavigateBack = { currentScreen = Main },
                                                                onUserClick = { uid -> currentScreen = OtherFicha(uid, returnTo = MapaCuidadores) },
                                                                onNavigateToFicha = { currentScreen = Ficha(startInEditMode = true, returnTo = MapaCuidadores) }
                                                            )
                                                        }
                                                        Profile -> {
                                                            ProfileScreen(
                                                                viewModel = profileViewModel,
                                                                fichaViewModel = fichaViewModel,
                                                                onNavigateBack = { currentScreen = Main },
                                                                onSettingsClick = { currentScreen = Settings() },
                                                                onSocialClick = { currentScreen = SocialManagement(Profile) },
                                                                onTabSelected = { tab ->
                                                                    currentScreen = when (tab) {
                                                                        "chats" -> Chats
                                                                        "notifications" -> Notifications
                                                                        "requests" -> Requests
                                                                        "home" -> Main
                                                                        else -> Profile
                                                                    }
                                                                },
                                                                unreadCount = unreadCount,
                                                                pendingNotifs = pendingNotifs,
                                                                solicitudViewModel = solicitudViewModel,
                                                                resaltarCalificaciones = resaltarCalificaciones,
                                                                onNavigateToHistory = { currentScreen = History(returnTo = Profile) }
                                                            )
                                                            LaunchedEffect(Unit) {
                                                                if (resaltarCalificaciones) resaltarCalificaciones = false
                                                            }
                                                        }
                                                        EditProfile -> {
                                                            EditProfileScreen(
                                                                viewModel = profileViewModel,
                                                                onNavigateBack = { currentScreen = Profile }
                                                            )
                                                        }
                                                        is Ficha -> {
                                                            FichaScreen(
                                                                viewModel = fichaViewModel,
                                                                profileViewModel = profileViewModel,
                                                                startInEditMode = cs.startInEditMode,
                                                                onNavigateBack = { currentScreen = cs.returnTo },
                                                                onNavigateToTasks = { currentScreen = Requests },
                                                                onEditCareTasks = { plan ->
                                                                    currentScreen = ActiveTasks(
                                                                        solicitud = plan.copy(
                                                                            representanteUid = if (plan.representanteUid.isBlank()) userData.uid else plan.representanteUid
                                                                        )
                                                                    )
                                                                }
                                                            )
                                                        }
                                                        Search -> {
                                                            SearchProfileScreen(
                                                                onNavigateBack = { currentScreen = Main },
                                                                onUserClick = { uid -> currentScreen = OtherFicha(uid, returnTo = Search) }
                                                            )
                                                        }
                                                        is Settings -> {
                                                            SettingsScreen(
                                                                viewModel = profileViewModel,
                                                                isDark = isDark,
                                                                onBack = { currentScreen = cs.returnTo },
                                                                onLogoutClick = { menuViewModel.logout() },
                                                                onResetPass = { 
                                                                    startActivity(
          Intent(this@MenuActivity, RecoveryPasswordActivity::class.java).apply {
              putExtra("FROM_PROFILE", true)
          }
      )
                                                                },
                                                                onGestionarCuentas = { currentScreen = Cuentas(returnTo = cs) }
                                                            )
                                                        }
                                                        Chats -> {
                                                            ChatsScreen(
                                                                userData = userData,
                                                                isDark = isDark,
                                                                onUserClick = { uid -> currentScreen = OtherFicha(uid, returnTo = Chats) },
                                                                onChatClick = { chatId, otherUser ->
                                                                    currentScreen = Chat(chatId, otherUser.uid, otherUser, returnTo = Chats)
                                                                },
                                                                favoritosViewModel = favoritosViewModel,
                                                                chatViewModel = chatViewModel,
                                                                vinculosViewModel = vinculosViewModel
                                                            )
                                                        }
                                                        Notifications -> {
                                                            NotificationsScreen(
                                                                notificationsViewModel = notificationsViewModel,
                                                                menuButton = {},
                                                                onNotificationClick = { notification ->
                                                                    when (notification.tipo) {
                                                                        "solicitud_vinculo", "nuevo_usuario", "nuevo_usuario_zona" -> {
                                                                            if (notification.emisor.isNotEmpty()) {
                                                                                currentScreen = OtherFicha(uid = notification.emisor, returnTo = Notifications)
                                                                            }
                                                                        }
                                                                        "vinculo_aceptado", "nuevo_mensaje" -> {
                                                                            val chatId = notification.data["chatId"] ?: ""
                                                                            if (chatId.isNotEmpty()) {
                                                                                currentScreen = Chat(chatId = chatId, otherUid = notification.emisor, returnTo = Notifications)
                                                                            } else {
                                                                                currentScreen = Chats
                                                                            }
                                                                        }
                                                                        "postulacion_recibida", "postulacion_aceptada", "servicio_finalizado",
                                                                        "solicitud_dirigida", "solicitud_dirigida_negociacion",
                                                                        "recordatorio_tarea", "tarea_atrasada", "tarea_finalizada", "tarea_postergada" -> {
                                                                            currentScreen = Requests
                                                                        }
                                                                        "modificacion_horario_propuesta", "modificacion_horario_respuesta" ->
                                                                            abrirTurnoDesdeAviso(notification.data["solicitudId"], 1, notification.data["modificacionId"])
                                                                        "horario_contrato", "turno_iniciado" ->
                                                                            abrirTurnoDesdeAviso(
                                                                                notification.data["solicitudId"],
                                                                                abrirTermino = notification.data["abrirTermino"] == "true",
                                                                                abrirPrueba = notification.data["abrirPrueba"] == "true"
                                                                            )
                                                                        "turno_finalizado" -> {
                                                                            val cobroId = notification.data["cobroId"]
                                                                            if (cobroId.isNullOrBlank()) abrirTurnoDesdeAviso(notification.data["solicitudId"])
                                                                            else currentScreen = CobroDetalle(cobroId, returnTo = Notifications)
                                                                        }
                                                                        "configuracion_cuenta" -> {
                                                                            val intent = Intent(this@MenuActivity, AccountHistoryActivity::class.java)
                                                                            startActivity(intent)
                                                                        }
                                                                        "cobro_recibido", "cobro_con_cambios", "cobro_cambios_aceptados",
                                                                        "cobro_rechazado", "pago_realizado", "pago_enviado", "pago_recibido",
                                                                        "pago_pendiente", "pago_error", "pago_rechazado", "disputa_abierta",
                                                                        "disputa_aceptada", "disputa_rechazada", "disputa_retirada" -> {
                                                                            val cobroId = notification.data["cobroId"] ?: ""
                                                                            if (cobroId.isNotEmpty()) currentScreen = CobroDetalle(cobroId, returnTo = Notifications)
                                                                            else currentScreen = Billetera
                                                                        }
                                                                        "pago_saldo_insuficiente", "recarga_aprobada", "recarga_recibida",
                                                                        "recarga_rechazada", "recarga_error", "retiro_aprobado",
                                                                        "retiro_pendiente", "retiro_rechazado", "retiro_error" ->
                                                                            currentScreen = Billetera
                                                                        "nueva_calificacion" -> {
                                                                            resaltarCalificaciones = true
                                                                            currentScreen = Profile
                                                                        }
                                                                        else -> {
                                                                            currentScreen = Requests
                                                                        }
                                                                    }
                                                                }
                                                            )
                                                        }
                                                        Requests -> {
                                                            SolicitudesScreen(
                                                                viewModel = solicitudViewModel,
                                                                userData = userData,
                                                                onCreateRequest = { currentScreen = CreateRequest(null) },
                                                                onEditRequest = { id ->
                                                                    // Una solicitud activa (con cuidador) no se edita directo:
                                                                    // el cambio de horario se propone y la otra parte lo acepta.
                                                                    val activa = solicitudViewModel.misSolicitudes.value
                                                                        .find { it.id == id && it.estado == "cerrada" }
                                                                    currentScreen = if (activa != null) {
                                                                        Horarios(activa, returnTo = Requests, abrirPropuesta = true)
                                                                    } else {
                                                                        CreateRequest(id)
                                                                    }
                                                                },
                                                                onViewPatientDetails = { uid ->
                                                                    val solAceptada = solicitudesAceptadas.find { it.pacienteFichaId == uid }
                                                                    if (solAceptada != null) currentScreen = ReviewRequest(solAceptada, returnTo = Requests)
                                                                    else {
                                                                        val dirigida = solicitudViewModel.solicitudesDirigidas.value.find { it.pacienteFichaId == uid }
                                                                        if (dirigida != null) currentScreen = ReviewRequest(dirigida, returnTo = Requests)
                                                                        else {
                                                                            val pendingPair = solicitudViewModel.misPostulaciones.value.find { it.first.pacienteFichaId == uid }
                                                                            if (pendingPair != null) currentScreen = ReviewRequest(pendingPair.first, returnTo = Requests)
                                                                            else currentScreen = OtherFicha(uid, returnTo = Requests)
                                                                        }
                                                                    }
                                                                },
                                                                onViewCaregiverProfile = { uid -> currentScreen = OtherFicha(uid, returnTo = Requests) },
                                                                onViewTasks = { sol -> currentScreen = ActiveTasks(sol) },
                                                                onNavigateToHistory = { currentScreen = History() },
                                                                onNavigateToHorarios = { sol -> currentScreen = Horarios(sol, returnTo = Requests) },
                                                                onViewActiveService = { sol -> currentScreen = ReviewRequest(sol, returnTo = Requests) },
                                                                onDarResena = { sol -> currentScreen = CancelarContrato(sol, returnTo = Requests) }
                                                            )
                                                        }
                                                        is CreateRequest -> {
                                                            CreateSolicitudScreen(
                                                                requestId = cs.requestId,
                                                                cuidadorUid = cs.cuidadorUid,
                                                                cuidadorNombre = cs.cuidadorNombre,
                                                                cuidadorFoto = cs.cuidadorFoto,
                                                                valorReferencial = cs.valorReferencial,
                                                                viewModel = solicitudViewModel,
                                                                fichaViewModel = fichaViewModel,
                                                                onNavigateBack = { currentScreen = cs.returnTo },
                                                                onSaved = { currentScreen = Requests }
                                                            )
                                                        }
                                                        is ManageApplications -> {
                                                            PostulacionesScreen(
                                                                solicitudId = cs.solicitudId,
                                                                viewModel = solicitudViewModel,
                                                                onNavigateBack = { currentScreen = Requests },
                                                                onViewCaregiver = { uid -> currentScreen = OtherFicha(uid, returnTo = cs) }
                                                            )
                                                        }
                                                        is ReviewRequest -> {
                                                            val flujoSolicitud = remember(cs.solicitud.id) {
                                                                solicitudViewModel.observarSolicitud(cs.solicitud.id)
                                                            }
                                                            val observada by flujoSolicitud.collectAsState(initial = cs.solicitud)
                                                            val solicitudActual = observada ?: cs.solicitud
                                                            val retorno = cs.copy(solicitud = solicitudActual)
                                                            ReviewSolicitudScreen(
                                                                solicitud = solicitudActual,
                                                                viewModel = solicitudViewModel,
                                                                isAccepted = solicitudActual.estado == "cerrada" &&
                                                                    (userData.uid == solicitudActual.cuidadorUid || userData.uid == solicitudActual.representanteUid),
                                                                rolUsuario = userData.rol,
                                                                onNavigateBack = { currentScreen = cs.returnTo },
                                                                onViewFullFicha = { uid -> currentScreen = OtherFicha(uid, returnTo = cs) },
                                                                onRedirectToRequests = { currentScreen = Requests },
                                                                onNavigateToChat = { chatId, otherUid -> 
                                                                    currentScreen = Chat(chatId, otherUid, returnTo = cs)
                                                                },
                                                                onNavigateToHistorial = { currentScreen = History(returnTo = cs) },
                                                                onNavigateToTurnos = { currentScreen = Horarios(solicitudActual, returnTo = retorno) },
                                                                onTerminarContrato = { currentScreen = CancelarContrato(solicitudActual, returnTo = retorno) }
                                                            )
                                                        }
                                                        is CancelarContrato -> {
                                                            com.example.cuidaleapp.ui.screens.CancelarContratoScreen(
                                                                solicitud = cs.solicitud,
                                                                viewModel = solicitudViewModel,
                                                                chatViewModel = chatViewModel,
                                                                onNavigateBack = { currentScreen = cs.returnTo },
                                                                onRedirectToRequests = { currentScreen = Requests }
                                                            )
                                                        }
                                                        is Chat -> {
                                                            var otherUserData by remember { mutableStateOf(cs.otherUser) }
                                                            LaunchedEffect(cs.otherUid) {
                                                                if (otherUserData == null) {
                                                                    val doc = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                                                        .collection("perfiles").document(cs.otherUid).get().await()
                                                                    if (doc.exists()) {
                                                                        otherUserData = doc.toObject(UserData::class.java)
                                                                    }
                                                                }
                                                            }
                                                            if (otherUserData != null) {
                                                                ChatScreen(
                                                                    chatId = cs.chatId,
                                                                    otherUser = otherUserData!!,
                                                                    myUid = userData.uid,
                                                                    myName = userData.nombre,
                                                                    myRole = userData.rol,
                                                                    isDark = isDark,
                                                                    viewModel = chatViewModel,
                                                                    favoritosViewModel = favoritosViewModel,
                                                                    onNavigateBack = { currentScreen = cs.returnTo },
                                                                    onViewOtherProfile = { uid -> currentScreen = OtherFicha(uid, returnTo = cs) },
                                                                    onRedirectToRequests = { currentScreen = Requests },
                                                                    onViewRequest = { solId ->
                                                                        scope.launch {
                                                                            try {
                                                                                val doc = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                                                                    .collection("solicitudes").document(solId).get().await()
                                                                                val sol = doc.toObject(SolicitudCuidado::class.java)
                                                                                if (sol != null) currentScreen = ReviewRequest(sol, returnTo = cs)
                                                                            } catch (e: Exception) {}
                                                                        }
                                                                    },
                                                                    onViewScheduleChange = { solicitudId, modificacionId ->
                                                                        abrirTurnoDesdeAviso(solicitudId, 1, modificacionId, volverA = cs)
                                                                    },
                                                                    onAceptarPrecio = { solicitudId, _ ->
                                                                        solicitudViewModel.aceptarPrecio(
                                                                            solicitudId,
                                                                            onReady = {
                                                                                android.widget.Toast.makeText(
                                                                                    this@MenuActivity,
                                                                                    "Propuesta aceptada. Abre la solicitud para ver los siguientes pasos.",
                                                                                    android.widget.Toast.LENGTH_SHORT
                                                                                ).show()
                                                                            },
                                                                            onError = { mensaje ->
                                                                                android.widget.Toast.makeText(
                                                                                    this@MenuActivity,
                                                                                    mensaje,
                                                                                    android.widget.Toast.LENGTH_LONG
                                                                                ).show()
                                                                            }
                                                                        )
                                                                    },
                                                                    onProponerPrecio = { solicitudId, monto, rol ->
                                                                        solicitudViewModel.proponerPrecio(
                                                                            solicitudId = solicitudId,
                                                                            nuevoMonto = monto,
                                                                            rol = rol,
                                                                            emisorNombre = userData.nombre,
                                                                            emisorFoto = userData.fotoUrl
                                                                        )
                                                                    }
                                                                )
                                                            } else {
                                                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                                    CircularProgressIndicator()
                                                                }
                                                            }
                                                        }
                                                        is OtherFicha -> {
                                                            LaunchedEffect(cs.uid) { profileViewModel.loadOtherUserProfile(cs.uid) }
                                                            OtherFichaScreen(
                                                                profileViewModel = profileViewModel,
                                                                vinculosViewModel = vinculosViewModel,
                                                                favoritosViewModel = favoritosViewModel,
                                                                onNavigateBack = { currentScreen = cs.returnTo },
                                                                onChatNavigate = { chatId, otherUid, otherUser ->
                                                                    currentScreen = Chat(chatId, otherUid, otherUser, returnTo = cs)
                                                                },
                                                                onReviewRequest = { sol -> currentScreen = ReviewRequest(sol, returnTo = cs) },
                                                                myRole = userData.rol,
                                                                onCrearSolicitud = { cuidador ->
                                                                    currentScreen = CreateRequest(
                                                                        null, cuidador.uid,
                                                                        "${cuidador.nombre} ${cuidador.apellido_pa}".trim(),
                                                                        cuidador.fotoUrl, cuidador.valorHoraReferencial.toLong(),
                                                                        returnTo = cs
                                                                    )
                                                                },
                                                                onProponerSolicitud = { sol, cuidador, alTerminar ->
                                                                    solicitudViewModel.proponerSolicitudExistente(sol, cuidador, alTerminar)
                                                                }
                                                            )
                                                        }
                                                        is SocialManagement -> {
                                                            SocialManagementScreen(
                                                                onNavigateBack = { currentScreen = cs.returnTo },
                                                                onUserClick = { uid -> currentScreen = OtherFicha(uid, returnTo = cs) },
                                                                favoritosViewModel = favoritosViewModel,
                                                                vinculosViewModel = vinculosViewModel
                                                            )
                                                        }
                                                        is ActiveTasks -> {
                                                            val tareasViewModel: TareasViewModel = viewModel()
                                                            val flujoSolicitud = remember(cs.solicitud.id) {
                                                                solicitudViewModel.observarSolicitud(cs.solicitud.id)
                                                            }
                                                            val observada by flujoSolicitud.collectAsState(initial = cs.solicitud)
                                                            ActiveServiceTasksScreen(
                                                                solicitud = observada ?: cs.solicitud,
                                                                tareasViewModel = tareasViewModel,
                                                                currentUserId = userData.uid,
                                                                onNavigateBack = { currentScreen = Requests },
                                                                onNavigateToChat = { chatId, otherUid, initialMsg ->
                                                                    currentScreen = Chat(chatId, otherUid, returnTo = cs, initialMessage = initialMsg)
                                                                },
                                                                onNavigateToHorarios = { sol ->
                                                                    currentScreen = Horarios(sol, returnTo = cs)
                                                                }
                                                            )
                                                        }
                                                        is Horarios -> {
                                                            HorariosScreen(
                                                                solicitud = cs.solicitud,
                                                                currentUserId = userData.uid,
                                                                isRepresentative = userData.rol == "representante",
                                                                onNavigateBack = { currentScreen = cs.returnTo },
                                                                onNavigateToChat = { chatId, otherUid, initialMsg ->
                                                                    currentScreen = Chat(chatId, otherUid, returnTo = cs, initialMessage = initialMsg)
                                                                },
                                                                solicitudViewModel = solicitudViewModel,
                                                                fechaInicial = cs.fechaInicial,
                                                                initialTab = cs.initialTab,
                                                                modificacionInicialId = cs.modificacionId,
                                                                abrirTerminoInicial = cs.abrirTermino,
                                                                abrirPropuesta = cs.abrirPropuesta,
                                                                onVerCobroTermino = { id ->
                                                                    currentScreen = CobroDetalle(id, returnTo = cs.copy(abrirTermino = true, abrirPropuesta = false))
                                                                },
                                                                onNavigateToCancelarContrato = { sol ->
                                                                    currentScreen = CancelarContrato(sol, returnTo = cs)
                                                                }
                                                            )
                                                        }
                                                        is ServiceReport -> {
                                                            InformeServicioScreen(
                                                                informe = cs.informe,
                                                                onNavigateBack = { currentScreen = Requests }
                                                            )
                                                        }
                                                        is History -> {
                                                            HistorialScreen(
                                                                viewModel = solicitudViewModel,
                                                                userData = userData,
                                                                onNavigateBack = { currentScreen = cs.returnTo },
                                                                onViewProfile = { uid -> currentScreen = OtherFicha(uid, returnTo = cs) },
                                                                onViewSolicitud = { id ->
                                                                    scope.launch {
                                                                        try {
                                                                            val solicitud = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                                                                .collection("solicitudes").document(id).get().await()
                                                                                .toObject(SolicitudCuidado::class.java)
                                                                            if (solicitud != null) {
                                                                                currentScreen = ReviewRequest(solicitud, returnTo = cs)
                                                                            } else {
                                                                                android.widget.Toast.makeText(
                                                                                    this@MenuActivity, "La solicitud ya no está disponible.", android.widget.Toast.LENGTH_SHORT
                                                                                ).show()
                                                                            }
                                                                        } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
                                                                            android.widget.Toast.makeText(
                                                                                this@MenuActivity, "No se pudo abrir la solicitud.", android.widget.Toast.LENGTH_SHORT
                                                                            ).show()
                                                                        }
                                                                    }
                                                                }
                                                            )
                                                        }
                                                        Billetera -> {
                                                            BilleteraScreen(
                                                                viewModel = billeteraViewModel,
                                                                onVerCobro = { cobroId -> currentScreen = CobroDetalle(cobroId, returnTo = Billetera) },
                                                                onNavigateBack = { currentScreen = Main },
                                                                onGestionarCuentas = { currentScreen = Cuentas(returnTo = Billetera) },
                                                                onVerTransferencias = { currentScreen = Transferencias }
                                                            )
                                                        }
                                                        is Cuentas -> {
                                                            val cuentas by billeteraViewModel.cuentasDestino.collectAsState()
                                                            val oauthEnProceso by billeteraViewModel.oauthMpEnProceso.collectAsState()
                                                            val oauthMpFeedback by billeteraViewModel.oauthMpFeedback.collectAsState()
                                                            val oauthMpUi by billeteraViewModel.oauthMpUi.collectAsState()
                                                            val cuentasFeedback by billeteraViewModel.cuentasFeedback.collectAsState()
                                                            val oauthMpAuthUrl by billeteraViewModel.oauthMpAuthUrl.collectAsState()
                                                            val abrirFormularioMpManual by billeteraViewModel.abrirFormularioMpManual.collectAsState()
                                                            CuentasScreen(
                                                                cuentas = cuentas,
                                                                oauthEnProceso = oauthEnProceso,
                                                                oauthMpFeedback = oauthMpFeedback,
                                                                onConsumirOauthMpFeedback = { billeteraViewModel.consumirOauthMpFeedback() },
                                                                oauthMpUi = oauthMpUi,
                                                                onConsumirOauthMpUi = { billeteraViewModel.consumirOauthMpUi() },
                                                                cuentasFeedback = cuentasFeedback,
                                                                onConsumirCuentasFeedback = { billeteraViewModel.consumirCuentasFeedback() },
                                                                oauthMpAuthUrl = oauthMpAuthUrl,
                                                                onConsumirOauthMpAuthUrl = { billeteraViewModel.consumirOauthMpAuthUrl() },
                                                                abrirFormularioMpManual = abrirFormularioMpManual,
                                                                onConsumirAbrirFormularioMpManual = { billeteraViewModel.consumirAbrirFormularioMpManual() },
                                                                onVincularMp = { billeteraViewModel.iniciarVincularMp() },
                                                                onGuardar = { tipo, banco, tipoCuenta, numero, titular, rut, mp ->
                                                                    billeteraViewModel.guardarCuentaDestino(tipo, banco, tipoCuenta, numero, titular, rut, mp)
                                                                },
                                                                onEliminar = { id -> billeteraViewModel.eliminarCuentaDestino(id) },
                                                                onDesconectarMp = { billeteraViewModel.desvincularConexionMp() },
                                                                onBack = { currentScreen = cs.returnTo }
                                                            )
                                                        }
                                                        Transferencias -> {
                                                            TransferenciasScreen(
                                                                viewModel = billeteraViewModel,
                                                                esCuidador = userData.rol == "cuidador",
                                                                onNavigateBack = { currentScreen = Billetera }
                                                            )
                                                        }
                                                        is CobroDetalle -> {
                                                            CobroScreen(
                                                                cobroId = cs.cobroId,
                                                                viewModel = billeteraViewModel,
                                                                onNavigateBack = { currentScreen = cs.returnTo }
                                                            )
                                                        }
                                                    }
                                                    }
                                                    }
                                                }
                                            }


                                        }
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showSplash,
                        enter = fadeIn(),
                        exit = fadeOut(tween(1000, easing = LinearOutSlowInEasing))
                    ) {
                        CuidaleWelcomeLoading()
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        com.example.cuidaleapp.ui.components.ConnectivityBanner()
                        InAppNotificationHost(
                            onNotificationClick = { notification ->
                                when (notification.targetScreen) {
                                    "CHAT_DETAIL" -> {
                                        val chatId = notification.payload["chatId"] ?: ""
                                        val otherUid = notification.payload["emisor"] ?: ""
                                        if (chatId.isNotBlank() && otherUid.isNotBlank()) {
                                            currentScreen = Chat(chatId, otherUid, returnTo = Chats)
                                        } else {
                                            currentScreen = Chats
                                        }
                                    }
                                    "CHATS" -> currentScreen = Chats
                                    "NOTIFICATIONS" -> currentScreen = Notifications
                                    "SOLICITUDES" -> currentScreen = Requests
                                    "TURNO_CONTRATO" -> abrirTurnoDesdeAviso(
                                        notification.payload["solicitudId"],
                                        abrirTermino = notification.payload["abrirTermino"] == "true",
                                        abrirPrueba = notification.payload["abrirPrueba"] == "true"
                                    )
                                    "CAMBIOS_HORARIO" -> abrirTurnoDesdeAviso(notification.payload["solicitudId"], 1, notification.payload["modificacionId"])
                                    "BILLETERA" -> {
                                        val cobroId = notification.payload["cobroId"] ?: ""
                                        if (cobroId.isNotBlank()) currentScreen = CobroDetalle(cobroId, returnTo = Billetera)
                                        else currentScreen = Billetera
                                    }
                                    "COBRO_DETALLE" -> {
                                        val cobroId = notification.payload["cobroId"] ?: ""
                                        if (cobroId.isNotBlank()) currentScreen = CobroDetalle(cobroId)
                                        else currentScreen = Billetera
                                    }
                                    "OTHER_FICHA" -> currentScreen = OtherFicha(
                                        uid = notification.payload["uid"] ?: notification.payload["emisor"] ?: "",
                                        returnTo = Main
                                    )
                                    "PROFILE_CALIFICACIONES" -> {
                                        resaltarCalificaciones = true
                                        currentScreen = Profile
                                    }
                                    else -> currentScreen = Main
                                }
                            },
                            // Responder desde la notificación interna: navegar directo al chat,
                            // sin relanzar MenuActivity (evita la pantalla de carga).
                            onReply = { notification ->
                                val chatId = notification.payload["chatId"] ?: ""
                                val otherUid = notification.payload["emisor"] ?: ""
                                if (chatId.isNotBlank() && otherUid.isNotBlank()) {
                                    currentScreen = Chat(chatId, otherUid, returnTo = Chats)
                                } else {
                                    currentScreen = Chats
                                }
                            },
                            onMarkRead = { notification ->
                                val notifId = notification.payload["notifId"] ?: ""
                                if (notification.tipo == "nuevo_mensaje") {
                                    val cid = notification.payload["chatId"] ?: ""
                                    if (cid.isNotBlank()) notificationsViewModel.markChatGroupAsRead(cid)
                                } else if (notifId.isNotBlank()) {
                                    notificationsViewModel.markAsRead(notifId)
                                }
                            }
                        )
                    }
                }
            }
        }

    }
