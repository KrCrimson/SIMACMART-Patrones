/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/application/service/ServicioPrediccionMensual.kt
 * Capa / módulo ....: Aplicación · Módulo de Predicción (Contexto Strategy Oficial - Diagrama 3)
 * Función ..........: Orquesta PrepararEntradaPrediccion, delega cálculo a EstrategiaPrediccion y persiste PrediccionMensual en PrediccionRepository
 * Requerimientos ...: RF-10, RF-11, RF-12
 * Calidad (RNF) ....: RNF-02 (Integridad), RNF-10 (Tolerancia a fallos)
 * Casos de uso .....: UC-10 Consumir modelo, UC-11 Generar estimación del próximo mes, UC-12 Comparar contra lo real
 * Reglas de negocio : RN-05 (Predicción), RN-06 (Modelo preentrenado)
 * Patrones .........: Strategy - Context (GoF), Ports & Adapters
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.3 y 5.2.3 UC-10..UC-12) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.application.service

import pe.edu.upt.simacmart.prediccion.application.port.outbound.EstrategiaPrediccion
import pe.edu.upt.simacmart.prediccion.application.port.outbound.PrediccionRepository
import pe.edu.upt.simacmart.prediccion.application.port.outbound.PrepararEntradaPrediccion
import pe.edu.upt.simacmart.prediccion.domain.model.PrediccionMensual
import java.time.Instant
import java.time.YearMonth

/**
 * Contexto del Patrón Strategy (GoF - Comportamiento):
 * Orquesta la recolección de entradas climáticas, delega el cálculo a la estrategia
 * inyectada (ML o Promedio Histórico) y persiste el resultado inmutable.
 */
class ServicioPrediccionMensual(
    private var estrategia: EstrategiaPrediccion,
    private val preparadorEntrada: PrepararEntradaPrediccion,
    private val prediccionRepository: PrediccionRepository
) {

    /**
     * Genera y persiste una predicción mensual para la unidad especificada.
     */
    fun generar(unidadId: String, mesObjetivo: YearMonth): PrediccionMensual {
        val entrada = preparadorEntrada.obtener(unidadId, mesObjetivo)
        val estimacion = estrategia.estimar(entrada)

        val prediccion = PrediccionMensual(
            unidadId = unidadId,
            mesObjetivo = mesObjetivo,
            litrosEstimados = estimacion.litros,
            metodo = estimacion.metodo,
            versionModelo = estimacion.versionModelo,
            fechaGeneracion = Instant.now()
        )

        prediccionRepository.guardar(prediccion)
        return prediccion
    }

    /**
     * Permite conmutar la estrategia de predicción en tiempo de ejecución (OCP / Strategy).
     */
    fun cambiarEstrategia(nuevaEstrategia: EstrategiaPrediccion) {
        this.estrategia = nuevaEstrategia
    }
}
