package com.example.cuidaleapp.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import androidx.compose.ui.res.stringResource
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.Tarea
import com.example.cuidaleapp.models.tiposCuidadosEspeciales
import com.example.cuidaleapp.models.resumenClinico
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras

@Composable
fun ProfileInfoRow(icon: ImageVector, label: String, value: String, isPublic: Boolean = true, showVisibilityIcon: Boolean = true) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = value, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
        }
        if (showVisibilityIcon) {
            Icon(imageVector = if (isPublic) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = null, tint = if (isPublic) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else Color.Gray.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun ProfileDetailView(
    role: String,
    data: Map<String, Any>,
    isEditMode: Boolean = false,
    isSummary: Boolean = false,
    isExternal: Boolean = false,
    showEditButton: Boolean = !isExternal,
    tareasPlantilla: List<Tarea> = emptyList(),
    onEdit: () -> Unit,
    onEditTasks: (() -> Unit)? = null,
    onExpand: (() -> Unit)? = null,
    isBlurry: Boolean = false,
    contenidoCuidados: (@Composable () -> Unit)? = null
) {
    if (isSummary && onExpand != null) {
        FichaSummaryCard(
            role = role,
            data = data,
            onExpand = onExpand,
            onEdit = onEdit
        )
    } else {
        FullProfileDetailView(role, data, isEditMode, isExternal, showEditButton, tareasPlantilla, onEdit, onEditTasks, onExpand, isBlurry, contenidoCuidados)
    }
}

@Composable
fun FichaSummaryCard(
    role: String,
    data: Map<String, Any>,
    onExpand: () -> Unit,
    onEdit: () -> Unit
) {
    val customColors = CuidaleThemeExtras.customColors
    val shadowPalette = CuidaleThemeExtras.shadows
    val accentColor = if (role == "cuidador") MaterialTheme.colorScheme.primary else customColors.successStrong
    val textColor = MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val panelBg = customColors.panelBackground

    HardShadowPanel(
        backgroundColor = panelBg,
        shadowColor = shadowPalette.hardShadowPrimary.copy(alpha = 0.2f),
        cornerRadius = 24.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (role == "cuidador") stringResource(R.string.profile_mi_experiencia) else stringResource(R.string.ficha_patient_data),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (role == "representante" || data["tipo"] == "familiar") {
                val summaryPatientFoto = run {
                    val direct = data["fotoUrl"]?.toString()
                    if (!direct.isNullOrBlank() && direct != "n/a") direct
                    else (data["fotos"] as? List<*>)?.filterIsInstance<String>()?.firstOrNull { it.isNotBlank() } ?: ""
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        modifier = Modifier.size(56.dp),
                        shape = CircleShape,
                        color = accentColor.copy(alpha = 0.1f),
                        border = BorderStroke(2.dp, accentColor.copy(alpha = 0.4f))
                    ) {
                        if (summaryPatientFoto.isNotEmpty()) {
                            coil3.compose.SubcomposeAsyncImage(
                                model = summaryPatientFoto,
                                contentDescription = stringResource(R.string.historial_paciente),
                                modifier = Modifier.fillMaxSize().clip(CircleShape),
                                contentScale = ContentScale.Crop,
                                loading = { Box(Modifier.fillMaxSize().background(shimmerBrush())) }
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Person, null, tint = accentColor, modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = data["nombre_completo"]?.toString() ?: stringResource(R.string.common_not_specified),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                            color = textColor
                        )
                        Text(
                            text = stringResource(R.string.profile_age_gender_format, data["edad"] ?: "--", data["genero"] ?: stringResource(R.string.common_not_specified)),
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = textColor.copy(alpha = 0.05f))
                Spacer(modifier = Modifier.height(12.dp))
            }

            val preferences = if (role == "cuidador") {
                Pair(
                    (data["comunas"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                    (data["horarios"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                )
            } else {
                Pair(
                    (data["comunas_preferencia"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                    (data["horarios_preferencia"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                )
            }

            SummaryItem(
                icon = Icons.Default.Place,
                label = if (role == "cuidador") stringResource(R.string.caregiver_view_trabaja_en) else stringResource(R.string.profile_busca_en),
                value = preferences.first.joinToString(", ").ifEmpty { stringResource(R.string.common_not_specified) },
                accentColor = accentColor,
                textColor = textColor,
                secondaryTextColor = secondaryTextColor
            )

            SummaryItem(
                icon = Icons.Default.Schedule,
                label = stringResource(R.string.caregiver_view_disponibilidad),
                value = preferences.second.joinToString(", ").ifEmpty { stringResource(R.string.common_not_specified) },
                accentColor = accentColor,
                textColor = textColor,
                secondaryTextColor = secondaryTextColor
            )

            if (role == "cuidador") {
                SummaryItem(
                    icon = Icons.Default.School,
                    label = stringResource(R.string.caregiver_view_especialidad),
                    value = data["especializacion"]?.toString() ?: stringResource(R.string.common_not_specified),
                    accentColor = accentColor,
                    textColor = textColor,
                    secondaryTextColor = secondaryTextColor
                )
            } else {
                SummaryItem(
                    icon = Icons.Default.Accessibility,
                    label = stringResource(R.string.profile_dependencia),
                    value = data["nivel_dependencia"]?.toString() ?: stringResource(R.string.common_not_specified),
                    accentColor = accentColor,
                    textColor = textColor,
                    secondaryTextColor = secondaryTextColor
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            
            TextButton(
                onClick = onEdit,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(
                    stringResource(R.string.profile_ver_ficha_completa),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                    color = accentColor
                )
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = accentColor, modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
fun SummaryItem(
    icon: ImageVector,
    label: String,
    value: String,
    accentColor: Color,
    textColor: Color,
    secondaryTextColor: Color
) {
    Row(modifier = Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, modifier = Modifier.size(16.dp), tint = secondaryTextColor.copy(alpha = 0.6f))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
            color = secondaryTextColor
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FullProfileDetailView(
    role: String,
    data: Map<String, Any>,
    isEditMode: Boolean = false,
    isExternal: Boolean = false,
    showEditButton: Boolean = !isExternal,
    tareasPlantilla: List<Tarea> = emptyList(),
    onEdit: () -> Unit,
    onEditTasks: (() -> Unit)? = null,
    onExpand: (() -> Unit)? = null,
    isBlurry: Boolean = false,
    contenidoCuidados: (@Composable () -> Unit)? = null
) {
    val customColors = CuidaleThemeExtras.customColors
    val shadowPalette = CuidaleThemeExtras.shadows
    
    val accentColor = if (role == "cuidador") MaterialTheme.colorScheme.primary else customColors.successStrong
    val panelBg = customColors.panelBackground
    val textColor = MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
    ) {
        HardShadowPanel(
            backgroundColor = panelBg,
            shadowColor = shadowPalette.hardShadowPrimary.copy(alpha = 0.2f),
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.profile_detalles_ficha),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = accentColor
                    )
                    Row {
                        if (onExpand != null) {
                            TextButton(onClick = onExpand) {
                                Text(stringResource(R.string.profile_ver_menos), color = accentColor, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (!isEditMode && showEditButton) {
                            IconButton(
                                onClick = onEdit,
                                modifier = Modifier.background(accentColor.copy(alpha = 0.15f), CircleShape).size(36.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.profile_edit_content_desc), tint = accentColor, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = textColor.copy(alpha = if (customColors.isDark) 0.2f else 0.08f))
                
                val excludedKeys = mutableSetOf("fotoUrl", "fotos", "tipo", "ultima_actualizacion", "horarios", "comunas", "horarios_preferencia", "comunas_preferencia", "dieta")
                if (isExternal) {
                    excludedKeys.add("calle")
                    excludedKeys.add("numero")
                    excludedKeys.add("depto")
                }

                val preferredOrder = if (role == "cuidador") {
                    listOf("especializacion", "experiencia", "comunas", "descripcion")
                } else {
                    listOf(
                        "nombre_completo", "edad", "genero",
                        "nivel_dependencia", "movilidad", "comunicacion", 
                        "enfermedades", "discapacidades",
                        "region", "comuna", "calle", "numero", "depto",
                        "condiciones"
                    )
                }

                val dataToShow = data.filterKeys { it !in excludedKeys }
                
                if (role == "cuidador") {
                    val sortedKeys = dataToShow.keys.sortedBy { key ->
                        val index = preferredOrder.indexOf(key)
                        if (index == -1) Int.MAX_VALUE else index
                    }
                    FichaSectionCard(Icons.Default.School, stringResource(R.string.caregiver_view_especialidad), accentColor) {
                        sortedKeys.filter { it in setOf("especializacion", "experiencia") }.forEach { key ->
                            ProfileDataItem(key, dataToShow[key]!!, accentColor, textColor, secondaryTextColor, customColors.isDark)
                        }
                    }
                    if (dataToShow.containsKey("comunas")) {
                        FichaSectionCard(Icons.Default.Place, stringResource(R.string.caregiver_view_trabaja_en), accentColor) {
                            ProfileDataItem("comunas", dataToShow["comunas"]!!, accentColor, textColor, secondaryTextColor, customColors.isDark)
                        }
                    }
                    if (dataToShow.containsKey("descripcion")) {
                        FichaSectionCard(Icons.Default.FormatQuote, stringResource(R.string.caregiver_view_sobre_mi), accentColor) {
                            ProfileDataItem("descripcion", dataToShow["descripcion"]!!, accentColor, textColor, secondaryTextColor, customColors.isDark)
                        }
                    }
                    sortedKeys.filter { it !in setOf("especializacion", "experiencia", "comunas", "descripcion") }.forEach { key ->
                        ProfileDataItem(key, dataToShow[key]!!, accentColor, textColor, secondaryTextColor, customColors.isDark)
                    }
                } else {
                    val patientPhoto = data["fotoUrl"]?.toString()
                        ?.takeIf { it.isNotBlank() && it != "n/a" }
                        ?: (data["fotos"] as? List<*>)?.filterIsInstance<String>()
                            ?.firstOrNull { it.isNotBlank() }.orEmpty()
                    val patientName = data["nombre_completo"]?.toString()?.takeIf { it.isNotBlank() && it != "n/a" }
                        ?: stringResource(R.string.common_not_specified)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(140.dp),
                                shape = CircleShape,
                                color = customColors.avatarBackground,
                                border = BorderStroke(2.dp, accentColor.copy(alpha = 0.45f))
                            ) {
                                if (patientPhoto.isNotEmpty()) {
                                    coil3.compose.SubcomposeAsyncImage(
                                        model = patientPhoto,
                                        contentDescription = stringResource(R.string.historial_paciente),
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        loading = { Box(Modifier.fillMaxSize().background(shimmerBrush())) }
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Person, null, Modifier.size(64.dp), tint = secondaryTextColor)
                                    }
                                }
                            }
                            Text(
                                text = patientName,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(
                                    R.string.profile_age_gender_format,
                                    data["edad"] ?: "--",
                                    data["genero"] ?: stringResource(R.string.common_not_specified)
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = secondaryTextColor,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    val clavesSaludPrivada = setOf(
                        "enfermedades", "enfermedad_otro", "discapacidades", "discapacidad_otro",
                        "medicamentos", "alergias", "condiciones"
                    )

                    val sections = listOf(
                        R.string.profile_salud_dependencia to listOf("nivel_dependencia", "movilidad", "comunicacion"),
                        R.string.ficha_location to listOf("region", "comuna", "calle", "numero", "depto")
                    )
                    sections.forEach { (title, keys) ->
                        val fields = keys.mapNotNull { key -> dataToShow[key]?.let { key to it } }
                        if (fields.isNotEmpty()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            ProfileSectionHeader(stringResource(title), accentColor)
                            fields.forEach { (key, value) ->
                                ProfileDataItem(key, value, accentColor, textColor, secondaryTextColor, customColors.isDark)
                            }
                        }
                    }

                    // --- Información privada: salud + cuidados especiales en un mismo contenedor ---
                    val camposPrivados = dataToShow.filterKeys { it in clavesSaludPrivada }
                    Spacer(modifier = Modifier.height(16.dp))
                    PrivacidadPanel(
                        accentColor = accentColor,
                        secondaryTextColor = secondaryTextColor,
                        isDark = customColors.isDark,
                        bloqueado = isBlurry,
                        titulo = "Información privada de salud y cuidados"
                    ) {
                        if (!isBlurry) {
                            camposPrivados.forEach { (key, value) ->
                                ProfileDataItem(key, value, accentColor, textColor, secondaryTextColor, isDark = customColors.isDark)
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = accentColor.copy(alpha = 0.18f)
                            )

                            // Cuidados especiales: reflejo del plan de tareas del servicio.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Medication, null, tint = accentColor, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Cuidados especiales",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = accentColor,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!isEditMode && showEditButton && onEditTasks != null) {
                                    IconButton(onClick = onEditTasks, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.Edit, stringResource(R.string.profile_editar_tareas_cd), tint = accentColor, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            when {
                                contenidoCuidados != null -> contenidoCuidados()
                                tareasPlantilla.isEmpty() -> Text(
                                    stringResource(R.string.profile_no_tareas),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryTextColor.copy(alpha = 0.6f)
                                )
                                else -> tareasPlantilla.forEach { tarea ->
                                    TaskItemCardInView(tarea, accentColor, textColor, secondaryTextColor)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Texto basura determinista (misma entrada → mismo relleno) que simula contenido
 * real detrás de la censura. Se usa cuando el usuario no tiene permiso para ver
 * el dato: el valor real nunca se envía ni se pinta.
 *
 * @param semilla Cadena usada para derivar el relleno (normalmente la etiqueta del campo).
 * @param longitud Cantidad de caracteres de relleno a generar.
 * @return Cadena de relleno sin significado.
 */
fun textoBasura(semilla: String, longitud: Int = 18): String {
    val alfabeto = "abcdefghijklmnopqrstuvwxyz0123456789"
    var estado = semilla.hashCode()
    return buildString {
        repeat(longitud.coerceIn(6, 64)) {
            estado = estado * 31 + it
            append(alfabeto[Math.floorMod(estado, alfabeto.length)])
        }
    }
}

/**
 * Fila de dato censurado: muestra texto basura desenfocado para simular que hay
 * información. El valor real nunca se pasa al composable cuando está censurado.
 *
 * @param label Etiqueta visible del campo.
 * @param semilla Usada para generar el relleno estable.
 * @param bloqueado `true` para aplicar el efecto de censura.
 * @param valorReal Valor real; solo se pinta si `bloqueado` es false.
 */
@Composable
fun FilaCensurada(
    label: String,
    semilla: String,
    bloqueado: Boolean,
    accentColor: Color,
    secondaryTextColor: Color,
    valorReal: String? = null
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = secondaryTextColor.copy(alpha = 0.85f)
        )
        Spacer(Modifier.height(2.dp))
        if (bloqueado) {
            Text(
                text = textoBasura(semilla),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = secondaryTextColor,
                modifier = Modifier.blur(4.dp)
            )
        } else {
            Text(
                text = valorReal.orEmpty(),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

/**
 * Contenedor de información privada (salud + cuidados especiales).
 *
 * Si `bloqueado` es true, todo el contenido se difumina y encima se muestra,
 * centrado, un candado con un mensaje grande. Así, aunque se manipule el filtro
 * de desenfoque, solo se encontraría texto de relleno sin significado.
 */
@Composable
fun PrivacidadPanel(
    accentColor: Color,
    secondaryTextColor: Color,
    isDark: Boolean,
    bloqueado: Boolean = false,
    titulo: String = "Información privada",
    mensaje: String = "Se habilita cuando tengas una solicitud de cuidado activa.",
    content: @Composable ColumnScope.() -> Unit
) {
    val fondo = if (isDark) {
        accentColor.copy(alpha = 0.10f)
    } else {
        accentColor.copy(alpha = 0.06f)
    }
    val borde = accentColor.copy(alpha = if (bloqueado) 0.45f else 0.30f)
    val radius = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(radius)
            .background(fondo)
            .border(width = 1.dp, color = borde, shape = radius)
            .then(if (bloqueado) Modifier.heightIn(min = 180.dp) else Modifier)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .then(if (bloqueado) Modifier.blur(6.dp) else Modifier)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = accentColor.copy(alpha = 0.16f),
                    shape = CircleShape,
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (bloqueado) Icons.Default.Lock else Icons.Default.Shield,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = titulo,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = accentColor,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))

            if (bloqueado) {
                // Relleno sin significado: simula que hay datos debajo del velo.
                repeat(5) { indice ->
                    Text(
                        text = textoBasura("privado_$indice", 26 + (indice % 3) * 6),
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryTextColor
                    )
                    Spacer(Modifier.height(10.dp))
                }
            } else {
                content()
            }
        }

        if (bloqueado) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(fondo.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        color = accentColor.copy(alpha = 0.18f),
                        shape = CircleShape,
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Información privada",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = accentColor,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = mensaje,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTextColor,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun TaskItemCardInView(tarea: Tarea, accentColor: Color, textColor: Color, secondaryTextColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(accentColor.copy(alpha = 0.1f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = getIconForTaskType(tarea.tipo),
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(tarea.titulo, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = textColor)
            val horas = (listOf(tarea.horarioInicio) + tarea.horariosAdicionales)
                .filter(String::isNotBlank).distinct().sorted()
            if (tarea.tipo in tiposCuidadosEspeciales) {
                Text(getTipoTareaLabel(tarea.tipo), style = MaterialTheme.typography.labelMedium, color = secondaryTextColor)
                val dosis = tarea.resumenClinico
                if (dosis.isNotBlank()) Text(dosis, style = MaterialTheme.typography.bodySmall, color = textColor)
                Text(getFrecuenciaText(tarea), style = MaterialTheme.typography.bodySmall, color = secondaryTextColor)
                Spacer(Modifier.height(6.dp))
                HorasDeToma(horas)
            } else {
                Text((horas + getFrecuenciaText(tarea)).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = secondaryTextColor)
            }
        }
    }
}

@Composable
fun FichaSectionCard(
    icon: ImageVector,
    title: String,
    accentColor: Color,
    action: (@Composable () -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val bg = CuidaleThemeExtras.customColors.panelBackground
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, accentColor.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = accentColor.copy(alpha = 0.12f),
                shape = CircleShape,
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = accentColor, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            action?.invoke()
        }
        content()
    }
}

@Composable
fun ProfileSectionHeader(title: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.width(4.dp).height(16.dp).background(color, CircleShape))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black, letterSpacing = 1.sp),
            color = color
        )
    }
}

@Composable
fun ProfileDataItem(
    key: String,
    value: Any,
    accentColor: Color,
    textColor: Color,
    secondaryTextColor: Color,
    isDark: Boolean
) {
    val labelRes = when(key) {
        "especializacion" -> R.string.profile_label_especialidad_formacion
        "experiencia" -> R.string.profile_label_experiencia_previa
        "comunas" -> R.string.profile_label_comunas_preferencia
        "descripcion" -> R.string.profile_label_descripcion_mi
        "nombre_completo" -> R.string.profile_label_nombre_paciente
        "edad" -> R.string.caregiver_profile_edad
        "genero" -> R.string.profile_label_gender
        "vives_con_familiar" -> R.string.profile_label_vive_solicitante
        "region" -> R.string.profile_label_region
        "comuna" -> R.string.profile_label_comuna
        "calle" -> R.string.ficha_street_placeholder
        "numero" -> R.string.profile_label_numero
        "depto" -> R.string.profile_label_depto_block
        "comunas_preferencia" -> R.string.profile_label_comunas_interes
        "horarios_preferencia" -> R.string.profile_label_horarios_preferencia
        "nivel_dependencia" -> R.string.profile_label_nivel_dependencia
        "movilidad" -> R.string.profile_label_movilidad
        "comunicacion" -> R.string.profile_label_comunicacion
        "discapacidades" -> R.string.profile_label_discapacidades
        "discapacidad_otro" -> R.string.profile_label_otra_discapacidad
        "enfermedades" -> R.string.profile_label_enfermedades_cronicas
        "enfermedad_otro" -> R.string.profile_label_otra_enfermedad
        "dieta" -> R.string.profile_label_plan_alimentacion
        "medicamentos" -> R.string.profile_label_medicamentos
        "condiciones" -> R.string.profile_label_otras_observaciones
        else -> null
    }
    val label = labelRes?.let { stringResource(it) } ?: key.replace("_", " ").replaceFirstChar { it.uppercase() }
    
    val yesText = stringResource(R.string.profile_yes)
    val noText = stringResource(R.string.profile_no)
    val displayValue = when {
        key == "alergias" && value is List<*> -> if (value.isEmpty()) "Sin alergias registradas"
            else value.joinToString("\n") { "• $it" }
        value is List<*> -> if (value.all { it is Map<*, *> }) "" else value.joinToString(", ")
        value is Map<*, *> -> ""
        value is Boolean -> if (value) yesText else noText
        else -> value.toString()
    }
    
    if ((displayValue.isNotBlank() || value is List<*> || value is Map<*, *>) && displayValue != noText) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .background(textColor.copy(alpha = if (isDark) 0.08f else 0.03f), RoundedCornerShape(12.dp))
                .border(1.dp, textColor.copy(alpha = if (isDark) 0.15f else 0.06f), RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            val isComplex = value is List<*> || value is Map<*, *> || displayValue.length > 30
            
            if (!isComplex) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        val sectionIcon = when(key) {
                            "especializacion" -> Icons.Default.School
                            "experiencia" -> Icons.Default.History
                            "comunas", "region", "comuna" -> Icons.Default.Place
                            "nombre_completo" -> Icons.Default.Person
                            "edad" -> Icons.Default.Cake
                            "nivel_dependencia" -> Icons.Default.Accessibility
                            "enfermedades" -> Icons.Default.HealthAndSafety
                            else -> null
                        }
                        if (sectionIcon != null) {
                            Surface(
                                color = accentColor.copy(alpha = 0.10f),
                                shape = CircleShape,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(sectionIcon, contentDescription = null, tint = accentColor, modifier = Modifier.size(15.dp))
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = secondaryTextColor
                        )
                    }
                    Text(
                        text = displayValue,
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val sectionIcon = when(key) {
                        "especializacion" -> Icons.Default.School
                        "experiencia" -> Icons.Default.History
                        "comunas", "region", "comuna" -> Icons.Default.Place
                        "nombre_completo" -> Icons.Default.Person
                        "edad" -> Icons.Default.Cake
                        "nivel_dependencia" -> Icons.Default.Accessibility
                        "enfermedades" -> Icons.Default.HealthAndSafety
                        else -> null
                    }
                    if (sectionIcon != null) {
                        Icon(sectionIcon, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = secondaryTextColor
                    )
                }
                
                Spacer(modifier = Modifier.height(4.dp))

                if (displayValue.isNotBlank()) {
                    Text(
                        text = displayValue,
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor
                    )
                }
            }
        }
    }
}

@Composable
fun SearchPreferencesCard(
    role: String,
    data: Map<String, Any>,
    availableCommunes: List<String>,
    onUpdate: (List<String>, List<String>) -> Unit,
    accentColor: Color,
    panelBg: Color,
    textColor: Color,
    secondaryTextColor: Color,
    isLoading: Boolean = false,
    isOnline: Boolean = true
) {
    var isEditing by remember { mutableStateOf(false) }
    
    val currentCommunes = if (role == "cuidador") 
        (data["comunas"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
    else 
        (data["comunas_preferencia"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        
    val currentHorarios = if (role == "cuidador") 
        (data["horarios"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
    else 
        (data["horarios_preferencia"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()

    var tempCommunes by remember(isEditing, currentCommunes) { mutableStateOf(currentCommunes) }
    var tempHorarios by remember(isEditing, currentHorarios) { mutableStateOf(currentHorarios) }

    val shadowPalette = CuidaleThemeExtras.shadows

    HardShadowPanel(
        backgroundColor = panelBg,
        shadowColor = shadowPalette.hardShadowPrimary.copy(alpha = 0.2f),
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, null, tint = if (isOnline) accentColor else Color.Gray, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.profile_preferencias_busqueda),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, 
                        color = if (isOnline) textColor else textColor.copy(alpha = 0.5f)
                    )
                }
                if (!isEditing) {
                    IconButton(
                        onClick = { if (isOnline) isEditing = true },
                        enabled = isOnline,
                        modifier = Modifier.background(if (isOnline) accentColor.copy(alpha = 0.15f) else Color.Gray.copy(alpha = 0.1f), CircleShape).size(36.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.profile_editar_preferencias_cd), tint = if (isOnline) accentColor else Color.Gray, modifier = Modifier.size(18.dp))
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))

            if (!isOnline && !isEditing) {
                Text(
                    stringResource(R.string.profile_offline_preferencias),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Gray,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            if (isEditing) {
                SearchPreferencesFields(
                    role = role,
                    communes = tempCommunes,
                    horarios = tempHorarios,
                    availableCommunes = availableCommunes,
                    onCommunesChanged = { tempCommunes = it },
                    onHorariosChanged = { tempHorarios = it }
                )
                Spacer(modifier = Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    HardShadowButton(
                        text = stringResource(R.string.profile_cancelar_upper),
                        onClick = { isEditing = false },
                        modifier = Modifier.weight(1f).height(48.dp),
                        containerColor = if (CuidaleThemeExtras.customColors.isDark) Color.White.copy(alpha = 0.05f) else Color(0xFFE2E8F0),
                        contentColor = secondaryTextColor,
                        shadowColor = Color.Transparent,
                        isDark = CuidaleThemeExtras.customColors.isDark
                    )
                    HardShadowButton(
                        text = if (isLoading) stringResource(R.string.profile_guardando) else stringResource(R.string.caregiver_profile_guardar),
                        onClick = {
                            if (isOnline) {
                                onUpdate(tempCommunes, tempHorarios)
                                isEditing = false
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        containerColor = if (isOnline) accentColor else Color.Gray,
                        contentColor = Color.White,
                        shadowColor = shadowPalette.hardShadowPrimary,
                        isDark = CuidaleThemeExtras.customColors.isDark,
                        enabled = !isLoading && isOnline
                    )
                }
            } else {
                SummaryItem(
                    icon = Icons.Default.Place,
                    label = if (role == "cuidador") stringResource(R.string.profile_comunas_trabajo) else stringResource(R.string.profile_label_comunas_interes),
                    value = currentCommunes.joinToString(", ").ifEmpty { stringResource(R.string.profile_comunas_no_especificadas) },
                    accentColor = accentColor,
                    textColor = textColor,
                    secondaryTextColor = secondaryTextColor
                )
                SummaryItem(
                    icon = Icons.Default.Schedule,
                    label = if (role == "cuidador") stringResource(R.string.profile_horarios_disponibles) else stringResource(R.string.profile_horarios_interes),
                    value = currentHorarios.joinToString(", ").ifEmpty { stringResource(R.string.profile_horarios_no_especificados) },
                    accentColor = accentColor,
                    textColor = textColor,
                    secondaryTextColor = secondaryTextColor
                )
            }
        }
    }
}

@Composable
fun SearchPreferencesFields(
    role: String,
    communes: List<String>,
    horarios: List<String>,
    availableCommunes: List<String>,
    onCommunesChanged: (List<String>) -> Unit,
    onHorariosChanged: (List<String>) -> Unit
) {
    Column {
        CuidaleMultiSelectDropdown(
            label = if (role == "cuidador") stringResource(R.string.profile_comunas_trabajo_upper) else stringResource(R.string.profile_comunas_interes_upper),
            options = availableCommunes,
            selectedOptions = communes,
            maxSelection = 3,
            onOptionToggled = { option: String ->
                val newList = if (communes.contains(option)) communes - option
                else if (communes.size < 3) communes + option
                else communes
                onCommunesChanged(newList)
            }
        )
        Spacer(modifier = Modifier.height(20.dp))
        CuidaleMultiSelectDropdown(
            label = if (role == "cuidador") stringResource(R.string.profile_horarios_disponibilidad_upper) else stringResource(R.string.profile_horarios_interes_upper),
            options = listOf(
                stringResource(R.string.crear_solicitud_periodo_manana),
                stringResource(R.string.crear_solicitud_periodo_tarde),
                stringResource(R.string.crear_solicitud_periodo_noche),
                stringResource(R.string.profile_fines_semana)
            ),
            selectedOptions = horarios,
            onOptionToggled = { option: String ->
                val newList = if (horarios.contains(option)) horarios - option
                else horarios + option
                onHorariosChanged(newList)
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HorasDeToma(horas: List<String>) {
    if (horas.isEmpty()) {
        Text("Sin horas configuradas", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            horas.forEach { hora ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Text(
                        hora,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}