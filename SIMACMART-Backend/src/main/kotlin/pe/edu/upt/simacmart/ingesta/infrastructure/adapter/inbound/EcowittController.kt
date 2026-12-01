/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/infrastructure/adapter/inbound/EcowittController.kt
 * Capa / módulo ....: Infraestructura / Web y Recepción · Módulo de Ingesta (Adapters Ecowitt)
 * Función ..........: EcowittAdapter (form-urlencoded nativo GW1100/WS69 y JSON) y EcowittHttpAdapter/EcowittController
 * Requerimientos ...: RF-02
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-04 (Seguridad - acceso), RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-02 Obtener datos de la estación Ecowitt
 * Reglas de negocio : RN-03 (Lecturas inválidas), RN-04 (Duplicados)
 * Patrones .........: Adapter (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-02) / FD04 - Diagrama 1
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.infrastructure.adapter.inbound

import com.google.gson.Gson
import pe.edu.upt.simacmart.ingesta.application.port.inbound.IngestarLectura
import pe.edu.upt.simacmart.ingesta.domain.model.DatosLectura
import pe.edu.upt.simacmart.ingesta.domain.model.EstadoIngesta
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import pe.edu.upt.simacmart.shared.infrastructure.http.JsonUtils
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID

data class RespuestaHttp(
    val status: Int,
    val body: String
)

/**
 * Patrón Adapter (GoF): Traduce tanto el protocolo nativo Ecowitt Custom Server
 * (`application/x-www-form-urlencoded`, ej. GW1100/WS69) como payloads JSON a `DatosLectura`.
 * Nunca inyecta datos meteorológicos falsos si el payload es inválido.
 */
class EcowittAdapter {
    private val gson = Gson()

