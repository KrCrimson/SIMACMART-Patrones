/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/OniRepositorio.kt
 * Capa / módulo ....: Infraestructura / Adaptadores · Módulo de Predicción (variable indiceOni del modelo diario)
 * Función ..........: Lee el índice ONI (El Niño, NOAA CPC) embebido en resources/oni_mensual.csv y lo entrega con
 *                      el mismo rezago de 3 meses que usa SIMACMART-ML (RETRASO_ONI_MESES), ya que el backend no
 *                      tiene ninguna fuente propia de este dato.
 * Requerimientos ...: RF-11
 * Reglas de negocio : RN-05 (Predicción)
 * Patrones .........: Adapter (GoF)
 * Nota .............: Tabla estática versionada (igual filosofía que el artefacto .onnx: RN-06, no se reentrena
 *                      solo, se reemplaza el archivo cuando NOAA publique datos nuevos). Fuente original:
 *                      SIMACMART-ML/datos/procesados/oni_mensual.csv (CPC NOAA, oni.ascii.txt).
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

import java.time.YearMonth

object OniRepositorio {
    private const val RETRASO_ONI_MESES = 3L

    // Trimestre móvil NOAA -> mes central (idéntico a esquema_entrada.py CENTRO_TRIMESTRE)
    private val centroTrimestre = mapOf(
        "DJF" to 1, "JFM" to 2, "FMA" to 3, "MAM" to 4, "AMJ" to 5, "MJJ" to 6,
        "JJA" to 7, "JAS" to 8, "ASO" to 9, "SON" to 10, "OND" to 11, "NDJ" to 12
    )

    // mes (YearMonth) -> valor ONI del trimestre centrado en ese mes
    private val tabla: Map<YearMonth, Double> by lazy { cargar() }

    private fun cargar(): Map<YearMonth, Double> {
        val mapa = mutableMapOf<YearMonth, Double>()
        val entrada = OniRepositorio::class.java.classLoader.getResourceAsStream("oni_mensual.csv")
            ?: return mapa
        entrada.bufferedReader().useLines { lineas ->
            lineas.drop(1).forEach { linea ->
                val cols = linea.split(",")
                if (cols.size >= 4) {
                    val trimestre = cols[0].trim()
                    val anio = cols[1].trim().toIntOrNull()
                    val oni = cols[3].trim().toDoubleOrNull()
                    val mesCentral = centroTrimestre[trimestre]
                    if (anio != null && oni != null && mesCentral != null) {
                        mapa[YearMonth.of(anio, mesCentral)] = oni
                    }
                }
            }
        }
        return mapa
    }

    /**
     * ONI ya publicado al cierre del día anterior al diaObjetivo (mismo criterio que el mensual:
     * el trimestre centrado en mesObjetivo-3 meses ya está publicado, el de mesObjetivo-2 no).
     * Si la tabla embebida no llega hasta ese mes (quedó desactualizada), usa el último valor conocido.
     */
    fun paraMes(mesObjetivo: YearMonth): Double? {
        val mesConsulta = mesObjetivo.minusMonths(RETRASO_ONI_MESES)
        tabla[mesConsulta]?.let { return it }
        return tabla.entries.maxByOrNull { it.key }?.value
    }
}
