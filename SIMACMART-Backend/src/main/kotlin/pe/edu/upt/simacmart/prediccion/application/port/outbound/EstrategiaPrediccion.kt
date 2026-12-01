/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/application/port/outbound/EstrategiaPrediccion.kt
 * Capa / módulo ....: Aplicación · Módulo de Predicción (Interfaz Strategy - Diagrama 3)
 * Función ..........: Interfaz Strategy que desacopla el cálculo de estimación mensual entre Modelo ML y Promedio Histórico
 * Requerimientos ...: RF-10, RF-11
 * Calidad (RNF) ....: RNF-08 (Escalabilidad), RNF-10 (Tolerancia a fallos)
 * Casos de uso .....: UC-10 Consumir el modelo de predicción, UC-11 Generar la estimación del próximo mes
 * Reglas de negocio : RN-05 (Predicción), RN-06 (Modelo preentrenado)
 * Patrones .........: Strategy (GoF - Interfaz Strategy)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 4.3) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.application.port.outbound

import pe.edu.upt.simacmart.prediccion.domain.model.EntradaPrediccion
import pe.edu.upt.simacmart.prediccion.domain.model.Estimacion

/**
 * Patrón Strategy (GoF - Comportamiento):
 * Define el contrato estándar para cualquier algoritmo de predicción hídrica mensual.
 */
interface EstrategiaPrediccion {
    fun estimar(entrada: EntradaPrediccion): Estimacion
}
