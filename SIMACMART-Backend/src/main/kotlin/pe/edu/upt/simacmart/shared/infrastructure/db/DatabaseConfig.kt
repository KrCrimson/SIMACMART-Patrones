/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/shared/infrastructure/db/DatabaseConfig.kt
 * Capa / módulo ....: Shared / Infraestructura de Persistencia
 * Función ..........: Gestor JDBC directo para Neon PostgreSQL (con parseo URI + SSL) y respaldo local SQLite, más utilidades SQL portables
 * Requerimientos ...: RF-03
 * Calidad (RNF) ....: RNF-01 (Disponibilidad), RNF-02 (Integridad), RNF-09 (Portabilidad y costo cero en nube)
 * Casos de uso .....: UC-03 Guardar los datos recolectados
 * Reglas de negocio : Transversal (Persistencia)
 * Patrones .........: Singleton, Factory de Conexiones JDBC
 * Documento ........: Informe SRS SIMACMART (Sección 2.5 y Análisis de Tecnologías - Neon PostgreSQL)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.shared.infrastructure.db

import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

enum class TipoMotor {
    POSTGRESQL,
    SQLITE
}

data class ResolvedPostgresConfig(
    val jdbcUrl: String,
    val user: String,
    val password: String,
    val configured: Boolean
)

/**
 * Gestor Central de Conexiones a Base de Datos.
 * Soporta conexion nativa a Neon / PostgreSQL en la nube (Render/Cloud)
 * aceptando tanto formato `postgresql://user:pass@host/db?sslmode=require`
 * como `jdbc:postgresql://...`, y conmutacion opcional a SQLite local offline.
 */
object DatabaseConfig {
    var postgresUrl: String = System.getenv("DB_URL") ?: System.getenv("DATABASE_URL") ?: ""
    var postgresUser: String = System.getenv("DB_USER") ?: System.getenv("DATABASE_USER") ?: ""
    var postgresPass: String = System.getenv("DB_PASSWORD") ?: System.getenv("DATABASE_PASSWORD") ?: ""
    var sqlitePath: String = System.getenv("SQLITE_PATH") ?: "data/simacmart.db"
    var allowSqliteFallback: Boolean =
        (System.getenv("ALLOW_SQLITE_FALLBACK") ?: "true").equals("true", ignoreCase = true)

    @Volatile
    private var motorActivo: TipoMotor = TipoMotor.SQLITE

    @Volatile
    private var ultimoErrorPostgres: String? = null

    fun resolverPostgres(): ResolvedPostgresConfig {
        val raw = postgresUrl.trim()
        if (raw.isBlank()) {
            return ResolvedPostgresConfig("", "", "", false)
        }

        // Formato nativo Neon / Render / Supabase: postgresql://user:pass@host:port/db?sslmode=require
        if (raw.startsWith("postgres://", ignoreCase = true) || raw.startsWith("postgresql://", ignoreCase = true)) {
            val normalized = raw.replaceFirst(Regex("^postgres://", RegexOption.IGNORE_CASE), "postgresql://")
            val uri = URI(normalized)
            val userInfo = uri.rawUserInfo.orEmpty()
            val decodedUser = if (userInfo.contains(":")) {
                URLDecoder.decode(userInfo.substringBefore(":"), StandardCharsets.UTF_8)
            } else if (userInfo.isNotBlank()) {
                URLDecoder.decode(userInfo, StandardCharsets.UTF_8)
            } else ""

            val decodedPass = if (userInfo.contains(":")) {
                URLDecoder.decode(userInfo.substringAfter(":"), StandardCharsets.UTF_8)
            } else ""

            val host = uri.host ?: "localhost"
            val port = if (uri.port > 0) ":${uri.port}" else ""
            val path = uri.rawPath.orEmpty().ifBlank { "/neondb" }
            val query = asegurarSslEnNube(host, uri.rawQuery)

            val jdbcUrl = "jdbc:postgresql://$host$port$path" + (if (query.isNotBlank()) "?$query" else "")
            val user = postgresUser.ifBlank { decodedUser }
            val pass = postgresPass.ifBlank { decodedPass }
            return ResolvedPostgresConfig(jdbcUrl, user, pass, true)
        }

        // Formato JDBC directo: jdbc:postgresql://host:port/db?...
        val jdbcUrl = if (raw.startsWith("jdbc:postgresql://", ignoreCase = true)) {
            val sinPrefijo = raw.removePrefix("jdbc:")
            try {
                val uri = URI(sinPrefijo)
                val host = uri.host ?: "localhost"
                val query = asegurarSslEnNube(host, uri.rawQuery)
                val base = raw.substringBefore("?")
                if (query.isNotBlank()) "$base?$query" else base
            } catch (_: Exception) {
                raw
            }
        } else {
            raw
        }

        return ResolvedPostgresConfig(
            jdbcUrl = jdbcUrl,
            user = postgresUser.ifBlank { "postgres" },
            password = postgresPass,
            configured = true
        )
    }

