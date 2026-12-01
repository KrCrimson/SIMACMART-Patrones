/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/cuentas/application/port/inbound/AutenticarSesion.kt
 * Capa / módulo ....: Aplicación · Módulo de Cuentas (Puerto de Entrada)
 * Función ..........: Contrato para validar la vigencia criptográfica de sesiones/JWT desde otros módulos (Dashboard y SSE)
 * Requerimientos ...: RF-13, RF-14
 * Calidad (RNF) ....: RNF-04 (Seguridad - rechazo de accesos no autorizados)
 * Casos de uso .....: UC-13 Iniciar sesión como Administrador, UC-14 Iniciar sesión como Usuario
 * Reglas de negocio : RN-01 (Separación de acceso Usuario vs Administrador)
 * Patrones .........: Ports & Adapters (Hexagonal - Puerto de Entrada)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.2 y 5.2.3 UC-13/UC-14) / FD04 - Diagrama 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.cuentas.application.port.inbound

interface AutenticarSesion {
    /**
     * Verifica si una credencial de sesión / JWT o token es válida y no ha expirado.
     */
    fun sesionVigente(sesion: String): Boolean
}
