package com.example.cuidaleapp.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cuidaleapp.data.UserSession
import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.utils.AppCacheManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MenuViewModel(application: Application) : AndroidViewModel(application) {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val prefs = application.getSharedPreferences("cuidale_prefs", Context.MODE_PRIVATE)
    private val userSession = UserSession(application)

    private fun perfilLocal(uid: String?): UserData =
        userSession.getUser().takeIf { uid != null && it.uid == uid } ?: UserData()

    private val _userData = MutableStateFlow(perfilLocal(auth.currentUser?.uid))
    val userData: StateFlow<UserData> = _userData.asStateFlow()

    private val _isLoggedOut = MutableStateFlow(false)
    val isLoggedOut: StateFlow<Boolean> = _isLoggedOut.asStateFlow()

    val isDarkMode: StateFlow<Boolean> get() = com.example.cuidaleapp.ui.theme.ThemeManager.isDarkMode

    private var myProfileListener: ListenerRegistration? = null

    init {
        com.example.cuidaleapp.ui.theme.ThemeManager.ensureInit(application)
        startMyProfileListener()
    }

    private fun startMyProfileListener() {
        val uid = auth.currentUser?.uid ?: return
        myProfileListener?.remove()

        myProfileListener = db.collection("usuarios").document(uid)
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val user = snapshot.toObject(UserData::class.java)?.copy(uid = uid)
                if (user != null) {
                    userSession.saveUser(user)
                    _userData.value = user
                }
            }
    }

    fun toggleTheme() {
        com.example.cuidaleapp.ui.theme.ThemeManager.toggleTheme()
    }

    fun updateUserData() {
        val uid = auth.currentUser?.uid ?: return
        viewModelScope.launch {
            try {
                val doc = db.collection("usuarios").document(uid).get().await()
                val remoteUser = doc.toObject(UserData::class.java)?.copy(uid = uid)
                if (remoteUser != null) {
                    userSession.saveUser(remoteUser)
                    _userData.value = remoteUser
                } else {
                    _userData.value = perfilLocal(auth.currentUser?.uid)
                }
            } catch (e: Exception) {
                _userData.value = perfilLocal(auth.currentUser?.uid)
            }
        }
    }

    fun logout() {
        val uid = auth.currentUser?.uid
        auth.signOut()
        userSession.clear()
        AppCacheManager.clearAllExceptTheme(getApplication())
        if (uid != null) com.example.cuidaleapp.utils.ChatCacheStore.clearForUser(uid)
        else com.example.cuidaleapp.utils.ChatCacheStore.clearAll()
        _isLoggedOut.value = true
    }

    fun resetPassword(email: String) {
        if (email.isNotBlank()) {
            auth.sendPasswordResetEmail(email)
        }
    }

    override fun onCleared() {
        super.onCleared()
        myProfileListener?.remove()
    }
}