    private fun asegurarSslEnNube(host: String, rawQuery: String?): String {
        val esLocal = host.equals("localhost", ignoreCase = true) ||
            host == "127.0.0.1" ||
            host.equals("postgres-db", ignoreCase = true)
        val q = rawQuery.orEmpty().trim()
        if (esLocal || q.contains("sslmode=", ignoreCase = true)) {
            return q
        }
        return if (q.isBlank()) "sslmode=require" else "$q&sslmode=require"
    }

    fun obtenerConexion(): Connection {
        val pg = resolverPostgres()
        if (pg.configured) {
            try {
                val conn = DriverManager.getConnection(pg.jdbcUrl, pg.user, pg.password)
                motorActivo = TipoMotor.POSTGRESQL
                ultimoErrorPostgres = null
                return conn
            } catch (e: Exception) {
                ultimoErrorPostgres = e.message
                if (!allowSqliteFallback) {
                    throw IllegalStateException("No se pudo conectar a PostgreSQL y ALLOW_SQLITE_FALLBACK=false: ${e.message}", e)
                }
                println("[DatabaseConfig] Fallback a SQLite local (PostgreSQL no disponible: ${e.message})")
            }
        }

        motorActivo = TipoMotor.SQLITE
        return obtenerConexionSqlite()
    }

    fun obtenerConexionSqlite(): Connection {
        val file = File(sqlitePath)
        file.parentFile?.mkdirs()
        val conn = DriverManager.getConnection("jdbc:sqlite:$sqlitePath")
        conn.createStatement().use { st ->
            st.execute("PRAGMA foreign_keys = ON")
            st.execute("PRAGMA busy_timeout = 5000")
        }
        return conn
    }

    fun obtenerConexionPostgres(): Connection {
        val pg = resolverPostgres()
        require(pg.configured) { "DATABASE_URL / DB_URL de PostgreSQL no configurada." }
        return DriverManager.getConnection(pg.jdbcUrl, pg.user, pg.password)
    }

    // Alias de compatibilidad
    fun getPostgresConnection(): Connection = obtenerConexionPostgres()
    fun getSqliteConnection(): Connection = obtenerConexionSqlite()

    fun motorActual(): TipoMotor = motorActivo
    fun ultimoError(): String? = ultimoErrorPostgres

    fun esPostgresDisponible(): Boolean {
        val pg = resolverPostgres()
        if (!pg.configured) return false
        return try {
            DriverManager.getConnection(pg.jdbcUrl, pg.user, pg.password).use { true }
        } catch (_: Exception) {
            false
        }
    }

    // --- Utilidades portables PostgreSQL / SQLite ---

    fun esPostgres(conn: Connection): Boolean {
        return try {
            conn.metaData.databaseProductName.contains("PostgreSQL", ignoreCase = true)
        } catch (_: Exception) {
            motorActivo == TipoMotor.POSTGRESQL
        }
    }

    fun setTimestamp(pstmt: PreparedStatement, index: Int, instant: Instant?, conn: Connection) {
        if (instant == null) {
            pstmt.setNull(index, if (esPostgres(conn)) Types.TIMESTAMP_WITH_TIMEZONE else Types.VARCHAR)
            return
        }
        if (esPostgres(conn)) {
            pstmt.setTimestamp(index, Timestamp.from(instant))
        } else {
            pstmt.setString(index, instant.toString())
        }
    }

    fun setBoolean(pstmt: PreparedStatement, index: Int, value: Boolean, conn: Connection) {
        if (esPostgres(conn)) {
            pstmt.setBoolean(index, value)
        } else {
            pstmt.setInt(index, if (value) 1 else 0)
        }
    }

    fun getInstant(rs: ResultSet, column: String): Instant? {
        return try {
            val raw = rs.getObject(column) ?: return null
            when (raw) {
                is Timestamp -> raw.toInstant()
                is OffsetDateTime -> raw.toInstant()
                is Instant -> raw
                else -> parseInstantFlexible(raw.toString())
            }
        } catch (_: Exception) {
            val s = try { rs.getString(column) } catch (_: Exception) { null }
            if (s.isNullOrBlank()) null else parseInstantFlexible(s)
        }
    }

    fun parseInstantFlexible(texto: String): Instant? {
        val limpio = texto.trim()
        if (limpio.isBlank()) return null
        return try {
            Instant.parse(limpio)
        } catch (_: Exception) {
            try {
                OffsetDateTime.parse(limpio.replace(" ", "T")).toInstant()
            } catch (_: Exception) {
                try {
                    LocalDateTime.parse(limpio.replace(" ", "T")).toInstant(ZoneOffset.UTC)
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
}
