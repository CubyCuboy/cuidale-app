package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.PostulacionCuidado
import com.example.cuidaleapp.ui.components.HardShadowPanel
import com.example.cuidaleapp.ui.components.CuidaleStatusBadge
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.viewmodel.SolicitudViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostulacionesScreen(
    solicitudId: String,
    viewModel: SolicitudViewModel,
    onNavigateBack: () -> Unit,
    onViewCaregiver: (String) -> Unit
) {
    val postulacionesMap by viewModel.postulacionesRecibidas.collectAsState()
    val list = postulacionesMap[solicitudId] ?: emptyList()
    val misSolicitudes by viewModel.misSolicitudes.collectAsState()
    val solicitud = misSolicitudes.find { it.id == solicitudId }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.postulaciones_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).padding(horizontal = 16.dp)) {
            if (list.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.postulaciones_empty))
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list) { p ->
                        PostulacionItem(
                            postulacion = p,
                            onReject = { viewModel.rechazarPostulacion(p) },
                            onAccept = { 
                                if (solicitud != null) {
                                    viewModel.aceptarCuidador(solicitud, p, onNavigateBack)
                                }
                            },
                            onViewInfo = { onViewCaregiver(p.cuidadorUid) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PostulacionItem(
    postulacion: PostulacionCuidado,
    onReject: () -> Unit,
    onAccept: () -> Unit,
    onViewInfo: () -> Unit
) {
    HardShadowPanel(
        backgroundColor = MaterialTheme.colorScheme.surface,
        shadowColor = Color.Black.copy(alpha = 0.05f)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).border(1.5.dp, CuidaleThemeExtras.brand, CircleShape)) {
                    if (postulacion.cuidadorFoto.isNotEmpty()) {
                        AsyncImage(model = postulacion.cuidadorFoto, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Icon(Icons.Default.Person, stringResource(R.string.postulaciones_avatar_cuidador), modifier = Modifier.align(Alignment.Center), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(postulacion.cuidadorNombre, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (postulacion.estado == "pendiente") {
                    CuidaleStatusBadge(
                        stringResource(R.string.solicitudes_estado_pendiente),
                        CuidaleThemeExtras.customColors.warning,
                        CuidaleThemeExtras.customColors.warningContainer
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onViewInfo,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.solicitudes_ver_perfil), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onAccept,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Text(stringResource(R.string.action_accept), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.solicitudes_rechazar), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
