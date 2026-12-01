/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/captacion/infrastructure/adapter/outbound/CaptacionRepositoryAdapter.kt
 * Capa / módulo ....: Infraestructura · Módulo de Captación (Adaptador JDBC)
 * Función ..........: Implementación JDBC directa sobre captacion_agua, eventos y lecturas_balanza con soporte de conexión compartida de UnitOfWork
 * Requerimientos ...: RF-03, RF-05
 * Calidad (RNF) ....: RNF-02 (Integridad), RNF-09 (Portabilidad PostgreSQL/SQLite)
 * Casos de uso .....: UC-03 Guardar los datos recolectados, UC-05 Calcular el agua captada del día
 * Reglas de negocio : RN-02 (Vaciado de la tina)
 * Patrones .........: Adapter (GoF), Repository
 * Documento ........: Informe SRS SIMACMART (Sección 5.3.4) / FD04 - Diagrama 2
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.captacion.infrastructure.adapter.outbound

import pe.edu.upt.simacmart.captacion.application.port.outbound.CaptacionRepositoryPort
import pe.edu.upt.simacmart.captacion.domain.model.CaptacionPeriodo
import pe.edu.upt.simacmart.captacion.domain.model.EventoVaciado
import pe.edu.upt.simacmart.captacion.domain.model.TipoPeriodo
import pe.edu.upt.simacmart.shared.infrastructure.db.DataSource
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import pe.edu.upt.simacmart.shared.infrastructure.db.ResilienteDataSource
import java.math.BigDecimal
import java.math.RoundingMode
import java.sql.Connection
import java.sql.Statement
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Adaptador PostgreSQL / SQLite real para Captación (`«Adapter» JdbcCaptacionRepository` - Diagrama 2).
 * Soporta tanto conexión transaccional compartida (creada por `JdbcUnitOfWork`) como `DataSource`.
 */
