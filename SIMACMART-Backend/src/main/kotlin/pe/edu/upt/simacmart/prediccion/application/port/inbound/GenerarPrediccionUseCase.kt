/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/application/port/inbound/GenerarPrediccionUseCase.kt
 * Capa / módulo ....: Aplicación · Módulo de Predicción (Puerto de Entrada)
 * Función ..........: Contrato de entrada para estimar captación hídrica con la estrategia activa y listar modelos ML registrados
 * Requerimientos ...: RF-10, RF-11
 * Calidad (RNF) ....: RNF-10 (Tolerancia a fallos del modelo ML)
 * Casos de uso .....: UC-10 Consumir el modelo de predicción, UC-11 Generar la estimación del próximo mes
 * Reglas de negocio : RN-05 (Predicción), RN-06 (Modelo preentrenado fuera del sistema)
 * Patrones .........: Ports & Adapters (Hexagonal - Puerto de Entrada)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-10/UC-11) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.application.port.inbound

import pe.edu.upt.simacmart.prediccion.domain.model.EstimacionHidricaResponse
import pe.edu.upt.simacmart.prediccion.domain.model.ModeloMLInfo

interface GenerarPrediccionUseCase {
    fun estimarConEstrategia(unidadId: Int, codigoEstrategia: String): EstimacionHidricaResponse
    fun listarModelosDisponibles(): List<ModeloMLInfo>
}
