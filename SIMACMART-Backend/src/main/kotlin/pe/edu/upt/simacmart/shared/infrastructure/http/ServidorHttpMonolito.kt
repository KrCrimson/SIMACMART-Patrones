/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/shared/infrastructure/http/ServidorHttpMonolito.kt
 * Capa / módulo ....: Shared / Infraestructura HTTP
 * Función ..........: Servidor HTTP nativo del JDK (com.sun.net.httpserver) con pool de 16 hilos, CORS configurable y endpoint /health real
 * Requerimientos ...: RF-01 al RF-17
 * Calidad (RNF) ....: RNF-01 (Disponibilidad / despertar en Render), RNF-06 (HTTPS en nube), RNF-07 (Rendimiento), RNF-09 (Sin frameworks de negocio)
 * Casos de uso .....: UC-01 al UC-17
 * Reglas de negocio : Transversal
 * Patrones .........: Embedded HTTP Server, Front Router
 * Documento ........: Informe SRS SIMACMART (Sección 2.3, 2.5 y Análisis de Tecnologías)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.shared.infrastructure.http

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import java.net.InetSocketAddress
import java.util.concurrent.Executors

class ServidorHttpMonolito(
    private val port: Int = 8080,
    private val estadoSaludProveedor: () -> Map<String, Any> = { emptyMap() }
) {
    private val server: HttpServer = HttpServer.create(InetSocketAddress(port), 0)
    private val executor = Executors.newFixedThreadPool(16)

    init {
        server.createContext("/") { exchange ->
            configurarCors(exchange)

            if (exchange.requestMethod.equals("OPTIONS", ignoreCase = true)) {
                exchange.sendResponseHeaders(204, -1)
                exchange.close()
                return@createContext
            }

            val path = exchange.requestURI.path
            when (path) {
                "/", "/health", "/api", "/api/v1" -> {
                    val dbOk = try {
                        DatabaseConfig.obtenerConexion().use { it.isValid(2) || !it.isClosed }
                    } catch (_: Exception) {
                        false
                    }
                    val extras = estadoSaludProveedor()
                    val payload = linkedMapOf<String, Any>(
                        "sistema" to "SIMACMART Backend - Monolito Modular",
                        "estado" to if (dbOk) "ACTIVO" else "DEGRADADO",
                        "version" to "2.0.0-REAL",
                        "motorBd" to DatabaseConfig.motorActual().name,
                        "dbConectada" to dbOk,
                        "arquitectura" to "Hexagonal + Patrones GoF (Strategy, Adapter, CoR, UoW, Observer)",
                        "endpoints" to listOf(
                            "/health",
                            "/api/v1/auth/login",
                            "/api/v1/unidades",
                            "/api/v1/dispositivos",
                            "/api/v1/dashboard/resumen?idUnidad=1",
                            "/api/v1/dashboard/historial?idUnidad=1&variable=PESO&dias=7",
                            "/api/v1/dashboard/comparativa?dias=7",
                            "/api/v1/dashboard/dispositivos?idUnidad=1",
                            "/api/v1/dashboard/eventos-stream",
                            "/api/v1/captacion/vaciados?idUnidad=1",
                            "/api/v1/prediccion/estimacion?idUnidad=1&estrategia=ML",
                            "/api/v1/prediccion/modelos",
                            "/api/v1/ingesta/balanza",
                            "/api/v1/ingesta/ecowitt"
                        )
                    )
                    payload.putAll(extras)
                    responderJson(exchange, if (dbOk) 200 else 503, JsonUtils.gson.toJson(payload))
                }
                "/favicon.ico" -> {
                    exchange.sendResponseHeaders(204, -1)
                    exchange.close()
                }
                else -> {
                    responderJson(exchange, 404, """{"error":"Ruta no encontrada","path":"$path"}""")
                }
            }
        }
    }

    fun registrarRuta(path: String, handler: (HttpExchange) -> Unit) {
        server.createContext(path) { exchange ->
            configurarCors(exchange)

            if (exchange.requestMethod.equals("OPTIONS", ignoreCase = true)) {
                exchange.sendResponseHeaders(204, -1)
                exchange.close()
                return@createContext
            }

            try {
                handler(exchange)
            } catch (e: Exception) {
                println("[ServidorHttp] Error no controlado en $path: ${e.message}")
                try {
                    responderJson(exchange, 500, """{"exito":false,"error":"Error interno del servidor"}""")
                } catch (_: Exception) {}
            }
        }
    }

    fun iniciar() {
        server.executor = executor
        server.start()
        println(">>> Monolito Modular SIMACMART escuchando en http://0.0.0.0:$port (Servidor nativo JVM, 16 hilos)")
    }

    fun detener() {
        server.stop(0)
        executor.shutdownNow()
    }

    companion object {
        private val allowedOrigin: String
            get() = System.getenv("ALLOWED_ORIGIN")?.takeIf { it.isNotBlank() } ?: "*"

        fun configurarCors(exchange: HttpExchange) {
            exchange.responseHeaders.set("Access-Control-Allow-Origin", allowedOrigin)
            exchange.responseHeaders.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS")
            exchange.responseHeaders.set("Access-Control-Allow-Headers", "Content-Type, Authorization, X-Requested-With, X-API-Key")
        }

        fun responderJson(exchange: HttpExchange, codigo: Int, json: String) {
            val bytes = json.toByteArray(Charsets.UTF_8)
            configurarCors(exchange)
            exchange.responseHeaders.set("Content-Type", "application/json; charset=UTF-8")
            exchange.sendResponseHeaders(codigo, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        fun parseQueryParams(query: String?): Map<String, String> {
            if (query.isNullOrBlank()) return emptyMap()
            return query.split("&").mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else {
                    val k = java.net.URLDecoder.decode(pair.substring(0, idx), Charsets.UTF_8)
                    val v = java.net.URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8)
                    k to v
                }
            }.toMap()
        }
    }
}
