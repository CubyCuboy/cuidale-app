package com.example.cuidaleapp.censorship.domain.usecase

import com.example.cuidaleapp.censorship.data.model.CensoredWord
import com.example.cuidaleapp.censorship.data.model.TextViolation
import com.example.cuidaleapp.censorship.data.model.ViolationType
import com.example.cuidaleapp.censorship.domain.detector.SensitiveDataDetector
import java.util.regex.Pattern

/**
 * Resultado de la validación del mensaje en tiempo real.
 */
data class ValidationResult(
    val isValid: Boolean,
    val violations: List<TextViolation>,
    val hasProfanity: Boolean,
    val hasSensitiveData: Boolean
)

/**
 * Caso de uso para validar el texto del input contra palabras censuradas y datos sensibles (RUT, teléfono, email, dirección).
 */
class ValidateChatMessageUseCase {

    operator fun invoke(input: String, censoredWords: List<CensoredWord>): ValidationResult {
        if (input.isBlank()) {
            return ValidationResult(
                isValid = true,
                violations = emptyList(),
                hasProfanity = false,
                hasSensitiveData = false
            )
        }

        val allViolations = mutableListOf<TextViolation>()

        // 1. Validar Palabras Censuradas (Profanity / Lenguaje no permitido)
        val profanityViolations = findProfanityViolations(input, censoredWords)
        allViolations.addAll(profanityViolations)

        // 2. Validar Datos Sensibles (RUT, Teléfono, Email, Dirección)
        val sensitiveViolations = SensitiveDataDetector.findSensitiveDataViolations(input)
        allViolations.addAll(sensitiveViolations)

        // 3. Consolidar y ordenar violaciones sin traslapes
        val sortedViolations = consolidateViolations(allViolations)

        val hasProfanity = sortedViolations.any { it.type == ViolationType.PROFANITY }
        val hasSensitiveData = sortedViolations.any { it.type != ViolationType.PROFANITY }

        return ValidationResult(
            isValid = sortedViolations.isEmpty(),
            violations = sortedViolations,
            hasProfanity = hasProfanity,
            hasSensitiveData = hasSensitiveData
        )
    }

    /**
     * Busca términos censurados dentro del texto ingresado.
     */
    private fun findProfanityViolations(
        input: String,
        censoredWords: List<CensoredWord>
    ): List<TextViolation> {
        val violations = mutableListOf<TextViolation>()

        censoredWords.forEach { wordObj ->
            val term = wordObj.word.lowercase().trim()
            if (term.isNotBlank()) {
                // Coincidencia con frontera de palabras (word boundary)
                val regex = Pattern.compile("(?i)\\b${Pattern.quote(term)}\\b")
                val matcher = regex.matcher(input)
                while (matcher.find()) {
                    violations.add(
                        TextViolation(
                            start = matcher.start(),
                            end = matcher.end(),
                            textSegment = matcher.group(),
                            type = ViolationType.PROFANITY,
                            explanation = "Uso de término no permitido en el chat: '${wordObj.word}'"
                        )
                    )
                }
            }
        }
        return violations
    }

    /**
     * Ordena las violaciones por índice inicial y remueve duplicados o traslapes.
     */
    private fun consolidateViolations(violations: List<TextViolation>): List<TextViolation> {
        if (violations.isEmpty()) return emptyList()

        val sorted = violations.sortedWith(compareBy({ it.start }, { -it.end }))
        val result = mutableListOf<TextViolation>()

        for (v in sorted) {
            val hasOverlap = result.any { existing ->
                (v.start >= existing.start && v.start < existing.end) ||
                        (v.end > existing.start && v.end <= existing.end)
            }
            if (!hasOverlap) {
                result.add(v)
            }
        }
        return result
    }
}
