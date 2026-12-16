package com.example.cuidaleapp.utils

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

/**
 * Resultado de resolver una cuenta a partir de un RUT.
 */
data class ResolvedAccount(
    val email: String,
    val hasPassword: Boolean,
    val verified: Boolean,
    val rutKey: String = ""
)

/**
 * Recarga iniciada: id del movimiento creado por el backend y URL del
 * Checkout Pro (sandbox en modo prueba).
 */
data class RecargaIniciada(
    val recargaId: String,
    val url: String
)

/**
 * Retiro iniciado: estado inicial y datos del payout creado en Mercado Pago.
 */
data class RetiroIniciado(
    val estado: String,
    val movimientoId: String,
    val payoutId: String? = null,
    val comision: Long = 0L
)

data class MarcacionTurno(val estado: String, val fecha: String)

/**
 * Envoltorio de las Cloud Functions usadas por la app.
 * Las functions viven en la región southamerica-west1.
 */
object FirebaseFunctionsApi {

    private val functions = FirebaseFunctions.getInstance("southamerica-west1")

    suspend fun proponerHorario(
        solicitudId: String, fecha: String, alcance: String, frecuencia: String, turnos: List<Map<String, String>>
    ) {
        functions.getHttpsCallable("iniciarCobroTurno").call(mapOf(
            "solicitudId" to solicitudId, "accion" to "proponer_horario", "fecha" to fecha,
            "alcance" to alcance, "frecuencia" to frecuencia, "turnos" to turnos
        )).await()
    }

    suspend fun responderHorario(solicitudId: String, propuestaId: String, acepta: Boolean) {
        functions.getHttpsCallable("iniciarCobroTurno").call(mapOf(
            "solicitudId" to solicitudId, "accion" to "responder_horario",
            "propuestaId" to propuestaId, "acepta" to acepta
        )).await()
    }

    suspend fun cotizarPeriodo(cobroId: String): Pair<Long, Int> {
        val resultado = functions.getHttpsCallable("pagarCobro")
            .call(mapOf("cobroId" to cobroId, "accion" to "cotizar_periodo")).await()
        val datos = resultado.data as? Map<*, *> ?: error("Respuesta de cobro inválida")
        return (datos["monto"] as Number).toLong() to (datos["turnos"] as Number).toInt()
    }

    suspend fun registrarTurno(
        solicitudId: String, accion: String, comentario: String = "", fechaEsperada: String? = null
    ): MarcacionTurno {
        val datosTurno = mapOf("solicitudId" to solicitudId, "accion" to accion, "comentario" to comentario)
        val datosFecha = fechaEsperada?.let { mapOf("fechaEsperada" to it) }.orEmpty()
        val resultado = functions.getHttpsCallable("iniciarCobroTurno")
            .call(datosTurno + datosFecha)
            .await()
        val datos = resultado.data as? Map<*, *>
        return MarcacionTurno(datos?.get("estado") as? String ?: "", datos?.get("fecha") as? String ?: "")
    }

    data class TareaDelDia(
        val id: String = "",
        val titulo: String,
        val descripcion: String,
        val horario: String,
        val notas: String,
        val observacionCuidador: String = "",
        val observacionRepresentante: String = "",
        val estado: String,
        val fotoUrl: String,
        val completadaMs: Long,
        val exigirFoto: Boolean = false,
        val sinEvidenciaFotografica: Boolean = false,
        val tipo: String = "OTRO"
    )

    data class DetalleDia(
        val realizado: Boolean,
        val enCurso: Boolean,
        val inicioMs: Long,
        val cierreMs: Long,
        val horas: Double,
        val entradaHistorica: String,
        val salidaHistorica: String,
        val acciones: List<String>,
        val observaciones: List<String>,
        val tareas: List<TareaDelDia>,
        val previstas: List<TareaDelDia>
    )

    data class CobroTermino(val id: String, val monto: Long, val estado: String, val vencimiento: String, val pagable: Boolean)
    data class ResumenTermino(
        val contratoActivo: Boolean,
        val finPactado: String?,
        val turnoEnCurso: Boolean,
        val ultimoTurno: String,
        val estado: String,
        val propuestaId: String,
        val autorUid: String,
        val fecha: String,
        val motivo: String,
        val motivoRespuesta: String,
        val pagado: Long,
        val pendiente: Long,
        val vencido: Long,
        val enRevision: Long,
        val cobros: List<CobroTermino>,
        val precioGlobal: Boolean,
        val causal: String = "",
        val extension: ExtensionContrato? = null
    )

