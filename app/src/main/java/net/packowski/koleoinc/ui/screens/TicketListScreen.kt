package net.packowski.koleoinc.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.ButtonMMD
import com.mudita.mmd.components.divider.HorizontalDividerMMD
import com.mudita.mmd.components.text.TextMMD
import net.packowski.koleoinc.INVALID_STATUSES
import net.packowski.koleoinc.R
import net.packowski.koleoinc.Ticket
import net.packowski.koleoinc.util.formatDate
import net.packowski.koleoinc.util.formatTime

@Composable
fun TicketListScreen(
    tickets: List<Ticket>,
    loading: Boolean,
    message: String?,
    onClick: (Ticket) -> Unit,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    page: Int = 0
) {
    var currentPage by remember(tickets) { mutableIntStateOf(page) }
    val pageSize = 3
    val totalPages = if (tickets.isEmpty()) 0 else (tickets.size + pageSize - 1) / pageSize
    val paginatedTickets = remember(tickets, currentPage) {
        tickets.drop(currentPage * pageSize).take(pageSize)
    }

    Column(Modifier.fillMaxSize()) {
        HorizontalDividerMMD(modifier = Modifier.padding(horizontal = 16.dp))
        message?.let { TextMMD(it, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        if (tickets.isEmpty() && !loading) {
            TextMMD(stringResource(R.string.no_tickets), modifier = Modifier.padding(16.dp))
        }
        TicketList(paginatedTickets, modifier = Modifier.weight(1f), onClick = onClick)
        Column {
            if (tickets.size > pageSize) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ButtonMMD(
                        onClick = {
                            if (currentPage > 0) currentPage--
                        },
                        enabled = currentPage > 0,
                        modifier = Modifier.weight(1f)
                    ) { TextMMD(stringResource(R.string.previous)) }
                    ButtonMMD(
                        onClick = {
                            if (currentPage < totalPages - 1) currentPage++
                        },
                        enabled = currentPage < totalPages - 1,
                        modifier = Modifier.weight(1f)
                    ) { TextMMD(stringResource(R.string.next)) }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ButtonMMD(
                    onRefresh,
                    modifier = Modifier.weight(1f)
                ) { TextMMD(if (loading) stringResource(R.string.loading) else stringResource(R.string.refresh)) }
                ButtonMMD(
                    onLogout,
                    modifier = Modifier.weight(1f)
                ) { TextMMD(stringResource(R.string.logout)) }
            }
        }
    }
}

@Composable
fun TicketList(
    tickets: List<Ticket>,
    modifier: Modifier = Modifier,
    pageSize: Int = 3,
    onClick: (Ticket) -> Unit
) {
    Column(modifier = modifier.fillMaxSize()) {
        repeat(pageSize) { index ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (index < tickets.size) {
                        TicketItem(ticket = tickets[index], onClick = onClick)
                    }
                }
                HorizontalDividerMMD(modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
fun TicketItem(
    ticket: Ticket,
    onClick: (Ticket) -> Unit
) {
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
        if (ticket.status in INVALID_STATUSES) {
            TextMMD(
                text = stringResource(R.string.not_valid),
                modifier = Modifier.padding(start = 64.dp)
            )
        } else {
            TextMMD(
                text = ticket.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 64.dp)
            )
        }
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
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "Ticket List Screen")
@Composable
private fun TicketListScreenPreview() {
    com.mudita.mmd.ThemeMMD {
        TicketListScreen(
            tickets = net.packowski.koleoinc.ui.SampleTickets.list,
            loading = false,
            message = null,
            onClick = {},
            onRefresh = {},
            onLogout = {}
        )
    }
}

