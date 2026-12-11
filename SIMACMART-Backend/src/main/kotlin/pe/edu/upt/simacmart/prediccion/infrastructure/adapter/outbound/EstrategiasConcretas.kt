/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/EstrategiasConcretas.kt
 * Capa / módulo ....: Infraestructura / Adaptadores · Módulo de Predicción (ConcreteStrategies 7 días)
 * Función ..........: Implementa PrediccionConModeloMLStrategy (alimentado por pronóstico real Open-Meteo) y PromedioHistoricoStrategy (BD real)
 * Requerimientos ...: RF-10, RF-11
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-10 (Tolerancia a fallos)
 * Casos de uso .....: UC-10 Consumir modelo, UC-11 Generar estimación
 * Reglas de negocio : RN-05 (Predicción), RN-06 (Modelo preentrenado)
 * Patrones .........: Strategy - ConcreteStrategy (GoF), Adapter (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.3 y 5.2.3 UC-10/UC-11) / FD04 - Diagrama 3
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

import pe.edu.upt.simacmart.prediccion.application.port.outbound.EstrategiaPrediccionPort
import pe.edu.upt.simacmart.prediccion.domain.model.EstimacionHidricaResponse
import pe.edu.upt.simacmart.prediccion.domain.model.ProyeccionDiariaDto
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

/**
 * Estrategia Concreta 1: Promedio Histórico Estacional (Línea Base Matemática).
 * Calcula la proyección con base en los registros reales de `captacion_agua` y `lecturas_estacion`.
 */
class PromedioHistoricoStrategy : EstrategiaPrediccionPort {
    override val codigo: String = "HISTORICO"
    override val nombreEstrategia: String = "Promedio Histórico Estacional (Datos Reales BD)"

    private val zona = ZoneId.of("America/Lima")

    override fun estimar(unidadId: Int, dias: Int): EstimacionHidricaResponse {
        var nombreUnidad = "Unidad #$unidadId"
        var promedioDiarioLitros = 0.0
        var diasConDatos = 0
        var tempMedia = 0.0
        var humMedia = 0.0
        var tieneClima = false

        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                conn.prepareStatement("SELECT nombre FROM unidades WHERE id_unidad = ?").use { pstmt ->
                    pstmt.setInt(1, unidadId)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) nombreUnidad = rs.getString(1)
                }

                // Agrupar captación real de los últimos 30 días por fecha calendario
                val hace30Dias = Instant.now().minusSeconds(30L * 86400L)
                val totalesPorDia = mutableMapOf<LocalDate, Double>()
                val sqlCap = "SELECT inicio_periodo, litros_captados FROM captacion_agua WHERE id_unidad = ? AND inicio_periodo >= ?"
                conn.prepareStatement(sqlCap).use { pstmt ->
                    pstmt.setInt(1, unidadId)
                    DatabaseConfig.setTimestamp(pstmt, 2, hace30Dias, conn)
                    val rs = pstmt.executeQuery()
                    while (rs.next()) {
                        val inst = DatabaseConfig.getInstant(rs, "inicio_periodo") ?: continue
                        val dia = inst.atZone(zona).toLocalDate()
                        totalesPorDia[dia] = (totalesPorDia[dia] ?: 0.0) + rs.getDouble("litros_captados")
                    }
                }
                if (totalesPorDia.isNotEmpty()) {
                    diasConDatos = totalesPorDia.size
                    promedioDiarioLitros = totalesPorDia.values.average()
                }

                val sqlClima = """
                    SELECT AVG(temperatura_c), AVG(humedad_pct)
                    FROM lecturas_estacion
                    WHERE id_unidad = ? AND valida = ?
                """.trimIndent()
                conn.prepareStatement(sqlClima).use { pstmt ->
                    pstmt.setInt(1, unidadId)
                    DatabaseConfig.setBoolean(pstmt, 2, true, conn)
                    val rs = pstmt.executeQuery()
                    if (rs.next() && rs.getObject(1) != null) {
                        tempMedia = Math.round(rs.getDouble(1) * 10.0) / 10.0
                        humMedia = Math.round(rs.getDouble(2) * 10.0) / 10.0
                        tieneClima = true
                    }
                }
            }
        } catch (e: Exception) {
            println("[PromedioHistorico] Nota en consulta DB: ${e.message}")
        }

        val hoy = LocalDate.now(zona)
        val formato = DateTimeFormatter.ofPattern("yyyy-MM-dd")

        val proyecciones = (0 until dias).map { i ->
            val litros = Math.round(promedioDiarioLitros * 10.0) / 10.0
            val label = when (i) {
                0 -> "Hoy (Base)"
                1 -> "Mañana +1d"
                else -> "+${i}d"
            }
            val probNiebla = if (tieneClima) {
                Math.min(99.0, Math.max(5.0, (humMedia - 55.0) * 2.2))
            } else 0.0

            ProyeccionDiariaDto(
                dia = label,
                fecha = hoy.plusDays(i.toLong()).format(formato),
                litrosEstimados = litros,
                tempMediaC = tempMedia,
                humedadMediaPct = humMedia,
                probabilidadNieblaPct = Math.round(probNiebla * 10.0) / 10.0
            )
        }

        val total48h = Math.round(((proyecciones.getOrNull(0)?.litrosEstimados ?: 0.0) + (proyecciones.getOrNull(1)?.litrosEstimados ?: 0.0)) * 10.0) / 10.0
        val total7d = Math.round(proyecciones.sumOf { it.litrosEstimados } * 10.0) / 10.0

        val recomendacion = if (diasConDatos == 0) {
            "Aún no hay suficientes registros reales de captación en base de datos para calcular una línea base histórica. Envíe lecturas desde la balanza IoT."
        } else {
            "Línea base calculada con $diasConDatos día(s) reales registrados (promedio ${Math.round(promedioDiarioLitros * 10.0) / 10.0} L/día)."
        }

        return EstimacionHidricaResponse(
            idUnidad = unidadId,
            nombreUnidad = nombreUnidad,
            codigoEstrategia = codigo,
            nombreEstrategia = nombreEstrategia,
            litrosTotales48h = total48h,
            litrosTotales7Dias = total7d,
            confianzaPct = 75.0,
            proyeccion = proyecciones,
            recomendacionUso = recomendacion
        )
    }
}

