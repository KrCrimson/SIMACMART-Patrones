/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/domain/model/IngestaModelos.kt
 * Capa / módulo ....: Dominio · Módulo de Ingesta (Entidades de Telemetría)
 * Función ..........: Entidades de dominio Dispositivo, TipoDispositivo, LecturaBalanza y LecturaEstacion
 * Requerimientos ...: RF-01, RF-02, RF-03
 * Calidad (RNF) ....: RNF-02 (Integridad), RNF-03 (Fidelidad)
 * Casos de uso .....: UC-01, UC-02, UC-03
 * Reglas de negocio : RN-03 (Lecturas inválidas), RN-04 (Duplicados)
 * Patrones .........: Domain Entity, Value Object
 * Documento ........: Informe SRS SIMACMART (Sección 5.3.1 y 5.3.4)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.domain.model

enum class TipoDispositivo { ESTACION, BALANZA }

/**
 * Entidad Dispositivo para control y auditoría de nodos de telemetría.
 */
data class Dispositivo(
    val id: String,
    val unidadId: String = "1",
    val activo: Boolean = true,
    val codigo: String = id,
    val tipo: TipoDispositivo = TipoDispositivo.BALANZA,
    val apiKeyHash: String = ""
) {
    val idDispositivo: Int get() = id.toIntOrNull() ?: 1
    val idUnidad: Int get() = unidadId.toIntOrNull() ?: 1

    constructor(
        idDispositivo: Int,
        idUnidad: Int,
        codigo: String,
        tipo: TipoDispositivo,
        apiKeyHash: String,
        activo: Boolean = true
    ) : this(
        id = idDispositivo.toString(),
        unidadId = idUnidad.toString(),
        activo = activo,
        codigo = codigo,
        tipo = tipo,
        apiKeyHash = apiKeyHash
    )
}
