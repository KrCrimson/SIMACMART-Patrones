/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/monitoreo/application/service/ServicioConsultaMonitoreo.kt
 * Capa / módulo ....: Aplicación · Módulo de Monitoreo (Servicio de Consulta y Subject Observer)
 * Función ..........: ServicioConsultaMonitoreo (KPIs, historial y comparativa real) y SupervisorDispositivos (detección de nodos desactualizados)
 * Requerimientos ...: RF-06, RF-07, RF-08, RF-12
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-07 (Rendimiento <= 3s)
 * Casos de uso .....: UC-06 Ver el dashboard del día actual (incl. nodo desactualizado), UC-07, UC-08, UC-12
 * Reglas de negocio : RN-05 (Comparación estimación vs real)
 * Patrones .........: Application Service, Observer - Subject (GoF), Ports & Adapters
 * Documento ........: Informe SRS SIMACMART (Sección 4.1 y 5.2.3 UC-06..UC-08) / FD04 - Diagrama 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.monitoreo.application.service

import pe.edu.upt.simacmart.monitoreo.application.port.inbound.ConsultarMonitoreo
import pe.edu.upt.simacmart.monitoreo.application.port.inbound.SupervisarDispositivos
import pe.edu.upt.simacmart.monitoreo.application.port.outbound.ConsultaActividadDispositivos
import pe.edu.upt.simacmart.monitoreo.application.port.outbound.ConsultaMonitoreoQuery
import pe.edu.upt.simacmart.monitoreo.application.port.outbound.ObservadorMonitoreo
import pe.edu.upt.simacmart.monitoreo.domain.model.*
import pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.outbound.JdbcConsultaMonitoreoQuery
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import java.time.Clock
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Servicio de Aplicación para el Dashboard de Monitoreo según Diagrama 4 (datos 100% reales de BD).
 */
class ServicioConsultaMonitoreo(
    private val consulta: ConsultaMonitoreoQuery,
    private val actividad: ConsultaActividadDispositivos,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zona: ZoneId = ZoneId.of("America/Lima")
) : ConsultarMonitoreo {

    override fun resumenDia(unidadId: String): ResumenDiaDTO {
        val unidadInfo = consulta.unidadActiva(unidadId)
        val captacionHoy = consulta.captacionDelDia(unidadId)
        val mediciones = consulta.ultimasMediciones(unidadId)
        val estadoCalc = consulta.estadoCalculo(unidadId)
        val dispositivos = actividad.consultarPorUnidad(unidadId)

        val pesoKg = mediciones["pesoKg"]
        val tempC = mediciones["temperaturaC"]
        val humPct = mediciones["humedadPct"]
        val vientoMs = mediciones["vientoMs"]
        val radWm2 = mediciones["radiacionWm2"]
        val lluviaMm = mediciones["lluviaMm"]
        val bateriaV = mediciones["bateriaV"]

        val puntoRocio = if (tempC != null && humPct != null) {
            Math.round((tempC - ((100.0 - humPct) / 5.0)) * 10.0) / 10.0
        } else {
            null
        }

        val (vaciadosCount, ultimoVaciado) = if (consulta is JdbcConsultaMonitoreoQuery) {
            consulta.resumenVaciados(unidadId)
        } else {
            0 to null
        }

        return ResumenDiaDTO(
            idUnidad = unidadId,
            nombreUnidad = unidadInfo?.get("nombre") ?: "Unidad #$unidadId",
            localidad = unidadInfo?.get("localidad") ?: "",
            capacidadTinaKg = unidadInfo?.get("capacidadTinaKg")?.toDoubleOrNull() ?: 50.0,
            captacionLitrosHoy = captacionHoy,
            litrosHoy = captacionHoy,
            pesoActualKg = pesoKg,
            pesoActualBalanzaKg = pesoKg,
            bateriaV = bateriaV,
            temperaturaC = tempC,
            humedadPct = humPct,
            vientoMs = vientoMs,
            radiacionWm2 = radWm2,
            lluviaMm = lluviaMm,
            puntoRocioC = puntoRocio,
            vaciadosRegistrados = vaciadosCount,
            ultimoVaciado = ultimoVaciado,
            tieneDatosBalanza = pesoKg != null,
            tieneDatosEstacion = tempC != null || humPct != null || vientoMs != null || radWm2 != null,
            motorBd = DatabaseConfig.motorActual().name,
            estadoCalculo = estadoCalc,
            dispositivos = dispositivos
        )
    }

    override fun historial(unidadId: String, variable: Variable, dias: Int): HistorialDTO {
        val puntos = consulta.serie(variable, unidadId, dias)
        return HistorialDTO(
            unidadId = unidadId,
            variable = variable.name,
            puntos = puntos
        )
    }

    override fun comparar(unidadId: String, mes: YearMonth): CompararDTO {
        val eval = consulta.ultimaEvaluacion(unidadId)
        val reales = eval?.litrosTotales ?: 0.0
        val metaML = eval?.litrosEsperados ?: 0.0
        val desv = if (metaML > 0.0) ((reales - metaML) / metaML) * 100.0 else 0.0

        return CompararDTO(
            unidadId = unidadId,
            mesObjetivo = mes.toString(),
            litrosRealesCosechados = reales,
            litrosMetaProyectadosML = metaML,
            desviacionPct = Math.round(desv * 10.0) / 10.0
        )
    }

    override fun estadoDispositivos(unidadId: String): List<ActividadDispositivo> {
        return actividad.consultarPorUnidad(unidadId)
    }
}

/**
 * Sujeto Concreto (Subject) del Patrón Observer para supervisión de nodos IoT.
 */
class SupervisorDispositivos(
    private val actividad: ConsultaActividadDispositivos,
    private val clock: Clock = Clock.systemDefaultZone()
) : SupervisarDispositivos {

    private val observadores = CopyOnWriteArrayList<ObservadorMonitoreo>()
    private val estadosPrevios = ConcurrentHashMap<String, TipoAlerta>()

    fun suscribir(observador: ObservadorMonitoreo) {
        if (!observadores.contains(observador)) {
            observadores.add(observador)
        }
    }

    fun cancelar(observador: ObservadorMonitoreo) {
        observadores.remove(observador)
    }

    override fun verificar() {
        val ahora = clock.instant()
        val lista = try {
            actividad.consultarActivos()
        } catch (e: Exception) {
            println("[SupervisorDispositivos] Fallo de consulta no demuestra silencio: ${e.message}")
            return
        }

        for (disp in lista) {
            val silenciado = disp.estaSilenciado(ahora)
            val estadoActual = if (silenciado) TipoAlerta.SIN_REPORTE else TipoAlerta.RESTABLECIDO
            val estadoAnterior = estadosPrevios[disp.dispositivoId]

            if (estadoAnterior != null && estadoAnterior != estadoActual) {
                val alerta = AlertaDispositivo(
                    unidadId = disp.unidadId,
                    dispositivoId = disp.dispositivoId,
                    tipo = estadoActual,
                    instante = ahora
                )
                notificar(alerta)
            }
            estadosPrevios[disp.dispositivoId] = estadoActual
        }
    }

    private fun notificar(alerta: AlertaDispositivo) {
        for (obs in observadores) {
            try {
                obs.alCambiarEstado(alerta)
            } catch (e: Exception) {
                println("[SupervisorDispositivos] Excepción aislada en observador: ${e.message}")
            }
        }
    }
}