/**
 * Estrategia Concreta 2: Modelo Predictivo Machine Learning (Random Forest, .onnx real) alimentado por
 * clima de Open-Meteo. Para cada día objetivo usa el clima del día ANTERIOR + estacionalidad + índice ONI
 * (18 variables, ver EsquemaEntradaDiaria) — mismo diseño que SIMACMART-ML/anexos/a6_entrenar_exportar_diario_backend.py,
 * así nunca usa información del día que está prediciendo.
 *
 * Si el .onnx no carga o falta algún dato del día anterior, cae a una fórmula de respaldo (RNF-10) —
 * nunca lanza una excepción hacia el usuario.
 */
class PrediccionConModeloMLStrategy : EstrategiaPrediccionPort {
    override val codigo: String = "ML"
    override val nombreEstrategia: String = "Modelo Predictivo ML (Random Forest diario, ONNX real)"

    private val zona = ZoneId.of("America/Lima")

    // Mismo supuesto que SIMACMART-ML/scripts/03_construir_dataset_mensual.py (TASA_L_M2_H, AREA_MALLA_M2):
    // litros = horas_niebla * 0.5 L/(m2.h) * 1 m2. Es un proxy mientras no haya litros reales de la balanza.
    private val tasaLitrosPorHoraNiebla = 0.5
    private val areaMallaM2 = 1.0

    override fun estimar(unidadId: Int, dias: Int): EstimacionHidricaResponse {
        var nombreUnidad = "Unidad #$unidadId"
        var latitud = -17.8942
        var longitud = -70.1523
        var idModeloActivo: Int? = null
        var versionModelo = "v1.4-pachia"
        var algoritmoModelo = "RandomForestRegressor"

        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                conn.prepareStatement("SELECT nombre, latitud, longitud FROM unidades WHERE id_unidad = ?").use { pstmt ->
                    pstmt.setInt(1, unidadId)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        nombreUnidad = rs.getString("nombre")
                        latitud = rs.getDouble("latitud")
                        longitud = rs.getDouble("longitud")
                    }
                }

