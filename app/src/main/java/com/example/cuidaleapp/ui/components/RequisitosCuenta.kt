package com.example.cuidaleapp.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.models.UserData
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras

/**
 * Requisitos de la cuenta, separados en dos grupos:
 *  - Perfil: datos personales (foto, teléfono, descripción, ubicación, RUT).
 *  - Ficha: la ficha técnica del cuidador o la del familiar y sus datos principales.
 * La foto del cuidador es transversal: aparece en ambos, porque sin foto Y sin ficha el cuidador no es visible
 * en búsquedas, mapa ni perfil público (salvo para quien ya tiene un vínculo o contrato con él).
 * "critico" = bloquea la visibilidad o el uso de la app; el resto son recomendaciones.
 */
data class Requisito(val texto: String, val critico: Boolean = false)

data class EstadoRequisitos(val progreso: Int, val pendientes: List<Requisito>)

private fun esCuidador(user: UserData) = user.rol.equals("cuidador", ignoreCase = true)

const val TEXTO_FOTO_CUIDADOR = "Sube tu foto de perfil: sin ella no apareces en búsquedas, en el mapa ni puedes postular"

fun requisitosPerfil(user: UserData): EstadoRequisitos {
    val cuidador = esCuidador(user)
    val items = listOf(
        Triple(user.fotoUrl.isNotBlank(), 20, Requisito(
            if (cuidador) TEXTO_FOTO_CUIDADOR else "Agrega una foto de perfil para que te reconozcan",
            critico = cuidador
        )),
        Triple(user.telefono.isNotEmpty() && user.telefonoVerificado, 20,
            Requisito("Verifica tu teléfono para tener un método extra de restablecimiento de cuenta")),
        Triple(user.descripcion.isNotBlank(), 25, Requisito("Agrega una descripción para que otros te conozcan")),
        Triple(user.comuna.isNotBlank() && user.region.isNotBlank(), 20, Requisito("Indica tu comuna y región")),
        Triple(user.rut.isNotBlank(), 15, Requisito("Completa tu RUT"))
    )
    return EstadoRequisitos(
        progreso = items.filter { it.first }.sumOf { it.second }.coerceIn(0, 100),
        pendientes = items.filterNot { it.first }.map { it.third }.sortedByDescending { it.critico }
    )
}

/** [ficha] = datos de la ficha guardada, o null si todavía no existe. */
fun requisitosFicha(user: UserData, ficha: Map<String, Any?>?): EstadoRequisitos {
    if (!esCuidador(user)) {
        return if (ficha == null) {
            EstadoRequisitos(0, listOf(Requisito("Crea la ficha de tu familiar: la necesitas para buscar y contratar cuidadores", critico = true)))
        } else {
            EstadoRequisitos(100, emptyList())
        }
    }
    fun texto(clave: String) = (ficha?.get(clave) as? String).orEmpty().isNotBlank()
    fun lista(clave: String) = (ficha?.get(clave) as? List<*>).orEmpty().isNotEmpty()
    val valorHora = (ficha?.get("valorHoraReferencial") as? Number)?.toInt() ?: 0
    val existe = ficha != null
    val items = listOf(
        Triple(user.fotoUrl.isNotBlank(), 20, Requisito(TEXTO_FOTO_CUIDADOR, critico = true)),
        Triple(existe, 30, Requisito("Crea tu ficha técnica: sin ella no apareces en búsquedas ni puedes postular", critico = true)),
        Triple(existe && texto("especializacion"), 10, Requisito("Indica tu especialidad o formación principal")),
        Triple(existe && valorHora > 0, 10, Requisito("Define tu valor por hora referencial")),
        Triple(existe && lista("comunas"), 10, Requisito("Agrega las comunas donde trabajas")),
        Triple(existe && lista("horarios"), 10, Requisito("Indica tus horarios disponibles")),
        Triple(existe && (texto("experiencia") || lista("experienciasLaborales") || lista("formacionAcademica")), 5,
            Requisito("Agrega tu experiencia o formación académica")),
        Triple(existe && lista("certificados"), 5, Requisito("Sube tus certificados para generar más confianza"))
    )
    return EstadoRequisitos(
        progreso = items.filter { it.first }.sumOf { it.second }.coerceIn(0, 100),
        pendientes = items.filterNot { it.first }.map { it.third }.sortedByDescending { it.critico }
    )
}

/** Barra de avance + lista de pendientes. No se dibuja si está todo completo. */
@Composable
fun TarjetaRequisitos(
    titulo: String,
    estado: EstadoRequisitos,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    secondaryTextColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    if (estado.pendientes.isEmpty()) return
    val customColors = CuidaleThemeExtras.customColors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = titulo,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = secondaryTextColor,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${estado.progreso}%",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = accentColor
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { estado.progreso / 100f },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
            color = accentColor,
            trackColor = accentColor.copy(alpha = 0.12f)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            estado.pendientes.forEach { req ->
                Surface(
                    color = if (req.critico) customColors.warningContainer.copy(alpha = 0.55f) else secondaryTextColor.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (req.critico) Icons.Default.WarningAmber else Icons.Default.Info,
                            contentDescription = null,
                            tint = if (req.critico) customColors.warning else accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = req.texto,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = if (req.critico) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (req.critico) customColors.warning else textColor.copy(alpha = 0.75f)
                        )
                    }
                }
            }
        }
    }
}
