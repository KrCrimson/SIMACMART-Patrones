/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/infrastructure/adapter/inbound/IngestaHttpController.kt
 * Capa / módulo ....: Infraestructura / Web · Módulo de Ingesta (Adaptador HTTP Directo)
 * Función ..........: Expone endpoints HTTPS/HTTP /api/v1/ingesta/balanza y /api/v1/ingesta/ecowitt para ingesta directa hacia Render
 * Requerimientos ...: RF-01, RF-02, RF-03
 * Calidad (RNF) ....: RNF-01 (Disponibilidad), RNF-04 (Seguridad - acceso), RNF-06 (Transporte HTTPS)
 * Casos de uso .....: UC-01 Recibir lectura de la balanza, UC-02 Obtener datos de la estación Ecowitt
 * Reglas de negocio : RN-02 (Vaciado), RN-03 (Lecturas inválidas), RN-04 (Duplicados)
 * Patrones .........: Adapter (GoF), Front Controller HTTP
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.2 y 5.2.3 UC-01/UC-02)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.infrastructure.adapter.inbound

import com.google.gson.JsonObject
import pe.edu.upt.simacmart.ingesta.application.service.ServicioIngesta
import pe.edu.upt.simacmart.ingesta.domain.model.DatosLectura
import pe.edu.upt.simacmart.ingesta.domain.model.EstadoIngesta
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import pe.edu.upt.simacmart.shared.infrastructure.http.JsonUtils
import pe.edu.upt.simacmart.shared.infrastructure.http.ServidorHttpMonolito
import java.io.InputStreamReader
import java.math.BigDecimal
import java.time.Instant

/**
 * Controlador HTTP de Ingesta Directa (Render/Cloud).
 * - POST /api/v1/ingesta/balanza : Recibe lecturas JSON desde ESP32/HX711 (alternativa directa a MQTT EMQX)
 * - POST /api/v1/ingesta/ecowitt : Recibe tanto Ecowitt Custom Server (application/x-www-form-urlencoded) como JSON
 */
class IngestaHttpController(
    private val servicioIngesta: ServicioIngesta,
    private val ecowittController: EcowittController = EcowittController(EcowittAdapter(), servicioIngesta)
) {
    fun registrarRutas(servidor: ServidorHttpMonolito) {
        // 1. Receptor Balanza ESP32 directo por HTTP (UC-01, UC-04, UC-05)
        servidor.registrarRuta("/api/v1/ingesta/balanza") { exchange ->
            if (!exchange.requestMethod.equals("POST", ignoreCase = true)) {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
                return@registrarRuta
            }
            try {
                val reader = InputStreamReader(exchange.requestBody, Charsets.UTF_8)
                val body = JsonUtils.gson.fromJson(reader, JsonObject::class.java)
                    ?: throw IllegalArgumentException("Payload JSON vacio")

                val headerKey = exchange.requestHeaders.getFirst("X-API-Key").orEmpty()
                val apiKey = body.get("apiKey")?.asString
                    ?: body.get("credencial")?.asString
                    ?: headerKey
                val dispositivo = body.get("dispositivoCodigo")?.asString
                    ?: body.get("dispositivo")?.asString
                    ?: ""
                val secuencia = body.get("secuencia")?.asLong ?: Instant.now().toEpochMilli()
                val pesoElement = body.get("pesoKg") ?: body.get("peso_kg")
                val bateriaElement = body.get("bateriaV") ?: body.get("bateria_v")
                val fechaStr = body.get("fechaMedicion")?.asString ?: body.get("fechaHora")?.asString

                val mediciones = mutableMapOf<String, BigDecimal>()
                if (pesoElement != null && !pesoElement.isJsonNull) {
                    mediciones["pesoKg"] = BigDecimal(pesoElement.asString)
                }
                if (bateriaElement != null && !bateriaElement.isJsonNull) {
                    mediciones["bateriaV"] = BigDecimal(bateriaElement.asString)
                }

                val datos = DatosLectura(
                    dispositivoExterno = dispositivo,
                    claveOrigen = "SEQ-$secuencia",
                    secuencia = secuencia,
                    fechaMedicion = fechaStr?.let { DatabaseConfig.parseInstantFlexible(it) } ?: Instant.now(),
                    mediciones = mediciones,
                    credencial = apiKey
                )

                val detalle = servicioIngesta.ejecutarDetallado(datos, apiKey)
                val res = detalle.resultado
                val status = when (res.estado) {
                    EstadoIngesta.ACEPTADA, EstadoIngesta.CONSERVADA_INVALIDA -> 200
                    EstadoIngesta.DUPLICADA -> 409
                    EstadoIngesta.RECHAZADA -> 401
                }

                val respMap = linkedMapOf<String, Any?>(
                    "exito" to (status == 200),
                    "estado" to res.estado.name,
                    "mensaje" to res.mensaje,
                    "identificador" to res.identificadorLectura
                )
                detalle.eventoVaciado?.let { v ->
                    respMap["eventoVaciado"] = mapOf(
                        "id" to v.idEvento,
                        "litros" to v.volumenLitros,
                        "antes" to v.pesoAntesKg,
                        "despues" to v.pesoDespuesKg
                    )
                }

                ServidorHttpMonolito.responderJson(exchange, status, JsonUtils.gson.toJson(respMap))
            } catch (e: Exception) {
                ServidorHttpMonolito.responderJson(
                    exchange,
                    400,
                    JsonUtils.gson.toJson(mapOf("exito" to false, "error" to (e.message ?: "Payload invalido")))
                )
            }
        }

        // 2. Receptor Estacion Meteorologica Ecowitt (soporta form-urlencoded nativo GW1100/WS69 y JSON)
        servidor.registrarRuta("/api/v1/ingesta/ecowitt") { exchange ->
            if (!exchange.requestMethod.equals("POST", ignoreCase = true)) {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
                return@registrarRuta
            }
            val bytes = exchange.requestBody.readBytes()
            val queryParams = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
            val credencial = exchange.requestHeaders.getFirst("X-API-Key")
                ?: queryParams["apiKey"]
                ?: queryParams["PASSKEY"]
                ?: ""
            val dispositivoQuery = queryParams["dispositivo"]
                ?: queryParams["dispositivoCodigo"]
                ?: exchange.requestHeaders.getFirst("X-Device-Code")
                ?: ""

            val respuesta = ecowittController.recibir(bytes, credencial, dispositivoQuery)
            ServidorHttpMonolito.responderJson(exchange, respuesta.status, respuesta.body)
        }
    }
}
