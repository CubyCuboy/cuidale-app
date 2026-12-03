package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.MovimientoBilletera
import com.example.cuidaleapp.ui.components.CuidaleEmptyState
import com.example.cuidaleapp.ui.components.TransferenciaCard
import com.example.cuidaleapp.viewmodel.BilleteraViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.launch

private enum class FiltroTransferencia(
    val clave: String,
    val etiquetaRes: Int,
    val icono: ImageVector
) {
    TODAS("todas", R.string.transferencias_filtro_todas, Icons.Default.History),
    RECARGAS("recarga", R.string.transferencias_filtro_recargas, Icons.Default.AddCircle),
    PAGOS("pago", R.string.transferencias_filtro_pagos, Icons.AutoMirrored.Filled.Send),
    RETIROS("retiro", R.string.transferencias_filtro_retiros, Icons.Default.ArrowUpward)
}

/**
 * Historial de transferencias con filtros por tipo y agrupación por fecha.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferenciasScreen(
    viewModel: BilleteraViewModel,
    esCuidador: Boolean,
    onNavigateBack: () -> Unit
) {
    val transferencias by viewModel.transferencias.collectAsState()
    val filtros = remember(esCuidador) {
        FiltroTransferencia.entries.filterNot { esCuidador && it == FiltroTransferencia.RECARGAS }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.transferencias_titulo), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back))
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            key(esCuidador) {
                val pagerState = rememberPagerState { filtros.size }
                val scope = rememberCoroutineScope()

                PrimaryScrollableTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    containerColor = MaterialTheme.colorScheme.background,
                    edgePadding = 12.dp
                ) {
                    filtros.forEachIndexed { index, filtro ->
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                            text = {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(filtro.icono, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(stringResource(filtro.etiquetaRes))
                                }
                            }
                        )
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    key = { filtros[it].clave }
                ) { page ->
                    val filtro = filtros[page]
                    val agrupadas = remember(transferencias, filtro) {
                        val filtradas = if (filtro == FiltroTransferencia.TODAS) transferencias
                        else transferencias.filter { it.tipoMovimiento == filtro.clave }
                        filtradas.groupBy(::claveFecha)
                    }

                    if (agrupadas.isEmpty()) {
                        Box(
                            Modifier.fillMaxSize().padding(horizontal = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CuidaleEmptyState(stringResource(R.string.transferencias_vacias), "", filtro.icono)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            agrupadas.forEach { (titulo, lista) ->
                                item(key = "grupo_$titulo") {
                                    Text(
                                        text = titulo,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                                    )
                                }
                                items(lista, key = { it.id.ifBlank { it.hashCode().toString() } }) { mov ->
                                    TransferenciaCard(mov)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun claveFecha(mov: MovimientoBilletera): String {
    val fecha = mov.timestamp?.toDate() ?: return "Sin fecha"
    val hoy = Calendar.getInstance()
    val dia = Calendar.getInstance().apply { time = fecha }
    if (hoy.get(Calendar.YEAR) == dia.get(Calendar.YEAR) &&
        hoy.get(Calendar.DAY_OF_YEAR) == dia.get(Calendar.DAY_OF_YEAR)
    ) {
        return "Hoy"
    }
    val ayer = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (ayer.get(Calendar.YEAR) == dia.get(Calendar.YEAR) &&
        ayer.get(Calendar.DAY_OF_YEAR) == dia.get(Calendar.DAY_OF_YEAR)
    ) {
        return "Ayer"
    }
    return SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(fecha)
}
