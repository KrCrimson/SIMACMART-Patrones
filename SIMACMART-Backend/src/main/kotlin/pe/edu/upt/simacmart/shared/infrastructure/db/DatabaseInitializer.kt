/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/shared/infrastructure/db/DatabaseInitializer.kt
 * Capa / módulo ....: Shared / Infraestructura de Persistencia
 * Función ..........: Aplica migraciones DDL automáticas (V1__schema, V2__seed) y upgrades idempotentes al iniciar el servidor
 * Requerimientos ...: RF-03, RF-13, RF-15
 * Calidad (RNF) ....: RNF-02 (Integridad de esquema), RNF-09 (Portabilidad Docker/Render)
 * Casos de uso .....: UC-03, UC-13, UC-15
 * Reglas de negocio : RN-07 (Cuentas iniciales predefinidas)
 * Patrones .........: Database Migrator
 * Documento ........: Informe SRS SIMACMART (Sección 2.5 y 4.3 RN-07)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.shared.infrastructure.db

import java.io.InputStreamReader
import java.sql.Connection

/**
 * Inicializador y migrador automático de Base de Datos.
 * Aplica el esquema DDL, upgrades idempotentes y los datos semilla según el motor activo (PostgreSQL/Neon o SQLite).
 */
object DatabaseInitializer {

    fun inicializar() {
        println("=================================================================")
        println(">>> [DB INITIALIZER] Comprobando estado de persistencia...")

        val conexion = try {
            DatabaseConfig.obtenerConexion()
        } catch (e: Exception) {
            println(">>> [DB INITIALIZER] Error al obtener conexion: ${e.message}")
            throw e
        }

        conexion.use { conn ->
            val motor = if (DatabaseConfig.esPostgres(conn)) TipoMotor.POSTGRESQL else TipoMotor.SQLITE
            println(">>> [DB INITIALIZER] Motor de base de datos activo: $motor")

            val seedEnabled = !(System.getenv("SEED_INITIAL_DATA") ?: "true").equals("false", ignoreCase = true)

            if (motor == TipoMotor.POSTGRESQL) {
                aplicarMigracion(conn, "/db/migration/V1__schema.sql")
                aplicarUpgradesPostgres(conn)
                if (seedEnabled) {
                    aplicarMigracion(conn, "/db/migration/V2__seed.sql")
                }
                limpiarNodosFicticios(conn)
                sincronizarSecuenciasPostgres(conn)
            } else {
                aplicarMigracion(conn, "/db/migration/V1__schema_sqlite.sql")
                aplicarUpgradesSqlite(conn)
                if (seedEnabled) {
                    aplicarMigracion(conn, "/db/migration/V2__seed_sqlite.sql")
                }
                limpiarNodosFicticios(conn)
            }

            verificarEstado(conn)
        }
        println("=================================================================")
    }

    private fun aplicarUpgradesPostgres(conn: Connection) {
        val upgrades = listOf(
            "ALTER TABLE dispositivos ADD COLUMN IF NOT EXISTS ultimo_reporte TIMESTAMPTZ",
            "ALTER TABLE lecturas_balanza ADD COLUMN IF NOT EXISTS bateria_v NUMERIC(5,2)",
            "ALTER TABLE lecturas_balanza ADD COLUMN IF NOT EXISTS calculada BOOLEAN DEFAULT FALSE",
            "ALTER TABLE predicciones ADD COLUMN IF NOT EXISTS modelo_version VARCHAR(50)",
            "ALTER TABLE predicciones ADD COLUMN IF NOT EXISTS mes_objetivo VARCHAR(10)"
        )
        ejecutarUpgradesSeguros(conn, upgrades)
    }

    private fun aplicarUpgradesSqlite(conn: Connection) {
        val upgrades = listOf(
            "ALTER TABLE dispositivos ADD COLUMN ultimo_reporte TEXT",
            "ALTER TABLE lecturas_balanza ADD COLUMN bateria_v REAL",
            "ALTER TABLE lecturas_balanza ADD COLUMN calculada INTEGER DEFAULT 0",
            "ALTER TABLE predicciones ADD COLUMN modelo_version TEXT",
            "ALTER TABLE predicciones ADD COLUMN mes_objetivo TEXT"
        )
        ejecutarUpgradesSeguros(conn, upgrades)
    }

