package cz.ddt.fuelingmanagementtool.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import cz.ddt.fuelingmanagementtool.data.local.entity.VehicleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VehicleDao {

    @Insert
    suspend fun insertVehicle(vehicle: VehicleEntity): Long

    @Delete
    suspend fun deleteVehicle(vehicle: VehicleEntity)

    @Query("SELECT * FROM vehicles ORDER BY sortOrder ASC, id ASC")
    fun getAllVehicles(): Flow<List<VehicleEntity>>


    @Query("UPDATE vehicles SET sortOrder = sortOrder + 1")
    suspend fun shiftAllVehiclesDown()

    /** Vloží vozidlo na začátek seznamu (pořadí 0), ostatní posune o jedno níž. */
    @Transaction
    suspend fun insertVehicleAtTop(vehicle: VehicleEntity): Long {
        shiftAllVehiclesDown()
        return insertVehicle(vehicle.copy(sortOrder = 0))
    }

    @Query("UPDATE vehicles SET sortOrder = :sortOrder WHERE id = :vehicleId")
    suspend fun updateSortOrder(vehicleId: Long, sortOrder: Int)

    /** Uloží nové pořadí: první ID v seznamu dostane 0, druhé 1, atd. */
    @Transaction
    suspend fun updateVehicleOrder(orderedVehicleIds: List<Long>) {
        orderedVehicleIds.forEachIndexed { index, vehicleId ->
            updateSortOrder(vehicleId, index)
        }
    }
}