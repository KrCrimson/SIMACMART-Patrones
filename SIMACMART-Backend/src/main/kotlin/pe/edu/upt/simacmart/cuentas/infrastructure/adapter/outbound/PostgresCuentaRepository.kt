/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/cuentas/infrastructure/adapter/outbound/PostgresCuentaRepository.kt
 * Capa / módulo ....: Infraestructura / Persistencia · Módulo de Cuentas (Adaptador JDBC)
 * Función ..........: Implementación JDBC directa sobre la tabla cuentas compatible con PostgreSQL (Neon) y SQLite
 * Requerimientos ...: RF-13, RF-14, RF-17
 * Calidad (RNF) ....: RNF-05 (Seguridad - almacenamiento), RNF-09 (Portabilidad)
 * Casos de uso .....: UC-13, UC-14, UC-17
 * Reglas de negocio : RN-07 (Cuentas de administrador)
 * Patrones .........: Adapter (GoF), Repository
 * Documento ........: Informe SRS SIMACMART (Sección 5.3.4)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas.infrastructure.adapter.outbound

import pe.edu.upt.simacmart.cuentas.application.port.outbound.CuentaRepositoryPort
import pe.edu.upt.simacmart.cuentas.domain.model.Cuenta
import pe.edu.upt.simacmart.cuentas.domain.model.Rol
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import java.sql.Statement
import java.time.Instant

class PostgresCuentaRepository : CuentaRepositoryPort {

    override fun buscarPorUsuario(usuario: String): Cuenta? {
        val sql = """
            SELECT id_cuenta, usuario, nombre_completo, correo, password_hash, rol, activo, creado_en
            FROM cuentas
            WHERE LOWER(usuario) = LOWER(?) OR LOWER(correo) = LOWER(?)
            LIMIT 1
        """.trimIndent()
        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setString(1, usuario)
                    pstmt.setString(2, usuario)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        return Cuenta(
                            idCuenta = rs.getInt("id_cuenta"),
                            usuario = rs.getString("usuario"),
                            nombreCompleto = rs.getString("nombre_completo"),
                            correo = rs.getString("correo") ?: "",
                            passwordHash = rs.getString("password_hash"),
                            rol = Rol.valueOf(rs.getString("rol").uppercase()),
                            activo = rs.getBoolean("activo"),
                            creadoEn = DatabaseConfig.getInstant(rs, "creado_en") ?: Instant.now()
                        )
                    }
                }
            }
        } catch (e: Exception) {
            println("[CuentasRepo] Error al buscar usuario $usuario: ${e.message}")
        }
        return null
    }

    override fun buscarPorId(idCuenta: Int): Cuenta? {
        val sql = """
            SELECT id_cuenta, usuario, nombre_completo, correo, password_hash, rol, activo, creado_en
            FROM cuentas
            WHERE id_cuenta = ?
            LIMIT 1
        """.trimIndent()
        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, idCuenta)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        return mapearCuenta(rs)
                    }
                }
            }
        } catch (e: Exception) {
            println("[CuentasRepo] Error al buscar cuenta #$idCuenta: ${e.message}")
        }
        return null
    }

    override fun listarTodas(): List<Cuenta> {
        val sql = """
            SELECT id_cuenta, usuario, nombre_completo, correo, password_hash, rol, activo, creado_en
            FROM cuentas
            ORDER BY id_cuenta ASC
        """.trimIndent()
        val lista = mutableListOf<Cuenta>()
        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                conn.createStatement().use { stmt ->
                    val rs = stmt.executeQuery(sql)
                    while (rs.next()) {
                        lista.add(mapearCuenta(rs))
                    }
                }
            }
        } catch (e: Exception) {
            println("[CuentasRepo] Error al listar cuentas: ${e.message}")
        }
        return lista
    }

    override fun guardar(cuenta: Cuenta): Int {
        val sql = "INSERT INTO cuentas (usuario, nombre_completo, correo, password_hash, rol, activo) VALUES (?, ?, ?, ?, ?, ?)"
        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { pstmt ->
                    pstmt.setString(1, cuenta.usuario)
                    pstmt.setString(2, cuenta.nombreCompleto)
                    pstmt.setString(3, cuenta.correo)
                    pstmt.setString(4, cuenta.passwordHash)
                    pstmt.setString(5, cuenta.rol.name)
                    DatabaseConfig.setBoolean(pstmt, 6, cuenta.activo, conn)
                    pstmt.executeUpdate()
                    val rs = pstmt.generatedKeys
                    if (rs.next()) return rs.getInt(1)
                }
            }
        } catch (e: Exception) {
            println("[CuentasRepo] Error al guardar usuario ${cuenta.usuario}: ${e.message}")
        }
        return 0
    }

    override fun actualizar(cuenta: Cuenta): Boolean {
        val sql = """
            UPDATE cuentas
            SET usuario = ?, nombre_completo = ?, correo = ?, password_hash = ?, rol = ?, activo = ?
            WHERE id_cuenta = ?
        """.trimIndent()
        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setString(1, cuenta.usuario)
                    pstmt.setString(2, cuenta.nombreCompleto)
                    pstmt.setString(3, cuenta.correo)
                    pstmt.setString(4, cuenta.passwordHash)
                    pstmt.setString(5, cuenta.rol.name)
                    DatabaseConfig.setBoolean(pstmt, 6, cuenta.activo, conn)
                    pstmt.setInt(7, cuenta.idCuenta)
                    return pstmt.executeUpdate() > 0
                }
            }
        } catch (e: Exception) {
            println("[CuentasRepo] Error al actualizar cuenta #${cuenta.idCuenta}: ${e.message}")
        }
        return false
    }

    private fun mapearCuenta(rs: java.sql.ResultSet): Cuenta {
        return Cuenta(
            idCuenta = rs.getInt("id_cuenta"),
            usuario = rs.getString("usuario"),
            nombreCompleto = rs.getString("nombre_completo"),
            correo = rs.getString("correo") ?: "",
            passwordHash = rs.getString("password_hash"),
            rol = Rol.valueOf(rs.getString("rol").uppercase()),
            activo = rs.getBoolean("activo"),
            creadoEn = DatabaseConfig.getInstant(rs, "creado_en") ?: Instant.now()
        )
    }
}
