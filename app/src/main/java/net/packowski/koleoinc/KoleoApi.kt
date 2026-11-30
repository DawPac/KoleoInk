package net.packowski.koleoinc

// Zależności (build.gradle.kts modułu app):
//   plugins { id("org.jetbrains.kotlin.plugin.serialization") }   // ta sama wersja co Kotlin
//   implementation("com.squareup.okhttp3:okhttp:4.12.0")
//   implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
// AndroidManifest.xml:
//   <uses-permission android:name="android.permission.INTERNET" />
//
// Endpointy i pola zostały przepisane z koleo-cli 0.2.137.41 (koleo/api/client.py, types.py).
// Plik NIE był kompilowany ani testowany na prawdziwym koncie.

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime

// ---------- model aplikacji ----------

data class Ticket(
    val id: Long,            // id zamówienia (order)
    val name: String,        // np. "TLK 35170/1 Karpaty"
    val from: String,
    val to: String,
    val fromAt: Instant,
    val toAt: Instant,
    val status: String       // "paid", "refunded", ...
)

/** Jeden bilet z zamówienia: gotowy obraz kodu 2D + numery. */
class TicketCode(
    val owner: String,
    val serial: String,
    val emergencyCode: String?,
    val image: Bitmap,
    val relation: String        // relacja tego biletu, np. "Kraków Główny → Skierniewice" (może być pusta)
)

// ---------- DTO (tylko potrzebne pola) ----------

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long,      // ~14 dni
    @SerialName("created_at") val createdAt: Long       // unix, sekundy
) {
    val expiresAt: Long get() = createdAt + expiresIn
}

@Serializable
data class LegDto(
    @SerialName("leg_type") val legType: String,        // "train_leg", "walk_leg", ...
    @SerialName("train_brand_id") val trainBrandId: Int? = null,   // id kategorii -> BrandDto
    @SerialName("train_full_name") val trainFullName: String? = null,
    @SerialName("origin_station_name") val originStationName: String? = null,
    @SerialName("destination_station_name") val destinationStationName: String? = null
)

@Serializable
data class TravelSummaryDto(val legs: List<LegDto> = emptyList())

/** Kategoria pociągu ze słownika /v2/main/brands. */
@Serializable
data class BrandDto(
    val id: Int,
    val name: String,                                              // EIC, IC, IR, REG, ...
    @SerialName("display_name") val displayName: String = "",
    @SerialName("logo_text") val logoText: String = "",            // skrót do wyświetlania
    val color: String = ""
)

@Serializable
data class OrderDto(
    val id: Long,
    val name: String,                                    // "Start - Cel"
    val status: String,
    @SerialName("start_datetime") val startDatetime: String,
    @SerialName("end_datetime") val endDatetime: String,
    @SerialName("travel_summary") val travelSummary: TravelSummaryDto = TravelSummaryDto()
)

/** Odcinek, który obejmuje bilet; relation ma postać "Stacja A - Stacja B". */
@Serializable
data class SectionDto(val relation: String = "")

@Serializable
data class TicketDto(
    @SerialName("owner_name") val ownerName: String = "",
    @SerialName("serial_number") val serialNumber: String = "",
    @SerialName("emergency_code") val emergencyCode: String? = null,
    @SerialName("base64_img") val base64Img: String,
    val sections: List<SectionDto> = emptyList()
)

@Serializable
data class FullOrderDto(
    val id: Long,
    val tickets: List<TicketDto> = emptyList()
)

// ---------- błędy ----------

class KoleoHttpException(val status: Int, body: String) : IOException("HTTP $status: $body") {
    val isUnauthorized get() = status == 401   // token wygasł -> refresh lub ponowne logowanie
    val isForbidden get() = status == 403
}

// ---------- klient ----------

