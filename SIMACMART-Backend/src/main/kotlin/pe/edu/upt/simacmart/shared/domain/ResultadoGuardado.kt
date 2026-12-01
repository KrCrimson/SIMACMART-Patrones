/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/shared/domain/ResultadoGuardado.kt
 * Capa / módulo ....: Shared / Dominio Transversal
 * Función ..........: Value Object ResultadoGuardado para respuestas de persistencia idempotente
 * Requerimientos ...: RF-03
 * Calidad (RNF) ....: RNF-02 (Integridad)
 * Casos de uso .....: UC-03 Guardar los datos recolectados
 * Reglas de negocio : RN-04 (Duplicados)
 * Patrones .........: Value Object
 * Documento ........: Informe SRS SIMACMART (Sección 4.2 y 4.3 RN-04)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.shared.domain

/**
 * Resultado de operacion en Repositorio (Pags 4-6 y Pag 17 del UML).
 */
sealed interface ResultadoGuardado {
    val identificadorLectura: String

    data class Insertada(
        override val identificadorLectura: String
    ) : ResultadoGuardado

    data class YaExistia(
        override val identificadorLectura: String
    ) : ResultadoGuardado
}

