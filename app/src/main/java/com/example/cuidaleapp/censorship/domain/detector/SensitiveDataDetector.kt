package com.example.cuidaleapp.censorship.domain.detector

import android.util.Patterns
import com.example.cuidaleapp.censorship.data.model.TextViolation
import com.example.cuidaleapp.censorship.data.model.ViolationType
import com.example.cuidaleapp.utils.AccountUtils
import com.example.cuidaleapp.utils.PhoneUtils
import java.util.regex.Pattern

/**
 * Detector de datos sensibles en tiempo real.
 * 
 * GARANTÍA DE PRIVACIDAD LOCAL:
 * Toda la detección y validación de datos sensibles (RUT, Teléfono, Email, Dirección) se realiza
 * 100% de forma LOCAL e in-memory en el dispositivo cliente, sin realizar llamadas de red,
 * sin consultar Firebase ni exponer datos a servidores externos.
 */
object SensitiveDataDetector {

    // Regex para detectar patrones de RUT chileno (ej: 12.345.678-K, 12345678-9, 7654321-0)
    private val RUT_REGEX = Regex(
        "(?i)\\b(\\d{1,2}\\.\\d{3}\\.\\d{3}-[0-9kK]|\\d{7,8}-[0-9kK]|\\d{8,9})\\b"
    )

    // Regex para teléfonos chilenos (+569XXXXXXXX, +56 9 XXXXXXXX, 9XXXXXXXX, 2XXXXXXX)
    private val PHONE_REGEX = Regex(
        "(?:\\+?56\\s?9?\\s?|\\b9\\s?)(\\d[\\s-]?){8}\\b|\\b2\\s?(\\d[\\s-]?){7}\\b"
    )

    // Regex heurístico para direcciones chilenas (Palabras clave de calles + números)
    private val ADDRESS_REGEX = Pattern.compile(
        "(?i)\\b(calle|av|avenida|pasaje|pje|camino|vía|diagonal|alameda|psje|dept|depto|departamento)\\s+([a-záéíóúñ0-9\\s.#-]+){2,30}\\s+(N°|n°|num|número|#)?\\s*\\d{1,5}\\b"
    )

    // Regex de correo electrónico independiente del entorno Android/JVM
    private val EMAIL_REGEX = Pattern.compile(
        "[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,6}"
    )

    /**
     * Escanea el texto en busca de todos los tipos de datos sensibles.
     */
    fun findSensitiveDataViolations(input: String): List<TextViolation> {
        if (input.isBlank()) return emptyList()

        val violations = mutableListOf<TextViolation>()

        // 1. Detección de RUT
        detectRuts(input, violations)

        // 2. Detección de Correos Electrónicos
        detectEmails(input, violations)

        // 3. Detección de Teléfonos
        detectPhones(input, violations)

        // 4. Detección de Direcciones
        detectAddresses(input, violations)

        return violations.sortedBy { it.start }
    }

    private fun detectRuts(input: String, violations: MutableList<TextViolation>) {
        RUT_REGEX.findAll(input).forEach { match ->
            val candidate = match.value
            // Validar dígito verificador y estructura con AccountUtils
            if (AccountUtils.validateRut(candidate)) {
                violations.add(
                    TextViolation(
                        start = match.range.first,
                        end = match.range.last + 1,
                        textSegment = candidate,
                        type = ViolationType.RUT,
                        explanation = "Se ha detectado un RUT chileno válido ($candidate)."
                    )
                )
            }
        }
    }

    private fun detectEmails(input: String, violations: MutableList<TextViolation>) {
        val pattern = runCatching { Patterns.EMAIL_ADDRESS }.getOrNull() ?: EMAIL_REGEX
        val matcher = pattern.matcher(input)
        while (matcher.find()) {
            val candidate = matcher.group()
            if (AccountUtils.validateEmail(candidate)) {
                violations.add(
                    TextViolation(
                        start = matcher.start(),
                        end = matcher.end(),
                        textSegment = candidate,
                        type = ViolationType.EMAIL,
                        explanation = "Se ha detectado una dirección de correo ($candidate)."
                    )
                )
            }
        }
    }

    private fun detectPhones(input: String, violations: MutableList<TextViolation>) {
        PHONE_REGEX.findAll(input).forEach { match ->
            val candidate = match.value
            val digitsOnly = candidate.replace(Regex("[^0-9]"), "")
            val last9 = if (digitsOnly.length >= 9) digitsOnly.takeLast(9) else digitsOnly
            if (PhoneUtils.isValidChileanPhone(last9)) {
                // Evitar traslape con RUT o Email previamente detectados
                if (violations.none { it.start <= match.range.first && it.end >= match.range.last }) {
                    violations.add(
                        TextViolation(
                            start = match.range.first,
                            end = match.range.last + 1,
                            textSegment = candidate,
                            type = ViolationType.PHONE,
                            explanation = "Se ha detectado un número telefónico ($candidate)."
                        )
                    )
                }
            }
        }
    }

    private fun detectAddresses(input: String, violations: MutableList<TextViolation>) {
        val matcher = ADDRESS_REGEX.matcher(input)
        while (matcher.find()) {
            val candidate = matcher.group()
            // Verificar que no traslape con otras violaciones
            if (violations.none { (matcher.start() >= it.start && matcher.start() < it.end) || (matcher.end() > it.start && matcher.end() <= it.end) }) {
                violations.add(
                    TextViolation(
                        start = matcher.start(),
                        end = matcher.end(),
                        textSegment = candidate,
                        type = ViolationType.ADDRESS,
                        explanation = "Se ha detectado una dirección postal o física ($candidate)."
                    )
                )
            }
        }
    }
}
