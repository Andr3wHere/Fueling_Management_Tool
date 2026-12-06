package cz.ddt.fuelingmanagementtool.seed

import androidx.room.withTransaction
import cz.ddt.fuelingmanagementtool.data.local.AppDatabase
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelRecordEntity
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelType
import cz.ddt.fuelingmanagementtool.data.local.entity.VehicleEntity
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/**
 * Seed skript – jednorázově naplní PRÁZDNOU databázi testovacími daty (jen debug build).
 *
 * Sada: 8 vozidel, 55 záznamů tankování. Krajní případy:
 *  - 2 vozidla bez tankování (Audi A4, Renault Clio) -> konec seznamu, abecedně,
 *  - 2 vozidla se shodným datem posledního tankování (Škoda Octavia, Toyota Yaris)
 *    -> abecedně; "Š" ověřuje české řazení (Škoda musí být PŘED Toyotou),
 *  - data posledního tankování rozložená přes několik měsíců (2 dny až ~5 měsíců),
 *  - Škoda Octavia má 20 tankování za ~9 měsíců (test scrollování historie),
 *  - různý stav příznaku plného tankování (každé třetí tankování je neúplné).
 *
 * Data jsou relativní k dnešku, takže se při každém naplnění chovají stejně.
 * Vyčištění dat: viz TEST_DATA.md (smazání dat aplikace).
 */
object TestDataSeed {

    /** Vrací true, pokud byla data vložena; false, pokud databáze nebyla prázdná. */
    suspend fun seedIfEmpty(database: AppDatabase, today: LocalDate = LocalDate.now()): Boolean {
        val vehicleDao = database.vehicleDao()
        val fuelRecordDao = database.fuelRecordDao()

        val isEmpty = vehicleDao.getAllVehicles().first().isEmpty() &&
                fuelRecordDao.getAllRecords().first().isEmpty()
        if (!isEmpty) return false

        database.withTransaction {
            for (seedVehicle in SEED_VEHICLES) {
                val vehicleId = vehicleDao.insertVehicle(seedVehicle.vehicle)
                for (fueling in seedVehicle.fuelings) {
                    fuelRecordDao.insertRecord(fueling.toEntity(vehicleId, today))
                }
            }
        }
        return true
    }

    private data class SeedVehicle(
        val vehicle: VehicleEntity,
        val fuelings: List<SeedFueling>
    )

    private data class SeedFueling(
        val daysAgo: Long,
        val volumeCentilitres: Long,
        val unitPriceHalersPerLitre: Long,
        val isFullTank: Boolean
    ) {
        fun toEntity(vehicleId: Long, today: LocalDate) = FuelRecordEntity(
            date = today.minusDays(daysAgo),
            volumeCentilitres = volumeCentilitres,
            // cena celkem = objem (cl) * cena za litr (hal) / 100, zaokrouhleno
            totalPriceHalers = (volumeCentilitres * unitPriceHalersPerLitre + 50) / 100,
            unitPriceHalersPerLitre = unitPriceHalersPerLitre,
            vehicleId = vehicleId,
            isFullTank = isFullTank
        )
    }

    /**
     * Vytvoří [count] tankování: první před [firstDaysAgo] dny, další vždy o [everyDays] dní dříve.
     * Objem a cena se mírně mění, aby záznamy nevypadaly stejně.
     * Každé třetí tankování je neúplné (isFullTank = false), ostatní plná nádrž.
     */
    private fun fuelings(
        count: Int,
        firstDaysAgo: Long,
        everyDays: Long,
        baseLitres: Int,
        basePriceHalers: Long
    ): List<SeedFueling> = (0 until count).map { i ->
        SeedFueling(
            daysAgo = firstDaysAgo + i * everyDays,
            volumeCentilitres = (baseLitres + (i * 7) % 11 - 5) * 100L + (i * 37) % 100,
            unitPriceHalersPerLitre = basePriceHalers + ((i * 13) % 9 - 4) * 10L,
            isFullTank = i % 3 != 2
        )
    }

    // Pořadí vkládání je záměrně "zamíchané" – DAO vrací vozidla podle ID,
    // takže správné pořadí na obrazovce dokazuje, že funguje řazení (SCRUM-89).
    private val SEED_VEHICLES = listOf(
        SeedVehicle(
            VehicleEntity(name = "Audi A4", primaryFuelType = FuelType.DIESEL),
            fuelings = emptyList() // bez tankování
        ),
        SeedVehicle(
            VehicleEntity(name = "Ford Focus", primaryFuelType = FuelType.DIESEL),
            fuelings(count = 8, firstDaysAgo = 40, everyDays = 30, baseLitres = 45, basePriceHalers = 3650)
        ),
        SeedVehicle(
            VehicleEntity(name = "Toyota Yaris", primaryFuelType = FuelType.PETROL),
            fuelings(count = 10, firstDaysAgo = 2, everyDays = 21, baseLitres = 32, basePriceHalers = 3890)
        ),
        SeedVehicle(
            VehicleEntity(name = "Kia Ceed", primaryFuelType = FuelType.PETROL),
            fuelings(count = 3, firstDaysAgo = 150, everyDays = 25, baseLitres = 40, basePriceHalers = 3790)
        ),
        SeedVehicle(
            VehicleEntity(name = "Škoda Octavia", primaryFuelType = FuelType.PETROL),
            fuelings(count = 20, firstDaysAgo = 2, everyDays = 14, baseLitres = 42, basePriceHalers = 3890)
        ),
        SeedVehicle(
            VehicleEntity(name = "Renault Clio", primaryFuelType = FuelType.PETROL),
            fuelings = emptyList() // bez tankování
        ),
        SeedVehicle(
            VehicleEntity(name = "Hyundai i30", primaryFuelType = FuelType.DIESEL),
            fuelings(count = 4, firstDaysAgo = 95, everyDays = 20, baseLitres = 48, basePriceHalers = 3590)
        ),
        SeedVehicle(
            VehicleEntity(
                name = "Dacia Duster",
                primaryFuelType = FuelType.PETROL,
                secondaryFuelType = FuelType.LPG
            ),
            fuelings(count = 10, firstDaysAgo = 10, everyDays = 18, baseLitres = 38, basePriceHalers = 1890)
        ),
    )
}