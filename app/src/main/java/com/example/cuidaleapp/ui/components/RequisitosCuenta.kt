package com.example.cuidaleapp.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.AssignmentTurnedIn
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import com.example.cuidaleapp.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.models.UserData

/**
 * Requisitos de la cuenta, separados en dos grupos:
 *  - Perfil: datos personales (foto, teléfono, descripción, ubicación, RUT).
 *  - Ficha: la ficha técnica del cuidador o la del familiar y sus datos principales.
 * La foto del cuidador es transversal: aparece en ambos, porque sin foto Y sin ficha el cuidador no es visible
 * en búsquedas ni en el mapa. Los accesos de un vínculo previo se manejan por separado.
 * "critico" = bloquea la visibilidad o el uso de la app; el resto son recomendaciones.
 */
data class Requisito(val texto: String, val critico: Boolean = false)

data class EstadoRequisitos(val progreso: Int, val pendientes: List<Requisito>)

private fun esCuidador(user: UserData) = user.rol.equals("cuidador", ignoreCase = true)

const val TEXTO_FOTO_CUIDADOR = "Añade una foto a tu perfil"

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

data class RequisitosFicha(
    val accionesNecesarias: List<Requisito>,
    val informacionOpcional: EstadoRequisitos
)

private fun estadoOpcional(campos: List<Pair<Boolean, Requisito>>) = EstadoRequisitos(
    progreso = campos.count { it.first } * 100 / campos.size,
    pendientes = campos.filterNot { it.first }.map { it.second }
)

/** [ficha] = datos de la ficha guardada, o null si todavía no existe. */
fun requisitosFicha(user: UserData, ficha: Map<String, Any?>?): RequisitosFicha {
    fun texto(clave: String) = when (val valor = ficha?.get(clave)) {
        is String -> valor.isNotBlank()
        is Number -> valor.toDouble() > 0
        else -> false
    }
    if (!esCuidador(user)) {
        val edad = ficha?.get("edad")?.toString()?.trim()?.toDoubleOrNull()
        val obligatorios = listOf(
            texto("nombre_completo") to Requisito("Escribe el nombre completo del familiar", critico = true),
            (edad != null && edad.isFinite() && edad >= 0) to Requisito("Registra la edad del familiar", critico = true),
            texto("comuna") to Requisito("Elige la comuna del familiar", critico = true),
            (texto("calle") && texto("numero")) to Requisito("Indica la dirección con calle y número", critico = true),
            texto("nivel_dependencia") to Requisito("Indica el nivel de dependencia del familiar", critico = true)
        )
        val opcionales = listOf(
            texto("movilidad") to Requisito("Indica cómo se moviliza el familiar"),
            texto("comunicacion") to Requisito("Indica cómo se comunica el familiar")
        )
        return RequisitosFicha(obligatorios.filterNot { it.first }.map { it.second }, estadoOpcional(opcionales))
    }
    val tieneCertificado = (ficha?.get("certificados") as? List<*>)?.any { item ->
        val datos = item as? Map<*, *> ?: return@any false
        (datos["urlArchivo"] as? String)?.isNotBlank() == true ||
            (datos["storagePath"] as? String)?.isNotBlank() == true
    } == true
    fun lista(clave: String) = (ficha?.get(clave) as? List<*>).orEmpty().isNotEmpty()
    val valorHora = (ficha?.get("valorHoraReferencial") as? Number)?.toInt() ?: 0
    val obligatorios = listOf(
        user.fotoUrl.isNotBlank() to Requisito(TEXTO_FOTO_CUIDADOR, critico = true),
        texto("especializacion") to Requisito("Indica tu especialidad o formación principal", critico = true),
        tieneCertificado to Requisito("Sube al menos un certificado", critico = true)
    )
    val opcionales = listOf(
        (valorHora > 0) to Requisito("Define tu valor por hora referencial"),
        lista("comunas") to Requisito("Agrega las comunas donde trabajas"),
        lista("horarios") to Requisito("Indica tus horarios disponibles"),
        (texto("experiencia") || lista("experienciasLaborales") || lista("formacionAcademica")) to
            Requisito("Agrega tu experiencia o formación académica")
    )
    return RequisitosFicha(obligatorios.filterNot { it.first }.map { it.second }, estadoOpcional(opcionales))
}

