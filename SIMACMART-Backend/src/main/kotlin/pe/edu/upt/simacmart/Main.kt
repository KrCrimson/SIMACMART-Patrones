/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/Main.kt
 * Capa / módulo ....: Composition Root · Monolito Modular
 * Función ..........: Ensambla e inyecta todos los módulos hexagonales, adaptadores reales (Neon PostgreSQL, EMQX MQTT, HTTP, SSE, Open-Meteo)
 * Requerimientos ...: RF-01 al RF-17
 * Calidad (RNF) ....: RNF-01 al RNF-10
 * Casos de uso .....: UC-01 al UC-17
 * Reglas de negocio : RN-01 al RN-07
 * Patrones .........: Composition Root, Dependency Injection, Hexagonal (Ports & Adapters), GoF (Adapter, Facade, Observer, Chain of Responsibility, Template Method, Unit of Work, Strategy)
 * Documento ........: Informe SRS SIMACMART (Sección 4 y 5) / FD04 - SAD SIMACMART
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart

import pe.edu.upt.simacmart.captacion.application.service.ServicioCaptacion
import pe.edu.upt.simacmart.captacion.infrastructure.adapter.outbound.JdbcCaptacionRepository
import pe.edu.upt.simacmart.cuentas.application.service.ServicioCuentas
import pe.edu.upt.simacmart.cuentas.infrastructure.adapter.inbound.AuthController
import pe.edu.upt.simacmart.cuentas.infrastructure.adapter.outbound.PostgresCuentaRepository
import pe.edu.upt.simacmart.ingesta.application.service.ServicioIngesta
import pe.edu.upt.simacmart.ingesta.domain.service.CamposHandler
import pe.edu.upt.simacmart.ingesta.domain.service.FechaHandler
import pe.edu.upt.simacmart.ingesta.domain.service.RangosHandler
import pe.edu.upt.simacmart.ingesta.infrastructure.adapter.inbound.*
import pe.edu.upt.simacmart.ingesta.infrastructure.adapter.outbound.JdbcUnitOfWork
import pe.edu.upt.simacmart.ingesta.infrastructure.adapter.outbound.VerificarDispositivoAdapter
import pe.edu.upt.simacmart.monitoreo.application.service.ServicioConsultaMonitoreo
import pe.edu.upt.simacmart.monitoreo.application.service.SupervisorDispositivos
import pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.inbound.DashboardHttpAdapter
import pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.inbound.DashboardNotificacionesAdapter
import pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.inbound.PlanificadorSupervision
import pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.outbound.JdbcActividadDispositivos
import pe.edu.upt.simacmart.monitoreo.infrastructure.adapter.outbound.JdbcConsultaMonitoreoQuery
import pe.edu.upt.simacmart.prediccion.application.service.ServicioPrediccion
import pe.edu.upt.simacmart.prediccion.application.service.ServicioPrediccionMensual
import pe.edu.upt.simacmart.prediccion.infrastructure.adapter.inbound.PrediccionHttpController
import pe.edu.upt.simacmart.prediccion.infrastructure.adapter.outbound.*
import pe.edu.upt.simacmart.shared.infrastructure.db.DatabaseInitializer
import pe.edu.upt.simacmart.shared.infrastructure.db.ResilienteDataSource
import pe.edu.upt.simacmart.shared.infrastructure.http.ServidorHttpMonolito

