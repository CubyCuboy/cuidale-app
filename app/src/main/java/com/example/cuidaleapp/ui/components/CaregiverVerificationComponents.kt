package com.example.cuidaleapp.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.cuidaleapp.R
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import com.example.cuidaleapp.models.*

val CERTIFICADO_FORMATOS_VALIDOS = setOf("pdf", "doc", "docx", "png", "jpg", "jpeg")

/** Verifica si la extensión de un archivo corresponde a un formato de certificado válido. */
fun formatoCertificadoValido(nombreArchivo: String): Boolean {
    val ext = nombreArchivo.substringAfterLast('.', "").lowercase()
    return ext in CERTIFICADO_FORMATOS_VALIDOS
}

/** Convierte una fecha ISO (yyyy-MM-dd) al formato visual dd/MM/yyyy. */
fun formatFechaVisual(valor: String): String {
    if (valor.isBlank()) return ""
    val parts = valor.split("-")
    return if (parts.size == 3 && parts[0].length == 4) "${parts[2]}/${parts[1]}/${parts[0]}" else valor
}

/** Calcula la duración entre dos fechas y la expresa en años/meses. */
fun calcularDuracion(inicio: String, fin: String): String {
    if (inicio.isBlank()) return ""
    val parse = { s: String -> runCatching { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).parse(s) }.getOrNull() }
    val start = parse(inicio) ?: return ""
    val end = if (fin.isBlank()) java.util.Date() else (parse(fin) ?: return "")
    val calS = java.util.Calendar.getInstance().apply { time = start }
    val calE = java.util.Calendar.getInstance().apply { time = end }
    var years = calE.get(java.util.Calendar.YEAR) - calS.get(java.util.Calendar.YEAR)
    var months = calE.get(java.util.Calendar.MONTH) - calS.get(java.util.Calendar.MONTH)
    if (months < 0) { years--; months += 12 }
    return when {
        years <= 0 && months <= 0 -> "menos de un mes"
        years <= 0 -> "$months ${if (months == 1) "mes" else "meses"}"
        months <= 0 -> "$years ${if (years == 1) "año" else "años"}"
        else -> "$years ${if (years == 1) "año" else "años"} $months ${if (months == 1) "mes" else "meses"}"
    }
}

/** Calcula la edad a partir de una fecha de nacimiento ISO. */
fun calcularEdad(fechaNacimiento: String): String {
    if (fechaNacimiento.isBlank()) return "--"
    return try {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        val birth = fmt.parse(fechaNacimiento) ?: return "--"
        val birthCal = java.util.Calendar.getInstance().apply { time = birth }
        val nowCal = java.util.Calendar.getInstance()
        var age = nowCal.get(java.util.Calendar.YEAR) - birthCal.get(java.util.Calendar.YEAR)
        if (nowCal.get(java.util.Calendar.DAY_OF_YEAR) < birthCal.get(java.util.Calendar.DAY_OF_YEAR)) age--
        "$age años"
    } catch (e: Exception) {
        "--"
    }
}

@Composable
fun VerificationBadge(verificacionOficial: String) {
    val verified = verificacionOficial.equals("verificado", ignoreCase = true)
    val colors = CuidaleThemeExtras.customColors
    CuidaleStatusBadge(
        text = stringResource(if (verified) R.string.caregiver_profile_verificado else R.string.caregiver_profile_sin_verificacion),
        indicator = if (verified) colors.success else colors.warning,
        container = if (verified) CuidaleThemeExtras.successContainer else colors.warningContainer
    )
}

@Composable
fun ConsejoFotoPerfil(onUploadPhoto: () -> Unit = {}) {
    Surface(
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.caregiver_profile_consejo_titulo), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.caregiver_profile_consejo_desc), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }
            TextButton(onClick = onUploadPhoto) { Text(stringResource(R.string.caregiver_profile_subir)) }
        }
    }
}

internal val criteriosResena = linkedMapOf(
    "trato" to "Trato con el paciente", "puntualidad" to "Puntualidad",
    "atencion" to "Atención", "profesionalismo" to "Profesionalismo"
)

