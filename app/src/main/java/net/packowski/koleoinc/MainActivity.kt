package net.packowski.koleoinc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mudita.mmd.ThemeMMD
import net.packowski.koleoinc.ui.AppViewModel
import net.packowski.koleoinc.ui.Screen
import net.packowski.koleoinc.ui.screens.CodeScreen
import net.packowski.koleoinc.ui.screens.LogInScreen
import net.packowski.koleoinc.ui.screens.TicketListScreen

val INVALID_STATUSES = setOf("refunded", "exchanged", "being_refunded", "being_exchanged")

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ThemeMMD {
                Box(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                ) {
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
