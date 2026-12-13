package cz.ddt.fuelingmanagementtool.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "fuel_records",
    foreignKeys = [
        ForeignKey(
            entity = VehicleEntity::class,
            parentColumns = ["id"],
            childColumns = ["vehicleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["vehicleId"])]
)
data class FuelRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val date: LocalDate,
    val volumeCentilitres: Long,
    val totalPriceHalers: Long,
    val unitPriceHalersPerLitre: Long,
    val vehicleId: Long,
    @ColumnInfo(defaultValue = "0")
    val isFullTank: Boolean = false,
    val odometerKm: Int? = null
)