internal fun leerResena(doc: com.google.firebase.firestore.DocumentSnapshot): CalificacionPublica? {
    val nota = (doc.get("calificacion") as? Number)?.toDouble()?.takeIf { it in 1.0..5.0 } ?: return null
    val campos = doc.get("notas") as? Map<*, *>
    return CalificacionPublica(
        autorNombre = doc.getString("autorNombre").orEmpty(),
        autorUid = doc.getString("autorUid") ?: doc.getString("autorId").orEmpty(),
        calificacion = nota,
        observacion = doc.getString("comentario") ?: doc.getString("observacion").orEmpty(),
        fecha = doc.get("fecha") as? com.google.firebase.Timestamp,
        notas = criteriosResena.keys.mapNotNull { k ->
            (campos?.get(k) as? Number)?.toInt()?.let { k to it }
        }.toMap()
    )
}

@Composable
fun RatingStars(
    rating: Double,
    modifier: Modifier = Modifier,
    maxStars: Int = 5,
    starSize: androidx.compose.ui.unit.Dp = 16.dp,
    starColor: Color = Color(0xFFFFB300),
    emptyColor: Color = Color(0xFFD1D5DB),
    spacing: androidx.compose.ui.unit.Dp = 2.dp
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..maxStars) {
            val starValue = i.toDouble()
            val fillFraction = when {
                rating >= starValue - 0.25 -> 1.0f
                rating >= starValue - 0.75 -> 0.5f
                else -> 0.0f
            }
            
            Box(modifier = Modifier.size(starSize), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.StarBorder,
                    contentDescription = null,
                    tint = emptyColor,
                    modifier = Modifier.fillMaxSize()
                )
                if (fillFraction > 0f) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = starColor,
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                clipRect(
                                    left = 0f,
                                    top = 0f,
                                    right = size.width * fillFraction,
                                    bottom = size.height
                                ) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                    )
                }
            }
            if (i < maxStars && spacing > 0.dp) {
                Spacer(modifier = Modifier.width(spacing))
            }
        }
    }
}

