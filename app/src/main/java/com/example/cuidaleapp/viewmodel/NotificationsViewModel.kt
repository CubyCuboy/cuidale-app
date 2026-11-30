package com.example.cuidaleapp.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.Notification
import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.utils.InAppNotification
import com.example.cuidaleapp.utils.InAppNotificationCenter
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class NotificationsViewModel(application: Application) : AndroidViewModel(application) {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val app = application

    private val _notifications = MutableStateFlow<List<Notification>>(emptyList())
    val notifications: StateFlow<List<Notification>> = _notifications

    private val _unreadCount = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unreadCount

    private val _users = MutableStateFlow<Map<String, UserData>>(emptyMap())
    val users: StateFlow<Map<String, UserData>> = _users
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading
    private val _loadError = MutableStateFlow(false)
    val loadError: StateFlow<Boolean> = _loadError
    private val _actionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = _actionError

    private var listenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null
    private var userDocRef: DocumentReference? = null
    private var currentLoad = 0
    private var initialLoadDone = false

    init {
        listenNotifications()
    }

    private fun listenNotifications() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            _loading.value = false
            _loadError.value = true
            return
        }
        val load = ++currentLoad
        listenerRegistration?.remove()
        initialLoadDone = false
        _loading.value = true
        _loadError.value = false
        userDocRef = null

        db.collection("usuarios").whereEqualTo("uid", uid).get().addOnSuccessListener { query ->
            if (load != currentLoad) return@addOnSuccessListener
            val ref = query.documents.firstOrNull()?.reference
            if (ref == null) {
                _loading.value = false
                _loadError.value = true
                return@addOnSuccessListener
            }
            userDocRef = ref
            listenerRegistration = ref.collection("notificaciones")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .addSnapshotListener { snapshot, e ->
                    if (load != currentLoad) return@addSnapshotListener
                    _loading.value = false
                    _loadError.value = e != null
                    if (e != null) return@addSnapshotListener
                    val list = snapshot?.documents.orEmpty().mapNotNull { doc ->
                        doc.toObject(Notification::class.java)?.copy(id = doc.id)
                    }
                    val previous = _notifications.value
                    _notifications.value = list
                    _unreadCount.value = list.count { !it.leida }
                    fetchUsers(list)
                    // La primera carga no debe emitir in-app (son notificaciones previas),
                    // solo las que llegan en vivo después.
                    if (initialLoadDone) {
                        emitNewAsInApp(previous, list)
                    } else {
                        initialLoadDone = true
                    }
                }
        }.addOnFailureListener {
            if (load == currentLoad) {
                _loading.value = false
                _loadError.value = true
            }
        }
    }

    fun retry() = listenNotifications()

    fun clearActionError() {
        _actionError.value = null
    }

    private fun emitNewAsInApp(previous: List<Notification>, current: List<Notification>) {
        val previousIds = previous.asSequence().map { it.id }.toSet()
        val inChat = com.example.cuidaleapp.utils.AppNavigationState.currentScreen.value == "CHAT"
        val activeChatId = com.example.cuidaleapp.utils.AppNavigationState.activeChatId.value
        current
            .asSequence()
            .filter { (it.tipo != "generica") && !it.leida && (it.id !in previousIds) }
            .filter { notification ->
                if (notification.tipo == "nuevo_mensaje" && inChat) {
                    val chatId = notification.data["chatId"]
                    chatId != activeChatId
                } else {
                    true
                }
            }
            .forEach { notification ->
                val content = contentFor(notification)
                val senderUser = _users.value[notification.emisor]
                val enrichedPayload = notification.data + mapOf(
                    "notifId" to notification.id,
                    "emisorFoto" to (notification.data["emisorFoto"] ?: (senderUser?.fotoUrl ?: ""))
                )
                InAppNotificationCenter.show(
                    InAppNotification(
                        tipo = notification.tipo,
                        title = content.first,
                        body = content.second,
                        targetScreen = com.example.cuidaleapp.utils.NotificationTemplates
                            .resolve(app, notification.tipo, notification.data).targetScreen,
                        payload = enrichedPayload
                    )
                )
            }
    }

    private fun contentFor(notification: Notification): Pair<String, String> {
        // Para notificaciones de chat, enriquecer con el nombre del remitente,
        // el nombre del chat (contacto) y la hora.
        if (notification.tipo == "nuevo_mensaje") {
            val senderName = notification.data["emisorNombre"]
                ?: _users.value[notification.emisor]?.nombre
                ?: app.getString(R.string.notification_chat_default_sender)
            val chatName = notification.data["chatNombre"]
                ?: _users.value[notification.emisor]?.nombre
                ?: app.getString(R.string.notification_chat_room_fallback)
            val text = notification.data["text"]
                ?: notification.data["body"]
                ?: app.getString(R.string.notification_chat_new_message)
            val time = formatNotifHour(notification.timestamp)
            val title = app.getString(R.string.notif_chat_title, senderName)
            val body = app.getString(R.string.notif_chat_detail, chatName, text, time)
            return title to body
        }
        val resolved = com.example.cuidaleapp.utils.NotificationTemplates.resolve(app, notification.tipo, notification.data)
        return resolved.title to resolved.body
    }

    private fun formatNotifHour(timestamp: Long): String {
        return try {
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(timestamp))
        } catch (_: Exception) {
            ""
        }
    }

    private fun fetchUsers(notifications: List<Notification>) {
        val uids = notifications.asSequence().filter { it.tipo == "nuevo_mensaje" }.map { it.emisor }
            .distinct().filter { it.isNotBlank() && it != "sistema" && !_users.value.containsKey(it) }.toList()
        if (uids.isEmpty()) return

        uids.forEach { targetUid ->
            db.collection("usuarios").whereEqualTo("uid", targetUid).get().addOnSuccessListener { query ->
                if (!query.isEmpty) {
                    val user = query.documents[0].toObject(UserData::class.java) ?: return@addOnSuccessListener
                    _users.value += targetUid to user
                }
            }
        }
    }

    /**
     * Ejecuta una acción sobre el documento canónico del usuario (evita el documento
     * fantasma temporal por uid, que puede no tener notificaciones).
     */
    private fun runOnCanonicalUserDoc(uid: String, action: (com.google.firebase.firestore.DocumentReference) -> Unit) {
        db.collection("usuarios").whereEqualTo("uid", uid).get()
            .addOnSuccessListener { query ->
                if (query.isEmpty) return@addOnSuccessListener
                val docs = query.documents
                val canonical = docs.firstOrNull { it.getBoolean("completado") == true || !it.getString("rut").isNullOrBlank() }
                    ?: docs.first()
                action(canonical.reference)
            }
    }

    fun markAsRead(notificationId: String) {
        val uid = auth.currentUser?.uid ?: return
        _notifications.value = _notifications.value.map {
            if (it.id == notificationId) it.copy(leida = true) else it
        }
        _unreadCount.value = _notifications.value.count { !it.leida }
        com.example.cuidaleapp.utils.InAppNotificationCenter.dismiss(notificationId)

        val ref = userDocRef
        if (ref != null) {
            ref.collection("notificaciones").document(notificationId).update("leida", true)
            return
        }
        runOnCanonicalUserDoc(uid) { ref ->
            ref.collection("notificaciones").document(notificationId).update("leida", true)
        }
    }

    fun markAllAsRead() = markNotificationsAsRead(_notifications.value)

    fun markNotificationsAsRead(notifications: List<Notification>) {
        val ref = userDocRef ?: return
        val ids = notifications.asSequence().filterNot { it.leida }.map { it.id }.filter { it.isNotBlank() }.toList()
        _notifications.value = _notifications.value.map { it.copy(leida = true) }
        _unreadCount.value = 0
        ids.forEach { com.example.cuidaleapp.utils.InAppNotificationCenter.dismiss(it) }

        ids.distinct().chunked(450).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { id -> batch.update(ref.collection("notificaciones").document(id), "leida", true) }
            batch.commit().addOnFailureListener { _actionError.value = "No se pudieron marcar todos los avisos como leídos." }
        }
    }

    fun deleteNotification(notificationId: String) {
        deleteNotifications(listOf(notificationId))
    }

    fun deleteNotifications(ids: List<String>, delayMillis: Long = 0) {
        val ref = userDocRef ?: return
        val uid = auth.currentUser?.uid ?: return
        _notifications.value = _notifications.value.filterNot { it.id in ids }
        _unreadCount.value = _notifications.value.count { !it.leida }
        ids.forEach { com.example.cuidaleapp.utils.InAppNotificationCenter.dismiss(it) }

        viewModelScope.launch {
            delay(delayMillis)
            if (auth.currentUser?.uid != uid) return@launch
            ids.filter(String::isNotBlank).distinct().chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id -> batch.delete(ref.collection("notificaciones").document(id)) }
                batch.commit().addOnFailureListener { _actionError.value = "No se pudieron eliminar todos los avisos seleccionados." }
            }
        }
    }

    fun markChatGroupAsRead(chatId: String) {
        val uid = auth.currentUser?.uid ?: return
        _notifications.value = _notifications.value.filterNot {
            it.tipo == "nuevo_mensaje" && it.data["chatId"] == chatId
        }
        _unreadCount.value = _notifications.value.count { !it.leida }

        runOnCanonicalUserDoc(uid) { ref ->
            ref.collection("notificaciones")
                .whereEqualTo("tipo", "nuevo_mensaje")
                .whereEqualTo("data.chatId", chatId)
                .get()
                .addOnSuccessListener { snapshot ->
                    if (snapshot.isEmpty) return@addOnSuccessListener
                    val batch = db.batch()
                    snapshot.documents.forEach { batch.delete(it.reference) }
                    batch.commit()
                }
        }
        // Marcar como leídos los mensajes en Realtime Database de forma robusta.
        if (chatId.isNotBlank()) {
            com.google.firebase.database.FirebaseDatabase.getInstance().reference
                .child("messages").child(chatId)
                .get()
                .addOnSuccessListener { snapshot ->
                    snapshot.children.forEach { child ->
                        val senderId = child.child("senderId").getValue(String::class.java)
                        if (senderId != null && senderId != uid) {
                            child.ref.child("readBy").child(uid).setValue(true)
                        }
                    }
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        listenerRegistration?.remove()
        currentLoad++
    }
}
