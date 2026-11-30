package cz.ddt.fuelingmanagementtool.feature.vehicle

import cz.ddt.fuelingmanagementtool.data.local.entity.FuelType
import cz.ddt.fuelingmanagementtool.data.local.entity.VehicleEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class VehicleSortingTest {

    private fun vehicle(id: Long, name: String) = VehicleEntity(
        id = id,
        name = name,
        primaryFuelType = FuelType.PETROL
    )

    private fun names(vehicles: List<VehicleEntity>) = vehicles.map { it.name }

    @Test
    fun `vehicles with fueling are sorted by last fueling date descending`() {
        val vehicles = listOf(
            vehicle(1, "Octavia"),
            vehicle(2, "Fabia"),
            vehicle(3, "Superb")
        )
        val lastFuelingDates = mapOf(
            1L to LocalDate.of(2026, 11, 10),
            2L to LocalDate.of(2026, 11, 25),
            3L to LocalDate.of(2026, 11, 15)
        )

        val result = sortVehiclesByLastFueling(vehicles, lastFuelingDates)

        assertEquals(listOf("Fabia", "Superb", "Octavia"), names(result))
    }

    @Test
    fun `vehicles without fueling are at the end sorted by name`() {
        val vehicles = listOf(
            vehicle(1, "Zetor"),
            vehicle(2, "Octavia"),
            vehicle(3, "Audi")
        )
        val lastFuelingDates = mapOf(
            2L to LocalDate.of(2026, 11, 20)
        )

        val result = sortVehiclesByLastFueling(vehicles, lastFuelingDates)

        assertEquals(listOf("Octavia", "Audi", "Zetor"), names(result))
    }

    @Test
    fun `vehicles with the same last fueling date are sorted by name`() {
        val sameDate = LocalDate.of(2026, 11, 25)
        val vehicles = listOf(
            vehicle(1, "BMW 320d"),
            vehicle(2, "Audi A4"),
            vehicle(3, "Citroen C3")
        )
        val lastFuelingDates = mapOf(
            1L to sameDate,
            2L to sameDate,
            3L to sameDate
        )

        val result = sortVehiclesByLastFueling(vehicles, lastFuelingDates)

        assertEquals(listOf("Audi A4", "BMW 320d", "Citroen C3"), names(result))
    }

    @Test
    fun `combination of all cases matches reference AVD data`() {
        val vehicles = listOf(
            vehicle(1, "Testovaci auto"),
            vehicle(2, "Škoda Octavia"),
            vehicle(3, "Dacia Duster"),
            vehicle(4, "BMW 320d"),
            vehicle(5, "Citroen C3"),
            vehicle(6, "Audi A4")
        )
        val lastFuelingDates = mapOf(
            1L to LocalDate.of(2026, 11, 21),
            2L to LocalDate.of(2026, 11, 23),
            4L to LocalDate.of(2026, 11, 25),
            5L to LocalDate.of(2026, 11, 15),
            6L to LocalDate.of(2026, 11, 25)
        )

        val result = sortVehiclesByLastFueling(vehicles, lastFuelingDates)

        assertEquals(
            listOf(
                "Audi A4",
                "BMW 320d",
                "Škoda Octavia",
                "Testovaci auto",
                "Citroen C3",
                "Dacia Duster"
            ),
            names(result)
        )
    }

    @Test
    fun `names are sorted by Czech alphabet and ignore letter case`() {
        val vehicles = listOf(
            vehicle(1, "Dacia"),
            vehicle(2, "Čezeta"),
            vehicle(3, "citroen")
        )

        val result = sortVehiclesByLastFueling(vehicles, emptyMap())

        assertEquals(listOf("citroen", "Čezeta", "Dacia"), names(result))
    }

    @Test
    fun `empty list returns empty list`() {
        val result = sortVehiclesByLastFueling(emptyList(), emptyMap())

        assertEquals(emptyList<VehicleEntity>(), result)
    }
}