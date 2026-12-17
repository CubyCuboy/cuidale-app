package com.example.cuidaleapp.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.cuidaleapp.ui.components.setVerifiedContent as setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.cuidaleapp.ui.screens.RegisterScreen
import com.example.cuidaleapp.ui.components.CuidaleAppRoot
import com.example.cuidaleapp.viewmodel.RegisterViewModel
import com.example.cuidaleapp.viewmodel.LoginViewModel

class RegisterActivity : ComponentActivity() {
    private val registerViewModel: RegisterViewModel by viewModels()
    private val loginViewModel: LoginViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val isExternal = intent.getBooleanExtra("IS_EXTERNAL", false)
        val externalEmail = intent.getStringExtra("EXTERNAL_EMAIL") ?: ""
        val externalUid = intent.getStringExtra("EXTERNAL_UID") ?: ""
        val externalProvider = intent.getStringExtra("EXTERNAL_PROVIDER") ?: ""
        val externalDisplayName = intent.getStringExtra("EXTERNAL_DISPLAY_NAME") ?: ""
        val externalPhotoUrl = intent.getStringExtra("EXTERNAL_PHOTO_URL") ?: ""

        setContent {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                if (isExternal) registerViewModel.initExternal(externalEmail, externalUid, externalProvider, externalDisplayName, externalPhotoUrl)
            }
            val isDark by loginViewModel.isDarkMode.collectAsState()
            
            CuidaleAppRoot(darkTheme = isDark) {
                RegisterScreen(
                    viewModel = registerViewModel,
                    isExternal = isExternal,
                    onNavigateBack = { finish() },
                    onFinish = {
                        val targetActivity = if (isExternal) MenuActivity::class.java else LoginActivity::class.java
                        val intent = Intent(this@RegisterActivity, targetActivity).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        }
                        startActivity(intent)
                        finish()
                    }
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
    }
}
