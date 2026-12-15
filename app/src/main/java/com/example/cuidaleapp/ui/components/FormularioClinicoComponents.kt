package com.example.cuidaleapp.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

// Piezas compartidas de los formularios de tareas, cuidados especiales y medicamentos.

/** Acepta solo dígitos y un separador decimal (coma o punto). Devuelve null si el texto no sirve. */
internal fun limpiarNumero(texto: String): String? {
    if (texto.length > 8) return null
    if (!texto.all { it.isDigit() || it == ',' || it == '.' }) return null
    if (texto.count { it == ',' || it == '.' } > 1) return null
    return texto
}

/** Interpreta "0,5" o "0.5" como número. Null si está vacío, no es un número o no es mayor que cero. */
internal fun numeroPositivo(texto: String): Double? =
    texto.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }

/** Deja el número con coma decimal, como se escribe en Chile ("0.50" → "0,50", "5," → "5"). */
internal fun formatearNumero(texto: String): String = texto.trim().replace('.', ',').trimEnd(',')

/** Extrae el número de una medida guardada como "0,5 g" o "2 unidades". */
internal fun numeroDeMedida(medida: String): String =
    medida.trim().substringBefore(' ').takeIf { it.isNotEmpty() && limpiarNumero(it) != null }.orEmpty()

/** Campo para cantidades: abre el teclado numérico y acepta coma o punto como decimal. */
@Composable
internal fun CampoNumerico(
    valor: String,
    onCambio: (String) -> Unit,
    etiqueta: String,
    sufijo: String,
    modifier: Modifier = Modifier,
    ayuda: String? = null,
    mostrarError: Boolean = false
) {
    OutlinedTextField(
        value = valor,
        onValueChange = { nuevo -> limpiarNumero(nuevo)?.let(onCambio) },
        modifier = modifier,
        label = { Text(etiqueta) },
        suffix = { Text(sufijo, fontWeight = FontWeight.SemiBold) },
        singleLine = true,
        isError = mostrarError,
        supportingText = if (ayuda != null) {
            { Text(ayuda) }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        shape = RoundedCornerShape(14.dp)
    )
}

/** Opciones excluyentes como chips; la elegida muestra un check. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipsSeleccion(
    opciones: List<String>,
    seleccionada: String,
    onSeleccion: (String) -> Unit,
    iconos: Map<String, ImageVector> = emptyMap()
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        opciones.forEach { opcion ->
            val elegida = opcion == seleccionada
            val icono = if (elegida) Icons.Default.Check else iconos[opcion]
            FilterChip(
                selected = elegida,
                onClick = { onSeleccion(opcion) },
                label = { Text(opcion) },
                leadingIcon = if (icono != null) {
                    { Icon(icono, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else null
            )
        }
    }
}

/** Título pequeño para un grupo de campos dentro de una sección. */
@Composable
internal fun EtiquetaCampo(texto: String, obligatorio: Boolean = false) {
    Text(
        text = if (obligatorio) "$texto *" else texto,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** Tarjeta de sección con su encabezado. */
@Composable
internal fun SeccionFormulario(
    titulo: String,
    icono: ImageVector,
    detalle: String? = null,
    medicamento: Boolean = false,
    contenido: @Composable ColumnScope.() -> Unit
) {
    val colores = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colores.surface,
        border = BorderStroke(1.dp, colores.outlineVariant),
        shadowElevation = 1.dp
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EncabezadoFormularioCuidado(titulo, icono, detalle, medicamento)
            contenido()
        }
    }
}

/** Cabecera destacada del formulario (crear o editar). */
@Composable
internal fun CabeceraFormulario(
    titulo: String,
    subtitulo: String,
    icono: ImageVector,
    medicamento: Boolean = false
) {
    val colores = MaterialTheme.colorScheme
    val fondo = if (medicamento) colores.tertiaryContainer else colores.primaryContainer
    val texto = if (medicamento) colores.onTertiaryContainer else colores.onPrimaryContainer
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = fondo,
        contentColor = texto
    ) {
        Row(
            Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(shape = CircleShape, color = texto.copy(alpha = 0.12f), contentColor = texto) {
                Icon(icono, contentDescription = null, modifier = Modifier.padding(12.dp).size(28.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(subtitulo, style = MaterialTheme.typography.bodySmall, color = texto.copy(alpha = 0.8f))
            }
        }
    }
}

/** Aviso de lo que falta para guardar y botones de cancelar y guardar. */
@Composable
internal fun AccionesFormulario(
    aviso: String?,
    textoGuardar: String,
    guardando: Boolean,
    onCancelar: () -> Unit,
    onGuardar: () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (aviso != null && !guardando) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    aviso,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = onCancelar,
                enabled = !guardando,
                modifier = Modifier.weight(1f).height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Cancelar") }
            Button(
                onClick = onGuardar,
                enabled = aviso == null && !guardando,
                modifier = Modifier.weight(1.6f).height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (guardando) "Guardando…" else textoGuardar, fontWeight = FontWeight.Bold)
            }
        }
    }
}
