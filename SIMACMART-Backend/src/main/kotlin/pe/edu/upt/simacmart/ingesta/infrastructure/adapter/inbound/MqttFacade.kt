/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/infrastructure/adapter/inbound/MqttFacade.kt
 * Capa / módulo ....: Infraestructura / Recepción · Módulo de Ingesta (Facade, Subject, Observer y Adapters)
 * Función ..........: Encapsula Eclipse Paho MQTTv3 (EMQX Cloud TLS), BalanzaAdapter, ReceptorBalanza y ReceptorEstacion con acuses QoS 1
 * Requerimientos ...: RF-01, RF-02
 * Calidad (RNF) ....: RNF-01 (Disponibilidad / reconexión automática), RNF-06 (Seguridad TLS), RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-01 Recibir lectura de la balanza, UC-02 Obtener datos de la estación Ecowitt
 * Reglas de negocio : RN-04 (Acuse inmediato y control de duplicados)
 * Patrones .........: Facade (GoF), Observer / ConcreteObserver (GoF), Adapter (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 4.2) / FD04 - Diagrama 1
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.infrastructure.adapter.inbound

import com.google.gson.Gson
import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import pe.edu.upt.simacmart.ingesta.application.port.inbound.IngestarLectura
import pe.edu.upt.simacmart.ingesta.application.port.transport.ObservadorMensaje
import pe.edu.upt.simacmart.ingesta.application.port.transport.TransporteMensajes
import pe.edu.upt.simacmart.ingesta.domain.model.DatosLectura
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Patrón Facade (GoF): Encapsula Eclipse Paho MQTTv3 (compatible con EMQX Cloud TLS/SSL y Mosquitto)
 * y mantiene despacho en memoria para pruebas unitarias.
 */
class MqttFacade : TransporteMensajes {
    private val observadoresPorTema = ConcurrentHashMap<String, CopyOnWriteArrayList<ObservadorMensaje>>()
    private val mensajesPublicados = CopyOnWriteArrayList<Pair<String, ByteArray>>()

    @Volatile
    private var clientePaho: MqttClient? = null

    @Volatile
    private var brokerConfigurado: String? = null

    /**
     * Firma sin argumentos alineada al Diagrama 1 (`+conectar(): void`).
     * Lee MQTT_BROKER_URL, MQTT_USERNAME, MQTT_PASSWORD y MQTT_CLIENT_ID del entorno.
     */
    fun conectar() {
        val url = System.getenv("MQTT_BROKER_URL").orEmpty().trim()
        if (url.isBlank()) {
            println(">>> [MqttFacade] MQTT_BROKER_URL no configurada. Operando ingesta por HTTP directo.")
            return
        }
        val usuario = System.getenv("MQTT_USERNAME")
        val password = System.getenv("MQTT_PASSWORD")
        val clientId = System.getenv("MQTT_CLIENT_ID")?.takeIf { it.isNotBlank() } ?: "simacmart-backend-render"
        conectar(url, usuario, password, clientId)
    }

