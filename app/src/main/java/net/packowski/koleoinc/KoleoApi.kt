package net.packowski.koleoinc

// Dependencies (app module build.gradle.kts):
//   plugins { id("org.jetbrains.kotlin.plugin.serialization") }   // same version as Kotlin
//   implementation("com.squareup.okhttp3:okhttp:4.12.0")
//   implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
// AndroidManifest.xml:
//   <uses-permission android:name="android.permission.INTERNET" />
//
// Endpoints and fields were adapted from koleo-cli 0.2.137.41 (koleo/api/client.py, types.py).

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

// ---------- application model ----------

data class SeatReservation(
    val trainName: String? = null,       // filled during transfers (multiple trains)
    val carriage: String? = null,        // carriage number, e.g. "14"
    val seats: String? = null,           // seat numbers, e.g. "42" or "42, 44"
    val placement: String? = null,       // e.g. "window"
    val compartmentType: String? = null, // e.g. "compartment carriage"
    val travelClass: String? = null,     // e.g. "2"
    val message: String? = null          // e.g. "No seat guarantee"
)

data class Ticket(
    val id: Long,            // order id
    val name: String,        // e.g. "TLK 35170/1 Karpaty"
    val from: String,
    val to: String,
    val fromAt: Instant,
    val toAt: Instant,
    val status: String,      // "paid", "refunded", ...
    val reservations: List<SeatReservation> = emptyList()
)

/** One ticket from an order: ready 2D code image + numbers. */
class TicketCode(
    val owner: String,
    val serial: String,
    val emergencyCode: String?,
    val image: Bitmap,
    val relation: String,        // relation of this ticket, e.g. "Kraków Główny → Skierniewice" (may be empty)
    val hasSeatReservation: Boolean = false,
    val carriage: Int? = null,
    val seat: Int? = null,
    val placement: String? = null,
    val fromAt: Instant? = null,
    val toAt: Instant? = null
)

// ---------- DTO (only required fields) ----------

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long,      // ~14 days
    @SerialName("created_at") val createdAt: Long       // unix timestamp, seconds
) {
    val expiresAt: Long get() = createdAt + expiresIn
}

@Serializable
data class OrderTrainLegReservationDto(
    @SerialName("place_type_category_key") val placeTypeCategoryKey: String? = null,
    @SerialName("carriage_nr") val carriageNr: String? = null,
    @SerialName("compartment_type_name") val compartmentTypeName: String? = null,
    @SerialName("travel_class") val travelClass: String? = null,
    @SerialName("place_numbers") val placeNumbers: String? = null,
    @SerialName("place_placements") val placePlacements: String? = null
)

@Serializable
data class LegDto(
    @SerialName("leg_type") val legType: String,        // "train_leg", "walk_leg", ...
    @SerialName("train_nr") val trainNr: Int? = null,
    @SerialName("train_brand_id") val trainBrandId: Int? = null,   // category id -> BrandDto
    @SerialName("train_full_name") val trainFullName: String? = null,
    @SerialName("origin_station_id") val originStationId: Long? = null,
    @SerialName("destination_station_id") val destinationStationId: Long? = null,
    @SerialName("origin_station_name") val originStationName: String? = null,
    @SerialName("destination_station_name") val destinationStationName: String? = null,
    @SerialName("no_reservation_message") val noReservationMessage: String? = null,
    val reservations: List<OrderTrainLegReservationDto> = emptyList()
)

@Serializable
data class TravelSummaryDto(val legs: List<LegDto> = emptyList())

@Serializable
data class ReservationDataPlaceDto(
    @SerialName("seat_nr") val seatNr: String? = null,
    val type: String? = null
)

@Serializable
data class ReservationDataDto(
    @SerialName("carriage_nr") val carriageNr: String? = null,
    @SerialName("compartment_type_name") val compartmentTypeName: String? = null,
    @SerialName("place_type_category_key") val placeTypeCategoryKey: String? = null,
    val places: List<ReservationDataPlaceDto> = emptyList(),
    @SerialName("seat_class") val seatClass: Int? = null
)

