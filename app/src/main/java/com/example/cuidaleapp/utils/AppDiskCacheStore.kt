package com.example.cuidaleapp.utils

import android.content.Context
import android.util.AtomicFile
import com.example.cuidaleapp.ui.screens.JornadaObservada
import com.example.cuidaleapp.ui.screens.PropuestaHorario
import com.google.firebase.auth.FirebaseAuth
import com.example.cuidaleapp.models.FrecuenciaTarea
import com.example.cuidaleapp.models.HistorialServicio
import com.example.cuidaleapp.models.RegistroTarea
import com.example.cuidaleapp.models.TipoTarea
import com.example.cuidaleapp.models.Turno
import com.example.cuidaleapp.ui.screens.HorarioContrato
import com.example.cuidaleapp.ui.screens.TurnoProgramado
import com.google.firebase.Timestamp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Almacenamiento en disco local JSON para la caché persistente de la app:
 *  - Historial de servicios
 *  - Horarios y turnos de la semana actual / hoy / próximos días
 *  - Tareas diarias y atrasadas
 *  - Detalle del día (consultas diarias de turnos/tareas)
 */
object AppDiskCacheStore {

    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    private fun rootDir(): File? {
        val ctx = appContext ?: return null
        return File(ctx.filesDir, "app_data_cache").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun userDir(uid: String): File? {
        val root = rootDir() ?: return null
        return File(root, uid).apply {
            if (!exists()) mkdirs()
        }
    }

    // ── 1. HISTORIAL DE SERVICIOS ──
    fun saveHistorial(uid: String, list: List<HistorialServicio>) {
        val dir = userDir(uid) ?: return
        runCatching {
            val arr = JSONArray()
            list.forEach { item ->
                val obj = JSONObject().apply {
                    put("id", item.id)
                    put("solicitudId", item.solicitudId)
                    put("representanteUid", item.representanteUid)
                    put("representanteNombre", item.representanteNombre)
                    put("pacienteNombre", item.pacienteNombre)
                    put("cuidadorUid", item.cuidadorUid)
                    put("cuidadorNombre", item.cuidadorNombre)
                    put("fechaInicio", item.fechaInicio?.toDate()?.time ?: 0L)
                    put("fechaTermino", item.fechaTermino?.toDate()?.time ?: 0L)
                    put("montoPagado", item.montoPagado ?: 0L)
                    put("estadoFinal", item.estadoFinal ?: "")
                    put("horarioStr", item.horarioStr)
                    put("tarifaHora", item.tarifaHora)
                }
                arr.put(obj)
            }
            File(dir, "historial.json").writeText(arr.toString())
        }
    }

    fun loadHistorial(uid: String): List<HistorialServicio> {
        val dir = userDir(uid) ?: return emptyList()
        val file = File(dir, "historial.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            val res = mutableListOf<HistorialServicio>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val iniMs = o.optLong("fechaInicio")
                val terMs = o.optLong("fechaTermino")
                res.add(
                    HistorialServicio(
                        id = o.optString("id"),
                        solicitudId = o.optString("solicitudId"),
                        representanteUid = o.optString("representanteUid"),
                        representanteNombre = o.optString("representanteNombre"),
                        pacienteNombre = o.optString("pacienteNombre"),
                        cuidadorUid = o.optString("cuidadorUid"),
                        cuidadorNombre = o.optString("cuidadorNombre"),
                        fechaInicio = if (iniMs > 0) Timestamp(java.util.Date(iniMs)) else null,
                        fechaTermino = if (terMs > 0) Timestamp(java.util.Date(terMs)) else null,
                        montoPagado = o.optLong("montoPagado"),
                        estadoFinal = o.optString("estadoFinal").ifEmpty { null },
                        horarioStr = o.optString("horarioStr"),
                        tarifaHora = o.optLong("tarifaHora")
                    )
                )
            }
            res
        }.getOrDefault(emptyList())
    }

    internal fun cuentaActual(): String? = FirebaseAuth.getInstance().currentUser?.uid

    private fun directorioContrato(cuenta: String? = cuentaActual()): File? =
        cuenta?.takeIf { it == cuentaActual() }?.let(::userDir)

