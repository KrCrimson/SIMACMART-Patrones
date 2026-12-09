/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/test/kotlin/pe/edu/upt/simacmart/cuentas/ServicioCuentasTest.kt
 * Capa / módulo ....: Pruebas Unitarias · Módulo de Cuentas
 * Función ..........: Verifica autenticación con BCrypt para credenciales válidas, contraseña incorrecta y usuario inexistente
 * Requerimientos ...: RF-13, RF-14
 * Calidad (RNF) ....: RNF-04 (Seguridad - acceso), RNF-05 (Seguridad - contraseñas cifradas)
 * Casos de uso .....: UC-13 Iniciar sesión como Administrador, UC-14 Iniciar sesión como Usuario
 * Reglas de negocio : RN-01 (Acceso)
 * Patrones .........: Unit Testing (JUnit 5 + Fake Repository)
 * Documento ........: Informe SRS SIMACMART (Sección 4.2 RNF-04/RNF-05 y 5.2.3 UC-13/UC-14)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.mindrot.jbcrypt.BCrypt
import pe.edu.upt.simacmart.cuentas.application.port.inbound.ActualizarCuentaComando
import pe.edu.upt.simacmart.cuentas.application.port.inbound.LoginComando
import pe.edu.upt.simacmart.cuentas.application.port.outbound.CuentaRepositoryPort
import pe.edu.upt.simacmart.cuentas.application.service.ServicioCuentas
import pe.edu.upt.simacmart.cuentas.domain.model.Cuenta
import pe.edu.upt.simacmart.cuentas.domain.model.Rol

class FakeCuentaRepository : CuentaRepositoryPort {
    private val cuentas = mutableListOf<Cuenta>()

    fun agregar(cuenta: Cuenta) { cuentas.add(cuenta) }

    override fun buscarPorUsuario(usuario: String): Cuenta? {
        return cuentas.find { it.usuario.equals(usuario, ignoreCase = true) }
    }

    override fun buscarPorId(idCuenta: Int): Cuenta? {
        return cuentas.find { it.idCuenta == idCuenta }
    }

    override fun listarTodas(): List<Cuenta> = cuentas.toList()

    override fun guardar(cuenta: Cuenta): Int {
        val id = cuentas.size + 1
        cuentas.add(cuenta.copy(idCuenta = id))
        return id
    }

    override fun actualizar(cuenta: Cuenta): Boolean {
        val idx = cuentas.indexOfFirst { it.idCuenta == cuenta.idCuenta }
        if (idx < 0) return false
        cuentas[idx] = cuenta
        return true
    }
}

class ServicioCuentasTest {

    @Test
    fun `debe autenticar exitosamente con credenciales validas`() {
        val fakeRepo = FakeCuentaRepository()
        val hash = BCrypt.hashpw("admin123", BCrypt.gensalt(10))
        fakeRepo.agregar(Cuenta(idCuenta = 1, usuario = "admin", nombreCompleto = "Admin", correo = "a@a.com", passwordHash = hash, rol = Rol.ADMINISTRADOR))

        val servicio = ServicioCuentas(fakeRepo)
        val resultado = servicio.ejecutar(LoginComando(usuario = "admin", passwordPlano = "admin123"))

        assertNotNull(resultado)
        assertEquals("admin", resultado?.usuario)
        assertEquals(Rol.ADMINISTRADOR, resultado?.rol)
    }

    @Test
    fun `debe rechazar autenticacion si la contrasena es incorrecta`() {
        val fakeRepo = FakeCuentaRepository()
        val hash = BCrypt.hashpw("admin123", BCrypt.gensalt(10))
        fakeRepo.agregar(Cuenta(idCuenta = 1, usuario = "admin", nombreCompleto = "Admin", correo = "a@a.com", passwordHash = hash, rol = Rol.ADMINISTRADOR))

        val servicio = ServicioCuentas(fakeRepo)
        val resultado = servicio.ejecutar(LoginComando(usuario = "admin", passwordPlano = "clave_invalida"))

        assertNull(resultado)
    }

    @Test
    fun `debe rechazar autenticacion si el usuario no existe`() {
        val fakeRepo = FakeCuentaRepository()
        val servicio = ServicioCuentas(fakeRepo)
        val resultado = servicio.ejecutar(LoginComando(usuario = "fantasma", passwordPlano = "123456"))

        assertNull(resultado)
    }

    @Test
    fun `debe listar todas las cuentas y permitir editar al administrador`() {
        val fakeRepo = FakeCuentaRepository()
        val hash = BCrypt.hashpw("admin123", BCrypt.gensalt(10))
        fakeRepo.agregar(Cuenta(idCuenta = 1, usuario = "admin", nombreCompleto = "Admin", correo = "a@a.com", passwordHash = hash, rol = Rol.ADMINISTRADOR))
        fakeRepo.agregar(Cuenta(idCuenta = 2, usuario = "operador", nombreCompleto = "Op", correo = "o@a.com", passwordHash = hash, rol = Rol.OPERADOR))

        val servicio = ServicioCuentas(fakeRepo)
        assertEquals(2, servicio.listarTodas().size)

        val editado = servicio.ejecutar(
            ActualizarCuentaComando(
                idCuenta = 1,
                usuario = "sebastian",
                nombreCompleto = "Sebastian Arce",
                correo = "sebastian@simacmart.upt.pe",
                passwordPlano = "nuevaClave123"
            )
        )
        assertEquals("sebastian", editado.usuario)
        assertEquals("Sebastian Arce", editado.nombreCompleto)
        assertNotNull(servicio.ejecutar(LoginComando("sebastian", "nuevaClave123")))
    }
}
