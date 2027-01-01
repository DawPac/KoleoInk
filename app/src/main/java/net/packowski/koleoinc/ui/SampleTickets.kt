package net.packowski.koleoinc.ui

import net.packowski.koleoinc.SeatReservation
import net.packowski.koleoinc.Ticket
import java.time.Instant

object SampleTickets {
    val multiLegTicket1 = Ticket(
        id = 1001L,
        name = "IC 3514 Kolberg → TLK 35170 Karpaty",
        from = "Gdańsk Główny",
        to = "Zakopane",
        fromAt = Instant.parse("2025-06-10T06:15:00Z"),
        toAt = Instant.parse("2025-06-10T16:45:00Z"),
        status = "paid",
        reservations = listOf(
            SeatReservation(
                trainName = "IC 3514 Kolberg",
                carriage = "14",
                seats = "42, 44",
                placement = "window",
                travelClass = "2"
            ),
            SeatReservation(
                trainName = "TLK 35170 Karpaty",
                carriage = "05",
                seats = "12",
                placement = "aisle",
                travelClass = "2"
            )
        )
    )

    val multiLegTicket2 = Ticket(
        id = 1002L,
        name = "REG 55301 → IC 1106 Esperanto → EIC 1300 Małopolska",
        from = "Gdynia Główna",
        to = "Kraków Główny",
        fromAt = Instant.parse("2025-06-12T07:30:00Z"),
        toAt = Instant.parse("2025-06-12T14:10:00Z"),
        status = "paid",
        reservations = listOf(
            SeatReservation(
                trainName = "REG 55301",
                message = "No seat guarantee (Free seating)"
            ),
            SeatReservation(
                trainName = "IC 1106 Esperanto",
                carriage = "11",
                seats = "65",
                placement = "window",
                compartmentType = "non-compartment",
                travelClass = "1"
            ),
            SeatReservation(
                trainName = "EIC 1300 Małopolska",
                carriage = "03",
                seats = "21, 23",
                placement = "middle",
                travelClass = "1"
            )
        )
    )

    val singleLegTicket = Ticket(
        id = 1003L,
        name = "EIC 4500 Sobieski",
        from = "Warszawa Centralna",
        to = "Katowice",
        fromAt = Instant.parse("2025-06-15T10:00:00Z"),
        toAt = Instant.parse("2025-06-15T12:25:00Z"),
        status = "paid",
        reservations = listOf(
            SeatReservation(
                carriage = "07",
                seats = "31",
                placement = "window",
                compartmentType = "compartment carriage",
                travelClass = "1"
            )
        )
    )

    val multiLegRefundedTicket = Ticket(
        id = 1004L,
        name = "TLK 53102 Staszic → IC 38100 Malczewski",
        from = "Lublin Główny",
        to = "Szczecin Główny",
        fromAt = Instant.parse("2025-06-20T09:10:00Z"),
        toAt = Instant.parse("2025-06-20T18:50:00Z"),
        status = "refunded",
        reservations = listOf(
            SeatReservation(
                trainName = "TLK 53102 Staszic",
                carriage = "12",
                seats = "51",
                placement = "aisle"
            ),
            SeatReservation(
                trainName = "IC 38100 Malczewski",
                carriage = "08",
                seats = "83",
                placement = "window"
            )
        )
    )

    val commuterTicket = Ticket(
        id = 1005L,
        name = "KM 91820",
        from = "Skierniewice",
        to = "Warszawa Główna",
        fromAt = Instant.parse("2025-06-25T17:40:00Z"),
        toAt = Instant.parse("2025-06-25T18:35:00Z"),
        status = "paid",
        reservations = emptyList()
    )

    val list = listOf(
        multiLegTicket1,
        multiLegTicket2,
        singleLegTicket,
        multiLegRefundedTicket,
        commuterTicket
    )
}