    private fun File.guardarAtomico(texto: String) {
        val archivo = AtomicFile(this)
        val salida = archivo.startWrite()
        try {
            salida.write(texto.toByteArray(Charsets.UTF_8))
            archivo.finishWrite(salida)
        } catch (error: Exception) {
            archivo.failWrite(salida)
            throw error
        }
    }

    private fun File.leerAtomico(): String = AtomicFile(this).readFully().toString(Charsets.UTF_8)

    private fun quitarArchivo(nombre: String, cuenta: String?) {
        val dir = directorioContrato(cuenta) ?: return
        runCatching { AtomicFile(File(dir, nombre)).delete() }
    }

    internal fun quitarJornada(solicitudId: String, cuenta: String) =
        quitarArchivo("jornada_$solicitudId.json", cuenta)

    internal fun quitarHorario(solicitudId: String, cuenta: String) =
        quitarArchivo("horario_contrato_$solicitudId.json", cuenta)

    internal fun quitarTurnos(solicitudId: String, cuenta: String) =
        quitarArchivo("turnos_$solicitudId.json", cuenta)

    internal fun quitarDetalleDia(solicitudId: String, fecha: String, cuenta: String?) =
        quitarArchivo("detalle_dia_${solicitudId}_$fecha.json", cuenta)

    internal fun saveJornada(solicitudId: String, cuenta: String, jornada: JornadaObservada) {
        val dir = directorioContrato(cuenta) ?: return
        runCatching {
            val datos = JSONObject().put("fecha", jornada.fecha).put("estado", jornada.estado)
            File(dir, "jornada_$solicitudId.json").guardarAtomico(datos.toString())
        }
    }

    internal fun loadJornada(solicitudId: String, cuenta: String): JornadaObservada? {
        val dir = directorioContrato(cuenta) ?: return null
        return runCatching {
            val datos = JSONObject(File(dir, "jornada_$solicitudId.json").leerAtomico())
            JornadaObservada(datos.optString("fecha").ifBlank { null }, datos.optString("estado").ifBlank { null })
        }.getOrNull()
    }

    // ── 2. TURNOS DE CONTRATO ──
    fun saveTurnos(solicitudId: String, turnos: List<Turno>, cuenta: String? = cuentaActual()) {
        val root = directorioContrato(cuenta) ?: return
        runCatching {
            val arr = JSONArray()
            turnos.forEach { t ->
                val obj = JSONObject().apply {
                    put("id", t.id)
                    put("solicitudId", t.solicitudId)
                    put("fecha", t.fecha)
                    put("estado", t.estado)
                    put("horasTrabajadas", t.horasTrabajadas)
                    put("tarifaUsada", t.tarifaUsada)
                    put("montoCalculado", t.montoCalculado)
                }
                arr.put(obj)
            }
            File(root, "turnos_$solicitudId.json").guardarAtomico(arr.toString())
        }
    }

