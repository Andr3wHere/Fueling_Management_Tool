package cz.ddt.fuelingmanagementtool.data.repository

import cz.ddt.fuelingmanagementtool.data.local.dao.FuelRecordDao
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelRecordEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class FuelRecordRepository @Inject constructor(
    private val fuelRecordDao: FuelRecordDao
) {
    fun getAllRecords(): Flow<List<FuelRecordEntity>> {
        return fuelRecordDao.getAllRecords()
    }

    suspend fun insertRecord(record: FuelRecordEntity): Long {
        return fuelRecordDao.insertRecord(record)
    }

    suspend fun getRecordById(id: Long): FuelRecordEntity? {
        return fuelRecordDao.getRecordById(id)
    }

    suspend fun updateRecord(record: FuelRecordEntity): Int {
        return fuelRecordDao.updateRecord(record)
    }

    suspend fun deleteRecord(record: FuelRecordEntity) {
        fuelRecordDao.deleteRecord(record)
    }
}