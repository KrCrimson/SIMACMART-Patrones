/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/monitoreo/infrastructure/adapter/outbound/JdbcMonitoreoAdapters.kt
 * Capa / módulo ....: Infraestructura / Persistencia · Módulo de Monitoreo (Adaptadores JDBC)
 * Función ..........: JdbcConsultaMonitoreoQuery y JdbcActividadDispositivos: SQL directo real para KPIs, series, historial, comparativa y CRUD de nodos/dispositivos
 * Requerimientos ...: RF-06, RF-07, RF-08, RF-09, RF-15, RF-16
 * Calidad (RNF) ....: RNF-02 (Integridad / baja lógica), RNF-03 (Fidelidad), RNF-05 (Hash BCrypt dispositivos), RNF-07 (Rendimiento <= 3s)
 * Casos de uso .....: UC-06, UC-07, UC-08, UC-09, UC-15 Agregar un nodo, UC-16 Quitar un nodo
 * Reglas de negocio : RN-01 (Gestión de nodos), RN-03 (Exclusión de lecturas anómalas)
 * Patrones .........: Adapter (GoF), Query Object
 * Documento ........: Informe SRS SIMACMART (Sección 5.3.4) / FD04 - Diagrama 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.outbound

import org.mindrot.jbcrypt.BCrypt
import pe.edu.upt.simacmart.monitoreo.application.port.outbound.ConsultaActividadDispositivos
import pe.edu.upt.simacmart.monitoreo.application.port.outbound.ConsultaMonitoreoQuery
import pe.edu.upt.simacmart.monitoreo.domain.model.*
import pe.edu.upt.simacmart.shared.infrastructure.db.DataSource
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import java.sql.Statement
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

