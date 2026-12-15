package com.example.cuidaleapp.censorship

import com.example.cuidaleapp.censorship.data.model.CensoredWord
import com.example.cuidaleapp.censorship.data.model.ViolationType
import com.example.cuidaleapp.censorship.domain.detector.SensitiveDataDetector
import com.example.cuidaleapp.censorship.domain.usecase.ValidateChatMessageUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class CensorshipValidationTest {

    private val validator = ValidateChatMessageUseCase()

    @Test
    fun testValidText_ReturnsValid() {
        val result = validator("Hola, ¿cómo estás hoy?", emptyList())
        assertTrue(result.isValid)
        assertTrue(result.violations.isEmpty())
    }

    @Test
    fun testProfanityDetection_DetectsForbiddenWord() {
        val censoredWords = listOf(
            CensoredWord(id = "1", word = "estafa"),
            CensoredWord(id = "2", word = "inapropiado")
        )
        val result = validator("Esto es una estafa completa", censoredWords)

        assertFalse(result.isValid)
        assertTrue(result.hasProfanity)
        assertEquals(1, result.violations.size)
        assertEquals(ViolationType.PROFANITY, result.violations[0].type)
        assertEquals("estafa", result.violations[0].textSegment)
    }

    @Test
    fun testRUTDetection_DetectsValidChileanRut() {
        // RUT chileno válido: 12.345.678-5 (dígito verificador 5)
        val input = "Mi RUT es 12.345.678-5 para la ficha"
        val violations = SensitiveDataDetector.findSensitiveDataViolations(input)

        assertFalse(violations.isEmpty())
        val rutViolation = violations.find { it.type == ViolationType.RUT }
        assertTrue(rutViolation != null)
        assertEquals("12.345.678-5", rutViolation?.textSegment)
    }

    @Test
    fun testPhoneDetection_DetectsChileanPhone() {
        val input = "Llámame al +56912345678 urgente"
        val violations = SensitiveDataDetector.findSensitiveDataViolations(input)

        val phoneViolation = violations.find { it.type == ViolationType.PHONE }
        assertTrue(phoneViolation != null)
    }

    @Test
    fun testEmailDetection_DetectsEmailAddress() {
        val input = "Contacto: usuario@dominio.cl por favor"
        val violations = SensitiveDataDetector.findSensitiveDataViolations(input)

        val emailViolation = violations.find { it.type == ViolationType.EMAIL }
        assertTrue(emailViolation != null)
        assertEquals("usuario@dominio.cl", emailViolation?.textSegment)
    }

    @Test
    fun testAddressDetection_DetectsAddress() {
        val input = "Vivo en Avenida Providencia 1234 depto 402"
        val violations = SensitiveDataDetector.findSensitiveDataViolations(input)

        val addressViolation = violations.find { it.type == ViolationType.ADDRESS }
        assertTrue(addressViolation != null)
    }

    @Test
    fun testHashCalculation_IsDeterministicAndSorted() {
        val list1 = listOf("Zebra", "Alpha", "Beta")
        val list2 = listOf("beta", "alpha", "zebra")

        fun computeHash(words: List<String>): String {
            val sorted = words.map { it.lowercase().trim() }
                .distinct()
                .sorted()
                .joinToString("|")
            val bytes = MessageDigest.getInstance("SHA-256").digest(sorted.toByteArray())
            return bytes.joinToString("") { "%02x".format(it) }
        }

        assertEquals(computeHash(list1), computeHash(list2))
    }

    @Test
    fun testSensitiveDataOnlyFallback_WithoutProfanityDatabase_DetectsSensitiveData() {
        // En ausencia de base de datos de palabras censuradas (lista vacía por fallback),
        // el validador sigue detectando RUT, Teléfono, Email y Dirección sin fallar.
        val inputWithEmailAndRut = "Escríbeme a usuario@test.cl o al RUT 12.345.678-5"
        val result = validator(inputWithEmailAndRut, emptyList())

        assertFalse(result.isValid)
        assertTrue(result.hasSensitiveData)
        assertFalse(result.hasProfanity)
        assertEquals(2, result.violations.size)
    }
}
