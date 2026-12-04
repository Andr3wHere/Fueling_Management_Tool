package cz.ddt.fuelingmanagementtool.feature.fuel_record

import cz.ddt.fuelingmanagementtool.data.local.dao.FuelRecordDao
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelRecordEntity
import cz.ddt.fuelingmanagementtool.data.repository.FuelRecordRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class FuelRecordViewModelValidationTest {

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
    fun saveRecord_rejectsInvalidLitersWithDistinctErrorsAndDoesNotPersist() = runTest(testDispatcher) {
        val cases = listOf(
            "" to FuelNumericError.EMPTY,
            "-5" to FuelNumericError.NON_POSITIVE,
            "0" to FuelNumericError.NON_POSITIVE,
            "abc" to FuelNumericError.INVALID_FORMAT,
            "0,001" to FuelNumericError.TOO_SMALL
        )

        for ((litersInput, expectedError) in cases) {
            viewModel.saveRecord(
                date = "2026-12-04",
                liters = litersInput,
                price = "1520",
                unitPrice = "35,76",
                vehicleId = 7L
            )
            advanceUntilIdle()

            assertEquals(
                expectedError.toSaveErrorMessage(FuelRecordField.LITERS),
                viewModel.saveError.value
            )
            assertFalse(viewModel.saveSuccessful.value)
            assertTrue(fakeDao.insertedRecords.isEmpty())
        }
    }

    @Test
    fun saveRecord_rejectsInvalidTotalPriceWithDistinctErrorsAndDoesNotPersist() = runTest(testDispatcher) {
        val cases = listOf(
            "   " to FuelNumericError.EMPTY,
            "-100" to FuelNumericError.NON_POSITIVE,
            "0,00" to FuelNumericError.NON_POSITIVE,
            "xyz" to FuelNumericError.INVALID_FORMAT,
            "0.004" to FuelNumericError.TOO_SMALL
        )

        for ((priceInput, expectedError) in cases) {
            viewModel.saveRecord(
                date = "2026-12-04",
                liters = "42,5",
                price = priceInput,
                unitPrice = "35,76",
                vehicleId = 7L
            )
            advanceUntilIdle()

            assertEquals(
                expectedError.toSaveErrorMessage(FuelRecordField.TOTAL_PRICE),
                viewModel.saveError.value
            )
            assertFalse(viewModel.saveSuccessful.value)
            assertTrue(fakeDao.insertedRecords.isEmpty())
        }
    }

    @Test
    fun saveRecord_rejectsInvalidUnitPriceWithDistinctErrorsAndDoesNotPersist() = runTest(testDispatcher) {
        val cases = listOf(
            "" to FuelNumericError.EMPTY,
            "-1,5" to FuelNumericError.NON_POSITIVE,
            "0" to FuelNumericError.NON_POSITIVE,
            "35,9,0" to FuelNumericError.INVALID_FORMAT,
            "0,002" to FuelNumericError.TOO_SMALL
        )

        for ((unitPriceInput, expectedError) in cases) {
            viewModel.saveRecord(
                date = "2026-12-04",
                liters = "42,5",
                price = "1520",
                unitPrice = unitPriceInput,
                vehicleId = 7L
            )
            advanceUntilIdle()

            assertEquals(
                expectedError.toSaveErrorMessage(FuelRecordField.UNIT_PRICE),
                viewModel.saveError.value
            )
            assertFalse(viewModel.saveSuccessful.value)
            assertTrue(fakeDao.insertedRecords.isEmpty())
        }
    }

    @Test
    fun saveRecord_persistsValidPositiveValues() = runTest(testDispatcher) {
        viewModel.saveRecord(
            date = "2026-12-04",
            liters = "42,5",
            price = "1 520",
            unitPrice = "35,76",
            vehicleId = 7L
        )
        advanceUntilIdle()

        assertNull(viewModel.saveError.value)
        assertTrue(viewModel.saveSuccessful.value)
        assertEquals(1, fakeDao.insertedRecords.size)
        val saved = fakeDao.insertedRecords.single()
        assertEquals(LocalDate.of(2026, 12, 4), saved.date)
        assertEquals(4250L, saved.volumeCentilitres)
        assertEquals(152000L, saved.totalPriceHalers)
        assertEquals(3576L, saved.unitPriceHalersPerLitre)
        assertEquals(7L, saved.vehicleId)
    }

    @Test
    fun saveRecord_editingExistingValidatesBeforeUpdating() = runTest(testDispatcher) {
        val existing = FuelRecordEntity(
            id = 11L,
            date = LocalDate.of(2026, 11, 1),
            volumeCentilitres = 4000L,
            totalPriceHalers = 140000L,
            unitPriceHalersPerLitre = 3500L,
            vehicleId = 7L
        )

        viewModel.saveRecord(
            date = "2026-12-04",
            liters = "-10",
            price = "1400",
            unitPrice = "35",
            vehicleId = 7L,
            originalRecord = existing
        )
        advanceUntilIdle()

        assertEquals(
            FuelNumericError.NON_POSITIVE.toSaveErrorMessage(FuelRecordField.LITERS),
            viewModel.saveError.value
        )
        assertFalse(viewModel.saveSuccessful.value)
        assertTrue(fakeDao.updatedRecords.isEmpty())

        viewModel.saveRecord(
            date = "2026-12-04",
            liters = "42,5",
            price = "1520",
            unitPrice = "35,76",
            vehicleId = 7L,
            originalRecord = existing
        )
        advanceUntilIdle()

        assertNull(viewModel.saveError.value)
        assertTrue(viewModel.saveSuccessful.value)
        assertEquals(1, fakeDao.updatedRecords.size)
        assertEquals(4250L, fakeDao.updatedRecords.single().volumeCentilitres)
    }

    private class FakeFuelRecordDao : FuelRecordDao {
        private val recordsFlow = MutableStateFlow<List<FuelRecordEntity>>(emptyList())
        val insertedRecords = mutableListOf<FuelRecordEntity>()
        val updatedRecords = mutableListOf<FuelRecordEntity>()

        override suspend fun getRecordById(id: Long): FuelRecordEntity? = null

        override suspend fun updateRecord(record: FuelRecordEntity): Int {
            updatedRecords.add(record)
            return 1
        }

        override suspend fun insertRecord(record: FuelRecordEntity): Long {
            insertedRecords.add(record)
            return insertedRecords.size.toLong()
        }

        override suspend fun deleteRecord(record: FuelRecordEntity) = Unit

        override fun getAllRecords(): Flow<List<FuelRecordEntity>> = recordsFlow
    }
}
