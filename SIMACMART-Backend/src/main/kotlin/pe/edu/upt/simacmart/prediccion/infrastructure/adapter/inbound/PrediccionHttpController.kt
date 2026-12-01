/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/inbound/PrediccionHttpController.kt
 * Capa / módulo ....: Infraestructura / Web · Módulo de Predicción (Adaptador HTTP)
 * Función ..........: Expone /api/v1/prediccion/estimacion, /api/v1/prediccion/mensual (Diagrama 3) y /api/v1/prediccion/modelos
 * Requerimientos ...: RF-10, RF-11
 * Calidad (RNF) ....: RNF-06 (HTTPS), RNF-07 (Rendimiento), RNF-10 (Tolerancia a fallos)
 * Casos de uso .....: UC-10 Consumir modelo, UC-11 Generar estimación del próximo mes
 * Reglas de negocio : RN-05 (Predicción), RN-06 (Modelo preentrenado)
 * Patrones .........: Adapter (GoF), Strategy (conmutación por parámetro)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-10/UC-11) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.inbound

import pe.edu.upt.simacmart.prediccion.application.port.outbound.EstrategiaPrediccion
import pe.edu.upt.simacmart.prediccion.application.service.ServicioPrediccion
import pe.edu.upt.simacmart.prediccion.application.service.ServicioPrediccionMensual
import pe.edu.upt.simacmart.shared.infrastructure.http.JsonUtils
import pe.edu.upt.simacmart.shared.infrastructure.http.ServidorHttpMonolito
import java.time.YearMonth

/**
 * Controlador HTTP de Predicción Hídrica (Diagrama 3: Strategy + Adapter).
 * Expone tanto la proyección diaria de 7 días (Open-Meteo) como el contexto
 * oficial `ServicioPrediccionMensual` con conmutación dinámica de estrategias (`ML` / `HISTORICO`).
 */
class PrediccionHttpController(
    private val servicioPrediccion: ServicioPrediccion,
    private val servicioPrediccionMensual: ServicioPrediccionMensual? = null,
    private val estrategiasMensuales: Map<String, EstrategiaPrediccion> = emptyMap()
) {
    fun registrarRutas(servidor: ServidorHttpMonolito) {
        // 1. Proyección diaria 7 días (UC-10, UC-11)
        servidor.registrarRuta("/api/v1/prediccion/estimacion") { exchange ->
            if (!exchange.requestMethod.equals("GET", ignoreCase = true)) {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
                return@registrarRuta
            }
            try {
                val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
                val idUnidad = params["idUnidad"]?.toIntOrNull() ?: 1
                val estrategia = params["estrategia"] ?: "ML"

                val resultado = servicioPrediccion.estimarConEstrategia(idUnidad, estrategia)
                ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(resultado))
            } catch (e: Exception) {
                ServidorHttpMonolito.responderJson(
                    exchange,
                    400,
                    JsonUtils.gson.toJson(mapOf("exito" to false, "error" to (e.message ?: "Error desconocido")))
                )
            }
        }

        // 2. Predicción Mensual oficial del Diagrama 3 (`ServicioPrediccionMensual.generar`)
        servidor.registrarRuta("/api/v1/prediccion/mensual") { exchange ->
            if (!exchange.requestMethod.equals("GET", ignoreCase = true) &&
                !exchange.requestMethod.equals("POST", ignoreCase = true)
            ) {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
                return@registrarRuta
            }
            val contexto = servicioPrediccionMensual
            if (contexto == null) {
                ServidorHttpMonolito.responderJson(exchange, 501, """{"error":"ServicioPrediccionMensual no configurado"}""")
                return@registrarRuta
            }
            try {
                val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
                val unidadId = params["idUnidad"] ?: "1"
                val mes = params["mes"]?.let { YearMonth.parse(it) } ?: YearMonth.now()
                val codigoEstrategia = (params["estrategia"] ?: "ML").uppercase()

                synchronized(contexto) {
                    estrategiasMensuales[codigoEstrategia]?.let { contexto.cambiarEstrategia(it) }
                    val prediccion = contexto.generar(unidadId, mes)
                    ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(prediccion))
                }
            } catch (e: Exception) {
                ServidorHttpMonolito.responderJson(
                    exchange,
                    400,
                    JsonUtils.gson.toJson(mapOf("exito" to false, "error" to (e.message ?: "Error al generar prediccion mensual")))
                )
            }
        }

        // 3. Listado de Modelos Registrados
        servidor.registrarRuta("/api/v1/prediccion/modelos") { exchange ->
            if (!exchange.requestMethod.equals("GET", ignoreCase = true)) {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
                return@registrarRuta
            }
            try {
                val modelos = servicioPrediccion.listarModelosDisponibles()
                ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(modelos))
            } catch (e: Exception) {
                ServidorHttpMonolito.responderJson(
                    exchange,
                    500,
                    JsonUtils.gson.toJson(mapOf("error" to (e.message ?: "Error al listar modelos")))
                )
            }
        }
    }
}