                val sqlM = "SELECT id_modelo, algoritmo, version FROM modelos_ml WHERE activo = ? LIMIT 1"
                conn.prepareStatement(sqlM).use { pstmt ->
                    DatabaseConfig.setBoolean(pstmt, 1, true, conn)
                    val rs = pstmt.executeQuery()
                    if (rs.next()) {
                        idModeloActivo = rs.getInt("id_modelo")
                        algoritmoModelo = rs.getString("algoritmo") ?: algoritmoModelo
                        versionModelo = rs.getString("version") ?: versionModelo
                    }
                }
            }
        } catch (e: Exception) {
            println("[ModeloML] Nota en consulta DB: ${e.message}")
        }

        val climaPorDia = OpenMeteoClient.obtenerAgregadosDiarios(latitud, longitud)
        val modeloDisponible = ModeloDiarioOnnx.disponible
        val hoy = LocalDate.now(zona)
        val formato = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        var usoRespaldoAlgunDia = false

        val proyecciones = (0 until dias).map { i ->
            val diaObjetivo = hoy.plusDays(i.toLong())
            val diaAnterior = diaObjetivo.minusDays(1)
            val climaAyer = climaPorDia[diaAnterior]

            var horasNiebla: Double? = null
            if (modeloDisponible && climaAyer != null) {
                val vector = climaAyer + calcularFeaturesCalendario(diaObjetivo) +
                    mapOf("indiceOni" to (OniRepositorio.paraMes(YearMonth.from(diaObjetivo)) ?: 0.0))
                horasNiebla = ModeloDiarioOnnx.estimarHorasNiebla(vector)
            }

            val tempDia = climaAyer?.get("temp_media_c_ayer") ?: 14.5
            val humDia = climaAyer?.get("hr_media_pct_ayer") ?: 88.0

            val litros: Double
            val probNiebla: Double
            if (horasNiebla != null) {
                litros = Math.round(horasNiebla * tasaLitrosPorHoraNiebla * areaMallaM2 * 10.0) / 10.0
                probNiebla = Math.round(Math.min(100.0, horasNiebla / 24.0 * 100.0) * 10.0) / 10.0
            } else {
                usoRespaldoAlgunDia = true
                // Respaldo (RNF-10): fórmula de línea base si el modelo o el clima del día anterior no están disponibles.
                val rawLitros = -12.4 + (0.48 * humDia) - (0.72 * tempDia) + 1.15 * 3.5
                litros = Math.round(Math.max(1.0, rawLitros) * 10.0) / 10.0
                probNiebla = Math.round(Math.min(99.0, Math.max(5.0, (humDia - 55.0) * 2.2)) * 10.0) / 10.0
            }

            val label = when (i) {
                0 -> "Hoy (En Curso)"
                1 -> "Mañana +1d"
                else -> "+${i}d"
            }

            ProyeccionDiariaDto(
                dia = label,
                fecha = diaObjetivo.format(formato),
                litrosEstimados = litros,
                tempMediaC = Math.round(tempDia * 10.0) / 10.0,
                humedadMediaPct = Math.round(humDia * 10.0) / 10.0,
                probabilidadNieblaPct = probNiebla
            )
        }

        val total48h = Math.round(((proyecciones.getOrNull(0)?.litrosEstimados ?: 0.0) + (proyecciones.getOrNull(1)?.litrosEstimados ?: 0.0)) * 10.0) / 10.0
        val total7d = Math.round(proyecciones.sumOf { it.litrosEstimados } * 10.0) / 10.0
        val confianza = if (modeloDisponible && !usoRespaldoAlgunDia) 92.4 else 60.0

        // Persistir estimación real en tabla `predicciones` (compatible con PostgreSQL TIMESTAMPTZ y SQLite)
        try {
            DatabaseConfig.obtenerConexion().use { conn ->
                val sqlInsert = """
                    INSERT INTO predicciones (id_unidad, id_modelo, fecha_inicio, litros_estimados, confianza_pct, estrategia, modelo_version)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
                conn.prepareStatement(sqlInsert).use { pstmt ->
                    pstmt.setInt(1, unidadId)
                    if (idModeloActivo != null) pstmt.setInt(2, idModeloActivo!!) else pstmt.setNull(2, java.sql.Types.INTEGER)
                    DatabaseConfig.setTimestamp(pstmt, 3, LocalDate.now(zona).atStartOfDay(zona).toInstant(), conn)
                    pstmt.setDouble(4, total7d)
                    pstmt.setDouble(5, confianza)
                    pstmt.setString(6, codigo)
                    pstmt.setString(7, versionModelo)
                    pstmt.executeUpdate()
                }
            }
        } catch (e: Exception) {
            println("[ModeloML] Nota al registrar prediccion: ${e.message}")
        }

        val hrMax = proyecciones.take(2).maxOfOrNull { it.humedadMediaPct } ?: 0.0
        val fuenteTexto = if (modeloDisponible && !usoRespaldoAlgunDia) "modelo diario real (.onnx)" else "respaldo (modelo o clima del día anterior no disponible para algún día)"
        val recomendacion = "Pronóstico con $fuenteTexto ($algoritmoModelo $versionModelo). " +
            "Humedad esperada en 48h: ${hrMax}%. Proyección aprovechable: $total48h L en 48h ($total7d L en 7 días)."

        return EstimacionHidricaResponse(
            idUnidad = unidadId,
            nombreUnidad = nombreUnidad,
            codigoEstrategia = codigo,
            nombreEstrategia = "$algoritmoModelo ($versionModelo)",
            litrosTotales48h = total48h,
            litrosTotales7Dias = total7d,
            confianzaPct = confianza,
            proyeccion = proyecciones,
            recomendacionUso = recomendacion
        )
    }

    /** sin/cos del día del año y del mes del día objetivo — igual a a3_construir_dataset_diario_pronostico.py. */
    private fun calcularFeaturesCalendario(dia: LocalDate): Map<String, Double> {
        val diaAnio = dia.dayOfYear.toDouble()
        val mes = dia.monthValue.toDouble()
        return mapOf(
            "diaAnioSin" to sin(2 * Math.PI * diaAnio / 365.25),
            "diaAnioCos" to cos(2 * Math.PI * diaAnio / 365.25),
            "mesObjetivoSin" to sin(2 * Math.PI * mes / 12),
            "mesObjetivoCos" to cos(2 * Math.PI * mes / 12)
        )
    }
}
