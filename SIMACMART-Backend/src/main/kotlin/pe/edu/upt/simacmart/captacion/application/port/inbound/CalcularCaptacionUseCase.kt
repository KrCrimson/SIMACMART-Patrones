/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/captacion/application/port/inbound/CalcularCaptacionUseCase.kt
 * Capa / módulo ....: Aplicación · Módulo de Captación (Puerto de Entrada)
 * Función ..........: Contrato de entrada para el cálculo de litros captados por día y detección de eventos de vaciado de tina
 * Requerimientos ...: RF-05
 * Calidad (RNF) ....: RNF-02 (Integridad de datos)
 * Casos de uso .....: UC-05 Calcular el agua captada del día
 * Reglas de negocio : RN-02 (Vaciado de la tina), RN-03 (Exclusión de lecturas inválidas)
 * Patrones .........: Ports & Adapters (Hexagonal - Puerto de Entrada)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.3 y 5.2.3 UC-05) / FD04 - Diagrama 2
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.captacion.application.port.inbound

import pe.edu.upt.simacmart.captacion.domain.model.EventoVaciado
import java.math.BigDecimal
import java.time.Instant

interface CalcularCaptacionUseCase {
    fun procesarNuevaLectura(unidadId: Int, nuevoPesoKg: BigDecimal, fechaHora: Instant): EventoVaciado?
    fun calcularLitrosHoy(unidadId: Int): BigDecimal
    fun obtenerEventosRecientes(unidadId: Int, limite: Int = 10): List<EventoVaciado>
}
