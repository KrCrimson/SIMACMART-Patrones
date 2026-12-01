/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/monitoreo/infrastructure/adapter/inbound/DashboardWebAdapters.kt
 * Capa / módulo ....: Infraestructura / Web y Planificación · Módulo de Monitoreo (Diagrama 4)
 * Función ..........: DashboardHttpAdapter (resumenDia, historial, comparar, nodos UC-15/UC-16), DashboardNotificacionesAdapter (SSE Observer) y PlanificadorSupervision
 * Requerimientos ...: RF-06, RF-07, RF-08, RF-09, RF-12, RF-15, RF-16
 * Calidad (RNF) ....: RNF-04 (Seguridad - validación JWT 401), RNF-06 (HTTPS), RNF-07 (Rendimiento <= 3s)
 * Casos de uso .....: UC-06, UC-07, UC-08, UC-09, UC-12, UC-15 Agregar un nodo, UC-16 Quitar un nodo
 * Reglas de negocio : RN-01 (Acceso y gestión de nodos)
 * Patrones .........: Adapter (GoF), ConcreteObserver (GoF), Scheduler
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-06..UC-09, UC-15/UC-16) / FD04 - Diagrama 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.inbound

import com.google.gson.JsonObject
import com.sun.net.httpserver.HttpExchange
import pe.edu.upt.simacmart.captacion.application.service.ServicioCaptacion
import pe.edu.upt.simacmart.cuentas.application.port.inbound.AutenticarSesion
import pe.edu.upt.simacmart.monitoreo.application.port.inbound.ConsultarMonitoreo
import pe.edu.upt.simacmart.monitoreo.application.port.inbound.SupervisarDispositivos
import pe.edu.upt.simacmart.monitoreo.application.port.outbound.ObservadorMonitoreo
import pe.edu.upt.simacmart.monitoreo.domain.model.AlertaDispositivo
import pe.edu.upt.simacmart.monitoreo.domain.model.Variable
import pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.outbound.JdbcConsultaMonitoreoQuery
import pe.edu.upt.simacmart.shared.infrastructure.http.JsonUtils
import pe.edu.upt.simacmart.shared.infrastructure.http.ServidorHttpMonolito
import java.io.InputStreamReader
import java.io.OutputStream
import java.time.YearMonth
import java.util.concurrent.*

/**
 * Adaptador HTTP que autentica con AutenticarSesion y serializa DTOs reales a JSON para el navegador.
 */
