/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/cuentas/application/port/inbound/CuentasUseCases.kt
 * Capa / módulo ....: Aplicación · Módulo de Cuentas (Puertos de Entrada y Comandos)
 * Función ..........: Define casos de uso LoginUseCase, CrearCuentaUseCase y comandos LoginComando y CrearCuentaComando
 * Requerimientos ...: RF-13, RF-14, RF-17
 * Calidad (RNF) ....: RNF-04 (Seguridad - acceso), RNF-05 (Seguridad - almacenamiento cifrado)
 * Casos de uso .....: UC-13 Iniciar sesión como Administrador, UC-14 Iniciar sesión como Usuario, UC-17 Crear una cuenta de Usuario
 * Reglas de negocio : RN-01 (Acceso), RN-07 (Límite de cuentas administrador)
 * Patrones .........: Ports & Adapters (Hexagonal - Puertos de Entrada), Command DTO
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.3 y 5.2.3 UC-13/UC-14/UC-17)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas.application.port.inbound

import pe.edu.upt.simacmart.cuentas.domain.model.Cuenta
import pe.edu.upt.simacmart.cuentas.domain.model.Rol

data class LoginComando(
    val usuario: String,
    val passwordPlano: String
)

data class CrearCuentaComando(
    val usuario: String,
    val nombreCompleto: String,
    val correo: String,
    val passwordPlano: String,
    val rol: Rol
)

data class ActualizarCuentaComando(
    val idCuenta: Int,
    val usuario: String? = null,
    val nombreCompleto: String? = null,
    val correo: String? = null,
    val passwordPlano: String? = null,
    val rol: Rol? = null,
    val activo: Boolean? = null
)

interface LoginUseCase {
    fun ejecutar(comando: LoginComando): Cuenta?
}

interface CrearCuentaUseCase {
    fun ejecutar(comando: CrearCuentaComando): Cuenta
}

interface ListarCuentasUseCase {
    fun listarTodas(): List<Cuenta>
}

interface ActualizarCuentaUseCase {
    fun ejecutar(comando: ActualizarCuentaComando): Cuenta
}