@Composable
internal fun DesgloseResena(resena: CalificacionPublica) {
    if (resena.notas.isEmpty()) return
    Spacer(Modifier.height(6.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        criteriosResena.forEach { (clave, nombre) ->
            resena.notas[clave]?.let { nota ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(nombre, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RatingStars(rating = nota.toDouble(), starSize = 12.dp, spacing = 1.dp)
                        Spacer(Modifier.width(4.dp))
                        Text("$nota / 5", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ResenasPublicas(
    uid: String,
    modifier: Modifier = Modifier,
    resaltada: Boolean = false
) {
    var resenas by remember(uid) { mutableStateOf<List<CalificacionPublica>?>(null) }
    var fallo by remember(uid) { mutableStateOf(false) }
    var intento by remember(uid) { mutableIntStateOf(0) }
    if (uid.isBlank()) return

    DisposableEffect(uid, intento) {
        val registro = com.google.firebase.firestore.FirebaseFirestore.getInstance()
            .collection("fichas").document(uid).collection("resenas")
            .addSnapshotListener { snapshot, error ->
                fallo = error != null
                if (snapshot != null) {
                    resenas = snapshot.documents.mapNotNull(::leerResena)
                        .sortedByDescending { it.fecha }
                        .distinctBy { it.autorUid.ifBlank { it.toString() } }
                }
            }
        onDispose { registro.remove() }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        CalificacionesSection(
            calificaciones = resenas.orEmpty(),
            resaltada = resaltada,
            titulo = "Reseñas públicas",
            textoVacio = when {
                fallo -> "No se pudieron cargar las reseñas."
                resenas == null -> "Cargando reseñas…"
                else -> null
            }
        )
        if (fallo) {
            TextButton(onClick = { fallo = false; intento++ }) { Text("Reintentar") }
        }
    }
}

@Composable
fun CalificacionesSection(
    calificaciones: List<CalificacionPublica>,
    modifier: Modifier = Modifier,
    resaltada: Boolean = false,
    titulo: String? = null,
    textoVacio: String? = null,
    mostrarPromedio: Boolean = true
) {
    var sortOrder by remember { mutableStateOf("recientes") }
    val sorted = when (sortOrder) {
        "asc" -> calificaciones.sortedBy { it.calificacion }
        "desc" -> calificaciones.sortedByDescending { it.calificacion }
        else -> calificaciones.sortedByDescending { it.fecha?.toDate()?.time ?: 0L }
    }
    val promedio = if (calificaciones.isNotEmpty()) calificaciones.map { it.calificacion }.average() else 0.0

    val highlightBrush by animateColorAsState(
        targetValue = if (resaltada) Color(0x33FFD700) else Color.Transparent,
        animationSpec = tween(800),
        label = "highlight"
    )

    Box(
        modifier = Modifier
            .then(modifier)
            .background(highlightBrush, RoundedCornerShape(16.dp))
    ) {
        SectionCard(
            title = titulo ?: stringResource(R.string.caregiver_profile_calificaciones),
            subtitle = if (calificaciones.isEmpty()) null
            else if (calificaciones.size == 1) stringResource(R.string.caregiver_profile_resena_una, calificaciones.size)
            else stringResource(R.string.caregiver_profile_resenas_varias, calificaciones.size),
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Default.Star
        ) {
        if (calificaciones.isEmpty()) {
            PlaceholderText(textoVacio ?: stringResource(R.string.caregiver_profile_sin_calificaciones))
        } else {
            if (mostrarPromedio) Surface(
                color = Color(0xFFFFF8E1),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(String.format("%.2f", promedio), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = Color(0xFFB47800))
                    Spacer(Modifier.width(8.dp))
                    RatingStars(rating = promedio, starSize = 18.dp, spacing = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.caregiver_profile_de_5_0), style = MaterialTheme.typography.bodySmall, color = Color.Gray, modifier = Modifier.weight(1f))
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { expanded = true }) { Text(stringResource(R.string.caregiver_profile_ordenar), fontWeight = FontWeight.Bold) }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.caregiver_profile_orden_recientes)) }, onClick = { sortOrder = "recientes"; expanded = false })
                            DropdownMenuItem(text = { Text(stringResource(R.string.caregiver_profile_orden_asc)) }, onClick = { sortOrder = "asc"; expanded = false })
                            DropdownMenuItem(text = { Text(stringResource(R.string.caregiver_profile_orden_desc)) }, onClick = { sortOrder = "desc"; expanded = false })
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            sorted.forEach { c ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                modifier = Modifier.size(36.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(c.autorNombre.take(1).uppercase(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.autorNombre.ifBlank { stringResource(R.string.caregiver_profile_anonimo) }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                c.fecha?.let {
                                    Text(java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.ROOT).format(it.toDate()), style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                                }
                            }
                            Surface(color = Color(0xFFFFF8E1), shape = RoundedCornerShape(50)) {
                                Row(
                                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RatingStars(rating = c.calificacion, starSize = 13.dp, spacing = 1.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(String.format("%.1f", c.calificacion), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium, color = Color(0xFFB47800))
                                }
                            }
                        }
                        DesgloseResena(c)
                        if (c.observacion.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(c.observacion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
fun FormacionAcademicaSection(list: List<FormacionAcademica>, modifier: Modifier = Modifier) {
    SectionCard(
        title = stringResource(R.string.caregiver_profile_formacion),
        subtitle = if (list.isEmpty()) null
        else if (list.size == 1) stringResource(R.string.caregiver_profile_registro_uno, list.size)
        else stringResource(R.string.caregiver_profile_registros_varios, list.size),
        modifier = modifier,
        icon = Icons.Default.School
    ) {
        if (list.isEmpty()) {
            PlaceholderText(stringResource(R.string.caregiver_profile_sin_formacion))
        } else {
            list.forEach { f ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(modifier = Modifier.size(38.dp), shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.School, null, modifier = Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.titulo.ifBlank { stringResource(R.string.caregiver_profile_sin_titulo) }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            if (f.institucion.isNotBlank()) {
                                Text(f.institucion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (f.anioInicio.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), shape = RoundedCornerShape(50)) {
                                    Text(
                                        "${formatFechaVisual(f.anioInicio)} - ${if (f.anioFin.isBlank()) stringResource(R.string.caregiver_profile_actualidad) else formatFechaVisual(f.anioFin)} · ${calcularDuracion(f.anioInicio, f.anioFin)}",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExperienciasLaboralesSection(list: List<ExperienciaLaboral>, modifier: Modifier = Modifier) {
    SectionCard(
        title = stringResource(R.string.caregiver_profile_experiencia),
        subtitle = if (list.isEmpty()) null
        else if (list.size == 1) stringResource(R.string.caregiver_profile_experiencia_una, list.size)
        else stringResource(R.string.caregiver_profile_experiencias_varias, list.size),
        modifier = modifier,
        icon = Icons.Default.Work
    ) {
        if (list.isEmpty()) {
            PlaceholderText(stringResource(R.string.caregiver_profile_sin_experiencia))
        } else {
            list.forEach { e ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(modifier = Modifier.size(38.dp), shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Work, null, modifier = Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.cargo.ifBlank { stringResource(R.string.caregiver_profile_cargo) }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            if (e.empresa.isNotBlank()) {
                                Text(e.empresa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (e.desde.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), shape = RoundedCornerShape(50)) {
                                    Text(
                                        "${formatFechaVisual(e.desde)} - ${if (e.hasta.isBlank()) stringResource(R.string.caregiver_profile_actualidad) else formatFechaVisual(e.hasta)} · ${calcularDuracion(e.desde, e.hasta)} ${if (e.tiempoExperiencia.isNotBlank()) "(${e.tiempoExperiencia})" else ""}",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (e.descripcion.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(e.descripcion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CertificadosSection(list: List<Certificado>, modifier: Modifier = Modifier) {
    SectionCard(
        title = stringResource(R.string.caregiver_profile_certificados),
        subtitle = if (list.isEmpty()) null
        else if (list.size == 1) stringResource(R.string.caregiver_profile_documento_uno, list.size)
        else stringResource(R.string.caregiver_profile_documentos_varios, list.size),
        modifier = modifier,
        icon = Icons.Default.Description
    ) {
        if (list.isEmpty()) {
            PlaceholderText(stringResource(R.string.caregiver_profile_sin_certificados))
        } else {
            list.forEach { c ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(38.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Description, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.nombre.ifBlank { stringResource(R.string.caregiver_profile_documento) }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (c.tipoArchivo.isNotBlank()) {
                                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(50)) {
                                        Text(
                                            c.tipoArchivo.uppercase(),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }
                                Surface(
                                    color = if (c.estadoValidacion.equals("verificado", true)) Color(0xFFE5F8E8) else Color(0xFFFFF3E0),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        c.estadoValidacion.replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale.ROOT) else it.toString() },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (c.estadoValidacion.equals("verificado", true)) Color(0xFF2E7D32) else Color(0xFFE65100)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReferenciasLaboralesSection(list: List<ReferenciaLaboral>, modifier: Modifier = Modifier) {
    SectionCard(
        title = stringResource(R.string.caregiver_profile_referencias),
        subtitle = if (list.isEmpty()) null
        else if (list.size == 1) stringResource(R.string.caregiver_profile_referencia_una, list.size)
        else stringResource(R.string.caregiver_profile_referencias_varias, list.size),
        modifier = modifier,
        icon = Icons.Default.Group
    ) {
        if (list.isEmpty()) {
            PlaceholderText(stringResource(R.string.caregiver_profile_sin_referencias))
        } else {
            list.forEach { r ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                modifier = Modifier.size(34.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Person, null, modifier = Modifier.size(17.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.nombre.ifBlank { stringResource(R.string.caregiver_profile_referencia) }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                if (r.empresa.isNotBlank()) {
                                    Text(r.empresa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (r.cargo.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), shape = RoundedCornerShape(50)) {
                                Text(
                                    r.cargo,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (r.detalle.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(r.detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ValorHoraSection(valor: Int, modifier: Modifier = Modifier) {
    if (valor > 0) {
        Surface(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
            shape = RoundedCornerShape(12.dp),
            modifier = modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AttachMoney, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.caregiver_profile_valor_hora_referencial), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.caregiver_profile_valor_hora_con_valor, valor.toString()), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (!subtitle.isNullOrBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun PlaceholderText(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text,
            modifier = Modifier.padding(14.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray
        )
    }
}
