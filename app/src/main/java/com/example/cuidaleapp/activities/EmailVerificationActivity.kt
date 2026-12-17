package com.example.cuidaleapp.activities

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
import com.example.cuidaleapp.R
import com.example.cuidaleapp.ui.screens.EmailVerificationScreen
import com.example.cuidaleapp.ui.components.CuidaleAppRoot
import com.example.cuidaleapp.viewmodel.EmailVerificationViewModel
import com.example.cuidaleapp.viewmodel.LoginViewModel

class EmailVerificationActivity : ComponentActivity() {
    private val verificationViewModel: EmailVerificationViewModel by viewModels()
    private val loginViewModel: LoginViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialEmail = intent.getStringExtra("email") ?: ""
        val origen = intent.getStringExtra("origen") ?: "login"
        val lockEmail = origen == "configuracion" || origen == "gestion_cuenta"
        setContent {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                if (lockEmail) verificationViewModel.prepareLinkedEmail(initialEmail)
            }
            val isDark by loginViewModel.isDarkMode.collectAsState()
            
            CuidaleAppRoot(darkTheme = isDark) {
                EmailVerificationScreen(
                    isDark = isDark,
                    initialEmail = initialEmail,
                    lockEmail = lockEmail,
                    viewModel = verificationViewModel,
                    onNavigateBack = { finish() },
                    onVerificationSuccess = { finish() },
                    finishLabel = getString(
                        when (origen) {
                            "configuracion" -> R.string.verification_back_to_settings
                            "gestion_cuenta" -> R.string.verification_back_to_account
                            else -> R.string.verification_go_login
                        }
                    )
                )
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
    }
}
