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
import com.google.firebase.firestore.SetOptions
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
            val query = db.collection("usuarios").whereEqualTo("uid", uid).get().await()
            val role = if (!query.isEmpty) query.documents[0].getString("rol") ?: "" else ""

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
        val query = if (role == "representante") {
            db.collection("historial_servicios")
                .whereEqualTo("representanteUid", uid)
                .whereEqualTo("eliminadoPorRepresentante", false)
        } else {
            db.collection("historial_servicios")
                .whereEqualTo("cuidadorUid", uid)
                .whereEqualTo("eliminadoPorCuidador", false)
        }
        
        historialListener = query.addSnapshotListener { snapshot, _ ->
            if (snapshot != null) {
                _historial.value = snapshot.toObjects(HistorialServicio::class.java)
                    .sortedByDescending { it.fechaTermino }
            }
        }
    }

    private fun listenAsRepresentante(uid: String) {
        solicitudesListener?.remove()
        solicitudesListener = db.collection("solicitudes")
            .whereEqualTo("representanteUid", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null) {
                    val list = snapshot.toObjects(SolicitudCuidado::class.java)
                        .filter { it.estado != "finalizada" }
                        .sortedByDescending { it.createdAt }
                    _misSolicitudes.value = list
                    cargarFotosRepresentantes(list.map { it.representanteUid })

                    listenToPostulaciones(list.map { it.id })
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
                    val snap = db.collection("usuarios").whereIn("uid", chunk).get().await()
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
                val list = snapshot.toObjects(SolicitudCuidado::class.java)
                    .sortedByDescending { it.createdAt }
                _misSolicitudes.value = list
                
                val solIds = list.map { it.id }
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
                    val aceptadas = todas.filter { it.estado == "cerrada" }
                    val dirigidas = todas.filter { it.estado != "cerrada" }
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
                val query = db.collection("usuarios").whereEqualTo("uid", uid).get().await()
                val userDoc = if (!query.isEmpty) query.documents[0] else null
                val repNombre = if (userDoc != null) "${userDoc.getString("nombre")} ${userDoc.getString("apellido_pa")}" else ""
                val repRut = userDoc?.getString("rut") ?: ""
                val repTel = userDoc?.getString("telefono") ?: ""
                val repFoto = userDoc?.getString("fotoUrl") ?: ""

                val id = UUID.randomUUID().toString()
                val solicitud = SolicitudCuidado(
                    id = id,
                    representanteUid = uid,
                    representanteNombre = repNombre,
                    representanteRut = repRut,
                    representanteTelefono = repTel,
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
                    acuerdoAceptadoRepresentante = (estadoAcuerdo == "acordado"),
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
                    frecuenciaPagoAceptadaCuidador = (cuidadorUid != null && estadoAcuerdo == "acordado")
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
        representanteNombre: String,
        representanteFoto: String
    ) {
        try {
            val chatId = if (representanteUid < cuidadorUid) "${representanteUid}_$cuidadorUid" else "${cuidadorUid}_$representanteUid"
            val chatMsgRef = com.google.firebase.database.FirebaseDatabase.getInstance().reference
                .child("messages").child(chatId).push()
            val chatMsg = mapOf(
                "id" to (chatMsgRef.key ?: UUID.randomUUID().toString()),
                "senderId" to representanteUid,
                "text" to "Propuesta de valor por hora: $monto",
                "type" to "negociacion_precio",
                "metadata" to mapOf(
                    "solicitudId" to solicitudId,
                    "monto" to monto.toString(),
                    "emisorNombre" to representanteNombre,
                    "emisorFoto" to representanteFoto
                ),
                "timestamp" to System.currentTimeMillis(),
                "readBy" to mapOf(representanteUid to true)
            )
            chatMsgRef.setValue(chatMsg).await()
        } catch (e: Exception) { }
    }

    /**
     * El cuidador o representante acepta el precio propuesto. Si ambos aceptan,
     * la solicitud queda acordada y lista para iniciar el cuidado.
     */
    fun aceptarPrecio(solicitudId: String, rol: String, onReady: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                val docRef = db.collection("solicitudes").document(solicitudId)
                val snap = docRef.get().await()
                val sol = snap.toObject(SolicitudCuidado::class.java) ?: return@launch
                val esRepresentante = rol == "representante"
                val esCuidador = rol == "cuidador"
                val updates = hashMapOf<String, Any>()
                if (esRepresentante) updates["acuerdoAceptadoRepresentante"] = true
                if (esCuidador) updates["acuerdoAceptadoCuidador"] = true
                val ambosAceptan = (esRepresentante || sol.acuerdoAceptadoCuidador) && (esCuidador || sol.acuerdoAceptadoRepresentante)
                if (ambosAceptan) {
                    updates["estadoAcuerdo"] = "acordado"
                    updates["propuestaPrecio"] = sol.tarifaHora
                    // Solicitud dirigida: al acordar el precio queda activa (cerrada) y
                    // lista para iniciar el cuidado.
                    if (!sol.cuidadorUid.isNullOrBlank()) {
                        updates["estado"] = "cerrada"
                        updates["aceptadoAt"] = Timestamp.now()
                    }
                }
                docRef.update(updates).await()
                onReady()
            } catch (e: Exception) { }
        }
    }

    /**
     * El cuidador o representante propone un nuevo valor. Se actualiza la
     * solicitud y se envía un mensaje al chat con la nueva propuesta.
     */
    fun proponerPrecio(
        solicitudId: String,
        nuevoMonto: Long,
        rol: String,
        emisorNombre: String,
        emisorFoto: String,
        onReady: () -> Unit = {}
    ) {
        if (nuevoMonto <= 0L) return
        viewModelScope.launch {
            try {
                val docRef = db.collection("solicitudes").document(solicitudId)
                val snap = docRef.get().await()
                val sol = snap.toObject(SolicitudCuidado::class.java) ?: return@launch
                val esRepresentante = rol == "representante"
                val updates = hashMapOf<String, Any>(
                    "propuestaPrecio" to nuevoMonto,
                    "tarifaHora" to nuevoMonto,
                    "estadoAcuerdo" to "negociando"
                )
                updates["acuerdoAceptadoRepresentante"] = esRepresentante
                updates["acuerdoAceptadoCuidador"] = !esRepresentante
                docRef.update(updates).await()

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
                        representanteNombre = emisorNombre,
                        representanteFoto = emisorFoto
                    )
                }
                onReady()
            } catch (e: Exception) { }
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
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val updates = hashMapOf<String, Any?>(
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
                db.collection("solicitudes").document(requestId).update(updates).await()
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

    fun postularASolicitud(solicitud: SolicitudCuidado, onReady: () -> Unit) {
        val uid = currentUid ?: return
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val query = db.collection("usuarios").whereEqualTo("uid", uid).get().await()
                val userData = if (!query.isEmpty) query.documents[0].toObject(UserData::class.java) else null
                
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
                
                db.collection("usuarios").whereEqualTo("uid", solicitud.representanteUid).get().addOnSuccessListener { targetQuery ->
                    if (!targetQuery.isEmpty) {
                        val notifRef = targetQuery.documents[0].reference.collection("notificaciones").document()
                        val notif = Notification(
                            id = notifRef.id,
                            tipo = "postulacion_recibida",
                            emisor = uid,
                            receptor = solicitud.representanteUid,
                            timestamp = System.currentTimeMillis(),
                            data = mapOf("solicitudId" to solicitud.id, "postulacionId" to id)
                        )
                        notifRef.set(notif)
                    }
                }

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
            } finally {
                _isLoading.value = false
                onReady()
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
                        "cuidadorNombre" to postulacion.cuidadorNombre,
                        "cuidadorFoto" to postulacion.cuidadorFoto,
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

                db.collection("usuarios").whereEqualTo("uid", targetUid).get().addOnSuccessListener { targetQuery ->
                    if (!targetQuery.isEmpty) {
                        val notifRef = targetQuery.documents[0].reference.collection("notificaciones").document()
                        val notif = Notification(
                            id = notifRef.id,
                            tipo = "postulacion_aceptada",
                            emisor = myUid,
                            receptor = targetUid,
                            timestamp = System.currentTimeMillis(),
                            data = mapOf("solicitudId" to solicitud.id, "vinculoId" to vinculoId)
                        )
                        notifRef.set(notif)
                    }
                }

                onReady()
            } catch (e: Exception) { } finally {
                _isLoading.value = false
            }
        }
    }

    fun eliminarDelHistorial(histId: String, role: String) {
        val field = if (role == "representante") "eliminadoPorRepresentante" else "eliminadoPorCuidador"
        db.collection("historial_servicios").document(histId).update(field, true)
    }

    fun borrarTodoElHistorial(role: String) {
        val uid = currentUid ?: return
        val field = if (role == "representante") "eliminadoPorRepresentante" else "eliminadoPorCuidador"
        val queryField = if (role == "representante") "representanteUid" else "cuidadorUid"
        
        viewModelScope.launch {
            try {
                val snapshot = db.collection("historial_servicios")
                    .whereEqualTo(queryField, uid)
                    .get().await()
                for (doc in snapshot.documents) {
                    doc.reference.update(field, true).await()
                }
            } catch (e: Exception) { }
        }
    }

    fun calificarServicio(historialId: String, calificacion: Double, observacion: String) {
        viewModelScope.launch {
            try {
                val histDoc = db.collection("historial_servicios").document(historialId).get().await()
                if (!histDoc.exists()) return@launch

                val myUid = auth.currentUser?.uid ?: return@launch
                val repUid = histDoc.getString("representanteUid") ?: ""
                val cuidadorUid = histDoc.getString("cuidadorUid") ?: ""
                val repNombre = histDoc.getString("representanteNombre") ?: "Representante"
                val cuidadorNombre = histDoc.getString("cuidadorNombre") ?: "Cuidador"

                val isRepresentative = myUid == repUid
                val isCaregiver = myUid == cuidadorUid

                val targetUid: String
                val authorName: String

                if (isRepresentative && cuidadorUid.isNotBlank()) {
                    targetUid = cuidadorUid
                    authorName = repNombre
                    histDoc.reference.update(
                        mapOf(
                            "calificacion" to calificacion,
                            "observacionCalificacion" to observacion
                        )
                    ).await()
                } else if (isCaregiver && repUid.isNotBlank()) {
                    targetUid = repUid
                    authorName = cuidadorNombre
                    histDoc.reference.update(
                        mapOf(
                            "calificacionCuidador" to calificacion,
                            "observacionCuidador" to observacion
                        )
                    ).await()
                } else {
                    return@launch
                }

                if (targetUid.isNotBlank()) {
                    val resenaId = UUID.randomUUID().toString()
                    db.collection("fichas").document(targetUid).collection("resenas").document(resenaId).set(
                        mapOf(
                            "autorNombre" to authorName,
                            "calificacion" to calificacion,
                            "comentario" to observacion,
                            "fecha" to Timestamp.now(),
                            "historialId" to historialId
                        )
                    ).await()

                    val resenasSnapshot = db.collection("fichas").document(targetUid)
                        .collection("resenas").get().await()
                    val notas = resenasSnapshot.documents.mapNotNull { it.getDouble("calificacion") }
                    val promedio = if (notas.isNotEmpty()) notas.average().toFloat() else 0.0f
                    val total = resenasSnapshot.size()

                    val fichaRef = db.collection("fichas").document(targetUid)
                    try {
                        fichaRef.update(
                            mapOf(
                                "rating_promedio" to promedio,
                                "total_resenas" to total
                            )
                        ).await()
                    } catch (e: Exception) {
                        fichaRef.set(
                            mapOf(
                                "rating_promedio" to promedio,
                                "total_resenas" to total
                            ),
                            SetOptions.merge()
                        ).await()
                    }

                    // Notificar al receptor sobre la nueva calificación
                    val data = mutableMapOf(
                        "titulo" to "Nueva calificación",
                        "body" to "$authorName te calificó con ${calificacion} ★",
                        "calificacion" to calificacion.toString()
                    )
                    val notif = Notification(
                        id = UUID.randomUUID().toString(),
                        tipo = "nueva_calificacion",
                        emisor = myUid,
                        receptor = targetUid,
                        timestamp = System.currentTimeMillis(),
                        data = data
                    )
                    db.collection("usuarios").whereEqualTo("uid", targetUid).get().addOnSuccessListener { query ->
                        if (!query.isEmpty) {
                            query.documents[0].reference.collection("notificaciones").document(notif.id).set(notif)
                        }
                    }
                }
            } catch (e: Exception) {
                // Ignorar errores para mantener el comportamiento seguro
            }
        }
    }

    fun migrarCalificacionesHistoricas() {
        val uid = auth.currentUser?.uid ?: return
        viewModelScope.launch {
            try {
                val snapshot = db.collection("historial_servicios")
                    .whereEqualTo("representanteUid", uid)
                    .get().await()
                val fichasActualizar = mutableMapOf<String, MutableList<Pair<Double, String>>>()
                for (doc in snapshot.documents) {
                    val calif = doc.getDouble("calificacion") ?: continue
                    val cuidadorUid = doc.getString("cuidadorUid") ?: continue
                    val historialId = doc.id
                    val autor = doc.getString("representanteNombre") ?: "Representante"
                    val comentario = doc.getString("observacionCalificacion") ?: ""
                    // idempotence: skip if review already exists for this historialId
                    val existente = db.collection("fichas").document(cuidadorUid)
                        .collection("resenas")
                        .whereEqualTo("historialId", historialId)
                        .get().await()
                    if (!existente.isEmpty) continue
                    val fecha = doc.getTimestamp("fechaTermino") ?: doc.getTimestamp("fechaInicio") ?: Timestamp.now()
                    db.collection("fichas").document(cuidadorUid)
                        .collection("resenas").document(UUID.randomUUID().toString())
                        .set(mapOf(
                            "autorNombre" to autor,
                            "calificacion" to calif,
                            "comentario" to comentario,
                            "fecha" to fecha,
                            "historialId" to historialId
                        )).await()
                    val list = fichasActualizar.getOrPut(cuidadorUid) { mutableListOf() }
                    list.add(calif to comentario)
                }
                // recompute aggregates
                for ((cuidadorUid, _) in fichasActualizar) {
                    val resenas = db.collection("fichas").document(cuidadorUid)
                        .collection("resenas").get().await()
                    val notas = resenas.documents.mapNotNull { it.getDouble("calificacion") }
                    val promedio = if (notas.isNotEmpty()) notas.average().toFloat() else 0f
                    val total = notas.size
                    try {
                        db.collection("fichas").document(cuidadorUid)
                            .update(mapOf("rating_promedio" to promedio, "total_resenas" to total)).await()
                    } catch (e: Exception) {
                        db.collection("fichas").document(cuidadorUid)
                            .set(mapOf("rating_promedio" to promedio, "total_resenas" to total), SetOptions.merge()).await()
                    }
                }
            } catch (e: Exception) { }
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

    fun observarTurnosContrato(solicitudId: String): Flow<List<Turno>> = callbackFlow {
        val reg = db.collection("turnos")
            .whereEqualTo("solicitudId", solicitudId)
            .addSnapshotListener { snapshot, error ->
                if (error == null && snapshot != null) {
                    trySend(snapshot.toObjects(Turno::class.java).sortedByDescending { it.fecha })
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
        db.collection("usuarios").whereEqualTo("uid", targetUid).get().addOnSuccessListener { targetQuery ->
            if (!targetQuery.isEmpty) {
                val notifRef = targetQuery.documents[0].reference.collection("notificaciones").document()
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
        }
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
        plantillasListener = db.collection("usuarios")
            .document(uid)
            .collection("plantillas_solicitud")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val list = snapshot.toObjects(com.example.cuidaleapp.models.PlantillaSolicitud::class.java)
                    .sortedByDescending { it.createdAt }
                _plantillasSolicitud.value = list
            }
    }

    fun guardarPlantillaSolicitud(sol: com.example.cuidaleapp.models.SolicitudCuidado, onComplete: (() -> Unit)? = null) {
        val uid = currentUid ?: return
        viewModelScope.launch {
            try {
                val plantillasRef = db.collection("usuarios")
                    .document(uid)
                    .collection("plantillas_solicitud")
                
                val plantillaId = sol.id.ifBlank { UUID.randomUUID().toString() }
                val plantilla = com.example.cuidaleapp.models.PlantillaSolicitud(
                    id = plantillaId,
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
                    diasPlanificados = sol.diasPlanificados,
                    frecuenciaPago = sol.frecuenciaPago,
                    configuracionFeriados = sol.configuracionFeriados,
                    exigirFotoTareas = sol.exigirFotoTareas,
                    createdAt = System.currentTimeMillis()
                )
                
                plantillasRef.document(plantillaId).set(plantilla).await()
                onComplete?.invoke()
            } catch (e: Exception) {
                Log.e("SolicitudViewModel", "Error al guardar plantilla de solicitud", e)
            }
        }
    }

    fun finalizarOCancelarContratoExplicito(
        solicitud: com.example.cuidaleapp.models.SolicitudCuidado,
        motivo: String,
        fechaTerminoPersonalizada: String? = null,
        calificacion: Double? = null,
        observacion: String = "",
        chatViewModel: ChatViewModel? = null,
        onSuccess: () -> Unit,
        onError: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val hoyStr = fechaTerminoPersonalizada?.ifBlank { null }
                    ?: java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
                
                val solRef = db.collection("solicitudes").document(solicitud.id)
                
                solRef.set(
                    mapOf(
                        "estado" to "finalizada",
                        "motivoCierre" to motivo,
                        "fechaEfectivaTermino" to hoyStr
                    ),
                    SetOptions.merge()
                ).await()

                try {
                    FirebaseFunctionsApi.gestionarTermino(
                        solicitudId = solicitud.id,
                        accion = "proponer_termino",
                        fecha = hoyStr,
                        motivo = motivo
                    )
                } catch (_: Exception) { }

                guardarPlantillaSolicitud(solicitud)

                val histDoc = db.collection("historial_servicios").document(solicitud.id)
                val isRep = currentUid == solicitud.representanteUid
                val histData = mutableMapOf<String, Any?>(
                    "id" to solicitud.id,
                    "solicitudId" to solicitud.id,
                    "representanteUid" to solicitud.representanteUid,
                    "representanteNombre" to solicitud.representanteNombre,
                    "cuidadorUid" to solicitud.cuidadorUid,
                    "cuidadorNombre" to solicitud.cuidadorNombre,
                    "pacienteNombre" to solicitud.nombrePaciente,
                    "fechaTermino" to Timestamp.now(),
                    "fechaEfectivaTermino" to hoyStr,
                    "estadoFinal" to "finalizada"
                )
                if (calificacion != null && calificacion > 0) {
                    if (isRep) {
                        histData["calificacion"] = calificacion
                        histData["observacionCalificacion"] = observacion
                    } else {
                        histData["calificacionCuidador"] = calificacion
                        histData["observacionCuidador"] = observacion
                    }
                }
                histDoc.set(histData, SetOptions.merge()).await()

                if (calificacion != null && calificacion > 0) {
                    val targetUid = if (isRep) solicitud.cuidadorUid else solicitud.representanteUid
                    if (!targetUid.isNullOrBlank()) {
                        val calDocRef = db.collection("usuarios")
                            .document(targetUid)
                            .collection("calificaciones")
                            .document(solicitud.id)
                        
                        val autorNombre = if (isRep) solicitud.representanteNombre else solicitud.cuidadorNombre
                        val calData = mapOf(
                            "id" to solicitud.id,
                            "solicitudId" to solicitud.id,
                            "autorUid" to (currentUid ?: ""),
                            "autorNombre" to autorNombre,
                            "calificacion" to calificacion,
                            "observacion" to observacion,
                            "fecha" to Timestamp.now(),
                            "rolAutor" to (if (isRep) "representante" else "cuidador")
                        )
                        calDocRef.set(calData, SetOptions.merge()).await()
                    }
                }

                val targetUid = if (isRep) solicitud.cuidadorUid else solicitud.representanteUid
                if (!targetUid.isNullOrBlank()) {
                    val myUid = currentUid ?: ""
                    val chatId = if (myUid < targetUid) "${myUid}_$targetUid" else "${targetUid}_$myUid"
                    chatViewModel?.limpiarChatPorTerminoContrato(chatId, solicitud, motivo)
                }

                _isLoading.value = false
                onSuccess()
            } catch (e: Exception) {
                _isLoading.value = false
                Log.e("SolicitudViewModel", "Error al finalizar/cancelar contrato", e)
                onError?.invoke(e.localizedMessage ?: "Error al procesar la cancelación")
            }
        }
    }

    fun extenderContrato(
        solicitud: com.example.cuidaleapp.models.SolicitudCuidado,
        nuevaFechaFinMillis: Long?,
        nuevosDiasPlanificados: List<String> = emptyList(),
        hacerIndefinido: Boolean = false,
        onSuccess: () -> Unit,
        onError: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val solRef = db.collection("solicitudes").document(solicitud.id)
                val updates = mutableMapOf<String, Any?>()
                
                if (hacerIndefinido) {
                    updates["esIndefinido"] = true
                    updates["tipoDuracion"] = com.example.cuidaleapp.models.TipoDuracion.INDEFINIDO.name
                    updates["fechaFin"] = null
                } else if (nuevaFechaFinMillis != null && nuevaFechaFinMillis > 0) {
                    updates["fechaFin"] = Timestamp(java.util.Date(nuevaFechaFinMillis))
                    if (solicitud.tipoDuracion == com.example.cuidaleapp.models.TipoDuracion.TEMPORAL_CORTO.name) {
                        updates["tipoDuracion"] = com.example.cuidaleapp.models.TipoDuracion.PLAZO_FIJO.name
                    }
                }

                if (nuevosDiasPlanificados.isNotEmpty()) {
                    val combinados = (solicitud.diasPlanificados + nuevosDiasPlanificados).distinct().sorted()
                    updates["diasPlanificados"] = combinados
                }

                updates["estado"] = if (solicitud.cuidadorUid.isNullOrBlank()) "abierta" else "cerrada"

                solRef.set(updates, SetOptions.merge()).await()

                val isRep = currentUid == solicitud.representanteUid
                val targetUid = if (isRep) solicitud.cuidadorUid else solicitud.representanteUid
                if (!targetUid.isNullOrBlank()) {
                    enviarNotificacionUsuario(
                        targetUid = targetUid,
                        tipo = "extension_contrato",
                        emisorUid = currentUid ?: "",
                        data = mapOf(
                            "solicitudId" to solicitud.id,
                            "titulo" to "Extensión de contrato",
                            "texto" to "Se ha extendido el período de servicio para el paciente ${solicitud.nombrePaciente}"
                        )
                    )
                }

                _isLoading.value = false
                onSuccess()
            } catch (e: Exception) {
                _isLoading.value = false
                Log.e("SolicitudViewModel", "Error al extender contrato", e)
                onError?.invoke(e.localizedMessage ?: "Error al extender el contrato")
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
        misPostulacionesListener?.remove()
        historialListener?.remove()
    }
}
