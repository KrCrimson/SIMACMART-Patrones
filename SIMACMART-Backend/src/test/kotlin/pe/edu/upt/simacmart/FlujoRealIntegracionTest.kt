/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/test/kotlin/pe/edu/upt/simacmart/FlujoRealIntegracionTest.kt
 * Capa / módulo ....: Pruebas de Integración End-to-End · Todos los Módulos
 * Función ..........: Valida flujo real sin mocks: URI Neon, migraciones, BCrypt, JWT HS256, ingesta balanza+Ecowitt, UnitOfWork, vaciados, dashboard y predicción mensual
 * Requerimientos ...: RF-01 al RF-14
 * Calidad (RNF) ....: RNF-02 (Integridad), RNF-03 (Fidelidad), RNF-04 (Seguridad), RNF-05 (Hash)
 * Casos de uso .....: UC-01 al UC-14
 * Reglas de negocio : RN-02, RN-03, RN-04, RN-05
 * Patrones .........: Integration Testing (JUnit 5)
 * Documento ........: Informe SRS SIMACMART (Sección 4 y 5) / FD04 - Diagramas 1, 2, 3 y 4
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import pe.edu.upt.simacmart.captacion.application.service.ServicioCaptacion
import pe.edu.upt.simacmart.captacion.infrastructure.adapter.outbound.JdbcCaptacionRepository
import pe.edu.upt.simacmart.cuentas.application.port.inbound.LoginComando
import pe.edu.upt.simacmart.cuentas.application.service.ServicioCuentas
import pe.edu.upt.simacmart.cuentas.infrastructure.adapter.outbound.PostgresCuentaRepository
import pe.edu.upt.simacmart.ingesta.application.service.ServicioIngesta
import pe.edu.upt.simacmart.ingesta.domain.model.DatosLectura
import pe.edu.upt.simacmart.ingesta.domain.model.EstadoIngesta
import pe.edu.upt.simacmart.ingesta.domain.service.CamposHandler
import pe.edu.upt.simacmart.ingesta.domain.service.FechaHandler
import pe.edu.upt.simacmart.ingesta.domain.service.RangosHandler
import pe.edu.upt.simacmart.ingesta.infrastructure.adapter.inbound.EcowittAdapter
import pe.edu.upt.simacmart.ingesta.infrastructure.adapter.outbound.JdbcUnitOfWork
import pe.edu.upt.simacmart.ingesta.infrastructure.adapter.outbound.VerificarDispositivoAdapter
import pe.edu.upt.simacmart.monitoreo.application.service.ServicioConsultaMonitoreo
import pe.edu.upt.simacmart.monitoreo.domain.model.Variable
import pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.outbound.JdbcActividadDispositivos
import pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.outbound.JdbcConsultaMonitoreoQuery
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseConfig
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseInitializer
import pe.edu.upt.simacmart.shared.infrastructure.db.ResilienteDataSource
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.time.Instant

/**
 * Prueba de integración real (sin mocks de BD):
 * Verifica esquema, migraciones, BCrypt de dispositivos, JWT HS256,
 * ingesta de balanza + Ecowitt form-urlencoded, detección de vaciado y consultas reales de dashboard.
 */
class FlujoRealIntegracionTest {

    @TempDir
    lateinit var tempDir: Path

    @BeforeEach
    fun prepararBdLimpia() {
        DatabaseConfig.postgresUrl = ""
        DatabaseConfig.allowSqliteFallback = true
        DatabaseConfig.sqlitePath = tempDir.resolve("simacmart_test.db").toString()
        DatabaseInitializer.inicializar()
    }

    @Test
    fun `DatabaseConfig parsea correctamente URI nativo de Neon PostgreSQL con SSL`() {
        val prevUrl = DatabaseConfig.postgresUrl
        val prevUser = DatabaseConfig.postgresUser
        val prevPass = DatabaseConfig.postgresPass
        try {
            DatabaseConfig.postgresUrl = "postgresql://neondb_owner:s3cr3t%21@ep-cool-fog-12345.us-east-2.aws.neon.tech/neondb?sslmode=require"
            DatabaseConfig.postgresUser = ""
            DatabaseConfig.postgresPass = ""

            val resolved = DatabaseConfig.resolverPostgres()
            assertTrue(resolved.configured)
            assertEquals("jdbc:postgresql://ep-cool-fog-12345.us-east-2.aws.neon.tech/neondb?sslmode=require", resolved.jdbcUrl)
            assertEquals("neondb_owner", resolved.user)
            assertEquals("s3cr3t!", resolved.password)
        } finally {
            DatabaseConfig.postgresUrl = prevUrl
            DatabaseConfig.postgresUser = prevUser
            DatabaseConfig.postgresPass = prevPass
        }
    }

