/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/ingesta/application/service/ServicioIngesta.kt
 * Capa / módulo ....: Aplicación · Módulo de Ingesta (Servicio de Aplicación)
 * Función ..........: Orquesta autorización BCrypt, validación Chain of Responsibility, persistencia atómica en UnitOfWork y disparo de cálculo
 * Requerimientos ...: RF-01, RF-02, RF-03, RF-04, RF-05
 * Calidad (RNF) ....: RNF-01 (Disponibilidad), RNF-02 (Integridad), RNF-04 (Seguridad - acceso)
 * Casos de uso .....: UC-01, UC-02, UC-03, UC-04, UC-05
 * Reglas de negocio : RN-02 (Vaciado), RN-03 (Lecturas inválidas), RN-04 (Duplicados)
 * Patrones .........: Application Service, Chain of Responsibility (Cliente), Unit of Work (Cliente)
 * Documento ........: Informe SRS SIMACMART (Sección 4.1, 4.3 y 5.2.3 UC-01..UC-05) / FD04 - Diagramas 1 y 2
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.ingesta.application.service

import pe.edu.upt.simacmart.captacion.application.service.ServicioCaptacion
import pe.edu.upt.simacmart.captacion.domain.model.EventoVaciado
import pe.edu.upt.simacmart.ingesta.application.port.inbound.*
import pe.edu.upt.simacmart.ingesta.application.port.outbound.*
import pe.edu.upt.simacmart.ingesta.domain.model.*
import pe.edu.upt.simacmart.ingesta.domain.service.ValidacionHandler
import pe.edu.upt.simacmart.shared.domain.Resultado
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant

data class ResultadoIngestaDetallado(
    val resultado: ResultadoIngesta,
    val eventoVaciado: EventoVaciado? = null
)

/**
 * Servicio de Ingesta alineado a Diagramas 1 y 2.
 */
