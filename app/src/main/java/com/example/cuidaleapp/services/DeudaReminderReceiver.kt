package com.example.cuidaleapp.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.cuidaleapp.utils.NotificationHelper

class DeudaReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = context.getSharedPreferences("cuidale_deuda_prefs", Context.MODE_PRIVATE)
        val deuda = prefs.getLong("deuda_pendiente_monto", 0L)
        val activa = prefs.getBoolean("deuda_pendiente_activa", false)

        if (activa && deuda > 0L) {
            val montoFmt = java.text.NumberFormat.getCurrencyInstance(java.util.Locale.forLanguageTag("es-CL")).format(deuda)
            NotificationHelper.showNotification(
                context,
                "Deuda pendiente de contrato",
                "Tienes un saldo pendiente por saldar de $montoFmt. Ingresa a tu billetera para regularizar tu pago."
            )
            DeudaReminderManager.scheduleDailyReminder(context, deuda)
        } else {
            DeudaReminderManager.cancelDailyReminder(context)
        }
    }
}