@Serializable
data class ReservationDataWithTrainDto(
    @SerialName("train_nr") val trainNr: String? = null,
    @SerialName("reservations_data") val reservationsData: List<ReservationDataDto> = emptyList()
)

/** Train category from dictionary /v2/main/brands. */
@Serializable
data class BrandDto(
    val id: Int,
    val name: String,                                              // EIC, IC, IR, REG, ...
    @SerialName("display_name") val displayName: String = "",
    @SerialName("logo_text") val logoText: String = "",            // display abbreviation
    val color: String = ""
)

@Serializable
data class OrderDto(
    val id: Long,
    val name: String,                                    // "Start - Destination"
    val status: String,
    @SerialName("start_datetime") val startDatetime: String,
    @SerialName("end_datetime") val endDatetime: String,
    @SerialName("travel_summary") val travelSummary: TravelSummaryDto = TravelSummaryDto(),
    @SerialName("reservation_data") val reservationData: List<ReservationDataWithTrainDto> = emptyList()
)

/** Section covered by ticket; relation has format "Station A - Station B". */
@Serializable
data class SectionDto(val relation: String = "")

@Serializable
data class TicketDto(
    @SerialName("owner_name") val ownerName: String = "",
    @SerialName("serial_number") val serialNumber: String = "",
    @SerialName("emergency_code") val emergencyCode: String? = null,
    @SerialName("base64_img") val base64Img: String,
    val sections: List<SectionDto> = emptyList(),
    @SerialName("start_station_id") val startStationId: Long? = null,
    @SerialName("end_station_id") val endStationId: Long? = null,
    @SerialName("train_class") val trainClass: Int? = null,
    @SerialName("seats_info") val seatsInfo: String? = null
)

@Serializable
data class FullOrderDto(
    val id: Long,
    val tickets: List<TicketDto> = emptyList(),
    @SerialName("travel_summary") val travelSummary: TravelSummaryDto = TravelSummaryDto(),
    @SerialName("reservation_data") val reservationData: List<ReservationDataWithTrainDto> = emptyList()
)

// ---------- errors ----------

class KoleoHttpException(val status: Int, body: String) : IOException("HTTP $status: $body") {
    val isUnauthorized get() = status == 401   // token expired -> refresh or re-login
    val isForbidden get() = status == 403
}

// ---------- client ----------

