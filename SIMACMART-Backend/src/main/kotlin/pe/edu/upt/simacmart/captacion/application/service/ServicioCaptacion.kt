/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/captacion/application/service/ServicioCaptacion.kt
 * Capa / módulo ....: Aplicación · Módulo de Captación (Servicio de Aplicación)
 * Función ..........: Orquesta el cálculo transaccional por lotes (procesarPendientes) en Unit of Work, acumula litros y detecta vaciados abruptos
 * Requerimientos ...: RF-05
 * Calidad (RNF) ....: RNF-02 (Integridad), RNF-03 (Fidelidad)
 * Casos de uso .....: UC-05 Calcular el agua captada del día
 * Reglas de negocio : RN-02 (Vaciado de la tina), RN-03 (Exclusión de lecturas inválidas)
 * Patrones .........: Unit of Work (Cliente transaccional), Repository, Application Service
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.3 y 5.2.3 UC-05) / FD04 - Diagrama 2
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.captacion.application.service

import pe.edu.upt.simacmart.captacion.application.port.inbound.CalcularCaptacionUseCase
import pe.edu.upt.simacmart.captacion.application.port.outbound.CaptacionRepositoryPort
import pe.edu.upt.simacmart.captacion.domain.model.CaptacionPeriodo
import pe.edu.upt.simacmart.captacion.domain.model.EventoVaciado
import pe.edu.upt.simacmart.captacion.domain.model.TipoPeriodo
import pe.edu.upt.simacmart.ingesta.application.port.outbound.OperacionTransaccional
import pe.edu.upt.simacmart.ingesta.application.port.outbound.UnitOfWork
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/**
 * Algoritmo de Cálculo Hídrico y Detección de Vaciados (UC-04, UC-05, RN-03, Diagrama 2).
 * Soporta ejecución transaccional por lotes (`procesarPendientes(limite)`) usando `UnitOfWork`
 * con los repositorios compartiendo la misma conexión JDBC.
 */
