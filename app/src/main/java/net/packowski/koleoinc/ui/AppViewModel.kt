package net.packowski.koleoinc.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import net.packowski.koleoinc.BrandDto
import net.packowski.koleoinc.FullOrderDto
import net.packowski.koleoinc.KoleoApi
import net.packowski.koleoinc.KoleoHttpException
import net.packowski.koleoinc.OrderDto
import net.packowski.koleoinc.Ticket
import net.packowski.koleoinc.TicketCode
import net.packowski.koleoinc.TokenResponse
import net.packowski.koleoinc.data.SecureStore
import net.packowski.koleoinc.toCode
import net.packowski.koleoinc.toTicket
import java.io.IOException

// PASTE WEB_CLIENT_ID (or ANDROID_CLIENT_ID) from koleo/api/client.py here
private const val CLIENT_ID = "83a8978d16b584621b9f9b2f7662a441f51ac39133d4441f34f08d0c79ad5042"

class SessionExpired : Exception()

private const val KEY_TOKENS = "tokens"
private const val KEY_ORDERS = "orders"
private const val KEY_BRANDS = "brands"
private fun orderKey(id: Long) = "order_$id"

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SecureStore(app)
    private val api = KoleoApi(CLIENT_ID)
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    var screen by mutableStateOf<Screen>(
        if (store.getString(KEY_TOKENS) != null) Screen.Tickets else Screen.Login
    )
        private set
    var tickets by mutableStateOf<List<Ticket>>(emptyList())
        private set
    var codes by mutableStateOf<List<TicketCode>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    // Train categories dictionary: id -> BrandDto (abbreviation in logoText)
    private var brands: Map<Int, BrandDto> = emptyMap()

    init {
        // Load cached data first so the screen is not empty offline
        store.getString(KEY_BRANDS)?.let { cached ->
            runCatching { json.decodeFromString<List<BrandDto>>(cached) }
                .getOrNull()?.let { list -> brands = list.associateBy { it.id } }
        }
        store.getString(KEY_ORDERS)?.let { cached ->
            runCatching { json.decodeFromString<List<OrderDto>>(cached) }
                .getOrNull()?.let { tickets = it.toTickets() }
        }
        if (tickets.isEmpty()) {
            tickets = SampleTickets.list
        }
        if (screen == Screen.Tickets) refreshOrders()
    }

    // ---------- Tokens ----------

    private fun loadTokens(): TokenResponse? =
        store.getString(KEY_TOKENS)?.let { runCatching { json.decodeFromString<TokenResponse>(it) }.getOrNull() }

    private fun saveTokens(t: TokenResponse) = store.putString(KEY_TOKENS, json.encodeToString(t))

    private suspend fun refreshTokens(old: TokenResponse): TokenResponse = try {
        val fresh = api.refresh(old.refreshToken)
        saveTokens(fresh)
        fresh
    } catch (e: KoleoHttpException) {
        if (e.status == 400 || e.status == 401) throw SessionExpired() else throw e
    }

    /** Executes a query with a token; refreshes token if needed. */
    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        var tokens = loadTokens() ?: throw SessionExpired()
        if (tokens.expiresAt < System.currentTimeMillis() / 1000 + 60) tokens = refreshTokens(tokens)
        return try {
            block(tokens.accessToken)
        } catch (e: KoleoHttpException) {
            if (!e.isUnauthorized) throw e
            tokens = refreshTokens(tokens)
            block(tokens.accessToken)
        }
    }

    // ---------- Actions ----------

    fun login(username: String, password: String) {
        if (username.isBlank() || password.isEmpty() || loading) return
        viewModelScope.launch {
            loading = true
            message = null
            try {
                saveTokens(api.login(username.trim(), password))
                screen = Screen.Tickets
                loadOrders()
            } catch (e: KoleoHttpException) {
                message = if (e.status == 400 || e.status == 401) "Invalid username or password"
                else "Server error (${e.status})"
            } catch (e: IOException) {
                message = "No internet connection"
            } finally {
                loading = false
            }
        }
    }

    fun logout() {
        store.clear()
        tickets = emptyList()
        codes = emptyList()
        brands = emptyMap()
        message = null
        screen = Screen.Login
    }

    fun refreshOrders() {
        if (loading) return
        viewModelScope.launch {
            loading = true
            message = null
            loadOrders()
            loading = false
        }
    }

    /** Fetches train categories dictionary. On error, cached version (or train name) is kept. */
    private suspend fun loadBrands() {
        try {
            val list = api.brands()
            brands = list.associateBy { it.id }
            store.putString(KEY_BRANDS, json.encodeToString(list))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Intentionally ignored: category dictionary is non-critical
        }
    }

    private suspend fun loadOrders() {
        try {
            loadBrands()
            val orders = withToken { api.activeOrders(it) }
            store.putString(KEY_ORDERS, json.encodeToString(orders))
            tickets = orders.toTickets()
        } catch (e: SessionExpired) {
            logout()
            message = "Session expired, please log in again"
        } catch (e: KoleoHttpException) {
            message = "Server error (${e.status})"
        } catch (e: IOException) {
            message = "Offline mode: showing saved tickets"
        }
    }

    fun open(ticket: Ticket) {
        screen = Screen.Code(ticket)
        codes = emptyList()
        message = null
        viewModelScope.launch {
            loading = true
            val cached = store.getString(orderKey(ticket.id))
                ?.let { runCatching { json.decodeFromString<FullOrderDto>(it) }.getOrNull() }
            if (cached != null) codes = decode(cached, ticket)
            try {
                val full = withToken { api.order(it, ticket.id) }
                store.putString(orderKey(ticket.id), json.encodeToString(full))
                codes = decode(full, ticket)
            } catch (e: SessionExpired) {
                logout()
                message = "Session expired, please log in again"
            } catch (e: KoleoHttpException) {
                message = "Server error (${e.status})"
            } catch (e: IOException) {
                message = if (cached != null) "Offline mode: showing saved ticket" else "No internet connection"
            } finally {
                loading = false
            }
        }
    }

    fun back() {
        screen = Screen.Tickets
        codes = emptyList()
        message = null
    }

    private suspend fun decode(full: FullOrderDto, ticket: Ticket): List<TicketCode> =
        withContext(Dispatchers.Default) {
            val singleTicket = full.tickets.size == 1
            full.tickets.mapNotNull { ticketDto ->
                runCatching {
                    ticketDto.toCode(
                        orderLegs = full.travelSummary.legs,
                        orderReservationData = full.reservationData,
                        brands = brands,
                        singleTicketInOrder = singleTicket,
                        fallbackFromAt = ticket.fromAt,
                        fallbackToAt = ticket.toAt
                    )
                }.getOrNull()
            }
        }

    private fun List<OrderDto>.toTickets(): List<Ticket> =
        mapNotNull { runCatching { it.toTicket(brands) }.getOrNull() }.sortedBy { it.fromAt }
}
