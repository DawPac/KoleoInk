package net.packowski.koleoinc.ui

import net.packowski.koleoinc.Ticket

// ============================================================
// Application Navigation State
// ============================================================

sealed interface Screen {
    data object Login : Screen
    data object Tickets : Screen
    data class Code(val ticket: Ticket) : Screen
}