fun main() {
    println("=================================================================")
    println(">>> INICIANDO SISTEMA MONOLITO MODULAR SIMACMART (UPT) · MODO REAL")
    println(">>> Arquitectura Hexagonal + Patrones GoF (Strategy, Adapter, CoR, UoW, Observer)")
    println("=================================================================")

    // FASE 1: Inicialización y migración de la Base de Datos (Neon PostgreSQL / SQLite)
    DatabaseInitializer.inicializar()
    val dataSource = ResilienteDataSource

    // =========================================================================
    // MÓDULO 1: Cuentas y Seguridad (BCrypt + JWT HMAC-SHA256)
    // =========================================================================
    val cuentaRepo = PostgresCuentaRepository()
    val servicioCuentas = ServicioCuentas(cuentaRepo)
    val authController = AuthController(servicioCuentas)

    // =========================================================================
    // MÓDULO 2 & 3: Persistencia Unit of Work, Captación (Diagrama 2) e Ingesta IoT (Diagrama 1)
    // =========================================================================
    val uow = JdbcUnitOfWork(dataSource)
    val captacionRepo = JdbcCaptacionRepository(dataSource)
    val servicioCaptacion = ServicioCaptacion(captacionRepo, uow)

    val camposHandler = CamposHandler()
    val fechaHandler = FechaHandler()
    val rangosHandler = RangosHandler()
    camposHandler.establecerSiguiente(fechaHandler)
    fechaHandler.establecerSiguiente(rangosHandler)

    val verificador = VerificarDispositivoAdapter(dataSource)

    val servicioIngesta = ServicioIngesta(
        validacion = camposHandler,
        verificador = verificador,
        uow = uow,
        captacion = servicioCaptacion
    )

    // Fachada MQTT (Eclipse Paho / EMQX Cloud TLS) + Observadores Balanza y Estación
    val mqttFacade = MqttFacade()
    val balanzaAdapter = BalanzaAdapter()
    val ecowittAdapter = EcowittAdapter()
    val receptorBalanza = ReceptorBalanza(balanzaAdapter, servicioIngesta, mqttFacade)
    val receptorEstacion = ReceptorEstacion(ecowittAdapter, servicioIngesta, mqttFacade)

    mqttFacade.suscribir("simacmart/+/balanza", receptorBalanza)
    mqttFacade.suscribir("simacmart/v1/+/balanza", receptorBalanza)
    mqttFacade.suscribir("simacmart/+/estacion", receptorEstacion)
    mqttFacade.suscribir("simacmart/v1/+/estacion", receptorEstacion)
    mqttFacade.conectar()

    val ecowittHttpAdapter = EcowittHttpAdapter(ecowittAdapter, servicioIngesta)
    val ingestaHttpController = IngestaHttpController(servicioIngesta, ecowittHttpAdapter)

    // =========================================================================
    // MÓDULO 4: Dashboard, Nodos, Watchdog 10min y Notificaciones SSE (Diagrama 4)
    // =========================================================================
    val consultaQuery = JdbcConsultaMonitoreoQuery(dataSource)
    val actividadDispositivos = JdbcActividadDispositivos(dataSource)
    val servicioConsultaMonitoreo = ServicioConsultaMonitoreo(consultaQuery, actividadDispositivos)

    val supervisorDispositivos = SupervisorDispositivos(actividadDispositivos)
    val dashboardNotificaciones = DashboardNotificacionesAdapter(servicioCuentas, servicioConsultaMonitoreo)
    supervisorDispositivos.suscribir(dashboardNotificaciones)

    val planificadorSupervision = PlanificadorSupervision(supervisorDispositivos)
    planificadorSupervision.iniciar()

    val dashboardHttpAdapter = DashboardHttpAdapter(
        consultar = servicioConsultaMonitoreo,
        auth = servicioCuentas,
        queryJdbc = consultaQuery,
        servicioCaptacion = servicioCaptacion,
        notificacionesSse = dashboardNotificaciones
    )

    // =========================================================================
    // MÓDULO 5: Predicción Hídrica con Strategy + Open-Meteo Real (Diagrama 3)
    // =========================================================================
    val almacenModelo = AlmacenModeloAdapter()
    val evaluadorArtefacto = EvaluadorArtefactoAdapter()
    val estrategiaML = PrediccionConModeloML(almacenModelo, evaluadorArtefacto)
    val estrategiaHistorica = PromedioHistoricoMensual()
    val preparadorEntrada = PreparadorEntradaAdapter()
    val prediccionRepo = JdbcPrediccionRepository(dataSource)

    val servicioPrediccionMensual = ServicioPrediccionMensual(
        estrategia = estrategiaML,
        preparadorEntrada = preparadorEntrada,
        prediccionRepository = prediccionRepo
    )

    val servicioPrediccion = ServicioPrediccion(PrediccionConModeloMLStrategy())
    val prediccionController = PrediccionHttpController(
        servicioPrediccion = servicioPrediccion,
        servicioPrediccionMensual = servicioPrediccionMensual,
        estrategiasMensuales = mapOf(
            "ML" to estrategiaML,
            "HISTORICO" to estrategiaHistorica
        )
    )

    // =========================================================================
    // SERVIDOR HTTP COMPARTIDO (Pool 16 hilos + Health Real)
    // =========================================================================
    val puertoServidor = System.getenv("PORT")?.toIntOrNull() ?: 8080
    val servidor = ServidorHttpMonolito(
        port = puertoServidor,
        estadoSaludProveedor = {
            mapOf(
                "mqttConectado" to mqttFacade.estaConectado(),
                "mqttBroker" to mqttFacade.brokerActual()
            )
        }
    )

    authController.registrarRutas(servidor)
    ingestaHttpController.registrarRutas(servidor)
    dashboardHttpAdapter.registrarRutas(servidor)
    prediccionController.registrarRutas(servidor)

    Runtime.getRuntime().addShutdownHook(Thread {
        println(">>> Apagando SIMACMART Backend...")
        planificadorSupervision.detener()
        mqttFacade.desconectar()
        servidor.detener()
    })

    servidor.iniciar()
}