open class JdbcCaptacionRepository private constructor(
    private val dataSource: DataSource?,
    private val conexionCompartida: Connection?,
    private val zona: ZoneId = ZoneId.of("America/Lima")
) : CaptacionRepositoryPort {

    constructor(
        dataSource: DataSource = ResilienteDataSource,
        zona: ZoneId = ZoneId.of("America/Lima")
    ) : this(dataSource = dataSource, conexionCompartida = null, zona = zona)

    /** Constructor alineado al Diagrama 2 (`+JdbcCaptacionRepository(conexion: Connection)`). */
    constructor(
        conexion: Connection,
        zona: ZoneId = ZoneId.of("America/Lima")
    ) : this(dataSource = null, conexionCompartida = conexion, zona = zona)

    private inline fun <T> conConexion(bloque: (Connection) -> T): T {
        val compartida = conexionCompartida
        if (compartida != null) {
            // No cerrar: el ciclo de vida pertenece a JdbcUnitOfWork
            return bloque(compartida)
        }
        return dataSource!!.getConnection().use { conn -> bloque(conn) }
    }

    override fun guardarOActualizar(periodos: List<CaptacionPeriodo>) {
        for (p in periodos) {
            guardarCaptacion(p)
        }
    }

    override fun guardarOActualizar(captacion: CaptacionPeriodo) {
        guardarCaptacion(captacion)
    }

    override fun consultar(unidadId: String, periodo: String): CaptacionPeriodo? {
        val uid = unidadId.toIntOrNull() ?: 1
        val sql = """
            SELECT id_captacion, id_unidad, tipo_periodo, inicio_periodo, litros_captados, calculado_en
            FROM captacion_agua
            WHERE id_unidad = ?
            ORDER BY inicio_periodo DESC
            LIMIT 1
        """.trimIndent()
        try {
            return conConexion { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, uid)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        val inicio = DatabaseConfig.getInstant(rs, "inicio_periodo") ?: Instant.now()
                        val tipo = try { TipoPeriodo.valueOf(rs.getString("tipo_periodo")) } catch (_: Exception) { TipoPeriodo.HORA }
                        CaptacionPeriodo(
                            idCaptacion = rs.getInt("id_captacion"),
                            unidadId = rs.getInt("id_unidad").toString(),
                            inicio = inicio,
                            fin = inicio.plusSeconds(3600),
                            litrosCaptados = BigDecimal.valueOf(rs.getDouble("litros_captados")).setScale(2, RoundingMode.HALF_UP),
                            fechaCalculo = DatabaseConfig.getInstant(rs, "calculado_en") ?: Instant.now(),
                            tipoPeriodo = tipo
                        )
                    } else null
                }
            }
        } catch (e: Exception) {
            println("[JdbcCaptacionRepo] Error consultar: ${e.message}")
        }
        return null
    }

    override fun guardarCaptacion(captacion: CaptacionPeriodo): Int {
        val inicioNormalizado = when (captacion.tipoPeriodo) {
            TipoPeriodo.HORA -> captacion.inicio.truncatedTo(ChronoUnit.HOURS)
            TipoPeriodo.DIA -> captacion.inicio.atZone(zona).toLocalDate().atStartOfDay(zona).toInstant()
            TipoPeriodo.MES -> captacion.inicio.atZone(zona).withDayOfMonth(1).toLocalDate().atStartOfDay(zona).toInstant()
        }

        val sql = """
            INSERT INTO captacion_agua (id_unidad, inicio_periodo, tipo_periodo, litros_captados, calculado_en)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (id_unidad, inicio_periodo, tipo_periodo)
            DO UPDATE SET
                litros_captados = captacion_agua.litros_captados + EXCLUDED.litros_captados,
                calculado_en = EXCLUDED.calculado_en
        """.trimIndent()

        try {
            return conConexion { conn ->
                conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { pstmt ->
                    pstmt.setInt(1, captacion.idUnidad)
                    DatabaseConfig.setTimestamp(pstmt, 2, inicioNormalizado, conn)
                    pstmt.setString(3, captacion.tipoPeriodo.name)
                    pstmt.setBigDecimal(4, captacion.litrosCaptados)
                    DatabaseConfig.setTimestamp(pstmt, 5, Instant.now(), conn)
                    pstmt.executeUpdate()
                    val rs = pstmt.generatedKeys
                    if (rs.next()) rs.getInt(1) else 0
                }
            }
        } catch (e: Exception) {
            println("[JdbcCaptacionRepo] Error al guardar captacion: ${e.message}")
        }
        return 0
    }

    override fun registrarVaciado(vaciado: EventoVaciado): Int {
        val sql = """
            INSERT INTO eventos (id_unidad, tipo, fecha_hora, peso_antes_kg, peso_despues_kg, volumen_litros, descripcion)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """.trimIndent()
        try {
            return conConexion { conn ->
                conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { pstmt ->
                    pstmt.setInt(1, vaciado.idUnidad)
                    pstmt.setString(2, vaciado.tipo)
                    DatabaseConfig.setTimestamp(pstmt, 3, vaciado.fechaHora, conn)
                    pstmt.setBigDecimal(4, vaciado.pesoAntesKg)
                    pstmt.setBigDecimal(5, vaciado.pesoDespuesKg)
                    pstmt.setBigDecimal(6, vaciado.volumenLitros)
                    pstmt.setString(7, vaciado.descripcion)
                    pstmt.executeUpdate()
                    val rs = pstmt.generatedKeys
                    if (rs.next()) rs.getInt(1) else 0
                }
            }
        } catch (e: Exception) {
            println("[JdbcCaptacionRepo] Error al registrar vaciado: ${e.message}")
        }
        return 0
    }

    override fun sumarLitrosDia(unidadId: Int): BigDecimal {
        val inicioHoy = LocalDate.now(zona).atStartOfDay(zona).toInstant()
        val sql = """
            SELECT COALESCE(SUM(litros_captados), 0.0) AS total
            FROM captacion_agua
            WHERE id_unidad = ? AND inicio_periodo >= ?
        """.trimIndent()
        try {
            return conConexion { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, unidadId)
                    DatabaseConfig.setTimestamp(pstmt, 2, inicioHoy, conn)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        BigDecimal.valueOf(rs.getDouble("total")).setScale(2, RoundingMode.HALF_UP)
                    } else BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                }
            }
        } catch (e: Exception) {
            println("[JdbcCaptacionRepo] Error al sumar litros del dia: ${e.message}")
        }
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
    }

    override fun obtenerUltimoPesoRegistrado(unidadId: Int): BigDecimal? {
        val sql = """
            SELECT peso_kg
            FROM lecturas_balanza
            WHERE id_unidad = ? AND valida = ?
            ORDER BY fecha_hora DESC, id_lectura DESC
            LIMIT 1
        """.trimIndent()
        try {
            return conConexion { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, unidadId)
                    DatabaseConfig.setBoolean(pstmt, 2, true, conn)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        BigDecimal.valueOf(rs.getDouble("peso_kg")).setScale(3, RoundingMode.HALF_UP)
                    } else null
                }
            }
        } catch (e: Exception) {
            println("[JdbcCaptacionRepo] Error al obtener ultimo peso: ${e.message}")
        }
        return null
    }

    override fun listarVaciados(unidadId: Int, limite: Int): List<EventoVaciado> {
        val lista = mutableListOf<EventoVaciado>()
        val sql = """
            SELECT id_evento, id_unidad, tipo, fecha_hora, peso_antes_kg, peso_despues_kg, volumen_litros, descripcion
            FROM eventos
            WHERE id_unidad = ? AND tipo = 'vaciado'
            ORDER BY fecha_hora DESC, id_evento DESC
            LIMIT ?
        """.trimIndent()
        try {
            conConexion { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, unidadId)
                    pstmt.setInt(2, limite)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        lista.add(
                            EventoVaciado(
                                idEvento = rs.getInt("id_evento"),
                                idUnidad = rs.getInt("id_unidad"),
                                tipo = rs.getString("tipo") ?: "vaciado",
                                fechaHora = DatabaseConfig.getInstant(rs, "fecha_hora") ?: Instant.now(),
                                pesoAntesKg = BigDecimal.valueOf(rs.getDouble("peso_antes_kg")).setScale(3, RoundingMode.HALF_UP),
                                pesoDespuesKg = BigDecimal.valueOf(rs.getDouble("peso_despues_kg")).setScale(3, RoundingMode.HALF_UP),
                                volumenLitros = BigDecimal.valueOf(rs.getDouble("volumen_litros")).setScale(2, RoundingMode.HALF_UP),
                                descripcion = rs.getString("descripcion")
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcCaptacionRepo] Error al listar vaciados: ${e.message}")
        }
        return lista
    }
}

typealias CaptacionRepositoryAdapter = JdbcCaptacionRepository