    data class ExtensionContrato(
        val id: String,
        val estado: String,
        val tipo: String,
        val fecha: String,
        val dias: List<String>,
        val autorUid: String,
        val motivo: String
    )

    private suspend fun accionContrato(solicitudId: String, accion: String, extra: Map<String, Any?> = emptyMap()): Map<*, *>? =
        functions.getHttpsCallable("iniciarCobroTurno")
            .call(mapOf("solicitudId" to solicitudId, "accion" to accion) + extra)
            .await().data as? Map<*, *>

    suspend fun aceptarPropuesta(solicitudId: String, tarifaEsperada: Long? = null) {
        val datos = tarifaEsperada?.let { mapOf("tarifaEsperada" to it) }.orEmpty()
        val respuesta = accionContrato(solicitudId, "aceptar_propuesta", datos)
        check(respuesta?.get("aceptada") == true) { "El servidor no confirmó la aceptación de la propuesta." }
    }

    /** Término inmediato (unilateral o por bloqueo). Conserva cobros e historial; el backend valida turnos en curso. */
    /** Acciones del período de prueba (aceptar, rechazar, cancelar, confirmar y extender). Las valida el backend. */
    suspend fun accionPrueba(solicitudId: String, accion: String, extra: Map<String, Any?> = emptyMap()) {
        accionContrato(solicitudId, accion, extra)
    }

    suspend fun terminarContratoInmediato(solicitudId: String, motivo: String, causal: String = "unilateral") {
        val cierre = accionContrato(solicitudId, "terminar_inmediato", mapOf("motivo" to motivo, "causal" to causal))
        check(cierre?.get("estado") == "finalizada") { "El servidor aún no confirmó el cierre del contrato." }
    }

    /** tipo: "fecha" (plazo fijo), "indefinido" (plazo fijo) o "dias" (eventual). La otra parte debe aceptar. */
    suspend fun proponerExtension(solicitudId: String, tipo: String, fecha: String?, dias: List<String>, motivo: String) {
        accionContrato(solicitudId, "proponer_extension", mapOf("tipo" to tipo, "fecha" to fecha, "dias" to dias, "motivo" to motivo))
    }

    suspend fun responderExtension(solicitudId: String, propuestaId: String, acepta: Boolean) {
        accionContrato(solicitudId, "responder_extension", mapOf("propuestaId" to propuestaId, "acepta" to acepta))
    }

    /** Calificación de un servicio terminado (1 a 5). El promedio lo calcula el servidor. */
    suspend fun calificarServicio(historialId: String, notas: Map<String, Int>, comentario: String) {
        functions.getHttpsCallable("publicarResena").call(
            mapOf("historialId" to historialId, "notas" to notas, "comentario" to comentario)
        ).await()
    }

    suspend fun gestionarTermino(
        solicitudId: String,
        accion: String = "consultar_termino",
        fecha: String = "",
        motivo: String = "",
        propuestaId: String = ""
    ): ResumenTermino? {
        val datos = functions.getHttpsCallable("iniciarCobroTurno").call(
            mapOf("solicitudId" to solicitudId, "accion" to accion, "fecha" to fecha, "motivo" to motivo, "propuestaId" to propuestaId)
        ).await().data as? Map<*, *> ?: return null
        if (accion != "consultar_termino") return null
        val termino = datos["termino"] as? Map<*, *>
        fun texto(clave: String) = termino?.get(clave) as? String ?: ""
        fun monto(clave: String) = (datos[clave] as? Number)?.toLong() ?: 0L
        val cobros = (datos["cobros"] as? List<*>).orEmpty().mapNotNull { item ->
            val cobro = item as? Map<*, *> ?: return@mapNotNull null
            CobroTermino(
                id = cobro["id"] as? String ?: return@mapNotNull null,
                monto = (cobro["monto"] as? Number)?.toLong() ?: 0L,
                estado = cobro["estado"] as? String ?: "",
                vencimiento = cobro["vencimiento"] as? String ?: "",
                pagable = cobro["pagable"] == true
            )
        }
        return ResumenTermino(
            datos["contratoActivo"] == true, datos["finPactado"] as? String,
            datos["turnoEnCurso"] == true, datos["ultimoTurno"] as? String ?: "",
            texto("estado"), texto("id"), texto("autorUid"), texto("fecha"), texto("motivo"), texto("motivoRespuesta"),
            monto("pagado"), monto("pendiente"), monto("vencido"), monto("enRevision"), cobros, datos["precioGlobal"] == true,
            causal = texto("causal"),
            extension = (datos["extension"] as? Map<*, *>)?.let { ext ->
                ExtensionContrato(
                    id = ext["id"] as? String ?: "",
                    estado = ext["estado"] as? String ?: "",
                    tipo = ext["tipo"] as? String ?: "",
                    fecha = ext["fecha"] as? String ?: "",
                    dias = (ext["dias"] as? List<*>).orEmpty().filterIsInstance<String>(),
                    autorUid = ext["autorUid"] as? String ?: "",
                    motivo = ext["motivo"] as? String ?: ""
                )
            }
        )
    }

