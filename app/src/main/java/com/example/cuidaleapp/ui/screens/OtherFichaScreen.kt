package com.example.cuidaleapp.ui.screens

import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import coil3.compose.SubcomposeAsyncImage
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.cuidaleapp.ui.components.fadingEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.viewmodel.VinculosViewModel
import com.example.cuidaleapp.viewmodel.VinculosUiState
import com.example.cuidaleapp.viewmodel.FavoritosViewModel
import com.example.cuidaleapp.viewmodel.FavoritosUiState
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.viewmodel.FichaState
import com.example.cuidaleapp.viewmodel.ProfileViewModel
import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.models.FormacionAcademica
import com.example.cuidaleapp.models.ExperienciaLaboral
import com.example.cuidaleapp.models.ReferenciaLaboral
import com.example.cuidaleapp.models.Certificado
import com.example.cuidaleapp.models.Tarea
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.R
import com.example.cuidaleapp.utils.DateUtils.formatDate
import android.content.Context
import androidx.compose.ui.res.stringResource
import com.example.cuidaleapp.utils.ErrorCodes
import com.example.cuidaleapp.utils.ErrorMessages
import androidx.compose.material.icons.automirrored.filled.Chat
import com.example.cuidaleapp.utils.ConnectivityObserver
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OtherFichaScreen(
    profileViewModel: ProfileViewModel,
    vinculosViewModel: VinculosViewModel,
    favoritosViewModel: FavoritosViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    onNavigateBack: () -> Unit,
    onChatNavigate: (String, String, UserData) -> Unit,
    onReviewRequest: (SolicitudCuidado) -> Unit,
    myRole: String = "",
    // Proponer servicio a un cuidador: con una solicitud abierta propia o creando una nueva.
    onCrearSolicitud: ((UserData) -> Unit)? = null,
    onProponerSolicitud: ((SolicitudCuidado, UserData, (String?) -> Unit) -> Unit)? = null
) {
    val isOnline by ConnectivityObserver.isOnline.collectAsState()
    val otherUserData by profileViewModel.otherUserData.collectAsState()
    val otherUserStatus by profileViewModel.otherUserStatus.collectAsState()
    val otherFichaState by profileViewModel.otherFichaState.collectAsState()
    val otherTareasPlantilla by profileViewModel.otherTareasPlantilla.collectAsState()
    val otherProfileState by profileViewModel.otherProfileState.collectAsState()
    val vinculosUiState by vinculosViewModel.uiState.collectAsState()
    val favoritosUiState by favoritosViewModel.uiState.collectAsState()
    val favoritosList by favoritosViewModel.favoritos.collectAsState()

    val isFavorito = otherUserData?.let { favoritosList.contains(it.uid) } ?: false
    val noDeseadosList by favoritosViewModel.noDeseados.collectAsState()
    val isNoDeseado = otherUserData?.let { noDeseadosList.contains(it.uid) } ?: false
    val bloqueadosList by favoritosViewModel.bloqueados.collectAsState()
    val iHaveBlocked = otherUserData?.let { bloqueadosList.contains(it.uid) } ?: false
    var showUnwantedDialog by remember { mutableStateOf(false) }

    val misVinculos by vinculosViewModel.misVinculos.collectAsState()
    val vinculoExistente = remember(misVinculos, otherUserData) {
        otherUserData?.let { target ->
            misVinculos.find { it.uids.contains(target.uid) }
        }
    }
    var showCancelRequestDialog by remember { mutableStateOf(false) }

    var availableSolicitudes by remember { mutableStateOf<List<SolicitudCuidado>>(emptyList()) }
    var showRequestsListDialog by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val customColors = CuidaleThemeExtras.customColors
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val displayRole = otherUserData?.rol ?: ""
    val accentColor = when (displayRole) {
        "cuidador" -> customColors.aqua
        "representante" -> customColors.mint
        else -> customColors.lime
    }

    val currentUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
    val isProfileOwner = otherUserData != null && currentUid != null && otherUserData!!.uid == currentUid

    // La censura de los datos clínicos depende de tener una solicitud ACTIVA entre
    // ambos (contrato cerrado), no de un simple vínculo de chat.
    var haySolicitudActiva by remember(otherUserData?.uid, currentUid) { mutableStateOf(false) }
    var solicitudesAbiertas by remember(otherUserData?.uid) { mutableStateOf<List<SolicitudCuidado>>(emptyList()) }
    var cargandoSolicitudes by remember { mutableStateOf(false) }
    var enviandoPropuesta by remember { mutableStateOf(false) }
    var mostrarElegirSolicitud by remember { mutableStateOf(false) }
    LaunchedEffect(otherUserData?.uid, currentUid) {
        val target = otherUserData?.uid
        if (target.isNullOrBlank() || currentUid.isNullOrBlank() || target == currentUid) {
            haySolicitudActiva = true
            return@LaunchedEffect
        }
        haySolicitudActiva = try {
            val db = FirebaseFirestore.getInstance()
            val comoRepresentante = db.collection("solicitudes")
                .whereEqualTo("representanteUid", currentUid)
                .whereEqualTo("cuidadorUid", target)
                .whereEqualTo("estado", "cerrada")
                .get().await()
            if (comoRepresentante.documents.isNotEmpty()) {
                true
            } else {
                val comoCuidador = db.collection("solicitudes")
                    .whereEqualTo("cuidadorUid", currentUid)
                    .whereEqualTo("representanteUid", target)
                    .whereEqualTo("estado", "cerrada")
                    .get().await()
                comoCuidador.documents.isNotEmpty()
            }
        } catch (_: Exception) {
            false
        }
    }

    LaunchedEffect(otherUserData?.uid, isOnline) {
        val uid = otherUserData?.uid ?: return@LaunchedEffect
        if (isOnline && otherProfileState is ProfileViewModel.RemoteState.Success && displayRole == "representante") {
            try {
                val snapshot = FirebaseFirestore.getInstance().collection("solicitudes")
                    .whereEqualTo("representanteUid", uid)
                    .whereEqualTo("estado", "abierta")
                    .get().await()
                availableSolicitudes = snapshot.toObjects(SolicitudCuidado::class.java)
            } catch (e: Exception) { }
        }
    }

    LaunchedEffect(vinculosUiState) {
        if (vinculosUiState is VinculosUiState.Success) {
            snackbarHostState.showSnackbar((vinculosUiState as VinculosUiState.Success).message)
            vinculosViewModel.clearState()
        } else if (vinculosUiState is VinculosUiState.Error) {
            snackbarHostState.showSnackbar(ErrorMessages.get(context, (vinculosUiState as VinculosUiState.Error).message))
            vinculosViewModel.clearState()
        }
    }

    LaunchedEffect(favoritosUiState) {
        if (favoritosUiState is FavoritosUiState.Success) {
            snackbarHostState.showSnackbar((favoritosUiState as FavoritosUiState.Success).message)
            favoritosViewModel.clearState()
        } else if (favoritosUiState is FavoritosUiState.Error) {
            snackbarHostState.showSnackbar(ErrorMessages.get(context, (favoritosUiState as FavoritosUiState.Error).message))
            favoritosViewModel.clearState()
        }
    }

    if (showUnwantedDialog) {
        AlertDialog(
            onDismissRequest = { showUnwantedDialog = false },
            title = { Text(if (isNoDeseado) stringResource(R.string.caregiver_profile_volver_mostrar) else stringResource(R.string.caregiver_profile_marcar_no_deseado)) },
            text = {
                Text(
                    if (isNoDeseado)
                        stringResource(R.string.caregiver_profile_no_deseado_restaurar_msg)
                    else
                        stringResource(R.string.caregiver_profile_no_deseado_confirmar_msg)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnwantedDialog = false
                        if (isOnline) {
                            otherUserData?.let { 
                                favoritosViewModel.toggleNoDeseado(it.uid)
                                if (!isNoDeseado) onNavigateBack()
                            }
                        }
                    },
                    enabled = isOnline,
                    colors = ButtonDefaults.textButtonColors(contentColor = if (isNoDeseado) accentColor else customColors.warning)
                ) {
                    Text(if (isNoDeseado) stringResource(R.string.caregiver_profile_mostrar_de_nuevo) else stringResource(R.string.caregiver_profile_marcar_como_no_deseado))
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnwantedDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val profile = otherUserData
    val profileName = profile?.let { "${it.nombre} ${it.apellido_pa}".trim() }
        ?.takeUnless { it.isBlank() || it.equals("n/a", ignoreCase = true) }
        ?: stringResource(R.string.caregiver_profile_sin_nombre)
    val verification = if (displayRole == "cuidador") {
        val ficha = (otherFichaState as? FichaState.View)?.data
        (ficha?.get("verificacionOficial") as? String)?.takeIf { it.isNotBlank() }
            ?: profile?.verificacionOficial.orEmpty()
    } else null
    var identityHeight by remember(profile?.uid) { mutableIntStateOf(0) }
    val collapseProgress by remember(profile?.uid) {
        derivedStateOf {
            if (identityHeight == 0) 0f
            else (scrollState.value.toFloat() / identityHeight).coerceIn(0f, 1f)
        }
    }
    val showCompactIdentity by remember(profile?.uid) {
        derivedStateOf { collapseProgress >= 0.58f }
    }
    val compactMotion by animateFloatAsState(
        targetValue = if (showCompactIdentity) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "Public profile header"
    )
    val verificationLabel = verification?.let {
        stringResource(
            if (it.equals("verificado", ignoreCase = true)) R.string.caregiver_profile_verificado
            else R.string.caregiver_profile_sin_verificacion
        )
    }

    Scaffold(
        topBar = {
            if (profile != null && otherProfileState !is ProfileViewModel.RemoteState.Loading &&
                otherProfileState !is ProfileViewModel.RemoteState.Error
            ) {
                Surface {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .heightIn(min = 72.dp)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back))
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            Column(
                                Modifier.padding(horizontal = 12.dp)
                                    .graphicsLayer {
                                        alpha = 1f - ((collapseProgress - 0.35f) / 0.23f).coerceIn(0f, 1f)
                                    }
                                    .then(if (showCompactIdentity) Modifier.clearAndSetSemantics {} else Modifier)
                            ) {
                                Text(
                                    text = if (displayRole == "cuidador") stringResource(R.string.ficha_title_caregiver)
                                    else if (displayRole == "representante") stringResource(R.string.register_role_representative)
                                    else stringResource(R.string.ficha_title_patient),
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(8.dp).clip(CircleShape).background(
                                            if (otherUserStatus == "en línea" && isOnline) customColors.success
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = (if (isOnline) otherUserStatus else stringResource(R.string.caregiver_profile_offline)).uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = ((collapseProgress - 0.48f) / 0.32f).coerceIn(0f, 1f)
                                        translationY = (1f - compactMotion) * 10.dp.toPx()
                                    }
                                    .then(if (!showCompactIdentity) Modifier.clearAndSetSemantics {} else Modifier),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PublicProfileAvatar(
                                    profile.fotoUrl,
                                    Modifier.size(44.dp).graphicsLayer {
                                        scaleX = lerp(0.8f, 1f, compactMotion)
                                        scaleY = lerp(0.72f, 1f, compactMotion)
                                    }
                                )
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = profileName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (verificationLabel != null) {
                                        Text(
                                            verificationLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = Color.Transparent,
        modifier = Modifier.fillMaxSize()
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {


            if (otherProfileState is ProfileViewModel.RemoteState.Loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accentColor)
                }
            } else if (otherProfileState is ProfileViewModel.RemoteState.Error || (!isOnline && otherUserData == null)) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            if (!isOnline) Icons.Default.WifiOff else Icons.Default.ErrorOutline, 
                            null, 
                            modifier = Modifier.size(48.dp), 
                            tint = if (!isOnline) Color.Gray else MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            if (!isOnline) stringResource(R.string.caregiver_profile_error_offline)
                            else ErrorMessages.get(context, (otherProfileState as ProfileViewModel.RemoteState.Error).message),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(onClick = onNavigateBack) { Text(stringResource(R.string.action_back)) }
                    }
                }
            } else if (otherUserData == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.caregiver_profile_cargando))
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CuidaleThemeExtras.screenBackground)
                        .verticalScroll(scrollState)
                ) {


                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { identityHeight = it.height },
                        shape = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp)
                                .graphicsLayer {
                                    alpha = 1f - ((collapseProgress - 0.48f) / 0.45f).coerceIn(0f, 1f)
                                }
                                .then(if (showCompactIdentity) Modifier.clearAndSetSemantics {} else Modifier),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            PublicProfileAvatar(
                                profile?.fotoUrl.orEmpty(),
                                Modifier.size(144.dp).graphicsLayer {
                                    scaleX = lerp(1f, 0.76f, collapseProgress)
                                    scaleY = lerp(1f, 0.76f, collapseProgress)
                                }
                            )
                            Text(
                                text = profileName,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center
                            )
                            if (verification != null) {
                                VerificationBadge(verification)
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (displayRole == "cuidador") {
                            otherUserData?.let { user ->
                                CaregiverPublicProfile(
                                    user = user,
                                    ficha = (otherFichaState as? FichaState.View)?.data,
                                    accentColor = if (isOnline) accentColor else Color.Gray,
                                    tareasPlantilla = otherTareasPlantilla,
                                    showTips = isProfileOwner
                                )
                            }
                        } else {
                            profile?.let { user ->
                                val location = listOf(user.comuna, user.region)
                                    .filter { it.isNotBlank() }
                                    .joinToString(", ")
                                if (user.descripcion.isNotBlank() || location.isNotBlank()) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.large,
                                        color = MaterialTheme.colorScheme.surface
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            if (user.descripcion.isNotBlank()) {
                                                Text(
                                                    stringResource(R.string.profile_section_about),
                                                    style = MaterialTheme.typography.titleLarge
                                                )
                                                Text(user.descripcion, style = MaterialTheme.typography.bodyMedium)
                                            }
                                            if (location.isNotBlank()) {
                                                ContactItem(
                                                    Icons.Default.Place,
                                                    stringResource(R.string.caregiver_profile_ubicacion_residencia),
                                                    location,
                                                    accentColor
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                enabled = favoritosUiState !is FavoritosUiState.Loading && isOnline,
                                onClick = {
                                    otherUserData?.let { favoritosViewModel.toggleFavorito(it.uid) }
                                }
                            ) {
                                Text(if (isFavorito) stringResource(R.string.caregiver_profile_guardado) else stringResource(R.string.caregiver_profile_guardar))
                            }

                            val unwantedColor = if (isNoDeseado) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            OutlinedButton(
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, unwantedColor),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = unwantedColor),
                                enabled = isOnline,
                                onClick = { showUnwantedDialog = true }
                            ) {
                                Text(if (isNoDeseado) stringResource(R.string.caregiver_profile_mostrar) else stringResource(R.string.caregiver_profile_no_deseado))
                            }
                        }

                        val scope = rememberCoroutineScope()
                        if (myRole == "representante" && displayRole == "cuidador" && otherUserData != null &&
                            onCrearSolicitud != null && !isProfileOwner
                        ) {
                            val objetivo = otherUserData!!
                            HardShadowButton(
                                text = if (cargandoSolicitudes) "Cargando…" else "Proponer servicio",
                                modifier = Modifier.fillMaxWidth().height(56.dp).padding(vertical = 4.dp),
                                containerColor = if (isOnline) customColors.successStrong else Color.Gray,
                                contentColor = Color.White,
                                shadowColor = (if (isOnline) customColors.successStrong else Color.Gray).copy(alpha = 0.3f),
                                icon = Icons.Default.AddCircle,
                                enabled = isOnline && !cargandoSolicitudes && !enviandoPropuesta,
                                onClick = {
                                    cargandoSolicitudes = true
                                    scope.launch {
                                        // Solicitudes abiertas propias sin cuidador: se pueden enviar como propuesta
                                        // en vez de crear una nueva.
                                        solicitudesAbiertas = try {
                                            FirebaseFirestore.getInstance().collection("solicitudes")
                                                .whereEqualTo("representanteUid", currentUid)
                                                .whereEqualTo("estado", "abierta")
                                                .get().await()
                                                .toObjects(SolicitudCuidado::class.java)
                                                .filter { it.cuidadorUid.isNullOrBlank() }
                                        } catch (e: Exception) {
                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                            emptyList()
                                        }
                                        cargandoSolicitudes = false
                                        if (solicitudesAbiertas.isEmpty()) onCrearSolicitud(objetivo)
                                        else mostrarElegirSolicitud = true
                                    }
                                }
                            )
                            if (mostrarElegirSolicitud) {
                                AlertDialog(
                                    onDismissRequest = { if (!enviandoPropuesta) mostrarElegirSolicitud = false },
                                    title = { Text("Proponer servicio") },
                                    text = {
                                        Column(
                                            modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                "Envía una de tus solicitudes abiertas a ${objetivo.nombre.ifBlank { "este cuidador" }}. " +
                                                    "Le llegará como propuesta y el contrato comienza cuando la acepte.",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                            solicitudesAbiertas.forEach { sol ->
                                                OutlinedCard(Modifier.fillMaxWidth()) {
                                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                        Text(sol.nombrePaciente.ifBlank { "Solicitud" }, fontWeight = FontWeight.Bold)
                                                        if (sol.horarioStr.isNotBlank()) {
                                                            Text(sol.horarioStr, style = MaterialTheme.typography.bodySmall)
                                                        }
                                                        Text(
                                                            "${com.example.cuidaleapp.utils.MontoUtils.formatClp(sol.tarifaHora)} por hora",
                                                            style = MaterialTheme.typography.bodySmall
                                                        )
                                                        Button(
                                                            onClick = {
                                                                enviandoPropuesta = true
                                                                onProponerSolicitud?.invoke(sol, objetivo) { error ->
                                                                    enviandoPropuesta = false
                                                                    mostrarElegirSolicitud = false
                                                                    scope.launch {
                                                                        snackbarHostState.showSnackbar(
                                                                            error ?: "Propuesta enviada. Te avisaremos cuando la acepte."
                                                                        )
                                                                    }
                                                                }
                                                            },
                                                            enabled = !enviandoPropuesta && onProponerSolicitud != null,
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) { Text(if (enviandoPropuesta) "Enviando…" else "Enviar esta solicitud") }
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(
                                            enabled = !enviandoPropuesta,
                                            onClick = {
                                                mostrarElegirSolicitud = false
                                                onCrearSolicitud(objetivo)
                                            }
                                        ) { Text("Crear una nueva") }
                                    },
                                    dismissButton = {
                                        TextButton(enabled = !enviandoPropuesta, onClick = { mostrarElegirSolicitud = false }) {
                                            Text("Cancelar")
                                        }
                                    }
                                )
                            }
                        }
                        val isSolicitante = vinculoExistente?.solicitante == vinculosViewModel.myUid
                        val isPendiente = vinculoExistente?.estado == "pendiente"
                        
                        val buttonText = when {
                            iHaveBlocked -> stringResource(R.string.caregiver_profile_desbloquear)
                            vinculoExistente?.estado == "aceptado" -> stringResource(R.string.caregiver_profile_ir_al_chat)
                            isSolicitante && isPendiente -> stringResource(R.string.caregiver_profile_chat_ya_solicitado)
                            !isSolicitante && isPendiente -> null 
                            else -> stringResource(R.string.caregiver_profile_solicitar_chat)
                        }

                        if (buttonText != null) {
                            HardShadowButton(
                                text = if (vinculosUiState is VinculosUiState.Loading) stringResource(R.string.caregiver_profile_procesando) else buttonText,
                                modifier = Modifier.fillMaxWidth().height(60.dp).padding(vertical = 8.dp),
                                containerColor = when {
                                    !isOnline && vinculoExistente?.estado != "aceptado" -> Color.Gray
                                    iHaveBlocked -> MaterialTheme.colorScheme.error
                                    isSolicitante && isPendiente -> Color.LightGray
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                contentColor = when {
                                    isSolicitante && isPendiente -> MaterialTheme.colorScheme.onSurfaceVariant
                                    iHaveBlocked -> MaterialTheme.colorScheme.onError
                                    else -> MaterialTheme.colorScheme.onPrimary
                                },
                                shadowColor = (if (iHaveBlocked) Color.Red else (if (isOnline) accentColor else Color.Gray)).copy(alpha = 0.4f),
                                icon = if (iHaveBlocked) Icons.Default.LockOpen else Icons.AutoMirrored.Filled.Chat,
                                enabled = vinculosUiState !is VinculosUiState.Loading && (isOnline || vinculoExistente?.estado == "aceptado"),
                                onClick = {
                                    otherUserData?.let { user ->
                                        scope.launch {
                                            when {
                                                iHaveBlocked -> {
                                                    favoritosViewModel.toggleBloqueo(user.uid)
                                                }
                                                vinculoExistente?.estado == "aceptado" -> {
                                                    onChatNavigate(vinculoExistente.id, user.uid, user)
                                                }
                                                isSolicitante && isPendiente -> {
                                                    showCancelRequestDialog = true
                                                }
                                                else -> {
                                                    vinculosViewModel.enviarSolicitud(user.uid)
                                                }
                                            }
                                        }
                                    }
                                }
                            )
                        }

                        if (!isSolicitante && isPendiente) {
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HardShadowButton(
                                    text = stringResource(R.string.caregiver_profile_rechazar),
                                    modifier = Modifier.weight(1f).height(50.dp),
                                    containerColor = Color.White,
                                    contentColor = Color.Red,
                                    shadowColor = Color.Red.copy(alpha = 0.1f),
                                    enabled = isOnline,
                                    onClick = { vinculosViewModel.rechazarSolicitud(vinculoExistente!!.id) }
                                )
                                HardShadowButton(
                                    text = stringResource(R.string.caregiver_profile_aceptar_solicitud),
                                    modifier = Modifier.weight(1.5f).height(50.dp),
                                    containerColor = if (isOnline) customColors.successStrong else Color.Gray,
                                    contentColor = Color.White,
                                    shadowColor = (if (isOnline) customColors.successStrong else Color.Gray).copy(alpha = 0.3f),
                                    enabled = isOnline,
                                    onClick = { vinculosViewModel.aceptarSolicitud(vinculoExistente!!.id) }
                                )
                            }
                        }

                        if (availableSolicitudes.isNotEmpty() && com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid != otherUserData?.uid) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    if (availableSolicitudes.size > 1) stringResource(R.string.caregiver_profile_solicitudes_disponibles_plural) else stringResource(R.string.caregiver_profile_solicitudes_disponibles),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isOnline) accentColor else Color.Gray
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                HardShadowButton(
                                    text = if (availableSolicitudes.size > 1) stringResource(R.string.caregiver_profile_revisar_solicitudes) else stringResource(R.string.caregiver_profile_revisar_solicitud),
                                    containerColor = if (isOnline) MaterialTheme.colorScheme.secondary else Color.Gray,
                                    contentColor = Color.White,
                                    shadowColor = (if (isOnline) MaterialTheme.colorScheme.secondary else Color.Gray).copy(alpha = 0.3f),
                                    icon = Icons.Default.Assignment,
                                    enabled = isOnline,
                                    onClick = { 
                                        if (availableSolicitudes.size > 1) {
                                            showRequestsListDialog = true
                                        } else {
                                            onReviewRequest(availableSolicitudes.first())
                                        }
                                    }
                                )
                            }
                        }

                        if (showRequestsListDialog) {
                            AlertDialog(
                                onDismissRequest = { showRequestsListDialog = false },
                                title = { Text(stringResource(R.string.caregiver_profile_solicitudes_disponibles_titulo), fontWeight = FontWeight.Bold) },
                                text = {
                                    androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 400.dp)) {
                                        items(availableSolicitudes) { sol: com.example.cuidaleapp.models.SolicitudCuidado ->
                                            Card(
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Text(sol.horarioStr, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                                                    val fechaStr = if (sol.esIndefinido) stringResource(R.string.ficha_solicitud_indefinido) else "${formatDate(sol.fechaInicio?.toDate()?.time)} - ${formatDate(sol.fechaFin?.toDate()?.time)}"
                                                    Text(stringResource(R.string.ficha_solicitud_duracion, fechaStr), style = MaterialTheme.typography.bodySmall)
                                                    Spacer(modifier = Modifier.height(8.dp))
                                                    Button(
                                                        onClick = {
                                                            showRequestsListDialog = false
                                                            onReviewRequest(sol)
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(8.dp)
                                                    ) {
                                                        Text(stringResource(R.string.notif_btn_request), fontSize = 12.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = { showRequestsListDialog = false }) { Text(stringResource(R.string.caregiver_profile_cerrar)) }
                                }
                            )
                        }

                        if (showCancelRequestDialog) {
                            AlertDialog(
                                onDismissRequest = { showCancelRequestDialog = false },
                                title = { Text(stringResource(R.string.caregiver_profile_cancelar_solicitud_titulo)) },
                                text = { Text(stringResource(R.string.caregiver_profile_cancelar_solicitud_msg)) },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            showCancelRequestDialog = false
                                            if (isOnline) {
                                                otherUserData?.let { vinculosViewModel.cancelarSolicitud(it.uid) }
                                            }
                                        },
                                        enabled = isOnline,
                                        colors = ButtonDefaults.textButtonColors(contentColor = customColors.warning)
                                    ) { Text(stringResource(R.string.caregiver_profile_eliminar_solicitud)) }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showCancelRequestDialog = false }) { Text(stringResource(R.string.caregiver_profile_mantener)) }
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        when (val targetState = otherFichaState) {
                            is FichaState.Loading -> {
                                Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = accentColor)
                                }
                            }
                            is FichaState.View -> {
                                if (displayRole != "cuidador") {
                                    ProfileDetailView(
                                        role = displayRole,
                                        data = targetState.data,
                                        isExternal = true,
                                        tareasPlantilla = otherTareasPlantilla,
                                        onEdit = { },
                                        isBlurry = !haySolicitudActiva
                                    )
                                }
                            }
                            is FichaState.NotFound -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 40.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CuidalePlaceholder(
                                        title = stringResource(R.string.ficha_no_disponible),
                                        subtitle = stringResource(R.string.ficha_no_disponible_desc),
                                        icon = Icons.Default.Info,
                                        iconColor = Color.Gray.copy(alpha = 0.5f)
                                    )
                                }
                            }
                            is FichaState.Error -> {
                                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    Text(ErrorMessages.get(context, targetState.message), color = MaterialTheme.colorScheme.error)
                                }
                            }
                            else -> {}
                        }

                        if (displayRole != "cuidador" && profile != null) {
                            Spacer(Modifier.height(20.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.large
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.profile_section_identity),
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    ContactItem(
                                        Icons.Default.Email,
                                        stringResource(R.string.caregiver_profile_correo),
                                        censorEmail(context, profile.correo),
                                        accentColor
                                    )
                                    ContactItem(
                                        Icons.Default.Phone,
                                        stringResource(R.string.caregiver_profile_telefono),
                                        censorPhone(context, profile.telefono),
                                        accentColor
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.LockOpen, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            stringResource(if (isOnline) R.string.caregiver_profile_info_protegida else R.string.caregiver_profile_info_offline),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(60.dp))
                }
            }
        }
    }
}