    @Test
    fun `flujo completo real sin mocks desde sensores hasta dashboard, vaciados y JWT`() {
        val ds = ResilienteDataSource
        val cuentaRepo = PostgresCuentaRepository()
        val servicioCuentas = ServicioCuentas(cuentaRepo, jwtSecret = "test-secret-super-seguro-de-prueba-32-chars")

        // 1. Login real contra BD seed + verificación estricta de JWT HS256
        val admin = servicioCuentas.ejecutar(LoginComando("admin", "admin123"))
        assertNotNull(admin)
        val token = servicioCuentas.generarToken(admin!!)
        assertTrue(servicioCuentas.sesionVigente("Bearer $token"))
        assertFalse(servicioCuentas.sesionVigente("Bearer mock_jwt_token_falso_1234567890"))
        assertFalse(servicioCuentas.sesionVigente("admin_token_secret"))

        // 2. Registrar unidad y dispositivos de prueba (ya no vienen en el seed)
        val consultaQuery = JdbcConsultaMonitoreoQuery(ds)
        val idUnidadPrueba = consultaQuery.crearUnidad("Nodo Prueba Integracion", "Pachia Test", -17.8942, -70.1523, 50.0)
        consultaQuery.registrarDispositivo(idUnidadPrueba, "BAL-ESP32-01", "BALANZA", "clave_balanza_pachia_1")
        consultaQuery.registrarDispositivo(idUnidadPrueba, "ECOWITT-GW1100", "ESTACION", "clave_ecowitt_pachia_1")

        // Dashboard inicialmente vacío (sin datos falsos)
        val actividad = JdbcActividadDispositivos(ds)
        val monitoreo = ServicioConsultaMonitoreo(consultaQuery, actividad)

        val resumenInicial = monitoreo.resumenDia(idUnidadPrueba.toString())
        assertEquals(0.0, resumenInicial.captacionLitrosHoy)
        assertNull(resumenInicial.pesoActualKg)
        assertNull(resumenInicial.temperaturaC)
        assertFalse(resumenInicial.tieneDatosBalanza)
        assertFalse(resumenInicial.tieneDatosEstacion)

        // 3. Configurar cadena real de ingesta + captación
        val campos = CamposHandler()
        val fecha = FechaHandler()
        val rangos = RangosHandler()
        campos.establecerSiguiente(fecha)
        fecha.establecerSiguiente(rangos)

        val uow = JdbcUnitOfWork(ds)
        val captacionRepo = JdbcCaptacionRepository(ds)
        val captacion = ServicioCaptacion(captacionRepo, uow)
        val ingesta = ServicioIngesta(
            validacion = campos,
            verificador = VerificarDispositivoAdapter(ds),
            uow = uow,
            captacion = captacion
        )

        // 4. Rechazo real con apiKey incorrecta
        val rechazada = ingesta.ejecutar(
            DatosLectura("BAL-ESP32-01", "SEQ-1", 1L, Instant.now(), mapOf("pesoKg" to BigDecimal("10.0"))),
            "clave_incorrecta"
        )
        assertEquals(EstadoIngesta.RECHAZADA, rechazada.estado)

        // 5. Ingesta real de 3 lecturas de balanza (sube 10 -> 25 kg = +15L, luego cae 25 -> 0.5 kg = vaciado 24.5L)
        val t0 = Instant.now().minusSeconds(120)
        val r1 = ingesta.ejecutarDetallado(
            DatosLectura("BAL-ESP32-01", "SEQ-10", 10L, t0, mapOf("pesoKg" to BigDecimal("10.000"), "bateriaV" to BigDecimal("3.95"))),
            "clave_balanza_pachia_1"
        )
        assertEquals(EstadoIngesta.ACEPTADA, r1.resultado.estado)
        assertNull(r1.eventoVaciado)

        val r2 = ingesta.ejecutarDetallado(
            DatosLectura("BAL-ESP32-01", "SEQ-11", 11L, t0.plusSeconds(60), mapOf("pesoKg" to BigDecimal("25.000"))),
            "clave_balanza_pachia_1"
        )
        assertEquals(EstadoIngesta.ACEPTADA, r2.resultado.estado)
        assertNull(r2.eventoVaciado)

        val r3 = ingesta.ejecutarDetallado(
            DatosLectura("BAL-ESP32-01", "SEQ-12", 12L, t0.plusSeconds(110), mapOf("pesoKg" to BigDecimal("0.500"))),
            "clave_balanza_pachia_1"
        )
        assertEquals(EstadoIngesta.ACEPTADA, r3.resultado.estado)
        assertNotNull(r3.eventoVaciado)
        assertEquals(0, BigDecimal("24.50").compareTo(r3.eventoVaciado!!.volumenLitros))

        // 6. Ingesta real de Ecowitt en formato nativo `application/x-www-form-urlencoded`
        val ecowittForm = "PASSKEY=clave_ecowitt_pachia_1&dispositivo=ECOWITT-GW1100&tempf=57.2&humidity=95&windspeedmph=6.7&solarradiation=45.0"
        val datosEco = EcowittAdapter().adaptar(ecowittForm.toByteArray(StandardCharsets.UTF_8))
        val rEco = ingesta.ejecutar(datosEco, datosEco.credencial)
        assertEquals(EstadoIngesta.ACEPTADA, rEco.estado)

        // 7. Verificar que el dashboard refleja los datos REALES recién insertados
        val resumenFinal = monitoreo.resumenDia("1")
        assertTrue(resumenFinal.tieneDatosBalanza)
        assertTrue(resumenFinal.tieneDatosEstacion)
        assertEquals(15.0, resumenFinal.captacionLitrosHoy, 0.01)
        assertEquals(0.5, resumenFinal.pesoActualKg!!, 0.01)
        assertEquals(14.0, resumenFinal.temperaturaC!!, 0.1) // 57.2 F = 14.0 C
        assertEquals(95.0, resumenFinal.humedadPct!!, 0.1)
        assertEquals(1, resumenFinal.vaciadosRegistrados)

        // 8. Verificar series temporales reales y dispositivo reportado como NO silenciado
        val seriePeso = monitoreo.historial("1", Variable.PESO, 1)
        assertEquals(3, seriePeso.puntos.size)
        val dispUnidad1 = actividad.consultarPorUnidad("1")
        val balanza = dispUnidad1.first { it.codigo == "BAL-ESP32-01" }
        assertNotNull(balanza.ultimoReporte)
        assertFalse(balanza.estaSilenciado())

        // 9. Verificar Diagrama 3: ServicioPrediccionMensual con Strategy (ML y Promedio Histórico) + JdbcPrediccionRepository
        val predRepo = pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound.JdbcPrediccionRepository(ds)
        val prep = pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound.PreparadorEntradaAdapter()
        val mlStrategy = pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound.PrediccionConModeloML(
            pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound.AlmacenModeloAdapter(),
            pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound.EvaluadorArtefactoAdapter()
        )
        val histStrategy = pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound.PromedioHistoricoMensual()
        val servicioMensual = pe.edu.upt.simacmart.prediccion.application.service.ServicioPrediccionMensual(mlStrategy, prep, predRepo)

        val mes = java.time.YearMonth.now()
        val pMl = servicioMensual.generar("1", mes)
        assertEquals("MODELO_ML", pMl.metodo)
        assertTrue(pMl.litrosEstimados > BigDecimal.ZERO)

        servicioMensual.cambiarEstrategia(histStrategy)
        val pHist = servicioMensual.generar("1", mes)
        assertEquals("PROMEDIO_HISTORICO", pHist.metodo)
        assertEquals(0, BigDecimal("15.00").compareTo(pHist.litrosEstimados))
        assertNotNull(predRepo.consultar("1", mes))
    }
}
