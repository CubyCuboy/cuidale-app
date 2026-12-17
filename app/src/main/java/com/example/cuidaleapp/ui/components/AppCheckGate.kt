package com.example.cuidaleapp.ui.components

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cuidaleapp.R
import com.example.cuidaleapp.ui.theme.CuidaleAppTheme
import com.example.cuidaleapp.ui.theme.ThemeManager
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

private enum class VerificacionApp { COMPROBANDO, VERIFICADA, SIN_CONEXION, RECHAZADA }

internal fun ComponentActivity.setVerifiedContent(content: @Composable () -> Unit) {
    ThemeManager.ensureInit(applicationContext)
    setContent {
        val modoOscuro by ThemeManager.isDarkMode.collectAsState()
        var verificacion by remember { mutableStateOf(VerificacionApp.COMPROBANDO) }
        var mensajeErrorDetallado by remember { mutableStateOf<String?>(null) }
        var intento by remember { mutableIntStateOf(0) }
        var mostrarDetalles by remember { mutableStateOf(false) }

        LaunchedEffect(intento) {
            verificacion = VerificacionApp.COMPROBANDO
            mensajeErrorDetallado = null
            try {
                val token = withTimeout(20_000) {
                    FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
                }
                if (token.token.isNotBlank()) {
                    verificacion = VerificacionApp.VERIFICADA
                } else {
                    verificacion = VerificacionApp.RECHAZADA
                    mensajeErrorDetallado = "El servicio de App Check devolvió un token de atestación vacío."
                }
            } catch (_: TimeoutCancellationException) {
                verificacion = VerificacionApp.SIN_CONEXION
                mensajeErrorDetallado = "La verificación excedió el tiempo límite (20 s). Revisa tu conexión a internet."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val esRed = generateSequence<Throwable>(error) { it.cause }
                    .any { it is FirebaseNetworkException }
                verificacion = if (esRed) VerificacionApp.SIN_CONEXION else VerificacionApp.RECHAZADA

                val causantes = generateSequence<Throwable>(error) { it.cause }
                    .mapNotNull { it.localizedMessage }
                    .joinToString(" → ")
                mensajeErrorDetallado = if (causantes.isNotBlank()) causantes else error.localizedMessage ?: error.toString()
            }
        }

        when (verificacion) {
            VerificacionApp.VERIFICADA -> content()
            VerificacionApp.COMPROBANDO -> CuidaleAppTheme(darkTheme = modoOscuro) {
                CuidaleWelcomeLoading()
            }
            VerificacionApp.SIN_CONEXION, VerificacionApp.RECHAZADA -> CuidaleAppTheme(darkTheme = modoOscuro) {
                val sinConexion = verificacion == VerificacionApp.SIN_CONEXION
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(
                        Modifier
                            .safeDrawingPadding()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        ) {
                            Icon(
                                imageVector = if (sinConexion) Icons.Default.Info else Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (sinConexion) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(56.dp)
                            )

                            Text(
                                stringResource(if (sinConexion) R.string.app_check_unavailable else R.string.app_check_invalid),
                                style = MaterialTheme.typography.headlineSmall,
                                textAlign = TextAlign.Center
                            )

                            Text(
                                stringResource(if (sinConexion) R.string.app_check_unavailable_detail else R.string.app_check_invalid_detail),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodyMedium
                            )

                            mensajeErrorDetallado?.let { detalle ->
                                TextButton(onClick = { mostrarDetalles = !mostrarDetalles }) {
                                    Text(if (mostrarDetalles) "Ocultar detalles de error" else "Ver detalles de error")
                                }

                                AnimatedVisibility(visible = mostrarDetalles) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = detalle,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    verificacion = VerificacionApp.COMPROBANDO
                                    intento++
                                },
                                modifier = Modifier.fillMaxWidth(0.8f)
                            ) {
                                Text(stringResource(R.string.app_check_retry))
                            }
                        }
                    }
                }
            }
        }
    }
}
