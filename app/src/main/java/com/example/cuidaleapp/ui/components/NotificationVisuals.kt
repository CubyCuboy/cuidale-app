package com.example.cuidaleapp.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras

internal enum class GrupoNotificacion(val titulo: String) {
    MENSAJES("Mensajes"), PAGOS("Pagos"), TURNOS("Turnos y tareas"), ACTIVIDAD("Actividad")
}

private enum class TonoNotificacion { PRINCIPAL, EXITO, ATENCION, ERROR }

internal data class EstiloNotificacion(val grupo: GrupoNotificacion, val icono: ImageVector, val color: Color)

internal fun grupoNotificacion(tipo: String): GrupoNotificacion = when {
    tipo == "nuevo_mensaje" -> GrupoNotificacion.MENSAJES
    tipo.startsWith("pago_") || tipo.startsWith("recarga_") || tipo.startsWith("retiro_") ||
        tipo.startsWith("cobro_") || tipo.startsWith("disputa_") -> GrupoNotificacion.PAGOS
    tipo.startsWith("turno_") || tipo.startsWith("tarea_") || tipo == "recordatorio_tarea" ||
        tipo.startsWith("horario_") -> GrupoNotificacion.TURNOS
    else -> GrupoNotificacion.ACTIVIDAD
}

@Composable
internal fun estiloNotificacion(tipo: String): EstiloNotificacion {
    val (icono, tono) = when (tipo) {
        "nuevo_mensaje" -> Icons.AutoMirrored.Filled.Chat to TonoNotificacion.PRINCIPAL
        "cobro_recibido", "cobro_con_cambios" -> Icons.AutoMirrored.Filled.ReceiptLong to TonoNotificacion.PRINCIPAL
        "cobro_cambios_aceptados" -> Icons.Default.CheckCircle to TonoNotificacion.EXITO
        "cobro_rechazado" -> Icons.Default.Cancel to TonoNotificacion.ERROR
        "pago_enviado" -> Icons.AutoMirrored.Filled.Send to TonoNotificacion.EXITO
        "pago_recibido", "pago_realizado" -> Icons.Default.Paid to TonoNotificacion.EXITO
        "pago_pendiente" -> Icons.Default.PendingActions to TonoNotificacion.ATENCION
        "pago_saldo_insuficiente", "pago_error", "pago_rechazado" -> Icons.Default.ErrorOutline to TonoNotificacion.ERROR
        "recarga_aprobada", "recarga_recibida" -> Icons.Default.AddCard to TonoNotificacion.EXITO
        "recarga_rechazada", "recarga_error" -> Icons.Default.CreditCardOff to TonoNotificacion.ERROR
        "retiro_aprobado" -> Icons.Default.NorthEast to TonoNotificacion.EXITO
        "retiro_pendiente" -> Icons.Default.Schedule to TonoNotificacion.ATENCION
        "retiro_rechazado", "retiro_error" -> Icons.Default.MoneyOff to TonoNotificacion.ERROR
        "disputa_abierta" -> Icons.Default.Gavel to TonoNotificacion.ATENCION
        "disputa_aceptada" -> Icons.Default.Handshake to TonoNotificacion.EXITO
        "disputa_rechazada" -> Icons.Default.ReportProblem to TonoNotificacion.ERROR
        "disputa_retirada" -> Icons.AutoMirrored.Filled.Undo to TonoNotificacion.PRINCIPAL
        "horario_contrato" -> Icons.Default.CalendarMonth to TonoNotificacion.PRINCIPAL
        "turno_iniciado" -> Icons.Default.PlayCircleOutline to TonoNotificacion.PRINCIPAL
        "turno_finalizado", "servicio_finalizado" -> Icons.Default.Flag to TonoNotificacion.EXITO
        "recordatorio_tarea" -> Icons.Default.Alarm to TonoNotificacion.PRINCIPAL
        "tarea_atrasada" -> Icons.Default.PriorityHigh to TonoNotificacion.ERROR
        "tarea_finalizada" -> Icons.Default.TaskAlt to TonoNotificacion.EXITO
        "tarea_postergada" -> Icons.Default.Update to TonoNotificacion.ATENCION
        "solicitud_vinculo", "vinculo_aceptado", "nuevo_usuario", "nuevo_usuario_zona" ->
            Icons.Default.PersonAdd to TonoNotificacion.PRINCIPAL
        "postulacion_recibida", "postulacion_aceptada", "solicitud_dirigida", "solicitud_dirigida_negociacion" ->
            Icons.AutoMirrored.Filled.Assignment to TonoNotificacion.PRINCIPAL
        "configuracion_cuenta", "verificacion_cuenta" -> Icons.Default.Security to TonoNotificacion.PRINCIPAL
        "nueva_calificacion" -> Icons.Default.Star to TonoNotificacion.ATENCION
        else -> Icons.Default.Notifications to TonoNotificacion.PRINCIPAL
    }
    val color = when (tono) {
        TonoNotificacion.PRINCIPAL -> MaterialTheme.colorScheme.primary
        TonoNotificacion.EXITO -> CuidaleThemeExtras.customColors.successStrong
        TonoNotificacion.ATENCION -> CuidaleThemeExtras.customColors.warning
        TonoNotificacion.ERROR -> MaterialTheme.colorScheme.error
    }
    return EstiloNotificacion(grupoNotificacion(tipo), icono, color)
}