class ServicioIngesta(
    private val validacion: ValidacionHandler,
    private val verificador: VerificarDispositivo,
    private val uow: UnitOfWork,
    private val captacion: ServicioCaptacion? = null,
    private val clock: Clock = Clock.systemUTC()
) : IngestarLectura, IngestaBalanzaUseCase, IngestaEcowittUseCase {

    override fun ejecutar(datos: DatosLectura, credencial: String): ResultadoIngesta {
        return ejecutarDetallado(datos, credencial).resultado
    }

    fun ejecutarDetallado(datos: DatosLectura, credencial: String): ResultadoIngestaDetallado {
        // 1. Autorización del dispositivo emisor mediante puerto VerificarDispositivo (BCrypt)
        val dispositivoId = try {
            verificador.autorizar(datos.dispositivoExterno, credencial)
        } catch (e: Exception) {
            return ResultadoIngestaDetallado(
                ResultadoIngesta(
                    estado = EstadoIngesta.RECHAZADA,
                    mensaje = "Autenticación fallida para el dispositivo ${datos.dispositivoExterno}: ${e.message}"
                )
            )
        }

        if (dispositivoId.isBlank()) {
            return ResultadoIngestaDetallado(
                ResultadoIngesta(
                    estado = EstadoIngesta.RECHAZADA,
                    mensaje = "Dispositivo no autorizado o credencial inválida."
                )
            )
        }

        // 2. Creación de la Entidad de Dominio Lectura (usando Clock inyectable del Diagrama 1)
        val lectura = Lectura(
            dispositivoId = dispositivoId,
            claveOrigen = datos.claveOrigen,
            secuencia = datos.secuencia,
            fechaMedicion = datos.fechaMedicion,
            fechaRecepcion = clock.instant(),
            mediciones = datos.mediciones
        )

        // 3. Ejecución de la Cadena de Responsabilidad + Template Method (Campos -> Fecha -> Rangos)
        validacion.validar(lectura)

        // 4. Transacción de ingesta en Unit of Work (Diagrama 2: OperacionTransaccional + Repositorios)
        val resultado = uow.ejecutar(OperacionTransaccional { repos ->
            repos.dispositivos.registrarReporte(dispositivoId, lectura.fechaRecepcion)

            val insertada = repos.lecturas.guardarSiNoExiste(lectura)

            if (!insertada) {
                ResultadoIngesta(
                    estado = EstadoIngesta.DUPLICADA,
                    mensaje = "La lectura con clave ${lectura.claveOrigen} ya existía en el repositorio (idempotente).",
                    identificadorLectura = "${dispositivoId}:${lectura.claveOrigen}"
                )
            } else if (!lectura.esValida()) {
                ResultadoIngesta(
                    estado = EstadoIngesta.CONSERVADA_INVALIDA,
                    mensaje = "Lectura almacenada para auditoría con anomalías: " + lectura.motivosInvalidez.joinToString("; "),
                    identificadorLectura = "${dispositivoId}:${lectura.claveOrigen}"
                )
            } else {
                ResultadoIngesta(
                    estado = EstadoIngesta.ACEPTADA,
                    mensaje = "Lectura aceptada y persistida exitosamente.",
                    identificadorLectura = "${dispositivoId}:${lectura.claveOrigen}"
                )
            }
        })

        // 5. Transacción de cálculo hidrológico mediante ServicioCaptacion.procesarPendientes (Diagrama 2)
        val vaciado = if (resultado.estado == EstadoIngesta.ACEPTADA && lectura.mediciones.containsKey("pesoKg")) {
            captacion?.procesarPendientes(50)?.lastOrNull()
        } else {
            null
        }

        return ResultadoIngestaDetallado(resultado, vaciado)
    }

    override fun recibirLectura(dto: IngestaBalanzaDto): Resultado<Long> {
        val mediciones = mutableMapOf<String, BigDecimal>("pesoKg" to dto.pesoKg)
        if (dto.bateriaV != null) mediciones["bateriaV"] = dto.bateriaV

        val datos = DatosLectura(
            dispositivoExterno = dto.dispositivoCodigo,
            claveOrigen = "SEQ-${dto.secuencia}",
            secuencia = dto.secuencia,
            fechaMedicion = clock.instant(),
            mediciones = mediciones,
            credencial = dto.apiKey
        )

        val res = ejecutar(datos, dto.apiKey)
        return when (res.estado) {
            EstadoIngesta.ACEPTADA, EstadoIngesta.CONSERVADA_INVALIDA -> Resultado(true, res.mensaje, dto.secuencia)
            EstadoIngesta.DUPLICADA, EstadoIngesta.RECHAZADA -> Resultado(false, res.mensaje, 0L)
        }
    }

    override fun recibirClima(dto: IngestaEcowittDto): Resultado<Long> {
        val mediciones = mutableMapOf<String, BigDecimal>()
        if (dto.tempC != null) mediciones["temperaturaC"] = dto.tempC
        if (dto.humedadPct != null) mediciones["humedadPct"] = dto.humedadPct
        if (dto.vientoMs != null) mediciones["vientoMs"] = dto.vientoMs
        if (dto.lluviaMm != null) mediciones["lluviaMm"] = dto.lluviaMm

        val datos = DatosLectura(
            dispositivoExterno = dto.dispositivoCodigo,
            claveOrigen = clock.instant().toString(),
            secuencia = null,
            fechaMedicion = clock.instant(),
            mediciones = mediciones,
            credencial = dto.apiKey
        )

        val res = ejecutar(datos, dto.apiKey)
        return when (res.estado) {
            EstadoIngesta.ACEPTADA, EstadoIngesta.CONSERVADA_INVALIDA -> Resultado(true, res.mensaje, 1L)
            EstadoIngesta.DUPLICADA, EstadoIngesta.RECHAZADA -> Resultado(false, res.mensaje, 0L)
        }
    }
}
