
package cz.ddt.fuelingmanagementtool.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()

        db.query("PRAGMA table_info(fuel_records)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) {
                columns.add(cursor.getString(nameIndex))
            }
        }

        if ("liters" in columns && "price" in columns) {
            // Původní struktura databáze
            db.execSQL(
                """
                CREATE TABLE fuel_records_new (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    date INTEGER NOT NULL,
                    volumeCentilitres INTEGER NOT NULL,
                    totalPriceHalers INTEGER NOT NULL,
                    unitPriceHalersPerLitre INTEGER NOT NULL,
                    vehicleId INTEGER
                )
                """.trimIndent()
            )

            db.execSQL(
                """
                INSERT INTO fuel_records_new (
                    id, date, volumeCentilitres,
                    totalPriceHalers, unitPriceHalersPerLitre,
                    vehicleId
                )
                SELECT
                    id,
                    CAST(
                        julianday(
                            substr(date, 7, 4) || '-' ||
                            substr(date, 4, 2) || '-' ||
                            substr(date, 1, 2)
                        ) - julianday('1970-01-01')
                        AS INTEGER
                    ),
                    CAST(ROUND(liters * 100) AS INTEGER),
                    CAST(ROUND(price * 100) AS INTEGER),
                    CASE
                        WHEN liters > 0
                        THEN CAST(ROUND(price * 100 / liters) AS INTEGER)
                        ELSE 0
                    END,
                    vehicleId
                FROM fuel_records
                """.trimIndent()
            )

            db.execSQL("DROP TABLE fuel_records")
            db.execSQL(
                "ALTER TABLE fuel_records_new RENAME TO fuel_records"
            )
        } else if ("vehicleId" !in columns) {
            // Novější struktura verze 2
            db.execSQL(
                "ALTER TABLE fuel_records ADD COLUMN vehicleId INTEGER"
            )
        }
    }
}
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE fuel_records ADD COLUMN isFullTank INTEGER NOT NULL DEFAULT 0"
        )
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `vehicles_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `primaryFuelType` TEXT NOT NULL,
                `secondaryFuelType` TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO `vehicles_new` (`id`, `name`, `primaryFuelType`, `secondaryFuelType`)
            SELECT `id`, `name`, `primaryFuelType`, `secondaryFuelType`
            FROM `vehicles`
            """.trimIndent()
        )
        db.execSQL("DROP TABLE `vehicles`")
        db.execSQL("ALTER TABLE `vehicles_new` RENAME TO `vehicles`")
    }
}
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE fuel_records_new (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                date INTEGER NOT NULL,
                volumeCentilitres INTEGER NOT NULL,
                totalPriceHalers INTEGER NOT NULL,
                unitPriceHalersPerLitre INTEGER NOT NULL,
                vehicleId INTEGER NOT NULL,
                isFullTank INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(vehicleId) REFERENCES vehicles(id)
                    ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            INSERT INTO fuel_records_new (
                id, date, volumeCentilitres, totalPriceHalers,
                unitPriceHalersPerLitre, vehicleId, isFullTank
            )
            SELECT
                record.id, record.date, record.volumeCentilitres, record.totalPriceHalers,
                record.unitPriceHalersPerLitre, record.vehicleId, record.isFullTank
            FROM fuel_records AS record
            INNER JOIN vehicles AS vehicle ON vehicle.id = record.vehicleId
            """.trimIndent()
        )

        db.execSQL("DROP TABLE fuel_records")
        db.execSQL("ALTER TABLE fuel_records_new RENAME TO fuel_records")
        db.execSQL("CREATE INDEX index_fuel_records_vehicleId ON fuel_records(vehicleId)")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE fuel_records ADD COLUMN odometerKm INTEGER"
        )
    }
}
