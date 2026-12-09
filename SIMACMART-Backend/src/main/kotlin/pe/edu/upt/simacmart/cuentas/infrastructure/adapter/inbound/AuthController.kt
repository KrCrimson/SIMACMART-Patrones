/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/cuentas/infrastructure/adapter/inbound/AuthController.kt
 * Capa / módulo ....: Infraestructura / Web · Módulo de Cuentas (Adaptador HTTP)
 * Función ..........: Expone endpoints REST /api/v1/auth/login, /api/v1/auth/me y /api/v1/auth/registro aplicando RN-07
 * Requerimientos ...: RF-13, RF-14, RF-17
 * Calidad (RNF) ....: RNF-04 (Seguridad - acceso), RNF-05 (Almacenamiento cifrado), RNF-06 (Transporte HTTPS)
 * Casos de uso .....: UC-13 Iniciar sesión como Administrador, UC-14 Iniciar sesión como Usuario, UC-17 Crear una cuenta de Usuario
 * Reglas de negocio : RN-01 (Acceso), RN-07 (Prohibición de crear nuevos administradores)
 * Patrones .........: Adapter (GoF), Front Controller HTTP
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.3 y 5.2.3 UC-13/UC-14/UC-17)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas.infrastructure.adapter.inbound

import com.google.gson.JsonObject
import pe.edu.upt.simacmart.cuentas.application.port.inbound.ActualizarCuentaComando
import pe.edu.upt.simacmart.cuentas.application.port.inbound.CrearCuentaComando
import pe.edu.upt.simacmart.cuentas.application.port.inbound.LoginComando
import pe.edu.upt.simacmart.cuentas.application.service.ServicioCuentas
import pe.edu.upt.simacmart.cuentas.domain.model.Rol
import pe.edu.upt.simacmart.shared.infrastructure.http.JsonUtils
import pe.edu.upt.simacmart.shared.infrastructure.http.ServidorHttpMonolito
import java.io.InputStreamReader

