/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/cuentas/domain/model/Cuenta.kt
 * Capa / módulo ....: Dominio · Módulo de Cuentas (Entidad)
 * Función ..........: Entidad de dominio Cuenta con credenciales hasheadas, rol y estado activo
 * Requerimientos ...: RF-13, RF-14, RF-17
 * Calidad (RNF) ....: RNF-05 (Seguridad - almacenamiento cifrado)
 * Casos de uso .....: UC-13, UC-14, UC-17
 * Reglas de negocio : RN-01 (Acceso), RN-07 (Cuentas de administrador)
 * Patrones .........: Domain Entity
 * Documento ........: Informe SRS SIMACMART (Sección 5.3.4)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas.domain.model

import java.time.Instant

data class Cuenta(
    val idCuenta: Int = 0,
    val usuario: String,
    val nombreCompleto: String,
    val correo: String = "",
    val passwordHash: String,
    val rol: Rol = Rol.OPERADOR,
    val activo: Boolean = true,
    val creadoEn: Instant = Instant.now()
)
