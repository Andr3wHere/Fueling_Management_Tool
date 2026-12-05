package cz.ddt.fuelingmanagementtool.data.local

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cz.ddt.fuelingmanagementtool.data.local.dao.FuelRecordDao
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelType
import cz.ddt.fuelingmanagementtool.data.local.entity.VehicleEntity

@RunWith(AndroidJUnit4::class)
class FuelRecordDaoTest {

    private lateinit var database: AppDatabase
    private lateinit var fuelRecordDao: FuelRecordDao

    @Before
    fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        database = Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).build()

        fuelRecordDao = database.fuelRecordDao()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun insertObserveAndDeleteRecord() = runTest {
        val updates = Channel<List<FuelRecordEntity>>(Channel.UNLIMITED)

        backgroundScope.launch {
            fuelRecordDao.getAllRecords()
                .distinctUntilChanged()
                .collect { records ->
                    updates.send(records)
                }
        }

        assertTrue(updates.receive().isEmpty())

        val vehicleId = database.vehicleDao().insertVehicle(
            VehicleEntity(name = "Octavia", primaryFuelType = FuelType.PETROL)
        )
        val record = FuelRecordEntity(
            date = LocalDate.of(2026, 11, 11),
            volumeCentilitres = 4250,
            totalPriceHalers = 152575,
            unitPriceHalersPerLitre = 3590,
            vehicleId = vehicleId
        )

        val insertedId = fuelRecordDao.insertRecord(record)

        assertTrue(insertedId > 0)

        val savedRecord = record.copy(id = insertedId)
        val recordsAfterInsert = updates.receive()

        assertEquals(listOf(savedRecord), recordsAfterInsert)

        fuelRecordDao.deleteRecord(savedRecord)

        assertTrue(updates.receive().isEmpty())
    }

    @Test
    fun updateRecordFromMainThreadAndObserveChanges() = runTest {
        val vehicleId = database.vehicleDao().insertVehicle(
            VehicleEntity(name = "Octavia", primaryFuelType = FuelType.PETROL)
        )
        val record = FuelRecordEntity(
            date = LocalDate.of(2026, 11, 15),
            volumeCentilitres = 3690,
            totalPriceHalers = 139851,
            unitPriceHalersPerLitre = 3790,
            vehicleId = vehicleId
        )
        val savedRecord = record.copy(id = fuelRecordDao.insertRecord(record))
        val editedRecord = savedRecord.copy(
            date = LocalDate.of(2026, 11, 16),
            volumeCentilitres = 3890,
            totalPriceHalers = 159101,
            unitPriceHalersPerLitre = 4090
        )

        val updates = Channel<List<FuelRecordEntity>>(Channel.UNLIMITED)
        backgroundScope.launch {
            fuelRecordDao.getAllRecords()
                .distinctUntilChanged()
                .collect { records ->
                    updates.send(records)
                }
        }
        assertEquals(listOf(savedRecord), updates.receive())

        withContext(Dispatchers.Main) {
            assertEquals(savedRecord, fuelRecordDao.getRecordById(savedRecord.id))
            assertEquals(1, fuelRecordDao.updateRecord(editedRecord))
            assertEquals(editedRecord, fuelRecordDao.getRecordById(savedRecord.id))
        }

        assertEquals(listOf(editedRecord), updates.receive())
    }

    @Test
    fun deletesOnlySelectedRecord() = runTest {
        val vehicleId = database.vehicleDao().insertVehicle(
            VehicleEntity(name = "Octavia", primaryFuelType = FuelType.PETROL)
        )
        val firstRecord = FuelRecordEntity(
            date = LocalDate.of(2026, 11, 15),
            volumeCentilitres = 3690,
            totalPriceHalers = 139851,
            unitPriceHalersPerLitre = 3790,
            vehicleId = vehicleId
        )
        val secondRecord = firstRecord.copy(date = firstRecord.date.plusDays(1))
        val recordToDelete = firstRecord.copy(id = fuelRecordDao.insertRecord(firstRecord))
        val remainingRecord = secondRecord.copy(id = fuelRecordDao.insertRecord(secondRecord))

        val updates = Channel<List<FuelRecordEntity>>(Channel.UNLIMITED)
        backgroundScope.launch {
            fuelRecordDao.getAllRecords()
                .distinctUntilChanged()
                .collect { records ->
                    updates.send(records)
                }
        }
        assertEquals(listOf(remainingRecord, recordToDelete), updates.receive())

        fuelRecordDao.deleteRecord(recordToDelete)

        assertEquals(listOf(remainingRecord), updates.receive())
        assertNull(fuelRecordDao.getRecordById(recordToDelete.id))
    }

    @Test
    fun savesFullAndPartialRecords() = runTest {
        val vehicleId = database.vehicleDao().insertVehicle(
            VehicleEntity(name = "Octavia", primaryFuelType = FuelType.PETROL)
        )
        val fullRecord = FuelRecordEntity(
            date = LocalDate.of(2026, 12, 3),
            volumeCentilitres = 3500,
            totalPriceHalers = 140000,
            unitPriceHalersPerLitre = 4000,
            vehicleId = vehicleId,
            isFullTank = true
        )
        val partialRecord = fullRecord.copy(isFullTank = false)

        val fullId = fuelRecordDao.insertRecord(fullRecord)
        val partialId = fuelRecordDao.insertRecord(partialRecord)

        assertEquals(fullRecord.copy(id = fullId), fuelRecordDao.getRecordById(fullId))
        assertEquals(partialRecord.copy(id = partialId), fuelRecordDao.getRecordById(partialId))
    }
    @Test
    fun updatesFullTankFlagInBothDirections() = runTest {
        val vehicleId = database.vehicleDao().insertVehicle(
            VehicleEntity(name = "Octavia", primaryFuelType = FuelType.PETROL)
        )
        val record = FuelRecordEntity(
            date = LocalDate.of(2026, 12, 3),
            volumeCentilitres = 3500,
            totalPriceHalers = 140000,
            unitPriceHalersPerLitre = 4000,
            vehicleId = vehicleId,
            isFullTank = true
        )
        val id = fuelRecordDao.insertRecord(record)
        val fullRecord = record.copy(id = id)
        val partialRecord = fullRecord.copy(isFullTank = false)

        assertEquals(1, fuelRecordDao.updateRecord(partialRecord))
        assertEquals(partialRecord, fuelRecordDao.getRecordById(id))

        assertEquals(1, fuelRecordDao.updateRecord(fullRecord))
        assertEquals(fullRecord, fuelRecordDao.getRecordById(id))
    }

    @Test
    fun deletingVehicleRemovesOnlyItsFuelRecords() = runTest {
        val vehicleDao = database.vehicleDao()
        val vehicleToDelete = VehicleEntity(name = "Octavia", primaryFuelType = FuelType.PETROL)
        val deletedVehicleId = vehicleDao.insertVehicle(vehicleToDelete)
        val remainingVehicleId = vehicleDao.insertVehicle(
            VehicleEntity(name = "Fabia", primaryFuelType = FuelType.PETROL)
        )
        val firstRecord = FuelRecordEntity(
            date = LocalDate.of(2026, 12, 3),
            volumeCentilitres = 3500,
            totalPriceHalers = 140000,
            unitPriceHalersPerLitre = 4000,
            vehicleId = deletedVehicleId
        )
        fuelRecordDao.insertRecord(firstRecord)
        fuelRecordDao.insertRecord(firstRecord.copy(date = firstRecord.date.plusDays(1)))
        val remainingRecord = firstRecord.copy(vehicleId = remainingVehicleId)
        val remainingRecordId = fuelRecordDao.insertRecord(remainingRecord)

        assertEquals(3, fuelRecordDao.getAllRecords().first().size)

        vehicleDao.deleteVehicle(vehicleToDelete.copy(id = deletedVehicleId))

        assertEquals(
            listOf(remainingRecord.copy(id = remainingRecordId)),
            fuelRecordDao.getAllRecords().first()
        )
    }

    @Test
    fun rejectsFuelRecordForNonexistentVehicle() = runTest {
        val record = FuelRecordEntity(
            date = LocalDate.of(2026, 12, 3),
            volumeCentilitres = 3500,
            totalPriceHalers = 140000,
            unitPriceHalersPerLitre = 4000,
            vehicleId = -1L
        )

        val failure = runCatching { fuelRecordDao.insertRecord(record) }.exceptionOrNull()

        assertTrue(
            "Expected a SQLite constraint exception, got $failure",
            failure is SQLiteConstraintException
        )
        assertTrue(fuelRecordDao.getAllRecords().first().isEmpty())
    }
}
