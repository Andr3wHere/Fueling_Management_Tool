package cz.ddt.fuelingmanagementtool.feature.fuel_record

import cz.ddt.fuelingmanagementtool.data.local.dao.FuelRecordDao
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelRecordEntity
import cz.ddt.fuelingmanagementtool.data.repository.FuelRecordRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class FuelRecordViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeDao: FakeFuelRecordDao
    private lateinit var viewModel: FuelRecordViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeDao = FakeFuelRecordDao()
        viewModel = FuelRecordViewModel(
            fuelRecordDao = fakeDao,
            fuelRecordRepository = FuelRecordRepository(fakeDao)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun saveRecord_createsNewRecordWithFullTankTrueAndFalse() = runTest(testDispatcher) {
        viewModel.saveRecord(
            date = "2026-10-18",
            liters = "42,5",
            price = "1520",
            unitPrice = "35,76",
            vehicleId = 1L,
            isFullTank = true
        )
        advanceUntilIdle()
        assertTrue(viewModel.saveSuccessful.value)

        viewModel.saveRecord(
            date = "2026-10-19",
            liters = "20,0",
            price = "720",
            unitPrice = "36,00",
            vehicleId = 1L,
            isFullTank = false
        )
        advanceUntilIdle()
        assertTrue(viewModel.saveSuccessful.value)

        val savedRecords = fakeDao.currentRecords()
        assertEquals(2, savedRecords.size)
        assertEquals(true, savedRecords[0].isFullTank)
        assertEquals(false, savedRecords[1].isFullTank)
    }

    @Test
    fun saveRecord_updatesExistingRecordFullTankFlagInBothDirections() = runTest(testDispatcher) {
        val existingId = fakeDao.insertRecord(
            FuelRecordEntity(
                date = LocalDate.of(2026, 10, 18),
                volumeCentilitres = 4250,
                totalPriceHalers = 152000,
                unitPriceHalersPerLitre = 3576,
                vehicleId = 1L,
                isFullTank = false
            )
        )
        val existing = fakeDao.getRecordById(existingId)!!

        viewModel.saveRecord(
            date = "2026-10-18",
            liters = "42,5",
            price = "1520",
            unitPrice = "35,76",
            vehicleId = 1L,
            originalRecord = existing,
            isFullTank = true
        )
        advanceUntilIdle()
        assertTrue(viewModel.saveSuccessful.value)

        val updatedToTrue = fakeDao.getRecordById(existingId)!!
        assertEquals(true, updatedToTrue.isFullTank)

        viewModel.saveRecord(
            date = "2026-10-18",
            liters = "42,5",
            price = "1520",
            unitPrice = "35,76",
            vehicleId = 1L,
            originalRecord = updatedToTrue,
            isFullTank = false
        )
        advanceUntilIdle()
        assertTrue(viewModel.saveSuccessful.value)

        val updatedToFalse = fakeDao.getRecordById(existingId)!!
        assertEquals(false, updatedToFalse.isFullTank)
    }

    private class FakeFuelRecordDao : FuelRecordDao {
        private var nextId = 1L
        private val items = mutableListOf<FuelRecordEntity>()
        private val flow = MutableStateFlow<List<FuelRecordEntity>>(emptyList())

        fun currentRecords(): List<FuelRecordEntity> = items.toList()

        override suspend fun getRecordById(id: Long): FuelRecordEntity? {
            return items.find { it.id == id }
        }

        override suspend fun updateRecord(record: FuelRecordEntity): Int {
            val index = items.indexOfFirst { it.id == record.id }
            if (index == -1) return 0
            items[index] = record
            flow.value = items.toList()
            return 1
        }

        override suspend fun insertRecord(record: FuelRecordEntity): Long {
            val id = if (record.id == 0L) nextId++ else record.id
            val inserted = record.copy(id = id)
            items.add(inserted)
            flow.value = items.toList()
            return id
        }

        override suspend fun deleteRecord(record: FuelRecordEntity) {
            items.removeAll { it.id == record.id }
            flow.value = items.toList()
        }

        override fun getAllRecords(): Flow<List<FuelRecordEntity>> = flow.asStateFlow()
    }
}
