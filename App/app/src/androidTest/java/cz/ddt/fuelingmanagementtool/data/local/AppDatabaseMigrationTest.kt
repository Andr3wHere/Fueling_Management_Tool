package cz.ddt.fuelingmanagementtool.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import androidx.sqlite.db.SupportSQLiteDatabase

@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun migration3To4PreservesDataAndDefaultsFullTankToFalse() {
        val databaseName = "migration-3-to-4-test"
        val date = LocalDate.of(2026, 12, 3).toEpochDay()

        helper.createDatabase(databaseName, 3).use { database ->
            database.execSQL(
                """
                INSERT INTO vehicles (
                    id, name, primaryFuelType, primaryTankCapacity,
                    secondaryFuelType, secondaryTankCapacity
                ) VALUES (10, 'Octavia', 'PETROL', 50.0, 'LPG', 40.0)
                """.trimIndent()
            )
            database.execSQL(
                """
                INSERT INTO fuel_records (
                    id, date, volumeCentilitres, totalPriceHalers,
                    unitPriceHalersPerLitre, vehicleId
                ) VALUES (20, ?, 3500, 140000, 4000, 10)
                """.trimIndent(),
                arrayOf(date)
            )
        }

        helper.runMigrationsAndValidate(databaseName, 4, true, MIGRATION_3_4)
            .use { database ->
                database.query(
                    """
                    SELECT name, primaryFuelType, primaryTankCapacity,
                           secondaryFuelType, secondaryTankCapacity
                    FROM vehicles WHERE id = 10
                    """.trimIndent()
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("Octavia", cursor.getString(0))
                    assertEquals("PETROL", cursor.getString(1))
                    assertEquals(50.0, cursor.getDouble(2), 0.0)
                    assertEquals("LPG", cursor.getString(3))
                    assertEquals(40.0, cursor.getDouble(4), 0.0)
                }

                database.query(
                    """
                    SELECT date, volumeCentilitres, totalPriceHalers,
                           unitPriceHalersPerLitre, vehicleId, isFullTank
                    FROM fuel_records WHERE id = 20
                    """.trimIndent()
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(date, cursor.getLong(0))
                    assertEquals(3500L, cursor.getLong(1))
                    assertEquals(140000L, cursor.getLong(2))
                    assertEquals(4000L, cursor.getLong(3))
                    assertEquals(10L, cursor.getLong(4))
                    assertEquals(0, cursor.getInt(5))
                }
            }
    }
    @Test
    fun migration4To5RemovesTankCapacitiesAndPreservesData() {
        val databaseName = "migration-4-to-5-test"
        val date = LocalDate.of(2026, 12, 3).toEpochDay()

        helper.createDatabase(databaseName, 4).use { database ->
            database.execSQL(
                """
            INSERT INTO vehicles (
                id, name, primaryFuelType, primaryTankCapacity,
                secondaryFuelType, secondaryTankCapacity
            ) VALUES
                (10, 'Octavia', 'PETROL', 50.0, 'LPG', 40.0),
                (30, 'Fabia', 'DIESEL', 45.0, NULL, NULL)
            """.trimIndent()
            )
            database.execSQL(
                """
            INSERT INTO fuel_records (
                id, date, volumeCentilitres, totalPriceHalers,
                unitPriceHalersPerLitre, vehicleId, isFullTank
            ) VALUES (20, ?, 3500, 140000, 4000, 10, 1)
            """.trimIndent(),
                arrayOf(date)
            )
        }

        helper.runMigrationsAndValidate(databaseName, 5, true, MIGRATION_4_5)
            .use { database ->
                database.query(
                    "SELECT id, name, primaryFuelType, secondaryFuelType FROM vehicles ORDER BY id"
                ).use { cursor ->
                    assertEquals(2, cursor.count)

                    assertTrue(cursor.moveToFirst())
                    assertEquals(10L, cursor.getLong(0))
                    assertEquals("Octavia", cursor.getString(1))
                    assertEquals("PETROL", cursor.getString(2))
                    assertEquals("LPG", cursor.getString(3))

                    assertTrue(cursor.moveToNext())
                    assertEquals(30L, cursor.getLong(0))
                    assertEquals("Fabia", cursor.getString(1))
                    assertEquals("DIESEL", cursor.getString(2))
                    assertTrue(cursor.isNull(3))
                }

                database.query(
                    """
                SELECT date, volumeCentilitres, totalPriceHalers,
                       unitPriceHalersPerLitre, vehicleId, isFullTank
                FROM fuel_records WHERE id = 20
                """.trimIndent()
                ).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(date, cursor.getLong(0))
                    assertEquals(3500L, cursor.getLong(1))
                    assertEquals(140000L, cursor.getLong(2))
                    assertEquals(4000L, cursor.getLong(3))
                    assertEquals(10L, cursor.getLong(4))
                    assertEquals(1, cursor.getInt(5))
                }
            }
    }
    @Test
    fun migration5To6PreservesValidRecordsAndRemovesOrphans() {
        val databaseName = "migration-5-to-6-test"
        val date = LocalDate.of(2026, 12, 3).toEpochDay()

        helper.createDatabase(databaseName, 5).use { database ->
            database.execSQL(
                """
            INSERT INTO vehicles (id, name, primaryFuelType)
            VALUES (10, 'Octavia', 'PETROL'), (30, 'Fabia', 'DIESEL')
            """.trimIndent()
            )
            database.execSQL(
                """
            INSERT INTO fuel_records (
                id, date, volumeCentilitres, totalPriceHalers,
                unitPriceHalersPerLitre, vehicleId, isFullTank
            ) VALUES
                (20, ?, 3500, 140000, 4000, 10, 1),
                (21, ?, 3000, 120000, 4000, NULL, 0),
                (22, ?, 2500, 100000, 4000, 999, 0)
            """.trimIndent(),
                arrayOf(date, date, date)
            )
        }

        helper.runMigrationsAndValidate(databaseName, 6, true, MIGRATION_5_6)
            .use { database ->
                database.query("SELECT id FROM vehicles ORDER BY id").use { cursor ->
                    assertEquals(2, cursor.count)
                    assertTrue(cursor.moveToFirst())
                    assertEquals(10L, cursor.getLong(0))
                    assertTrue(cursor.moveToNext())
                    assertEquals(30L, cursor.getLong(0))
                }

                database.query(
                    """
                SELECT id, date, volumeCentilitres, totalPriceHalers,
                       unitPriceHalersPerLitre, vehicleId, isFullTank
                FROM fuel_records
                """.trimIndent()
                ).use { cursor ->
                    assertEquals(1, cursor.count)
                    assertTrue(cursor.moveToFirst())
                    assertEquals(20L, cursor.getLong(0))
                    assertEquals(date, cursor.getLong(1))
                    assertEquals(3500L, cursor.getLong(2))
                    assertEquals(140000L, cursor.getLong(3))
                    assertEquals(4000L, cursor.getLong(4))
                    assertEquals(10L, cursor.getLong(5))
                    assertEquals(1, cursor.getInt(6))
                }
            }
    }
    @Test
    fun migration3To6PreservesVehiclesAndValidFuelRecords() {
        val databaseName = "migration-3-to-6-test"
        val date = LocalDate.of(2026, 12, 3).toEpochDay()

        helper.createDatabase(databaseName, 3).use { database ->
            database.execSQL(
                """
            INSERT INTO vehicles (
                id, name, primaryFuelType, primaryTankCapacity,
                secondaryFuelType, secondaryTankCapacity
            ) VALUES
                (10, 'Octavia', 'PETROL', 50.0, 'LPG', 40.0),
                (30, 'Fabia', 'DIESEL', 45.0, NULL, NULL)
            """.trimIndent()
            )
            database.execSQL(
                """
            INSERT INTO fuel_records (
                id, date, volumeCentilitres, totalPriceHalers,
                unitPriceHalersPerLitre, vehicleId
            ) VALUES
                (20, ?, 3500, 140000, 4000, 10),
                (21, ?, 3000, 120000, 4000, NULL),
                (22, ?, 2500, 100000, 4000, 999)
            """.trimIndent(),
                arrayOf(date, date, date)
            )
        }

        helper.runMigrationsAndValidate(
            databaseName, 6, true, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6
        ).use { database ->
            database.query(
                "SELECT id, name, primaryFuelType, secondaryFuelType FROM vehicles ORDER BY id"
            ).use { cursor ->
                assertEquals(2, cursor.count)

                assertTrue(cursor.moveToFirst())
                assertEquals(10L, cursor.getLong(0))
                assertEquals("Octavia", cursor.getString(1))
                assertEquals("PETROL", cursor.getString(2))
                assertEquals("LPG", cursor.getString(3))

                assertTrue(cursor.moveToNext())
                assertEquals(30L, cursor.getLong(0))
                assertEquals("Fabia", cursor.getString(1))
                assertEquals("DIESEL", cursor.getString(2))
                assertTrue(cursor.isNull(3))
            }

            database.query(
                """
            SELECT id, date, volumeCentilitres, totalPriceHalers,
                   unitPriceHalersPerLitre, vehicleId, isFullTank
            FROM fuel_records
            """.trimIndent()
            ).use { cursor ->
                assertEquals(1, cursor.count)
                assertTrue(cursor.moveToFirst())
                assertEquals(20L, cursor.getLong(0))
                assertEquals(date, cursor.getLong(1))
                assertEquals(3500L, cursor.getLong(2))
                assertEquals(140000L, cursor.getLong(3))
                assertEquals(4000L, cursor.getLong(4))
                assertEquals(10L, cursor.getLong(5))
                assertEquals(0, cursor.getInt(6))
            }
        }
    }
    @Test
    fun migration6To7PreservesDataAndDefaultsOdometerToNull() {
        val databaseName = "migration-6-to-7-test"
        val date = LocalDate.of(2026, 12, 3).toEpochDay()

        helper.createDatabase(databaseName, 6).use { database ->
            database.execSQL(
                """
            INSERT INTO vehicles (id, name, primaryFuelType, secondaryFuelType)
            VALUES (10, 'Octavia', 'PETROL', 'LPG')
            """.trimIndent()
            )

            database.execSQL(
                """
            INSERT INTO fuel_records (
                id, date, volumeCentilitres, totalPriceHalers,
                unitPriceHalersPerLitre, vehicleId, isFullTank
            ) VALUES (20, ?, 3500, 140000, 4000, 10, 1)
            """.trimIndent(),
                arrayOf(date)
            )
        }

        helper.runMigrationsAndValidate(databaseName, 7, true, MIGRATION_6_7)
            .use { database ->
                database.query(
                    "SELECT id, name, primaryFuelType, secondaryFuelType FROM vehicles"
                ).use { cursor ->
                    assertEquals(1, cursor.count)
                    assertTrue(cursor.moveToFirst())
                    assertEquals(10L, cursor.getLong(0))
                    assertEquals("Octavia", cursor.getString(1))
                    assertEquals("PETROL", cursor.getString(2))
                    assertEquals("LPG", cursor.getString(3))
                }

                database.query(
                    """
                SELECT id, date, volumeCentilitres, totalPriceHalers,
                       unitPriceHalersPerLitre, vehicleId, isFullTank, odometerKm
                FROM fuel_records
                """.trimIndent()
                ).use { cursor ->
                    assertEquals(1, cursor.count)
                    assertTrue(cursor.moveToFirst())
                    assertEquals(20L, cursor.getLong(0))
                    assertEquals(date, cursor.getLong(1))
                    assertEquals(3500L, cursor.getLong(2))
                    assertEquals(140000L, cursor.getLong(3))
                    assertEquals(4000L, cursor.getLong(4))
                    assertEquals(10L, cursor.getLong(5))
                    assertEquals(1, cursor.getInt(6))
                    assertTrue(cursor.isNull(7))
                }
            }
    }
    private fun readRows(
        database: SupportSQLiteDatabase,
        query: String
    ): List<List<String?>> {
        return database.query(query).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(List(cursor.columnCount) { index ->
                        if (cursor.isNull(index)) null else cursor.getString(index)
                    })
                }
            }
        }
    }
    @Test
    fun migration7To8InitializesVehicleOrderAndPreservesData() {
        val databaseName = "migration-7-to-8-test"
        val latestDate = LocalDate.of(2026, 12, 3).toEpochDay()
        val olderDate = latestDate - 7

        val vehicleQuery =
            "SELECT id, name, primaryFuelType, secondaryFuelType FROM vehicles ORDER BY id"
        val fuelRecordQuery = "SELECT * FROM fuel_records ORDER BY id"

        val (originalVehicles, originalRecords) =
            helper.createDatabase(databaseName, 7).use { database ->
                database.execSQL(
                    """
                INSERT INTO vehicles (id, name, primaryFuelType, secondaryFuelType)
                VALUES
                    (10, 'Renault Clio', 'PETROL', NULL),
                    (20, 'Toyota Yaris', 'PETROL', NULL),
                    (30, 'Ford Focus', 'DIESEL', NULL),
                    (40, 'Škoda Octavia', 'PETROL', 'LPG'),
                    (50, 'Audi A4', 'DIESEL', NULL)
                """.trimIndent()
                )

                database.execSQL(
                    """
                INSERT INTO fuel_records (
                    id, date, volumeCentilitres, totalPriceHalers,
                    unitPriceHalersPerLitre, vehicleId, isFullTank, odometerKm
                ) VALUES
                    (101, ?, 3500, 140000, 4000, 40, 1, 100000),
                    (102, ?, 3000, 120000, 4000, 20, 0, NULL),
                    (103, ?, 2500, 100000, 4000, 30, 1, 90000),
                    (104, ?, 2000, 80000, 4000, 40, 0, NULL)
                """.trimIndent(),
                    arrayOf(latestDate, latestDate, olderDate, olderDate - 1)
                )

                readRows(database, vehicleQuery) to
                        readRows(database, fuelRecordQuery)
            }

        helper.runMigrationsAndValidate(databaseName, 8, true, MIGRATION_7_8)
            .use { database ->
                assertEquals(originalVehicles, readRows(database, vehicleQuery))
                assertEquals(originalRecords, readRows(database, fuelRecordQuery))

                database.query(
                    "SELECT id, sortOrder FROM vehicles ORDER BY sortOrder"
                ).use { cursor ->
                    val actualOrder = buildList {
                        while (cursor.moveToNext()) {
                            add(cursor.getLong(0) to cursor.getInt(1))
                        }
                    }

                    assertEquals(
                        listOf(40L to 0, 20L to 1, 30L to 2, 50L to 3, 10L to 4),
                        actualOrder
                    )
                }
            }
    }
    @Test
    fun migration4To8PreservesVehiclesAndValidFuelRecords() {
        val databaseName = "migration-4-to-8-test"
        val latestDate = LocalDate.of(2026, 12, 3).toEpochDay()
        val olderDate = latestDate - 7

        val vehicleQuery =
            "SELECT id, name, primaryFuelType, secondaryFuelType FROM vehicles ORDER BY id"

        val recordQuery = """
        SELECT id, date, volumeCentilitres, totalPriceHalers,
               unitPriceHalersPerLitre, vehicleId, isFullTank
        FROM fuel_records
    """.trimIndent()

        val (originalVehicles, originalValidRecords) =
            helper.createDatabase(databaseName, 4).use { database ->
                database.execSQL(
                    """
                INSERT INTO vehicles (
                    id, name, primaryFuelType, primaryTankCapacity,
                    secondaryFuelType, secondaryTankCapacity
                ) VALUES
                    (10, 'Octavia', 'PETROL', 50.0, 'LPG', 40.0),
                    (30, 'Fabia', 'DIESEL', 45.0, NULL, NULL),
                    (40, 'Audi A4', 'DIESEL', 60.0, NULL, NULL)
                """.trimIndent()
                )

                database.execSQL(
                    """
                INSERT INTO fuel_records (
                    id, date, volumeCentilitres, totalPriceHalers,
                    unitPriceHalersPerLitre, vehicleId, isFullTank
                ) VALUES
                    (20, ?, 3500, 140000, 4000, 10, 1),
                    (21, ?, 3000, 120000, 4000, NULL, 0),
                    (22, ?, 2500, 100000, 4000, 999, 0),
                    (23, ?, 2000, 80000, 4000, 30, 0)
                """.trimIndent(),
                    arrayOf(olderDate, latestDate, latestDate, latestDate)
                )

                readRows(database, vehicleQuery) to readRows(
                    database,
                    "$recordQuery WHERE vehicleId IN (SELECT id FROM vehicles) ORDER BY id"
                )
            }

        helper.runMigrationsAndValidate(
            databaseName,
            8,
            true,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8
        ).use { database ->
            assertEquals(originalVehicles, readRows(database, vehicleQuery))

            assertEquals(
                originalValidRecords,
                readRows(database, "$recordQuery ORDER BY id")
            )

            assertEquals(
                listOf(listOf("20", null), listOf("23", null)),
                readRows(database, "SELECT id, odometerKm FROM fuel_records ORDER BY id")
            )

            assertEquals(
                listOf(listOf("30", "0"), listOf("10", "1"), listOf("40", "2")),
                readRows(database, "SELECT id, sortOrder FROM vehicles ORDER BY sortOrder")
            )
        }
    }

    @Test
    fun migration3To8PreservesVehiclesAndValidFuelRecords() {
        val databaseName = "migration-3-to-8-test"
        val latestDate = LocalDate.of(2026, 12, 3).toEpochDay()
        val olderDate = latestDate - 7

        val vehicleQuery =
            "SELECT id, name, primaryFuelType, secondaryFuelType FROM vehicles ORDER BY id"

        val recordQuery = """
        SELECT id, date, volumeCentilitres, totalPriceHalers,
               unitPriceHalersPerLitre, vehicleId
        FROM fuel_records
    """.trimIndent()

        val (originalVehicles, originalValidRecords) =
            helper.createDatabase(databaseName, 3).use { database ->
                database.execSQL(
                    """
                INSERT INTO vehicles (
                    id, name, primaryFuelType, primaryTankCapacity,
                    secondaryFuelType, secondaryTankCapacity
                ) VALUES
                    (9, 'Toyota Yaris', 'PETROL', 42.0, NULL, NULL),
                    (12, 'Audi A4', 'DIESEL', 60.0, NULL, NULL),
                    (21, 'Škoda Octavia', 'PETROL', 50.0, 'LPG', 40.0)
                """.trimIndent()
                )

                database.execSQL(
                    """
                INSERT INTO fuel_records (
                    id, date, volumeCentilitres, totalPriceHalers,
                    unitPriceHalersPerLitre, vehicleId
                ) VALUES
                    (21, ?, 3500, 140000, 4000, 21),
                    (22, ?, 3000, 120000, 4000, 9),
                    (23, ?, 2500, 100000, 4000, 9),
                    (24, ?, 2000, 80000, 4000, NULL),
                    (25, ?, 1500, 60000, 4000, 999)
                """.trimIndent(),
                    arrayOf(latestDate, olderDate, latestDate, latestDate, latestDate)
                )

                readRows(database, vehicleQuery) to readRows(
                    database,
                    "$recordQuery WHERE vehicleId IN (SELECT id FROM vehicles) ORDER BY id"
                )
            }

        helper.runMigrationsAndValidate(
            databaseName,
            8,
            true,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8
        ).use { database ->
            assertEquals(originalVehicles, readRows(database, vehicleQuery))

            assertEquals(
                originalValidRecords,
                readRows(database, "$recordQuery ORDER BY id")
            )

            assertEquals(
                listOf(
                    listOf("21", "0", null),
                    listOf("22", "0", null),
                    listOf("23", "0", null)
                ),
                readRows(
                    database,
                    "SELECT id, isFullTank, odometerKm FROM fuel_records ORDER BY id"
                )
            )

            assertEquals(
                listOf(listOf("21", "0"), listOf("9", "1"), listOf("12", "2")),
                readRows(database, "SELECT id, sortOrder FROM vehicles ORDER BY sortOrder")
            )
        }
    }
}