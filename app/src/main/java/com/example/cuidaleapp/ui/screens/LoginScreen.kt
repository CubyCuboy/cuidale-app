package com.example.cuidaleapp.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.tooling.preview.Preview
import com.example.cuidaleapp.R
import com.example.cuidaleapp.utils.ErrorCodes
import com.example.cuidaleapp.utils.ErrorMessages
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.cuidaleapp.ui.components.*
import com.example.cuidaleapp.ui.components.ProviderBrandIcon
import com.example.cuidaleapp.ui.theme.CuidaleAppTheme
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.viewmodel.LoginUiState
import com.example.cuidaleapp.viewmodel.LoginViewModel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun LoginScreen(
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    viewModel: LoginViewModel = viewModel(),
    onForgotPassword: () -> Unit = {},
    onRegister: () -> Unit = {},
    onVerify: (String) -> Unit = {},
    onGoogleLogin: () -> Unit = {},
    onMicrosoftLogin: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()

    val screenKey = when (uiState) {
        is LoginUiState.Success -> "success"
        else -> "form"
    }

    Crossfade(targetState = screenKey, label = "screenTransition", animationSpec = tween(600, easing = LinearOutSlowInEasing)) { key ->
        when (key) {
            "form" -> {
                LoginForm(
                    isDark = isDark,
                    onToggleTheme = onToggleTheme,
                    state = uiState,
                    onLogin = { id, pass, keep -> viewModel.login(id, pass, keep) },
                    onClearError = { viewModel.clearError() },
                    onForgotPassword = onForgotPassword,
                    onRegister = onRegister,
                    onVerify = onVerify,
                    onGoogleLogin = onGoogleLogin,
                    onMicrosoftLogin = onMicrosoftLogin
                )
            }
            "success" -> {
                CuidaleWelcomeLoading()
            }
        }
    }
}