    private fun limpiarNodosFicticios(conn: Connection) {
        val filtro = "SELECT id_unidad FROM unidades WHERE nombre IN ('Nodo Pachía Central #01', 'Nodo Pachía Experimental #02')"
        val sentencias = listOf(
            "DELETE FROM predicciones WHERE id_unidad IN ($filtro)",
            "DELETE FROM pronostico WHERE id_unidad IN ($filtro)",
            "DELETE FROM captacion_agua WHERE id_unidad IN ($filtro)",
            "DELETE FROM eventos WHERE id_unidad IN ($filtro)",
            "DELETE FROM lecturas_balanza WHERE id_unidad IN ($filtro)",
            "DELETE FROM lecturas_estacion WHERE id_unidad IN ($filtro)",
            "DELETE FROM dispositivos WHERE id_unidad IN ($filtro)",
            "DELETE FROM unidades WHERE nombre IN ('Nodo Pachía Central #01', 'Nodo Pachía Experimental #02')"
        )
        ejecutarUpgradesSeguros(conn, sentencias)
    }

    private fun sincronizarSecuenciasPostgres(conn: Connection) {
        val secuencias = listOf(
            "SELECT setval(pg_get_serial_sequence('cuentas', 'id_cuenta'), COALESCE((SELECT MAX(id_cuenta) FROM cuentas), 1), (SELECT COUNT(*) > 0 FROM cuentas))",
            "SELECT setval(pg_get_serial_sequence('unidades', 'id_unidad'), COALESCE((SELECT MAX(id_unidad) FROM unidades), 1), (SELECT COUNT(*) > 0 FROM unidades))",
            "SELECT setval(pg_get_serial_sequence('dispositivos', 'id_dispositivo'), COALESCE((SELECT MAX(id_dispositivo) FROM dispositivos), 1), (SELECT COUNT(*) > 0 FROM dispositivos))",
            "SELECT setval(pg_get_serial_sequence('modelos_ml', 'id_modelo'), COALESCE((SELECT MAX(id_modelo) FROM modelos_ml), 1), (SELECT COUNT(*) > 0 FROM modelos_ml))"
        )
        ejecutarUpgradesSeguros(conn, secuencias)
    }

    private fun ejecutarUpgradesSeguros(conn: Connection, sentencias: List<String>) {
        conn.createStatement().use { stmt ->
            for (sql in sentencias) {
                try {
                    stmt.execute(sql)
                } catch (e: Exception) {
                    val msg = e.message.orEmpty()
                    if (!msg.contains("duplicate column", ignoreCase = true) &&
                        !msg.contains("already exists", ignoreCase = true)) {
                        println(">>> [DB INITIALIZER] Nota en upgrade: $msg")
                    }
                }
            }
        }
    }

    private fun aplicarMigracion(conn: Connection, rutaRecurso: String) {
        val stream = DatabaseInitializer::class.java.getResourceAsStream(rutaRecurso)
        if (stream == null) {
            println(">>> [DB INITIALIZER] No se encontro el archivo de migracion: $rutaRecurso")
            return
        }

        val sqlCompleto = InputStreamReader(stream, Charsets.UTF_8).use { it.readText() }
        // Eliminar comentarios de línea SQL (--) antes de dividir por ';'
        val sinComentarios = sqlCompleto.lines()
            .filterNot { it.trimStart().startsWith("--") }
            .joinToString("\n")
        val sentencias = sinComentarios.split(";").map { it.trim() }.filter { it.isNotEmpty() }

        conn.createStatement().use { stmt ->
            for (sentencia in sentencias) {
                try {
                    stmt.execute(sentencia)
                } catch (e: Exception) {
                    val msg = e.message.orEmpty()
                    if (!msg.contains("already exists", ignoreCase = true) &&
                        !msg.contains("duplicate", ignoreCase = true)) {
                        println(">>> [DB INITIALIZER] Nota en sentencia: $msg")
                    }
                }
            }
        }
        println(">>> [DB INITIALIZER] Migracion ejecutada con exito: $rutaRecurso")
    }

    private fun verificarEstado(conn: Connection) {
        conn.createStatement().use { stmt ->
            stmt.executeQuery("SELECT COUNT(*) FROM unidades").use { rs ->
                if (rs.next()) println(">>> [DB INITIALIZER] Unidades activas registradas: ${rs.getInt(1)}")
            }
            stmt.executeQuery("SELECT COUNT(*) FROM dispositivos").use { rs ->
                if (rs.next()) println(">>> [DB INITIALIZER] Dispositivos IoT registrados: ${rs.getInt(1)}")
            }
            stmt.executeQuery("SELECT COUNT(*) FROM cuentas").use { rs ->
                if (rs.next()) println(">>> [DB INITIALIZER] Cuentas de usuario configuradas: ${rs.getInt(1)}")
            }
        }
    }
}