    /**
     * Conecta la fachada a un broker MQTT real (ej. EMQX Cloud `ssl://xxxx.emqxsl.com:8883` o `tcp://...`).
     * Re-suscribe automáticamente todos los temas registrados ante reconexión.
     */
    fun conectar(
        brokerUrl: String,
        usuario: String? = null,
        password: String? = null,
        clientId: String = "simacmart-backend-${UUID.randomUUID().toString().take(8)}"
    ): Boolean {
        if (brokerUrl.isBlank()) return false
        brokerConfigurado = brokerUrl.trim()

        return try {
            val client = MqttClient(brokerConfigurado, clientId, MemoryPersistence())
            val options = MqttConnectOptions().apply {
                isAutomaticReconnect = true
                isCleanSession = true
                connectionTimeout = 10
                keepAliveInterval = 30
                if (!usuario.isNullOrBlank()) userName = usuario
                if (!password.isNullOrBlank()) this.password = password.toCharArray()
            }

            client.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                    println(">>> [MqttFacade] ${if (reconnect) "Reconectado" else "Conectado"} a broker MQTT: $serverURI")
                    resuscribirTodos(client)
                }

                override fun connectionLost(cause: Throwable?) {
                    println("[MqttFacade] Conexion MQTT perdida (reconectando automaticamente): ${cause?.message}")
                }

                override fun messageArrived(topic: String, message: MqttMessage) {
                    alEventoDelCliente(topic, message.payload)
                }

                override fun deliveryComplete(token: IMqttDeliveryToken?) {}
            })

            client.connect(options)
            clientePaho = client
            resuscribirTodos(client)
            true
        } catch (e: Exception) {
            println("[MqttFacade] No se pudo conectar a $brokerUrl (la ingesta HTTP sigue activa): ${e.message}")
            false
        }
    }

    private fun resuscribirTodos(client: MqttClient) {
        if (!client.isConnected) return
        for (tema in observadoresPorTema.keys) {
            try {
                client.subscribe(tema, 1)
                println(">>> [MqttFacade] Suscrito a tema MQTT: $tema (QoS 1)")
            } catch (e: Exception) {
                println("[MqttFacade] Error suscribiendo a $tema: ${e.message}")
            }
        }
    }

    fun estaConectado(): Boolean = clientePaho?.isConnected == true

    fun brokerActual(): String = brokerConfigurado ?: "NO_CONFIGURADO"

    fun desconectar() {
        try {
            clientePaho?.let { if (it.isConnected) it.disconnect() }
            clientePaho?.close()
        } catch (_: Exception) {}
    }

    override fun suscribir(tema: String, observador: ObservadorMensaje) {
        val lista = observadoresPorTema.computeIfAbsent(tema) { CopyOnWriteArrayList() }
        if (!lista.contains(observador)) {
            lista.add(observador)
        }
        val client = clientePaho
        if (client != null && client.isConnected) {
            try {
                client.subscribe(tema, 1)
            } catch (e: Exception) {
                println("[MqttFacade] Error suscribiendo tema '$tema': ${e.message}")
            }
        }
    }

    override fun publicar(tema: String, contenido: ByteArray) {
        mensajesPublicados.add(tema to contenido)
        val client = clientePaho
        if (client != null && client.isConnected) {
            try {
                val msg = MqttMessage(contenido).apply { qos = 1 }
                client.publish(tema, msg)
            } catch (e: Exception) {
                println("[MqttFacade] Error publicando en '$tema': ${e.message}")
            }
        }
        println("[MqttFacade] Mensaje publicado en tema '$tema' (${contenido.size} bytes)")
    }

    /**
     * Invocado cuando llega un mensaje desde la red física del broker (o en tests).
     */
    fun alEventoDelCliente(tema: String, contenido: ByteArray) {
        for ((temaRegistrado, observadores) in observadoresPorTema) {
            if (coincideTema(temaRegistrado, tema)) {
                for (obs in observadores) {
                    try {
                        obs.alRecibir(tema, contenido)
                    } catch (e: Exception) {
                        println("[MqttFacade] Error en observador: ${e.message}")
                    }
                }
            }
        }
    }

    private fun coincideTema(patron: String, tema: String): Boolean {
        if (patron == tema || patron == "#") return true
        val partesPatron = patron.split("/")
        val partesTema = tema.split("/")
        if (partesPatron.size != partesTema.size && !patron.contains("#")) return false
        for (i in partesPatron.indices) {
            if (partesPatron[i] == "#") return true
            if (partesPatron[i] != "+" && partesPatron[i] != partesTema.getOrNull(i)) return false
        }
        return true
    }

    fun obtenerUltimosPublicados(): List<Pair<String, ByteArray>> = mensajesPublicados
}

/**
 * Patrón Adapter (GoF): Traduce los bytes JSON del sensor de balanza ESP32 a DatosLectura de aplicación.
 */
class BalanzaAdapter {
    private val gson = Gson()

    /** Firma alineada al Diagrama 1 (`+adaptar(contenido: ByteArray): DatosLectura`). */
    fun adaptar(contenido: ByteArray): DatosLectura = adaptar("", contenido)

