package cz.ddt.fuelingmanagementtool.feature.vehicle

import cz.ddt.fuelingmanagementtool.data.local.entity.VehicleEntity
import java.text.Collator
import java.time.LocalDate
import java.util.Locale

/**
 * Seřadí vozidla pro obrazovku "Moje vozidla":
 * 1. Vozidla s tankováním sestupně podle data posledního tankování (nejnovější nahoře).
 * 2. Při shodném datu abecedně podle názvu.
 * 3. Vozidla bez tankování na konci seznamu, abecedně podle názvu.
 *
 * @param lastFuelingDates mapa ID vozidla -> datum posledního tankování.
 *        Vozidlo, které v mapě není, nemá žádné tankování.
 */
fun sortVehiclesByLastFueling(
    vehicles: List<VehicleEntity>,
    lastFuelingDates: Map<Long, LocalDate>
): List<VehicleEntity> {
    // České abecední řazení (Č za C, Š za S), nerozlišuje velká a malá písmena.
    val nameCollator = Collator.getInstance(Locale.forLanguageTag("cs-CZ")).apply {
        strength = Collator.SECONDARY
    }

    val byLastFuelingDesc = Comparator<VehicleEntity> { a, b ->
        val dateA = lastFuelingDates[a.id]
        val dateB = lastFuelingDates[b.id]
        when {
            dateA == null && dateB == null -> 0
            dateA == null -> 1   // a bez tankování jde za b
            dateB == null -> -1  // b bez tankování jde za a
            else -> dateB.compareTo(dateA) // sestupně: novější datum první
        }
    }

    val byName = Comparator<VehicleEntity> { a, b ->
        nameCollator.compare(a.name, b.name)
    }

    return vehicles.sortedWith(byLastFuelingDesc.then(byName))
}