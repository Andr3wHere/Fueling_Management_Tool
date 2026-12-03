package cz.ddt.fuelingmanagementtool.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import androidx.room.ColumnInfo

@Entity(tableName = "fuel_records")
data class FuelRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val date: LocalDate,
    val volumeCentilitres: Long,
    val totalPriceHalers: Long,
    val unitPriceHalersPerLitre: Long,
    val vehicleId: Long? = null,
    @ColumnInfo(defaultValue = "0")
    val isFullTank: Boolean = false
)