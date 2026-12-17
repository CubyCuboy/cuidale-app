package com.example.cuidaleapp.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.cuidaleapp.ui.components.setVerifiedContent as setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.cuidaleapp.ui.screens.RecoveryPasswordScreen
import com.example.cuidaleapp.ui.components.CuidaleAppRoot

import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import com.example.cuidaleapp.viewmodel.RecoveryViewModel
import com.example.cuidaleapp.viewmodel.ThemeViewModel

class RecoveryPasswordActivity : ComponentActivity() {
    
    private val recoveryViewModel: RecoveryViewModel by viewModels()
    private val themeViewModel: ThemeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        enableEdgeToEdge()

        setContent {
            val isDark by themeViewModel.isDarkMode.collectAsState()
            val fromProfile = intent.getBooleanExtra("FROM_PROFILE", false)

            CuidaleAppRoot(darkTheme = isDark) {
                RecoveryPasswordScreen(
                    viewModel = recoveryViewModel,
                    onNavigateBack = { finish() },
                    onFinish = { finish() },
                    fromProfile = fromProfile
                )
            }
        }
    }
}