/** Progreso y requisitos pendientes. Las fichas pueden mostrar también el estado completo. */
@Composable
fun TarjetaRequisitos(
    titulo: String,
    estado: EstadoRequisitos,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    secondaryTextColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    descripcionObligatorios: Int = R.string.requisitos_visibilidad,
    mostrarCompleto: Boolean = false,
    mostrarAcciones: Boolean = true
) {
    if (estado.pendientes.isEmpty() && !mostrarCompleto) return
    val colors = MaterialTheme.colorScheme
    val recomendaciones = estado.pendientes.filterNot { it.critico }
    val progreso by animateFloatAsState(estado.progreso / 100f, tween(350), label = "progresoRequisitos")
    Column(modifier = modifier.fillMaxWidth()) {
        if (mostrarAcciones) {
            AccionesObligatorias(estado.pendientes.filter { it.critico }, descripcionObligatorios)
            if (estado.pendientes.any { it.critico }) Spacer(Modifier.height(12.dp))
        }
        Surface(
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        if (estado.progreso == 100) Icons.Default.CheckCircle else Icons.Default.AssignmentTurnedIn,
                        contentDescription = null, tint = accentColor
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(titulo, style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold, color = textColor)
                        Text(
                            if (estado.pendientes.isEmpty()) stringResource(R.string.requisitos_completo)
                            else stringResource(R.string.requisitos_pendientes_progreso, estado.pendientes.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor
                        )
                    }
                    Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
                        shape = RoundedCornerShape(12.dp)) {
                        Text("${estado.progreso}%", modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
                LinearProgressIndicator(
                    progress = { progreso },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                    color = accentColor,
                    trackColor = colors.surfaceVariant
                )
            }
        }
        if (recomendaciones.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                stringResource(R.string.requisitos_recomendaciones),
                style = MaterialTheme.typography.labelLarge,
                color = secondaryTextColor
            )
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                recomendaciones.forEach { req ->
                    Surface(
                        color = colors.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null,
                                tint = accentColor, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(req.texto, color = textColor, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AccionesObligatorias(
    acciones: List<Requisito>,
    descripcion: Int,
    titulo: Int = R.string.requisitos_obligatorios,
    discreta: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (acciones.isEmpty()) return

    val colors = MaterialTheme.colorScheme
    val encabezado = if (discreta) lerp(colors.surfaceContainerLow, colors.error, 0.08f) else colors.error
    val tituloColor = if (discreta) colors.onSurface else colors.onError
    val detalleColor = if (discreta) colors.onSurfaceVariant else colors.onError
    Surface(
        color = if (discreta) colors.surfaceContainerLow else colors.surface,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (discreta) lerp(colors.outlineVariant, colors.error, 0.24f) else colors.error.copy(alpha = 0.72f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Column(
                modifier = Modifier.fillMaxWidth().background(encabezado).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    stringResource(titulo),
                    color = tituloColor,
                    style = if (discreta) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(stringResource(descripcion), color = detalleColor, style = MaterialTheme.typography.bodyMedium)
            }
            acciones.forEachIndexed { index, accion ->
                if (index > 0) HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = colors.outlineVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = RoundedCornerShape(8.dp), color = if (discreta) lerp(colors.surfaceContainerLow, colors.error, 0.12f) else colors.errorContainer) {
                        Icon(Icons.Default.CheckBoxOutlineBlank, contentDescription = null,
                            tint = if (discreta) colors.error else colors.onErrorContainer, modifier = Modifier.padding(6.dp).size(18.dp))
                    }
                    Text(accion.texto, style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Requisitos propios de una ficha guardada, al consultarla en modo lectura. */
@Composable
internal fun RequisitosFichaEnVista(
    usuario: UserData,
    rol: String,
    datos: Map<String, Any?>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    if (rol != "cuidador" && rol != "representante") return
    val estado = requisitosFicha(usuario.copy(rol = rol), datos)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TarjetaRequisitos(
            titulo = stringResource(R.string.requisitos_informacion_opcional),
            estado = estado.informacionOpcional,
            accentColor = accentColor,
            mostrarCompleto = true,
            mostrarAcciones = false
        )
        AccionesObligatorias(
            acciones = estado.accionesNecesarias,
            titulo = R.string.requisitos_acciones_visibilidad,
            descripcion = R.string.requisitos_acciones_visibilidad_descripcion,
            discreta = true
        )
    }
}
