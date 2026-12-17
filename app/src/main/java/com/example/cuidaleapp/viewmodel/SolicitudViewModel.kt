package com.example.cuidaleapp.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cuidaleapp.models.FeriadoConfig
import com.example.cuidaleapp.models.FrecuenciaPago
import com.example.cuidaleapp.models.ModificacionHorario
import com.example.cuidaleapp.models.PatronSemanal
import com.example.cuidaleapp.models.PostulacionCuidado
import com.example.cuidaleapp.models.SolicitudCuidado
import com.example.cuidaleapp.models.HistorialServicio
import com.example.cuidaleapp.models.TipoDuracion
import com.example.cuidaleapp.models.TipoModificacionHorario
import com.example.cuidaleapp.models.Turno
import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.models.Notification
import com.example.cuidaleapp.utils.HorarioUtils
import com.example.cuidaleapp.utils.FirebaseFunctionsApi
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID

class SolicitudViewModel(application: Application) : AndroidViewModel(application) {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val currentUid get() = auth.currentUser?.uid

    private val _misSolicitudes = MutableStateFlow<List<SolicitudCuidado>>(emptyList())
    val misSolicitudes: StateFlow<List<SolicitudCuidado>> = _misSolicitudes

    private val _postulacionesRecibidas = MutableStateFlow<Map<String, List<PostulacionCuidado>>>(emptyMap())
    val postulacionesRecibidas: StateFlow<Map<String, List<PostulacionCuidado>>> = _postulacionesRecibidas

    private val _solicitudesAceptadas = MutableStateFlow<List<SolicitudCuidado>>(emptyList())
    val solicitudesAceptadas: StateFlow<List<SolicitudCuidado>> = _solicitudesAceptadas

    // Solicitudes dirigidas (el representante eligió a este cuidador) que aún
    // están en negociación de precio (estado abierta/negociando).
    private val _solicitudesDirigidas = MutableStateFlow<List<SolicitudCuidado>>(emptyList())
    val solicitudesDirigidas: StateFlow<List<SolicitudCuidado>> = _solicitudesDirigidas

    private val _misPostulaciones = MutableStateFlow<List<Pair<SolicitudCuidado, PostulacionCuidado>>>(emptyList())
    val misPostulaciones: StateFlow<List<Pair<SolicitudCuidado, PostulacionCuidado>>> = _misPostulaciones

    private val _historial = MutableStateFlow<List<HistorialServicio>>(emptyList())
    val historial: StateFlow<List<HistorialServicio>> = _historial

    private val _plantillasSolicitud = MutableStateFlow<List<com.example.cuidaleapp.models.PlantillaSolicitud>>(emptyList())
    val plantillasSolicitud: StateFlow<List<com.example.cuidaleapp.models.PlantillaSolicitud>> = _plantillasSolicitud

    private val _representantesFotos = MutableStateFlow<Map<String, String>>(emptyMap())
    val representantesFotos: StateFlow<Map<String, String>> = _representantesFotos

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private var solicitudesListener: ListenerRegistration? = null
    private var postulacionesListener: ListenerRegistration? = null
    private var cuidadorSolicitudesListener: ListenerRegistration? = null
    private var misPostulacionesListener: ListenerRegistration? = null
    private var historialListener: ListenerRegistration? = null
    private var plantillasListener: ListenerRegistration? = null

    init {
        initListeners()
        currentUid?.let { cargarPlantillasSolicitud(it) }
    }

    private fun initListeners() {
        val uid = currentUid ?: return
        
        viewModelScope.launch {
            val doc = db.collection("usuarios").document(uid).get().await()
            val role = doc.getString("rol") ?: ""

            if (role == "representante") {
                listenAsRepresentante(uid)
            } else if (role == "cuidador") {
                listenAsCuidador(uid)
            }
            listenHistorial(uid, role)
        }
    }

