/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/PromedioHistoricoMensual.kt
 * Capa / módulo ....: Aplicación / Estrategia Concreta · Módulo de Predicción (Diagrama 3)
 * Función ..........: ConcreteStrategy de línea base estadística que calcula el promedio mensual real sobre el histórico captado
 * Requerimientos ...: RF-11
 * Calidad (RNF) ....: RNF-10 (Respaldo de alta disponibilidad si falla el modelo ML)
 * Casos de uso .....: UC-11 Generar la estimación del próximo mes
 * Reglas de negocio : RN-05 (Predicción)
 * Patrones .........: Strategy - ConcreteStrategy (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 4.2 RNF-10 y 5.2.3 UC-11) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

import pe.edu.upt.simacmart.prediccion.application.port.outbound.EstrategiaPrediccion
import pe.edu.upt.simacmart.prediccion.domain.model.EntradaPrediccion
import pe.edu.upt.simacmart.prediccion.domain.model.Estimacion
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * ConcreteStrategy: Algoritmo estadístico de respaldo y línea base.
 */
class PromedioHistoricoMensual : EstrategiaPrediccion {

    override fun estimar(entrada: EntradaPrediccion): Estimacion {
        val promedio = if (entrada.historicoMensual.isNotEmpty()) {
            val suma = entrada.historicoMensual.fold(BigDecimal.ZERO) { acc, v -> acc.add(v) }
            suma.divide(BigDecimal.valueOf(entrada.historicoMensual.size.toLong()), 2, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
        }

        return Estimacion(
            litros = promedio,
            metodo = "PROMEDIO_HISTORICO",
            versionModelo = "LINEA_BASE_ESTACIONAL"
        )
    }
}
