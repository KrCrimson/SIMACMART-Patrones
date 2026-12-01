/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/application/port/outbound/EvaluarModelo.kt
 * Capa / módulo ....: Aplicación · Módulo de Predicción (Puerto de Salida - Diagrama 3)
 * Función ..........: Contrato EvaluarModelo para invocar la inferencia de un modelo versionado desacoplado del motor físico
 * Requerimientos ...: RF-10
 * Calidad (RNF) ....: RNF-08 (Escalabilidad), RNF-10 (Tolerancia a fallos)
 * Casos de uso .....: UC-10 Consumir el modelo de predicción
 * Reglas de negocio : RN-06 (Modelo entrenado fuera del sistema)
 * Patrones .........: Ports & Adapters (Hexagonal - Puerto de Salida)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-10) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.application.port.outbound

import pe.edu.upt.simacmart.prediccion.domain.model.ModeloVersionado
import pe.edu.upt.simacmart.prediccion.domain.model.VectorVariables
import java.math.BigDecimal

interface EvaluarModelo {
    fun ejecutar(modelo: ModeloVersionado, variables: VectorVariables): BigDecimal
}