class ServicioCaptacion(
    private val repo: CaptacionRepositoryPort,
    private val uow: UnitOfWork? = null
) : CalcularCaptacionUseCase {

    companion object {
        // Umbral de caída abrupta para detectar vaciado: Delta >= 5.0 kg
        val UMBRAL_VACIADO_KG = BigDecimal("5.000")
    }

    /**
     * Transacción de cálculo alineada al Diagrama 2 (`+procesarPendientes(limite: Int): void`).
     * Lee lecturas pendientes, calcula incrementos/vaciados, persiste en `captaciones`
     * y marca las lecturas como calculadas en una sola transacción atómica.
     */
    fun procesarPendientes(limite: Int = 50): List<EventoVaciado> {
        val unitOfWork = uow ?: return emptyList()
        return unitOfWork.ejecutar(OperacionTransaccional { repos ->
            val pendientes = repos.lecturas.pendientesCalculo(limite)
            if (pendientes.isEmpty()) return@OperacionTransaccional emptyList()

            val periodos = mutableListOf<CaptacionPeriodo>()
            val vaciadosDetectados = mutableListOf<EventoVaciado>()
            val ultimoPesoPorUnidad = mutableMapOf<Int, BigDecimal>()

            for (lectura in pendientes) {
                val pesoActual = lectura.mediciones["pesoKg"] ?: continue
                val unidadId = lectura.mediciones["unidadId"]?.toInt() ?: 1

                val pesoAnterior = ultimoPesoPorUnidad[unidadId]
                    ?: repos.lecturas.historialAfectado(lectura).firstOrNull()?.mediciones?.get("pesoKg")

                if (pesoAnterior != null) {
                    val caida = pesoAnterior.subtract(pesoActual)
                    if (caida >= UMBRAL_VACIADO_KG) {
                        val litrosVaciados = caida.setScale(2, RoundingMode.HALF_UP)
                        val vaciado = EventoVaciado(
                            idUnidad = unidadId,
                            tipo = "vaciado",
                            fechaHora = lectura.fechaMedicion,
                            pesoAntesKg = pesoAnterior.setScale(3, RoundingMode.HALF_UP),
                            pesoDespuesKg = pesoActual.setScale(3, RoundingMode.HALF_UP),
                            volumenLitros = litrosVaciados,
                            descripcion = "Deteccion automatica: caida de ${pesoAnterior} kg a ${pesoActual} kg"
                        )
                        val id = repos.captaciones.registrarVaciado(vaciado)
                        vaciadosDetectados.add(vaciado.copy(idEvento = id))
                    } else if (pesoActual > pesoAnterior) {
                        val incremento = pesoActual.subtract(pesoAnterior).setScale(2, RoundingMode.HALF_UP)
                        if (incremento > BigDecimal.ZERO) {
                            periodos.add(
                                CaptacionPeriodo(
                                    idUnidad = unidadId,
                                    tipoPeriodo = TipoPeriodo.HORA,
                                    inicioPeriodo = lectura.fechaMedicion,
                                    litrosCaptados = incremento
                                )
                            )
                        }
                    }
                }
                ultimoPesoPorUnidad[unidadId] = pesoActual
            }

            if (periodos.isNotEmpty()) {
                repos.captaciones.guardarOActualizar(periodos)
            }
            repos.lecturas.marcarCalculadas(pendientes)
            vaciadosDetectados
        })
    }

    fun obtenerUltimoPeso(unidadId: Int): BigDecimal? = repo.obtenerUltimoPesoRegistrado(unidadId)

    override fun procesarNuevaLectura(unidadId: Int, nuevoPesoKg: BigDecimal, fechaHora: Instant): EventoVaciado? {
        val pesoAnterior = repo.obtenerUltimoPesoRegistrado(unidadId)
        return procesarNuevaLecturaConPesoAnterior(unidadId, pesoAnterior, nuevoPesoKg, fechaHora)
    }

    fun procesarNuevaLecturaConPesoAnterior(
        unidadId: Int,
        pesoAnterior: BigDecimal?,
        nuevoPesoKg: BigDecimal,
        fechaHora: Instant
    ): EventoVaciado? {
        if (pesoAnterior == null) return null

        val caida = pesoAnterior.subtract(nuevoPesoKg)
        if (caida >= UMBRAL_VACIADO_KG) {
            val litrosVaciados = caida.setScale(2, RoundingMode.HALF_UP)
            val vaciado = EventoVaciado(
                idUnidad = unidadId,
                tipo = "vaciado",
                fechaHora = fechaHora,
                pesoAntesKg = pesoAnterior,
                pesoDespuesKg = nuevoPesoKg,
                volumenLitros = litrosVaciados,
                descripcion = "Deteccion automatica: caida de ${pesoAnterior} kg a ${nuevoPesoKg} kg"
            )
            val id = repo.registrarVaciado(vaciado)
            println("[ServicioCaptacion] >>> Vaciado registrado con ID #$id ($litrosVaciados L) en unidad $unidadId")
            return vaciado.copy(idEvento = id)
        }

        if (nuevoPesoKg > pesoAnterior) {
            val incremento = nuevoPesoKg.subtract(pesoAnterior).setScale(2, RoundingMode.HALF_UP)
            if (incremento > BigDecimal.ZERO) {
                repo.guardarCaptacion(
                    CaptacionPeriodo(
                        idUnidad = unidadId,
                        tipoPeriodo = TipoPeriodo.HORA,
                        inicioPeriodo = fechaHora,
                        litrosCaptados = incremento
                    )
                )
            }
        }
        return null
    }

    override fun calcularLitrosHoy(unidadId: Int): BigDecimal {
        return repo.sumarLitrosDia(unidadId)
    }

    override fun obtenerEventosRecientes(unidadId: Int, limite: Int): List<EventoVaciado> {
        return repo.listarVaciados(unidadId, limite)
    }
}
