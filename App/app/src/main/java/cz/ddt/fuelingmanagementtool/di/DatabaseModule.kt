package cz.ddt.fuelingmanagementtool.di
import cz.ddt.fuelingmanagementtool.data.local.dao.FuelRecordDao

import android.content.Context
import androidx.room.Room
import cz.ddt.fuelingmanagementtool.data.local.AppDatabase
import cz.ddt.fuelingmanagementtool.data.local.dao.VehicleDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import cz.ddt.fuelingmanagementtool.data.local.MIGRATION_2_3
import cz.ddt.fuelingmanagementtool.data.local.MIGRATION_3_4
import cz.ddt.fuelingmanagementtool.data.local.MIGRATION_4_5
import cz.ddt.fuelingmanagementtool.data.local.MIGRATION_5_6
import cz.ddt.fuelingmanagementtool.data.local.MIGRATION_6_7
import cz.ddt.fuelingmanagementtool.data.local.MIGRATION_7_8

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context
    ): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "fueling_management_db"
        )
            .addMigrations(
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8

            )
            .build()
    }

    @Provides
    @Singleton
    fun provideVehicleDao(database: AppDatabase): VehicleDao {
        return database.vehicleDao()
    }
    @Provides
    @Singleton
    fun provideFuelRecordDao(database: AppDatabase): FuelRecordDao {
        return database.fuelRecordDao()
    }
}