    suspend fun proponerCambioHorario(
        solicitudId: String,
        propuesta: com.example.cuidaleapp.models.ModificacionHorario
    ) {
        val datos = mapOf(
            "tipo" to propuesta.tipo,
            "fechaAfectada" to propuesta.fechaAfectada,
            "motivo" to propuesta.motivo,
            "parentId" to propuesta.parentId,
            "cancelaTurno" to propuesta.cancelaTurno,
            "diasSemana" to propuesta.diasSemana,
            "nuevoHorarioEntrada" to propuesta.nuevoHorarioEntrada,
            "nuevoHorarioSalida" to propuesta.nuevoHorarioSalida
        )
        functions.getHttpsCallable("iniciarCobroTurno").call(
            mapOf("solicitudId" to solicitudId, "accion" to "proponer_cambio_horario", "propuesta" to datos)
        ).await()
    }

    suspend fun responderCambioDia(
        solicitudId: String,
        modificacionId: String,
        acepta: Boolean,
        motivoRespuesta: String? = null,
        cerrarHilo: Boolean = false
    ) {
        val payload = mutableMapOf<String, Any>(
            "solicitudId" to solicitudId,
            "accion" to "responder_cambio_dia",
            "modificacionId" to modificacionId,
            "acepta" to acepta,
            "cerrarHilo" to cerrarHilo
        )
        if (!motivoRespuesta.isNullOrBlank()) {
            payload["motivoRespuesta"] = motivoRespuesta
        }
        functions.getHttpsCallable("iniciarCobroTurno").call(payload).await()
    }

