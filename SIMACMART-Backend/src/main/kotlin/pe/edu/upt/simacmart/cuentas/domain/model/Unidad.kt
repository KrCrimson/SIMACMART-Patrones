/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/cuentas/domain/model/Unidad.kt
 * Capa / módulo ....: Dominio · Módulo de Cuentas / Nodos (Entidad)
 * Función ..........: Entidad de dominio Unidad que modela cada nodo atrapanieblas, sus coordenadas y capacidad de tina
 * Requerimientos ...: RF-15, RF-16
 * Calidad (RNF) ....: RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-15 Agregar un nodo, UC-16 Quitar un nodo
 * Reglas de negocio : RN-01 (Gestión de nodos por Usuario)
 * Patrones .........: Domain Entity
 * Documento ........: Informe SRS SIMACMART (Sección 5.3.1 y 5.3.4)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas.domain.model

import java.math.BigDecimal

/**
 * Entidad de dominio: Unidad Atrapanieblas.
 * Nota Ubicua: En el lenguaje de campo y red IoT se denomina "Nodo" (UC-15: Agregar nodo, UC-16: Quitar nodo).
 */
data class Unidad(
    val idUnidad: Int = 0,
    val nombre: String,
    val localidad: String,
    val latitud: BigDecimal,
    val longitud: BigDecimal,
    val capacidadTinaKg: BigDecimal? = null
)
