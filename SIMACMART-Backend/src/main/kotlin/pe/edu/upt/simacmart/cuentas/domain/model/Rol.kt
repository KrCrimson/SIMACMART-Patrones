/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/cuentas/domain/model/Rol.kt
 * Capa / módulo ....: Dominio · Módulo de Cuentas (Value Object / Enum)
 * Función ..........: Define los roles de acceso del sistema (ADMINISTRADOR, OPERADOR, INVESTIGADOR)
 * Requerimientos ...: RF-13, RF-14, RF-17
 * Calidad (RNF) ....: RNF-04 (Seguridad - acceso)
 * Casos de uso .....: UC-13, UC-14, UC-17
 * Reglas de negocio : RN-01 (Acceso), RN-07 (Cuentas de administrador)
 * Patrones .........: Value Object
 * Documento ........: Informe SRS SIMACMART (Sección 4.3 y 5.1)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas.domain.model

enum class Rol {
    ADMINISTRADOR,
    OPERADOR,
    INVESTIGADOR
}
