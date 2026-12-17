package com.example.cuidaleapp.ui.theme

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LocalBarraEstadoReservada = staticCompositionLocalOf { false }

private val LightColors = lightColorScheme(
    primary = CuidalePrimaryLight,
    onPrimary = CuidaleOnPrimaryLight,
    secondary = CuidalePrimaryVariantLight,
    onSecondary = CuidaleOnPrimaryLight,
    background = CuidaleBackgroundLight,
    onBackground = CuidaleOnSurfaceLight,
    surface = CuidaleSurfaceLight,
    onSurface = CuidaleOnSurfaceLight,
    surfaceVariant = CuidaleSurfaceSoftLight,
    onSurfaceVariant = CuidaleOnSurfaceSoftLight,
    outline = CuidaleBorderLight,
    outlineVariant = CuidaleBorderLight,
    surfaceContainer = CuidaleSurfaceSoftLight,
    surfaceContainerLow = CuidaleSurfaceLight,
    surfaceContainerHigh = CuidaleSurfaceSoftLight,
    error = CuidaleErrorLight,
    errorContainer = CuidaleErrorContainerLight,
    onErrorContainer = CuidaleOnSurfaceLight
)

private val DarkColors = darkColorScheme(
    primary = CuidalePrimaryDark,
    onPrimary = CuidaleOnPrimaryDark,
    secondary = CuidalePrimaryVariantDark,
    onSecondary = CuidaleOnPrimaryDark,
    background = CuidaleSurfaceDark,
    onBackground = CuidaleOnSurfaceDark,
    surface = CuidaleSurfaceDark,
    onSurface = CuidaleOnSurfaceDark,
    surfaceVariant = CuidaleSurfaceSoftDark,
    onSurfaceVariant = CuidaleOnSurfaceSoftDark,
    outline = CuidaleBorderDark,
    error = CuidaleErrorDark,
    errorContainer = CuidaleErrorContainerDark,
    onErrorContainer = CuidaleOnSurfaceDark
)

@Immutable
data class CuidaleGradient(
    val top: Color,
    val bottom: Color
)

@Immutable
data class CuidaleShadowPalette(
    val hardShadowPrimary: Color,
    val hardShadowSecondary: Color,
    val hardShadowAccent: Color
)

@Immutable
data class CuidaleCustomColors(
    val warning: Color,
    val warningContainer: Color,
    val success: Color,
    val successStrong: Color,
    val onGradient: Color,
    val panelBackground: Color,
    val panelGradient: Brush,
    val avatarBackground: Color,
    val inputBackground: Color,
    val linkColor: Color,
    val aqua: Color,
    val lime: Color,
    val mint: Color,
    val favorite: Color,
    val saved: Color,
    val hidden: Color,
    val buttonDetallesContainer: Color,
    val buttonDetallesContent: Color,
    val buttonHorariosContainer: Color,
    val buttonHorariosContent: Color,
    val buttonCuentasContainer: Color,
    val buttonCuentasContent: Color,
    val buttonHistorialContainer: Color,
    val buttonHistorialContent: Color,
    val isDark: Boolean
)

private val LocalCuidaleGradient = staticCompositionLocalOf {
    CuidaleGradient(
        top = CuidaleBackgroundLight,
        bottom = CuidaleBackgroundLight
    )
}

private val LocalCuidaleShadowPalette = staticCompositionLocalOf {
    CuidaleShadowPalette(
        hardShadowPrimary = CuidaleShadowBlueLight,
        hardShadowSecondary = CuidaleShadowMintLight,
        hardShadowAccent = CuidaleShadowLavenderLight
    )
}

