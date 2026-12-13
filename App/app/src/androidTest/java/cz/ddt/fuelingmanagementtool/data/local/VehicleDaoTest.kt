package cz.ddt.fuelingmanagementtool.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cz.ddt.fuelingmanagementtool.data.local.dao.VehicleDao
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelType
import cz.ddt.fuelingmanagementtool.data.local.entity.VehicleEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class VehicleDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var vehicleDao: VehicleDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .build()
        vehicleDao = database.vehicleDao()
    }

    @After
    @Throws(IOException::class)
    fun closeDb() {
        database.close()
    }

    @Test
    fun insertAndLoadSingleAndDualFuelVehiclesWithoutTankCapacity() = runTest {
        val singleFuelVehicle = VehicleEntity(
            name = "Škoda Octavia",
            primaryFuelType = FuelType.DIESEL
        )
        val dualFuelVehicle = VehicleEntity(
            name = "Dacia Duster",
            primaryFuelType = FuelType.PETROL,
            secondaryFuelType = FuelType.LPG
        )

        val singleId = vehicleDao.insertVehicle(singleFuelVehicle)
        val dualId = vehicleDao.insertVehicle(dualFuelVehicle)

        val vehiclesList = vehicleDao.getAllVehicles().first()

        assertEquals(2, vehiclesList.size)
        assertEquals(
            singleFuelVehicle.copy(id = singleId),
            vehiclesList[0]
        )
        assertNull(vehiclesList[0].secondaryFuelType)
        assertEquals(
            dualFuelVehicle.copy(id = dualId),
            vehiclesList[1]
        )
    }

    @Test
    fun daoOperationsDoNotBlockMainThread() = runBlocking {
        val vehicle = VehicleEntity(
            id = 2L,
            name = "VW Passat",
            primaryFuelType = FuelType.PETROL
        )

        withContext(Dispatchers.Main) {
            vehicleDao.insertVehicle(vehicle)
            val vehiclesList = vehicleDao.getAllVehicles().first()

            assertEquals(1, vehiclesList.size)
            assertEquals("VW Passat", vehiclesList[0].name)
        }
    }

    @Test
    fun migrationFrom4RemovesTankCapacityColumnsAndPreservesExistingVehicles() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "vehicle_migration_4_5_test.db"
        context.deleteDatabase(dbName)

        try {
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `vehicles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `primaryFuelType` TEXT NOT NULL, `primaryTankCapacity` REAL, `secondaryFuelType` TEXT, `secondaryTankCapacity` REAL)"
                            )
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS `fuel_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` INTEGER NOT NULL, `volumeCentilitres` INTEGER NOT NULL, `totalPriceHalers` INTEGER NOT NULL, `unitPriceHalersPerLitre` INTEGER NOT NULL, `vehicleId` INTEGER, `isFullTank` INTEGER NOT NULL DEFAULT 0)"
                            )
                            db.execSQL(
                                "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)"
                            )
                            db.execSQL(
                                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '51003e175bc301873c37c0b80f422ca4')"
                            )
                            db.execSQL(
                                "INSERT INTO `vehicles` (`id`, `name`, `primaryFuelType`, `primaryTankCapacity`, `secondaryFuelType`, `secondaryTankCapacity`) VALUES (1, 'Škoda Octavia', 'DIESEL', 50.0, NULL, NULL)"
                            )
                            db.execSQL(
                                "INSERT INTO `vehicles` (`id`, `name`, `primaryFuelType`, `primaryTankCapacity`, `secondaryFuelType`, `secondaryTankCapacity`) VALUES (5, 'Dacia Duster', 'PETROL', 50.0, 'LPG', 40.0)"
                            )
                        }

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int
                        ) = Unit
                    })
                    .build()
            )
            helper.writableDatabase.close()
            helper.close()

            val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
                .addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                .build()

            try {
                val vehicles = migratedDb.vehicleDao().getAllVehicles().first()
                // Migrace 7 -> 8 zachová dosavadní pořadí (bez tankování = abecedně).
                assertEquals(
                    listOf(
                        VehicleEntity(
                            id = 5L,
                            name = "Dacia Duster",
                            primaryFuelType = FuelType.PETROL,
                            secondaryFuelType = FuelType.LPG,
                            sortOrder = 0
                        ),
                        VehicleEntity(
                            id = 1L,
                            name = "Škoda Octavia",
                            primaryFuelType = FuelType.DIESEL,
                            secondaryFuelType = null,
                            sortOrder = 1
                        )
                    ),
                    vehicles
                )

                val columns = mutableSetOf<String>()
                migratedDb.openHelper.readableDatabase.query("PRAGMA table_info(vehicles)").use { cursor ->
                    val nameIndex = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) {
                        columns.add(cursor.getString(nameIndex))
                    }
                }
                assertFalse("primaryTankCapacity" in columns)
                assertFalse("secondaryTankCapacity" in columns)
                assertEquals(
                    setOf("id", "name", "primaryFuelType", "secondaryFuelType", "sortOrder"),                    columns
                )
            } finally {
                migratedDb.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }
}