class DashboardHttpAdapter(
    private val consultar: ConsultarMonitoreo,
    private val auth: AutenticarSesion,
    private val queryJdbc: JdbcConsultaMonitoreoQuery? = null,
    private val servicioCaptacion: ServicioCaptacion? = null,
    private val notificacionesSse: DashboardNotificacionesAdapter? = null
) {
    fun resumenDia(exchange: HttpExchange) {
        if (!exchange.requestMethod.equals("GET", ignoreCase = true)) {
            ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
            return
        }
        val token = exchange.requestHeaders.getFirst("Authorization").orEmpty()
        if (token.isNotBlank() && !auth.sesionVigente(token)) {
            ServidorHttpMonolito.responderJson(exchange, 401, """{"error":"Sesion no valida o expirada"}""")
            return
        }

        val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
        val unidadId = params["idUnidad"] ?: "1"
        val resumen = consultar.resumenDia(unidadId)
        ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(resumen))
    }

    fun historial(exchange: HttpExchange) {
        if (!exchange.requestMethod.equals("GET", ignoreCase = true)) {
            ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
            return
        }
        val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
        val unidadId = params["idUnidad"] ?: "1"
        val rango = params["rango"]
        val dias = when (rango?.lowercase()) {
            "24h" -> 1
            "7d" -> 7
            "30d", "mes" -> 30
            else -> params["dias"]?.toIntOrNull() ?: 7
        }

        val modo = params["modo"]
        if (modo == "consolidado" && queryJdbc != null) {
            val resp = mapOf(
                "unidadId" to unidadId,
                "dias" to dias,
                "registros" to queryJdbc.historialConsolidado(unidadId, dias),
                "tramosHorarios" to queryJdbc.captacionPorTramosHoy(unidadId),
                "seriePeso" to consultar.historial(unidadId, Variable.PESO, dias).puntos,
                "serieHumedad" to consultar.historial(unidadId, Variable.HUMEDAD, dias).puntos
            )
            ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(resp))
            return
        }

        val varStr = params["variable"] ?: "PESO"
        val variable = try { Variable.valueOf(varStr.uppercase()) } catch (_: Exception) { Variable.PESO }
        val historial = consultar.historial(unidadId, variable, dias)
        ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(historial))
    }

    fun comparar(exchange: HttpExchange) {
        val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
        val unidadId = params["idUnidad"] ?: "1"
        val comparar = consultar.comparar(unidadId, YearMonth.now())
        ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(comparar))
    }

    fun registrarRutas(servidor: ServidorHttpMonolito) {
        // 1. Resumen del Día (Diagrama 4: +resumenDia())
        servidor.registrarRuta("/api/v1/dashboard/resumen") { exchange -> resumenDia(exchange) }

        // 2. Series temporales por variable + tabla consolidada (Diagrama 4: +historial())
        servidor.registrarRuta("/api/v1/dashboard/historial") { exchange -> historial(exchange) }

        // 3. Comparativa Meta ML vs Cosecha Real (Diagrama 4: +comparar())
        servidor.registrarRuta("/api/v1/dashboard/comparar") { exchange -> comparar(exchange) }

        // 4. Comparativa diaria real entre Unidades (Nodo #01 vs Nodo #02)
        servidor.registrarRuta("/api/v1/dashboard/comparativa") { exchange ->
            val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
            val dias = params["dias"]?.toIntOrNull() ?: 7
            val comp = queryJdbc?.comparativaUnidades(dias)
                ?: mapOf("etiquetas" to emptyList<String>(), "series" to emptyList<Any>())
            ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(comp))
        }

        // 5. Estado de Salud de Dispositivos (Watchdog 10 min)
        servidor.registrarRuta("/api/v1/dashboard/dispositivos") { exchange ->
            val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
            val unidadId = params["idUnidad"] ?: "1"
            val dispositivos = consultar.estadoDispositivos(unidadId)
            ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(dispositivos))
        }

        // 6. Stream SSE de Alertas en Tiempo Real (Observer)
        if (notificacionesSse != null) {
            servidor.registrarRuta("/api/v1/dashboard/eventos-stream") { exchange ->
                notificacionesSse.abrirConexion(exchange)
            }
        }

        // 7. Eventos de Vaciado de Tina (UC-04, UC-05)
        servidor.registrarRuta("/api/v1/captacion/vaciados") { exchange ->
            if (!exchange.requestMethod.equals("GET", ignoreCase = true)) {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
                return@registrarRuta
            }
            val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
            val idUnidad = params["idUnidad"]?.toIntOrNull() ?: 1
            val limite = params["limite"]?.toIntOrNull()?.coerceIn(1, 100) ?: 20
            val vaciados = servicioCaptacion?.obtenerEventosRecientes(idUnidad, limite) ?: emptyList()
            ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(vaciados))
        }

        // 8. Gestión real de Unidades / Nodos (GET público, POST autenticado con JWT)
        servidor.registrarRuta("/api/v1/unidades") { exchange ->
            when (exchange.requestMethod.uppercase()) {
                "GET" -> {
                    val unidades = queryJdbc?.listarUnidadesConDispositivos() ?: emptyList()
                    ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(unidades))
                }
                "POST" -> {
                    val token = exchange.requestHeaders.getFirst("Authorization").orEmpty()
                    if (!auth.sesionVigente(token)) {
                        ServidorHttpMonolito.responderJson(exchange, 401, """{"exito":false,"error":"Inicie sesion para registrar nuevos nodos"}""")
                        return@registrarRuta
                    }
                    if (queryJdbc == null) {
                        ServidorHttpMonolito.responderJson(exchange, 500, """{"exito":false,"error":"Repositorio de unidades no disponible"}""")
                        return@registrarRuta
                    }
                    try {
                        val body = JsonUtils.gson.fromJson(InputStreamReader(exchange.requestBody, Charsets.UTF_8), JsonObject::class.java)
                        val nombre = body.get("nombre")?.asString?.trim().orEmpty()
                        val localidad = body.get("localidad")?.asString?.trim().orEmpty()
                        val lat = body.get("latitud")?.asDouble ?: -17.8942
                        val lon = body.get("longitud")?.asDouble ?: -70.1523
                        val cap = body.get("capacidadTinaKg")?.asDouble ?: 50.0
                        require(nombre.isNotBlank()) { "El nombre del nodo es obligatorio." }
                        require(localidad.isNotBlank()) { "La localidad es obligatoria." }

                        val idUnidad = queryJdbc.crearUnidad(nombre, localidad, lat, lon, cap)

                        // Si el formulario incluye códigos iniciales de balanza/estación, registrarlos con API Key
                        val dispositivosCreados = mutableListOf<Map<String, Any>>()
                        val codBalanza = body.get("codigoBalanza")?.asString?.trim().orEmpty()
                        if (codBalanza.isNotBlank()) {
                            val (idD, key) = queryJdbc.registrarDispositivo(idUnidad, codBalanza, "BALANZA")
                            dispositivosCreados.add(mapOf("idDispositivo" to idD, "codigo" to codBalanza, "tipo" to "BALANZA", "apiKey" to key))
                        }
                        val codEstacion = body.get("codigoEstacion")?.asString?.trim().orEmpty()
                        if (codEstacion.isNotBlank()) {
                            val (idD, key) = queryJdbc.registrarDispositivo(idUnidad, codEstacion, "ESTACION")
                            dispositivosCreados.add(mapOf("idDispositivo" to idD, "codigo" to codEstacion, "tipo" to "ESTACION", "apiKey" to key))
                        }

                        val resp = mapOf(
                            "exito" to true,
                            "idUnidad" to idUnidad,
                            "nombre" to nombre,
                            "dispositivos" to dispositivosCreados
                        )
                        ServidorHttpMonolito.responderJson(exchange, 201, JsonUtils.gson.toJson(resp))
                    } catch (e: Exception) {
                        ServidorHttpMonolito.responderJson(
                            exchange,
                            400,
                            JsonUtils.gson.toJson(mapOf("exito" to false, "error" to (e.message ?: "Datos invalidos")))
                        )
                    }
                }
                "DELETE" -> {
                    val token = exchange.requestHeaders.getFirst("Authorization").orEmpty()
                    if (!auth.sesionVigente(token)) {
                        ServidorHttpMonolito.responderJson(exchange, 401, """{"exito":false,"error":"Inicie sesion para dar de baja nodos"}""")
                        return@registrarRuta
                    }
                    val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
                    val idUnidad = params["idUnidad"]?.toIntOrNull()
                    if (idUnidad == null || queryJdbc == null) {
                        ServidorHttpMonolito.responderJson(exchange, 400, """{"exito":false,"error":"Parametro idUnidad requerido"}""")
                        return@registrarRuta
                    }
                    val ok = queryJdbc.desactivarUnidad(idUnidad)
                    ServidorHttpMonolito.responderJson(
                        exchange,
                        if (ok) 200 else 404,
                        JsonUtils.gson.toJson(mapOf("exito" to ok, "idUnidad" to idUnidad, "mensaje" to if (ok) "Nodo desactivado y dispositivos revocados (UC-16)" else "Nodo no encontrado"))
                    )
                }
                else -> ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
            }
        }

        // 9. Registro de nuevos dispositivos IoT para un nodo existente (requiere JWT)
        servidor.registrarRuta("/api/v1/dispositivos") { exchange ->
            if (!exchange.requestMethod.equals("POST", ignoreCase = true)) {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
                return@registrarRuta
            }
            val token = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            if (!auth.sesionVigente(token)) {
                ServidorHttpMonolito.responderJson(exchange, 401, """{"exito":false,"error":"Inicie sesion para registrar dispositivos"}""")
                return@registrarRuta
            }
            if (queryJdbc == null) {
                ServidorHttpMonolito.responderJson(exchange, 500, """{"exito":false,"error":"Repositorio no disponible"}""")
                return@registrarRuta
            }
            try {
                val body = JsonUtils.gson.fromJson(InputStreamReader(exchange.requestBody, Charsets.UTF_8), JsonObject::class.java)
                val idUnidad = body.get("idUnidad")?.asInt ?: throw IllegalArgumentException("idUnidad requerido")
                val codigo = body.get("codigo")?.asString?.trim().orEmpty()
                val tipo = body.get("tipo")?.asString?.trim().orEmpty()
                val apiKeyCustom = body.get("apiKey")?.asString?.trim()
                require(codigo.isNotBlank()) { "El codigo del dispositivo es obligatorio" }

                val (idDisp, apiKeyGenerada) = queryJdbc.registrarDispositivo(idUnidad, codigo, tipo, apiKeyCustom)
                val resp = mapOf(
                    "exito" to true,
                    "idDispositivo" to idDisp,
                    "codigo" to codigo,
                    "tipo" to tipo.uppercase(),
                    "apiKey" to apiKeyGenerada,
                    "nota" to "Guarde esta apiKey; solo se muestra una vez (en BD se almacena como hash BCrypt)."
                )
                ServidorHttpMonolito.responderJson(exchange, 201, JsonUtils.gson.toJson(resp))
            } catch (e: Exception) {
                ServidorHttpMonolito.responderJson(
                    exchange,
                    400,
                    JsonUtils.gson.toJson(mapOf("exito" to false, "error" to (e.message ?: "Error al registrar dispositivo")))
                )
            }
        }
    }
}

