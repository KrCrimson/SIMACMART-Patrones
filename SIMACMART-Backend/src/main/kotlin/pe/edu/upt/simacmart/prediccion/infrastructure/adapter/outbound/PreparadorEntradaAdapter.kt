/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/PreparadorEntradaAdapter.kt
 * Capa / módulo ....: Infraestructura / Adaptadores · Módulo de Predicción (Diagrama 3)
 * Función ..........: Arma EntradaPrediccion consultando captacion_agua, lecturas_estacion y pronóstico Open-Meteo
 * Requerimientos ...: RF-11
 * Calidad (RNF) ....: RNF-03 (Fidelidad)
 * Casos de uso .....: UC-11 Generar la estimación del próximo mes
 * Reglas de negocio : RN-03 (Solo lecturas válidas), RN-05 (Predicción)
 * Patrones .........: Adapter (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-11) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

import pe.edu.upt.simacmart.prediccion.application.port.outbound.PrepararEntradaPrediccion
import pe.edu.upt.simacmart.prediccion.domain.model.EntradaPrediccion
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.YearMonth

class PreparadorEntradaAdapter : PrepararEntradaPrediccion {

    override fun obtener(unidadId: String, mesObjetivo: YearMonth): EntradaPrediccion {
        val uid = unidadId.toIntOrNull() ?: 1
        val vars = mutableMapOf<String, BigDecimal>()
        val historico = mutableListOf<BigDecimal>()

        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                // Consulta histórico real reciente en `captacion_agua`
                val sqlHist = "SELECT litros_captados FROM captacion_agua WHERE id_unidad = ? ORDER BY inicio_periodo DESC LIMIT 12"
                conn.prepareStatement(sqlHist).use { pstmt ->
                    pstmt.setInt(1, uid)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        historico.add(BigDecimal.valueOf(rs.getDouble(1)).setScale(2, RoundingMode.HALF_UP))
                    }
                }

                // Variables climáticas promedio reales desde `lecturas_estacion`
                val sqlClima = """
                    SELECT AVG(humedad_pct), AVG(temperatura_c), AVG(viento_ms)
                    FROM lecturas_estacion
                    WHERE id_unidad = ? AND valida = ?
                """.trimIndent()
                conn.prepareStatement(sqlClima).use { pstmt ->
                    pstmt.setInt(1, uid)
                    DatabaseConfig.setBoolean(pstmt, 2, true, conn)
                    val rs = pstmt.executeQuery()
                    if (rs.next() && rs.getObject(1) != null) {
                        vars["humedadRelativa"] = BigDecimal.valueOf(rs.getDouble(1)).setScale(2, RoundingMode.HALF_UP)
                        vars["temperatura"] = BigDecimal.valueOf(rs.getDouble(2)).setScale(2, RoundingMode.HALF_UP)
                        vars["velocidadViento"] = BigDecimal.valueOf(rs.getDouble(3)).setScale(2, RoundingMode.HALF_UP)
                    }
                }
            }
        } catch (e: Exception) {
            println("[PreparadorEntradaAdapter] Nota en consulta DB: ${e.message}")
        }

        // Si aún no hay lecturas locales, usar pronóstico real de Open-Meteo
        if (vars.isEmpty()) {
            val pron = OpenMeteoClient.obtenerPronostico7Dias(uid, -17.8942, -70.1523)
            if (pron.isNotEmpty()) {
                vars["humedadRelativa"] = BigDecimal.valueOf(pron.map { it.humedadMediaPct }.average()).setScale(2, RoundingMode.HALF_UP)
                vars["temperatura"] = BigDecimal.valueOf(pron.map { it.tempMediaC }.average()).setScale(2, RoundingMode.HALF_UP)
                vars["velocidadViento"] = BigDecimal.valueOf(pron.map { it.vientoMs }.average()).setScale(2, RoundingMode.HALF_UP)
            }
        }

        return EntradaPrediccion(
            unidadId = unidadId,
            mesObjetivo = mesObjetivo,
            fechaCorteDatos = Instant.now(),
            variables = vars,
            historicoMensual = historico
        )
    }
}
