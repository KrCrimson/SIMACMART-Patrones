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
