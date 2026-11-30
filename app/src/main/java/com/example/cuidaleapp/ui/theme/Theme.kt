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
    background = CuidaleSurfaceLight,
    onBackground = CuidaleOnSurfaceLight,
    surface = CuidaleSurfaceLight,
    onSurface = CuidaleOnSurfaceLight,
    surfaceVariant = CuidaleSurfaceSoftLight,
    onSurfaceVariant = CuidaleOnSurfaceSoftLight,
    outline = CuidaleBorderLight,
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
    val isDark: Boolean
)

private val LocalCuidaleGradient = staticCompositionLocalOf {
    CuidaleGradient(
        top = CuidaleBlueTopLight,
        bottom = CuidaleBlueBottomLight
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

    val notificationBackground: Color
        @Composable get() = if (customColors.isDark) Color(0xFF10171F) else Color(0xFFF6F8FA)

    val notificationSurface: Color
        @Composable get() = if (customColors.isDark) Color(0xFF1A2530) else Color.White

    val notificationSecondaryText: Color
        @Composable get() = if (customColors.isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF465364)

    val notificationDestructiveText: Color
        @Composable get() = if (customColors.isDark) MaterialTheme.colorScheme.error else Color(0xFFB32231)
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
        CuidaleGradient(top = CuidaleBlueTopLight, bottom = CuidaleBlueBottomLight)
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

    val panelBackground = if (darkTheme) colorScheme.surfaceVariant else Color(0xFFE3F2FD)
    val panelGradient = if (darkTheme) {
        Brush.verticalGradient(listOf(colorScheme.surfaceVariant, colorScheme.surface.copy(alpha = 0.95f)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFBBDEFB), Color(0xFF90CAF9)))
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
            inputBackground = CuidaleSurfaceDark,
            linkColor = CuidaleLinkDark,
            aqua = CuidaleAquaDark,
            lime = CuidaleLimeDark,
            mint = CuidaleMintDark,
            favorite = CuidaleFavoriteDark,
            saved = CuidaleSavedDark,
            hidden = CuidaleHiddenDark,
            isDark = true
        )
    } else {
        CuidaleCustomColors(
            warning = CuidaleWarningLight,
            warningContainer = CuidaleWarningContainerLight,
            success = CuidaleSuccessLight,
            successStrong = CuidaleSuccessStrongLight,
            onGradient = Color(0xFF1A233A),
            panelBackground = panelBackground,
            panelGradient = panelGradient,
            avatarBackground = Color(0xFFBBDEFB),
            inputBackground = Color(0xFFE3F2FD),
            linkColor = CuidaleLinkLight,
            aqua = CuidaleAqua,
            lime = CuidaleLime,
            mint = CuidaleMint,
            favorite = CuidaleFavoriteLight,
            saved = CuidaleSavedLight,
            hidden = CuidaleHiddenLight,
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