@Composable
fun LoginForm(
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    state: LoginUiState,
    onLogin: (String, String, Boolean) -> Unit,
    onClearError: () -> Unit,
    onForgotPassword: () -> Unit,
    onRegister: () -> Unit,
    onVerify: (String) -> Unit,
    onGoogleLogin: () -> Unit,
    onMicrosoftLogin: () -> Unit
) {
    var correoOrRut by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var keepSession by rememberSaveable { mutableStateOf(true) }
    var isPasswordVisible by rememberSaveable { mutableStateOf(false) }
    // true mientras cualquiera de los campos del panel tiene el foco (se lee en el
    // panel con hasFocus, así no queda "pegado" si un campo desaparece estando enfocado).
    var isFieldFocused by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current

    // Si el usuario cierra el teclado con "atrás" o con el gesto, se suelta el foco
    // para que el scroll vuelva a bloquearse.
    val tecladoVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var tecladoEstuvoVisible by remember { mutableStateOf(false) }
    LaunchedEffect(tecladoVisible) {
        if (tecladoVisible) {
            tecladoEstuvoVisible = true
        } else if (tecladoEstuvoVisible) {
            tecladoEstuvoVisible = false
            focusManager.clearFocus()
        }
    }

    // En teléfonos pequeños, si el contenido no cabe sin teclado, se deja el scroll
    // habilitado para que "Regístrate aquí" siga siendo alcanzable.
    val contenidoNoCabe = !isFieldFocused && !tecladoVisible && scrollState.maxValue > 0
    val scrollHabilitado = isFieldFocused || contenidoNoCabe

    LaunchedEffect(scrollHabilitado) {
        if (!scrollHabilitado && scrollState.value > 0) {
            scrollState.animateScrollTo(0)
        }
    }

    val context = LocalContext.current
    val shadows = CuidaleThemeExtras.shadows
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val customColors = CuidaleThemeExtras.customColors

    val onGradientText = if (isDark) customColors.onGradient else colors.onBackground
    val panelBg = customColors.panelBackground
    val inputBg = customColors.inputBackground

    val panelShadowColor = if (isDark) shadows.hardShadowAccent else shadows.hardShadowPrimary

    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(state) {
        if (state is LoginUiState.Error) {
            repeat(6) {
                shakeOffset.animateTo(
                    targetValue = if (it % 2 == 0) 12f else -12f,
                    animationSpec = tween(durationMillis = 60, easing = LinearEasing)
                )
            }
            shakeOffset.animateTo(0f)
        }
    }

    val isError = state is LoginUiState.Error
    val isLoading = state is LoginUiState.Loading

    val loginButtonColor = colors.primary
    val loginButtonShadow = if (isError) colors.errorContainer else if (isDark) shadows.hardShadowPrimary else shadows.hardShadowPrimary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CuidaleThemeExtras.screenBackground)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) {
                focusManager.clearFocus()
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .verticalScroll(scrollState, enabled = scrollHabilitado)
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(onClick = onToggleTheme) {
                        Crossfade(targetState = isDark, animationSpec = tween(400), label = "themeAnim") { dark ->
                            Icon(
                                imageVector = if (dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = stringResource(R.string.cd_toggle_theme),
                                tint = if (dark) onGradientText else colors.onBackground
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = stringResource(R.string.login_title),
                    style = typography.headlineMedium,
                    color = if (isDark) onGradientText else colors.onBackground,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                CuidaleAppLogo(
                    isDark = isDark,
                    modifier = Modifier.size(72.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                HardShadowPanel(
                    backgroundColor = if (isError) colors.errorContainer.copy(alpha = 0.95f) else panelBg,
                    shadowColor = if (isError) colors.error else panelShadowColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 360.dp)
                        .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                        .onFocusChanged { isFieldFocused = it.hasFocus },
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.login_welcome),
                        style = typography.bodyMedium,
                        color = colors.onSurface.copy(alpha = 0.92f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                    )

                    InputFieldLabel(stringResource(R.string.login_identifier_label))

                    CuidaleTextField(
                        value = correoOrRut,
                        onValueChange = {
                            correoOrRut = it.lowercase()
                            onClearError()
                        },
                        placeholder = stringResource(R.string.login_identifier_placeholder),
                        containerColor = inputBg,
                        isError = isError,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Next
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    val needsVerification = (state as? LoginUiState.Error)?.message?.contains(
                        ErrorMessages.resolve(context, ErrorCodes.Auth.EMAIL_NOT_VERIFIED),
                        ignoreCase = true
                    ) == true

                    if (!needsVerification) {
                        InputFieldLabel(stringResource(R.string.login_password_label))

                        CuidaleTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                onClearError()
                            },
                            placeholder = stringResource(R.string.login_password_placeholder),
                            containerColor = inputBg,
                            isPassword = true,
                            isPasswordVisible = isPasswordVisible,
                            onPasswordVisibilityChange = { isPasswordVisible = !isPasswordVisible },
                            isError = isError,
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    if (correoOrRut.isNotBlank() && password.isNotBlank()) {
                                        onLogin(correoOrRut, password, keepSession)
                                    }
                                }
                            )
                        )
                    }

                    AnimatedVisibility(visible = isError) {
                        val raw = (state as? LoginUiState.Error)?.message
                        val errorText = if (raw.isNullOrBlank()) {
                            ""
                        } else {
                            val resolved = ErrorMessages.get(context, raw)
                            if (resolved == ErrorMessages.resolve(context, ErrorCodes.Unknown.GENERIC)) raw else resolved
                        }
                        Text(
                            text = errorText,
                            color = if (needsVerification) colors.primary else colors.onErrorContainer,
                            style = typography.labelMedium,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = keepSession,
                            onCheckedChange = { keepSession = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = colors.primary,
                                uncheckedColor = colors.outline,
                                checkmarkColor = colors.onPrimary
                            )
                        )
                        Text(text = stringResource(R.string.login_keep_session), style = typography.labelMedium, color = colors.onSurface)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val needsVerification = (state as? LoginUiState.Error)?.message?.contains(
                    ErrorMessages.resolve(context, ErrorCodes.Auth.EMAIL_NOT_VERIFIED),
                    ignoreCase = true
                ) == true

                var loadingDotCount by remember { mutableStateOf(0) }
                LaunchedEffect(isLoading) {
                    while (isLoading) {
                        loadingDotCount = when (loadingDotCount) {
                            0 -> 1
                            1 -> 2
                            else -> 3
                        }
                        delay(450)
                    }
                    loadingDotCount = 0
                }

                val loadingSuffix = when (loadingDotCount) {
                    1 -> stringResource(R.string.login_loading_dots_1)
                    2 -> stringResource(R.string.login_loading_dots_2)
                    3 -> stringResource(R.string.login_loading_dots_3)
                    else -> ""
                }

                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp), contentAlignment = Alignment.Center) {
                    HardShadowButton(
                        text = if (isLoading) stringResource(R.string.login_logging_in) + loadingSuffix
                        else if (needsVerification) stringResource(R.string.login_verify_account)
                        else if (isError) stringResource(R.string.login_button_retry)
                        else stringResource(R.string.login_button_enter),
                        containerColor = loginButtonColor,
                        contentColor = if (isError && !needsVerification) Color.White else colors.onPrimary,
                        shadowColor = loginButtonShadow,
                        icon = if (needsVerification) Icons.Default.Email else if (isError) Icons.Filled.Block else Icons.AutoMirrored.Outlined.Login,
                        isLoading = isLoading,
                        isErrorMode = isError && !needsVerification,
                        isDark = isDark,
                        onClick = {
                            focusManager.clearFocus()
                            if (!isLoading) {
                                if (needsVerification) {
                                    onVerify(correoOrRut)
                                } else {
                                    onLogin(correoOrRut, password, keepSession)
                                }
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // External Provider Buttons
                Row(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onGoogleLogin,
                        modifier = Modifier.weight(1f).height(44.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDark) colors.surfaceVariant else Color.White,
                            contentColor = if (isDark) colors.onSurface else Color.Black
                        ),
                        shape = RoundedCornerShape(12.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                    ) {
                        ProviderBrandIcon("google.com", size = 18.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.provider_google),
                            color = if (isDark) colors.onSurface else Color.Black,
                            fontWeight = FontWeight.Bold,
                            style = typography.labelMedium
                        )
                    }
                    Button(
                        onClick = onMicrosoftLogin,
                        modifier = Modifier.weight(1f).height(44.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDark) colors.surfaceVariant else Color(0xFF2F2F2F),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                    ) {
                        ProviderBrandIcon("microsoft.com", size = 18.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.provider_microsoft),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            style = typography.labelMedium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.login_forgot_password),
                    style = typography.labelLarge,
                    color = if (isDark) onGradientText else colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onForgotPassword() }
                        .padding(4.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.login_no_account),
                    style = typography.bodyMedium,
                    color = colors.onBackground
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.login_register_here),
                    style = typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                    modifier = Modifier.clickable { onRegister() }
                )
            }
        }
    }
}

@Composable
fun LoginLoadingScreen() {
    val gradient = CuidaleThemeExtras.gradient
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(gradient.top, gradient.bottom))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedLoadingDots(
                text = stringResource(R.string.common_loading_short),
                color = CuidaleThemeExtras.customColors.onGradient,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun LoginPreviewLight() {
    CuidaleAppTheme(darkTheme = false) {
        LoginScreen(isDark = false, onToggleTheme = {})
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun LoginPreviewDark() {
    CuidaleAppTheme(darkTheme = true) {
        LoginScreen(isDark = true, onToggleTheme = {})
    }
}