    suspend fun detalleDia(solicitudId: String, fecha: String): DetalleDia {
        val cuenta = AppDiskCacheStore.cuentaActual()
        return try {
            val response = functions.getHttpsCallable("iniciarCobroTurno")
                .call(mapOf("solicitudId" to solicitudId, "accion" to "detalle_dia", "fecha" to fecha)).await()
            val data = response.data as? Map<*, *> ?: error("No se pudo leer el registro del día")
            fun tareas(clave: String) = (data[clave] as? List<*>).orEmpty().mapNotNull { item ->
                val tarea = item as? Map<*, *> ?: return@mapNotNull null
                TareaDelDia(
                    id = tarea["id"] as? String ?: "",
                    titulo = tarea["titulo"] as? String ?: "",
                    descripcion = tarea["descripcion"] as? String ?: "",
                    horario = tarea["horario"] as? String ?: "",
                    notas = tarea["notas"] as? String ?: "",
                    observacionCuidador = tarea["observacionCuidador"] as? String ?: (tarea["notas"] as? String ?: ""),
                    observacionRepresentante = tarea["observacionRepresentante"] as? String ?: "",
                    estado = tarea["estado"] as? String ?: "Programada",
                    fotoUrl = tarea["fotoUrl"] as? String ?: "",
                    completadaMs = (tarea["completadaMs"] as? Number)?.toLong() ?: 0L,
                    exigirFoto = tarea["exigirFoto"] == true,
                    sinEvidenciaFotografica = tarea["sinEvidenciaFotografica"] == true,
                    tipo = tarea["tipo"] as? String ?: "OTRO"
                )
            }.sortedBy { it.horario }
            val res = DetalleDia(
                realizado = data["realizado"] == true,
                enCurso = data["enCurso"] == true,
                inicioMs = (data["inicioMs"] as? Number)?.toLong() ?: 0L,
                cierreMs = (data["cierreMs"] as? Number)?.toLong() ?: 0L,
                horas = (data["horas"] as? Number)?.toDouble() ?: 0.0,
                entradaHistorica = data["entradaHistorica"] as? String ?: "",
                salidaHistorica = data["salidaHistorica"] as? String ?: "",
                acciones = (data["acciones"] as? List<*>).orEmpty().filterIsInstance<String>(),
                observaciones = (data["observaciones"] as? List<*>).orEmpty().filterIsInstance<String>(),
                tareas = tareas("tareas"),
                previstas = tareas("previstas")
            )
            AppDiskCacheStore.saveDetalleDia(solicitudId, fecha, res, cuenta)
            res
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (cuenta == null || cuenta != AppDiskCacheStore.cuentaActual()) throw e
            if (e is com.google.firebase.functions.FirebaseFunctionsException && e.code in setOf(
                    com.google.firebase.functions.FirebaseFunctionsException.Code.PERMISSION_DENIED,
                    com.google.firebase.functions.FirebaseFunctionsException.Code.UNAUTHENTICATED
                )
            ) {
                AppDiskCacheStore.quitarDetalleDia(solicitudId, fecha, cuenta)
                throw e
            }
            val cached = AppDiskCacheStore.loadDetalleDia(solicitudId, fecha, cuenta)
            if (cached != null) return cached
            try {
                val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                val turnoDoc = db.collection("solicitudes").document(solicitudId)
                    .collection("turnos").document(fecha).get().await()
                val cobroDoc = db.collection("cobros").document("${solicitudId}_$fecha").get().await()

                val horas = (turnoDoc.getDouble("horasTrabajadas") ?: cobroDoc.getDouble("horasTrabajadas")) ?: 0.0
                val estado = (turnoDoc.getString("estado") ?: cobroDoc.getString("estado")).orEmpty()
                val enCurso = estado == "en_curso"
                val realizado = estado == "cerrado" || estado == "pagado" || horas > 0

                val registrosSnap = db.collection("solicitudes").document(solicitudId)
                    .collection("registros_tareas").whereEqualTo("fecha", fecha).get().await()

                var listaTareas = registrosSnap.documents.mapNotNull { doc ->
                    val titulo = doc.getString("titulo") ?: doc.getString("nombre") ?: ""
                    if (titulo.isBlank()) return@mapNotNull null
                    val completada = doc.getBoolean("completada") == true
                    val postergada = doc.getBoolean("postergada") == true
                    val tomaNoAdmin = doc.getBoolean("tomaNoAdministrada") == true
                    val estStr = when {
                        completada -> "Completada"
                        tomaNoAdmin -> "No administrada"
                        postergada -> "Postergada"
                        else -> "Programada"
                    }
                    val fotoUrl = doc.getString("fotoUrl") ?: ""
                    val exigirFoto = doc.getBoolean("exigirFoto") == true
                    val sinEvidencia = doc.getBoolean("sinEvidenciaFotografica") == true || (completada && exigirFoto && fotoUrl.isBlank())
                    val notasStr = doc.getString("notas") ?: doc.getString("motivoPostergacion") ?: ""
                    val obsCuidador = doc.getString("observacionCuidador") ?: notasStr
                    val obsRep = doc.getString("observacionRepresentante") ?: ""
                    TareaDelDia(
                        id = doc.id,
                        titulo = titulo,
                        descripcion = doc.getString("descripcion") ?: "",
                        horario = doc.getString("horarioPrevisto") ?: doc.getString("horario") ?: "",
                        notas = notasStr,
                        observacionCuidador = obsCuidador,
                        observacionRepresentante = obsRep,
                        estado = estStr,
                        fotoUrl = fotoUrl,
                        completadaMs = doc.getTimestamp("fechaCompletado")?.toDate()?.time ?: 0L,
                        exigirFoto = exigirFoto,
                        sinEvidenciaFotografica = sinEvidencia,
                        tipo = doc.getString("tipo") ?: "OTRO"
                    )
                }.sortedBy { it.horario }

                if (listaTareas.isEmpty()) {
                    val plantillasSnap = db.collection("solicitudes").document(solicitudId)
                        .collection("tareas_servicio").get().await()
                    val fechaLocal = runCatching { java.time.LocalDate.parse(fecha) }.getOrNull()
                    if (fechaLocal != null) {
                        val calendar = java.util.Calendar.getInstance().apply {
                            set(fechaLocal.year, fechaLocal.monthValue - 1, fechaLocal.dayOfMonth)
                        }
                        val dayOfWeek = calendar.get(java.util.Calendar.DAY_OF_WEEK)
                        val adjustDay = if (dayOfWeek == 1) 7 else dayOfWeek - 1
                        val dayOfMonth = calendar.get(java.util.Calendar.DAY_OF_MONTH)
                        val monthOfYear = calendar.get(java.util.Calendar.MONTH) + 1

                        listaTareas = plantillasSnap.documents.mapNotNull { doc ->
                            val activa = doc.getBoolean("activa") ?: true
                            if (!activa) return@mapNotNull null
                            val vigenteDesde = doc.getString("vigenteDesde") ?: ""
                            if (vigenteDesde.isNotBlank() && vigenteDesde > fecha) return@mapNotNull null
                            val frecuencia = doc.getString("frecuencia") ?: "DIARIA"
                            val diasSeleccionados = (doc.get("diasSeleccionados") as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
                            val mesesSeleccionados = (doc.get("mesesSeleccionados") as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
                            val fechaEspecifica = doc.getString("fechaEspecifica") ?: ""

                            val aplicaHoy = when (frecuencia) {
                                "DIARIA" -> true
                                "SEMANAL" -> diasSeleccionados.contains(adjustDay)
                                "MENSUAL" -> (mesesSeleccionados.isEmpty() || mesesSeleccionados.contains(monthOfYear)) && diasSeleccionados.contains(dayOfMonth)
                                "UNA_VEZ" -> fechaEspecifica == fecha
                                else -> true
                            }
                            if (!aplicaHoy) return@mapNotNull null

                            val titulo = doc.getString("titulo") ?: ""
                            val horarioInicio = doc.getString("horarioInicio") ?: ""
                            val horariosAdic = (doc.get("horariosAdicionales") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                            val todosHorarios = (listOf(horarioInicio) + horariosAdic).filter { it.isNotBlank() }.distinct()

                            todosHorarios.map { hr ->
                                TareaDelDia(
                                    id = "${doc.id}_$hr",
                                    titulo = titulo,
                                    descripcion = doc.getString("descripcion") ?: "",
                                    horario = hr,
                                    notas = "",
                                    observacionCuidador = "",
                                    observacionRepresentante = "",
                                    estado = "Programada",
                                    fotoUrl = "",
                                    completadaMs = 0L,
                                    exigirFoto = doc.getBoolean("exigirFoto") == true,
                                    sinEvidenciaFotografica = false,
                                    tipo = doc.getString("tipo") ?: "OTRO"
                                )
                            }
                        }.flatten().sortedBy { it.horario }
                    }
                }

                val obsMap = (turnoDoc.get("observaciones") as? Map<*, *>)
                    ?: (cobroDoc.get("observaciones") as? Map<*, *>)
                val obsList = obsMap?.values?.mapNotNull { it?.toString() }?.filter { it.isNotBlank() } ?: emptyList()

                DetalleDia(
                    realizado = realizado,
                    enCurso = enCurso,
                    inicioMs = turnoDoc.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                    cierreMs = turnoDoc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L,
                    horas = horas,
                    entradaHistorica = "",
                    salidaHistorica = "",
                    acciones = emptyList(),
                    observaciones = obsList,
                    tareas = listaTareas.filter { it.estado == "Completada" },
                    previstas = listaTareas.filter { it.estado != "Completada" }
                )
            } catch (ex: Exception) {
                if (ex is kotlinx.coroutines.CancellationException) throw ex
                throw ex
            }
        }
    }

    suspend fun gestionarDisputa(
        cobroId: String,
        accion: String,
        motivo: String = "",
        rebaja: Long = 0,
        acepta: Boolean = false,
        disputaId: String = ""
    ) {
        functions.getHttpsCallable("pagarCobro").call(
            mapOf("cobroId" to cobroId, "accion" to accion, "motivo" to motivo, "rebaja" to rebaja,
                "acepta" to acepta, "disputaId" to disputaId)
        ).await()
    }

    /**
     * Resuelve la cuenta asociada a un RUT usando una Cloud Function.
     * El RUT se valida y hashea en el servidor (HMAC con secreto), por lo que
     * el cliente nunca calcula ni expone el hash de identificación.
     */
    suspend fun resolveAccountByRut(rut: String): ResolvedAccount? {
        val result = functions.getHttpsCallable("resolveAccountByRut")
            .call(mapOf("rut" to rut))
            .await()
        val data = result.data as? Map<*, *> ?: return null
        if (data["ok"] != true) return null
        return ResolvedAccount(
            email = data["email"] as? String ?: "",
            hasPassword = data["hasPassword"] as? Boolean ?: false,
            verified = data["verified"] as? Boolean ?: false,
            rutKey = data["rutKey"] as? String ?: ""
        )
    }

    /**
     * Reserva de forma atómica el RUT en `rut_indice/{rutKey}` para el usuario autenticado.
     */
    suspend fun reservarRut(rut: String, email: String): String {
        val result = functions.getHttpsCallable("reservarRut")
            .call(mapOf("rut" to rut, "email" to email))
            .await()
        val data = result.data as? Map<*, *> ?: return ""
        return data["rutKey"] as? String ?: ""
    }

    /**
     * Inicia el cobro del turno de un contrato (Cloud Function `iniciarCobroTurno`).
     * La función crea el turno y el cobro borrador; la app solo lee.
     */
    suspend fun iniciarCobroTurno(
        solicitudId: String,
        horas: Double,
        comentario: String
    ): Result<Map<String, String>> {
        return try {
            val result = functions.getHttpsCallable("iniciarCobroTurno")
                .call(mapOf(
                    "solicitudId" to solicitudId,
                    "horas" to horas,
                    "comentario" to comentario
                ))
                .await()
            val data = result.data as? Map<*, *> ?: emptyMap<String, Any>()
            Result.success(data.entries.associate { it.key.toString() to (it.value?.toString() ?: "") })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Crea una recarga de billetera (Cloud Function `crearRecarga`).
     * Devuelve el id de la recarga y la URL del Checkout Pro de Mercado Pago.
     */
    suspend fun crearRecarga(monto: Long): Result<RecargaIniciada> {
        return try {
            val result = functions.getHttpsCallable("crearRecarga")
                .call(mapOf("monto" to monto))
                .await()
            val data = result.data as? Map<*, *>
            val url = data?.get("url") as? String
            val recargaId = data?.get("recargaId") as? String
            if (url.isNullOrBlank() || recargaId.isNullOrBlank()) {
                Result.failure(IllegalStateException("Respuesta inválida de crearRecarga"))
            } else {
                Result.success(RecargaIniciada(recargaId, url))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Registra un destino de retiro (cuenta bancaria o cuenta de Mercado Pago).
     * Devuelve el id y una máscara para mostrar.
     */
    suspend fun registrarCuentaDestino(
        tipoDestino: String,
        banco: String? = null,
        tipoCuenta: String? = null,
        numeroCuenta: String? = null,
        titular: String? = null,
        rut: String? = null,
        mpIdentificador: String? = null
    ): Result<Map<String, String>> {
        return try {
            val payload = mutableMapOf<String, Any>("tipoDestino" to tipoDestino)
            if (!banco.isNullOrBlank()) payload["banco"] = banco
            if (!tipoCuenta.isNullOrBlank()) payload["tipoCuenta"] = tipoCuenta
            if (!numeroCuenta.isNullOrBlank()) payload["numeroCuenta"] = numeroCuenta
            if (!titular.isNullOrBlank()) payload["titular"] = titular
            if (!rut.isNullOrBlank()) payload["rut"] = rut
            if (!mpIdentificador.isNullOrBlank()) payload["mpIdentificador"] = mpIdentificador
            val result = functions.getHttpsCallable("registrarCuentaDestino")
                .call(payload)
                .await()
            val data = result.data as? Map<*, *> ?: emptyMap<String, Any>()
            Result.success(data.entries.associate { it.key.toString() to (it.value?.toString() ?: "") })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Solicita un retiro de billetera hacia una cuenta destino (Cloud Function `retirarSaldo`).
     */
    suspend fun retirarSaldo(monto: Long, cuentaId: String): Result<RetiroIniciado> {
        return try {
            val result = functions.getHttpsCallable("retirarSaldo")
                .call(mapOf("monto" to monto, "cuentaId" to cuentaId))
                .await()
            val data = result.data as? Map<*, *>
            val estado = data?.get("estado") as? String
            val movimientoId = data?.get("movimientoId") as? String
            if (estado.isNullOrBlank() || movimientoId.isNullOrBlank()) {
                Result.failure(IllegalStateException("Respuesta inválida de retirarSaldo"))
            } else {
                Result.success(
                    RetiroIniciado(
                        estado = estado,
                        movimientoId = movimientoId,
                        payoutId = data["payoutId"] as? String,
                        comision = (data["comision"] as? Number)?.toLong() ?: 0L
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Paga un cobro pendiente desde la billetera (Cloud Function `pagarCobro`).
     * Devuelve el estado resultante del cobro (p. ej. "pagado").
     */
    suspend fun pagarCobro(cobroId: String, montoEsperado: Long? = null): Result<String> {
        return try {
            val result = functions.getHttpsCallable("pagarCobro")
                .call(mapOf("cobroId" to cobroId, "montoEsperado" to montoEsperado))
                .await()
            val data = result.data as? Map<*, *>
            val estado = data?.get("estado") as? String ?: ""
            if (estado.isBlank()) {
                Result.failure(IllegalStateException("No se pudo procesar el pago."))
            } else {
                Result.success(estado)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Inicia la vinculación OAuth de Mercado Pago Connect
     * (Cloud Function `iniciarOauthMp`). Devuelve la URL de autorización si hay
     * client_id configurado; si no, ok=true sin authUrl (fallback manual).
     */
    suspend fun mpOauthIniciar(): Result<Map<String, String>> {
        return try {
            val result = functions.getHttpsCallable("iniciarOauthMp")
                .call(emptyMap<String, Any>())
                .await()
            val data = result.data as? Map<*, *> ?: emptyMap<String, Any>()
            Result.success(data.entries.associate { it.key.toString() to (it.value?.toString() ?: "") })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Canjea el código OAuth de Mercado Pago por el token y vincula la cuenta
     * (Cloud Function `canjearOauthMp`).
     */
    suspend fun mpOauthCanjear(code: String): Result<Boolean> {
        return try {
            val result = functions.getHttpsCallable("canjearOauthMp")
                .call(mapOf("code" to code))
                .await()
            val ok = (result.data as? Map<*, *>)?.get("ok") as? Boolean ?: false
            if (ok) {
                Result.success(true)
            } else {
                Result.failure(IllegalStateException("No se pudo vincular la cuenta de Mercado Pago."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Desvincula la cuenta de Mercado Pago (Cloud Function `desvincularMp`).
     * Elimina el destino y limpia la conexión en Firestore.
     */
    suspend fun mpOauthDesvincular(): Result<Boolean> {
        return try {
            val result = functions.getHttpsCallable("desvincularMp")
                .call(emptyMap<String, Any>())
                .await()
            val ok = (result.data as? Map<*, *>)?.get("ok") as? Boolean ?: false
            if (ok) {
                Result.success(true)
            } else {
                Result.failure(IllegalStateException("No se pudo desvincular la cuenta de Mercado Pago."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun mpOauthCancelar(): Result<Boolean> {
        return try {
            val result = functions.getHttpsCallable("cancelarOauthMp")
                .call(emptyMap<String, Any>())
                .await()
            val ok = (result.data as? Map<*, *>)?.get("ok") as? Boolean ?: false
            Result.success(ok)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Cancela una recarga pendiente (Cloud Function `cancelarRecarga`).
     * Marca el movimiento como rechazada en Firestore.
     */
    suspend fun cancelarRecarga(recargaId: String): Result<Boolean> {
        return try {
            val result = functions.getHttpsCallable("cancelarRecarga")
                .call(mapOf("recargaId" to recargaId))
                .await()
            val ok = (result.data as? Map<*, *>)?.get("ok") as? Boolean ?: false
            if (ok) {
                Result.success(true)
            } else {
                Result.failure(IllegalStateException("No se pudo cancelar la recarga."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Sincroniza y acredita recargas pendientes verificando directamente con la API de Mercado Pago.
     */
    suspend fun sincronizarMisRecargas(): Result<Int> {
        return try {
            val result = functions.getHttpsCallable("sincronizarMisRecargas")
                .call(emptyMap<String, Any>())
                .await()
            val acreditadas = ((result.data as? Map<*, *>)?.get("acreditadas") as? Number)?.toInt() ?: 0
            Result.success(acreditadas)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
