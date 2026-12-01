/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/monitoreo/domain/model/MonitoreoModelos.kt
 * Capa / módulo ....: Dominio · Módulo de Monitoreo (Entidades y DTOs)
 * Función ..........: ActividadDispositivo (plazoVencimiento y estaSilenciado = 2x intervalo), AlertaDispositivo, Variable y DTOs de dashboard/nodos
 * Requerimientos ...: RF-06, RF-07, RF-08, RF-15, RF-16
 * Calidad (RNF) ....: RNF-03 (Fidelidad), RNF-07 (Rendimiento)
 * Casos de uso .....: UC-06 (Excepción nodo desactualizado), UC-07, UC-08, UC-15, UC-16
 * Reglas de negocio : RN-01 (Gestión de nodos)
 * Patrones .........: Domain Entity, Value Object, DTO
 * Documento ........: Informe SRS SIMACMART (Sección 5.2.3 UC-06..UC-08 y UC-15/UC-16) / FD04 - Diagrama 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.monitoreo.domain.model

import java.time.Duration
import java.time.Instant

enum class TipoAlerta { SIN_REPORTE, RESTABLECIDO }

enum class Variable { PESO, TEMPERATURA, HUMEDAD, VIENTO, RADIACION, LLUVIA }

/**
 * Entidad de Dominio que modela la actividad y salud de un nodo de campo.
 */
data class ActividadDispositivo(
    val dispositivoId: String,
    val unidadId: String,
    val activadoEn: Instant,
    val ultimoReporte: Instant?,
    val ultimaMedicion: Instant?,
    val intervaloEsperado: Duration = Duration.ofMinutes(5),
    val codigo: String = "",
    val tipo: String = ""
) {
    /**
     * Plazo máximo antes de considerar silencio (2 x intervalo = 10 minutos).
     */
    fun plazoVencimiento(): Instant {
        val base = ultimoReporte ?: activadoEn
        return base.plus(intervaloEsperado.multipliedBy(2))
    }

    /**
     * Retorna true si ha superado el plazo de vencimiento (2 × intervalo desde último reporte o activación).
     * Alineado exactamente al Diagrama 4 (`Dominio::ActividadDispositivo`).
     */
    fun estaSilenciado(ahora: Instant = Instant.now()): Boolean {
        return ahora.isAfter(plazoVencimiento())
    }
}

/**
 * Evento de alerta de salud de nodo emitido por el Supervisor.
 */
data class AlertaDispositivo(
    val unidadId: String,
    val dispositivoId: String,
    val tipo: TipoAlerta,
    val instante: Instant = Instant.now()
)

data class EstadoCalculoDTO(
    val unidadId: String,
    val ultimaCaptacionCalculada: Instant?,
    val pendienteMasAntiguo: Instant?,
    val estado: String = "SIN_DATOS"
)

data class PuntoSerieDto(
    val fechaHora: String,
    val valor: Double
)

data class EvaluacionDto(
    val unidadId: String,
    val litrosTotales: Double,
    val litrosEsperados: Double,
    val rendimientoPct: Double,
    val fechaCalculo: Instant = Instant.now()
)

data class ResumenDiaDTO(
    val idUnidad: String,
    val nombreUnidad: String,
    val localidad: String,
    val capacidadTinaKg: Double = 50.0,
    val captacionLitrosHoy: Double,
    val litrosHoy: Double = captacionLitrosHoy,
    val pesoActualKg: Double?,
    val pesoActualBalanzaKg: Double? = pesoActualKg,
    val bateriaV: Double? = null,
    val temperaturaC: Double?,
    val humedadPct: Double?,
    val vientoMs: Double?,
    val radiacionWm2: Double?,
    val lluviaMm: Double? = null,
    val puntoRocioC: Double? = null,
    val vaciadosRegistrados: Int = 0,
    val ultimoVaciado: String? = null,
    val tieneDatosBalanza: Boolean = false,
    val tieneDatosEstacion: Boolean = false,
    val motorBd: String = "SQLITE",
    val estadoCalculo: EstadoCalculoDTO,
    val dispositivos: List<ActividadDispositivo>
)

data class HistorialDTO(
    val unidadId: String,
    val variable: String,
    val puntos: List<PuntoSerieDto>
)

data class RegistroHistorialDto(
    val fechaHora: String,
    val idUnidad: Int,
    val nombreUnidad: String,
    val pesoKg: Double?,
    val litrosCaptados: Double?,
    val humedadPct: Double?,
    val temperaturaC: Double?,
    val vientoMs: Double?,
    val radiacionWm2: Double?,
    val valida: Boolean
)

data class TramoHorarioDto(
    val etiqueta: String,
    val litros: Double
)

data class SerieUnidadComparativaDto(
    val idUnidad: Int,
    val nombreUnidad: String,
    val valores: List<Double>
)

data class ComparativaUnidadesDto(
    val etiquetas: List<String>,
    val series: List<SerieUnidadComparativaDto>
)

data class CompararDTO(
    val unidadId: String,
    val mesObjetivo: String,
    val litrosRealesCosechados: Double,
    val litrosMetaProyectadosML: Double,
    val desviacionPct: Double
)

data class DispositivoEstadoDto(
    val idDispositivo: Int,
    val idUnidad: Int,
    val codigo: String,
    val tipo: String,
    val activo: Boolean,
    val ultimoReporte: String?,
    val silenciado: Boolean
)

data class UnidadConDispositivosDto(
    val idUnidad: Int,
    val nombre: String,
    val localidad: String,
    val latitud: Double,
    val longitud: Double,
    val capacidadTinaKg: Double,
    val activo: Boolean,
    val dispositivos: List<DispositivoEstadoDto>
)