private val LocalCuidaleCustomColors = staticCompositionLocalOf {
    CuidaleCustomColors(
        warning = CuidaleWarningLight,
        warningContainer = CuidaleWarningContainerLight,
        success = CuidaleSuccessLight,
        successStrong = CuidaleSuccessStrongLight,
        onGradient = Color.White,
        panelBackground = Color.White,
        panelGradient = Brush.verticalGradient(listOf(Color.White, Color.White)),
        avatarBackground = Color.White,
        inputBackground = Color.White,
        linkColor = CuidaleLinkLight,
        aqua = CuidaleAqua,
        lime = CuidaleLime,
        mint = CuidaleMint,
        favorite = CuidaleFavoriteLight,
        saved = CuidaleSavedLight,
        hidden = CuidaleHiddenLight,
        buttonDetallesContainer = CuidaleDetallesLight,
        buttonDetallesContent = Color.White,
        buttonHorariosContainer = CuidaleHorariosLight,
        buttonHorariosContent = Color.White,
        buttonCuentasContainer = CuidaleCuentasLight,
        buttonCuentasContent = Color.White,
        buttonHistorialContainer = CuidaleHistorialLight,
        buttonHistorialContent = Color.White,
        isDark = false
    )
}

object CuidaleThemeExtras {
    val gradient: CuidaleGradient
        @Composable get() = LocalCuidaleGradient.current

    val shadows: CuidaleShadowPalette
        @Composable get() = LocalCuidaleShadowPalette.current

    val customColors: CuidaleCustomColors
        @Composable get() = LocalCuidaleCustomColors.current

    val screenBackground: Brush
        @Composable get() {
            val colors = MaterialTheme.colorScheme
            return if (customColors.isDark) {
                Brush.verticalGradient(listOf(gradient.top, colors.background, gradient.bottom))
            } else {
                androidx.compose.ui.graphics.SolidColor(colors.background)
            }
        }

    val requestSurface: Color
        @Composable get() = if (customColors.isDark) CuidaleRequestSurfaceDark else CuidaleRequestSurfaceLight

    val requestBorder: Color
        @Composable get() = if (customColors.isDark) CuidaleRequestBorderDark else CuidaleRequestBorderLight

    val brand: Color
        @Composable get() = MaterialTheme.colorScheme.secondary

    val successContainer: Color
        @Composable get() = if (customColors.isDark) MaterialTheme.colorScheme.surfaceVariant else CuidaleSuccessContainerLight

    val notificationBackground: Color
        @Composable get() = MaterialTheme.colorScheme.background

    val notificationSurface: Color
        @Composable get() = MaterialTheme.colorScheme.surface

    val notificationSecondaryText: Color
        @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

    val notificationDestructiveText: Color
        @Composable get() = MaterialTheme.colorScheme.error

    val buttonDetallesContainer: Color
        @Composable get() = customColors.buttonDetallesContainer
    val buttonDetallesContent: Color
        @Composable get() = customColors.buttonDetallesContent

    val buttonHorariosContainer: Color
        @Composable get() = customColors.buttonHorariosContainer
    val buttonHorariosContent: Color
        @Composable get() = customColors.buttonHorariosContent

    val buttonCuentasContainer: Color
        @Composable get() = customColors.buttonCuentasContainer
    val buttonCuentasContent: Color
        @Composable get() = customColors.buttonCuentasContent

    val buttonHistorialContainer: Color
        @Composable get() = customColors.buttonHistorialContainer
    val buttonHistorialContent: Color
        @Composable get() = customColors.buttonHistorialContent
}

