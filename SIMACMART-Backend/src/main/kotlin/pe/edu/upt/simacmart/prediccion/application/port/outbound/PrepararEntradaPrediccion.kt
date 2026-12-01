/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/application/port/outbound/PrepararEntradaPrediccion.kt
 * Capa / módulo ....: Aplicación · Módulo de Predicción (Puerto de Salida - Diagrama 3)
 * Función ..........: Contrato PrepararEntradaPrediccion para construir el vector de variables climáticas e histórico mensual real
 * Requerimientos ...: RF-11
 * Calidad (RNF) ....: RNF-03 (Fidelidad)
 * Casos de uso .....: UC-11 Generar la estimación del próximo mes
 * Reglas de negocio : RN-05 (Predicción)
 * Patrones .........: Ports & Adapters (Hexagonal - Puerto de Salida)
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-11) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.application.port.outbound

import pe.edu.upt.simacmart.prediccion.domain.model.EntradaPrediccion
import java.time.YearMonth

interface PrepararEntradaPrediccion {
    fun obtener(unidadId: String, mesObjetivo: YearMonth): EntradaPrediccion
}
