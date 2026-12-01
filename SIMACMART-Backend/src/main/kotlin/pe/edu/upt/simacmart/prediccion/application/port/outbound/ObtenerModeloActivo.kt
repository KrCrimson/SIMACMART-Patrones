/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/application/port/outbound/ObtenerModeloActivo.kt
 * Capa / módulo ....: Aplicación · Módulo de Predicción (Puerto de Salida - Diagrama 3)
 * Función ..........: Contrato ObtenerModeloActivo para recuperar los metadatos y versión del artefacto ML vigente
 * Requerimientos ...: RF-10
 * Calidad (RNF) ....: RNF-10 (Tolerancia a fallos si no hay modelo vigente)
 * Casos de uso .....: UC-10 Consumir el modelo de predicción
 * Reglas de negocio : RN-06 (Modelo vigente publicado fuera del sistema)
 * Patrones .........: Ports & Adapters (Hexagonal - Puerto de Salida)
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-10) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.application.port.outbound

import pe.edu.upt.simacmart.prediccion.domain.model.ModeloVersionado

interface ObtenerModeloActivo {
    fun obtener(): ModeloVersionado
}