    fun loadTurnos(solicitudId: String, cuenta: String? = cuentaActual()): List<Turno> {
        val root = directorioContrato(cuenta) ?: return emptyList()
        val file = File(root, "turnos_$solicitudId.json")
        return runCatching {
            val arr = JSONArray(file.leerAtomico())
            val res = mutableListOf<Turno>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                res.add(
                    Turno(
                        id = o.optString("id"),
                        solicitudId = o.optString("solicitudId"),
                        fecha = o.optString("fecha"),
                        estado = o.optString("estado"),
                        horasTrabajadas = o.optDouble("horasTrabajadas"),
                        tarifaUsada = o.optLong("tarifaUsada"),
                        montoCalculado = o.optLong("montoCalculado")
                    )
                )
            }
            res
        }.getOrDefault(emptyList())
    }

    private fun turnoJson(turno: TurnoProgramado) = JSONObject()
        .put("dia", turno.dia).put("entrada", turno.entrada).put("salida", turno.salida)
        .put("frecuencia", turno.frecuencia)

    private fun leerTurno(datos: JSONObject) = TurnoProgramado(
        datos.optString("dia"), datos.optString("entrada"), datos.optString("salida"), datos.optString("frecuencia")
    )

    // ── 3. HORARIO CONTRATO ──
    fun saveHorarioContrato(solicitudId: String, horario: HorarioContrato, cuenta: String? = cuentaActual()) {
        val root = directorioContrato(cuenta) ?: return
        runCatching {
            val obj = JSONObject().apply {
                val turnosObj = JSONObject()
                horario.turnos.forEach { (k, v) ->
                    turnosObj.put(k, turnoJson(v))
                }
                horario.propuesta?.let { propuesta ->
                    put("propuesta", JSONObject()
                        .put("id", propuesta.id).put("estado", propuesta.estado)
                        .put("alcance", propuesta.alcance).put("frecuencia", propuesta.frecuencia)
                        .put("tarifaHora", propuesta.tarifaHora)
                        .put("turnos", JSONArray(propuesta.turnos.map(::turnoJson))))
                }
                put("turnos", turnosObj)
            }
            File(root, "horario_contrato_$solicitudId.json").guardarAtomico(obj.toString())
        }
    }

    fun loadHorarioContrato(solicitudId: String, cuenta: String? = cuentaActual()): HorarioContrato? {
        val root = directorioContrato(cuenta) ?: return null
        val file = File(root, "horario_contrato_$solicitudId.json")
        return runCatching {
            val o = JSONObject(file.leerAtomico())
            val turnosMap = mutableMapOf<String, TurnoProgramado>()
            val turnosObj = o.optJSONObject("turnos")
            if (turnosObj != null) {
                turnosObj.keys().forEach { key ->
                    val item = turnosObj.getJSONObject(key)
                    turnosMap[key] = leerTurno(item)
                }
            }
            val propuesta = o.optJSONObject("propuesta")?.let { item ->
                val turnos = item.optJSONArray("turnos") ?: JSONArray()
                PropuestaHorario(
                    id = item.optString("id"), estado = item.optString("estado"),
                    alcance = item.optString("alcance"), frecuencia = item.optString("frecuencia"),
                    tarifaHora = item.optLong("tarifaHora"),
                    turnos = List(turnos.length()) { leerTurno(turnos.getJSONObject(it)) }
                )
            }
            HorarioContrato(turnos = turnosMap, propuesta = propuesta)
        }.getOrNull()
    }

    // ── 4. TAREAS REGISTRADAS ──
    fun saveTareasDelDia(solicitudId: String, fecha: String, tareas: List<RegistroTarea>) {
        val root = directorioContrato() ?: return
        runCatching {
            val arr = JSONArray()
            tareas.forEach { t -> arr.put(registroTareaToJson(t)) }
            File(root, "tareas_${solicitudId}_$fecha.json").guardarAtomico(arr.toString())
        }
    }

    fun loadTareasDelDia(solicitudId: String, fecha: String): List<RegistroTarea> {
        val root = directorioContrato() ?: return emptyList()
        val file = File(root, "tareas_${solicitudId}_$fecha.json")
        return runCatching {
            val arr = JSONArray(file.leerAtomico())
            val res = mutableListOf<RegistroTarea>()
            for (i in 0 until arr.length()) {
                res.add(registroTareaFromJson(arr.getJSONObject(i)))
            }
            res
        }.getOrDefault(emptyList())
    }

    fun saveTareasAtrasadas(solicitudId: String, tareas: List<RegistroTarea>) {
        val root = directorioContrato() ?: return
        runCatching {
            val arr = JSONArray()
            tareas.forEach { t -> arr.put(registroTareaToJson(t)) }
            File(root, "tareas_atrasadas_$solicitudId.json").guardarAtomico(arr.toString())
        }
    }

    fun loadTareasAtrasadas(solicitudId: String): List<RegistroTarea> {
        val root = directorioContrato() ?: return emptyList()
        val file = File(root, "tareas_atrasadas_$solicitudId.json")
        return runCatching {
            val arr = JSONArray(file.leerAtomico())
            val res = mutableListOf<RegistroTarea>()
            for (i in 0 until arr.length()) {
                res.add(registroTareaFromJson(arr.getJSONObject(i)))
            }
            res
        }.getOrDefault(emptyList())
    }

    private fun registroTareaToJson(t: RegistroTarea): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("tareaId", t.tareaId)
        put("solicitudId", t.solicitudId)
        put("fecha", t.fecha)
        put("completada", t.completada)
        put("completadaPor", t.completadaPor)
        put("fechaCompletado", t.fechaCompletado?.toDate()?.time ?: 0L)
        put("postergada", t.postergada)
        put("tomaNoAdministrada", t.tomaNoAdministrada)
        put("fechaPostergacion", t.fechaPostergacion?.toDate()?.time ?: 0L)
        put("dosis", t.dosis)
        put("unidades", t.unidades)
        put("viaAdministracion", t.viaAdministracion)
        put("presentacion", t.presentacion)
        put("condicionAlimentos", t.condicionAlimentos)
        put("zonaAplicacion", t.zonaAplicacion)
        put("tipoSolucion", t.tipoSolucion)
        put("velocidadInfusion", t.velocidadInfusion)
        put("fotoStoragePath", t.fotoStoragePath)
        put("motivoPostergacion", t.motivoPostergacion)
        put("notas", t.notas)
        put("observacionCuidador", t.observacionCuidador)
        put("observacionRepresentante", t.observacionRepresentante)
        put("fotoUrl", t.fotoUrl)
        put("exigirFoto", t.exigirFoto)
        put("sinEvidenciaFotografica", t.sinEvidenciaFotografica)
        put("descripcion", t.descripcion)
        put("frecuencia", t.frecuencia.name)
        put("horarioPrevisto", t.horarioPrevisto)
        put("titulo", t.titulo)
        put("tipo", t.tipo.name)
    }

    private fun registroTareaFromJson(o: JSONObject): RegistroTarea {
        val fcMs = o.optLong("fechaCompletado")
        val fpMs = o.optLong("fechaPostergacion")
        return RegistroTarea(
            id = o.optString("id"),
            tareaId = o.optString("tareaId"),
            solicitudId = o.optString("solicitudId"),
            fecha = o.optString("fecha"),
            completada = o.optBoolean("completada"),
            completadaPor = o.optString("completadaPor"),
            fechaCompletado = if (fcMs > 0) Timestamp(java.util.Date(fcMs)) else null,
            postergada = o.optBoolean("postergada"),
            tomaNoAdministrada = o.optBoolean("tomaNoAdministrada"),
            fechaPostergacion = if (fpMs > 0) Timestamp(java.util.Date(fpMs)) else null,
            dosis = o.optString("dosis"),
            unidades = o.optString("unidades"),
            viaAdministracion = o.optString("viaAdministracion"),
            presentacion = o.optString("presentacion"),
            condicionAlimentos = o.optString("condicionAlimentos"),
            zonaAplicacion = o.optString("zonaAplicacion"),
            tipoSolucion = o.optString("tipoSolucion"),
            velocidadInfusion = o.optString("velocidadInfusion"),
            fotoStoragePath = o.optString("fotoStoragePath"),
            motivoPostergacion = o.optString("motivoPostergacion"),
            notas = o.optString("notas"),
            observacionCuidador = o.optString("observacionCuidador"),
            observacionRepresentante = o.optString("observacionRepresentante"),
            fotoUrl = o.optString("fotoUrl"),
            exigirFoto = o.optBoolean("exigirFoto"),
            sinEvidenciaFotografica = o.optBoolean("sinEvidenciaFotografica"),
            descripcion = o.optString("descripcion"),
            frecuencia = runCatching { FrecuenciaTarea.valueOf(o.optString("frecuencia")) }.getOrDefault(FrecuenciaTarea.DIARIA),
            horarioPrevisto = o.optString("horarioPrevisto"),
            titulo = o.optString("titulo"),
            tipo = runCatching { TipoTarea.valueOf(o.optString("tipo")) }.getOrDefault(TipoTarea.OTRO)
        )
    }

    // ── 5. DETALLE DÍA (FirebaseFunctionsApi) ──
    fun saveDetalleDia(solicitudId: String, fecha: String, detalle: FirebaseFunctionsApi.DetalleDia, cuenta: String? = cuentaActual()) {
        val root = directorioContrato(cuenta) ?: return
        runCatching {
            val obj = JSONObject().apply {
                put("realizado", detalle.realizado)
                put("enCurso", detalle.enCurso)
                put("inicioMs", detalle.inicioMs)
                put("cierreMs", detalle.cierreMs)
                put("horas", detalle.horas)
                put("entradaHistorica", detalle.entradaHistorica)
                put("salidaHistorica", detalle.salidaHistorica)
                put("acciones", JSONArray(detalle.acciones))
                put("observaciones", JSONArray(detalle.observaciones))
                fun tareasJson(tareas: List<FirebaseFunctionsApi.TareaDelDia>) =
                    JSONArray(tareas.map { t -> JSONObject().apply {
                        put("id", t.id)
                        put("titulo", t.titulo)
                        put("descripcion", t.descripcion)
                        put("horario", t.horario)
                        put("notas", t.notas)
                        put("observacionCuidador", t.observacionCuidador)
                        put("observacionRepresentante", t.observacionRepresentante)
                        put("estado", t.estado)
                        put("fotoUrl", t.fotoUrl)
                        put("completadaMs", t.completadaMs)
                        put("exigirFoto", t.exigirFoto)
                        put("sinEvidenciaFotografica", t.sinEvidenciaFotografica)
                        put("tipo", t.tipo)
                    } })
                put("tareas", tareasJson(detalle.tareas))
                put("previstas", tareasJson(detalle.previstas))
            }
            File(root, "detalle_dia_${solicitudId}_$fecha.json").guardarAtomico(obj.toString())
        }
    }

    fun loadDetalleDia(solicitudId: String, fecha: String, cuenta: String? = cuentaActual()): FirebaseFunctionsApi.DetalleDia? {
        val root = directorioContrato(cuenta) ?: return null
        val file = File(root, "detalle_dia_${solicitudId}_$fecha.json")
        return runCatching {
            val o = JSONObject(file.leerAtomico())
            fun leerTareas(clave: String): List<FirebaseFunctionsApi.TareaDelDia> {
                val tareas = o.optJSONArray(clave) ?: return emptyList()
                return List(tareas.length()) { i ->
                    val tObj = tareas.getJSONObject(i)
                    FirebaseFunctionsApi.TareaDelDia(
                        id = tObj.optString("id"),
                        titulo = tObj.optString("titulo"),
                        descripcion = tObj.optString("descripcion"),
                        horario = tObj.optString("horario"),
                        notas = tObj.optString("notas"),
                        observacionCuidador = tObj.optString("observacionCuidador"),
                        observacionRepresentante = tObj.optString("observacionRepresentante"),
                        estado = tObj.optString("estado"),
                        fotoUrl = tObj.optString("fotoUrl"),
                        completadaMs = tObj.optLong("completadaMs"),
                        exigirFoto = tObj.optBoolean("exigirFoto"),
                        sinEvidenciaFotografica = tObj.optBoolean("sinEvidenciaFotografica"),
                        tipo = tObj.optString("tipo", "OTRO")
                    )
                }
            }
            val accList = mutableListOf<String>()
            o.optJSONArray("acciones")?.let { a ->
                for (i in 0 until a.length()) accList.add(a.getString(i))
            }
            val obsList = mutableListOf<String>()
            o.optJSONArray("observaciones")?.let { a ->
                for (i in 0 until a.length()) obsList.add(a.getString(i))
            }
            FirebaseFunctionsApi.DetalleDia(
                realizado = o.optBoolean("realizado"),
                enCurso = o.optBoolean("enCurso"),
                inicioMs = o.optLong("inicioMs"),
                cierreMs = o.optLong("cierreMs"),
                horas = o.optDouble("horas"),
                entradaHistorica = o.optString("entradaHistorica"),
                salidaHistorica = o.optString("salidaHistorica"),
                acciones = accList,
                observaciones = obsList,
                tareas = leerTareas("tareas"),
                previstas = leerTareas("previstas")
            )
        }.getOrNull()
    }
}
