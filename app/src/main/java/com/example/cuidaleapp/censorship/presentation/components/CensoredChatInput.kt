package com.example.cuidaleapp.censorship.presentation.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cuidaleapp.censorship.data.model.TextViolation
import com.example.cuidaleapp.censorship.presentation.model.CensorshipInputState

/**
 * VisualTransformation que aplica resaltado dinámico en color rojo suave (#FF5252) sobre los segmentos violatorios.
 */
class CensorshipHighlightTransformation(
    private val violations: List<TextViolation>
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        if (violations.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val highlightedString = buildAnnotatedString {
            append(text.text)
            violations.forEach { violation ->
                val start = violation.start.coerceIn(0, text.length)
                val end = violation.end.coerceIn(0, text.length)
                if (start < end) {
                    addStyle(
                        style = SpanStyle(
                            color = Color(0xFFFF5252),
                            background = Color(0xFFFF5252).copy(alpha = 0.18f),
                            fontWeight = FontWeight.Bold,
                            textDecoration = TextDecoration.Underline
                        ),
                        start = start,
                        end = end
                    )
                }
            }
        }

        return TransformedText(highlightedString, OffsetMapping.Identity)
    }
}

/**
 * Componente principal del input de chat con censura en tiempo real, highlighting dinámico y banner estilo Discord.
 */
@Composable
fun CensoredChatInput(
    state: CensorshipInputState,
    onTextChanged: (String) -> Unit,
    onSendMessage: () -> Unit,
    onDismissWarning: () -> Unit,
    onHapticFeedbackHandled: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val errorRed = Color(0xFFFF5252)
    val normalBorder = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)

    // Trigger de feedback háptico si se detecta una nueva violación
    LaunchedEffect(state.newlyDetectedViolation) {
        if (state.newlyDetectedViolation) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onHapticFeedbackHandled()
        }
    }

    val animatedBorderColor by animateColorAsState(
        targetValue = if (state.hasViolations) errorRed else normalBorder,
        animationSpec = tween(durationMillis = 300),
        label = "BorderColorAnimation"
    )

    Column(
        modifier = modifier.fillMaxWidth()
    ) {
        // Banner estilo Discord sobre el input
        DiscordStyleWarningBanner(
            visible = state.hasViolations && !state.isWarningDismissed,
            violations = state.violations,
            onDismiss = onDismissWarning
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = state.inputText,
                onValueChange = onTextChanged,
                modifier = Modifier
                    .weight(1f)
                    .border(
                        width = if (state.hasViolations) 1.5.dp else 1.dp,
                        color = animatedBorderColor,
                        shape = RoundedCornerShape(24.dp)
                    ),
                placeholder = {
                    Text(
                        text = "Escribe un mensaje...",
                        fontSize = 14.sp
                    )
                },
                visualTransformation = CensorshipHighlightTransformation(state.violations),
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    errorBorderColor = Color.Transparent
                ),
                maxLines = 4
            )

            Spacer(modifier = Modifier.width(8.dp))

            // Botón de envío deshabilitado si hay violaciones
            IconButton(
                onClick = onSendMessage,
                enabled = state.canSend,
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        color = if (state.canSend) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f),
                        shape = CircleShape
                    )
            ) {
                if (state.isValidating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Enviar Mensaje",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
