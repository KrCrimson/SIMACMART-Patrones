/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/AlmacenModeloAdapter.kt
 * Capa / módulo ....: Infraestructura / Adaptadores · Módulo de Predicción (Diagrama 3)
 * Función ..........: Consulta la tabla modelos_ml y metadatos del artefacto ONNX vigente
 * Requerimientos ...: RF-10
 * Calidad (RNF) ....: RNF-10 (Tolerancia a fallos)
 * Casos de uso .....: UC-10 Consumir el modelo de predicción
 * Reglas de negocio : RN-06 (Modelo preentrenado versionado)
 * Patrones .........: Adapter (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-10) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

import pe.edu.upt.simacmart.prediccion.application.port.outbound.ObtenerModeloActivo
import pe.edu.upt.simacmart.prediccion.domain.model.ModeloVersionado
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig

class AlmacenModeloAdapter : ObtenerModeloActivo {

    override fun obtener(): ModeloVersionado {
        var version = "v1.4-pachia"
        val formato = "ONNX"
        val ubicacion = System.getenv("ML_ONNX_PATH") ?: "models/atrapanieblas_rf.onnx"
        val hash = "sha256:simacmart-active"

        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                val sql = "SELECT version, algoritmo FROM modelos_ml WHERE activo = ? LIMIT 1"
                conn.prepareStatement(sql).use { pstmt ->
                    DatabaseConfig.setBoolean(pstmt, 1, true, conn)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        version = rs.getString("version") ?: version
                    }
                }
            }
        } catch (e: Exception) {
            println("[AlmacenModeloAdapter] Uso de metadatos locales: ${e.message}")
        }

        return ModeloVersionado(
            version = version,
            formato = formato,
            ubicacion = ubicacion,
            hash = hash,
            versionEsquemaEntrada = "v1"
        )
    }
}
