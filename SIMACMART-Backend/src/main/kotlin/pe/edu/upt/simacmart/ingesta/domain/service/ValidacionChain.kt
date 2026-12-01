/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/domain/service/ValidacionChain.kt
 * Capa / módulo ....: Dominio · Módulo de Ingesta (Servicios de Validación)
 * Función ..........: Implementa ValidacionHandler (Template Method), CamposHandler, FechaHandler(Clock), RangosHandler y VariableDominio.admite()
 * Requerimientos ...: RF-04
 * Calidad (RNF) ....: RNF-02 (Integridad), RNF-03 (Fidelidad), RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-04 Marcar una lectura anómala
 * Reglas de negocio : RN-03 (Lecturas fuera de rango marcadas como inválidas sin eliminarse)
 * Patrones .........: Chain of Responsibility (GoF), Template Method (GoF)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.3 y 5.2.3 UC-04) / FD04 - Diagrama 1
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.domain.service

import pe.edu.upt.simacmart.ingesta.domain.model.Lectura
import java.math.BigDecimal
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Entidad de Dominio `Variable` según Diagrama 1 (Ingesta).
 * Define unidad física, tipo de agregación y rango admisible [minimo, maximo].
 */
data class VariableDominio(
    val codigo: String,
    val unidad: String,
    val minimo: BigDecimal?,
    val maximo: BigDecimal?,
    val agregacion: String = "PROMEDIO"
) {
    fun admite(valor: BigDecimal): Boolean {
        if (minimo != null && valor < minimo) return false
        if (maximo != null && valor > maximo) return false
        return true
    }
}

/**
 * Patrón Chain of Responsibility + Template Method (GoF - Diagrama 1):
 * `validar(lectura)` actúa como método plantilla `{leaf}` que invoca `aplicar(lectura)`
 * y delega al eslabón `siguiente`.
 */
abstract class ValidacionHandler {
    protected var siguiente: ValidacionHandler? = null

    fun establecerSiguiente(siguiente: ValidacionHandler) {
        this.siguiente = siguiente
    }

    fun validar(lectura: Lectura) {
        aplicar(lectura)
        siguiente?.validar(lectura)
    }

    protected abstract fun aplicar(lectura: Lectura): Boolean
}

/**
 * Alias de compatibilidad para cualquier referencia a BaseValidacionHandler.
 */
typealias BaseValidacionHandler = ValidacionHandler

/**
 * Eslabón 1: Valida que los campos indispensables (identificador, origen, mediciones) existan.
 */
class CamposHandler : ValidacionHandler() {
    override fun aplicar(lectura: Lectura): Boolean {
        var valido = true
        if (lectura.dispositivoId.isBlank()) {
            lectura.registrarInvalidez("El identificador del dispositivo no puede estar vacío.")
            valido = false
        }
        if (lectura.claveOrigen.isBlank()) {
            lectura.registrarInvalidez("La clave de origen no puede estar vacía.")
            valido = false
        }
        if (lectura.mediciones.isEmpty()) {
            lectura.registrarInvalidez("La lectura no contiene ningún canal de medición.")
            valido = false
        }
        return valido
    }
}

/**
 * Eslabón 2: Valida coherencia temporal usando `Clock` inyectable (Diagrama 1).
 */
class FechaHandler(
    private val clock: Clock = Clock.systemUTC()
) : ValidacionHandler() {
    override fun aplicar(lectura: Lectura): Boolean {
        var valido = true
        val ahora = clock.instant()
        if (lectura.fechaMedicion.isAfter(ahora.plusSeconds(300))) {
            lectura.registrarInvalidez("La fecha de medición es futura en relación al servidor.")
            valido = false
        }
        val desfaseDias = Duration.between(lectura.fechaMedicion, ahora).toDays()
        if (desfaseDias > 7) {
            lectura.registrarInvalidez("La lectura presenta un desfase temporal excesivo (> 7 días).")
            valido = false
        }
        return valido
    }
}

/**
 * Eslabón 3: Valida rangos físicos admisibles delegando en `VariableDominio.admite(valor)` (Diagrama 1).
 */
class RangosHandler(
    private val variables: Map<String, VariableDominio> = catalogoPorDefecto()
) : ValidacionHandler() {

    companion object {
        fun catalogoPorDefecto(): Map<String, VariableDominio> = mapOf(
            "pesoKg" to VariableDominio("pesoKg", "kg", BigDecimal.ZERO, BigDecimal("100.0"), "ULTIMO"),
            "bateriaV" to VariableDominio("bateriaV", "V", BigDecimal("2.5"), BigDecimal("5.5"), "ULTIMO"),
            "temperaturaC" to VariableDominio("temperaturaC", "°C", BigDecimal("-5.0"), BigDecimal("50.0"), "PROMEDIO"),
            "humedadPct" to VariableDominio("humedadPct", "%", BigDecimal.ZERO, BigDecimal("100.0"), "PROMEDIO"),
            "vientoMs" to VariableDominio("vientoMs", "m/s", BigDecimal.ZERO, BigDecimal("45.0"), "PROMEDIO"),
            "radiacionWm2" to VariableDominio("radiacionWm2", "W/m2", BigDecimal.ZERO, BigDecimal("1600.0"), "PROMEDIO"),
            "lluviaMm" to VariableDominio("lluviaMm", "mm", BigDecimal.ZERO, BigDecimal("300.0"), "SUMA")
        )
    }

    override fun aplicar(lectura: Lectura): Boolean {
        var valido = true
        for ((clave, valor) in lectura.mediciones) {
            val variable = variables[clave] ?: continue
            if (!variable.admite(valor)) {
                lectura.registrarInvalidez(
                    "Variable '${variable.codigo}' fuera de rango admisible (${variable.minimo} a ${variable.maximo} ${variable.unidad}): $valor"
                )
                valido = false
            }
        }
        return valido
    }
}
