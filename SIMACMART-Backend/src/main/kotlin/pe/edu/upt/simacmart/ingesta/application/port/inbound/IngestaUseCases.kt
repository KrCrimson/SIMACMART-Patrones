/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/application/port/inbound/IngestaUseCases.kt
 * Capa / módulo ....: Aplicación · Módulo de Ingesta (Puertos de Entrada y DTOs)
 * Función ..........: Contratos IngestaBalanzaUseCase, IngestaEcowittUseCase y DTOs de transferencia de telemetría
 * Requerimientos ...: RF-01, RF-02
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-01 Recibir lectura de la balanza, UC-02 Obtener datos de la estación Ecowitt
 * Reglas de negocio : RN-03 (Lecturas inválidas), RN-04 (Duplicados)
 * Patrones .........: Ports & Adapters (Hexagonal - Puertos de Entrada), DTO
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-01/UC-02)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.application.port.inbound

import pe.edu.upt.simacmart.shared.domain.Resultado
import java.math.BigDecimal

data class IngestaBalanzaDto(
    val apiKey: String,
    val dispositivoCodigo: String,
    val secuencia: Long,
    val pesoKg: BigDecimal,
    val bateriaV: BigDecimal? = null
)

data class IngestaEcowittDto(
    val apiKey: String,
    val dispositivoCodigo: String,
    val tempC: BigDecimal?,
    val humedadPct: BigDecimal?,
    val vientoMs: BigDecimal?,
    val lluviaMm: BigDecimal?
)

interface IngestaBalanzaUseCase {
    fun recibirLectura(dto: IngestaBalanzaDto): Resultado<Long>
}

interface IngestaEcowittUseCase {
    fun recibirClima(dto: IngestaEcowittDto): Resultado<Long>
}