/**
 * Patrón ConcreteObserver & Adapter: Envía eventos Server-Sent Events (SSE) y latidos cada 20s.
 */
class DashboardNotificacionesAdapter(
    private val auth: AutenticarSesion,
    private val consultar: ConsultarMonitoreo
) : ObservadorMonitoreo {

    private val conexionesActivas = CopyOnWriteArrayList<OutputStream>()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()

    init {
        scheduler.scheduleAtFixedRate({
            enviarLatido()
        }, 20, 20, TimeUnit.SECONDS)
    }

    fun abrirConexion(exchange: HttpExchange) {
        val params = ServidorHttpMonolito.parseQueryParams(exchange.requestURI.query)
        val token = exchange.requestHeaders.getFirst("Authorization").orEmpty().ifBlank { params["token"].orEmpty() }
        if (token.isNotBlank() && !auth.sesionVigente(token)) {
            ServidorHttpMonolito.responderJson(exchange, 401, """{"error":"Sesion no autorizada"}""")
            return
        }

        val unidadId = params["idUnidad"] ?: "1"
        exchange.responseHeaders.set("Content-Type", "text/event-stream; charset=UTF-8")
        exchange.responseHeaders.set("Cache-Control", "no-cache")
        exchange.responseHeaders.set("Connection", "keep-alive")
        ServidorHttpMonolito.configurarCors(exchange)
        exchange.sendResponseHeaders(200, 0)

        val os = exchange.responseBody
        conexionesActivas.add(os)

        try {
            val payload = mapOf(
                "evento" to "SNAPSHOT",
                "dispositivos" to consultar.estadoDispositivos(unidadId)
            )
            val snapshot = "data: ${JsonUtils.gson.toJson(payload)}\n\n"
            os.write(snapshot.toByteArray(Charsets.UTF_8))
            os.flush()
        } catch (_: Exception) {
            conexionesActivas.remove(os)
        }
    }

    override fun alCambiarEstado(alerta: AlertaDispositivo) {
        val payload = mapOf(
            "evento" to "ALERTA",
            "unidadId" to alerta.unidadId,
            "dispositivo" to alerta.dispositivoId,
            "tipo" to alerta.tipo.name,
            "instante" to alerta.instante.toString()
        )
        val bytes = "data: ${JsonUtils.gson.toJson(payload)}\n\n".toByteArray(Charsets.UTF_8)

        for (os in conexionesActivas) {
            try {
                os.write(bytes)
                os.flush()
            } catch (_: Exception) {
                conexionesActivas.remove(os)
            }
        }
    }

    private fun enviarLatido() {
        val latido = ": ping\n\n".toByteArray(Charsets.UTF_8)
        for (os in conexionesActivas) {
            try {
                os.write(latido)
                os.flush()
            } catch (_: Exception) {
                conexionesActivas.remove(os)
            }
        }
    }
}

/**
 * Planificador periódico de supervisión (cada 30s sin solapamiento).
 */
class PlanificadorSupervision(
    private val supervisor: SupervisarDispositivos
) {
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private var activo = false

    fun iniciar() {
        if (activo) return
        activo = true
        scheduler.scheduleWithFixedDelay({
            try {
                supervisor.verificar()
            } catch (e: Exception) {
                println("[PlanificadorSupervision] Excepcion capturada: ${e.message}")
            }
        }, 10, 30, TimeUnit.SECONDS)
        println(">>> [PlanificadorSupervision] Vigilancia de salud de dispositivos iniciada (cada 30 s).")
    }

    fun detener() {
        activo = false
        scheduler.shutdownNow()
    }
}
