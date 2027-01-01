package net.packowski.koleoinc

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KoleoApiTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Test
    fun `OrderDto parses leg reservations and maps to Ticket`() {
        val raw = """
            {
              "id": 12345,
              "name": "Warszawa Centralna - Kraków Główny",
              "status": "paid",
              "start_datetime": "2026-12-04T08:00:00+01:00",
              "end_datetime": "2026-12-04T10:30:00+01:00",
              "travel_summary": {
                "legs": [
                  {
                    "leg_type": "train_leg",
                    "train_nr": 1301,
                    "train_brand_id": 1,
                    "train_full_name": "1301",
                    "origin_station_id": 100,
                    "destination_station_id": 200,
                    "origin_station_name": "Warszawa Centralna",
                    "destination_station_name": "Kraków Główny",
                    "no_reservation_message": null,
                    "reservations": [
                      {
                        "place_type_category_key": "seat_1",
                        "carriage_nr": "14",
                        "compartment_type_name": "wagon bezprzedziałowy",
                        "travel_class": "2",
                        "place_numbers": "42\u201344",
                        "place_placements": "okno"
                      }
                    ]
                  }
                ]
              },
              "reservation_data": []
            }
        """.trimIndent()

        val brands = mapOf(1 to BrandDto(id = 1, name = "EIP", logoText = "EIP"))
        val order = json.decodeFromString<OrderDto>(raw)
        val ticket = order.toTicket(brands)

        assertEquals("EIP 1301", ticket.name)
        assertEquals(1, ticket.reservations.size)
        assertEquals(
            SeatReservation(
                trainName = null,
                carriage = "14",
                seats = "42, 44",
                placement = "okno",
                compartmentType = "wagon bezprzedziałowy",
                travelClass = "2",
                message = null
            ),
            ticket.reservations.first()
        )
    }

    @Test
    fun `OrderDto falls back to reservation_data when leg reservations empty`() {
        val raw = """
            {
              "id": 999,
              "name": "Gdańsk Główny - Warszawa Centralna",
              "status": "paid",
              "start_datetime": "2026-12-04T12:00:00+01:00",
              "end_datetime": "2026-12-04T15:00:00+01:00",
              "travel_summary": {
                "legs": [
                  {
                    "leg_type": "train_leg",
                    "train_nr": 5102,
                    "train_brand_id": 2,
                    "train_full_name": "5102",
                    "origin_station_name": "Gdańsk Główny",
                    "destination_station_name": "Warszawa Centralna",
                    "reservations": []
                  }
                ]
              },
              "reservation_data": [
                {
                  "train_nr": "5102",
                  "reservations_data": [
                    {
                      "carriage_nr": "7",
                      "compartment_type_name": "wagon przedziałowy",
                      "place_type_category_key": "seat_1",
                      "seat_class": 2,
                      "places": [
                        { "seat_nr": "61", "type": "okno" },
                        { "seat_nr": "62", "type": "środek" }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val order = json.decodeFromString<OrderDto>(raw)
        val ticket = order.toTicket()

        assertEquals(1, ticket.reservations.size)
        assertEquals(
            SeatReservation(
                trainName = null,
                carriage = "7",
                seats = "61, 62",
                placement = "okno, środek",
                compartmentType = "wagon przedziałowy",
                travelClass = "2",
                message = null
            ),
            ticket.reservations.first()
        )
    }

    @Test
    fun `OrderDto ignores carriage 0 and uses no_reservation_message`() {
        val raw = """
            {
              "id": 777,
              "name": "Łódź Fabryczna - Warszawa Centralna",
              "status": "paid",
              "start_datetime": "2026-12-04T09:00:00+01:00",
              "end_datetime": "2026-12-04T10:20:00+01:00",
              "travel_summary": {
                "legs": [
                  {
                    "leg_type": "train_leg",
                    "train_brand_id": 2,
                    "train_full_name": "19110",
                    "origin_station_name": "Łódź Fabryczna",
                    "destination_station_name": "Warszawa Centralna",
                    "no_reservation_message": "Brak gwarancji miejsca do siedzenia",
                    "reservations": [
                      {
                        "carriage_nr": "0",
                        "place_numbers": ""
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val order = json.decodeFromString<OrderDto>(raw)
        val ticket = order.toTicket()

        assertEquals(1, ticket.reservations.size)
        assertEquals(
            SeatReservation(message = "Brak gwarancji miejsca do siedzenia"),
            ticket.reservations.first()
        )
    }

    @Test
    fun `multi-leg order prefixes each reservation with train name`() {
        val raw = """
            {
              "id": 555,
              "name": "A - C",
              "status": "paid",
              "start_datetime": "2026-12-04T07:00:00+01:00",
              "end_datetime": "2026-12-04T12:00:00+01:00",
              "travel_summary": {
                "legs": [
                  {
                    "leg_type": "train_leg",
                    "train_brand_id": 1,
                    "train_full_name": "1100",
                    "origin_station_name": "A",
                    "destination_station_name": "B",
                    "reservations": [
                      { "carriage_nr": "3", "place_numbers": "12" }
                    ]
                  },
                  {
                    "leg_type": "walk_leg"
                  },
                  {
                    "leg_type": "train_leg",
                    "train_brand_id": 2,
                    "train_full_name": "2200",
                    "origin_station_name": "B",
                    "destination_station_name": "C",
                    "reservations": [
                      { "carriage_nr": "8", "place_numbers": "55" }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val brands = mapOf(
            1 to BrandDto(id = 1, name = "IC", logoText = "IC"),
            2 to BrandDto(id = 2, name = "TLK", logoText = "TLK")
        )
        val ticket = json.decodeFromString<OrderDto>(raw).toTicket(brands)

        assertEquals(2, ticket.reservations.size)
        assertEquals("IC 1100", ticket.reservations[0].trainName)
        assertEquals("3", ticket.reservations[0].carriage)
        assertEquals("12", ticket.reservations[0].seats)
        assertEquals("TLK 2200", ticket.reservations[1].trainName)
        assertEquals("8", ticket.reservations[1].carriage)
        assertEquals("55", ticket.reservations[1].seats)
    }

    @Test
    fun `parseTicketSeatInfo parses seats_info string into structured fields`() {
        assertEquals(
            ParsedSeatInfo(
                hasSeatReservation = true,
                carriage = 14,
                seat = 42,
                placement = "okno"
            ),
            parseTicketSeatInfo("Wagon: 14 (bezprzedziałowy)\nMiejsce: 42 (okno)")
        )

        assertEquals(
            ParsedSeatInfo(
                hasSeatReservation = true,
                carriage = 7,
                seat = 18,
                placement = null
            ),
            parseTicketSeatInfo("Wagon: 7 (przedziałowy)\nMiejsce: 18")
        )

        assertEquals(
            ParsedSeatInfo(hasSeatReservation = false),
            parseTicketSeatInfo("Wagon: 0 ()\nBrak gwarancji miejsca do siedzenia")
        )
        assertEquals(
            ParsedSeatInfo(hasSeatReservation = false),
            parseTicketSeatInfo("Wagon: 0 ()")
        )
    }

    @Test
    fun `parseTicketSeatInfo falls back to leg reservations when seats_info missing`() {
        val raw = """
            {
              "id": 12345,
              "tickets": [
                {
                  "owner_name": "Jan Kowalski",
                  "serial_number": "ABC123",
                  "base64_img": "",
                  "start_station_id": 100,
                  "end_station_id": 200,
                  "train_class": 2,
                  "seats_info": null
                }
              ],
              "travel_summary": {
                "legs": [
                  {
                    "leg_type": "train_leg",
                    "origin_station_id": 100,
                    "destination_station_id": 200,
                    "reservations": [
                      { "carriage_nr": "14", "place_numbers": "42", "place_placements": "okno" }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val fullOrder = json.decodeFromString<FullOrderDto>(raw)
        val ticket = fullOrder.tickets.first()
        val matchedLegs = fullOrder.travelSummary.legs.filter {
            it.originStationId == ticket.startStationId && it.destinationStationId == ticket.endStationId
        }
        val fallback = extractReservations(matchedLegs, fullOrder.reservationData)

        assertEquals(
            ParsedSeatInfo(
                hasSeatReservation = true,
                carriage = 14,
                seat = 42,
                placement = "okno"
            ),
            parseTicketSeatInfo(ticket.seatsInfo, fallback)
        )
        assertNull(ticket.seatsInfo)
    }
}