class AuthController(
    private val servicioCuentas: ServicioCuentas
) {
    fun registrarRutas(servidor: ServidorHttpMonolito) {
        servidor.registrarRuta("/api/v1/auth/login") { exchange ->
            if (exchange.requestMethod.equals("POST", ignoreCase = true)) {
                try {
                    val reader = InputStreamReader(exchange.requestBody, Charsets.UTF_8)
                    val body = JsonUtils.gson.fromJson(reader, JsonObject::class.java)
                    val usuario = body?.get("usuario")?.asString.orEmpty().trim()
                    val password = body?.get("password")?.asString.orEmpty()

                    val cuenta = servicioCuentas.ejecutar(LoginComando(usuario, password))
                    if (cuenta != null) {
                        val token = servicioCuentas.generarToken(cuenta)
                        val resp = mapOf(
                            "exito" to true,
                            "token" to token,
                            "usuario" to mapOf(
                                "id" to cuenta.idCuenta,
                                "usuario" to cuenta.usuario,
                                "nombre" to cuenta.nombreCompleto,
                                "correo" to cuenta.correo,
                                "rol" to cuenta.rol.name
                            )
                        )
                        ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(resp))
                    } else {
                        ServidorHttpMonolito.responderJson(
                            exchange,
                            401,
                            JsonUtils.gson.toJson(mapOf("exito" to false, "error" to "Credenciales incorrectas o usuario inactivo"))
                        )
                    }
                } catch (e: Exception) {
                    ServidorHttpMonolito.responderJson(
                        exchange,
                        400,
                        JsonUtils.gson.toJson(mapOf("exito" to false, "error" to "Payload JSON invalido: ${e.message}"))
                    )
                }
            } else {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
            }
        }

        servidor.registrarRuta("/api/v1/auth/me") { exchange ->
            if (exchange.requestMethod.equals("GET", ignoreCase = true)) {
                val authHeader = exchange.requestHeaders.getFirst("Authorization").orEmpty()
                val claims = servicioCuentas.verificarToken(authHeader)
                if (claims == null) {
                    ServidorHttpMonolito.responderJson(exchange, 401, """{"exito":false,"error":"Sesion no valida o expirada"}""")
                } else {
                    val resp = mapOf(
                        "exito" to true,
                        "usuario" to mapOf(
                            "id" to claims.idCuenta,
                            "usuario" to claims.usuario,
                            "nombre" to claims.nombre,
                            "rol" to claims.rol
                        )
                    )
                    ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(resp))
                }
            } else {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
            }
        }

        servidor.registrarRuta("/api/v1/auth/registro") { exchange ->
            if (exchange.requestMethod.equals("POST", ignoreCase = true)) {
                val authHeader = exchange.requestHeaders.getFirst("Authorization").orEmpty()
                val claims = servicioCuentas.verificarToken(authHeader)
                if (claims == null || claims.rol != Rol.ADMINISTRADOR.name) {
                    ServidorHttpMonolito.responderJson(
                        exchange,
                        401,
                        """{"exito":false,"error":"Se requiere sesion de ADMINISTRADOR para registrar cuentas"}"""
                    )
                    return@registrarRuta
                }

                try {
                    val reader = InputStreamReader(exchange.requestBody, Charsets.UTF_8)
                    val body = JsonUtils.gson.fromJson(reader, JsonObject::class.java)
                    val usuario = body.get("usuario")?.asString.orEmpty()
                    val nombreCompleto = body.get("nombreCompleto")?.asString.orEmpty()
                    val correo = body.get("correo")?.asString.orEmpty()
                    val password = body.get("password")?.asString.orEmpty()
                    val rolStr = body.get("rol")?.asString?.uppercase() ?: "OPERADOR"
                    if (rolStr == Rol.ADMINISTRADOR.name) {
                        ServidorHttpMonolito.responderJson(
                            exchange,
                            403,
                            """{"exito":false,"error":"RN-07: No se permite crear nuevas cuentas de ADMINISTRADOR desde el sistema"}"""
                        )
                        return@registrarRuta
                    }
                    val rol = try { Rol.valueOf(rolStr) } catch (_: Exception) { Rol.OPERADOR }
                    val nueva = servicioCuentas.ejecutar(CrearCuentaComando(usuario, nombreCompleto, correo, password, rol))

                    val resp = mapOf(
                        "exito" to true,
                        "id" to nueva.idCuenta,
                        "usuario" to nueva.usuario,
                        "rol" to nueva.rol.name
                    )
                    ServidorHttpMonolito.responderJson(exchange, 201, JsonUtils.gson.toJson(resp))
                } catch (e: Exception) {
                    ServidorHttpMonolito.responderJson(
                        exchange,
                        400,
                        JsonUtils.gson.toJson(mapOf("exito" to false, "error" to (e.message ?: "Error al registrar cuenta")))
                    )
                }
            } else {
                ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
            }
        }

        servidor.registrarRuta("/api/v1/auth/usuarios") { exchange ->
            val authHeader = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val claims = servicioCuentas.verificarToken(authHeader)
            if (claims == null || claims.rol != Rol.ADMINISTRADOR.name) {
                ServidorHttpMonolito.responderJson(
                    exchange,
                    401,
                    """{"exito":false,"error":"Se requiere sesion de ADMINISTRADOR para gestionar usuarios"}"""
                )
                return@registrarRuta
            }

            when (exchange.requestMethod.uppercase()) {
                "GET" -> {
                    val usuarios = servicioCuentas.listarTodas().map { c ->
                        mapOf(
                            "id" to c.idCuenta,
                            "usuario" to c.usuario,
                            "nombre" to c.nombreCompleto,
                            "correo" to c.correo,
                            "rol" to c.rol.name,
                            "activo" to c.activo,
                            "creadoEn" to c.creadoEn.toString()
                        )
                    }
                    ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(usuarios))
                }
                "PUT" -> {
                    try {
                        val reader = InputStreamReader(exchange.requestBody, Charsets.UTF_8)
                        val body = JsonUtils.gson.fromJson(reader, JsonObject::class.java)
                        val idCuenta = body.get("idCuenta")?.asInt
                            ?: body.get("id")?.asInt
                            ?: throw IllegalArgumentException("idCuenta requerido")
                        val usuario = body.get("usuario")?.takeIf { !it.isJsonNull }?.asString
                        val nombreCompleto = (body.get("nombreCompleto") ?: body.get("nombre"))?.takeIf { !it.isJsonNull }?.asString
                        val correo = body.get("correo")?.takeIf { !it.isJsonNull }?.asString
                        val password = body.get("password")?.takeIf { !it.isJsonNull }?.asString
                        val rolStr = body.get("rol")?.takeIf { !it.isJsonNull }?.asString?.uppercase()
                        val rol = rolStr?.let { Rol.valueOf(it) }
                        val activo = body.get("activo")?.takeIf { !it.isJsonNull }?.asBoolean

                        val actualizada = servicioCuentas.ejecutar(
                            ActualizarCuentaComando(
                                idCuenta = idCuenta,
                                usuario = usuario,
                                nombreCompleto = nombreCompleto,
                                correo = correo,
                                passwordPlano = password,
                                rol = rol,
                                activo = activo
                            )
                        )

                        val resp = linkedMapOf<String, Any>(
                            "exito" to true,
                            "usuario" to mapOf(
                                "id" to actualizada.idCuenta,
                                "usuario" to actualizada.usuario,
                                "nombre" to actualizada.nombreCompleto,
                                "correo" to actualizada.correo,
                                "rol" to actualizada.rol.name,
                                "activo" to actualizada.activo
                            )
                        )
                        if (claims.idCuenta == actualizada.idCuenta) {
                            resp["token"] = servicioCuentas.generarToken(actualizada)
                        }
                        ServidorHttpMonolito.responderJson(exchange, 200, JsonUtils.gson.toJson(resp))
                    } catch (e: Exception) {
                        ServidorHttpMonolito.responderJson(
                            exchange,
                            400,
                            JsonUtils.gson.toJson(mapOf("exito" to false, "error" to (e.message ?: "Error al actualizar cuenta")))
                        )
                    }
                }
                else -> ServidorHttpMonolito.responderJson(exchange, 405, """{"error":"Metodo no permitido"}""")
            }
        }
    }
}
