package cz.ddt.fuelingmanagementtool.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cz.ddt.fuelingmanagementtool.data.local.dao.FuelRecordDao
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelType
import cz.ddt.fuelingmanagementtool.data.local.entity.VehicleEntity
import cz.ddt.fuelingmanagementtool.data.repository.FuelRecordRepository
import cz.ddt.fuelingmanagementtool.feature.fuel_record.FuelRecordViewModel
import cz.ddt.fuelingmanagementtool.feature.fuel_record.OdometerError
import cz.ddt.fuelingmanagementtool.feature.fuel_record.toSaveErrorMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class FuelRecordOdometerIntegrationTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var fuelRecordDao: FuelRecordDao
    private lateinit var repository: FuelRecordRepository
    private lateinit var viewModel: FuelRecordViewModel
    private var vehicleId: Long = 0L

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).build()
        fuelRecordDao = database.fuelRecordDao()
        repository = FuelRecordRepository(fuelRecordDao)
        viewModel = FuelRecordViewModel(
            fuelRecordDao = fuelRecordDao,
            fuelRecordRepository = repository
        )
        vehicleId = database.vehicleDao().insertVehicle(
            VehicleEntity(
                name = "Škoda Octavia",
                primaryFuelType = FuelType.PETROL
            )
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun saveAndAwait(action: () -> Unit) {
        withContext(Dispatchers.Main) {
            action()
        }
        viewModel.isSaving.first { !it }
    }

    // TC-1: Záznam tankování bez zadaného odometru (null) se uloží a načte bez chyby.
    @Test
    fun tc1_saveAndLoadRecordWithoutOdometerPersistsNull() = runTest {
        saveAndAwait {
            viewModel.saveRecord(
                date = "2026-12-12",
                liters = "42,5",
                price = "1520",
                unitPrice = "35,76",
                vehicleId = vehicleId,
                odometerKm = ""
            )
        }

        assertNull(viewModel.saveError.value)
        assertTrue(viewModel.saveSuccessful.value)

        val allRecords = fuelRecordDao.getAllRecords().first()
        assertEquals(1, allRecords.size)
        val loaded = repository.getRecordById(allRecords.single().id)
        assertEquals(LocalDate.of(2026, 12, 12), loaded?.date)
        assertNull(loaded?.odometerKm)
    }

    // TC-2: Záznam tankování se zadaným stavem odometru (celé km) hodnotu uloží a při opětovném načtení vrátí přesně stejné číslo.
    @Test
    fun tc2_saveAndLoadRecordWithOdometerReturnsExactValue() = runTest {
        saveAndAwait {
            viewModel.saveRecord(
                date = "2026-12-12",
                liters = "42,5",
                price = "1520",
                unitPrice = "35,76",
                vehicleId = vehicleId,
                odometerKm = "123456"
            )
        }

        assertNull(viewModel.saveError.value)
        assertTrue(viewModel.saveSuccessful.value)

        val allRecords = fuelRecordDao.getAllRecords().first()
        assertEquals(1, allRecords.size)
        val loaded = repository.getRecordById(allRecords.single().id)
        assertEquals(123456, loaded?.odometerKm)
    }

    // TC-3: Úprava existujícího záznamu umožňuje stav odometru doplnit, změnit i smazat (zpět na null).
    @Test
    fun tc3_editExistingRecordAllowsAddingChangingAndClearingOdometer() = runTest {
        saveAndAwait {
            viewModel.saveRecord(
                date = "2026-12-12",
                liters = "40,0",
                price = "1440",
                unitPrice = "36,00",
                vehicleId = vehicleId,
                odometerKm = ""
            )
        }
        val recordId = fuelRecordDao.getAllRecords().first().single().id
        val initial = repository.getRecordById(recordId)!!
        assertNull(initial.odometerKm)

        // Doplnit (null -> 125000)
        saveAndAwait {
            viewModel.saveRecord(
                date = "2026-12-12",
                liters = "40,0",
                price = "1440",
                unitPrice = "36,00",
                vehicleId = vehicleId,
                originalRecord = initial,
                odometerKm = "125000"
            )
        }
        assertTrue(viewModel.saveSuccessful.value)
        val afterAdd = repository.getRecordById(recordId)!!
        assertEquals(125000, afterAdd.odometerKm)

        // Změnit (125000 -> 130500)
        saveAndAwait {
            viewModel.saveRecord(
                date = "2026-12-12",
                liters = "40,0",
                price = "1440",
                unitPrice = "36,00",
                vehicleId = vehicleId,
                originalRecord = afterAdd,
                odometerKm = "130500"
            )
        }
        assertTrue(viewModel.saveSuccessful.value)
        val afterChange = repository.getRecordById(recordId)!!
        assertEquals(130500, afterChange.odometerKm)

        // Smazat zpět na null (130500 -> "")
        saveAndAwait {
            viewModel.saveRecord(
                date = "2026-12-12",
                liters = "40,0",
                price = "1440",
                unitPrice = "36,00",
                vehicleId = vehicleId,
                originalRecord = afterChange,
                odometerKm = ""
            )
        }
        assertTrue(viewModel.saveSuccessful.value)
        val afterClear = repository.getRecordById(recordId)!!
        assertNull(afterClear.odometerKm)
    }

    // TC-4: Neplatný stav odometru (záporná hodnota nebo necelé číslo) je validací odmítnut (záznam se neuloží).
    @Test
    fun tc4_invalidOdometerIsRejectedAndRecordIsNotPersisted() = runTest {
        val invalidCases = listOf(
            "-1" to OdometerError.NON_POSITIVE,
            "-125000" to OdometerError.NON_POSITIVE,
            "0" to OdometerError.NON_POSITIVE,
            "123.5" to OdometerError.INVALID_FORMAT,
            "123,5" to OdometerError.INVALID_FORMAT,
            "abc" to OdometerError.INVALID_FORMAT
        )

        for ((invalidOdometer, expectedError) in invalidCases) {
            saveAndAwait {
                viewModel.saveRecord(
                    date = "2026-12-12",
                    liters = "42,5",
                    price = "1520",
                    unitPrice = "35,76",
                    vehicleId = vehicleId,
                    odometerKm = invalidOdometer
                )
            }

            assertEquals(
                "Expected error for '$invalidOdometer'",
                expectedError.toSaveErrorMessage(),
                viewModel.saveError.value
            )
            assertFalse(viewModel.saveSuccessful.value)
            assertTrue(
                "Record should not be persisted for invalid odometer '$invalidOdometer'",
                fuelRecordDao.getAllRecords().first().isEmpty()
            )
        }
    }

    @Test
    fun migration6To7_setsOdometerKmToNullForExistingRecords() = runTest {
        val dbName = "migration_6_7_test.db"
        context.deleteDatabase(dbName)

        try {
            val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `vehicles` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `name` TEXT NOT NULL,
                                `primaryFuelType` TEXT NOT NULL,
                                `secondaryFuelType` TEXT
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `fuel_records` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `date` INTEGER NOT NULL,
                                `volumeCentilitres` INTEGER NOT NULL,
                                `totalPriceHalers` INTEGER NOT NULL,
                                `unitPriceHalersPerLitre` INTEGER NOT NULL,
                                `vehicleId` INTEGER NOT NULL,
                                `isFullTank` INTEGER NOT NULL DEFAULT 0,
                                FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`)
                                    ON UPDATE NO ACTION ON DELETE CASCADE
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            "CREATE INDEX IF NOT EXISTS `index_fuel_records_vehicleId` ON `fuel_records` (`vehicleId`)"
                        )
                        db.execSQL(
                            "INSERT INTO vehicles (id, name, primaryFuelType, secondaryFuelType) VALUES (1, 'Octavia', 'PETROL', NULL)"
                        )
                        db.execSQL(
                            """
                            INSERT INTO fuel_records (id, date, volumeCentilitres, totalPriceHalers, unitPriceHalersPerLitre, vehicleId, isFullTank)
                            VALUES (10, 20434, 4250, 152000, 3576, 1, 1)
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()

            val helper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
            helper.writableDatabase.close()
            helper.close()

            val migratedDb = Room.databaseBuilder(
                context,
                AppDatabase::class.java,
                dbName
            )
                .addMigrations(MIGRATION_6_7, MIGRATION_7_8)
                .build()

            try {
                val migratedRecord = migratedDb.fuelRecordDao().getRecordById(10L)
                assertEquals(10L, migratedRecord?.id)
                assertEquals(4250L, migratedRecord?.volumeCentilitres)
                assertNull(migratedRecord?.odometerKm)
            } finally {
                migratedDb.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }
}
