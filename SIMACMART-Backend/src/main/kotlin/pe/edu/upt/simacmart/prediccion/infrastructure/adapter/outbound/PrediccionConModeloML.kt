/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/PrediccionConModeloML.kt
 * Capa / módulo ....: Aplicación / Estrategia Concreta · Módulo de Predicción (Diagrama 3)
 * Función ..........: ConcreteStrategy que consume ObtenerModeloActivo y EvaluarModelo para generar Estimacion mensual
 * Requerimientos ...: RF-10, RF-11
 * Calidad (RNF) ....: RNF-10 (Tolerancia a fallos)
 * Casos de uso .....: UC-10 Consumir modelo de predicción, UC-11 Generar estimación del próximo mes
 * Reglas de negocio : RN-05 (Predicción), RN-06 (Modelo preentrenado)
 * Patrones .........: Strategy - ConcreteStrategy (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-10/UC-11) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

import pe.edu.upt.simacmart.prediccion.application.port.outbound.EstrategiaPrediccion
import pe.edu.upt.simacmart.prediccion.application.port.outbound.EvaluarModelo
import pe.edu.upt.simacmart.prediccion.application.port.outbound.ObtenerModeloActivo
import pe.edu.upt.simacmart.prediccion.domain.model.EntradaPrediccion
import pe.edu.upt.simacmart.prediccion.domain.model.Estimacion

/**
 * ConcreteStrategy: Realiza la estimación consumiendo los puertos de salida
 * para desacoplar el motor de ML del núcleo de la aplicación.
 */
class PrediccionConModeloML(
    private val almacenModelo: ObtenerModeloActivo,
    private val evaluadorArtefacto: EvaluarModelo
) : EstrategiaPrediccion {

    override fun estimar(entrada: EntradaPrediccion): Estimacion {
        val modelo = almacenModelo.obtener()
        val litros = evaluadorArtefacto.ejecutar(modelo, entrada.variables)

        return Estimacion(
            litros = litros,
            metodo = "MODELO_ML",
            versionModelo = modelo.version
        )
    }
}
