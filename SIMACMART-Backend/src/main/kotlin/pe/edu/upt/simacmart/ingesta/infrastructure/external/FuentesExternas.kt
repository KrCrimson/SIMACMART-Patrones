/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/infrastructure/external/FuentesExternas.kt
 * Capa / módulo ....: Infraestructura / Subsistemas Externos · Módulo de Ingesta
 * Función ..........: Representación cliente de campo de Balanza (Store-and-Forward con cola de cuarentena) y Estación Ecowitt para pruebas
 * Requerimientos ...: RF-01, RF-02
 * Calidad (RNF) ....: RNF-01 (Buffer local y reintentos ante servidor dormido)
 * Casos de uso .....: UC-01 Recibir lectura de la balanza, UC-02 Obtener datos de la estación Ecowitt
 * Reglas de negocio : RN-04 (Reenvío idempotente)
 * Patrones .........: External Subsystem, Store-and-Forward
 * Documento ........: Informe SRS SIMACMART (Sección 2.3, 4.2 RNF-01 y 5.2.3 UC-01/UC-02)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.infrastructure.external

import pe.edu.upt.simacmart.ingesta.application.port.transport.TransporteMensajes
import pe.edu.upt.simacmart.ingesta.infrastructure.adapter.inbound.EcowittController
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Representa el firmware de la Balanza electrónica instalada en el atrapanieblas (HX711 + ESP32).
 * Implementa Store-and-Forward resiliente diferenciando fallos temporales de permanentes.
 */
class Balanza(
    private val dispositivoCodigo: String = "BAL-PACHIA-01",
    private val transporte: TransporteMensajes? = null
) {
    private val colaPendientes = ConcurrentLinkedQueue<ByteArray>()
    private val colaCuarentena = ConcurrentLinkedQueue<ByteArray>()
    private var secuenciaActual = 0L

    fun capturarYEncolar() {
        secuenciaActual++
        val payload = """
            {
                "dispositivo": "$dispositivoCodigo",
                "secuencia": $secuenciaActual,
                "pesoKg": 42.5,
                "bateriaV": 3.95,
                "credencial": "balanza-token-xyz"
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        colaPendientes.add(payload)
        transporte?.publicar("simacmart/v1/$dispositivoCodigo/balanza", payload)
    }

    fun reenviarPendientes() {
        for (item in colaPendientes) {
            transporte?.publicar("simacmart/v1/$dispositivoCodigo/balanza", item)
        }
    }

    /**
     * Procesa el acuse del servidor distinguiendo confirmaciones de rechazos permanentes:
     * - ACEPTADA / DUPLICADA / CONSERVADA_INVALIDA: La lectura se libera de la cola activa.
     * - RECHAZADA: Error permanente (credencial o formato corrupto). Se envía a cuarentena
     *   sin reintento para no saturar la red ni bloquear la cola.
     */
    fun procesarAcuse(contenido: ByteArray) {
        val respuesta = String(contenido, StandardCharsets.UTF_8)
        if (respuesta.contains("ACEPTADA") || respuesta.contains("DUPLICADA") || respuesta.contains("CONSERVADA_INVALIDA")) {
            colaPendientes.poll()
            println("[Balanza-$dispositivoCodigo] Acuse confirmado: lectura liberada de cola local.")
        } else if (respuesta.contains("RECHAZADA")) {
            val rechazada = colaPendientes.poll()
            if (rechazada != null) {
                colaCuarentena.add(rechazada)
                println("[Balanza-$dispositivoCodigo] Error permanente: mensaje movido a cuarentena sin reintento.")
            }
        }
    }

    fun cantidadPendientes(): Int = colaPendientes.size
    fun cantidadCuarentena(): Int = colaCuarentena.size
}

/**
 * Representa la estación meteorológica externa Ecowitt.
 */
class Ecowitt(
    private val controller: EcowittController? = null
) {
    fun enviarLectura() {
        val json = """
            {
                "stationtype": "Ecowitt-GW1100",
                "PASSKEY": "ECOWITT-TOKEN-123",
                "tempc": 14.2,
                "humidity": 93.0,
                "windspeedmph": 7.5,
                "solarradiation": 120.0
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        controller?.recibir(json, "ECOWITT-TOKEN-123")
    }
}
