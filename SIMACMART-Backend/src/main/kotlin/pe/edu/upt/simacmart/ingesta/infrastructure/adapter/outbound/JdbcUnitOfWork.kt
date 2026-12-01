/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/infrastructure/adapter/outbound/JdbcUnitOfWork.kt
 * Capa / módulo ....: Infraestructura / Persistencia · Módulo de Ingesta (Unit of Work y Repositorios JDBC)
 * Función ..........: JdbcUnitOfWork (conexión compartida transaccional), JdbcLecturaRepository, JdbcDispositivoRepository y VerificarDispositivoAdapter (BCrypt)
 * Requerimientos ...: RF-01, RF-02, RF-03, RF-04, RF-05
 * Calidad (RNF) ....: RNF-01 (Sin pérdida de datos), RNF-02 (Integridad), RNF-04 (Rechazo no autorizados), RNF-05 (Claves cifradas)
 * Casos de uso .....: UC-01, UC-02, UC-03, UC-04, UC-05
 * Reglas de negocio : RN-03 (Lecturas inválidas), RN-04 (Idempotencia ON CONFLICT DO NOTHING)
 * Patrones .........: Unit of Work, Repository, Adapter (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 4.2, 4.3 y 5.3.4) / FD04 - Diagramas 1 y 2
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.infrastructure.adapter.outbound

import org.mindrot.jbcrypt.BCrypt
import pe.edu.upt.simacmart.captacion.infrastructure.adapter.outbound.JdbcCaptacionRepository
import pe.edu.upt.simacmart.ingesta.application.port.outbound.*
import pe.edu.upt.simacmart.ingesta.domain.model.Lectura
import pe.edu.upt.simacmart.shared.infrastructure.db.DataSource
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import java.math.BigDecimal
import java.sql.Connection
import java.sql.Types
import java.time.Instant

/**
 * `«Adapter» JdbcUnitOfWork` (Diagrama 2):
 * Adquiere una conexión del DataSource, inicia la transacción, instancia los 3 repositorios
 * compartiendo la misma conexión dentro de `Repositorios`, ejecuta `OperacionTransaccional<T>`
 * y hace commit o rollback atómico.
 */
class JdbcUnitOfWork(
    private val dataSource: DataSource
) : UnitOfWork {

    override fun <T> ejecutar(operacion: OperacionTransaccional<T>): T {
        val conexion = dataSource.getConnection()
        val originalAutoCommit = conexion.autoCommit
        try {
            iniciarTransaccion(conexion)
            val repos = Repositorios(
                lecturas = JdbcLecturaRepository(conexion),
                dispositivos = JdbcDispositivoRepository(conexion),
                captaciones = JdbcCaptacionRepository(conexion)
            )
            val resultado = operacion.ejecutar(repos)
            commit(conexion)
            return resultado
        } catch (e: Exception) {
            rollback(conexion)
            throw e
        } finally {
            try {
                conexion.autoCommit = originalAutoCommit
                conexion.close()
            } catch (closeEx: Exception) {
                println("[JdbcUnitOfWork] Error cerrando conexion: ${closeEx.message}")
            }
        }
    }

    private fun iniciarTransaccion(conexion: Connection) {
        conexion.autoCommit = false
    }

    private fun commit(conexion: Connection) {
        conexion.commit()
    }

    private fun rollback(conexion: Connection) {
        try {
            conexion.rollback()
        } catch (rbEx: Exception) {
            println("[JdbcUnitOfWork] Error en rollback: ${rbEx.message}")
        }
    }
}

/**
 * `«Adapter» JdbcLecturaRepository` (Diagrama 2):
 * Opera sobre la conexión compartida del Unit of Work.
 */
