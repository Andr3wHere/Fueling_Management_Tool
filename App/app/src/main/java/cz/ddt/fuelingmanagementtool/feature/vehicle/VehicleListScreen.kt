package cz.ddt.fuelingmanagementtool.feature.vehicle

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelType
import cz.ddt.fuelingmanagementtool.data.local.entity.VehicleEntity
import cz.ddt.fuelingmanagementtool.ui.theme.FuelingManagementToolTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val vehicleDateFormatter = DateTimeFormatter.ofPattern("d. M. yyyy")

@Composable
fun VehicleListScreen(
    vehicles: List<VehicleEntity>,
    onAddVehicle: () -> Unit,
    onVehicleClick: (Long) -> Unit,
    lastFuelingDates: Map<Long, LocalDate> = emptyMap(),
    onVehicleOrderChanged: (List<Long>) -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme

    Scaffold(
        containerColor = colors.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddVehicle,
                shape = RoundedCornerShape(16.dp),
                containerColor = colors.primary,
                contentColor = colors.onPrimary
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Přidat vozidlo"
                )
            }
        }
    ) { innerPadding ->
        // Odsazení a mezery sjednocené s FuelRecordListScreen
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(24.dp))

            Text(
                text = "Moje vozidla",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(20.dp))

            if (vehicles.isEmpty()) {
                VehicleListEmptyState(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            } else {
                // Lokální kopie seznamu, se kterou se hýbe při tažení.
                // Když přijde nový seznam z databáze, nahradí se.
                var orderedVehicles by remember(vehicles) { mutableStateOf(vehicles) }
                val haptic = LocalHapticFeedback.current
                val lazyListState = rememberLazyListState()
                val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
                    orderedVehicles = orderedVehicles.toMutableList().apply {
                        add(to.index, removeAt(from.index))
                    }
                }

                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(17.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(orderedVehicles, key = { it.id }) { vehicle ->
                        ReorderableItem(reorderableState, key = vehicle.id) { isDragging ->
                            VehicleCard(
                                vehicle = vehicle,
                                lastFuelingDate = lastFuelingDates[vehicle.id],
                                onClick = { onVehicleClick(vehicle.id) },
                                isDragging = isDragging,
                                modifier = Modifier.longPressDraggableHandle(
                                    onDragStarted = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragStopped = {
                                        onVehicleOrderChanged(orderedVehicles.map { it.id })
                                    }
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Prázdný stav podle Figmy (01A – Moje vozidla – Empty):
 * ikona auta v kruhu, nadpis a podtext, vše vycentrované.
 */
@Composable
private fun VehicleListEmptyState(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier.size(80.dp),
                shape = CircleShape,
                color = colors.primaryContainer,
                contentColor = colors.primary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.DirectionsCar,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = "Zatím žádná vozidla",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = "Přidej své první vozidlo a začni sledovat tankování.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun VehicleCard(
    vehicle: VehicleEntity,
    lastFuelingDate: LocalDate?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDragging: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    // Tažená karta se "zvedne" (stín), ostatní zůstávají ploché.
    val elevation by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 0.dp,
        label = "vehicleCardDragElevation"
    )

    // Rozměry podle Figmy (01 – Moje vozidla): karta 136 dp, odsazení 12 dp,
    // ikona 36 dp, spodní tři řádky po 20 dp bez mezer.
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.primary
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.DirectionsCar,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = vehicle.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            vehicle.primaryFuelType,
                            vehicle.secondaryFuelType
                        ).joinToString(" • ") { fuelTypeLabel(it) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = colors.outlineVariant)
            Spacer(Modifier.height(5.dp))

            Text(
                text = "Datum: ${lastFuelingDate?.format(vehicleDateFormatter) ?: "—"}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "Celkem ujeté km: —",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "Průměrná spotřeba: —",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private fun fuelTypeLabel(type: FuelType): String = when (type) {
    FuelType.PETROL -> "Benzín"
    FuelType.DIESEL -> "Nafta"
    FuelType.LPG -> "LPG"
    FuelType.CNG -> "CNG"
}

// ---------- Náhledy (@Preview) ----------

private val previewVehicles = listOf(
    VehicleEntity(id = 1, name = "Volkswagen Tayron", primaryFuelType = FuelType.DIESEL),
    VehicleEntity(id = 2, name = "Škoda Octavia", primaryFuelType = FuelType.PETROL),
    VehicleEntity(id = 3, name = "Toyota Corolla", primaryFuelType = FuelType.PETROL, secondaryFuelType = FuelType.LPG),
    VehicleEntity(id = 4, name = "Hyundai i30", primaryFuelType = FuelType.DIESEL),
    VehicleEntity(id = 5, name = "Audi A4", primaryFuelType = FuelType.DIESEL)
)

private val previewLastFuelingDates = mapOf(
    1L to LocalDate.of(2026, 10, 15),
    2L to LocalDate.of(2026, 9, 15),
    3L to LocalDate.of(2026, 10, 9),
    4L to LocalDate.of(2026, 8, 15)
)

@Preview(
    name = "Moje vozidla – světlý režim",
    showBackground = true,
    device = "id:pixel_4",
    uiMode = Configuration.UI_MODE_NIGHT_NO
)
@Composable
private fun VehicleListLightPreview() {
    FuelingManagementToolTheme(darkTheme = false, dynamicColor = false) {
        VehicleListScreen(
            vehicles = previewVehicles,
            onAddVehicle = {},
            onVehicleClick = {},
            lastFuelingDates = previewLastFuelingDates
        )
    }
}

@Preview(
    name = "Moje vozidla – tmavý režim",
    showBackground = true,
    device = "id:pixel_4",
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun VehicleListDarkPreview() {
    FuelingManagementToolTheme(darkTheme = true, dynamicColor = false) {
        VehicleListScreen(
            vehicles = previewVehicles,
            onAddVehicle = {},
            onVehicleClick = {},
            lastFuelingDates = previewLastFuelingDates
        )
    }
}

@Preview(
    name = "Moje vozidla – prázdný stav, světlý režim",
    showBackground = true,
    device = "id:pixel_4",
    uiMode = Configuration.UI_MODE_NIGHT_NO
)
@Composable
private fun VehicleListEmptyLightPreview() {
    FuelingManagementToolTheme(darkTheme = false, dynamicColor = false) {
        VehicleListScreen(
            vehicles = emptyList(),
            onAddVehicle = {},
            onVehicleClick = {}
        )
    }
}

@Preview(
    name = "Moje vozidla – prázdný stav, tmavý režim",
    showBackground = true,
    device = "id:pixel_4",
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun VehicleListEmptyDarkPreview() {
    FuelingManagementToolTheme(darkTheme = true, dynamicColor = false) {
        VehicleListScreen(
            vehicles = emptyList(),
            onAddVehicle = {},
            onVehicleClick = {}
        )
    }
}