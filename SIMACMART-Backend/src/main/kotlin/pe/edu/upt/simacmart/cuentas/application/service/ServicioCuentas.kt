/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/cuentas/application/service/ServicioCuentas.kt
 * Capa / módulo ....: Aplicación · Módulo de Cuentas (Servicio de Aplicación)
 * Función ..........: Autenticación con BCrypt, creación de cuentas con hash seguro y emisión/validación real de JWT HMAC-SHA256
 * Requerimientos ...: RF-13, RF-14, RF-17
 * Calidad (RNF) ....: RNF-04 (Seguridad - acceso), RNF-05 (Seguridad - almacenamiento cifrado)
 * Casos de uso .....: UC-13 Iniciar sesión como Administrador, UC-14 Iniciar sesión como Usuario, UC-17 Crear una cuenta de Usuario
 * Reglas de negocio : RN-01 (Acceso), RN-07 (Cuentas de administrador)
 * Patrones .........: Application Service, Ports & Adapters (Hexagonal)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.2 y 5.2.3 UC-13/UC-14/UC-17) / FD04 - Diagrama 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas.application.service

import com.google.gson.JsonObject
import org.mindrot.jbcrypt.BCrypt
import pe.edu.upt.simacmart.cuentas.application.port.inbound.*
import pe.edu.upt.simacmart.cuentas.application.port.outbound.CuentaRepositoryPort
import pe.edu.upt.simacmart.cuentas.domain.model.Cuenta
import pe.edu.upt.simacmart.cuentas.domain.model.Rol
import pe.edu.upt.simacmart.shared.infrastructure.http.JsonUtils
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class SesionClaims(
    val idCuenta: Int,
    val usuario: String,
    val nombre: String,
    val rol: String,
    val expiraEn: Long
)

