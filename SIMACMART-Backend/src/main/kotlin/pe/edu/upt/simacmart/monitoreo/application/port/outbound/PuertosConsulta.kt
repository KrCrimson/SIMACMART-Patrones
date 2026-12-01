/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/monitoreo/application/port/outbound/PuertosConsulta.kt
 * Capa / módulo ....: Aplicación · Módulo de Monitoreo (Puertos de Salida y Observer - Diagrama 4)
 * Función ..........: Define ConsultaMonitoreoQuery, ConsultaActividadDispositivos y ObservadorMonitoreo
 * Requerimientos ...: RF-06, RF-07, RF-08
 * Calidad (RNF) ....: RNF-07 (Rendimiento <= 3s), RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-06 Ver dashboard, UC-07 Gráficos comparativos, UC-08 Historial con filtros
 * Reglas de negocio : RN-03 (Exclusión de lecturas inválidas en consultas)
 * Patrones .........: Ports & Adapters (Hexagonal - Puertos de Salida), Observer (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 4.2) / FD04 - Diagrama 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.monitoreo.application.port.outbound

import pe.edu.upt.simacmart.monitoreo.domain.model.*

/**
 * Puerto de Salida para consultas agregadas y métricas del Dashboard.
 */
interface ConsultaMonitoreoQuery {
    fun unidadActiva(unidadId: String): Map<String, String>?
    fun captacionDelDia(unidadId: String): Double
    fun ultimasMediciones(unidadId: String): Map<String, Double>
    fun serie(variable: Variable, unidadId: String, dias: Int = 7): List<PuntoSerieDto>
    fun ultimaEvaluacion(unidadId: String): EvaluacionDto?
    fun estadoCalculo(unidadId: String): EstadoCalculoDTO
}

/**
 * Puerto de Salida para consultar el estado y último reporte de cada hardware.
 */
interface ConsultaActividadDispositivos {
    fun consultarActivos(): List<ActividadDispositivo>
    fun consultarPorUnidad(unidadId: String): List<ActividadDispositivo>
}

/**
 * Interfaz Observer (GoF) para recibir alertas de cambio de estado en nodos.
 */
interface ObservadorMonitoreo {
    fun alCambiarEstado(alerta: AlertaDispositivo)
}
