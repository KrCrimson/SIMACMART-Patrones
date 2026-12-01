/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/captacion/application/port/outbound/CaptacionRepositoryPort.kt
 * Capa / módulo ....: Aplicación · Módulo de Captación (Puerto de Salida / Repository)
 * Función ..........: Contratos CaptacionRepository y CaptacionRepositoryPort para persistir periodos de captación y eventos de vaciado
 * Requerimientos ...: RF-03, RF-05
 * Calidad (RNF) ....: RNF-02 (Integridad), RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-03 Guardar los datos recolectados, UC-05 Calcular el agua captada del día
 * Reglas de negocio : RN-02 (Vaciado de la tina)
 * Patrones .........: Repository, Ports & Adapters (Hexagonal - Puerto de Salida)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.3.4) / FD04 - Diagrama 2
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.captacion.application.port.outbound

import pe.edu.upt.simacmart.captacion.domain.model.CaptacionPeriodo
import pe.edu.upt.simacmart.captacion.domain.model.EventoVaciado
import java.math.BigDecimal

/**
 * Puerto de persistencia de Captación según Diagrama 2 (`«Repository» CaptacionRepository`).
 */
interface CaptacionRepository {
    fun guardarOActualizar(periodos: List<CaptacionPeriodo>) {
        periodos.forEach { guardarOActualizar(it) }
    }

    fun guardarOActualizar(captacion: CaptacionPeriodo) {}
    fun consultar(unidadId: String, periodo: String): CaptacionPeriodo? = null
    fun registrarVaciado(vaciado: EventoVaciado): Int = 0
}

/**
 * Extensión para operaciones analíticas y vaciados de tina.
 */
interface CaptacionRepositoryPort : CaptacionRepository {
    fun guardarCaptacion(captacion: CaptacionPeriodo): Int
    override fun registrarVaciado(vaciado: EventoVaciado): Int
    fun sumarLitrosDia(unidadId: Int): BigDecimal
    fun obtenerUltimoPesoRegistrado(unidadId: Int): BigDecimal?
    fun listarVaciados(unidadId: Int, limite: Int = 10): List<EventoVaciado>
}