class JdbcLecturaRepository(
    private val conexion: Connection
) : LecturaRepository {

    override fun guardarSiNoExiste(lectura: Lectura): Boolean {
        val dispId = lectura.dispositivoId.toIntOrNull()
            ?: throw IllegalArgumentException("dispositivoId invalido: ${lectura.dispositivoId}")

        // 1. Inserción idempotente en tabla unificada `lecturas`
        val sqlInsert = """
            INSERT INTO lecturas (id_dispositivo, clave_origen, secuencia, fecha_medicion, fecha_recepcion, es_valida, motivos_invalidez)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (id_dispositivo, clave_origen) DO NOTHING
        """.trimIndent()

        val filasAfectadas = conexion.prepareStatement(sqlInsert).use { pstmt ->
            pstmt.setInt(1, dispId)
            pstmt.setString(2, lectura.claveOrigen)
            if (lectura.secuencia != null) pstmt.setLong(3, lectura.secuencia) else pstmt.setNull(3, Types.BIGINT)
            DatabaseConfig.setTimestamp(pstmt, 4, lectura.fechaMedicion, conexion)
            DatabaseConfig.setTimestamp(pstmt, 5, lectura.fechaRecepcion, conexion)
            DatabaseConfig.setBoolean(pstmt, 6, lectura.esValida(), conexion)
            pstmt.setString(7, lectura.motivosInvalidez.joinToString("; "))
            pstmt.executeUpdate()
        }

        if (filasAfectadas == 0) {
            verificarColisionDuplicado(dispId, lectura)
            return false
        }

        // 2. Resolver unidad real del dispositivo dentro de la misma transacción
        val unidadId = resolverUnidad(dispId)
        val sincronizado = DatabaseConfig.esPostgres(conexion)

        // 3. Persistir mediciones reales en tabla específica (`lecturas_balanza` y/o `lecturas_estacion`)
        val pesoKg = lectura.mediciones["pesoKg"]
        if (pesoKg != null) {
            val bateriaV = lectura.mediciones["bateriaV"]
            val seq = lectura.secuencia ?: lectura.fechaMedicion.toEpochMilli()
            val sqlBalanza = """
                INSERT INTO lecturas_balanza (id_dispositivo, id_unidad, secuencia, fecha_hora, peso_kg, bateria_v, valida, calculada, recibido_en, sincronizado)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id_dispositivo, secuencia) DO NOTHING
            """.trimIndent()
            conexion.prepareStatement(sqlBalanza).use { pstmt ->
                pstmt.setInt(1, dispId)
                pstmt.setInt(2, unidadId)
                pstmt.setLong(3, seq)
                DatabaseConfig.setTimestamp(pstmt, 4, lectura.fechaMedicion, conexion)
                pstmt.setBigDecimal(5, pesoKg)
                if (bateriaV != null) pstmt.setBigDecimal(6, bateriaV) else pstmt.setNull(6, Types.DECIMAL)
                DatabaseConfig.setBoolean(pstmt, 7, lectura.esValida(), conexion)
                DatabaseConfig.setBoolean(pstmt, 8, false, conexion)
                DatabaseConfig.setTimestamp(pstmt, 9, lectura.fechaRecepcion, conexion)
                DatabaseConfig.setBoolean(pstmt, 10, sincronizado, conexion)
                pstmt.executeUpdate()
            }
        }

        val tieneClima = lectura.mediciones.keys.any {
            it == "temperaturaC" || it == "humedadPct" || it == "vientoMs" || it == "radiacionWm2" || it == "lluviaMm"
        }
        if (tieneClima) {
            val sqlEstacion = """
                INSERT INTO lecturas_estacion (
                    id_dispositivo, id_unidad, fecha_hora,
                    temperatura_c, humedad_pct, viento_ms, radiacion_wm2, lluvia_mm,
                    valida, recibido_en, sincronizado
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
            conexion.prepareStatement(sqlEstacion).use { pstmt ->
                pstmt.setInt(1, dispId)
                pstmt.setInt(2, unidadId)
                DatabaseConfig.setTimestamp(pstmt, 3, lectura.fechaMedicion, conexion)
                setNullableDecimal(pstmt, 4, lectura.mediciones["temperaturaC"])
                setNullableDecimal(pstmt, 5, lectura.mediciones["humedadPct"])
                setNullableDecimal(pstmt, 6, lectura.mediciones["vientoMs"])
                setNullableDecimal(pstmt, 7, lectura.mediciones["radiacionWm2"])
                setNullableDecimal(pstmt, 8, lectura.mediciones["lluviaMm"])
                DatabaseConfig.setBoolean(pstmt, 9, lectura.esValida(), conexion)
                DatabaseConfig.setTimestamp(pstmt, 10, lectura.fechaRecepcion, conexion)
                DatabaseConfig.setBoolean(pstmt, 11, sincronizado, conexion)
                pstmt.executeUpdate()
            }
        }

        return true
    }

    override fun insertarSiNueva(lectura: Lectura): Boolean = guardarSiNoExiste(lectura)

    /**
     * Obtiene las lecturas válidas de balanza pendientes de cálculo hidrológico (`calculada = FALSE`).
     */
    override fun pendientesCalculo(limite: Int): List<Lectura> {
        val lista = mutableListOf<Lectura>()
        val sql = """
            SELECT id_lectura, id_dispositivo, id_unidad, secuencia, fecha_hora, peso_kg, recibido_en
            FROM lecturas_balanza
            WHERE valida = ? AND calculada = ?
            ORDER BY fecha_hora ASC, id_lectura ASC
            LIMIT ?
        """.trimIndent()
        conexion.prepareStatement(sql).use { pstmt ->
            DatabaseConfig.setBoolean(pstmt, 1, true, conexion)
            DatabaseConfig.setBoolean(pstmt, 2, false, conexion)
            pstmt.setInt(3, limite)
            val rs = pstmt.executeQuery()
            while (rs.next()) {
                val seq = rs.getLong("secuencia")
                val idUnidad = rs.getInt("id_unidad")
                lista.add(
                    Lectura(
                        dispositivoId = rs.getInt("id_dispositivo").toString(),
                        claveOrigen = "BAL-${rs.getLong("id_lectura")}",
                        secuencia = seq,
                        fechaMedicion = DatabaseConfig.getInstant(rs, "fecha_hora") ?: Instant.now(),
                        fechaRecepcion = DatabaseConfig.getInstant(rs, "recibido_en") ?: Instant.now(),
                        mediciones = mapOf(
                            "pesoKg" to BigDecimal.valueOf(rs.getDouble("peso_kg")),
                            "unidadId" to BigDecimal.valueOf(idUnidad.toLong())
                        )
                    )
                )
            }
        }
        return lista
    }

    /**
     * Obtiene la lectura válida inmediatamente anterior de la misma unidad para calcular incremento o vaciado.
     */
    override fun historialAfectado(lectura: Lectura): List<Lectura> {
        val unidadId = lectura.mediciones["unidadId"]?.toInt() ?: resolverUnidad(lectura.dispositivoId.toIntOrNull() ?: 1)
        val idActual = lectura.claveOrigen.removePrefix("BAL-").toLongOrNull() ?: Long.MAX_VALUE
        val sql = """
            SELECT id_lectura, id_dispositivo, id_unidad, secuencia, fecha_hora, peso_kg, recibido_en
            FROM lecturas_balanza
            WHERE id_unidad = ? AND valida = ? AND id_lectura < ?
            ORDER BY fecha_hora DESC, id_lectura DESC
            LIMIT 1
        """.trimIndent()
        val res = mutableListOf<Lectura>()
        conexion.prepareStatement(sql).use { pstmt ->
            pstmt.setInt(1, unidadId)
            DatabaseConfig.setBoolean(pstmt, 2, true, conexion)
            pstmt.setLong(3, idActual)
            val rs = pstmt.executeQuery()
            if (rs.next()) {
                res.add(
                    Lectura(
                        dispositivoId = rs.getInt("id_dispositivo").toString(),
                        claveOrigen = "BAL-${rs.getLong("id_lectura")}",
                        secuencia = rs.getLong("secuencia"),
                        fechaMedicion = DatabaseConfig.getInstant(rs, "fecha_hora") ?: Instant.now(),
                        fechaRecepcion = DatabaseConfig.getInstant(rs, "recibido_en") ?: Instant.now(),
                        mediciones = mapOf(
                            "pesoKg" to BigDecimal.valueOf(rs.getDouble("peso_kg")),
                            "unidadId" to BigDecimal.valueOf(rs.getInt("id_unidad").toLong())
                        )
                    )
                )
            }
        }
        return res
    }

    /**
     * Marca las lecturas ya procesadas como `calculada = TRUE` dentro de la misma transacción.
     */
    override fun marcarCalculadas(lecturas: List<Lectura>) {
        if (lecturas.isEmpty()) return
        val sql = "UPDATE lecturas_balanza SET calculada = ? WHERE id_lectura = ?"
        conexion.prepareStatement(sql).use { pstmt ->
            for (l in lecturas) {
                val idLectura = l.claveOrigen.removePrefix("BAL-").toLongOrNull() ?: continue
                DatabaseConfig.setBoolean(pstmt, 1, true, conexion)
                pstmt.setLong(2, idLectura)
                pstmt.addBatch()
            }
            pstmt.executeBatch()
        }
    }

    private fun setNullableDecimal(pstmt: java.sql.PreparedStatement, idx: Int, valor: BigDecimal?) {
        if (valor != null) pstmt.setBigDecimal(idx, valor) else pstmt.setNull(idx, Types.DECIMAL)
    }

    private fun resolverUnidad(dispId: Int): Int {
        val sql = "SELECT id_unidad FROM dispositivos WHERE id_dispositivo = ?"
        conexion.prepareStatement(sql).use { pstmt ->
            pstmt.setInt(1, dispId)
            val rs = pstmt.executeQuery()
            if (rs.next()) return rs.getInt("id_unidad")
        }
        return 1
    }

    private fun verificarColisionDuplicado(dispId: Int, lectura: Lectura) {
        val sqlCheck = "SELECT es_valida FROM lecturas WHERE id_dispositivo = ? AND clave_origen = ?"
        try {
            conexion.prepareStatement(sqlCheck).use { pstmt ->
                pstmt.setInt(1, dispId)
                pstmt.setString(2, lectura.claveOrigen)
                val rs = pstmt.executeQuery()
                if (rs.next()) {
                    val prevValida = rs.getBoolean(1)
                    if (prevValida != lectura.esValida()) {
                        println("[JdbcLecturaRepo] AVISO: Colisión de secuencia detectada para clave '${lectura.claveOrigen}' con contenido divergente.")
                    }
                }
            }
        } catch (_: Exception) {}
    }
}

/**
 * `«Adapter» JdbcDispositivoRepository` (Diagrama 2).
 */
class JdbcDispositivoRepository(
    private val conexion: Connection
) : DispositivoRepository {

    override fun registrarReporte(dispositivoId: String, fecha: Instant) {
        val dispId = dispositivoId.toIntOrNull() ?: return
        val sql = "UPDATE dispositivos SET ultimo_reporte = ? WHERE id_dispositivo = ?"
        conexion.prepareStatement(sql).use { pstmt ->
            DatabaseConfig.setTimestamp(pstmt, 1, fecha, conexion)
            pstmt.setInt(2, dispId)
            pstmt.executeUpdate()
        }
    }
}

/**
 * `«Adapter» VerificarDispositivoAdapter` (Diagrama 1): autentica dispositivos con BCrypt.
 */
class VerificarDispositivoAdapter(
    private val dataSource: DataSource
) : VerificarDispositivo {

    override fun autorizar(dispositivoExterno: String, credencial: String): String {
        val codigo = dispositivoExterno.trim()
        if (codigo.isBlank()) {
            throw IllegalArgumentException("El código del dispositivo no puede estar vacío.")
        }
        if (credencial.isBlank()) {
            throw IllegalArgumentException("La credencial (apiKey / PASSKEY) del dispositivo es obligatoria.")
        }

        val sql = "SELECT id_dispositivo, clave_hash, activo FROM dispositivos WHERE LOWER(codigo) = LOWER(?)"
        dataSource.getConnection().use { conn ->
            conn.prepareStatement(sql).use { pstmt ->
                pstmt.setString(1, codigo)
                val rs = pstmt.executeQuery()
                if (!rs.next()) {
                    throw IllegalArgumentException("Dispositivo '$codigo' no registrado en SIMACMART.")
                }

                val activo = rs.getBoolean("activo")
                if (!activo) {
                    throw IllegalStateException("Dispositivo '$codigo' suspendido temporalmente.")
                }

                val claveHash = rs.getString("clave_hash").orEmpty()
                val valida = try {
                    if (claveHash.startsWith("\$2a\$") || claveHash.startsWith("\$2b\$") || claveHash.startsWith("\$2y\$")) {
                        BCrypt.checkpw(credencial, claveHash)
                    } else {
                        claveHash.isNotBlank() && claveHash == credencial
                    }
                } catch (_: Exception) {
                    false
                }

                if (!valida) {
                    throw SecurityException("Credencial inválida para el dispositivo '$codigo'.")
                }

                return rs.getInt("id_dispositivo").toString()
            }
        }
    }

    override fun obtenerUnidadId(dispositivoId: String): Int {
        val dispId = dispositivoId.toIntOrNull() ?: return 1
        val sql = "SELECT id_unidad FROM dispositivos WHERE id_dispositivo = ?"
        return try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, dispId)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) rs.getInt("id_unidad") else 1
                }
            }
        } catch (_: Exception) {
            1
        }
    }
}