    private fun listenHistorial(uid: String, role: String) {
        historialListener?.remove()

        val cached = com.example.cuidaleapp.utils.AppDiskCacheStore.loadHistorial(uid)
        if (cached.isNotEmpty()) {
            _historial.value = cached
        }

        val query = if (role == "representante") {
            db.collection("historial_servicios")
                .whereEqualTo("representanteUid", uid)
        } else {
            db.collection("historial_servicios")
                .whereEqualTo("cuidadorUid", uid)
        }
        
        historialListener = query.addSnapshotListener { snapshot, _ ->
            if (snapshot != null) {
                val list = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(HistorialServicio::class.java)?.copy(id = doc.id)
                }.filter { it.estadoFinal == "finalizada" && it.id == it.solicitudId &&
                    it.turnoId.isNullOrBlank() && it.fechaTermino != null
                }.sortedByDescending { it.fechaTermino }
                _historial.value = list
                com.example.cuidaleapp.utils.AppDiskCacheStore.saveHistorial(uid, list)
            }
        }
    }

    private fun solicitudesVisiblesRepresentante(solicitudes: List<SolicitudCuidado>): List<SolicitudCuidado> =
        solicitudes.filter { it.estado != "finalizada" || it.resenaPendienteRepresentante }
            .sortedWith(compareByDescending<SolicitudCuidado> { it.resenaPendienteRepresentante }.thenByDescending { it.createdAt })

    private fun listenAsRepresentante(uid: String) {
        solicitudesListener?.remove()
        solicitudesListener = db.collection("solicitudes")
            .whereEqualTo("representanteUid", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null) {
                    val list = solicitudesVisiblesRepresentante(snapshot.toObjects(SolicitudCuidado::class.java))
                    _misSolicitudes.value = list
                    cargarFotosRepresentantes(list.map { it.representanteUid })

                    listenToPostulaciones(list.filter { it.estado == "abierta" }.map { it.id })
                }
            }
    }

    fun cargarFotosRepresentantes(uids: List<String>) {
        val missing = uids.filter { it.isNotBlank() && !_representantesFotos.value.containsKey(it) }.distinct()
        if (missing.isEmpty()) return
        viewModelScope.launch {
            try {
                var fotos = emptyMap<String, String>()
                for (chunk in missing.chunked(30)) {
                    val snap = db.collection("perfiles").whereIn("uid", chunk).get().await()
                    fotos += snap.documents.mapNotNull { doc ->
                        val uid = doc.getString("uid") ?: return@mapNotNull null
                        uid to (doc.getString("fotoUrl") ?: "")
                    }.toMap()
                }
                _representantesFotos.value = _representantesFotos.value + fotos
            } catch (e: Exception) { }
        }
    }

    fun refreshData() {
        val uid = currentUid ?: return
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val snapshot = db.collection("solicitudes")
                    .whereEqualTo("representanteUid", uid)
                    .get().await()
                val list = solicitudesVisiblesRepresentante(snapshot.toObjects(SolicitudCuidado::class.java))
                _misSolicitudes.value = list
                
                val solIds = list.filter { it.estado == "abierta" }.map { it.id }
                if (solIds.isNotEmpty()) {
                    val postSnapshot = db.collection("postulaciones")
                        .whereIn("solicitudId", solIds.take(10))
                        .get().await()
                    _postulacionesRecibidas.value = postSnapshot.toObjects(PostulacionCuidado::class.java).groupBy { it.solicitudId }
                }
            } catch (e: Exception) { } finally {
                _isLoading.value = false
            }
        }
    }

    fun cancelarPostulacion(solicitudId: String) {
        val uid = currentUid ?: return
        viewModelScope.launch {
            try {
                val snapshot = db.collection("postulaciones")
                    .whereEqualTo("solicitudId", solicitudId)
                    .whereEqualTo("cuidadorUid", uid)
                    .get().await()
                
                for (doc in snapshot.documents) {
                    doc.reference.delete().await()
                }
            } catch (e: Exception) { }
        }
    }

    fun eliminarPostulacionPorId(postulacionId: String) {
        viewModelScope.launch {
            try {
                db.collection("postulaciones").document(postulacionId).delete().await()
            } catch (e: Exception) { }
        }
    }

    private fun listenToPostulaciones(solicitudIds: List<String>) {
        if (solicitudIds.isEmpty()) {
            _postulacionesRecibidas.value = emptyMap()
            return
        }

        postulacionesListener?.remove()
        postulacionesListener = db.collection("postulaciones")
            .whereIn("solicitudId", solicitudIds.take(10))
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null) {
                    val list = snapshot.toObjects(PostulacionCuidado::class.java)
                    _postulacionesRecibidas.value = list.groupBy { it.solicitudId }
                }
            }
    }

    private fun listenAsCuidador(uid: String) {
        cuidadorSolicitudesListener?.remove()
        cuidadorSolicitudesListener = db.collection("solicitudes")
            .whereEqualTo("cuidadorUid", uid)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null) {
                    val todas = snapshot.toObjects(SolicitudCuidado::class.java)
                    val aceptadas = todas.filter {
                        it.estado == "cerrada"
                    }
                    val dirigidas = todas.filter { it.estado !in setOf("cerrada", "finalizada", "cancelada") }
                    _solicitudesAceptadas.value = aceptadas
                    _solicitudesDirigidas.value = dirigidas
                    cargarFotosRepresentantes(todas.map { it.representanteUid })
                }
            }

        misPostulacionesListener?.remove()
        misPostulacionesListener = db.collection("postulaciones")
            .whereEqualTo("cuidadorUid", uid)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null) {
                    val postulaciones = snapshot.toObjects(PostulacionCuidado::class.java)
                    viewModelScope.launch {
                        val result = mutableListOf<Pair<SolicitudCuidado, PostulacionCuidado>>()
                        postulaciones.forEach { post ->
                            if (post.estado == "pendiente" || post.estado == "rechazada") {
                                val solDoc = db.collection("solicitudes").document(post.solicitudId).get().await()
                                val sol = solDoc.toObject(SolicitudCuidado::class.java)
                                
                                if (sol != null) {
                                    if (post.estado == "pendiente" && sol.estado == "abierta") {
                                        result.add(sol to post)
                                    } 
                                    else if (post.estado == "rechazada") {
                                        result.add(sol to post)
                                    }
                                }
                            }
                        }
                        _misPostulaciones.value = result
                        cargarFotosRepresentantes(result.map { it.first.representanteUid })
                    }
                }
            }
    }

    fun crearSolicitud(
        pacienteFichaId: String,
        nombrePaciente: String,
        fotoPaciente: String,
        fechaInicio: Timestamp?,
        fechaFin: Timestamp?,
        esIndefinido: Boolean,
        horarioStr: String,
        periodos: List<String>,
        exigirFotoTareas: Boolean = false,
        tarifaHora: Long = 0L,
        cuidadorUid: String? = null,
        cuidadorNombre: String = "",
        cuidadorFoto: String = "",
        tarifaHoraReferencia: Long? = null,
        estadoAcuerdo: String = "acordado",
        propuestaPrecio: Long? = null,
        diasPlanificados: List<String>,
        tipoDuracion: String = if (esIndefinido) TipoDuracion.INDEFINIDO.name else TipoDuracion.TEMPORAL_CORTO.name,
        patronSemanal: PatronSemanal? = null,
        frecuenciaPago: String = FrecuenciaPago.SEMANAL.name,
        configuracionFeriados: Map<String, FeriadoConfig> = emptyMap(),
        periodoPrueba: com.example.cuidaleapp.models.PeriodoPruebaConfig? = null,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val uid = currentUid ?: run {
            onError("No hay sesión activa")
            return
        }
        
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val doc = db.collection("usuarios").document(uid).get().await()
                val userDoc = if (doc.exists()) doc else null
                val repNombre = if (userDoc != null) "${userDoc.getString("nombre")} ${userDoc.getString("apellido_pa")}" else ""
                val repFoto = userDoc?.getString("fotoUrl") ?: ""

                val id = UUID.randomUUID().toString()
                val solicitud = SolicitudCuidado(
                    id = id,
                    representanteUid = uid,
                    representanteNombre = repNombre,
                    // La solicitud la puede leer cualquier usuario con sesión: no se copian RUT ni teléfono.
                    representanteRut = "",
                    representanteTelefono = "",
                    representanteFoto = repFoto,
                    pacienteFichaId = pacienteFichaId,
                    nombrePaciente = nombrePaciente,
                    fotoPaciente = fotoPaciente,
                    fechaInicio = fechaInicio,
                    fechaFin = if (esIndefinido) null else fechaFin,
                    esIndefinido = esIndefinido,
                    horarioStr = horarioStr,
                    diasPlanificados = diasPlanificados.distinct().sorted().take(30),
                    periodos = periodos,
                    exigirFotoTareas = exigirFotoTareas,
                    tarifaHora = tarifaHora,
                    tarifaHoraReferencia = tarifaHoraReferencia,
                    estadoAcuerdo = estadoAcuerdo,
                    propuestaPrecio = propuestaPrecio,
                    acuerdoAceptadoRepresentante = estadoAcuerdo == "acordado" || (cuidadorUid != null && estadoAcuerdo == "negociando"),
                    cuidadorUid = cuidadorUid,
                    cuidadorNombre = cuidadorNombre,
                    cuidadorFoto = cuidadorFoto,
                    estado = if (cuidadorUid != null && estadoAcuerdo == "acordado") "cerrada" else "abierta",
                    aceptadoAt = if (cuidadorUid != null && estadoAcuerdo == "acordado") Timestamp.now() else null,
                    createdAt = Timestamp.now(),
                    tipoDuracion = tipoDuracion,
                    patronSemanal = patronSemanal,
                    configuracionFeriados = configuracionFeriados,
                    frecuenciaPago = frecuenciaPago,
                    frecuenciaPagoAceptadaRepresentante = true,
                    frecuenciaPagoAceptadaCuidador = (cuidadorUid != null && estadoAcuerdo == "acordado"),
                    periodoPrueba = periodoPrueba?.takeIf { it.activo }
                )

                db.collection("solicitudes").document(id).set(solicitud).await()

                // Si es solicitud dirigida en negociación, enviar propuesta al chat.
                if (cuidadorUid != null && estadoAcuerdo == "negociando" && propuestaPrecio != null) {
                    enviarPropuestaPrecioAlChat(id, cuidadorUid, cuidadorNombre, cuidadorFoto, propuestaPrecio, uid, repNombre, repFoto)
                }

                // Notificar al cuidador dirigido.
                if (cuidadorUid != null && cuidadorUid != uid) {
                    val tipo = if (estadoAcuerdo == "negociando") "solicitud_dirigida_negociacion" else "solicitud_dirigida"
                    enviarNotificacionUsuario(
                        targetUid = cuidadorUid,
                        tipo = tipo,
                        emisorUid = uid,
                        data = mapOf("solicitudId" to id)
                    )
                }
                onSuccess()
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "Error desconocido al crear solicitud")
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * Envía un mensaje de tipo "negociacion_precio" al chat entre el representante
     * y el cuidador con la propuesta de valor hora.
     */
    private suspend fun enviarPropuestaPrecioAlChat(
        solicitudId: String,
        cuidadorUid: String,
        cuidadorNombre: String,
        cuidadorFoto: String,
        monto: Long,
        representanteUid: String,
        emisorNombre: String,
        emisorFoto: String,
        // Quien envía la oferta: el representante al proponer, o el cuidador al contraofertar.
        emisorUid: String = representanteUid
    ) {
        try {
            val chatId = if (representanteUid < cuidadorUid) "${representanteUid}_$cuidadorUid" else "${cuidadorUid}_$representanteUid"
            val chatMsgRef = com.google.firebase.database.FirebaseDatabase.getInstance().reference
                .child("messages").child(chatId).push()
            val chatMsg = mapOf(
                "id" to (chatMsgRef.key ?: UUID.randomUUID().toString()),
                "senderId" to emisorUid,
                "text" to "Propuesta de valor por hora: $monto",
                "type" to "negociacion_precio",
                "metadata" to mapOf(
                    "solicitudId" to solicitudId,
                    "monto" to monto.toString(),
                    "emisorNombre" to emisorNombre,
                    "emisorFoto" to emisorFoto
                ),
                "timestamp" to System.currentTimeMillis(),
                "readBy" to mapOf(emisorUid to true)
            )
            chatMsgRef.setValue(chatMsg).await()
        } catch (e: Exception) { }
    }

    /**
     * Envía una solicitud abierta propia (sin cuidador) como propuesta a un cuidador. Queda "negociando" y el
     * contrato comienza cuando el cuidador la acepta (backend: aceptar_propuesta).
     */
    fun proponerSolicitudExistente(solicitud: SolicitudCuidado, cuidador: UserData, onResult: (String?) -> Unit) {
        val uid = currentUid
        if (uid == null) { onResult("No hay sesión activa"); return }
        if (solicitud.representanteUid != uid || solicitud.estado != "abierta" || !solicitud.cuidadorUid.isNullOrBlank()) {
            onResult("Esta solicitud ya no está disponible para proponer.")
            return
        }
        if (solicitud.tarifaHora <= 0L) {
            onResult("Define el valor por hora de la solicitud antes de proponerla.")
            return
        }
        viewModelScope.launch {
            try {
                val nombreCuidador = listOf(cuidador.nombre, cuidador.apellido_pa).filter(String::isNotBlank).joinToString(" ")
                db.collection("solicitudes").document(solicitud.id).update(mapOf(
                    "cuidadorUid" to cuidador.uid,
                    "cuidadorNombre" to nombreCuidador,
                    "cuidadorFoto" to cuidador.fotoUrl,
                    "estadoAcuerdo" to "negociando",
                    "propuestaPrecio" to solicitud.tarifaHora,
                    "acuerdoAceptadoRepresentante" to true,
                    "acuerdoAceptadoCuidador" to false
                )).await()
                val yo = db.collection("usuarios").document(uid).get().await()
                val miNombre = listOfNotNull(yo.getString("nombre"), yo.getString("apellido_pa")).joinToString(" ")
                enviarPropuestaPrecioAlChat(
                    solicitud.id, cuidador.uid, nombreCuidador, cuidador.fotoUrl, solicitud.tarifaHora,
                    uid, miNombre, yo.getString("fotoUrl").orEmpty()
                )
                enviarNotificacionUsuario(cuidador.uid, "solicitud_dirigida_negociacion", uid, mapOf("solicitudId" to solicitud.id))
                onResult(null)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onResult(mensajeError(e, "No se pudo enviar la propuesta. Intenta nuevamente."))
            }
        }
    }

    /**
     * El cuidador o representante acepta el precio propuesto. Si ambos aceptan,
     * la solicitud queda acordada y lista para iniciar el cuidado.
     */
    fun aceptarPrecio(solicitudId: String, tarifaEsperada: Long? = null, onReady: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                FirebaseFunctionsApi.aceptarPropuesta(solicitudId, tarifaEsperada)
                onReady()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("SolicitudViewModel", "Error al aceptar solicitud", e)
                onError(mensajeError(e, "No se pudo aceptar la propuesta. Intenta nuevamente."))
            }
        }
    }

    /**
     * El cuidador o representante propone un nuevo valor. Se actualiza la
     * solicitud y se envía un mensaje al chat con la nueva propuesta.
     */
    fun proponerPrecio(
        solicitudId: String,
        nuevoMonto: Long,
        emisorNombre: String,
        emisorFoto: String,
        onReady: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (nuevoMonto !in 1L..9_999_999L) {
            onError("Indica un valor por hora válido.")
            return
        }
        viewModelScope.launch {
            try {
                val docRef = db.collection("solicitudes").document(solicitudId)
                val uid = currentUid ?: error("No hay una sesión activa.")
                val sol = db.runTransaction { tx ->
                    val propuesta = tx.get(docRef).toObject(SolicitudCuidado::class.java)
                        ?: error("La propuesta ya no existe.")
                    val esRepresentante = propuesta.representanteUid == uid
                    check(esRepresentante || propuesta.cuidadorUid == uid) { "Esta propuesta no te corresponde." }
                    check(propuesta.estado == "abierta" && propuesta.estadoAcuerdo == "negociando" &&
                        !propuesta.cuidadorUid.isNullOrBlank()) { "La propuesta ya no está abierta a negociación." }
                    tx.update(docRef, mapOf(
                        "propuestaPrecio" to nuevoMonto,
                        "tarifaHora" to nuevoMonto,
                        "acuerdoAceptadoRepresentante" to esRepresentante,
                        "acuerdoAceptadoCuidador" to !esRepresentante
                    ))
                    propuesta
                }.await()
                val esRepresentante = sol.representanteUid == uid

                val otroUid = if (esRepresentante) (sol.cuidadorUid ?: "") else sol.representanteUid
                if (otroUid.isNotBlank()) {
                    val emisorUid = if (esRepresentante) sol.representanteUid else (sol.cuidadorUid ?: "")
                    enviarPropuestaPrecioAlChat(
                        solicitudId = solicitudId,
                        cuidadorUid = if (esRepresentante) otroUid else emisorUid,
                        cuidadorNombre = sol.cuidadorNombre,
                        cuidadorFoto = sol.cuidadorFoto,
                        monto = nuevoMonto,
                        representanteUid = if (esRepresentante) emisorUid else otroUid,
                        emisorNombre = emisorNombre,
                        emisorFoto = emisorFoto,
                        emisorUid = emisorUid
                    )
                }
                onReady()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError(mensajeError(e, "No se pudo enviar la contraoferta."))
            }
        }
    }

    fun actualizarSolicitud(
        requestId: String,
        horarioStr: String,
        periodos: List<String>,
        esIndefinido: Boolean,
        fechaInicio: Timestamp?,
        fechaFin: Timestamp?,
        exigirFotoTareas: Boolean = false,
        tarifaHora: Long = 0L,
        diasPlanificados: List<String>,
        tipoDuracion: String = if (esIndefinido) TipoDuracion.INDEFINIDO.name else TipoDuracion.TEMPORAL_CORTO.name,
        patronSemanal: PatronSemanal? = null,
        frecuenciaPago: String = FrecuenciaPago.SEMANAL.name,
        configuracionFeriados: Map<String, FeriadoConfig> = emptyMap(),
        periodoPrueba: com.example.cuidaleapp.models.PeriodoPruebaConfig? = null,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val updates = hashMapOf<String, Any?>(
                    "periodoPrueba" to periodoPrueba?.takeIf { it.activo },
                    "horarioStr" to horarioStr,
                    "diasPlanificados" to diasPlanificados.distinct().sorted().take(30),
                    "periodos" to periodos,
                    "esIndefinido" to esIndefinido,
                    "exigirFotoTareas" to exigirFotoTareas,
                    "tarifaHora" to tarifaHora,
                    "tipoDuracion" to tipoDuracion,
                    "patronSemanal" to patronSemanal,
                    "frecuenciaPago" to frecuenciaPago,
                    "configuracionFeriados" to configuracionFeriados
                )
                if (fechaInicio != null) updates["fechaInicio"] = fechaInicio
                updates["fechaFin"] = if (esIndefinido) null else fechaFin
                val docRef = db.collection("solicitudes").document(requestId)
                val actual = docRef.get().await()
                // En una propuesta dirigida, cambiar la tarifa es una nueva oferta: el cuidador debe volver a aceptarla.
                if (actual.getString("estado") == "abierta" && !actual.getString("cuidadorUid").isNullOrBlank() &&
                    (actual.getLong("tarifaHora") ?: 0L) != tarifaHora
                ) {
                    updates["propuestaPrecio"] = tarifaHora
                    updates["estadoAcuerdo"] = "negociando"
                    updates["acuerdoAceptadoRepresentante"] = true
                    updates["acuerdoAceptadoCuidador"] = false
                }
                docRef.update(updates).await()
                onSuccess()
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "Error al actualizar solicitud")
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun eliminarSolicitud(id: String) {
        viewModelScope.launch {
            try {
                db.collection("solicitudes").document(id).delete().await()
                val postulaciones = db.collection("postulaciones").whereEqualTo("solicitudId", id).get().await()
                for (doc in postulaciones.documents) {
                    doc.reference.delete().await()
                }
            } catch (e: Exception) { }
        }
    }

    /** onReady(null) = postulación enviada; onReady(mensaje) = no se pudo (falta foto/ficha o error). */
    fun postularASolicitud(solicitud: SolicitudCuidado, onReady: (String?) -> Unit) {
        val uid = currentUid ?: return
        viewModelScope.launch {
            _isLoading.value = true
            var error: String? = null
            try {
                val doc = db.collection("usuarios").document(uid).get().await()
                val userData = if (doc.exists()) doc.toObject(UserData::class.java) else null
                // Foto de perfil y ficha técnica son obligatorias para postular (igual que para ser visible).
                if (userData?.fotoUrl.isNullOrBlank()) {
                    error = "Sube tu foto de perfil para poder postular."
                    return@launch
                }
                if (!db.collection("fichas").document(uid).get().await().exists()) {
                    error = "Crea tu ficha técnica para poder postular."
                    return@launch
                }
                
                val id = UUID.randomUUID().toString()
                val postulacion = PostulacionCuidado(
                    id = id,
                    solicitudId = solicitud.id,
                    cuidadorUid = uid,
                    cuidadorNombre = "${userData?.nombre} ${userData?.apellido_pa}",
                    cuidadorFoto = userData?.fotoUrl ?: "",
                    timestamp = Timestamp.now()
                )
                
                db.collection("postulaciones").document(id).set(postulacion).await()
                
                val notifRef = db.collection("usuarios").document(solicitud.representanteUid).collection("notificaciones").document()
                val notif = Notification(
                    id = notifRef.id,
                    tipo = "postulacion_recibida",
                    emisor = uid,
                    receptor = solicitud.representanteUid,
                    timestamp = System.currentTimeMillis(),
                    data = mapOf("solicitudId" to solicitud.id, "postulacionId" to id)
                )
                notifRef.set(notif)

                try {
                    val chatId = if (uid < solicitud.representanteUid) "${uid}_${solicitud.representanteUid}" else "${solicitud.representanteUid}_$uid"
                    val chatMsgRef = com.google.firebase.database.FirebaseDatabase.getInstance().reference
                        .child("messages").child(chatId).push()
                    
                    val chatMsg = mapOf(
                        "id" to (chatMsgRef.key ?: UUID.randomUUID().toString()),
                        "senderId" to uid,
                        "text" to "Se realizó una postulación de servicio para ${solicitud.nombrePaciente}",
                        "type" to "aviso_postulacion",
                        "metadata" to mapOf(
                            "solicitudId" to solicitud.id,
                            "postulacionId" to id
                        ),
                        "timestamp" to System.currentTimeMillis(),
                        "readBy" to mapOf(uid to true)
                    )
                    chatMsgRef.setValue(chatMsg).await()
                } catch (e: Exception) { }
                
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                error = mensajeError(e, "No se pudo enviar la postulación. Intenta nuevamente.")
            } finally {
                _isLoading.value = false
                onReady(error)
            }
        }
    }

    fun rechazarPostulacion(postulacion: PostulacionCuidado) {
        viewModelScope.launch {
            try {
                db.collection("postulaciones").document(postulacion.id).update("estado", "rechazada").await()
            } catch (e: Exception) { }
        }
    }

    fun aceptarCuidador(solicitud: SolicitudCuidado, postulacion: PostulacionCuidado, onReady: () -> Unit) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val myUid = solicitud.representanteUid
                val targetUid = postulacion.cuidadorUid
                val perfilCuidador = db.collection("perfiles").document(targetUid).get().await()
                    .toObject(UserData::class.java)
                val nombreCuidador = postulacion.cuidadorNombre.ifBlank {
                    listOfNotNull(perfilCuidador?.nombre, perfilCuidador?.apellido_pa).joinToString(" ").trim()
                }
                val fotoCuidador = postulacion.cuidadorFoto.ifBlank { perfilCuidador?.fotoUrl.orEmpty() }
                val vinculoId = if (myUid < targetUid) "${myUid}_$targetUid" else "${targetUid}_$myUid"
                
                val vinculo = mapOf(
                    "id" to vinculoId,
                    "uid1" to (if (myUid < targetUid) myUid else targetUid),
                    "uid2" to (if (myUid < targetUid) targetUid else myUid),
                    "uids" to listOf(myUid, targetUid),
                    "solicitante" to myUid,
                    "estado" to "aceptado",
                    "fecha" to System.currentTimeMillis()
                )
                db.collection("vinculos").document(vinculoId).set(vinculo).await()

                db.collection("solicitudes").document(solicitud.id).update(
                    mapOf(
                        "cuidadorUid" to targetUid,
                        "cuidadorNombre" to nombreCuidador,
                        "cuidadorFoto" to fotoCuidador,
                        "estado" to "cerrada",
                        "aceptadoAt" to Timestamp.now()
                    )
                ).await()

                db.collection("postulaciones").document(postulacion.id).update("estado", "aceptada").await()

                val otherPostulaciones = db.collection("postulaciones")
                    .whereEqualTo("solicitudId", solicitud.id)
                    .get().await()
                
                for (doc in otherPostulaciones.documents) {
                    if (doc.id != postulacion.id) {
                        doc.reference.update("estado", "rechazada").await()
                    }
                }

                suspend fun notificar(uid: String, tipo: String, emisor: String, data: Map<String, String>) {
                    val ref = db.collection("usuarios").document(uid).collection("notificaciones").document()
                    ref.set(Notification(
                        id = ref.id, tipo = tipo, emisor = emisor, receptor = uid,
                        timestamp = System.currentTimeMillis(), data = data
                    )).await()
                }
                val payload = mapOf("solicitudId" to solicitud.id, "vinculoId" to vinculoId)
                notificar(targetUid, "postulacion_aceptada", myUid, payload)
                notificar(myUid, "cuidador_asignado", targetUid, payload)

                onReady()
            } catch (e: Exception) { } finally {
                _isLoading.value = false
            }
        }
    }

    /** Una reseña editable por representante y cuidador. */
    fun calificarServicio(
        historialId: String,
        notas: Map<String, Int>,
        observacion: String,
        onResult: (String?) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                FirebaseFunctionsApi.calificarServicio(historialId, notas, observacion.trim().take(500))
                onResult(null)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onResult(mensajeError(e, "No se pudo guardar la calificación."))
            }
        }
    }

    fun observarSolicitud(solicitudId: String): Flow<SolicitudCuidado?> = callbackFlow {
        val reg = db.collection("solicitudes").document(solicitudId)
            .addSnapshotListener { snapshot, error ->
                if (error == null) {
                    trySend(snapshot?.toObject(SolicitudCuidado::class.java))
                }
            }
        awaitClose { reg.remove() }
    }

    private data class HistorialCambios(val modificaciones: List<ModificacionHorario> = emptyList())

    fun observarHistorialCambios(solicitudId: String): Flow<List<ModificacionHorario>?> = callbackFlow {
        val registro = db.collection("solicitudes").document(solicitudId)
            .collection("cambios_horario").document("historial")
            .addSnapshotListener { snapshot, error ->
                if (error == null) trySend(snapshot?.toObject(HistorialCambios::class.java)?.modificaciones)
            }
        awaitClose { registro.remove() }
    }

    fun observarTurnosContrato(solicitud: SolicitudCuidado): Flow<List<Turno>> = callbackFlow {
        val cuenta = com.example.cuidaleapp.utils.AppDiskCacheStore.cuentaActual()
        val campo = when {
            cuenta == null -> null
            cuenta == solicitud.representanteUid -> "representanteUid"
            cuenta == solicitud.cuidadorUid -> "cuidadorUid"
            else -> null
        }
        if (cuenta == null || campo == null) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val cache = com.example.cuidaleapp.utils.AppDiskCacheStore
        val solicitudId = solicitud.id
        trySend(cache.loadTurnos(solicitudId, cuenta))

        val reg = db.collection("turnos")
            .whereEqualTo("solicitudId", solicitudId)
            .whereEqualTo(campo, cuenta)
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snapshot, error ->
                if (cuenta != cache.cuentaActual()) return@addSnapshotListener
                if (error?.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    cache.quitarTurnos(solicitudId, cuenta)
                    trySend(emptyList())
                }
                if (error == null && snapshot != null && !snapshot.metadata.isFromCache) {
                    val list = snapshot.toObjects(Turno::class.java).sortedByDescending { it.fecha }
                    cache.saveTurnos(solicitudId, list, cuenta)
                    trySend(list)
                }
            }
        awaitClose { reg.remove() }
    }

    fun proponerModificacionHorario(
        solicitud: SolicitudCuidado,
        modificacion: ModificacionHorario,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (solicitud.cuidadorUid.isNullOrBlank()) {
            onError("Asigna un cuidador antes de gestionar propuestas.")
            return
        }
        viewModelScope.launch {
            try {
                com.example.cuidaleapp.utils.FirebaseFunctionsApi.proponerCambioHorario(solicitud.id, modificacion)
                onSuccess()
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "No se pudo enviar la solicitud de cambio")
            }
        }
    }

    fun responderModificacionHorario(
        solicitud: SolicitudCuidado,
        modificacionId: String,
        acepta: Boolean,
        motivoRespuesta: String? = null,
        cerrarHilo: Boolean = false,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (solicitud.cuidadorUid.isNullOrBlank()) {
            onError("Asigna un cuidador antes de gestionar propuestas.")
            return
        }
        viewModelScope.launch {
            try {
                com.example.cuidaleapp.utils.FirebaseFunctionsApi.responderCambioDia(
                    solicitud.id, modificacionId, acepta, motivoRespuesta, cerrarHilo
                )
                onSuccess()
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "No se pudo responder la modificación")
            }
        }
    }

    fun guardarConfiguracionFeriado(
        solicitud: SolicitudCuidado,
        config: FeriadoConfig,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val uid = currentUid ?: return
        viewModelScope.launch {
            try {
                val nuevoMapa = solicitud.configuracionFeriados.toMutableMap()
                nuevoMapa[config.fecha] = config
                val updates = hashMapOf<String, Any>("configuracionFeriados" to nuevoMapa)
                if (uid == solicitud.representanteUid) {
                    val tipoDur = solicitud.resolvedTipoDuracion()
                    val inicio = HorarioUtils.timestampToLocalDate(solicitud.fechaInicio) ?: HorarioUtils.hoyChile()
                    val fin = HorarioUtils.timestampToLocalDate(solicitud.fechaFin)
                    val diasBase = solicitud.diasPlanificados.mapNotNull { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }.toSet()
                    val nuevosDias = HorarioUtils.generarDiasPlanificadosIniciales(
                        tipo = tipoDur,
                        inicio = inicio,
                        fin = fin,
                        diasPuntuales = diasBase,
                        patron = solicitud.patronSemanal,
                        configuracionFeriados = nuevoMapa,
                        modificaciones = solicitud.modificaciones
                    )
                    if (nuevosDias.isNotEmpty()) updates["diasPlanificados"] = nuevosDias
                }
                db.collection("solicitudes").document(solicitud.id).update(updates).await()

                val cuidador = solicitud.cuidadorUid
                if (!cuidador.isNullOrBlank() && cuidador != uid) {
                    enviarNotificacionUsuario(
                        targetUid = cuidador,
                        tipo = "feriado_configurado",
                        emisorUid = uid,
                        data = mapOf(
                            "solicitudId" to solicitud.id,
                            "titulo" to "Feriado ${config.nombre} (${config.fecha})",
                            "body" to "El representante actualizó la atención para este feriado."
                        )
                    )
                }
                onSuccess()
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "Error al guardar feriado")
            }
        }
    }

    fun proponerFrecuenciaPago(
        solicitud: SolicitudCuidado,
        nuevaFrecuencia: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val uid = currentUid ?: return
        if (solicitud.cuidadorUid.isNullOrBlank()) {
            onError("Asigna un cuidador antes de gestionar propuestas.")
            return
        }
        viewModelScope.launch {
            try {
                val esRep = uid == solicitud.representanteUid
                val updates = hashMapOf<String, Any?>(
                    "frecuenciaPagoPropuesta" to nuevaFrecuencia,
                    "frecuenciaPagoAceptadaRepresentante" to esRep,
                    "frecuenciaPagoAceptadaCuidador" to !esRep
                )
                db.collection("solicitudes").document(solicitud.id).update(updates).await()
                val otroUid = if (esRep) solicitud.cuidadorUid else solicitud.representanteUid
                if (!otroUid.isNullOrBlank()) {
                    enviarMensajeChatTexto(
                        emisorUid = uid,
                        receptorUid = otroUid,
                        texto = "Propongo cambiar la frecuencia de pago del servicio a: ${HorarioUtils.labelFrecuenciaPago(nuevaFrecuencia)}."
                    )
                }
                onSuccess()
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "Error al proponer frecuencia de pago")
            }
        }
    }

    fun responderFrecuenciaPago(
        solicitud: SolicitudCuidado,
        acepta: Boolean,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val uid = currentUid ?: return
        if (solicitud.cuidadorUid.isNullOrBlank()) {
            onError("Asigna un cuidador antes de gestionar propuestas.")
            return
        }
        viewModelScope.launch {
            try {
                val propuesta = solicitud.frecuenciaPagoPropuesta ?: solicitud.frecuenciaPago
                val updates = if (acepta) {
                    hashMapOf<String, Any?>(
                        "frecuenciaPago" to propuesta,
                        "frecuenciaPagoPropuesta" to null,
                        "frecuenciaPagoAceptadaRepresentante" to true,
                        "frecuenciaPagoAceptadaCuidador" to true
                    )
                } else {
                    hashMapOf<String, Any?>(
                        "frecuenciaPagoPropuesta" to null,
                        "frecuenciaPagoAceptadaRepresentante" to true,
                        "frecuenciaPagoAceptadaCuidador" to true
                    )
                }
                db.collection("solicitudes").document(solicitud.id).update(updates).await()
                val otroUid = if (uid == solicitud.representanteUid) solicitud.cuidadorUid else solicitud.representanteUid
                if (!otroUid.isNullOrBlank()) {
                    enviarMensajeChatTexto(
                        emisorUid = uid,
                        receptorUid = otroUid,
                        texto = if (acepta) "Acepté la frecuencia de pago: ${HorarioUtils.labelFrecuenciaPago(propuesta)}."
                        else "Rechacé la propuesta de cambio de frecuencia de pago."
                    )
                }
                onSuccess()
            } catch (e: Exception) {
                onError(e.localizedMessage ?: "Error al responder frecuencia de pago")
            }
        }
    }

    private fun enviarNotificacionUsuario(
        targetUid: String,
        tipo: String,
        emisorUid: String,
        data: Map<String, String>
    ) {
        val notifRef = db.collection("usuarios").document(targetUid).collection("notificaciones").document()
        val notif = Notification(
            id = notifRef.id,
            tipo = tipo,
            emisor = emisorUid,
            receptor = targetUid,
            timestamp = System.currentTimeMillis(),
            data = data
        )
        notifRef.set(notif)
    }

    private suspend fun enviarMensajeChatTexto(
        emisorUid: String,
        receptorUid: String,
        texto: String
    ) {
        try {
            val chatId = if (emisorUid < receptorUid) "${emisorUid}_$receptorUid" else "${receptorUid}_$emisorUid"
            val chatMsgRef = com.google.firebase.database.FirebaseDatabase.getInstance().reference
                .child("messages").child(chatId).push()
            val chatMsg = mapOf(
                "id" to (chatMsgRef.key ?: UUID.randomUUID().toString()),
                "senderId" to emisorUid,
                "text" to texto,
                "type" to "text",
                "timestamp" to System.currentTimeMillis(),
                "readBy" to mapOf(emisorUid to true)
            )
            chatMsgRef.setValue(chatMsg).await()
        } catch (_: Exception) { }
    }

    fun cargarPlantillasSolicitud(uid: String) {
        plantillasListener?.remove()
        plantillasListener = db.collection("plantillas_solicitud")
            .whereEqualTo("representanteUid", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val list = snapshot.toObjects(com.example.cuidaleapp.models.PlantillaSolicitud::class.java)
                    .sortedByDescending { it.createdAt }
                _plantillasSolicitud.value = list
            }
    }

    /** Guarda la configuración de horario como plantilla privada del representante. */
    fun guardarPlantillaSolicitud(sol: com.example.cuidaleapp.models.SolicitudCuidado, onComplete: (() -> Unit)? = null) {
        val uid = currentUid ?: return
        if (uid != sol.representanteUid || sol.id.isBlank()) return
        viewModelScope.launch {
            try {
                val plantilla = com.example.cuidaleapp.models.PlantillaSolicitud(
                    id = "${uid}_${sol.id}",
                    titulo = "Configuración ${sol.nombrePaciente.ifBlank { "Solicitud" }}",
                    representanteUid = uid,
                    pacienteFichaId = sol.pacienteFichaId,
                    nombrePaciente = sol.nombrePaciente,
                    fotoPaciente = sol.fotoPaciente,
                    tipoDuracion = sol.tipoDuracion,
                    patronSemanal = sol.patronSemanal,
                    esIndefinido = sol.esIndefinido,
                    horarioStr = sol.horarioStr,
                    periodos = sol.periodos,
                    diasPlanificados = emptyList(),
                    frecuenciaPago = sol.frecuenciaPago,
                    configuracionFeriados = sol.configuracionFeriados,
                    exigirFotoTareas = sol.exigirFotoTareas,
                    createdAt = System.currentTimeMillis()
                )
                db.collection("plantillas_solicitud").document(plantilla.id).set(plantilla).await()
                onComplete?.invoke()
            } catch (e: Exception) {
                Log.e("SolicitudViewModel", "Error al guardar plantilla de solicitud", e)
            }
        }
    }

    fun accionPrueba(
        solicitudId: String,
        accion: String,
        extra: Map<String, Any?> = emptyMap(),
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                FirebaseFunctionsApi.accionPrueba(solicitudId, accion, extra)
                onSuccess()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError(mensajeError(e, "No se pudo completar la acción del período de prueba."))
            }
        }
    }

    private fun mensajeError(e: Exception, porDefecto: String): String =
        e.localizedMessage?.takeIf { it.isNotBlank() } ?: porDefecto

    /**
     * Término del contrato, siempre validado por el backend.
     * Programado: propuesta con fecha que la otra parte debe aceptar.
     * Inmediato: cierre hoy (unilateral); conserva cobros e historial y queda registrado.
     */
    fun terminarContrato(
        solicitud: com.example.cuidaleapp.models.SolicitudCuidado,
        inmediato: Boolean,
        fecha: String,
        motivo: String,
        onSuccess: (finalizado: Boolean) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val motivoLimpio = motivo.trim().take(300)
                if (inmediato) {
                    FirebaseFunctionsApi.terminarContratoInmediato(solicitud.id, motivoLimpio)
                } else {
                    FirebaseFunctionsApi.gestionarTermino(solicitud.id, accion = "proponer_termino", fecha = fecha, motivo = motivoLimpio)
                }
                guardarPlantillaSolicitud(solicitud)
                onSuccess(inmediato)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError(mensajeError(e, "No se pudo procesar el término del contrato."))
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun responderTermino(
        solicitudId: String,
        propuestaId: String,
        acepta: Boolean,
        motivo: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                FirebaseFunctionsApi.gestionarTermino(
                    solicitudId,
                    accion = if (acepta) "aceptar_termino" else "revisar_termino",
                    motivo = motivo.trim().take(300),
                    propuestaId = propuestaId
                )
                onSuccess()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError(mensajeError(e, "No se pudo responder la propuesta de término."))
            }
        }
    }

    fun proponerExtension(
        solicitudId: String,
        tipo: String,
        fecha: String?,
        dias: List<String>,
        motivo: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                FirebaseFunctionsApi.proponerExtension(solicitudId, tipo, fecha, dias, motivo.trim().take(300))
                onSuccess()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError(mensajeError(e, "No se pudo enviar la propuesta de extensión."))
            }
        }
    }

    fun responderExtension(
        solicitudId: String,
        propuestaId: String,
        acepta: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                FirebaseFunctionsApi.responderExtension(solicitudId, propuestaId, acepta)
                onSuccess()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onError(mensajeError(e, "No se pudo responder la extensión."))
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        solicitudesListener?.remove()
        postulacionesListener?.remove()
        cuidadorSolicitudesListener?.remove()
        misPostulacionesListener?.remove()
        historialListener?.remove()
        plantillasListener?.remove()
    }
}
