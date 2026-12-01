/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/shared/domain/Resultado.kt
 * Capa / módulo ....: Shared / Dominio Transversal
 * Función ..........: Envoltorio genérico Resultado<T> para respuestas estructuradas de casos de uso
 * Requerimientos ...: RF-01 al RF-17
 * Calidad (RNF) ....: RNF-02 (Integridad)
 * Casos de uso .....: UC-01 al UC-17
 * Reglas de negocio : Transversal
 * Patrones .........: Result / Value Object
 * Documento ........: Informe SRS SIMACMART / FD04 - SAD SIMACMART
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.shared.domain

data class Resultado<T>(
    val exito: Boolean,
    val mensaje: String,
    val datos: T? = null
)
