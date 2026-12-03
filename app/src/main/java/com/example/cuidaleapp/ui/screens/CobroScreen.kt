package com.example.cuidaleapp.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.R
import com.example.cuidaleapp.utils.MontoUtils
import com.example.cuidaleapp.utils.FirebaseFunctionsApi
import com.example.cuidaleapp.viewmodel.BilleteraViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CobroScreen(
    cobroId: String,
    viewModel: BilleteraViewModel,
    onNavigateBack: () -> Unit,
) {
    LaunchedEffect(cobroId) { viewModel.observarCobro(cobroId) }
    DisposableEffect(Unit) {
        onDispose { viewModel.detenerObservacionCobro() }
    }

    val cobro by viewModel.cobroDetalle.collectAsState()
    val uid = FirebaseAuth.getInstance().currentUser?.uid
    val scope = rememberCoroutineScope()
    var procesando by remember(cobroId) { mutableStateOf(false) }
    var error by remember(cobroId) { mutableStateOf("") }
    var confirmarPago by remember(cobroId) { mutableStateOf(false) }
    var cotizacion by remember(cobroId) { mutableStateOf<Pair<Long, Int>?>(null) }
    var proponer by remember(cobroId) { mutableStateOf(false) }
    var motivo by remember(cobroId) { mutableStateOf("") }
    var rebaja by remember(cobroId) { mutableStateOf("") }

    fun ejecutar(accion: suspend () -> Unit) {
        if (procesando) return
        procesando = true
        error = ""
        scope.launch {
            try {
                accion()
            } catch (e: FirebaseFunctionsException) {
                error = e.message ?: "No se pudo completar la operación."
            } finally {
                procesando = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.cobro_titulo), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            val actual = cobro
            if (actual == null) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.cobro_no_encontrado), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(textoEstadoCobro(actual.estado), style = MaterialTheme.typography.labelLarge)
                            Text(
                                MontoUtils.formatClp(actual.monto),
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.cobro_resumen_turno),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            FilaCobro(stringResource(R.string.cobro_paciente), actual.nombrePaciente)
                            FilaCobro(stringResource(R.string.cobro_cuidador), actual.cuidadorNombre)
                            FilaCobro(stringResource(R.string.cobro_horas), MontoUtils.formatHoras(actual.horas))
                            FilaCobro(stringResource(R.string.cobro_tarifa), MontoUtils.formatClp(actual.tarifaHora))
                            if (actual.comentario.isNotBlank()) {
                                FilaCobro(stringResource(R.string.cobro_comentario_opcional), actual.comentario)
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    val revision = actual.revisionTurno
                    val disputa = actual.disputa
                    val esRepresentante = uid == actual.representanteUid
                    val puedePagar = esRepresentante && actual.estado in listOf("pendiente", "pendiente_confirmacion_rep", "acordado")

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        revision?.let {
                            FilaCobro("Monto base", MontoUtils.formatClp(it.montoBase))
                            Text("Tiempo registrado: ${it.minutosTrabajados / 60} h ${it.minutosTrabajados % 60} min")
                            Text(if (it.faltas.isEmpty()) "Sin faltas registradas" else "Faltas registradas")
                            it.faltas.forEach { falta -> Text("• $falta") }
                        }
                        if (disputa != null && disputa.estado != "retirada") {
                            Text("Propuesta de rebaja: ${MontoUtils.formatClp(disputa.rebaja)}")
                            Text(disputa.motivo)
                            if (disputa.estado == "rechazada") Text("El cuidador rechazó la propuesta.")
                        }
                        if (puedePagar) {
                            if (actual.grupoPago.isNotBlank()) {
                                val frecuencia = when (actual.frecuenciaPago) {
                                    "dia" -> "diario"
                                    "semana" -> "semanal"
                                    else -> "mensual"
                                }
                                Text("Pago $frecuencia. Disponible desde ${actual.periodoHasta}.")
                            }
                            Button(onClick = {
                                if (actual.grupoPago.isNotBlank()) ejecutar {
                                    cotizacion = FirebaseFunctionsApi.cotizarPeriodo(actual.id)
                                    confirmarPago = true
                                } else {
                                    cotizacion = actual.monto to 1
                                    confirmarPago = true
                                }
                            }, enabled = !procesando) {
                                Text(if (actual.grupoPago.isNotBlank()) "Revisar pago del período" else "Pagar ${MontoUtils.formatClp(actual.monto)}")
                            }
                        }
                        if (esRepresentante && actual.estado == "pendiente_confirmacion_rep" && revision?.faltas?.isNotEmpty() == true) {
                            OutlinedButton(onClick = {
                                rebaja = revision.rebajaMaxima.toString()
                                motivo = ""
                                proponer = true
                            }, enabled = !procesando) { Text("Abrir disputa") }
                        }
                        if (actual.estado == "en_disputa" && esRepresentante && disputa != null) {
                            OutlinedButton(
                                enabled = !procesando,
                                onClick = { ejecutar { FirebaseFunctionsApi.gestionarDisputa(actual.id, "retirar", disputaId = disputa.id) } }
                            ) { Text("Retirar propuesta y mantener monto base") }
                        } else if (actual.estado == "en_disputa" && uid == actual.cuidadorUid && disputa?.estado == "propuesta") {
                            Button(enabled = !procesando, onClick = {
                                ejecutar { FirebaseFunctionsApi.gestionarDisputa(actual.id, "responder", acepta = true, disputaId = disputa.id) }
                            }) { Text("Aceptar rebaja") }
                            OutlinedButton(enabled = !procesando, onClick = {
                                ejecutar { FirebaseFunctionsApi.gestionarDisputa(actual.id, "responder", disputaId = disputa.id) }
                            }) { Text("Rechazar rebaja") }
                        }
                        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    }

                    val pagoConfirmado = cotizacion
                    if (confirmarPago && puedePagar && pagoConfirmado != null) AlertDialog(
                        onDismissRequest = { confirmarPago = false },
                        title = { Text("Confirmar pago") },
                        text = { Text("Se transferirán ${MontoUtils.formatClp(pagoConfirmado.first)} de tu billetera a ${actual.cuidadorNombre.ifBlank { "tu cuidador" }} por ${pagoConfirmado.second} turno(s).") },
                        confirmButton = {
                            Button(onClick = {
                                confirmarPago = false
                                ejecutar { FirebaseFunctionsApi.pagarCobro(actual.id, pagoConfirmado.first).getOrThrow() }
                            }) { Text("Pagar") }
                        },
                        dismissButton = { TextButton(onClick = { confirmarPago = false }) { Text("Cancelar") } }
                    )

                    if (proponer && revision != null && actual.estado == "pendiente_confirmacion_rep") AlertDialog(
                        onDismissRequest = { proponer = false },
                        title = { Text("Proponer una rebaja") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("El cuidador debe aceptar la propuesta. Tareas con faltas: ${revision.tareasConFaltas} de ${revision.totalTareas}. Rebaja máxima: ${MontoUtils.formatClp(revision.rebajaMaxima)}.")
                                if (revision.rebajaAtraso > 0) {
                                    Text("El máximo incluye ${MontoUtils.formatClp(revision.rebajaAtraso)} por atraso que todavía no redujo el monto base.")
                                }
                                OutlinedTextField(value = motivo, onValueChange = { motivo = it.take(300) }, label = { Text("Motivo") })
                                OutlinedTextField(value = rebaja, onValueChange = { rebaja = it.filter(Char::isDigit).take(12) }, label = { Text("Rebaja en pesos") })
                            }
                        },
                        confirmButton = {
                            val montoRebaja = rebaja.toLongOrNull()
                            Button(
                                enabled = motivo.isNotBlank() && montoRebaja != null && montoRebaja in 0L..revision.rebajaMaxima,
                                onClick = {
                                    proponer = false
                                    ejecutar { FirebaseFunctionsApi.gestionarDisputa(actual.id, "proponer", motivo.trim(), montoRebaja ?: 0L) }
                                }
                            ) { Text("Enviar propuesta") }
                        },
                        dismissButton = { TextButton(onClick = { proponer = false }) { Text("Cancelar") } }
                    )
                    Spacer(Modifier.height(16.dp))

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = avisoEstadoCobro(actual.estado),
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(48.dp))
                }
            }
        }
    }
}

@Composable
private fun FilaCobro(label: String, valor: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun avisoEstadoCobro(estado: String): String = when (estado) {
    "pendiente_confirmacion_rep" -> "El representante debe confirmar este cobro."
    "pendiente_confirmacion_cui" -> "El cuidador debe confirmar este cobro."
    "pendiente" -> "El pago está pendiente."
    "acordado" -> "La rebaja fue aceptada. El representante puede pagar el monto acordado."
    "en_disputa", "en_conflicto" -> "El pago está en revisión."
    "pagado" -> "Este turno ya fue pagado."
    "rechazado" -> "Este cobro fue rechazado."
    else -> "Estado desconocido."
}
