/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/application/port/inbound/IngestarLectura.kt
 * Capa / módulo ....: Aplicación · Módulo de Ingesta (Puerto de Entrada)
 * Función ..........: Puerto hexagonal principal de ingesta de lecturas heterogéneas (Balanza ESP32 y Estación Ecowitt)
 * Requerimientos ...: RF-01, RF-02, RF-03, RF-04
 * Calidad (RNF) ....: RNF-01 (Disponibilidad), RNF-04 (Seguridad - acceso), RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-01 Recibir lectura de la balanza, UC-02 Obtener datos de Ecowitt, UC-03 Guardar datos, UC-04 Marcar anómalas
 * Reglas de negocio : RN-03 (Lecturas inválidas), RN-04 (Duplicados)
 * Patrones .........: Ports & Adapters (Hexagonal - Puerto de Entrada)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-01..UC-04) / FD04 - Diagrama 1
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.application.port.inbound

import pe.edu.upt.simacmart.ingesta.domain.model.DatosLectura
import pe.edu.upt.simacmart.ingesta.domain.model.ResultadoIngesta

interface IngestarLectura {
    fun ejecutar(datos: DatosLectura, credencial: String): ResultadoIngesta
}