class JdbcConsultaMonitoreoQuery(
    private val dataSource: DataSource,
    private val zona: ZoneId = ZoneId.of("America/Lima")
) : ConsultaMonitoreoQuery {

    private val fmtHora = DateTimeFormatter.ofPattern("HH:mm").withZone(zona)
    private val fmtFechaHora = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(zona)
    private val fmtDiaCorto = DateTimeFormatter.ofPattern("dd/MM")

    override fun unidadActiva(unidadId: String): Map<String, String>? {
        val uid = unidadId.toIntOrNull() ?: 1
        val sql = "SELECT nombre, localidad, capacidad_tina_kg, latitud, longitud FROM unidades WHERE id_unidad = ?"
        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, uid)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        return mapOf(
                            "nombre" to (rs.getString("nombre") ?: "Unidad #$uid"),
                            "localidad" to (rs.getString("localidad") ?: ""),
                            "capacidadTinaKg" to rs.getDouble("capacidad_tina_kg").toString(),
                            "latitud" to rs.getDouble("latitud").toString(),
                            "longitud" to rs.getDouble("longitud").toString()
                        )
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcMonitoreoQuery] Error unidadActiva($uid): ${e.message}")
        }
        return null
    }

    override fun captacionDelDia(unidadId: String): Double {
        val uid = unidadId.toIntOrNull() ?: 1
        val inicioHoy = LocalDate.now(zona).atStartOfDay(zona).toInstant()
        val sql = """
            SELECT COALESCE(SUM(litros_captados), 0.0)
            FROM captacion_agua
            WHERE id_unidad = ? AND inicio_periodo >= ?
        """.trimIndent()
        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, uid)
                    DatabaseConfig.setTimestamp(pstmt, 2, inicioHoy, conn)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        return Math.round(rs.getDouble(1) * 100.0) / 100.0
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcMonitoreoQuery] Error captacionDelDia($uid): ${e.message}")
        }
        return 0.0
    }

    override fun ultimasMediciones(unidadId: String): Map<String, Double> {
        val uid = unidadId.toIntOrNull() ?: 1
        val resultado = mutableMapOf<String, Double>()

        try {
            dataSource.getConnection().use { conn ->
                val sqlB = """
                    SELECT peso_kg, bateria_v
                    FROM lecturas_balanza
                    WHERE id_unidad = ? AND valida = ?
                    ORDER BY fecha_hora DESC, id_lectura DESC
                    LIMIT 1
                """.trimIndent()
                conn.prepareStatement(sqlB).use { pstmt ->
                    pstmt.setInt(1, uid)
                    DatabaseConfig.setBoolean(pstmt, 2, true, conn)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        resultado["pesoKg"] = rs.getDouble("peso_kg")
                        val bat = rs.getObject("bateria_v")
                        if (bat != null) resultado["bateriaV"] = rs.getDouble("bateria_v")
                    }
                }

                val sqlE = """
                    SELECT temperatura_c, humedad_pct, viento_ms, radiacion_wm2, lluvia_mm
                    FROM lecturas_estacion
                    WHERE id_unidad = ? AND valida = ?
                    ORDER BY fecha_hora DESC, id_lectura DESC
                    LIMIT 1
                """.trimIndent()
                conn.prepareStatement(sqlE).use { pstmt ->
                    pstmt.setInt(1, uid)
                    DatabaseConfig.setBoolean(pstmt, 2, true, conn)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        if (rs.getObject("temperatura_c") != null) resultado["temperaturaC"] = rs.getDouble("temperatura_c")
                        if (rs.getObject("humedad_pct") != null) resultado["humedadPct"] = rs.getDouble("humedad_pct")
                        if (rs.getObject("viento_ms") != null) resultado["vientoMs"] = rs.getDouble("viento_ms")
                        if (rs.getObject("radiacion_wm2") != null) resultado["radiacionWm2"] = rs.getDouble("radiacion_wm2")
                        if (rs.getObject("lluvia_mm") != null) resultado["lluviaMm"] = rs.getDouble("lluvia_mm")
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcMonitoreoQuery] Error ultimasMediciones($uid): ${e.message}")
        }
        return resultado
    }

    fun resumenVaciados(unidadId: String): Pair<Int, String?> {
        val uid = unidadId.toIntOrNull() ?: 1
        val sql = "SELECT COUNT(*), MAX(fecha_hora) FROM eventos WHERE id_unidad = ? AND tipo = 'vaciado'"
        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, uid)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        val count = rs.getInt(1)
                        val maxFecha = rs.getString(2)
                        val instant = maxFecha?.let { DatabaseConfig.parseInstantFlexible(it) }
                        return count to (instant?.let { fmtFechaHora.format(it) } ?: maxFecha)
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcMonitoreoQuery] Error resumenVaciados($uid): ${e.message}")
        }
        return 0 to null
    }

    override fun serie(variable: Variable, unidadId: String, dias: Int): List<PuntoSerieDto> {
        val uid = unidadId.toIntOrNull() ?: 1
        val desde = Instant.now().minus(Duration.ofDays(dias.coerceAtLeast(1).toLong()))
        val puntos = mutableListOf<PuntoSerieDto>()

        val sql = when (variable) {
            Variable.PESO -> """
                SELECT fecha_hora, peso_kg AS valor
                FROM lecturas_balanza
                WHERE id_unidad = ? AND valida = ? AND fecha_hora >= ?
                ORDER BY fecha_hora ASC
                LIMIT 200
            """.trimIndent()
            Variable.TEMPERATURA -> """
                SELECT fecha_hora, temperatura_c AS valor
                FROM lecturas_estacion
                WHERE id_unidad = ? AND valida = ? AND fecha_hora >= ? AND temperatura_c IS NOT NULL
                ORDER BY fecha_hora ASC
                LIMIT 200
            """.trimIndent()
            Variable.HUMEDAD -> """
                SELECT fecha_hora, humedad_pct AS valor
                FROM lecturas_estacion
                WHERE id_unidad = ? AND valida = ? AND fecha_hora >= ? AND humedad_pct IS NOT NULL
                ORDER BY fecha_hora ASC
                LIMIT 200
            """.trimIndent()
            Variable.VIENTO -> """
                SELECT fecha_hora, viento_ms AS valor
                FROM lecturas_estacion
                WHERE id_unidad = ? AND valida = ? AND fecha_hora >= ? AND viento_ms IS NOT NULL
                ORDER BY fecha_hora ASC
                LIMIT 200
            """.trimIndent()
            Variable.RADIACION -> """
                SELECT fecha_hora, radiacion_wm2 AS valor
                FROM lecturas_estacion
                WHERE id_unidad = ? AND valida = ? AND fecha_hora >= ? AND radiacion_wm2 IS NOT NULL
                ORDER BY fecha_hora ASC
                LIMIT 200
            """.trimIndent()
            Variable.LLUVIA -> """
                SELECT fecha_hora, lluvia_mm AS valor
                FROM lecturas_estacion
                WHERE id_unidad = ? AND valida = ? AND fecha_hora >= ? AND lluvia_mm IS NOT NULL
                ORDER BY fecha_hora ASC
                LIMIT 200
            """.trimIndent()
        }

        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, uid)
                    DatabaseConfig.setBoolean(pstmt, 2, true, conn)
                    DatabaseConfig.setTimestamp(pstmt, 3, desde, conn)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        val inst = DatabaseConfig.getInstant(rs, "fecha_hora") ?: continue
                        val etiqueta = if (dias <= 1) fmtHora.format(inst) else fmtFechaHora.format(inst)
                        val v = Math.round(rs.getDouble("valor") * 100.0) / 100.0
                        puntos.add(PuntoSerieDto(etiqueta, v))
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcMonitoreoQuery] Error serie($variable, $uid): ${e.message}")
        }
        return puntos
    }

    /**
     * Captación real del día agrupada en 12 tramos de 2 horas (00-02, 02-04, ..., 22-24).
     */
    fun captacionPorTramosHoy(unidadId: String): List<TramoHorarioDto> {
        val uid = unidadId.toIntOrNull() ?: 1
        val inicioHoy = LocalDate.now(zona).atStartOfDay(zona).toInstant()
        val buckets = DoubleArray(12) { 0.0 }

        val sql = """
            SELECT inicio_periodo, litros_captados
            FROM captacion_agua
            WHERE id_unidad = ? AND inicio_periodo >= ?
            ORDER BY inicio_periodo ASC
        """.trimIndent()

        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, uid)
                    DatabaseConfig.setTimestamp(pstmt, 2, inicioHoy, conn)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        val inst = DatabaseConfig.getInstant(rs, "inicio_periodo") ?: continue
                        val hora = inst.atZone(zona).hour
                        val idx = (hora / 2).coerceIn(0, 11)
                        buckets[idx] += rs.getDouble("litros_captados")
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcMonitoreoQuery] Error captacionPorTramosHoy($uid): ${e.message}")
        }

        return (0 until 12).map { i ->
            val h1 = (i * 2).toString().padStart(2, '0')
            val h2 = ((i + 1) * 2).toString().padStart(2, '0')
            TramoHorarioDto("$h1-$h2", Math.round(buckets[i] * 100.0) / 100.0)
        }
    }

    /**
     * Historial consolidado de lecturas reales (balanza + estación más cercana) para tabla y CSV.
     */
    fun historialConsolidado(unidadId: String, dias: Int, limite: Int = 100): List<RegistroHistorialDto> {
        val uid = unidadId.toIntOrNull() ?: 1
        val desde = Instant.now().minus(Duration.ofDays(dias.coerceAtLeast(1).toLong()))
        val nombreUnidad = unidadActiva(unidadId)?.get("nombre") ?: "Unidad #$uid"

        data class ClimaRow(val fecha: Instant, val temp: Double?, val hum: Double?, val viento: Double?, val rad: Double?)
        val climaRows = mutableListOf<ClimaRow>()
        val registros = mutableListOf<RegistroHistorialDto>()

        try {
            dataSource.getConnection().use { conn ->
                val sqlE = """
                    SELECT fecha_hora, temperatura_c, humedad_pct, viento_ms, radiacion_wm2
                    FROM lecturas_estacion
                    WHERE id_unidad = ? AND fecha_hora >= ?
                    ORDER BY fecha_hora DESC
                    LIMIT 300
                """.trimIndent()
                conn.prepareStatement(sqlE).use { pstmt ->
                    pstmt.setInt(1, uid)
                    DatabaseConfig.setTimestamp(pstmt, 2, desde, conn)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        val f = DatabaseConfig.getInstant(rs, "fecha_hora") ?: continue
                        climaRows.add(
                            ClimaRow(
                                fecha = f,
                                temp = if (rs.getObject("temperatura_c") != null) rs.getDouble("temperatura_c") else null,
                                hum = if (rs.getObject("humedad_pct") != null) rs.getDouble("humedad_pct") else null,
                                viento = if (rs.getObject("viento_ms") != null) rs.getDouble("viento_ms") else null,
                                rad = if (rs.getObject("radiacion_wm2") != null) rs.getDouble("radiacion_wm2") else null
                            )
                        )
                    }
                }

                val sqlB = """
                    SELECT fecha_hora, peso_kg, valida
                    FROM lecturas_balanza
                    WHERE id_unidad = ? AND fecha_hora >= ?
                    ORDER BY fecha_hora DESC
                    LIMIT ?
                """.trimIndent()
                conn.prepareStatement(sqlB).use { pstmt ->
                    pstmt.setInt(1, uid)
                    DatabaseConfig.setTimestamp(pstmt, 2, desde, conn)
                    pstmt.setInt(3, limite)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        val f = DatabaseConfig.getInstant(rs, "fecha_hora") ?: continue
                        val peso = Math.round(rs.getDouble("peso_kg") * 100.0) / 100.0
                        val valida = rs.getBoolean("valida")
                        val clima = climaRows.minByOrNull { kotlin.math.abs(Duration.between(it.fecha, f).seconds) }
                        registros.add(
                            RegistroHistorialDto(
                                fechaHora = fmtFechaHora.format(f),
                                idUnidad = uid,
                                nombreUnidad = nombreUnidad,
                                pesoKg = peso,
                                litrosCaptados = peso,
                                humedadPct = clima?.hum,
                                temperaturaC = clima?.temp,
                                vientoMs = clima?.viento,
                                radiacionWm2 = clima?.rad,
                                valida = valida
                            )
                        )
                    }
                }

                // Si solo hay lecturas de estación (sin balanza aún), mostrar las lecturas climáticas
                if (registros.isEmpty() && climaRows.isNotEmpty()) {
                    for (c in climaRows.take(limite)) {
                        registros.add(
                            RegistroHistorialDto(
                                fechaHora = fmtFechaHora.format(c.fecha),
                                idUnidad = uid,
                                nombreUnidad = nombreUnidad,
                                pesoKg = null,
                                litrosCaptados = null,
                                humedadPct = c.hum,
                                temperaturaC = c.temp,
                                vientoMs = c.viento,
                                radiacionWm2 = c.rad,
                                valida = true
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcMonitoreoQuery] Error historialConsolidado($uid): ${e.message}")
        }

        return registros
    }

    /**
     * Comparativa diaria real de litros captados entre todas las unidades activas.
     */
    fun comparativaUnidades(dias: Int = 7): ComparativaUnidadesDto {
        val nDias = dias.coerceIn(1, 30)
        val hoy = LocalDate.now(zona)
        val fechas = (nDias - 1 downTo 0).map { hoy.minusDays(it.toLong()) }
        val etiquetas = fechas.map { it.format(fmtDiaCorto) }
        val desde = fechas.first().atStartOfDay(zona).toInstant()

        val unidades = mutableListOf<Pair<Int, String>>()
        val acumulado = mutableMapOf<Pair<Int, LocalDate>, Double>()

        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement("SELECT id_unidad, nombre FROM unidades WHERE activo = ? ORDER BY id_unidad ASC").use { pstmt ->
                    DatabaseConfig.setBoolean(pstmt, 1, true, conn)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        unidades.add(rs.getInt("id_unidad") to rs.getString("nombre"))
                    }
                }

                val sqlCap = "SELECT id_unidad, inicio_periodo, litros_captados FROM captacion_agua WHERE inicio_periodo >= ?"
                conn.prepareStatement(sqlCap).use { pstmt ->
                    DatabaseConfig.setTimestamp(pstmt, 1, desde, conn)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        val uid = rs.getInt("id_unidad")
                        val inst = DatabaseConfig.getInstant(rs, "inicio_periodo") ?: continue
                        val dia = inst.atZone(zona).toLocalDate()
                        val key = uid to dia
                        acumulado[key] = (acumulado[key] ?: 0.0) + rs.getDouble("litros_captados")
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcMonitoreoQuery] Error comparativaUnidades: ${e.message}")
        }

        val series = unidades.map { (uid, nombre) ->
            val valores = fechas.map { dia ->
                val v = acumulado[uid to dia] ?: 0.0
                Math.round(v * 100.0) / 100.0
            }
            SerieUnidadComparativaDto(uid, nombre, valores)
        }

        return ComparativaUnidadesDto(etiquetas, series)
    }

    override fun ultimaEvaluacion(unidadId: String): EvaluacionDto? {
        val uid = unidadId.toIntOrNull() ?: 1
        val captado = captacionDelDia(unidadId)
        var metaML = 0.0

        try {
            dataSource.getConnection().use { conn ->
                val sql = "SELECT litros_estimados FROM predicciones WHERE id_unidad = ? ORDER BY generado_en DESC LIMIT 1"
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, uid)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        // La predicción guardada suele ser de 7 días; estimación diaria media
                        metaML = Math.round((rs.getDouble(1) / 7.0) * 10.0) / 10.0
                    }
                }
            }
        } catch (_: Exception) {}

        val rendimiento = if (metaML > 0.0) Math.round((captado / metaML) * 1000.0) / 10.0 else 0.0
        return EvaluacionDto(
            unidadId = unidadId,
            litrosTotales = captado,
            litrosEsperados = metaML,
            rendimientoPct = rendimiento
        )
    }

    override fun estadoCalculo(unidadId: String): EstadoCalculoDTO {
        val uid = unidadId.toIntOrNull() ?: 1
        var ultimaCaptacion: Instant? = null
        try {
            dataSource.getConnection().use { conn ->
                val sql = "SELECT MAX(calculado_en) FROM captacion_agua WHERE id_unidad = ?"
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, uid)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        ultimaCaptacion = rs.getString(1)?.let { DatabaseConfig.parseInstantFlexible(it) }
                    }
                }
            }
        } catch (_: Exception) {}

        return EstadoCalculoDTO(
            unidadId = unidadId,
            ultimaCaptacionCalculada = ultimaCaptacion,
            pendienteMasAntiguo = null,
            estado = if (ultimaCaptacion != null) "AL_DIA" else "SIN_DATOS"
        )
    }

    // --- Gestión Real de Unidades y Dispositivos ---

    fun listarUnidadesConDispositivos(): List<UnidadConDispositivosDto> {
        val resultado = mutableListOf<UnidadConDispositivosDto>()
        val ahora = Instant.now()
        try {
            dataSource.getConnection().use { conn ->
                val filtroActivo = if (DatabaseConfig.esPostgres(conn)) "WHERE activo = true" else "WHERE activo = 1"
                val sqlU = "SELECT id_unidad, nombre, localidad, latitud, longitud, capacidad_tina_kg, activo FROM unidades $filtroActivo ORDER BY id_unidad ASC"
                val unidadesRaw = mutableListOf<UnidadConDispositivosDto>()
                conn.createStatement().use { stmt ->
                    val rs = stmt.executeQuery(sqlU)
                    while (rs.next()) {
                        unidadesRaw.add(
                            UnidadConDispositivosDto(
                                idUnidad = rs.getInt("id_unidad"),
                                nombre = rs.getString("nombre"),
                                localidad = rs.getString("localidad"),
                                latitud = rs.getDouble("latitud"),
                                longitud = rs.getDouble("longitud"),
                                capacidadTinaKg = rs.getDouble("capacidad_tina_kg"),
                                activo = rs.getBoolean("activo"),
                                dispositivos = emptyList()
                            )
                        )
                    }
                }

                val sqlD = "SELECT id_dispositivo, id_unidad, codigo, tipo, activo, ultimo_reporte, creado_en FROM dispositivos ORDER BY id_dispositivo ASC"
                val dispPorUnidad = mutableMapOf<Int, MutableList<DispositivoEstadoDto>>()
                conn.createStatement().use { stmt ->
                    val rs = stmt.executeQuery(sqlD)
                    while (rs.next()) {
                        val idDisp = rs.getInt("id_dispositivo")
                        val idUni = rs.getInt("id_unidad")
                        val ultimoRep = DatabaseConfig.getInstant(rs, "ultimo_reporte")
                        val creadoEn = DatabaseConfig.getInstant(rs, "creado_en") ?: ahora
                        val act = ActividadDispositivo(
                            dispositivoId = idDisp.toString(),
                            unidadId = idUni.toString(),
                            activadoEn = creadoEn,
                            ultimoReporte = ultimoRep,
                            ultimaMedicion = ultimoRep
                        )
                        val dto = DispositivoEstadoDto(
                            idDispositivo = idDisp,
                            idUnidad = idUni,
                            codigo = rs.getString("codigo"),
                            tipo = rs.getString("tipo"),
                            activo = rs.getBoolean("activo"),
                            ultimoReporte = ultimoRep?.let { fmtFechaHora.format(it) },
                            silenciado = act.estaSilenciado(ahora)
                        )
                        dispPorUnidad.computeIfAbsent(idUni) { mutableListOf() }.add(dto)
                    }
                }

                for (u in unidadesRaw) {
                    resultado.add(u.copy(dispositivos = dispPorUnidad[u.idUnidad] ?: emptyList()))
                }
            }
        } catch (e: Exception) {
            println("[JdbcMonitoreoQuery] Error listarUnidadesConDispositivos: ${e.message}")
        }
        return resultado
    }

    fun crearUnidad(nombre: String, localidad: String, latitud: Double, longitud: Double, capacidadTinaKg: Double): Int {
        val sql = """
            INSERT INTO unidades (nombre, localidad, latitud, longitud, capacidad_tina_kg, activo)
            VALUES (?, ?, ?, ?, ?, ?)
        """.trimIndent()
        dataSource.getConnection().use { conn ->
            conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { pstmt ->
                pstmt.setString(1, nombre.trim())
                pstmt.setString(2, localidad.trim())
                pstmt.setDouble(3, latitud)
                pstmt.setDouble(4, longitud)
                pstmt.setDouble(5, capacidadTinaKg)
                DatabaseConfig.setBoolean(pstmt, 6, true, conn)
                pstmt.executeUpdate()
                val rs = pstmt.generatedKeys
                if (rs.next()) return rs.getInt(1)
            }
        }
        throw IllegalStateException("No se pudo crear la unidad en base de datos.")
    }

    /**
     * UC-16 (RF-16): Si el nodo no tiene lecturas ni eventos, lo elimina fisicamente;
     * si ya tiene historial, lo da de baja logica y revoca sus dispositivos.
     */
    fun desactivarUnidad(idUnidad: Int): Boolean {
        dataSource.getConnection().use { conn ->
            val orig = conn.autoCommit
            try {
                conn.autoCommit = false
                val tieneDatos = listOf("lecturas_balanza", "lecturas_estacion", "eventos", "captacion_agua")
                    .any { tabla ->
                        conn.prepareStatement("SELECT 1 FROM $tabla WHERE id_unidad = ? LIMIT 1").use { ps ->
                            ps.setInt(1, idUnidad)
                            ps.executeQuery().next()
                        }
                    }

                val filas = if (!tieneDatos) {
                    listOf("predicciones", "pronostico", "dispositivos", "unidades").fold(0) { _, tabla ->
                        conn.prepareStatement("DELETE FROM $tabla WHERE id_unidad = ?").use { ps ->
                            ps.setInt(1, idUnidad)
                            ps.executeUpdate()
                        }
                    }
                } else {
                    val f = conn.prepareStatement("UPDATE unidades SET activo = ? WHERE id_unidad = ?").use { ps ->
                        DatabaseConfig.setBoolean(ps, 1, false, conn)
                        ps.setInt(2, idUnidad)
                        ps.executeUpdate()
                    }
                    conn.prepareStatement("UPDATE dispositivos SET activo = ? WHERE id_unidad = ?").use { ps ->
                        DatabaseConfig.setBoolean(ps, 1, false, conn)
                        ps.setInt(2, idUnidad)
                        ps.executeUpdate()
                    }
                    f
                }
                conn.commit()
                return filas > 0
            } catch (e: Exception) {
                try { conn.rollback() } catch (_: Exception) {}
                throw e
            } finally {
                conn.autoCommit = orig
            }
        }
    }

    fun registrarDispositivo(idUnidad: Int, codigo: String, tipo: String, apiKeyPlana: String? = null): Pair<Int, String> {
        val tipoNorm = tipo.uppercase().trim()
        require(tipoNorm == "BALANZA" || tipoNorm == "ESTACION") { "Tipo de dispositivo debe ser BALANZA o ESTACION" }
        val claveReal = apiKeyPlana?.takeIf { it.isNotBlank() } ?: "simac_${UUID.randomUUID().toString().replace("-", "").take(24)}"
        val hash = BCrypt.hashpw(claveReal, BCrypt.gensalt(10))

        val sql = """
            INSERT INTO dispositivos (id_unidad, codigo, tipo, clave_hash, activo)
            VALUES (?, ?, ?, ?, ?)
        """.trimIndent()
        dataSource.getConnection().use { conn ->
            conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS).use { pstmt ->
                pstmt.setInt(1, idUnidad)
                pstmt.setString(2, codigo.trim())
                pstmt.setString(3, tipoNorm)
                pstmt.setString(4, hash)
                DatabaseConfig.setBoolean(pstmt, 5, true, conn)
                pstmt.executeUpdate()
                val rs = pstmt.generatedKeys
                if (rs.next()) return rs.getInt(1) to claveReal
            }
        }
        throw IllegalStateException("No se pudo registrar el dispositivo '$codigo'.")
    }
}