@Composable
fun CuidaleAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val gradient = if (darkTheme) {
        CuidaleGradient(top = CuidaleBlueTopDark, bottom = CuidaleBlueBottomDark)
    } else {
        CuidaleGradient(top = CuidaleBackgroundLight, bottom = CuidaleBackgroundLight)
    }

    val shadowPalette = if (darkTheme) {
        CuidaleShadowPalette(
            hardShadowPrimary = CuidaleShadowBlueDark,
            hardShadowSecondary = CuidaleShadowMintDark,
            hardShadowAccent = CuidaleShadowLavenderDark
        )
    } else {
        CuidaleShadowPalette(
            hardShadowPrimary = CuidaleShadowBlueLight,
            hardShadowSecondary = CuidaleShadowMintLight,
            hardShadowAccent = CuidaleShadowLavenderLight
        )
    }

    val panelBackground = if (darkTheme) colorScheme.surfaceVariant else CuidaleSurfaceSoftLight
    val panelGradient = if (darkTheme) {
        Brush.verticalGradient(listOf(colorScheme.surfaceVariant, colorScheme.surface.copy(alpha = 0.95f)))
    } else {
        Brush.verticalGradient(listOf(panelBackground, panelBackground))
    }

    val customColors = if (darkTheme) {
        CuidaleCustomColors(
            warning = CuidaleWarningDark,
            warningContainer = CuidaleWarningContainerDark,
            success = CuidaleSuccessDark,
            successStrong = CuidaleSuccessStrongDark,
            onGradient = Color.White,
            panelBackground = panelBackground,
            panelGradient = panelGradient,
            avatarBackground = Color(0xFF2C2F33),
            inputBackground = CuidaleInputBgDark,
            linkColor = CuidaleLinkDark,
            aqua = CuidaleAquaDark,
            lime = CuidaleLimeDark,
            mint = CuidaleMintDark,
            favorite = CuidaleFavoriteDark,
            saved = CuidaleSavedDark,
            hidden = CuidaleHiddenDark,
            buttonDetallesContainer = CuidaleDetallesDark,
            buttonDetallesContent = Color.White,
            buttonHorariosContainer = CuidaleHorariosDark,
            buttonHorariosContent = Color.White,
            buttonCuentasContainer = CuidaleCuentasDark,
            buttonCuentasContent = Color.White,
            buttonHistorialContainer = CuidaleHistorialDark,
            buttonHistorialContent = Color.White,
            isDark = true
        )
    } else {
        CuidaleCustomColors(
            warning = CuidaleWarningLight,
            warningContainer = CuidaleWarningContainerLight,
            success = CuidaleSuccessLight,
            successStrong = CuidaleSuccessStrongLight,
            onGradient = CuidaleOnSurfaceLight,
            panelBackground = panelBackground,
            panelGradient = panelGradient,
            avatarBackground = CuidaleSurfaceSoftLight,
            inputBackground = CuidaleInputBgLight,
            linkColor = CuidaleLinkLight,
            aqua = CuidaleAqua,
            lime = CuidaleLime,
            mint = CuidaleMint,
            favorite = CuidaleFavoriteLight,
            saved = CuidaleSavedLight,
            hidden = CuidaleHiddenLight,
            buttonDetallesContainer = CuidaleDetallesLight,
            buttonDetallesContent = Color.White,
            buttonHorariosContainer = CuidaleHorariosLight,
            buttonHorariosContent = Color.White,
            buttonCuentasContainer = CuidaleCuentasLight,
            buttonCuentasContent = Color.White,
            buttonHistorialContainer = CuidaleHistorialLight,
            buttonHistorialContent = Color.White,
            isDark = false
        )
    }

    CompositionLocalProvider(
        LocalCuidaleGradient provides gradient,
        LocalCuidaleShadowPalette provides shadowPalette,
        LocalCuidaleCustomColors provides customColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CuidaleTypography,
            shapes = CuidaleShapes
        ) {
            if (LocalBarraEstadoReservada.current) {
                content()
            } else {
                val vista = LocalView.current
                if (!vista.isInEditMode) {
                    SideEffect {
                        val actividad = generateSequence(vista.context) { (it as? ContextWrapper)?.baseContext }
                            .filterIsInstance<Activity>().firstOrNull()
                        actividad?.window?.let { ventana ->
                            WindowCompat.getInsetsController(ventana, vista).isAppearanceLightStatusBars = !darkTheme
                        }
                    }
                }
                CompositionLocalProvider(LocalBarraEstadoReservada provides true) {
                    Box(
                        Modifier.fillMaxSize().background(colorScheme.surface)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                            .clipToBounds()
                    ) { content() }
                }
            }
        }
    }
}