    fun adaptar(tema: String, contenido: ByteArray): DatosLectura {
        val json = String(contenido, StandardCharsets.UTF_8)
        @Suppress("UNCHECKED_CAST")
        val mapa = try {
            gson.fromJson(json, Map::class.java) as? Map<String, Any> ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }

        val partesTema = tema.split("/")
        val dispositivoDesdeTema = if (partesTema.size >= 4 && partesTema[1] == "v1") {
            partesTema[2]
        } else {
            partesTema.getOrElse(1) { "" }
        }

        val dispositivo = (mapa["dispositivo"] as? String)
            ?: (mapa["dispositivoCodigo"] as? String)
            ?: (mapa["idDispositivo"] as? String)
            ?: dispositivoDesdeTema

        val sec = (mapa["secuencia"] as? Number)?.toLong()
            ?: (mapa["seq"] as? Number)?.toLong()
            ?: Instant.now().toEpochMilli()

        val pesoRaw = (mapa["pesoKg"] as? Number)?.toDouble()
            ?: (mapa["peso_kg"] as? Number)?.toDouble()
        val bat = ((mapa["bateriaV"] as? Number) ?: (mapa["bateria_v"] as? Number))
            ?.let { BigDecimal.valueOf(it.toDouble()) }

        val credencial = (mapa["credencial"] as? String)
            ?: (mapa["apiKey"] as? String)
            ?: (mapa["token"] as? String)
            ?: ""

        val fechaMedicion = (mapa["fechaMedicion"] as? String ?: mapa["fechaHora"] as? String)
            ?.let { DatabaseConfig.parseInstantFlexible(it) }
            ?: Instant.now()

        val mediciones = mutableMapOf<String, BigDecimal>()
        if (pesoRaw != null) mediciones["pesoKg"] = BigDecimal.valueOf(pesoRaw)
        if (bat != null) mediciones["bateriaV"] = bat

        return DatosLectura(
            dispositivoExterno = dispositivo,
            claveOrigen = "SEQ-$sec",
            secuencia = sec,
            fechaMedicion = fechaMedicion,
            mediciones = mediciones,
            credencial = credencial
        )
    }
}

/**
 * Patrón ConcreteObserver (GoF): Escucha lecturas de balanza por MQTT, las adapta,
 * llama a IngestarLectura y publica el acuse de confirmación en MQTT.
 */
class ReceptorBalanza(
    private val adapter: BalanzaAdapter,
    private val ingesta: IngestarLectura,
    private val transporte: TransporteMensajes
) : ObservadorMensaje {

    override fun alRecibir(tema: String, contenido: ByteArray) {
        val datosLectura = adapter.adaptar(tema, contenido)
        val resultado = ingesta.ejecutar(datosLectura, datosLectura.credencial)

        val acuseJson = """{"dispositivo":"${datosLectura.dispositivoExterno}","secuencia":${datosLectura.secuencia ?: 0},"estado":"${resultado.estado}","mensaje":"${resultado.mensaje.replace("\"", "'")}"}"""
        val temaAcuse = "simacmart/balanza/acuse/${datosLectura.dispositivoExterno}"
        transporte.publicar(temaAcuse, acuseJson.toByteArray(StandardCharsets.UTF_8))
    }
}

/**
 * Patrón ConcreteObserver (GoF): Permite recibir telemetría de estación meteorológica vía MQTT
 * (ej. puente Ecowitt -> EMQX Cloud en `simacmart/+/estacion` o `simacmart/v1/+/estacion`).
 */
class ReceptorEstacion(
    private val adapter: EcowittAdapter,
    private val ingesta: IngestarLectura,
    private val transporte: TransporteMensajes
) : ObservadorMensaje {

    override fun alRecibir(tema: String, contenido: ByteArray) {
        val datosLectura = adapter.adaptar(contenido)
        val resultado = ingesta.ejecutar(datosLectura, datosLectura.credencial)

        val acuseJson = """{"dispositivo":"${datosLectura.dispositivoExterno}","estado":"${resultado.estado}","mensaje":"${resultado.mensaje.replace("\"", "'")}"}"""
        val temaAcuse = "simacmart/estacion/acuse/${datosLectura.dispositivoExterno}"
        transporte.publicar(temaAcuse, acuseJson.toByteArray(StandardCharsets.UTF_8))
    }
}
