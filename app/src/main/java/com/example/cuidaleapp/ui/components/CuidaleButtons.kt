package com.example.cuidaleapp.ui.components

import androidx.compose.animation.core.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.roundToInt

@Composable
fun HardShadowButton(
    text: String,
    modifier: Modifier = Modifier.fillMaxWidth().height(44.dp),
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    shadowColor: Color = CuidaleThemeExtras.shadows.hardShadowPrimary,
    icon: ImageVector? = null,
    isLoading: Boolean = false,
    isErrorMode: Boolean = false,
    errorText: String? = null,
    isDark: Boolean = CuidaleThemeExtras.customColors.isDark,
    enabled: Boolean = true,
    cornerRadius: Dp = 10.dp,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(isErrorMode) {
        if (isErrorMode) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            repeat(6) {
                shakeOffset.animateTo(
                    targetValue = if (it % 2 == 0) 10f else -10f,
                    animationSpec = tween(durationMillis = 50, easing = LinearEasing)
                )
            }
            shakeOffset.animateTo(0f)
        }
    }

    val targetContainerColor = if (!enabled) {
        if (isDark) Color.Gray.copy(alpha = 0.3f) else Color.LightGray
    } else if (isErrorMode) {
        colors.error
    } else {
        containerColor
    }

    val animatedContainerColor by animateColorAsState(targetValue = targetContainerColor, animationSpec = tween(400), label = "buttonContainerColor")
    val finalContentColor = if (!enabled) (if (isDark) Color.White.copy(alpha = 0.4f) else Color.Gray) else if (isErrorMode) Color.White else contentColor
    val animatedContentColor by animateColorAsState(targetValue = finalContentColor, animationSpec = tween(400), label = "buttonContentColor")

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = when {
            !enabled -> 0.97f
            isPressed -> 0.96f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "buttonScale"
    )

    val shadowOffsetDp = if (enabled && shadowColor != Color.Transparent) 4.dp else 0.dp
    val pressTranslateDp by animateDpAsState(
        targetValue = if (isPressed) shadowOffsetDp else 0.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "pressTranslate"
    )

    Box(
        modifier = modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
    ) {
        if (enabled && shadowColor != Color.Transparent) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .offset(x = 4.dp, y = 4.dp)
                    .background(
                        color = shadowColor,
                        shape = RoundedCornerShape(cornerRadius)
                    )
            )
        }
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            enabled = enabled && !isErrorMode,
            interactionSource = interactionSource,
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(pressTranslateDp.roundToPx(), pressTranslateDp.roundToPx()) },
            shape = RoundedCornerShape(cornerRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = animatedContentColor,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = animatedContentColor
            ),
            contentPadding = PaddingValues(0.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(animatedContainerColor)
                    .border(
                        width = if (isErrorMode) 2.dp else 1.5.dp,
                        color = if (isErrorMode) colors.onErrorContainer.copy(alpha = 0.5f) else colors.outline.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(cornerRadius)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isErrorMode) {
                    val progress = remember { Animatable(1f) }
                    LaunchedEffect(Unit) {
                        progress.animateTo(0f, animationSpec = tween(3000, easing = LinearEasing))
                    }
                    Box(modifier = Modifier.fillMaxWidth(progress.value).fillMaxHeight(0.08f).align(Alignment.BottomCenter).background(Color.White.copy(alpha = 0.4f)))
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = animatedContentColor
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    } else if (icon != null && !isErrorMode) {
                        Icon(imageVector = icon, contentDescription = null, tint = animatedContentColor)
                        Spacer(modifier = Modifier.width(8.dp))
                    } else if (isErrorMode) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = null, tint = animatedContentColor)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(text = if (isErrorMode && errorText != null) errorText else text, style = MaterialTheme.typography.labelLarge, color = animatedContentColor, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun CuidaleCircularMenuButton(onClick: () -> Unit, modifier: Modifier = Modifier, icon: @Composable (() -> Unit) = { Icon(imageVector = Icons.Default.Menu, contentDescription = null, tint = Color.White) }) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(targetValue = if (isPressed) 0.9f else 1f, label = "circleScale")

    Box(modifier = modifier.size(56.dp).graphicsLayer { scaleX = scale; scaleY = scale }) {
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
            interactionSource = interactionSource,
            modifier = Modifier.matchParentSize().background(MaterialTheme.colorScheme.primary, CircleShape)
        ) { 
            icon()
        } 
    }
}
