/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/OpenMeteoClient.kt
 * Capa / módulo ....: Infraestructura / Adaptadores Externos · Módulo de Predicción
 * Función ..........: Cliente HTTP nativo (JDK HttpClient) para obtener pronóstico meteorológico real de Open-Meteo con caché en tabla pronostico
 * Requerimientos ...: RF-11
 * Calidad (RNF) ....: RNF-09 (Costo cero / API pública gratuita), RNF-10 (Respaldo offline en BD)
 * Casos de uso .....: UC-11 Generar la estimación del próximo mes
 * Reglas de negocio : RN-05 (Pronóstico como entrada de predicción)
 * Patrones .........: Adapter (GoF), Cache-Aside
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-11 y Análisis de Tecnologías)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import pe.edu.upt.simacmart.shared.infrastructure.http.JsonUtils
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.sin

data class PronosticoDia(
    val fecha: String,
    val tempMediaC: Double,
    val humedadMediaPct: Double,
    val vientoMs: Double,
    val fuente: String
)

/**
 * Cliente real para Open-Meteo API (sin clave requerida, alta disponibilidad).
 * Obtiene el pronóstico meteorológico real de 7 días según la latitud/longitud de cada nodo,
 * lo cachea en memoria (30 min) y lo persiste en la tabla `pronostico` como respaldo offline.
 */
