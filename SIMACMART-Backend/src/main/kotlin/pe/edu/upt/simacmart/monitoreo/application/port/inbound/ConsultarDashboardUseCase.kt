/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/monitoreo/application/port/inbound/ConsultarDashboardUseCase.kt
 * Capa / módulo ....: Aplicación · Módulo de Monitoreo (Puerto de Entrada y DTO)
 * Función ..........: Contrato legado ConsultarDashboardUseCase y DashboardResumenDto para consulta resumida de telemetría
 * Requerimientos ...: RF-06
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-07 (Rendimiento <= 3s)
 * Casos de uso .....: UC-06 Ver el dashboard del día actual
 * Reglas de negocio : RN-01 (Acceso autenticado)
 * Patrones .........: Ports & Adapters (Hexagonal - Puerto de Entrada), DTO
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-06)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.monitoreo.application.port.inbound

data class DashboardResumenDto(
    val idUnidad: Int,
    val nombreUnidad: String,
    val localidad: String,
    val litrosHoy: Double,
    val pesoActualBalanzaKg: Double,
    val temperaturaC: Double,
    val humedadPct: Double,
    val vientoMs: Double,
    val radiacionWm2: Double,
    val puntoRocioC: Double,
    val vaciadosRegistrados: Int,
    val ultimoVaciado: String
)

interface ConsultarDashboardUseCase {
    fun obtenerResumen(unidadId: Int): DashboardResumenDto
}
