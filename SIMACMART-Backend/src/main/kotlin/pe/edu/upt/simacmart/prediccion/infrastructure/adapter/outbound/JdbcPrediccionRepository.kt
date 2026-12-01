/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/JdbcPrediccionRepository.kt
 * Capa / módulo ....: Infraestructura / Persistencia · Módulo de Predicción (Diagrama 3)
 * Función ..........: Adaptador JDBC directo sobre la tabla predicciones (PostgreSQL/Neon y SQLite)
 * Requerimientos ...: RF-11, RF-12
 * Calidad (RNF) ....: RNF-02 (Integridad), RNF-09 (Portabilidad)
 * Casos de uso .....: UC-11 Generar estimación del próximo mes, UC-12 Comparar estimación contra lo real
 * Reglas de negocio : RN-05 (Predicción y evaluación)
 * Patrones .........: Adapter (GoF), Repository
 * Documento ........: Informe SRS SIMACMART (Sección 5.3.4) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

import pe.edu.upt.simacmart.prediccion.application.port.outbound.PrediccionRepository
import pe.edu.upt.simacmart.prediccion.domain.model.PrediccionMensual
import pe.edu.upt.simacmart.shared.infrastructure.db.DataSource
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import pe.edu.upt.simacmart.shared.infrastructure.db.ResilienteDataSource
import java.math.BigDecimal
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneOffset

class JdbcPrediccionRepository(
    private val dataSource: DataSource = ResilienteDataSource
) : PrediccionRepository {

    override fun guardar(prediccion: PrediccionMensual) {
        val sql = """
            INSERT INTO predicciones (id_unidad, fecha_inicio, litros_estimados, confianza_pct, estrategia, modelo_version, mes_objetivo, generado_en)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        """.trimIndent()
        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, prediccion.unidadId.toIntOrNull() ?: 1)
                    DatabaseConfig.setTimestamp(pstmt, 2, prediccion.mesObjetivo.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC), conn)
                    pstmt.setBigDecimal(3, prediccion.litrosEstimados)
                    pstmt.setDouble(4, if (prediccion.metodo == "MODELO_ML") 92.4 else 75.0)
                    pstmt.setString(5, prediccion.metodo)
                    pstmt.setString(6, prediccion.versionModelo)
                    pstmt.setString(7, prediccion.mesObjetivo.toString())
                    DatabaseConfig.setTimestamp(pstmt, 8, prediccion.fechaGeneracion, conn)
                    pstmt.executeUpdate()
                }
            }
        } catch (e: Exception) {
            println("[JdbcPrediccionRepo] Error al guardar prediccion: ${e.message}")
        }
    }

    override fun consultar(unidadId: String, mesObjetivo: YearMonth): PrediccionMensual? {
        val sql = """
            SELECT id_prediccion, id_unidad, mes_objetivo, litros_estimados, estrategia, modelo_version, generado_en
            FROM predicciones
            WHERE id_unidad = ? AND mes_objetivo = ?
            ORDER BY generado_en DESC
            LIMIT 1
        """.trimIndent()
        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, unidadId.toIntOrNull() ?: 1)
                    pstmt.setString(2, mesObjetivo.toString())
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        return PrediccionMensual(
                            id = rs.getInt("id_prediccion").toString(),
                            unidadId = rs.getInt("id_unidad").toString(),
                            mesObjetivo = YearMonth.parse(rs.getString("mes_objetivo") ?: mesObjetivo.toString()),
                            litrosEstimados = BigDecimal.valueOf(rs.getDouble("litros_estimados")),
                            metodo = rs.getString("estrategia") ?: "MODELO_ML",
                            versionModelo = rs.getString("modelo_version") ?: "v1.0",
                            fechaGeneracion = DatabaseConfig.getInstant(rs, "generado_en") ?: Instant.now()
                        )
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcPrediccionRepo] Error al consultar prediccion: ${e.message}")
        }
        return null
    }
}