object OpenMeteoClient {
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(4))
        .build()

    private data class CacheEntry(val obtenidoEn: Instant, val datos: List<PronosticoDia>)
    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val ttl = Duration.ofMinutes(30)
    private val zona = ZoneId.of("America/Lima")

    fun obtenerPronostico7Dias(unidadId: Int, latitud: Double, longitud: Double): List<PronosticoDia> {
        val key = "$unidadId:${"%.3f".format(latitud)}:${"%.3f".format(longitud)}"
        val cached = cache[key]
        if (cached != null && Duration.between(cached.obtenidoEn, Instant.now()) < ttl) {
            return cached.datos
        }

        // 1. Consultar API real Open-Meteo
        val live = consultarApiOpenMeteo(latitud, longitud)
        if (live.isNotEmpty()) {
            cache[key] = CacheEntry(Instant.now(), live)
            guardarEnTablaPronostico(unidadId, live)
            return live
        }

        // 2. Respaldo real: últimos pronósticos almacenados en tabla `pronostico`
        val desdeBd = leerPronosticoDesdeBd(unidadId)
        if (desdeBd.isNotEmpty()) {
            return desdeBd
        }

        // 3. Respaldo real: promedio reciente de `lecturas_estacion` del propio nodo
        return leerBaseDesdeEstacion(unidadId)
    }

    private fun consultarApiOpenMeteo(lat: Double, lon: Double): List<PronosticoDia> {
        return try {
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$lat&longitude=$lon" +
                "&daily=temperature_2m_mean,relative_humidity_2m_mean,wind_speed_10m_max" +
                "&wind_speed_unit=ms&timezone=America%2FLima&forecast_days=7"

            val req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build()

            val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
            if (resp.statusCode() !in 200..299) {
                println("[OpenMeteoClient] HTTP ${resp.statusCode()} al consultar pronóstico.")
                return emptyList()
            }

            val root = JsonUtils.gson.fromJson(resp.body(), JsonObject::class.java)
            val daily = root?.getAsJsonObject("daily") ?: return emptyList()
            val fechas = daily.getAsJsonArray("time") ?: return emptyList()
            val temps = daily.getAsJsonArray("temperature_2m_mean") ?: return emptyList()
            val hums = daily.getAsJsonArray("relative_humidity_2m_mean") ?: return emptyList()
            val vientos = daily.getAsJsonArray("wind_speed_10m_max") ?: return emptyList()

            val lista = mutableListOf<PronosticoDia>()
            for (i in 0 until fechas.size()) {
                val fecha = fechas[i].asString
                val t = if (i < temps.size() && !temps[i].isJsonNull) temps[i].asDouble else 15.0
                val hr = if (i < hums.size() && !hums[i].isJsonNull) hums[i].asDouble else 80.0
                val v = if (i < vientos.size() && !vientos[i].isJsonNull) vientos[i].asDouble else 3.0
                lista.add(
                    PronosticoDia(
                        fecha = fecha,
                        tempMediaC = Math.round(t * 10.0) / 10.0,
                        humedadMediaPct = Math.round(hr * 10.0) / 10.0,
                        vientoMs = Math.round(v * 10.0) / 10.0,
                        fuente = "Open-Meteo (Live)"
                    )
                )
            }
            lista
        } catch (e: Exception) {
            println("[OpenMeteoClient] Sin acceso a Open-Meteo (usando respaldo BD): ${e.message}")
            emptyList()
        }
    }

    private fun guardarEnTablaPronostico(unidadId: Int, pronosticos: List<PronosticoDia>) {
        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                val sqlDel = "DELETE FROM pronostico WHERE id_unidad = ?"
                conn.prepareStatement(sqlDel).use { ps ->
                    ps.setInt(1, unidadId)
                    ps.executeUpdate()
                }
                val sqlIns = """
                    INSERT INTO pronostico (id_unidad, fecha_hora, temperatura_c, humedad_pct, viento_ms, fuente)
                    VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent()
                conn.prepareStatement(sqlIns).use { ps ->
                    for (p in pronosticos) {
                        val inst = try {
                            LocalDate.parse(p.fecha).atStartOfDay(zona).toInstant()
                        } catch (_: Exception) {
                            Instant.now()
                        }
                        ps.setInt(1, unidadId)
                        DatabaseConfig.setTimestamp(ps, 2, inst, conn)
                        ps.setDouble(3, p.tempMediaC)
                        ps.setDouble(4, p.humedadMediaPct)
                        ps.setDouble(5, p.vientoMs)
                        ps.setString(6, "Open-Meteo")
                        ps.addBatch()
                    }
                    ps.executeBatch()
                }
            }
        } catch (_: Exception) {}
    }

    private fun leerPronosticoDesdeBd(unidadId: Int): List<PronosticoDia> {
        val lista = mutableListOf<PronosticoDia>()
        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                val sql = """
                    SELECT fecha_hora, temperatura_c, humedad_pct, viento_ms, fuente
                    FROM pronostico
                    WHERE id_unidad = ?
                    ORDER BY fecha_hora ASC
                    LIMIT 7
                """.trimIndent()
                conn.prepareStatement(sql).use { ps ->
                    ps.setInt(1, unidadId)
                    val rs = ps.executeQuery()
                    while (rs.next()) {
                        val inst = DatabaseConfig.getInstant(rs, "fecha_hora") ?: Instant.now()
                        val fecha = inst.atZone(zona).toLocalDate().toString()
                        lista.add(
                            PronosticoDia(
                                fecha = fecha,
                                tempMediaC = rs.getDouble("temperatura_c"),
                                humedadMediaPct = rs.getDouble("humedad_pct"),
                                vientoMs = rs.getDouble("viento_ms"),
                                fuente = (rs.getString("fuente") ?: "Open-Meteo") + " (Cache BD)"
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}
        return lista
    }

    // --- Agregados diarios de 13 variables (para el modelo DIARIO, ver EsquemaEntradaDiaria) ---

    private val cacheDiario = ConcurrentHashMap<String, Pair<Instant, Map<LocalDate, Map<String, Double>>>>()
    private val variablesHorariasDiario = "temperature_2m,relative_humidity_2m,dew_point_2m,wind_speed_10m," +
        "wind_direction_10m,surface_pressure,shortwave_radiation,cloud_cover_low,precipitation"

    /**
     * Agregados diarios (mismas 13 columnas que `scripts/02_procesar_datos.py` en SIMACMART-ML, sufijo
     * "_ayer" porque el llamador los usa como "clima del día anterior" al día objetivo) para cada fecha
     * entre hoy-2 y hoy+6. Una sola llamada HTTP: `past_days` trae el pasado reciente real (reanálisis),
     * `forecast_days` el pronóstico — así el día T-1 de CUALQUIER día objetivo del rango queda cubierto,
     * incluso cuando T-1 todavía no ha ocurrido (se usa el pronóstico de Open-Meteo para ese día como
     * la mejor aproximación disponible, igual que ya hacía `obtenerPronostico7Dias`).
     */
    fun obtenerAgregadosDiarios(latitud: Double, longitud: Double): Map<LocalDate, Map<String, Double>> {
        val key = "${"%.3f".format(latitud)}:${"%.3f".format(longitud)}"
        val cached = cacheDiario[key]
        if (cached != null && Duration.between(cached.first, Instant.now()) < ttl) {
            return cached.second
        }
        val datos = try {
            consultarAgregadosDiarios(latitud, longitud)
        } catch (e: Exception) {
            println("[OpenMeteoClient] Sin acceso a agregados diarios: ${e.message}")
            emptyMap()
        }
        if (datos.isNotEmpty()) {
            cacheDiario[key] = Instant.now() to datos
        }
        return datos
    }

    private fun consultarAgregadosDiarios(lat: Double, lon: Double): Map<LocalDate, Map<String, Double>> {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon&hourly=$variablesHorariasDiario" +
            "&wind_speed_unit=ms&timezone=America%2FLima&past_days=2&forecast_days=7"

        val req = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(6)).GET().build()
        val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
        if (resp.statusCode() !in 200..299) {
            println("[OpenMeteoClient] HTTP ${resp.statusCode()} al consultar agregados diarios.")
            return emptyMap()
        }

        val root = JsonUtils.gson.fromJson(resp.body(), JsonObject::class.java)
        val hourly = root?.getAsJsonObject("hourly") ?: return emptyMap()
        val horas = hourly.getAsJsonArray("time") ?: return emptyMap()

        fun arr(nombre: String): JsonArray = hourly.getAsJsonArray(nombre) ?: JsonArray()
        val temp = arr("temperature_2m"); val hum = arr("relative_humidity_2m"); val td = arr("dew_point_2m")
        val viento = arr("wind_speed_10m"); val dir = arr("wind_direction_10m"); val presion = arr("surface_pressure")
        val radiacion = arr("shortwave_radiation"); val nubBaja = arr("cloud_cover_low"); val lluvia = arr("precipitation")

        fun d(a: JsonArray, i: Int) = if (i < a.size() && !a[i].isJsonNull) a[i].asDouble else Double.NaN

        data class Fila(val t: Double, val hr: Double, val td: Double, val v: Double, val dir: Double,
                        val p: Double, val rad: Double, val nub: Double, val lluvia: Double)

        val porDia = linkedMapOf<LocalDate, MutableList<Fila>>()
        for (i in 0 until horas.size()) {
            val fecha = try {
                LocalDate.parse(horas[i].asString.substring(0, 10))
            } catch (_: Exception) {
                continue
            }
            val fila = Fila(d(temp, i), d(hum, i), d(td, i), d(viento, i), d(dir, i), d(presion, i), d(radiacion, i), d(nubBaja, i), d(lluvia, i))
            porDia.getOrPut(fecha) { mutableListOf() }.add(fila)
        }

        fun media(xs: List<Double>) = xs.filter { !it.isNaN() }.let { if (it.isEmpty()) Double.NaN else it.average() }
        fun minimo(xs: List<Double>) = xs.filter { !it.isNaN() }.minOrNull() ?: Double.NaN
        fun maximo(xs: List<Double>) = xs.filter { !it.isNaN() }.maxOrNull() ?: Double.NaN

        return porDia.mapValues { (_, filas) ->
            val difTTd = filas.map { it.t - it.td }
            // Componentes U/V igual que SIMACMART-ML (02_procesar_datos.py): convención meteorológica
            // "de dónde viene el viento" -> -sin/-cos de la dirección.
            val u = filas.map { -it.v * sin(Math.toRadians(it.dir)) }
            val v = filas.map { -it.v * cos(Math.toRadians(it.dir)) }
            mapOf(
                "temp_media_c_ayer" to media(filas.map { it.t }),
                "temp_min_c_ayer" to minimo(filas.map { it.t }),
                "hr_media_pct_ayer" to media(filas.map { it.hr }),
                "hr_max_pct_ayer" to maximo(filas.map { it.hr }),
                "dif_t_td_min_ayer" to minimo(difTTd),
                "viento_medio_ms_ayer" to media(filas.map { it.v }),
                "viento_u_medio_ayer" to media(u),
                "viento_v_medio_ayer" to media(v),
                "presion_media_hpa_ayer" to media(filas.map { it.p }),
                "radiacion_media_wm2_ayer" to media(filas.map { it.rad }),
                "nub_baja_media_pct_ayer" to media(filas.map { it.nub }),
                "nub_baja_max_pct_ayer" to maximo(filas.map { it.nub }),
                "precipitacion_mm_ayer" to filas.map { it.lluvia }.filter { !it.isNaN() }.sum()
            )
        }
    }

    private fun leerBaseDesdeEstacion(unidadId: Int): List<PronosticoDia> {
        var temp = 14.5
        var hum = 88.0
        var viento = 3.2
        var fuente = "Climatologia Pachia (Sin red)"

        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                val sql = """
                    SELECT AVG(temperatura_c), AVG(humedad_pct), AVG(viento_ms)
                    FROM lecturas_estacion
                    WHERE id_unidad = ? AND valida = ?
                """.trimIndent()
                conn.prepareStatement(sql).use { ps ->
                    ps.setInt(1, unidadId)
                    DatabaseConfig.setBoolean(ps, 2, true, conn)
                    val rs = ps.executeQuery()
                    if (rs.next() && rs.getObject(1) != null) {
                        temp = Math.round(rs.getDouble(1) * 10.0) / 10.0
                        hum = Math.round(rs.getDouble(2) * 10.0) / 10.0
                        viento = Math.round(rs.getDouble(3) * 10.0) / 10.0
                        fuente = "Promedio Estacion Local"
                    }
                }
            }
        } catch (_: Exception) {}

        val hoy = LocalDate.now(zona)
        return (0 until 7).map { i ->
            PronosticoDia(
                fecha = hoy.plusDays(i.toLong()).toString(),
                tempMediaC = temp,
                humedadMediaPct = hum,
                vientoMs = viento,
                fuente = fuente
            )
        }
    }
}
