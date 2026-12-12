package cz.ddt.fuelingmanagementtool.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cz.ddt.fuelingmanagementtool.data.local.dao.VehicleDao
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelType
import cz.ddt.fuelingmanagementtool.data.local.entity.VehicleEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Integrační testy vlastního pořadí vozidel (SCRUM-112) nad in-memory Room databází.
 * Odpovídají testovacím případům TC-1 až TC-4 z Definition of Done.
 */
@RunWith(AndroidJUnit4::class)
class VehicleOrderIntegrationTest {

    private lateinit var database: AppDatabase
    private lateinit var vehicleDao: VehicleDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .build()
        vehicleDao = database.vehicleDao()
    }

    @After
    fun closeDb() {
        database.close()
    }

    private suspend fun loadVehicles() = vehicleDao.getAllVehicles().first()

    private fun vehicle(name: String, sortOrder: Int = 0) = VehicleEntity(
        name = name,
        primaryFuelType = FuelType.PETROL,
        sortOrder = sortOrder
    )

    @Test
    fun tc1_loadVehicles_returnsListInStoredOrder() = runTest {
        // Vkládáme záměrně v jiném pořadí, než je sortOrder (pořadí != ID).
        vehicleDao.insertVehicle(vehicle("Audi A4", sortOrder = 2))
        vehicleDao.insertVehicle(vehicle("Škoda Octavia", sortOrder = 0))
        vehicleDao.insertVehicle(vehicle("Toyota Yaris", sortOrder = 3))
        vehicleDao.insertVehicle(vehicle("Ford Focus", sortOrder = 1))

        val vehicles = loadVehicles()

        assertEquals(
            listOf("Škoda Octavia", "Ford Focus", "Audi A4", "Toyota Yaris"),
            vehicles.map { it.name }
        )
        assertEquals(listOf(0, 1, 2, 3), vehicles.map { it.sortOrder })
    }

    @Test
    fun tc2_reorderVehicles_persistsNewOrderWithoutDataLoss() = runTest {
        val skodaId = vehicleDao.insertVehicle(vehicle("Škoda Octavia", sortOrder = 0))
        val fordId = vehicleDao.insertVehicle(
            VehicleEntity(name = "Ford Focus", primaryFuelType = FuelType.DIESEL, sortOrder = 1)
        )
        val daciaId = vehicleDao.insertVehicle(
            VehicleEntity(
                name = "Dacia Duster",
                primaryFuelType = FuelType.PETROL,
                secondaryFuelType = FuelType.LPG,
                sortOrder = 2
            )
        )
        val audiId = vehicleDao.insertVehicle(
            VehicleEntity(name = "Audi A4", primaryFuelType = FuelType.DIESEL, sortOrder = 3)
        )
        val before = loadVehicles()

        // Uživatel přesune Audi nahoru a prohodí Ford s Dacií (mění se pořadí 4 vozidel).
        val newOrder = listOf(audiId, skodaId, daciaId, fordId)
        vehicleDao.updateVehicleOrder(newOrder)

        // Opětovné načtení z databáze vrací nové pořadí.
        val after = loadVehicles()
        assertEquals(newOrder, after.map { it.id })
        assertEquals(listOf(0, 1, 2, 3), after.map { it.sortOrder })

        // Bez ztráty dat: kromě sortOrder se u žádného vozidla nic nezměnilo.
        assertEquals(
            before.map { it.copy(sortOrder = 0) }.sortedBy { it.id },
            after.map { it.copy(sortOrder = 0) }.sortedBy { it.id }
        )
    }

    @Test
    fun tc3_addVehicle_isPlacedAtTopWithoutOrderCollision() = runTest {
        val firstId = vehicleDao.insertVehicleAtTop(vehicle("Škoda Octavia"))
        val secondId = vehicleDao.insertVehicleAtTop(vehicle("Ford Focus"))
        // I když nové vozidlo přijde s jiným sortOrder, zařadí se na začátek.
        val newId = vehicleDao.insertVehicleAtTop(vehicle("Audi A4", sortOrder = 99))

        val vehicles = loadVehicles()
        val orders = vehicles.map { it.sortOrder }

        assertEquals(listOf(newId, secondId, firstId), vehicles.map { it.id })
        assertEquals(listOf(0, 1, 2), orders)
        // Žádná dvě vozidla nemají stejné pořadí.
        assertEquals(orders.size, orders.toSet().size)
    }

    @Test
    fun tc4_deleteVehicle_keepsOrderOfRemainingVehicles() = runTest {
        listOf("Škoda Octavia", "Ford Focus", "Dacia Duster", "Audi A4")
            .forEachIndexed { index, name ->
                vehicleDao.insertVehicle(vehicle(name, sortOrder = index))
            }

        val toDelete = loadVehicles().first { it.name == "Ford Focus" }
        vehicleDao.deleteVehicle(toDelete)

        val remaining = loadVehicles()
        val orders = remaining.map { it.sortOrder }
        assertEquals(
            listOf("Škoda Octavia", "Dacia Duster", "Audi A4"),
            remaining.map { it.name }
        )
        // Pořadí zůstává vzestupné a bez kolizí (mezera po smazaném vozidle nevadí).
        assertEquals(orders.sorted(), orders)
        assertEquals(orders.size, orders.toSet().size)

        // Po smazání se nové vozidlo stále správně zařadí na začátek.
        vehicleDao.insertVehicleAtTop(vehicle("Kia Ceed"))
        val afterInsert = loadVehicles()
        assertEquals("Kia Ceed", afterInsert.first().name)
        assertEquals(afterInsert.size, afterInsert.map { it.sortOrder }.toSet().size)
    }
}