/**
 * === SIMACMART · Trazabilidad ===
 * Archivo ..........: src/main/kotlin/pe/edu/upt/simacmart/shared/infrastructure/http/JsonUtils.kt
 * Capa / módulo ....: Shared / Infraestructura HTTP
 * Función ..........: Configuración centralizada de Gson con adaptadores seguros JDK 21 para Instant, LocalDate, Duration, YearMonth y BigDecimal
 * Requerimientos ...: RF-01 al RF-17
 * Calidad (RNF) ....: RNF-03 (Fidelidad de serialización)
 * Casos de uso .....: UC-01 al UC-17
 * Reglas de negocio : Transversal
 * Patrones .........: Singleton, Serializer Adapter
 * Documento ........: Informe SRS SIMACMART (Sección 2.5 - Kotlin sin frameworks de negocio)
 * Autores ..........: Arce Bracamonte, Lavarello Vidaurre y Hernández Cruz (Ingeniería de Sistemas - UPT)
 * =========================================================================================
 */
package pe.edu.upt.simacmart.shared.infrastructure.http

import com.google.gson.*
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

object JsonUtils {
    val gson: Gson = GsonBuilder()
        .registerTypeAdapter(Instant::class.java, JsonSerializer<Instant> { src, _, _ -> JsonPrimitive(src.toString()) })
        .registerTypeAdapter(Instant::class.java, JsonDeserializer<Instant> { json, _, _ -> Instant.parse(json.asString) })
        .registerTypeAdapter(LocalDate::class.java, JsonSerializer<LocalDate> { src, _, _ -> JsonPrimitive(src.toString()) })
        .registerTypeAdapter(LocalDate::class.java, JsonDeserializer<LocalDate> { json, _, _ -> LocalDate.parse(json.asString) })
        .registerTypeAdapter(Duration::class.java, JsonSerializer<Duration> { src, _, _ -> JsonPrimitive(src.seconds) })
        .registerTypeAdapter(Duration::class.java, JsonDeserializer<Duration> { json, _, _ -> Duration.ofSeconds(json.asLong) })
        .registerTypeAdapter(YearMonth::class.java, JsonSerializer<YearMonth> { src, _, _ -> JsonPrimitive(src.toString()) })
        .registerTypeAdapter(YearMonth::class.java, JsonDeserializer<YearMonth> { json, _, _ -> YearMonth.parse(json.asString) })
        .registerTypeAdapter(BigDecimal::class.java, JsonSerializer<BigDecimal> { src, _, _ -> JsonPrimitive(src.toDouble()) })
        .serializeNulls()
        .create()
}