class JdbcActividadDispositivos(
    private val dataSource: DataSource
) : ConsultaActividadDispositivos {

    override fun consultarActivos(): List<ActividadDispositivo> {
        val lista = mutableListOf<ActividadDispositivo>()
        val sql = """
            SELECT d.id_dispositivo, d.id_unidad, d.codigo, d.tipo, d.creado_en, d.ultimo_reporte
            FROM dispositivos d
            WHERE d.activo = ?
            ORDER BY d.id_dispositivo ASC
        """.trimIndent()

        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    DatabaseConfig.setBoolean(pstmt, 1, true, conn)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        lista.add(mapearActividad(rs))
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcActividadDispositivos] Error consultarActivos: ${e.message}")
        }
        return lista
    }

    override fun consultarPorUnidad(unidadId: String): List<ActividadDispositivo> {
        val uid = unidadId.toIntOrNull() ?: 1
        val lista = mutableListOf<ActividadDispositivo>()
        val sql = """
            SELECT d.id_dispositivo, d.id_unidad, d.codigo, d.tipo, d.creado_en, d.ultimo_reporte
            FROM dispositivos d
            WHERE d.id_unidad = ? AND d.activo = ?
            ORDER BY d.id_dispositivo ASC
        """.trimIndent()

        try {
            dataSource.getConnection().use { conn ->
                conn.prepareStatement(sql).use { pstmt ->
                    pstmt.setInt(1, uid)
                    DatabaseConfig.setBoolean(pstmt, 2, true, conn)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        lista.add(mapearActividad(rs))
                    }
                }
            }
        } catch (e: Exception) {
            println("[JdbcActividadDispositivos] Error consultarPorUnidad($uid): ${e.message}")
        }
        return lista
    }

    private fun mapearActividad(rs: java.sql.ResultSet): ActividadDispositivo {
        val creadoEn = DatabaseConfig.getInstant(rs, "creado_en") ?: Instant.now()
        val ultimoReporte = DatabaseConfig.getInstant(rs, "ultimo_reporte")
        return ActividadDispositivo(
            dispositivoId = rs.getInt("id_dispositivo").toString(),
            unidadId = rs.getInt("id_unidad").toString(),
            activadoEn = creadoEn,
            ultimoReporte = ultimoReporte,
            ultimaMedicion = ultimoReporte,
            intervaloEsperado = Duration.ofMinutes(5),
            codigo = rs.getString("codigo") ?: "",
            tipo = rs.getString("tipo") ?: ""
        )
    }
}
