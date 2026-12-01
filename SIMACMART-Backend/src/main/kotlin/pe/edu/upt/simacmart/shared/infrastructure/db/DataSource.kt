/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/shared/infrastructure/db/DataSource.kt
 * Capa / módulo ....: Shared / Infraestructura de Persistencia (Diagrama 2)
 * Función ..........: Abstracción DataSource y adaptador ResilienteDataSource para entrega de conexiones JDBC al Unit of Work y consultas
 * Requerimientos ...: RF-03
 * Calidad (RNF) ....: RNF-01 (Disponibilidad), RNF-09 (Portabilidad)
 * Casos de uso .....: UC-03 Guardar los datos recolectados
 * Reglas de negocio : Transversal
 * Patrones .........: Adapter (GoF), DataSource
 * Documento ........: Informe SRS SIMACMART / FD04 - Diagrama 2 y 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.shared.infrastructure.db

import java.sql.Connection

/**
 * Puerto / Abstraccion JDBC para DataSource segun Diagrama UML de Persistencia (Pags 4-6).
 */
interface DataSource {
    fun getConnection(): Connection
}

/**
 * Adaptador por defecto que delega al gestor resiliente DatabaseConfig.
 * Ofrece conmutacion transparente entre PostgreSQL (nube/Neon) y SQLite (local).
 */
object ResilienteDataSource : DataSource {
    override fun getConnection(): Connection {
        return DatabaseConfig.obtenerConexion()
    }
}

