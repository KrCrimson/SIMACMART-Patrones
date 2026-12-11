/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/ModeloDiarioOnnx.kt
 * Capa / módulo ....: Infraestructura / Adaptadores · Módulo de Predicción (evaluación real del modelo diario)
 * Función ..........: Carga el .onnx diario con OnnxRuntime y ejecuta la inferencia real (reemplaza la fórmula
 *                      hardcodeada que tenía PrediccionConModeloMLStrategy).
 * Requerimientos ...: RF-10, RF-11
 * Calidad (RNF) ....: RNF-10 (Tolerancia a fallos: si el modelo no carga, la estrategia debe seguir funcionando
 *                      con el respaldo de PromedioHistoricoStrategy — ver EstrategiasConcretas.kt)
 * Patrones .........: Adapter (GoF), Singleton perezoso (una sola sesión OnnxRuntime reutilizada)
 * Documento ........: SIMACMART-ML/anexos/a6_entrenar_exportar_diario_backend.py (script que exporta el artefacto)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer

object ModeloDiarioOnnx {
    private val ubicacion: String = System.getenv("ML_ONNX_DIARIO_PATH") ?: "models/prediccion_diaria_v0.1.0-proxy.onnx"

    private val sesion: OrtSession? by lazy {
        try {
            if (!File(ubicacion).exists()) {
                println("[ModeloDiarioOnnx] No se encontró el artefacto en '$ubicacion'. Se usará respaldo.")
                return@lazy null
            }
            val env = OrtEnvironment.getEnvironment()
            env.createSession(ubicacion, OrtSession.SessionOptions())
        } catch (e: Exception) {
            println("[ModeloDiarioOnnx] No se pudo cargar el modelo ONNX diario: ${e.message}. Se usará respaldo.")
            null
        }
    }

    val disponible: Boolean get() = sesion != null

    /**
     * Ejecuta la inferencia real sobre el vector de 18 variables (orden = EsquemaEntradaDiaria.ORDEN).
     * Devuelve horas de niebla estimadas para el día objetivo, o null si el modelo no está disponible
     * (el llamador debe usar un respaldo — nunca lanzar una excepción hacia el usuario, RNF-10).
     */
    fun estimarHorasNiebla(variables: Map<String, Double>): Double? {
        val session = sesion ?: return null
        try {
            val datos = FloatArray(EsquemaEntradaDiaria.ORDEN.size) { i ->
                (variables[EsquemaEntradaDiaria.ORDEN[i]] ?: return null).toFloat()
            }
            val env = OrtEnvironment.getEnvironment() // entorno compartido del proceso: no se cierra aquí
            OnnxTensor.createTensor(env, FloatBuffer.wrap(datos), longArrayOf(1, datos.size.toLong())).use { tensor ->
                val nombreEntrada = session.inputNames.iterator().next()
                session.run(mapOf(nombreEntrada to tensor)).use { salida ->
                    @Suppress("UNCHECKED_CAST")
                    val arr = (salida[0].value as Array<FloatArray>)[0]
                    return Math.max(0.0, arr[0].toDouble())
                }
            }
        } catch (e: Exception) {
            println("[ModeloDiarioOnnx] Error durante la inferencia: ${e.message}. Se usará respaldo.")
            return null
        }
    }
}