class ServicioCuentas(
    private val cuentaRepo: CuentaRepositoryPort,
    private val jwtSecret: String = System.getenv("JWT_SECRET")?.takeIf { it.length >= 16 }
        ?: "simacmart-upt-pachia-dev-secret-change-in-production-2026"
) : LoginUseCase, CrearCuentaUseCase, ListarCuentasUseCase, ActualizarCuentaUseCase, AutenticarSesion {

    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    override fun ejecutar(comando: LoginComando): Cuenta? {
        val cuenta = cuentaRepo.buscarPorUsuario(comando.usuario.trim()) ?: return null
        if (!cuenta.activo) return null
        return try {
            if (BCrypt.checkpw(comando.passwordPlano, cuenta.passwordHash)) cuenta else null
        } catch (_: Exception) {
            null
        }
    }

    override fun ejecutar(comando: CrearCuentaComando): Cuenta {
        require(comando.usuario.isNotBlank()) { "El usuario es obligatorio." }
        require(comando.passwordPlano.length >= 6) { "La contraseña debe tener al menos 6 caracteres." }
        val hash = BCrypt.hashpw(comando.passwordPlano, BCrypt.gensalt(10))
        val nueva = Cuenta(
            usuario = comando.usuario.trim(),
            nombreCompleto = comando.nombreCompleto.trim(),
            correo = comando.correo.trim(),
            passwordHash = hash,
            rol = comando.rol
        )
        val id = cuentaRepo.guardar(nueva)
        require(id > 0) { "No se pudo crear la cuenta (usuario o correo duplicado)." }
        return nueva.copy(idCuenta = id)
    }

    override fun listarTodas(): List<Cuenta> = cuentaRepo.listarTodas()

    override fun ejecutar(comando: ActualizarCuentaComando): Cuenta {
        val actual = cuentaRepo.buscarPorId(comando.idCuenta)
            ?: throw IllegalArgumentException("Cuenta #${comando.idCuenta} no encontrada.")

        val nuevoUsuario = comando.usuario?.trim()?.takeIf { it.isNotBlank() } ?: actual.usuario
        val nuevoNombre = comando.nombreCompleto?.trim()?.takeIf { it.isNotBlank() } ?: actual.nombreCompleto
        val nuevoCorreo = comando.correo?.trim()?.takeIf { it.isNotBlank() } ?: actual.correo

        val nuevoRol = comando.rol ?: actual.rol
        if (actual.rol != Rol.ADMINISTRADOR && nuevoRol == Rol.ADMINISTRADOR) {
            throw IllegalArgumentException("RN-07: No se permite promover usuarios a ADMINISTRADOR.")
        }
        if (actual.rol == Rol.ADMINISTRADOR && nuevoRol != Rol.ADMINISTRADOR) {
            throw IllegalArgumentException("No se puede cambiar el rol del ADMINISTRADOR principal.")
        }

        val nuevoActivo = comando.activo ?: actual.activo
        if (actual.rol == Rol.ADMINISTRADOR && !nuevoActivo) {
            throw IllegalArgumentException("No se puede desactivar la cuenta de ADMINISTRADOR.")
        }

        val nuevoHash = if (!comando.passwordPlano.isNullOrBlank()) {
            require(comando.passwordPlano.length >= 6) { "La contraseña debe tener al menos 6 caracteres." }
            BCrypt.hashpw(comando.passwordPlano, BCrypt.gensalt(10))
        } else {
            actual.passwordHash
        }

        val actualizada = actual.copy(
            usuario = nuevoUsuario,
            nombreCompleto = nuevoNombre,
            correo = nuevoCorreo,
            passwordHash = nuevoHash,
            rol = nuevoRol,
            activo = nuevoActivo
        )
        require(cuentaRepo.actualizar(actualizada)) {
            "No se pudo actualizar la cuenta (usuario o correo duplicado)."
        }
        return actualizada
    }

    /**
     * Emite un JWT estándar firmado con HMAC-SHA256 (HS256) y vencimiento configurable.
     */
    fun generarToken(cuenta: Cuenta, ttlSegundos: Long = 86_400L): String {
        val ahora = Instant.now().epochSecond
        val exp = ahora + ttlSegundos

        val headerJson = """{"alg":"HS256","typ":"JWT"}"""
        val payloadMap = linkedMapOf(
            "sub" to cuenta.usuario,
            "uid" to cuenta.idCuenta,
            "name" to cuenta.nombreCompleto,
            "rol" to cuenta.rol.name,
            "iat" to ahora,
            "exp" to exp
        )
        val payloadJson = JsonUtils.gson.toJson(payloadMap)

        val headerB64 = encoder.encodeToString(headerJson.toByteArray(StandardCharsets.UTF_8))
        val payloadB64 = encoder.encodeToString(payloadJson.toByteArray(StandardCharsets.UTF_8))
        val signingInput = "$headerB64.$payloadB64"
        val signatureB64 = firmarHmacSha256(signingInput)

        return "$signingInput.$signatureB64"
    }

    /**
     * Valida firma criptográfica HS256 y expiración de un token JWT.
     */
    fun verificarToken(sesion: String): SesionClaims? {
        if (sesion.isBlank()) return null
        val token = if (sesion.startsWith("Bearer ", ignoreCase = true)) {
            sesion.substring(7).trim()
        } else {
            sesion.trim()
        }

        val partes = token.split(".")
        if (partes.size != 3) return null

        val signingInput = "${partes[0]}.${partes[1]}"
        val firmaEsperada = firmarHmacSha256(signingInput)
        val firmaRecibida = partes[2]

        if (!MessageDigest.isEqual(
                firmaEsperada.toByteArray(StandardCharsets.UTF_8),
                firmaRecibida.toByteArray(StandardCharsets.UTF_8)
            )
        ) {
            return null
        }

        return try {
            val payloadBytes = decoder.decode(partes[1])
            val payload = JsonUtils.gson.fromJson(String(payloadBytes, StandardCharsets.UTF_8), JsonObject::class.java)
            val exp = payload.get("exp")?.asLong ?: return null
            if (Instant.now().epochSecond >= exp) return null

            SesionClaims(
                idCuenta = payload.get("uid")?.asInt ?: 0,
                usuario = payload.get("sub")?.asString ?: return null,
                nombre = payload.get("name")?.asString ?: "",
                rol = payload.get("rol")?.asString ?: "OPERADOR",
                expiraEn = exp
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Implementación del puerto AutenticarSesion (Diagrama 4: Dashboard).
     */
    override fun sesionVigente(sesion: String): Boolean {
        return verificarToken(sesion) != null
    }

    private fun firmarHmacSha256(data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(jwtSecret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        val raw = mac.doFinal(data.toByteArray(StandardCharsets.UTF_8))
        return encoder.encodeToString(raw)
    }
}
