/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/application/port/outbound/PersistenciaPorts.kt
 * Capa / módulo ....: Aplicación · Puertos de Persistencia (Diagrama 2)
 * Función ..........: Define UnitOfWork genérico, OperacionTransaccional<T>, Repositorios, LecturaRepository y DispositivoRepository
 * Requerimientos ...: RF-03, RF-04, RF-05
 * Calidad (RNF) ....: RNF-01 (Disponibilidad sin pérdida), RNF-02 (Integridad), RNF-08 (Escalabilidad)
 * Casos de uso .....: UC-03 Guardar los datos recolectados, UC-04 Marcar una lectura anómala, UC-05 Calcular agua captada
 * Reglas de negocio : RN-03 (Lecturas inválidas), RN-04 (Duplicados sin sobrescritura)
 * Patrones .........: Unit of Work, Repository, Ports & Adapters (Hexagonal - Puertos de Salida)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.2 y 5.2.3 UC-03..UC-05) / FD04 - Diagrama 2
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.application.port.outbound

import pe.edu.upt.simacmart.captacion.application.port.outbound.CaptacionRepository
import pe.edu.upt.simacmart.ingesta.domain.model.Lectura
import pe.edu.upt.simacmart.ingesta.domain.model.ResultadoIngesta
import java.time.Instant

/**
 * Patrón Repository (`«Repository» LecturaRepository` - Diagrama 2).
 */
interface LecturaRepository {
    /**
     * Inserta la lectura si no existe previamente por UNIQUE(dispositivoId, claveOrigen).
     * Retorna true si fue insertada, false si ya existía (duplicada).
     */
    fun guardarSiNoExiste(lectura: Lectura): Boolean = insertarSiNueva(lectura)

    /** Alias compatible con versiones previas. */
    fun insertarSiNueva(lectura: Lectura): Boolean = guardarSiNoExiste(lectura)

    /** Obtiene lecturas válidas aún pendientes de cálculo hidrológico. */
    fun pendientesCalculo(limite: Int): List<Lectura> = emptyList()

    /** Obtiene el historial inmediatamente previo afectado por una lectura para calcular delta/vaciado. */
    fun historialAfectado(lectura: Lectura): List<Lectura> = emptyList()

    /** Marca las lecturas procesadas como calculadas dentro de la misma transacción. */
    fun marcarCalculadas(lecturas: List<Lectura>) {}
}

/**
 * Patrón Repository (`«Repository» DispositivoRepository` - Diagrama 2).
 */
interface DispositivoRepository {
    fun registrarReporte(dispositivoId: String, fecha: Instant)
}

/**
 * `«Contexto transaccional» Repositorios` (Diagrama 2):
 * Agrupa los 3 repositorios que comparten la misma conexión JDBC dentro del Unit of Work.
 */
class Repositorios(
    val lecturas: LecturaRepository,
    val dispositivos: DispositivoRepository,
    val captaciones: CaptacionRepository
)

/**
 * Interfaz funcional `OperacionTransaccional<T>` (Diagrama 2).
 */
fun interface OperacionTransaccional<T> {
    fun ejecutar(repositorios: Repositorios): T
}

/**
 * `«Puerto de salida» UnitOfWork` (Diagrama 2):
 * Garantiza transaccionalidad atómica (Commit / Rollback) sobre una misma conexión compartida.
 */
interface UnitOfWork {
    fun <T> ejecutar(operacion: OperacionTransaccional<T>): T

    /** Sobrecarga de conveniencia para operaciones de ingesta. */
    fun ejecutar(operacion: (LecturaRepository, DispositivoRepository) -> ResultadoIngesta): ResultadoIngesta {
        return ejecutar(OperacionTransaccional { repos ->
            operacion(repos.lecturas, repos.dispositivos)
        })
    }
}