    fun adaptar(contenido: ByteArray): DatosLectura {
        val payload = String(contenido, StandardCharsets.UTF_8).trim()
        val mapa = parsearPayload(payload)

        val dispositivo = str(mapa, "dispositivoCodigo", "dispositivo", "stationtype", "model")
            .ifBlank { "" }

        val credencial = str(mapa, "apiKey", "PASSKEY", "passkey", "credencial")

        val dateUtcStr = str(mapa, "dateutc", "fechaHora", "fechaMedicion")
        val fechaMedicion = if (dateUtcStr.isNotBlank()) {
            DatabaseConfig.parseInstantFlexible(dateUtcStr) ?: Instant.now()
        } else {
            Instant.now()
        }

        val claveOrigen = dateUtcStr.ifBlank { "ECO-${fechaMedicion.toEpochMilli()}-${UUID.randomUUID().toString().take(6)}" }

        val mediciones = mutableMapOf<String, BigDecimal>()

        // Temperatura: °C directa o conversión desde °F (nativo Ecowitt `tempf`)
        num(mapa, "tempC", "tempc", "temperaturaC")?.let {
            mediciones["temperaturaC"] = it.setScale(2, RoundingMode.HALF_UP)
        } ?: num(mapa, "tempf", "tempinf")?.let { tf ->
            val tc = (tf.toDouble() - 32.0) * 5.0 / 9.0
            mediciones["temperaturaC"] = BigDecimal.valueOf(tc).setScale(2, RoundingMode.HALF_UP)
        }

        // Humedad relativa (%)
        num(mapa, "humedadPct", "humidity", "humidityin")?.let {
            mediciones["humedadPct"] = it.setScale(2, RoundingMode.HALF_UP)
        }

        // Velocidad del viento: m/s directa o conversión desde mph (`windspeedmph`)
        num(mapa, "vientoMs", "windspeedms")?.let {
            mediciones["vientoMs"] = it.setScale(2, RoundingMode.HALF_UP)
        } ?: num(mapa, "windspeedmph")?.let { mph ->
            val ms = mph.toDouble() * 0.44704
            mediciones["vientoMs"] = BigDecimal.valueOf(ms).setScale(2, RoundingMode.HALF_UP)
        }

        // Radiación solar (W/m2)
        num(mapa, "radiacionWm2", "solarradiation")?.let {
            mediciones["radiacionWm2"] = it.setScale(2, RoundingMode.HALF_UP)
        }

        // Lluvia: mm directa o conversión desde pulgadas (`rainratein` / `hourlyrainin` / `dailyrainin`)
        num(mapa, "lluviaMm", "rainmm")?.let {
            mediciones["lluviaMm"] = it.setScale(2, RoundingMode.HALF_UP)
        } ?: num(mapa, "rainratein", "hourlyrainin", "dailyrainin")?.let { inches ->
            val mm = inches.toDouble() * 25.4
            mediciones["lluviaMm"] = BigDecimal.valueOf(mm).setScale(2, RoundingMode.HALF_UP)
        }

        return DatosLectura(
            dispositivoExterno = dispositivo,
            claveOrigen = claveOrigen,
            secuencia = null,
            fechaMedicion = fechaMedicion,
            mediciones = mediciones,
            credencial = credencial
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parsearPayload(payload: String): Map<String, Any> {
        if (payload.isBlank()) return emptyMap()

        // 1. Intentar JSON si inicia con '{'
        if (payload.startsWith("{")) {
            return try {
                gson.fromJson(payload, Map::class.java) as? Map<String, Any> ?: emptyMap()
            } catch (_: Exception) {
                emptyMap()
            }
        }

        // 2. Protocolo Ecowitt nativo: application/x-www-form-urlencoded (key=value&...)
        val res = mutableMapOf<String, Any>()
        for (par in payload.split("&")) {
            val idx = par.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(par.substring(0, idx), StandardCharsets.UTF_8)
                val v = URLDecoder.decode(par.substring(idx + 1), StandardCharsets.UTF_8)
                res[k] = v
            }
        }
        return res
    }

    private fun str(mapa: Map<String, Any>, vararg keys: String): String {
        for (k in keys) {
            val v = mapa[k]?.toString()?.trim()
            if (!v.isNullOrBlank()) return v
        }
        return ""
    }

    private fun num(mapa: Map<String, Any>, vararg keys: String): BigDecimal? {
        for (k in keys) {
            val v = mapa[k] ?: continue
            when (v) {
                is Number -> return BigDecimal.valueOf(v.toDouble())
                is String -> v.trim().toBigDecimalOrNull()?.let { return it }
            }
        }
        return null
    }
}

/**
 * Controlador de entrada HTTP para la integración con estaciones Ecowitt (protocolo nativo y JSON).
 */
class EcowittController(
    private val adapter: EcowittAdapter,
    private val ingesta: IngestarLectura
) {
    fun recibir(contenido: ByteArray, credencial: String): RespuestaHttp = recibir(contenido, credencial, "")

    fun recibir(contenido: ByteArray, credencial: String, dispositivoHeader: String): RespuestaHttp {
        return try {
            var datos = adapter.adaptar(contenido)
            if (datos.dispositivoExterno.isBlank() && dispositivoHeader.isNotBlank()) {
                datos = datos.copy(dispositivoExterno = dispositivoHeader.trim())
            }
            val cred = if (credencial.isNotBlank()) credencial.trim() else datos.credencial
            val resultado = ingesta.ejecutar(datos, cred)

            val payload = JsonUtils.gson.toJson(
                mapOf(
                    "exito" to (resultado.estado == EstadoIngesta.ACEPTADA || resultado.estado == EstadoIngesta.CONSERVADA_INVALIDA),
                    "estado" to resultado.estado.name,
                    "mensaje" to resultado.mensaje,
                    "identificador" to resultado.identificadorLectura
                )
            )

            when (resultado.estado) {
                EstadoIngesta.ACEPTADA, EstadoIngesta.CONSERVADA_INVALIDA -> RespuestaHttp(200, payload)
                EstadoIngesta.DUPLICADA -> RespuestaHttp(409, payload)
                EstadoIngesta.RECHAZADA -> RespuestaHttp(401, payload)
            }
        } catch (e: Exception) {
            RespuestaHttp(500, JsonUtils.gson.toJson(mapOf("exito" to false, "error" to (e.message ?: "Error interno"))))
        }
    }
}

/** Alias exacto del Diagrama 1 (`«Adapter» EcowittHttpAdapter`). */
typealias EcowittHttpAdapter = EcowittController
