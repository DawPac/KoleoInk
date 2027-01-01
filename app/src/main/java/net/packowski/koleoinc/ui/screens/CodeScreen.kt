package net.packowski.koleoinc.ui.screens

import androidx.annotation.ArrayRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.ButtonMMD
import com.mudita.mmd.components.text.TextMMD
import net.packowski.koleoinc.INVALID_STATUSES
import net.packowski.koleoinc.R
import net.packowski.koleoinc.SeatReservation
import net.packowski.koleoinc.Ticket
import net.packowski.koleoinc.TicketCode
import net.packowski.koleoinc.util.formatDate
import net.packowski.koleoinc.util.formatTime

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
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val relationParts = code.relation.lineSequence().firstOrNull()?.split(" → ", " - ") ?: emptyList()
                        val lastLine = code.relation.lineSequence().lastOrNull() ?: code.relation
                        val lastParts = lastLine.split(" → ", " - ")
                        val from = relationParts.firstOrNull()?.trim() ?: code.relation
                        val to = lastParts.lastOrNull()?.trim() ?: code.relation

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f)
                            ) {
                                TextMMD(
                                    text = from,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                code.fromAt?.let {
                                    TextMMD(text = it.formatTime())
                                }
                            }
                            TextMMD(text = "→")
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.End
                            ) {
                                TextMMD(
                                    text = to,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                code.toAt?.let {
                                    TextMMD(text = it.formatTime())
                                }
                            }
                        }
                        Image(
                            bitmap = code.image.asImageBitmap(),
                            contentDescription = stringResource(R.string.code),
                            contentScale = ContentScale.FillWidth,
                            filterQuality = FilterQuality.None, // sharp pixels for better scanning
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                        )
                        val textModifier = Modifier.padding(horizontal = 16.dp)
                        Row (
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                if (code.owner.isNotBlank()) TextMMD(
                                    code.owner,
                                )
                                TextMMD(code.serial)
                                code.emergencyCode?.let {
                                    TextMMD(
                                        it,
                                    )
                                }
                            }
                            if (code.hasSeatReservation) {
                                Column (
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.End
                                ) {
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
                    if (codeInt < codes.size - 1) {
                        codeInt++
                    }
                }, modifier = Modifier.weight(1f)) { TextMMD(stringResource(R.string.next)) }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(name = "Code Screen - Multi-leg Ticket")
@Composable
private fun CodeScreenPreview() {
    val sampleImage = android.graphics.Bitmap.createBitmap(200, 200, android.graphics.Bitmap.Config.ARGB_8888)
    val sampleCodes = listOf(
        TicketCode(
            owner = "Jan Kowalski",
            serial = "KOL-9981-2201",
            emergencyCode = "EM-10293",
            image = sampleImage,
            relation = "Gdańsk Główny → Warszawa Centralna",
            hasSeatReservation = true,
            carriage = 14,
            seat = 42,
            placement = "window",
            fromAt = java.time.Instant.parse("2025-06-10T06:15:00Z"),
            toAt = java.time.Instant.parse("2025-06-10T10:30:00Z")
        ),
        TicketCode(
            owner = "Jan Kowalski",
            serial = "KOL-9981-2202",
            emergencyCode = "EM-10294",
            image = sampleImage,
            relation = "Warszawa Centralna → Zakopane",
            hasSeatReservation = true,
            carriage = 5,
            seat = 12,
            placement = "aisle",
            fromAt = java.time.Instant.parse("2025-06-10T11:00:00Z"),
            toAt = java.time.Instant.parse("2025-06-10T16:45:00Z")
        )
    )
    com.mudita.mmd.ThemeMMD {
        CodeScreen(
            ticket = net.packowski.koleoinc.ui.SampleTickets.multiLegTicket1,
            codes = sampleCodes,
            loading = false,
            message = null,
            onBack = {}
        )
    }
}
