/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/domain/model/Lectura.kt
 * Capa / módulo ....: Dominio · Módulo de Ingesta (Entidad Lectura y Value Objects)
 * Función ..........: Modela la entidad Lectura, DatosLectura, EstadoIngesta y ResultadoIngesta con registro inmutable de anomalías
 * Requerimientos ...: RF-01, RF-02, RF-03, RF-04
 * Calidad (RNF) ....: RNF-02 (Integridad), RNF-03 (Fidelidad)
 * Casos de uso .....: UC-01, UC-02, UC-03, UC-04
 * Reglas de negocio : RN-03 (Lecturas inválidas conservadas con motivo), RN-04 (Duplicados)
 * Patrones .........: Domain Entity, Value Object
 * Documento ........: Informe SRS SIMACMART (Sección 4.3 y 5.2.3 UC-03/UC-04) / FD04 - Diagrama 1
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.domain.model

import java.math.BigDecimal
import java.time.Instant

/**
 * Estados posibles del procesamiento de una lectura en el subsistema de ingesta.
 */
enum class EstadoIngesta {
    ACEPTADA,
    DUPLICADA,
    CONSERVADA_INVALIDA,
    RECHAZADA
}

/**
 * DTO que transporta los datos adaptados desde cualquier fuente (MQTT o HTTP) hacia Aplicación.
 */
data class DatosLectura(
    val dispositivoExterno: String,
    val claveOrigen: String,
    val secuencia: Long? = null,
    val fechaMedicion: Instant = Instant.now(),
    val mediciones: Map<String, BigDecimal> = emptyMap(),
    val credencial: String = ""
)

/**
 * Resultado estructurado retornado por el Servicio de Ingesta.
 */
data class ResultadoIngesta(
    val estado: EstadoIngesta,
    val mensaje: String = "",
    val identificadorLectura: String? = null
)

/**
 * Entidad de Dominio Lectura según Diagrama UML de Ingesta y Persistencia.
 */
class Lectura(
    val dispositivoId: String,
    val claveOrigen: String,
    val secuencia: Long? = null,
    val fechaMedicion: Instant,
    val fechaRecepcion: Instant = Instant.now(),
    val mediciones: Map<String, BigDecimal> = emptyMap()
) {
    val motivosInvalidez: MutableList<String> = mutableListOf()

    fun registrarInvalidez(motivo: String) {
        motivosInvalidez.add(motivo)
    }

    fun esValida(): Boolean = motivosInvalidez.isEmpty()
}