class KoleoApi(
    /** WEB_CLIENT_ID lub ANDROID_CLIENT_ID skopiowane z koleo/api/client.py */
    private val clientId: String,
    private val http: OkHttpClient = OkHttpClient()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json".toMediaType()

    private fun request(path: String, token: String?) = Request.Builder()
        .url(BASE + path)
        .header("x-koleo-version", "2")
        .header("x-koleo-client", "Nuxt-1")
        .header("User-Agent", "koleoinc-android/0.1")
        .apply { if (token != null) header("Authorization", "Bearer $token") }

    private suspend fun execute(req: Request): String = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw KoleoHttpException(r.code, body)
            body
        }
    }

    /** POST /v2/main/oauth/token (grant_type=password). Hasła nigdzie nie zapisuj, zachowaj tylko tokeny. */
    suspend fun login(username: String, password: String): TokenResponse {
        val body = buildJsonObject {
            put("username", username)
            put("password", password)
            put("grant_type", "password")
            put("client_id", clientId)
        }.toString().toRequestBody(jsonType)
        return json.decodeFromString(execute(request("/v2/main/oauth/token", null).post(body).build()))
    }

    /** POST /v2/main/oauth/token (grant_type=refresh_token). */
    suspend fun refresh(refreshToken: String): TokenResponse {
        val body = buildJsonObject {
            put("refresh_token", refreshToken)
            put("grant_type", "refresh_token")
            put("client_id", clientId)
        }.toString().toRequestBody(jsonType)
        return json.decodeFromString(execute(request("/v2/main/oauth/token", null).post(body).build()))
    }

    /** GET /v2/main/brands: słownik kategorii pociągów (nie wymaga logowania). */
    suspend fun brands(): List<BrandDto> =
        json.decodeFromString(execute(request("/v2/main/brands", null).build()))

    /** GET /v2/main/orders/active: lista aktywnych zamówień. */
    suspend fun activeOrders(token: String): List<OrderDto> =
        json.decodeFromString(execute(request("/v2/main/orders/active", token).build()))

    /**
     * GET /v2/main/orders/{id}: pełne zamówienie z biletami.
     * Dla nieaktywnych zamówień API zwraca 403, wtedy /orders/inactive_by_id/{id} (tak samo robi CLI).
     */
    suspend fun order(token: String, id: Long): FullOrderDto = try {
        json.decodeFromString(execute(request("/v2/main/orders/$id", token).build()))
    } catch (e: KoleoHttpException) {
        if (!e.isForbidden) throw e
        json.decodeFromString(execute(request("/v2/main/orders/inactive_by_id/$id", token).build()))
    }

    private companion object {
        const val BASE = "https://api.koleo.pl"
    }
}

// ---------- mapowanie na model aplikacji ----------

private fun parseInstant(s: String): Instant = OffsetDateTime.parse(s).toInstant()

fun OrderDto.toTicket(brands: Map<Int, BrandDto> = emptyMap()): Ticket {
    val trainLegs = travelSummary.legs.filter { it.legType == "train_leg" }
    // "IC 1106 Esperanto": skrót kategorii (logo_text) + nazwa pociągu; bez słownika zostaje sama nazwa
    val trainName = trainLegs.joinToString(" → ") { leg ->
        val brand = leg.trainBrandId?.let { brands[it]?.logoText }?.takeIf { it.isNotBlank() }
        listOfNotNull(brand, leg.trainFullName).joinToString(" ")
    }
    return Ticket(
        id = id,
        name = trainName.ifBlank { name },
        from = trainLegs.firstOrNull()?.originStationName ?: name.substringBefore(" - "),
        to = trainLegs.lastOrNull()?.destinationStationName ?: name.substringAfterLast(" - "),
        fromAt = parseInstant(startDatetime),
        toAt = parseInstant(endDatetime),
        status = status
    )
}

/** base64_img to gotowy obraz kodu 2D wygenerowany przez serwer, więc ZXing nie jest potrzebny. */
fun TicketDto.toCode(): TicketCode {
    val bytes = Base64.decode(base64Img, Base64.DEFAULT)
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?: throw IOException("Nie można odczytać obrazu kodu")
    // "A - B" -> "A → B"; kilka odcinków w jednym bilecie trafia do osobnych linii
    val relation = sections
        .map { it.relation.trim().replace(" - ", " → ") }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString("\n")
    return TicketCode(ownerName, serialNumber, emergencyCode, bitmap, relation)
}