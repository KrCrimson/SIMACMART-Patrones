/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/application/port/outbound/EstrategiaPrediccionPort.kt
 * Capa / módulo ....: Aplicación · Módulo de Predicción (Puerto Strategy Diario)
 * Función ..........: Puerto de estrategia para proyecciones diarias a 7 días con intercambio dinámico entre ML e Histórico
 * Requerimientos ...: RF-10, RF-11
 * Calidad (RNF) ....: RNF-10 (Tolerancia a fallos)
 * Casos de uso .....: UC-10, UC-11
 * Reglas de negocio : RN-05 (Predicción), RN-06 (Modelo preentrenado)
 * Patrones .........: Strategy (GoF), Ports & Adapters
 * Documento ........: Informe SRS SIMACMART (Sección 4.1) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.application.port.outbound

import pe.edu.upt.simacmart.prediccion.domain.model.EstimacionHidricaResponse

/**
 * Patron Strategy (GoF - Comportamiento):
 * Define la interfaz comun para todos los algoritmos de estimacion hidrica.
 */
interface EstrategiaPrediccionPort {
    val codigo: String
    val nombreEstrategia: String
    fun estimar(unidadId: Int, dias: Int = 7): EstimacionHidricaResponse
}
