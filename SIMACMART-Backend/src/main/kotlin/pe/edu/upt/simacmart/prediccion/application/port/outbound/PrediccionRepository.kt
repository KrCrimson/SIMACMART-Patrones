/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/application/port/outbound/PrediccionRepository.kt
 * Capa / módulo ....: Aplicación · Módulo de Predicción (Puerto de Salida / Repository - Diagrama 3)
 * Función ..........: Contrato PrediccionRepository para almacenar y consultar predicciones mensuales por unidad y mes objetivo
 * Requerimientos ...: RF-11, RF-12
 * Calidad (RNF) ....: RNF-02 (Integridad)
 * Casos de uso .....: UC-11 Generar estimación del próximo mes, UC-12 Comparar estimación contra lo real
 * Reglas de negocio : RN-05 (Predicción y comparación al cierre de periodo)
 * Patrones .........: Repository, Ports & Adapters (Hexagonal)
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-11/UC-12) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.application.port.outbound

import pe.edu.upt.simacmart.prediccion.domain.model.PrediccionMensual
import java.time.YearMonth

interface PrediccionRepository {
    fun guardar(prediccion: PrediccionMensual)
    fun consultar(unidadId: String, mesObjetivo: YearMonth): PrediccionMensual?
}
