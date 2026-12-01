/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/application/port/outbound/VerificarDispositivo.kt
 * Capa / módulo ....: Aplicación · Módulo de Ingesta (Puerto de Salida)
 * Función ..........: Contrato para autenticar dispositivos IoT activos mediante credencial y resolver su unidad asociada
 * Requerimientos ...: RF-01, RF-02, RF-16
 * Calidad (RNF) ....: RNF-04 (Seguridad - rechazo de envíos no autorizados), RNF-05 (Claves cifradas)
 * Casos de uso .....: UC-01 Recibir lectura de la balanza, UC-02 Obtener datos de Ecowitt, UC-16 Quitar un nodo
 * Reglas de negocio : RN-01 (Acceso y revocación de nodos)
 * Patrones .........: Ports & Adapters (Hexagonal - Puerto de Salida)
 * Documento ........: Informe SRS SIMACMART (Sección 4.2 y 5.2.3 UC-01/UC-16) / FD04 - Diagrama 1
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.application.port.outbound

interface VerificarDispositivo {
    /**
     * Valida la credencial del dispositivo externo.
     * Retorna el identificador interno si es válido, o lanza excepción / retorna vacío si falla.
     */
    fun autorizar(dispositivoExterno: String, credencial: String): String

    /**
     * Resuelve el id_unidad al cual pertenece el dispositivo autorizado.
     */
    fun obtenerUnidadId(dispositivoId: String): Int = 1
}
