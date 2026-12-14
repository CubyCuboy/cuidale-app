package com.example.cuidaleapp.utils

import android.content.Context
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

    // ── 2. TURNOS DE CONTRATO ──
    fun saveTurnos(solicitudId: String, turnos: List<Turno>) {
        val root = rootDir() ?: return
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
            File(root, "turnos_$solicitudId.json").writeText(arr.toString())
        }
    }

    fun loadTurnos(solicitudId: String): List<Turno> {
        val root = rootDir() ?: return emptyList()
        val file = File(root, "turnos_$solicitudId.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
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

    // ── 3. HORARIO CONTRATO ──
    fun saveHorarioContrato(solicitudId: String, horario: HorarioContrato) {
        val root = rootDir() ?: return
        runCatching {
            val obj = JSONObject().apply {
                val turnosObj = JSONObject()
                horario.turnos.forEach { (k, v) ->
                    turnosObj.put(k, JSONObject().apply {
                        put("dia", v.dia)
                        put("entrada", v.entrada)
                        put("salida", v.salida)
                        put("frecuencia", v.frecuencia)
                    })
                }
                put("turnos", turnosObj)
            }
            File(root, "horario_contrato_$solicitudId.json").writeText(obj.toString())
        }
    }

    fun loadHorarioContrato(solicitudId: String): HorarioContrato? {
        val root = rootDir() ?: return null
        val file = File(root, "horario_contrato_$solicitudId.json")
        if (!file.exists()) return null
        return runCatching {
            val o = JSONObject(file.readText())
            val turnosMap = mutableMapOf<String, TurnoProgramado>()
            val turnosObj = o.optJSONObject("turnos")
            if (turnosObj != null) {
                turnosObj.keys().forEach { key ->
                    val item = turnosObj.getJSONObject(key)
                    turnosMap[key] = TurnoProgramado(
                        dia = item.optString("dia"),
                        entrada = item.optString("entrada"),
                        salida = item.optString("salida"),
                        frecuencia = item.optString("frecuencia")
                    )
                }
            }
            HorarioContrato(turnos = turnosMap)
        }.getOrNull()
    }

    // ── 4. TAREAS REGISTRADAS ──
    fun saveTareasDelDia(solicitudId: String, fecha: String, tareas: List<RegistroTarea>) {
        val root = rootDir() ?: return
        runCatching {
            val arr = JSONArray()
            tareas.forEach { t -> arr.put(registroTareaToJson(t)) }
            File(root, "tareas_${solicitudId}_$fecha.json").writeText(arr.toString())
        }
    }

    fun loadTareasDelDia(solicitudId: String, fecha: String): List<RegistroTarea> {
        val root = rootDir() ?: return emptyList()
        val file = File(root, "tareas_${solicitudId}_$fecha.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            val res = mutableListOf<RegistroTarea>()
            for (i in 0 until arr.length()) {
                res.add(registroTareaFromJson(arr.getJSONObject(i)))
            }
            res
        }.getOrDefault(emptyList())
    }

    fun saveTareasAtrasadas(solicitudId: String, tareas: List<RegistroTarea>) {
        val root = rootDir() ?: return
        runCatching {
            val arr = JSONArray()
            tareas.forEach { t -> arr.put(registroTareaToJson(t)) }
            File(root, "tareas_atrasadas_$solicitudId.json").writeText(arr.toString())
        }
    }

    fun loadTareasAtrasadas(solicitudId: String): List<RegistroTarea> {
        val root = rootDir() ?: return emptyList()
        val file = File(root, "tareas_atrasadas_$solicitudId.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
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
        return RegistroTarea(
            id = o.optString("id"),
            tareaId = o.optString("tareaId"),
            solicitudId = o.optString("solicitudId"),
            fecha = o.optString("fecha"),
            completada = o.optBoolean("completada"),
            completadaPor = o.optString("completadaPor"),
            fechaCompletado = if (fcMs > 0) Timestamp(java.util.Date(fcMs)) else null,
            postergada = o.optBoolean("postergada"),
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
    fun saveDetalleDia(solicitudId: String, fecha: String, detalle: FirebaseFunctionsApi.DetalleDia) {
        val root = rootDir() ?: return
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
                val tareasArr = JSONArray()
                detalle.tareas.forEach { t ->
                    tareasArr.put(JSONObject().apply {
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
                    })
                }
                put("tareas", tareasArr)
            }
            File(root, "detalle_dia_${solicitudId}_$fecha.json").writeText(obj.toString())
        }
    }

    fun loadDetalleDia(solicitudId: String, fecha: String): FirebaseFunctionsApi.DetalleDia? {
        val root = rootDir() ?: return null
        val file = File(root, "detalle_dia_${solicitudId}_$fecha.json")
        if (!file.exists()) return null
        return runCatching {
            val o = JSONObject(file.readText())
            val tareasList = mutableListOf<FirebaseFunctionsApi.TareaDelDia>()
            val tareasArr = o.optJSONArray("tareas")
            if (tareasArr != null) {
                for (i in 0 until tareasArr.length()) {
                    val tObj = tareasArr.getJSONObject(i)
                    tareasList.add(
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
                            sinEvidenciaFotografica = tObj.optBoolean("sinEvidenciaFotografica")
                        )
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
                tareas = tareasList,
                previstas = emptyList()
            )
        }.getOrNull()
    }
}
