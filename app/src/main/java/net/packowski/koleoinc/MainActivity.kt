package net.packowski.koleoinc

// Wymaga pliku KoleoApi.kt w tym samym pakiecie.
// Zależności: okhttp, kotlinx-serialization-json (+ plugin serialization), MMD, activity-compose.
// AndroidManifest.xml: <uses-permission android:name="android.permission.INTERNET" />
// minSdk 26 (java.time).

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mudita.mmd.ThemeMMD
import com.mudita.mmd.components.buttons.ButtonMMD
import com.mudita.mmd.components.divider.HorizontalDividerMMD
import com.mudita.mmd.components.lazy.LazyColumnMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.text_field.TextFieldMMD
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import androidx.compose.ui.res.stringResource
// WKLEJ tutaj WEB_CLIENT_ID (lub ANDROID_CLIENT_ID) z koleo/api/client.py
private const val CLIENT_ID = "83a8978d16b584621b9f9b2f7662a441f51ac39133d4441f34f08d0c79ad5042"

private val INVALID_STATUSES = setOf("refunded", "exchanged", "being_refunded", "being_exchanged")

// ============================================================
// Bezpieczny magazyn: AES-GCM, klucz w Android Keystore
// ============================================================

class SecureStore(context: Context) {
    private val prefs = context.getSharedPreferences("koleo_secure", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun putString(name: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val blob = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(name, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
    }

    fun getString(name: String): String? {
        val stored = prefs.getString(name, null) ?: return null
        return try {
            val blob = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 0, IV_SIZE))
            String(cipher.doFinal(blob, IV_SIZE, blob.size - IV_SIZE), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val ALIAS = "koleo_secure_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}

// ============================================================
// Stan aplikacji
// ============================================================

sealed interface Screen {
    data object Login : Screen
    data object Tickets : Screen
    data class Code(val ticket: Ticket) : Screen
}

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

    // słownik kategorii pociągów: id -> BrandDto (skrót w logoText)
    private var brands: Map<Int, BrandDto> = emptyMap()

    init {
        // najpierw dane z cache, żeby ekran nie był pusty bez zasięgu
        store.getString(KEY_BRANDS)?.let { cached ->
            runCatching { json.decodeFromString<List<BrandDto>>(cached) }
                .getOrNull()?.let { list -> brands = list.associateBy { it.id } }
        }
        store.getString(KEY_ORDERS)?.let { cached ->
            runCatching { json.decodeFromString<List<OrderDto>>(cached) }
                .getOrNull()?.let { tickets = it.toTickets() }
        }
        if (screen == Screen.Tickets) refreshOrders()
    }

    // ---------- tokeny ----------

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

    /** Wykonuje zapytanie z tokenem; w razie potrzeby odświeża token. */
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

    // ---------- akcje ----------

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
                message = if (e.status == 400 || e.status == 401) "Nieprawidłowy login lub hasło"
                else "Błąd serwera (${e.status})"
            } catch (e: IOException) {
                message = "Brak połączenia z internetem"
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

    /** Pobiera słownik kategorii. Przy błędzie zostaje wersja z cache (lub sama nazwa pociągu). */
    private suspend fun loadBrands() {
        try {
            val list = api.brands()
            brands = list.associateBy { it.id }
            store.putString(KEY_BRANDS, json.encodeToString(list))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // celowo ignorujemy: słownik nie jest krytyczny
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
            message = "Sesja wygasła, zaloguj się ponownie"
        } catch (e: KoleoHttpException) {
            message = "Błąd serwera (${e.status})"
        } catch (e: IOException) {
            message = "Tryb offline: pokazuję zapisane bilety"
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
            if (cached != null) codes = decode(cached)
            try {
                val full = withToken { api.order(it, ticket.id) }
                store.putString(orderKey(ticket.id), json.encodeToString(full))
                codes = decode(full)
            } catch (e: SessionExpired) {
                logout()
                message = "Sesja wygasła, zaloguj się ponownie"
            } catch (e: KoleoHttpException) {
                message = "Błąd serwera (${e.status})"
            } catch (e: IOException) {
                message = if (cached != null) "Tryb offline: pokazuję zapisany bilet" else "Brak połączenia z internetem"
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

    private suspend fun decode(full: FullOrderDto): List<TicketCode> =
        withContext(Dispatchers.Default) {
            val singleTicket = full.tickets.size == 1
            full.tickets.mapNotNull {
                runCatching {
                    it.toCode(full.travelSummary.legs, full.reservationData, brands, singleTicket)
                }.getOrNull()
            }
        }

    private fun List<OrderDto>.toTickets(): List<Ticket> =
        mapNotNull { runCatching { it.toTicket(brands) }.getOrNull() }.sortedBy { it.fromAt }
}

// ============================================================
// Activity
// ============================================================

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ThemeMMD {
                Box(Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()) {
                    AppRoot(vm)
                }
            }
        }
    }
}

@Composable
fun AppRoot(vm: AppViewModel) {
    BackHandler(enabled = vm.screen is Screen.Code) { vm.back() }

    when (val s = vm.screen) {
        Screen.Login -> LogInScreen(
            loading = vm.loading,
            error = vm.message,
            onLogin = vm::login
        )

        Screen.Tickets -> TicketListScreen(
            tickets = vm.tickets,
            loading = vm.loading,
            message = vm.message,
            onClick = vm::open,
            onRefresh = vm::refreshOrders,
            onLogout = vm::logout
        )

        is Screen.Code -> CodeScreen(
            ticket = s.ticket,
            codes = vm.codes,
            loading = vm.loading,
            message = vm.message,
            onBack = vm::back
        )
    }
}

// ============================================================
// Ekrany
// ============================================================

@Composable
fun LogInScreen(loading: Boolean, error: String?, onLogin: (String, String) -> Unit) {
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TextMMD("KoleoInk")
        TextMMD("100% miłości do kolei.")
        Spacer(modifier = Modifier.weight(1f))
        TextMMD(stringResource(R.string.login))
        TextFieldMMD(
            value = login,
            onValueChange = { login = it },
            singleLine = true
        )
        Spacer(modifier = Modifier.height(32.dp))
        TextMMD(stringResource(R.string.password))
        TextFieldMMD(
            value = password,
            onValueChange = { password = it },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        Spacer(modifier = Modifier.weight(1f))
        error?.let {
            TextMMD(it)
            Spacer(modifier = Modifier.height(16.dp))
        }
        ButtonMMD({ onLogin(login, password) }, modifier = Modifier.fillMaxWidth()) {
            TextMMD(if (loading) stringResource(R.string.logging) else stringResource(R.string.to_login))
        }
    }
}

@Composable
fun TicketListScreen(
    tickets: List<Ticket>,
    loading: Boolean,
    message: String?,
    onClick: (Ticket) -> Unit,
    onRefresh: () -> Unit,
    onLogout: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        HorizontalDividerMMD(modifier = Modifier.padding(horizontal = 16.dp))
        message?.let { TextMMD(it, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        if (tickets.isEmpty() && !loading) {
            TextMMD(stringResource(R.string.no_tickets), modifier = Modifier.padding(16.dp))
        }
        TicketList(tickets, modifier = Modifier.weight(1f), onClick = onClick)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ButtonMMD(onRefresh, modifier = Modifier.weight(1f)) { TextMMD(if (loading) stringResource(R.string.loading) else stringResource(R.string.refresh)) }
            ButtonMMD(onLogout, modifier = Modifier.weight(1f)) { TextMMD(stringResource(R.string.logout)) }
        }
    }
}

@Composable
fun TicketList(
    tickets: List<Ticket>,
    modifier: Modifier = Modifier,
    onClick: (Ticket) -> Unit
) {
    LazyColumnMMD(modifier = modifier.fillMaxSize()) {
        items(tickets, key = { it.id }) { ticket ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onClick(ticket) }
                    .padding(vertical = 8.dp)
            ) {
                TextMMD(
                    ticket.fromAt.formatDate(),
                    modifier = Modifier.padding(start = 32.dp)
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextMMD(
                        text = ticket.from,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 32.dp, end = 16.dp)
                            .padding(vertical = 8.dp)
                    )
                    TextMMD(
                        text = ticket.fromAt.formatTime(),
                        modifier = Modifier
                            .padding(end = 32.dp)
                            .padding(vertical = 8.dp)
                    )
                }
                TextMMD(
                    text = ticket.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 64.dp)
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextMMD(
                        text = ticket.to,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 32.dp, end = 16.dp)
                            .padding(vertical = 8.dp)
                    )
                    TextMMD(
                        text = ticket.toAt.formatTime(),
                        modifier = Modifier
                            .padding(end = 32.dp)
                            .padding(vertical = 8.dp)
                    )
                }
                if (ticket.status in INVALID_STATUSES) {
                    TextMMD(
                        text = stringResource(R.string.not_valid),
                        modifier = Modifier.padding(start = 32.dp)
                    )
                }
            }
            HorizontalDividerMMD(modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
private fun SeatReservation.formatText(): String {
    if (message != null) {
        return listOfNotNull(trainName, message).joinToString(": ")
    }
    val parts = buildList {
        carriage?.let { add(stringResource(R.string.carriage, it)) }
        seats?.let { seatStr ->
            val seatLabel = stringResource(R.string.seat, seatStr)
            add(if (placement != null) "$seatLabel ($placement)" else seatLabel)
        }
    }
    val details = parts.joinToString(" · ")
    if (details.isEmpty()) return ""
    return if (trainName != null) "$trainName: $details" else details
}

@Composable
fun CodeScreen(
    ticket: Ticket,
    codes: List<TicketCode>,
    loading: Boolean,
    message: String?,
    onBack: () -> Unit
) {
    var codeInt by remember(ticket.id) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(8.dp))
        message?.let { TextMMD(it, modifier = Modifier.padding(16.dp)) }

        Box(modifier = Modifier
            .weight(1f)
            .fillMaxWidth()) {
            when {
                ticket.status in INVALID_STATUSES ->
                    TextMMD(
                        stringResource(R.string.not_valid),
                        modifier = Modifier.padding(16.dp)
                    )

                codes.isEmpty() && loading ->
                    TextMMD(stringResource(R.string.loading), modifier = Modifier.padding(16.dp))

                codes.isEmpty() ->
                    TextMMD(stringResource(R.string.no_codes), modifier = Modifier.padding(16.dp))

                else -> {
                    val code = codes[codeInt.coerceAtMost(codes.lastIndex)]
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(top = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TextMMD(code.relation, modifier = Modifier.padding(bottom = 8.dp))
                        Image(
                            bitmap = code.image.asImageBitmap(),
                            contentDescription = stringResource(R.string.code),
                            contentScale = ContentScale.FillWidth,
                            filterQuality = FilterQuality.None, // ostre piksele, lepsze skanowanie
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        val textModifier = Modifier.padding(horizontal = 16.dp)
                        Row {
                            Column {
                                if (code.owner.isNotBlank()) TextMMD(
                                    code.owner,
                                    modifier = textModifier
                                )
                                TextMMD(code.serial, modifier = textModifier)
                                code.emergencyCode?.let {
                                    TextMMD(
                                        it,
                                        modifier = textModifier
                                    )
                                }
                            }
                            if (code.hasSeatReservation) {
                                Column {
                                    code.carriage?.let { TextMMD(stringResource(R.string.carriage, it)) }
                                    code.seat?.let { TextMMD(stringResource(R.string.seat, it)) }
                                    code.placement?.let { TextMMD(it) }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (codes.size > 1) {
                ButtonMMD({
                    if (codeInt > 0) {
                        codeInt--
                    }
                }, modifier = Modifier.weight(1f)) { TextMMD(stringResource(R.string.previous)) }
                ButtonMMD({
                    if (codeInt < codes.size-1) {
                        codeInt++
                    }
                }, modifier = Modifier.weight(1f)) { TextMMD(stringResource(R.string.next)) }
            }
        }
    }
}

// ============================================================
// Formatowanie dat
// ============================================================

private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)

private fun Instant.formatTime(): String =
    atZone(ZoneId.systemDefault()).format(timeFormatter)

private fun Instant.formatDate(): String =
    atZone(ZoneId.systemDefault()).format(dateFormatter.withLocale(Locale.getDefault()))