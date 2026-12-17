package com.example.cuidaleapp.utils

import com.example.cuidaleapp.BuildConfig
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.AppCheckProvider
import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.AppCheckToken
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

class ResilientAppCheckProviderFactory(
    private val siteKey: String,
) : AppCheckProviderFactory {

    override fun create(app: FirebaseApp): AppCheckProvider {
        val debugProvider = if (BuildConfig.DEBUG) {
            runCatching {
                DebugAppCheckProviderFactory.getInstance().create(app)
            }.getOrNull()
        } else null

        val primario = runCatching {
            PlayIntegrityAppCheckProviderFactory.getInstance().create(app)
        }.getOrNull()

        val respaldo = if (siteKey.isNotBlank()) {
            runCatching {
                RecaptchaAppCheckProviderFactory.getInstance(siteKey).create(app)
            }.getOrNull()
        } else null

        return object : AppCheckProvider {
            override fun getToken(): Task<AppCheckToken> {
                val debugTask = debugProvider?.token
                if (debugTask != null) {
                    return debugTask.continueWithTask { tarea ->
                        val token = if (tarea.isSuccessful) tarea.result else null
                        if (!token?.token.isNullOrBlank()) {
                            Tasks.forResult(token)
                        } else {
                            obtenerTokenProduccion()
                        }
                    }
                }
                return obtenerTokenProduccion()
            }

            private fun obtenerTokenProduccion(): Task<AppCheckToken> {
                val primarioTask = primario?.token
                    ?: return respaldo?.token
                    ?: Tasks.forException(IllegalStateException("No hay proveedores de App Check disponibles en este dispositivo."))

                return primarioTask.continueWithTask { tarea ->
                    val token = if (tarea.isSuccessful) tarea.result else null
                    if (!token?.token.isNullOrBlank()) {
                        Tasks.forResult(token)
                    } else if (respaldo != null) {
                        respaldo.token.continueWithTask { tareaRespaldo ->
                            if (tareaRespaldo.isSuccessful && !tareaRespaldo.result?.token.isNullOrBlank()) {
                                Tasks.forResult(tareaRespaldo.result)
                            } else {
                                val err = tareaRespaldo.exception ?: tarea.exception ?: IllegalStateException("Falló la verificación de App Check en Play Integrity y reCAPTCHA.")
                                Tasks.forException(err)
                            }
                        }
                    } else {
                        val err = tarea.exception ?: IllegalStateException("Play Integrity no generó un token válido de App Check.")
                        Tasks.forException(err)
                    }
                }
            }
        }
    }
}
