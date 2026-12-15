package com.example.cuidaleapp.ui.components

import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.example.cuidaleapp.R
import com.example.cuidaleapp.models.FrecuenciaTarea
import com.example.cuidaleapp.models.OpcionesClinicas
import com.example.cuidaleapp.models.Tarea
import com.example.cuidaleapp.models.TipoTarea
import com.example.cuidaleapp.ui.theme.CuidaleThemeExtras
import java.util.UUID
import java.util.Locale

@Composable
fun TaskItemCard(
    tarea: Tarea,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    val customColors = CuidaleThemeExtras.customColors
    val isDark = customColors.isDark
    val shadowPalette = CuidaleThemeExtras.shadows
    
    HardShadowPanel(
        backgroundColor = if (isDark) customColors.panelBackground.copy(alpha = 0.7f) else Color.White,
        shadowColor = shadowPalette.hardShadowPrimary.copy(alpha = 0.15f),
        cornerRadius = 16.dp,
        modifier = Modifier.padding(vertical = 4.dp).clickable { onEdit() },
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = accentColor.copy(alpha = 0.15f),
                shape = CircleShape,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = getIconForTaskType(tarea.tipo),
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            
            Spacer(modifier = Modifier.width(16.dp))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tarea.titulo,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val frecuenciaText = getFrecuenciaText(tarea)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "${tarea.horarioInicio} • $frecuenciaText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            
            Row {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, null, tint = accentColor.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

fun getIconForTaskType(tipo: TipoTarea): ImageVector {
    return when (tipo) {
        TipoTarea.COMIDA -> Icons.Default.Restaurant
        TipoTarea.MEDICACION -> Icons.Default.Medication
        TipoTarea.HIGIENE -> Icons.Default.HotTub
        TipoTarea.ACTIVIDAD -> Icons.AutoMirrored.Filled.DirectionsRun
        TipoTarea.INYECCION -> Icons.Default.Science
        TipoTarea.CAMBIO_SUERO -> Icons.Default.LocalHospital
        TipoTarea.CAMBIO_POSTURA -> Icons.Default.Accessibility
        TipoTarea.OTRO -> Icons.AutoMirrored.Filled.Assignment
    }
}

@Composable
fun getFrecuenciaText(tarea: Tarea): String {
    return when (tarea.frecuencia) {
        FrecuenciaTarea.DIARIA -> stringResource(R.string.task_frecuencia_diaria)
        FrecuenciaTarea.SEMANAL -> {
            val diasNombres = StringBuilder()
            var primeraDia = true
            for (dia in tarea.diasSeleccionados) {
                if (!primeraDia) diasNombres.append(", ")
                primeraDia = false
                diasNombres.append(dayToName(dia))
            }
            stringResource(R.string.task_frecuencia_semanal, diasNombres.toString())
        }
        FrecuenciaTarea.MENSUAL -> {
            val diasStr = tarea.diasSeleccionados.joinToString()
            val mesesNombres = StringBuilder()
            var primerMes = true
            for (mes in tarea.mesesSeleccionados) {
                if (!primerMes) mesesNombres.append(", ")
                primerMes = false
                mesesNombres.append(monthToName(mes))
            }
            val mesesStr = mesesNombres.toString()
            if (mesesStr.isEmpty()) {
                stringResource(R.string.task_frecuencia_mensual, diasStr)
            } else {
                stringResource(R.string.task_frecuencia_mensual_con_meses, diasStr, mesesStr)
            }
        }
        FrecuenciaTarea.UNA_VEZ -> stringResource(R.string.task_frecuencia_una_vez, tarea.fechaEspecifica.orEmpty())
    }
}

@Composable
fun dayToName(day: Int): String {
    return when (day) {
        1 -> stringResource(R.string.task_dia_lun)
        2 -> stringResource(R.string.task_dia_mar)
        3 -> stringResource(R.string.task_dia_mie)
        4 -> stringResource(R.string.task_dia_jue)
        5 -> stringResource(R.string.task_dia_vie)
        6 -> stringResource(R.string.task_dia_sab)
        7 -> stringResource(R.string.task_dia_dom)
        else -> ""
    }
}

@Composable
fun monthToName(month: Int): String {
    return when (month) {
        1 -> stringResource(R.string.task_mes_ene)
        2 -> stringResource(R.string.task_mes_feb)
        3 -> stringResource(R.string.task_mes_mar)
        4 -> stringResource(R.string.task_mes_abr)
        5 -> stringResource(R.string.task_mes_may)
        6 -> stringResource(R.string.task_mes_jun)
        7 -> stringResource(R.string.task_mes_jul)
        8 -> stringResource(R.string.task_mes_ago)
        9 -> stringResource(R.string.task_mes_sep)
        10 -> stringResource(R.string.task_mes_oct)
        11 -> stringResource(R.string.task_mes_nov)
        12 -> stringResource(R.string.task_mes_dic)
        else -> ""
    }
}

@Composable
fun getTipoTareaLabel(tipo: TipoTarea): String {
    return when (tipo) {
        TipoTarea.COMIDA -> stringResource(R.string.task_tipo_comida)
        TipoTarea.MEDICACION -> stringResource(R.string.task_tipo_medicacion)
        TipoTarea.HIGIENE -> stringResource(R.string.task_tipo_higiene)
        TipoTarea.ACTIVIDAD -> stringResource(R.string.task_tipo_actividad)
        TipoTarea.INYECCION -> stringResource(R.string.task_tipo_inyeccion)
        TipoTarea.CAMBIO_SUERO -> stringResource(R.string.task_tipo_suero)
        TipoTarea.CAMBIO_POSTURA -> stringResource(R.string.task_tipo_postura)
        TipoTarea.OTRO -> stringResource(R.string.task_tipo_otro)
    }
}

@Composable
fun getFrecuenciaOpcionLabel(frecuencia: FrecuenciaTarea): String {
    return when (frecuencia) {
        FrecuenciaTarea.DIARIA -> stringResource(R.string.task_frecuencia_opcion_diaria)
        FrecuenciaTarea.SEMANAL -> stringResource(R.string.task_frecuencia_opcion_semanal)
        FrecuenciaTarea.MENSUAL -> stringResource(R.string.task_frecuencia_opcion_mensual)
        FrecuenciaTarea.UNA_VEZ -> stringResource(R.string.task_frecuencia_opcion_una_vez)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskCreationScreen(
    onCancel: () -> Unit,
    onConfirm: (Tarea) -> Unit,
    accentColor: Color,
    defaultType: TipoTarea = TipoTarea.OTRO,
    initialTarea: Tarea? = null,
    existingTasks: List<Tarea> = emptyList(),
    categorias: List<TipoTarea> = TipoTarea.entries,
    puedeGuardar: Boolean = true,
    guardando: Boolean = false
) {
    var titulo by rememberSaveable { mutableStateOf(initialTarea?.titulo ?: "") }
    var descripcion by rememberSaveable { mutableStateOf(initialTarea?.descripcion ?: "") }
    var tipo by rememberSaveable { mutableStateOf(initialTarea?.tipo ?: defaultType) }
    var frecuencia by rememberSaveable { mutableStateOf(initialTarea?.frecuencia ?: FrecuenciaTarea.DIARIA) }
    var diasSeleccionados by rememberSaveable { mutableStateOf<List<Int>>(initialTarea?.diasSeleccionados ?: emptyList()) }
    var mesesSeleccionados by rememberSaveable { mutableStateOf<List<Int>>(initialTarea?.mesesSeleccionados ?: emptyList()) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDuplicateAlert by remember { mutableStateOf(false) }
    // Detalle clínico: inyección (dosis en ml o frascos, vía y zona) y suero (solución, volumen, goteo y vía).
    var dosisNumero by rememberSaveable { mutableStateOf(numeroDeMedida(initialTarea?.dosis.orEmpty())) }
    var unidadInyeccion by rememberSaveable {
        mutableStateOf(OpcionesClinicas.UNIDADES_INYECCION.firstOrNull { initialTarea?.dosis.orEmpty().endsWith(it) } ?: "ml")
    }
    var viaAdministracion by rememberSaveable { mutableStateOf(initialTarea?.viaAdministracion ?: "") }
    var zonaAplicacion by rememberSaveable { mutableStateOf(initialTarea?.zonaAplicacion ?: "") }
    var tipoSolucion by rememberSaveable { mutableStateOf(initialTarea?.tipoSolucion ?: "") }
    var otraSolucion by rememberSaveable {
        mutableStateOf(initialTarea?.tipoSolucion?.takeIf { it.isNotBlank() && it !in OpcionesClinicas.SOLUCIONES_SUERO }.orEmpty())
    }
    var velocidadInfusion by rememberSaveable { mutableStateOf(initialTarea?.velocidadInfusion ?: "") }

    var fechaPuntual by rememberSaveable { mutableStateOf(initialTarea?.fechaEspecifica.orEmpty()) }
    var horarioStr by rememberSaveable { mutableStateOf(initialTarea?.horarioInicio ?: "08:00") }
    var horariosAdicionalesStr by rememberSaveable { mutableStateOf(initialTarea?.horariosAdicionales?.joinToString(", ").orEmpty()) }

    val customColors = CuidaleThemeExtras.customColors
    val isDark = customColors.isDark

    val titlePlaceholder = when (tipo) {
        TipoTarea.MEDICACION -> stringResource(R.string.task_ph_medication_title)
        TipoTarea.COMIDA -> stringResource(R.string.task_ph_food_title)
        TipoTarea.HIGIENE -> stringResource(R.string.task_ph_hygiene_title)
        TipoTarea.ACTIVIDAD -> stringResource(R.string.task_ph_activity_title)
        TipoTarea.INYECCION -> stringResource(R.string.task_ph_inyeccion_title)
        TipoTarea.CAMBIO_SUERO -> stringResource(R.string.task_ph_suero_title)
        TipoTarea.CAMBIO_POSTURA -> stringResource(R.string.task_ph_postura_title)
        TipoTarea.OTRO -> stringResource(R.string.task_ph_other_title)
    }

    val dynamicPlaceholder = when (tipo) {
        TipoTarea.MEDICACION -> stringResource(R.string.task_ph_medication_desc)
        TipoTarea.COMIDA -> stringResource(R.string.task_ph_food_desc)
        TipoTarea.HIGIENE -> stringResource(R.string.task_ph_hygiene_desc)
        TipoTarea.ACTIVIDAD -> stringResource(R.string.task_ph_activity_desc)
        TipoTarea.INYECCION -> stringResource(R.string.task_ph_inyeccion_desc)
        TipoTarea.CAMBIO_SUERO -> stringResource(R.string.task_ph_suero_desc)
        TipoTarea.CAMBIO_POSTURA -> stringResource(R.string.task_ph_postura_desc)
        TipoTarea.OTRO -> stringResource(R.string.task_ph_other_desc)
    }

    val etiquetasTipo = TipoTarea.entries.associateWith { getTipoTareaLabel(it) }

    val frecuenciaOptions = mutableListOf<String>()
    for (frecuenciaOpcion in FrecuenciaTarea.entries) {
        frecuenciaOptions.add(getFrecuenciaOpcionLabel(frecuenciaOpcion))
    }

    if (showDuplicateAlert) {
        AlertDialog(
            onDismissRequest = { showDuplicateAlert = false },
            title = { Text(stringResource(R.string.task_duplicate_title)) },
            text = { Text(stringResource(R.string.task_duplicate_message, titulo)) },
            confirmButton = {
                TextButton(onClick = { showDuplicateAlert = false }) { Text(stringResource(R.string.action_got_it)) }
            }
        )
    }

    if (showTimePicker) {
        val initialTime = horarioStr.split(":")
        val h = try { initialTime[0].toInt() } catch (e: Exception) { 8 }
        val m = try { initialTime[1].toInt() } catch (e: Exception) { 0 }
        val context = LocalContext.current
        LaunchedEffect(Unit) {
            android.app.TimePickerDialog(
                context,
                { _, hourOfDay, minute ->
                    horarioStr = String.format(Locale.getDefault(), "%02d:%02d", hourOfDay, minute)
                    showTimePicker = false
                },
                h, m, true
            ).apply {
                setOnCancelListener { showTimePicker = false }
                setOnDismissListener { showTimePicker = false }
            }.show()
        }
    }

    val fieldBg = MaterialTheme.colorScheme.surfaceContainerLow
    val mutedText = MaterialTheme.colorScheme.onSurfaceVariant
    val idTarea = rememberSaveable { initialTarea?.id ?: UUID.randomUUID().toString() }

    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            val esCuidado = categorias.size == 1
            CabeceraFormulario(
                titulo = when {
                    initialTarea != null && esCuidado -> "Editar ${getTipoTareaLabel(tipo).lowercase()}"
                    initialTarea != null -> "Editar tarea"
                    esCuidado -> getTipoTareaLabel(tipo)
                    else -> "Nueva tarea"
                },
                subtitulo = when (tipo) {
                    TipoTarea.INYECCION -> "Indica la dosis, la vía y la zona de aplicación."
                    TipoTarea.CAMBIO_SUERO -> "Indica la solución, el volumen, el goteo y la vía."
                    TipoTarea.CAMBIO_POSTURA -> "Programa los cambios de posición del paciente."
                    else -> "Describe el cuidado y cuándo debe realizarse."
                },
                icono = if (esCuidado) getIconForTaskType(tipo) else Icons.Default.Checklist
            )
            Spacer(Modifier.height(16.dp))
            SeccionFormulario(
                titulo = "Qué hay que hacer",
                icono = getIconForTaskType(tipo),
                detalle = if (esCuidado) null else "Elige una categoría y ponle un nombre claro."
            ) {
                if (!esCuidado) {
                    EtiquetaCampo(stringResource(R.string.task_category))
                    ChipsSeleccion(
                        opciones = categorias.map { getTipoTareaLabel(it) },
                        seleccionada = getTipoTareaLabel(tipo),
                        onSeleccion = { etiqueta ->
                            categorias.firstOrNull { categoria -> categoria != tipo && etiquetasTipo[categoria] == etiqueta }
                                ?.let { tipo = it }
                        },
                        iconos = categorias.associate { (etiquetasTipo[it] ?: getTipoTareaLabel(it)) to getIconForTaskType(it) }
                    )
                }
                EtiquetaCampo(stringResource(R.string.task_title), obligatorio = true)
                CuidaleTextField(
                    value = titulo,
                    onValueChange = { titulo = it },
                    placeholder = titlePlaceholder,
                    containerColor = fieldBg
                )
            }

            if (tipo == TipoTarea.INYECCION) {
                Spacer(Modifier.height(16.dp))
                SeccionFormulario("Administración", Icons.Default.Science, detalle = "Dosis por aplicación.") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                        CampoNumerico(
                            valor = dosisNumero, onCambio = { dosisNumero = it },
                            etiqueta = "Dosis *", sufijo = unidadInyeccion,
                            modifier = Modifier.weight(1f),
                            ayuda = "Puedes usar coma o punto."
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            EtiquetaCampo("Medida")
                            ChipsSeleccion(OpcionesClinicas.UNIDADES_INYECCION, unidadInyeccion, { unidadInyeccion = it })
                        }
                    }
                    EtiquetaCampo("Vía de administración", obligatorio = true)
                    ChipsSeleccion(
                        OpcionesClinicas.VIAS_INYECCION,
                        viaAdministracion.takeIf { it in OpcionesClinicas.VIAS_INYECCION }.orEmpty(),
                        { viaAdministracion = it }
                    )
                    EtiquetaCampo("Zona de aplicación")
                    ChipsSeleccion(
                        OpcionesClinicas.ZONAS_INYECCION,
                        zonaAplicacion,
                        { zonaAplicacion = if (zonaAplicacion == it) "" else it }
                    )
                }
            }

            if (tipo == TipoTarea.CAMBIO_SUERO) {
                Spacer(Modifier.height(16.dp))
                SeccionFormulario("Suero", Icons.Default.LocalHospital, detalle = "Datos de la solución que se instala.") {
                    EtiquetaCampo("Tipo de solución", obligatorio = true)
                    ChipsSeleccion(
                        opciones = OpcionesClinicas.SOLUCIONES_SUERO + "Otra",
                        seleccionada = when {
                            tipoSolucion in OpcionesClinicas.SOLUCIONES_SUERO -> tipoSolucion
                            tipoSolucion.isNotBlank() -> "Otra"
                            else -> ""
                        },
                        onSeleccion = { tipoSolucion = if (it == "Otra") otraSolucion.ifBlank { "Otra" } else it }
                    )
                    if (tipoSolucion.isNotBlank() && tipoSolucion !in OpcionesClinicas.SOLUCIONES_SUERO) {
                        OutlinedTextField(
                            value = otraSolucion,
                            onValueChange = { otraSolucion = it; tipoSolucion = it.ifBlank { "Otra" } },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("¿Cuál solución?") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CampoNumerico(
                            valor = dosisNumero, onCambio = { dosisNumero = it },
                            etiqueta = "Volumen *", sufijo = "ml", modifier = Modifier.weight(1f)
                        )
                        CampoNumerico(
                            valor = velocidadInfusion, onCambio = { velocidadInfusion = it },
                            etiqueta = "Goteo", sufijo = "ml/h", modifier = Modifier.weight(1f),
                            ayuda = "Opcional"
                        )
                    }
                    EtiquetaCampo("Vía de administración", obligatorio = true)
                    ChipsSeleccion(
                        OpcionesClinicas.VIAS_SUERO,
                        viaAdministracion.takeIf { it in OpcionesClinicas.VIAS_SUERO }.orEmpty(),
                        { viaAdministracion = it }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            PanelHorarioCuidado {
                EncabezadoFormularioCuidado("Cuándo se realiza", Icons.Default.Schedule)
                OutlinedButton(
                    onClick = { showTimePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Schedule, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Hora de la tarea", Modifier.weight(1f))
                    Text(horarioStr, fontWeight = FontWeight.SemiBold)
                }
                CuidaleExposedDropdown(
                    label = stringResource(R.string.task_frequency),
                    options = frecuenciaOptions,
                    selectedOption = getFrecuenciaOpcionLabel(frecuencia),
                    onOptionSelected = { opcion ->
                        val indice = frecuenciaOptions.indexOf(opcion)
                        if (indice >= 0) {
                            val nuevaFrecuencia = FrecuenciaTarea.entries[indice]
                            if (nuevaFrecuencia != frecuencia) diasSeleccionados = emptyList()
                            frecuencia = nuevaFrecuencia
                        }
                    }
                )
                if (frecuencia == FrecuenciaTarea.UNA_VEZ) {
                    val context = LocalContext.current
                    val fecha = runCatching { java.time.LocalDate.parse(fechaPuntual) }.getOrNull()
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            val inicial = fecha ?: com.example.cuidaleapp.utils.HorarioUtils.hoyChile()
                            android.app.DatePickerDialog(
                                context,
                                { _, anio, mes, dia ->
                                    fechaPuntual = java.time.LocalDate.of(anio, mes + 1, dia).toString()
                                },
                                inicial.year, inicial.monthValue - 1, inicial.dayOfMonth
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Event, null)
                        Spacer(Modifier.width(8.dp))
                        Text(fecha?.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) ?: "Elegir fecha")
                    }
                }
                if (frecuencia == FrecuenciaTarea.SEMANAL) {
                    TaskSectionDivider()
                    Spacer(Modifier.height(16.dp))
                    InputFieldLabel(text = stringResource(R.string.task_repeat_days))
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..7).forEach { day ->
                            val selected = diasSeleccionados.contains(day)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(if (selected) accentColor else fieldBg)
                                    .border(1.dp, if (selected) Color.Transparent else Color.Gray.copy(alpha = 0.15f), CircleShape)
                                    .clickable {
                                        diasSeleccionados = if (selected) diasSeleccionados - day else diasSeleccionados + day
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    dayToName(day).take(1),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color.White else mutedText
                                )
                            }
                        }
                    }
                }

                if (frecuencia == FrecuenciaTarea.MENSUAL) {
                    TaskSectionDivider()
                    Spacer(Modifier.height(16.dp))
                    val allMonths = (1..12).toList()
                    InputFieldLabel(text = stringResource(R.string.task_months))
                    Spacer(Modifier.height(8.dp))
                    Column {
                        allMonths.chunked(4).forEach { rowMonths ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                rowMonths.forEach { month ->
                                    val selected = mesesSeleccionados.contains(month)
                                    Surface(
                                        onClick = {
                                            mesesSeleccionados = if (selected) mesesSeleccionados - month else mesesSeleccionados + month
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).height(38.dp),
                                        color = if (selected) accentColor else fieldBg,
                                        border = BorderStroke(1.dp, if (selected) Color.Transparent else Color.Gray.copy(alpha = 0.15f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                monthToName(month),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) Color.White else mutedText
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    InputFieldLabel(text = stringResource(R.string.task_dias_mensuales))
                    Spacer(Modifier.height(8.dp))
                    Column {
                        (1..31).toList().chunked(7).forEach { rowDays ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowDays.forEach { day ->
                                    val selected = diasSeleccionados.contains(day)
                                    Surface(
                                        onClick = {
                                            diasSeleccionados = if (selected) diasSeleccionados - day else diasSeleccionados + day
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f).height(38.dp),
                                        color = if (selected) accentColor else fieldBg,
                                        border = BorderStroke(1.dp, if (selected) Color.Transparent else Color.Gray.copy(alpha = 0.15f))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                day.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) Color.White else mutedText
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }

            }

            Spacer(Modifier.height(16.dp))
            SeccionFormulario("Notas para el cuidador", Icons.Default.Notes, detalle = "Opcional") {
                CuidaleTextField(
                    value = descripcion,
                    onValueChange = { descripcion = it },
                    placeholder = dynamicPlaceholder,
                    singleLine = false,
                    modifier = Modifier.height(96.dp),
                    containerColor = fieldBg
                )
            }

            Spacer(Modifier.height(20.dp))
            val calendarioValido = when (frecuencia) {
                FrecuenciaTarea.DIARIA -> true
                FrecuenciaTarea.SEMANAL, FrecuenciaTarea.MENSUAL -> diasSeleccionados.isNotEmpty()
                FrecuenciaTarea.UNA_VEZ -> runCatching { java.time.LocalDate.parse(fechaPuntual) }.isSuccess
            }
            val aviso = when {
                !puedeGuardar -> "Conéctate a internet para guardar."
                titulo.isBlank() -> "Escribe el nombre de la tarea."
                tipo == TipoTarea.INYECCION && numeroPositivo(dosisNumero) == null -> "Indica la dosis de la inyección."
                tipo == TipoTarea.INYECCION && viaAdministracion !in OpcionesClinicas.VIAS_INYECCION -> "Elige la vía de administración."
                tipo == TipoTarea.CAMBIO_SUERO && (tipoSolucion.isBlank() || tipoSolucion == "Otra") -> "Indica el tipo de solución."
                tipo == TipoTarea.CAMBIO_SUERO && numeroPositivo(dosisNumero) == null -> "Indica el volumen del suero en ml."
                tipo == TipoTarea.CAMBIO_SUERO && velocidadInfusion.isNotBlank() && numeroPositivo(velocidadInfusion) == null ->
                    "Revisa la velocidad de goteo."
                tipo == TipoTarea.CAMBIO_SUERO && viaAdministracion !in OpcionesClinicas.VIAS_SUERO -> "Elige la vía de administración."
                !calendarioValido && frecuencia == FrecuenciaTarea.UNA_VEZ -> "Elige la fecha de la tarea."
                !calendarioValido -> "Selecciona al menos un día."
                else -> null
            }
            AccionesFormulario(
                aviso = aviso,
                textoGuardar = when {
                    initialTarea != null -> "Guardar cambios"
                    categorias.size == 1 -> "Guardar cuidado"
                    else -> "Guardar tarea"
                },
                guardando = guardando,
                onCancelar = onCancel,
                onGuardar = {
                    val isDuplicate = existingTasks.any {
                        it.titulo.equals(titulo.trim(), ignoreCase = true) && it.id != initialTarea?.id
                    }
                    if (isDuplicate) {
                        showDuplicateAlert = true
                    } else {
                        val esInyeccion = tipo == TipoTarea.INYECCION
                        val esSuero = tipo == TipoTarea.CAMBIO_SUERO
                        val tarea = (initialTarea ?: Tarea(id = idTarea)).copy(
                            titulo = titulo.trim(),
                            descripcion = descripcion.trim(),
                            tipo = tipo,
                            frecuencia = frecuencia,
                            fechaEspecifica = fechaPuntual.takeIf { frecuencia == FrecuenciaTarea.UNA_VEZ },
                            exigirFoto = initialTarea?.exigirFoto ?: false,
                            horarioInicio = horarioStr,
                            horariosAdicionales = horariosAdicionalesStr.split(",")
                                .map { it.trim() }.filter { it.matches(Regex("(?:[01]\\d|2[0-3]):[0-5]\\d")) }.distinct(),
                            diasSeleccionados = diasSeleccionados,
                            mesesSeleccionados = mesesSeleccionados,
                            dosis = when {
                                esInyeccion -> "${formatearNumero(dosisNumero)} $unidadInyeccion"
                                esSuero -> "${formatearNumero(dosisNumero)} ml"
                                else -> initialTarea?.dosis.orEmpty()
                            },
                            unidades = if (esInyeccion || esSuero) "" else initialTarea?.unidades.orEmpty(),
                            viaAdministracion = if (esInyeccion || esSuero) viaAdministracion else initialTarea?.viaAdministracion.orEmpty(),
                            zonaAplicacion = if (esInyeccion) zonaAplicacion else "",
                            tipoSolucion = if (esSuero) tipoSolucion.trim() else "",
                            velocidadInfusion = if (esSuero) formatearNumero(velocidadInfusion) else ""
                        )
                        onConfirm(tarea)
                    }
                }
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun TaskSectionDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.Gray.copy(alpha = 0.15f)))
}

@Composable
internal fun EncabezadoFormularioCuidado(
    titulo: String,
    icono: ImageVector,
    detalle: String? = null,
    medicamento: Boolean = false
) {
    val colores = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (medicamento) colores.tertiaryContainer else colores.primaryContainer,
            contentColor = if (medicamento) colores.onTertiaryContainer else colores.onPrimaryContainer
        ) {
            Icon(icono, contentDescription = null, modifier = Modifier.padding(10.dp).size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            detalle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colores.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun PanelHorarioCuidado(contenido: @Composable ColumnScope.() -> Unit) {
    val colores = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colores.surfaceContainerLow,
        border = BorderStroke(1.dp, colores.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            contenido()
        }
    }
}