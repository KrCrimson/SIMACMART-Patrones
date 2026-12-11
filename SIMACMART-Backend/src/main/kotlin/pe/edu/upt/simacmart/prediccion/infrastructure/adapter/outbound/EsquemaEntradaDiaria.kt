/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/prediccion/infrastructure/adapter/outbound/EsquemaEntradaDiaria.kt
 * Capa / módulo ....: Infraestructura / Adaptadores · Módulo de Predicción (esquema del modelo DIARIO)
 * Función ..........: Orden exacto de las 18 variables que espera el .onnx diario (mismo contrato que
 *                      SIMACMART-ML/anexos/a6_entrenar_exportar_diario_backend.py, variable `feats`).
 * Reglas de negocio : RN-06 (el backend rechaza un modelo de un esquema que no reconoce)
 * Patrones .........: Adapter (GoF) — mapea EntradaPrediccion.variables (Map) al tensor ordenado del .onnx
 * =========================================================================================
 */
package pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound

object EsquemaEntradaDiaria {
    const val VERSION = "v1-diario"

    /** Mismo orden que `feats` en a6_entrenar_exportar_diario_backend.py — no reordenar sin re-exportar el modelo. */
    val ORDEN = listOf(
        "temp_media_c_ayer", "temp_min_c_ayer", "hr_media_pct_ayer", "hr_max_pct_ayer",
        "dif_t_td_min_ayer", "viento_medio_ms_ayer", "viento_u_medio_ayer", "viento_v_medio_ayer",
        "presion_media_hpa_ayer", "radiacion_media_wm2_ayer", "nub_baja_media_pct_ayer",
        "nub_baja_max_pct_ayer", "precipitacion_mm_ayer", "diaAnioSin", "diaAnioCos",
        "mesObjetivoSin", "mesObjetivoCos", "indiceOni"
    )
}
