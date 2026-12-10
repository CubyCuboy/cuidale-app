package com.example.cuidaleapp.utils

import android.content.Context
import com.example.cuidaleapp.R

data class NotificationContent(
    val title: String,
    val body: String,
    val targetScreen: String
)

object NotificationTemplates {

    fun resolve(
        context: Context,
        tipo: String,
        data: Map<String, String> = emptyMap(),
        notificationTitle: String? = null,
        notificationBody: String? = null
    ): NotificationContent {
        val explicitTitle = notificationTitle ?: data["title"] ?: data["titulo"]
        val explicitBody = notificationBody ?: data["text"] ?: data["body"] ?: data["texto"]

        val fallback = when (tipo) {
            "nuevo_mensaje" -> Triple(
                context.getString(R.string.notification_chat),
                context.getString(R.string.notification_chat_body),
                "CHAT_DETAIL"
            )
            "solicitud_vinculo" -> Triple(
                context.getString(R.string.notification_request),
                context.getString(R.string.notification_request_body),
                "NOTIFICATIONS"
            )
            "vinculo_aceptado" -> Triple(
                context.getString(R.string.notification_accept),
                context.getString(R.string.notification_accept_body),
                "CHATS"
            )
            "postulacion_recibida" -> Triple(
                "Nueva Postulación Recibida",
                "Un cuidador se ha postulado a tu solicitud de servicio.",
                "NOTIFICATIONS"
            )
            "postulacion_aceptada" -> Triple(
                "¡Postulación Aceptada!",
                "Tu postulación de cuidado fue aceptada.",
                "SOLICITUDES"
            )
            "solicitud_dirigida" -> Triple(
                "Solicitud de servicio dirigida",
                "Un representante te envió una solicitud de servicio.",
                "SOLICITUDES"
            )
            "solicitud_dirigida_negociacion" -> Triple(
                "Solicitud de servicio en negociación",
                "Un representante te envió una propuesta de valor por hora. Revísala en el chat.",
                "SOLICITUDES"
            )
            "servicio_finalizado" -> Triple(
                "Servicio Finalizado",
                "El servicio de cuidado ha sido finalizado.",
                "SOLICITUDES"
            )
            "recordatorio_tarea" -> Triple(
                "Recordatorio de Tarea",
                "Tienes una tarea próxima a realizar.",
                "TAREAS"
            )
            "tarea_atrasada" -> Triple(
                "Tarea Atrasada",
                "Una tarea del servicio está atrasada.",
                "SOLICITUDES"
            )
            "tarea_finalizada" -> Triple(
                "Tarea Finalizada",
                "Se ha completado una tarea del servicio.",
                "SOLICITUDES"
            )
            "tarea_postergada" -> Triple(
                "Tarea Postergada",
                "Se ha postergado una tarea del servicio.",
                "SOLICITUDES"
            )
            "turno_finalizado" -> Triple(
                "Turno Finalizado",
                "El cuidador ha completado el turno de hoy.",
                if (data["cobroId"].isNullOrBlank()) "TURNO_CONTRATO" else "COBRO_DETALLE"
            )
            "turno_iniciado" -> Triple("Turno iniciado", "El cuidador registró su entrada.", "TURNO_CONTRATO")
            "horario_contrato" -> Triple("Horario del contrato", "Revisa los turnos del contrato.", "TURNO_CONTRATO")
            "modificacion_horario_propuesta" -> Triple(
                "Cambio de horario propuesto",
                "Hay una nueva solicitud de modificación de horario con motivo registrado.",
                "CAMBIOS_HORARIO"
            )
            "modificacion_horario_respuesta" -> Triple(
                "Respuesta a cambio de horario",
                "Tu solicitud de modificación de horario fue respondida.",
                "CAMBIOS_HORARIO"
            )
            "feriado_configurado" -> Triple(
                "Configuración de feriado",
                "El representante definió la atención para un próximo día feriado.",
                "SOLICITUDES"
            )
            "configuracion_cuenta" -> Triple(
                "Gestión de Cuenta",
                "Se realizó una actualización en la configuración de tu cuenta.",
                "NOTIFICATIONS"
            )
            "nuevo_usuario_zona" -> Triple(
                "Nuevo usuario en tu zona",
                "Se ha registrado un nuevo usuario cerca de ti.",
                "OTHER_FICHA"
            )
            "cobro_recibido" -> Triple("Cobro recibido", "Tienes un cobro para revisar.", "COBRO_DETALLE")
            "cobro_con_cambios" -> Triple("Cambios en el cobro", "Hay cambios pendientes de revisión.", "COBRO_DETALLE")
            "cobro_cambios_aceptados" -> Triple("Cambios aceptados", "El cobro está listo para pagar.", "COBRO_DETALLE")
            "cobro_rechazado" -> Triple("Cobro rechazado", "Abre el cobro para revisar el estado.", "COBRO_DETALLE")
            "pago_enviado" -> Triple("Pago enviado", "El pago salió de tu billetera.", "COBRO_DETALLE")
            "pago_recibido", "pago_realizado" -> Triple("Pago realizado", "El pago se completó.", "COBRO_DETALLE")
            "pago_pendiente" -> Triple("Pago pendiente", "El pago todavía no se ha completado.", "COBRO_DETALLE")
            "pago_saldo_insuficiente" -> Triple("Saldo insuficiente", "Recarga tu billetera para pagar.", "BILLETERA")
            "pago_error", "pago_rechazado" -> Triple("Error de pago", "Revisa el estado del pago.", "COBRO_DETALLE")
            "recarga_aprobada", "recarga_recibida" -> Triple("Recarga aprobada", "El saldo se abonó a tu billetera.", "BILLETERA")
            "recarga_rechazada", "recarga_error" -> Triple("Recarga rechazada", "No se abonó saldo a tu billetera.", "BILLETERA")
            "retiro_aprobado" -> Triple("Retiro aprobado", "El retiro se acreditó en la cuenta de destino.", "BILLETERA")
            "retiro_pendiente" -> Triple("Retiro pendiente", "Mercado Pago aún está procesando el retiro.", "BILLETERA")
            "retiro_rechazado", "retiro_error" -> Triple("Retiro rechazado", "Revisa el movimiento en tu billetera.", "BILLETERA")
            "disputa_abierta" -> Triple("Disputa abierta", "Hay una propuesta de rebaja para revisar.", "COBRO_DETALLE")
            "disputa_aceptada" -> Triple("Rebaja aceptada", "El representante puede pagar el monto acordado.", "COBRO_DETALLE")
            "disputa_rechazada" -> Triple("Rebaja rechazada", "El cobro sigue en revisión.", "COBRO_DETALLE")
            "disputa_retirada" -> Triple("Disputa retirada", "El monto base del turno vuelve a estar disponible.", "COBRO_DETALLE")
            "nueva_calificacion" -> Triple(
                "Nueva calificación",
                "Te han dejado una nueva calificación.",
                "PROFILE_CALIFICACIONES"
            )
            else -> Triple(
                context.getString(R.string.notification_generic),
                context.getString(R.string.notification_generic_body),
                "MAIN"
            )
        }

        return NotificationContent(
            title = explicitTitle ?: fallback.first,
            body = explicitBody ?: fallback.second,
            targetScreen = fallback.third
        )
    }

    fun isGeneric(title: String, body: String): Boolean {
        return title.contains("CuidaleApp") &&
            (body.contains("nueva actualización") || body.isBlank())
    }
}
