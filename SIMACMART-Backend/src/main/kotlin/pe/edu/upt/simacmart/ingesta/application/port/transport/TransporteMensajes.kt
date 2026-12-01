/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/application/port/transport/TransporteMensajes.kt
 * Capa / módulo ....: Aplicación · Módulo de Ingesta (Puerto de Transporte / Observer)
 * Función ..........: Define interfaces TransporteMensajes y ObservadorMensaje para desacoplar la red MQTT del dominio
 * Requerimientos ...: RF-01, RF-02
 * Calidad (RNF) ....: RNF-01 (Disponibilidad), RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-01 Recibir lectura de la balanza, UC-02 Obtener datos de la estación Ecowitt
 * Reglas de negocio : RN-04 (Confirmación / idempotencia en reintentos)
 * Patrones .........: Observer (GoF), Facade (contrato), Ports & Adapters
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 4.2) / FD04 - Diagrama 1
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.application.port.transport

interface ObservadorMensaje {
    fun alRecibir(tema: String, contenido: ByteArray)
}

interface TransporteMensajes {
    fun suscribir(tema: String, observador: ObservadorMensaje)
    fun publicar(tema: String, contenido: ByteArray)
}