@Composable
fun ContactItem(icon: ImageVector, label: String, value: String, accentColor: Color) {
    Row(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(36.dp),
            shape = CircleShape,
            color = accentColor.copy(alpha = 0.1f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, modifier = Modifier.size(18.dp), tint = accentColor)
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

private fun censorEmail(context: Context, email: String): String {
    if (email.isBlank()) return context.getString(R.string.caregiver_profile_no_disponible)
    val parts = email.split("@")
    if (parts.size != 2) return "****"
    val name = parts[0]
    val domain = parts[1]
    return if (name.length > 2) {
        name.take(1) + "***" + name.takeLast(1) + "@" + domain
    } else {
        "*@$domain"
    }
}

private fun censorPhone(context: Context, phone: String): String {
    if (phone.isBlank()) return context.getString(R.string.caregiver_profile_no_disponible)
    return if (phone.length > 4) {
        "*******" + phone.takeLast(4)
    } else {
        "********"
    }
}

@Composable
private fun PublicProfileAvatar(photoUrl: String, modifier: Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = CuidaleThemeExtras.customColors.avatarBackground
    ) {
        val placeholder: @Composable () -> Unit = {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Person,
                    contentDescription = null,
                    modifier = Modifier.size(maxWidth * 0.6f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (photoUrl.isBlank() || photoUrl.startsWith("res:")) {
            placeholder()
        } else {
            val context = LocalContext.current
            val request = remember(context, photoUrl) {
                ImageRequest.Builder(context)
                    .data(photoUrl)
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
            }
            SubcomposeAsyncImage(
                model = request,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                loading = { placeholder() },
                error = { placeholder() }
            )
        }
    }
}

@Composable
private fun CaregiverPublicProfile(
    user: UserData,
    ficha: Map<String, Any>?,
    accentColor: Color,
    tareasPlantilla: List<Tarea> = emptyList(),
    showTips: Boolean = true
) {
    val customColors = CuidaleThemeExtras.customColors
    val shadows = CuidaleThemeExtras.shadows
    val textColor = MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    val fechaNacimiento = (ficha?.get("fechaNacimiento") as? String)?.takeIf { it.isNotBlank() } ?: user.fechaNacimiento
    val valorHora = (ficha?.get("valorHoraReferencial") as? Number)?.toInt() ?: user.valorHoraReferencial
    val discapBool = (ficha?.get("discapacidad") as? Boolean) ?: user.discapacidad
    val tipoDiscap = (ficha?.get("tipoDiscapacidad") as? String)?.takeIf { it.isNotBlank() } ?: user.tipoDiscapacidad
    val tiempoDiscap = (ficha?.get("tiempoDiscapacidad") as? String)?.takeIf { it.isNotBlank() } ?: user.tiempoDiscapacidad
    val especialidad = (ficha?.get("especializacion") as? String)?.takeIf { it.isNotBlank() } ?: ""
    val experienciaResumen = (ficha?.get("experiencia") as? String)?.takeIf { it.isNotBlank() } ?: ""
    val comunas = (ficha?.get("comunas") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
    val horarios = (ficha?.get("horarios") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
    val descripcion = (ficha?.get("descripcion") as? String)?.takeIf { it.isNotBlank() } ?: user.descripcion

    val formaciones = fichaFormaciones(ficha).ifEmpty { user.formacionAcademica }
    val experiencias = fichaExperiencias(ficha).ifEmpty { user.experienciasLaborales }
    val referencias = fichaReferencias(ficha).ifEmpty { user.referenciasLaborales }
    val certificados = fichaCertificados(ficha).ifEmpty { user.certificados }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        HardShadowPanel(
            backgroundColor = MaterialTheme.colorScheme.surface,
            shadowColor = shadows.hardShadowPrimary.copy(alpha = 0.12f),
            cornerRadius = 24.dp
        ) {
            Column(Modifier.padding(16.dp)) {
                val quickStats = listOf(
                    Triple(Icons.Default.Cake, stringResource(R.string.caregiver_profile_edad), com.example.cuidaleapp.ui.components.calcularEdad(fechaNacimiento)),
                    Triple(Icons.Default.Place, stringResource(R.string.caregiver_profile_ubicacion), listOf(user.comuna, user.region).filter { it.isNotBlank() }.joinToString(", ").ifEmpty { stringResource(R.string.caregiver_profile_no_especificada) }),
                    Triple(Icons.Default.AttachMoney, stringResource(R.string.caregiver_profile_valor_hora), if (valorHora > 0) stringResource(R.string.caregiver_view_valor_hora_formato, formatoMiles(valorHora)) else stringResource(R.string.caregiver_profile_a_convenir)),
                    Triple(Icons.Default.Accessibility, stringResource(R.string.caregiver_profile_discapacidad), if (discapBool) (if (tiempoDiscap.isNotBlank()) stringResource(R.string.caregiver_view_discapacidad_detalle, tipoDiscap, tiempoDiscap) else tipoDiscap) else stringResource(R.string.caregiver_profile_no_declara))
                )
                quickStats.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { (icon, label, value) ->
                            QuickStatCard(
                                icon = icon,
                                label = label,
                                value = value,
                                accentColor = accentColor,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                }

                val highlights = buildList {
                    if (especialidad.isNotBlank()) add(Triple(Icons.Default.School, stringResource(R.string.caregiver_view_especialidad), especialidad))
                    when {
                        experienciaResumen.isNotBlank() -> add(Triple(Icons.Default.History, stringResource(R.string.caregiver_view_experiencia), experienciaResumen))
                        experiencias.isNotEmpty() -> add(Triple(Icons.Default.History, stringResource(R.string.caregiver_view_experiencia), "${experiencias.size} ${if (experiencias.size == 1) stringResource(R.string.caregiver_view_experiencia_registrada) else stringResource(R.string.caregiver_view_experiencias_registradas)}"))
                    }
                    if (comunas.isNotEmpty()) add(Triple(Icons.Default.Place, stringResource(R.string.caregiver_view_trabaja_en), comunas.joinToString(", ")))
                    if (horarios.isNotEmpty()) add(Triple(Icons.Default.Schedule, stringResource(R.string.caregiver_view_disponibilidad), horarios.joinToString(", ")))
                }
                if (highlights.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    highlights.forEach { (icon, label, value) ->
                        HighlightRow(icon = icon, label = label, value = value, accentColor = accentColor)
                    }
                }
                if (valorHora > 0) {
                    Spacer(Modifier.height(10.dp))
                    Surface(color = accentColor.copy(alpha = 0.06f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, null, modifier = Modifier.size(16.dp), tint = accentColor)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.caregiver_profile_valor_referencial),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (showTips && user.fotoUrl.isNullOrBlank()) {
            com.example.cuidaleapp.ui.components.ConsejoFotoPerfil()
        }

        InfoSection(stringResource(R.string.caregiver_profile_acerca_de_titulo)) {
            Text(
                if (descripcion.isNotBlank()) descripcion else stringResource(R.string.caregiver_profile_sin_descripcion),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Los datos de contacto del cuidador nunca se muestran en el perfil público:
        // la comunicación ocurre exclusivamente por el chat interno de la app.

        com.example.cuidaleapp.ui.components.FormacionAcademicaSection(formaciones)
        com.example.cuidaleapp.ui.components.ExperienciasLaboralesSection(experiencias)
        com.example.cuidaleapp.ui.components.CertificadosSection(certificados)
        com.example.cuidaleapp.ui.components.ReferenciasLaboralesSection(referencias)

        if (tareasPlantilla.isNotEmpty()) {
            HardShadowPanel(backgroundColor = MaterialTheme.colorScheme.surface, shadowColor = shadows.hardShadowPrimary.copy(alpha = 0.1f)) {
                Column(Modifier.padding(16.dp)) {
                    SectionTitle(stringResource(R.string.caregiver_view_regimen_tareas), accentColor)
                    Spacer(Modifier.height(10.dp))
                    tareasPlantilla.forEach { tarea ->
                        TaskItemCardInView(
                            tarea = tarea,
                            accentColor = accentColor,
                            textColor = textColor,
                            secondaryTextColor = secondaryTextColor
                        )
                    }
                }
            }
        }

        if (user.rol == "cuidador") {
            com.example.cuidaleapp.ui.components.ResenasPublicas(user.uid)
        }
    }
}

@Composable
private fun QuickStatCard(
    icon: ImageVector,
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = accentColor.copy(alpha = 0.07f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, modifier = Modifier.size(15.dp), tint = accentColor)
                Spacer(Modifier.width(6.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(5.dp))
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun HighlightRow(
    icon: ImageVector,
    label: String,
    value: String,
    accentColor: Color
) {
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = accentColor.copy(alpha = 0.05f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, modifier = Modifier.size(17.dp), tint = accentColor)
            Spacer(Modifier.width(10.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = secondaryTextColor,
                modifier = Modifier.weight(0.4f)
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.6f)
            )
        }
    }
}

private fun fichaFormaciones(ficha: Map<String, Any>?): List<FormacionAcademica> =
    (ficha?.get("formacionAcademica") as? List<*>)?.mapNotNull { item ->
        (item as? Map<*, *>)?.let { m ->
            FormacionAcademica(
                titulo = m["titulo"] as? String ?: "",
                institucion = m["institucion"] as? String ?: "",
                anioInicio = m["anioInicio"] as? String ?: "",
                anioFin = m["anioFin"] as? String ?: ""
            )
        }
    } ?: emptyList()

private fun fichaExperiencias(ficha: Map<String, Any>?): List<ExperienciaLaboral> =
    (ficha?.get("experienciasLaborales") as? List<*>)?.mapNotNull { item ->
        (item as? Map<*, *>)?.let { m ->
            ExperienciaLaboral(
                cargo = m["cargo"] as? String ?: "",
                empresa = m["empresa"] as? String ?: "",
                desde = m["desde"] as? String ?: "",
                hasta = m["hasta"] as? String ?: "",
                tiempoExperiencia = m["tiempoExperiencia"] as? String ?: "",
                descripcion = m["descripcion"] as? String ?: ""
            )
        }
    } ?: emptyList()

private fun fichaReferencias(ficha: Map<String, Any>?): List<ReferenciaLaboral> =
    (ficha?.get("referenciasLaborales") as? List<*>)?.mapNotNull { item ->
        (item as? Map<*, *>)?.let { m ->
            ReferenciaLaboral(
                nombre = m["nombre"] as? String ?: "",
                empresa = m["empresa"] as? String ?: "",
                telefono = m["telefono"] as? String ?: "",
                cargo = m["cargo"] as? String ?: "",
                detalle = m["detalle"] as? String ?: ""
            )
        }
    } ?: emptyList()

private fun fichaCertificados(ficha: Map<String, Any>?): List<Certificado> =
    (ficha?.get("certificados") as? List<*>)?.mapNotNull { item ->
        (item as? Map<*, *>)?.let { m ->
            Certificado(
                nombre = m["nombre"] as? String ?: "",
                tipoArchivo = m["tipoArchivo"] as? String ?: "",
                urlArchivo = m["urlArchivo"] as? String ?: "",
                storagePath = m["storagePath"] as? String ?: "",
                fechaSubida = m["fechaSubida"] as? com.google.firebase.Timestamp,
                estadoValidacion = m["estadoValidacion"] as? String ?: "pendiente"
            )
        }
    } ?: emptyList()


@Composable
private fun SectionTitle(text: String, accent: Color) {
    Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = accent)
}

@Composable
private fun InfoSection(title: String, content: @Composable () -> Unit) {
    val customColors = CuidaleThemeExtras.customColors
    HardShadowPanel(backgroundColor = MaterialTheme.colorScheme.surface, shadowColor = CuidaleThemeExtras.shadows.hardShadowPrimary.copy(alpha = 0.1f)) {
        Column(Modifier.padding(16.dp)) {
            SectionTitle(title, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
