/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/monitoreo/application/port/inbound/PuertosEntrada.kt
 * Capa / módulo ....: Aplicación · Módulo de Monitoreo (Puertos de Entrada - Diagrama 4)
 * Función ..........: Define ConsultarMonitoreo (resumenDia, historial, comparar, estadoDispositivos) y SupervisarDispositivos
 * Requerimientos ...: RF-06, RF-07, RF-08, RF-12
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-07 (Rendimiento <= 3s)
 * Casos de uso .....: UC-06 Ver dashboard, UC-07 Gráficos comparativos, UC-08 Consultar historial, UC-12 Comparar estimación vs real
 * Reglas de negocio : RN-01 (Acceso), RN-05 (Comparación con predicción)
 * Patrones .........: Ports & Adapters (Hexagonal - Puertos de Entrada)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-06..UC-08) / FD04 - Diagrama 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.monitoreo.application.port.inbound

import pe.edu.upt.simacmart.monitoreo.domain.model.*
import java.time.YearMonth

interface ConsultarMonitoreo {
    fun resumenDia(unidadId: String = "1"): ResumenDiaDTO
    fun historial(unidadId: String = "1", variable: Variable = Variable.PESO, dias: Int = 7): HistorialDTO
    fun comparar(unidadId: String = "1", mes: YearMonth = YearMonth.now()): CompararDTO
    fun estadoDispositivos(unidadId: String = "1"): List<ActividadDispositivo>
}

interface SupervisarDispositivos {
    fun verificar()
}
