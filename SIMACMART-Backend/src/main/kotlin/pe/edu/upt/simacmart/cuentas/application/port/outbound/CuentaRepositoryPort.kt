/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/cuentas/application/port/outbound/CuentaRepositoryPort.kt
 * Capa / módulo ....: Aplicación · Módulo de Cuentas (Puerto de Salida / Repository)
 * Función ..........: Contrato de persistencia para búsqueda y registro de cuentas de usuario y administrador
 * Requerimientos ...: RF-13, RF-14, RF-17
 * Calidad (RNF) ....: RNF-05 (Seguridad - almacenamiento cifrado)
 * Casos de uso .....: UC-13, UC-14, UC-17
 * Reglas de negocio : RN-01 (Acceso), RN-07 (Cuentas de administrador)
 * Patrones .........: Repository, Ports & Adapters (Hexagonal - Puerto de Salida)
 * Documento ........: Informe SRS SIMACMART (Sección 5.3.4)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas.application.port.outbound

import pe.edu.upt.simacmart.cuentas.domain.model.Cuenta

interface CuentaRepositoryPort {
    fun buscarPorUsuario(usuario: String): Cuenta?
    fun buscarPorId(idCuenta: Int): Cuenta?
    fun listarTodas(): List<Cuenta>
    fun guardar(cuenta: Cuenta): Int
    fun actualizar(cuenta: Cuenta): Boolean
}