class KoleoApi(
    /** WEB_CLIENT_ID or ANDROID_CLIENT_ID copied from koleo/api/client.py */
    private val clientId: String,
    private val http: OkHttpClient = OkHttpClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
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

    /** POST /v2/main/oauth/token (grant_type=password). Do not save password anywhere, keep only tokens. */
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

    /** GET /v2/main/brands: train category dictionary (no login required). */
    suspend fun brands(): List<BrandDto> =
        json.decodeFromString(execute(request("/v2/main/brands", null).build()))

    /** GET /v2/main/orders/active: active orders list. */
    suspend fun activeOrders(token: String): List<OrderDto> =
        json.decodeFromString(execute(request("/v2/main/orders/active", token).build()))

    /**
     * GET /v2/main/orders/{id}: full order with tickets.
     * For inactive orders API returns 403, then uses /orders/inactive_by_id/{id} (matching CLI behavior).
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

// ---------- mapping to application model ----------

private fun parseInstant(s: String): Instant = OffsetDateTime.parse(s).toInstant()

private fun LegDto.displayName(brands: Map<Int, BrandDto>): String {
    val brand = trainBrandId?.let { brands[it]?.logoText }?.takeIf { it.isNotBlank() }
    return listOfNotNull(brand, trainFullName?.takeIf { it.isNotBlank() }).joinToString(" ")
}

private fun normalizeSeatNumbers(raw: String?): String? =
    raw?.split('\u2013', ',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.joinToString(", ")
        ?.takeIf { it.isNotEmpty() }

private fun OrderTrainLegReservationDto.toSeatReservation(trainName: String?): SeatReservation? {
    val carriage = carriageNr?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
    val seats = normalizeSeatNumbers(placeNumbers)
    if (carriage == null && seats == null) return null
    return SeatReservation(
        trainName = trainName,
        carriage = carriage,
        seats = seats,
        placement = placePlacements?.trim()?.takeIf { it.isNotEmpty() },
        compartmentType = compartmentTypeName?.trim()?.takeIf { it.isNotEmpty() },
        travelClass = travelClass?.trim()?.takeIf { it.isNotEmpty() }
    )
}

private fun ReservationDataDto.toSeatReservation(trainName: String?): SeatReservation? {
    val carriage = carriageNr?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
    val seats = places.mapNotNull { it.seatNr?.trim()?.takeIf(String::isNotEmpty) }
        .joinToString(", ")
        .takeIf { it.isNotEmpty() }
    if (carriage == null && seats == null) return null
    val placement = places.mapNotNull { it.type?.trim()?.takeIf(String::isNotEmpty) }
        .distinct()
        .joinToString(", ")
        .takeIf { it.isNotEmpty() }
    return SeatReservation(
        trainName = trainName,
        carriage = carriage,
        seats = seats,
        placement = placement,
        compartmentType = compartmentTypeName?.trim()?.takeIf { it.isNotEmpty() },
        travelClass = seatClass?.toString()
    )
}

internal fun extractReservations(
    legs: List<LegDto>,
    reservationData: List<ReservationDataWithTrainDto>,
    brands: Map<Int, BrandDto> = emptyMap()
): List<SeatReservation> {
    val trainLegs = legs.filter { it.legType == "train_leg" }
    val multiLeg = trainLegs.size > 1
    val result = mutableListOf<SeatReservation>()

    if (trainLegs.isNotEmpty()) {
        for (leg in trainLegs) {
            val legTrainName = if (multiLeg) leg.displayName(brands).ifBlank { null } else null
            val fromLeg = leg.reservations.mapNotNull { it.toSeatReservation(legTrainName) }
            if (fromLeg.isNotEmpty()) {
                result += fromLeg
                continue
            }

            val matchedTrainData = when {
                leg.trainNr != null -> reservationData.filter { it.trainNr?.trim() == leg.trainNr.toString() }
                !multiLeg -> reservationData
                else -> emptyList()
            }
            val fromOrderData = matchedTrainData.flatMap { train ->
                train.reservationsData.mapNotNull { it.toSeatReservation(legTrainName) }
            }
            if (fromOrderData.isNotEmpty()) {
                result += fromOrderData
                continue
            }

            leg.noReservationMessage?.trim()?.takeIf { it.isNotEmpty() }?.let { msg ->
                result += SeatReservation(trainName = legTrainName, message = msg)
            }
        }
    }

    if (result.isEmpty() && reservationData.isNotEmpty()) {
        val multiTrain = reservationData.size > 1
        for (train in reservationData) {
            val trainName = if (multiTrain) train.trainNr?.trim()?.takeIf { it.isNotEmpty() } else null
            result += train.reservationsData.mapNotNull { it.toSeatReservation(trainName) }
        }
    }

    return result
}

internal data class ParsedSeatInfo(
    val hasSeatReservation: Boolean = false,
    val carriage: Int? = null,
    val seat: Int? = null,
    val placement: String? = null
)

private val CARRIAGE_REGEX = Regex("""(?:Wagon|Carriage)\s*:?\s*(\d+)""", RegexOption.IGNORE_CASE)
private val SEAT_REGEX = Regex("""(?:Miejsce|Miejsca|Seat|Seats)\s*:?\s*(\d+)""", RegexOption.IGNORE_CASE)
private val PLACEMENT_REGEX = Regex("""(?:Miejsce|Miejsca|Seat|Seats)\s*:?\s*\d+[^(]*\(([^)]+)\)""", RegexOption.IGNORE_CASE)
private val FIRST_INT_REGEX = Regex("""\d+""")

internal fun parseTicketSeatInfo(
    seatsInfo: String?,
    fallbackReservations: List<SeatReservation> = emptyList()
): ParsedSeatInfo {
    val raw = seatsInfo?.trim()?.takeIf { it.isNotEmpty() }
    if (raw != null) {
        val rawCarriage = CARRIAGE_REGEX.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val rawSeat = SEAT_REGEX.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val rawPlacement = PLACEMENT_REGEX.find(raw)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        if (rawCarriage == 0 && rawSeat == null) {
            return ParsedSeatInfo(hasSeatReservation = false)
        }
        val carriage = rawCarriage?.takeIf { it > 0 }
        if (carriage != null || rawSeat != null) {
            return ParsedSeatInfo(
                hasSeatReservation = true,
                carriage = carriage,
                seat = rawSeat,
                placement = rawPlacement
            )
        }
        if (raw.contains("Brak gwarancji", ignoreCase = true)) {
            return ParsedSeatInfo(hasSeatReservation = false)
        }
    }

    for (res in fallbackReservations) {
        if (res.message != null) continue
        val carriage = res.carriage?.toIntOrNull()?.takeIf { it > 0 }
        val seat = res.seats?.let { FIRST_INT_REGEX.find(it)?.value?.toIntOrNull() }
        if (carriage != null || seat != null) {
            return ParsedSeatInfo(
                hasSeatReservation = true,
                carriage = carriage,
                seat = seat,
                placement = res.placement?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
    }

    return ParsedSeatInfo(hasSeatReservation = false)
}

fun OrderDto.toTicket(brands: Map<Int, BrandDto> = emptyMap()): Ticket {
    val trainLegs = travelSummary.legs.filter { it.legType == "train_leg" }
    // "IC 1106 Esperanto": category abbreviation (logo_text) + train name; without dictionary falls back to train name
    val trainName = trainLegs.joinToString(" → ") { it.displayName(brands) }
    return Ticket(
        id = id,
        name = trainName.ifBlank { name },
        from = trainLegs.firstOrNull()?.originStationName ?: name.substringBefore(" - "),
        to = trainLegs.lastOrNull()?.destinationStationName ?: name.substringAfterLast(" - "),
        fromAt = parseInstant(startDatetime),
        toAt = parseInstant(endDatetime),
        status = status,
        reservations = extractReservations(travelSummary.legs, reservationData, brands)
    )
}

/** base64_img is a ready 2D code image generated by the server, so ZXing is not needed. */
fun TicketDto.toCode(
    orderLegs: List<LegDto> = emptyList(),
    orderReservationData: List<ReservationDataWithTrainDto> = emptyList(),
    brands: Map<Int, BrandDto> = emptyMap(),
    singleTicketInOrder: Boolean = false,
    fallbackFromAt: Instant? = null,
    fallbackToAt: Instant? = null
): TicketCode {
    val bytes = Base64.decode(base64Img, Base64.DEFAULT)
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?: throw IOException("Cannot read code image")
    // "A - B" -> "A → B"; multiple sections in one ticket end up on separate lines
    val relation = sections
        .map { it.relation.trim().replace(" - ", " → ") }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString("\n")
    val matchedLegs = if (startStationId != null && endStationId != null) {
        orderLegs.filter { it.originStationId == startStationId && it.destinationStationId == endStationId }
    } else {
        emptyList()
    }
    val fallbackReservations = when {
        matchedLegs.isNotEmpty() -> extractReservations(matchedLegs, orderReservationData, brands)
        singleTicketInOrder -> extractReservations(orderLegs, orderReservationData, brands)
        else -> emptyList()
    }
    val seatInfo = parseTicketSeatInfo(seatsInfo, fallbackReservations)
    return TicketCode(
        owner = ownerName,
        serial = serialNumber,
        emergencyCode = emergencyCode,
        image = bitmap,
        relation = relation,
        hasSeatReservation = seatInfo.hasSeatReservation,
        carriage = seatInfo.carriage,
        seat = seatInfo.seat,
        placement = seatInfo.placement,
        fromAt = fallbackFromAt,
        toAt = fallbackToAt
    )
}
