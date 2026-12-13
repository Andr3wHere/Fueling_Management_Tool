
package cz.ddt.fuelingmanagementtool.feature.fuel_record

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.ddt.fuelingmanagementtool.ui.icons.AppIcons
import cz.ddt.fuelingmanagementtool.ui.theme.FuelingManagementToolTheme
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

private fun formatDecimal(value: BigDecimal): String =
    value.setScale(2, RoundingMode.HALF_UP)
        .toPlainString()
        .replace('.', ',')

private val FUEL_RECORD_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.uuuu")
        .withResolverStyle(ResolverStyle.STRICT)

internal fun formatFuelRecordDate(date: LocalDate): String =
    date.format(FUEL_RECORD_DATE_FORMATTER)

internal fun parseInitialFuelRecordDate(
    initialDate: String,
    fallbackDate: LocalDate = LocalDate.now()
): LocalDate {
    val trimmed = initialDate.trim()
    if (trimmed.isEmpty()) return fallbackDate

    return runCatching {
        LocalDate.parse(trimmed, FUEL_RECORD_DATE_FORMATTER)
    }.recoverCatching {
        LocalDate.parse(trimmed)
    }.getOrDefault(fallbackDate)
}

internal fun LocalDate.toDatePickerUtcMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun utcMillisToLocalDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

enum class FuelRecordFormMode {
    CAMERA_CREATE,
    MANUAL_CREATE,
    EDIT_EXISTING
}

@Composable
fun EditFuelRecordScreen(
    mode: FuelRecordFormMode = FuelRecordFormMode.MANUAL_CREATE,
    onSave: (String, String, String, String, Boolean, String) -> Unit =
        { _, _, _, _, _, _ -> },
    onBack: () -> Unit = {},
    onRetakePhoto: () -> Unit = {},
    onDiscard: () -> Unit = onBack,
    vehicleName: String = "Volkswagen Tayron",
    initialDate: String = formatFuelRecordDate(LocalDate.now()),
    initialLiters: String = "",
    initialPrice: String = "",
    initialUnitPrice: String = "",
    initialFullTank: Boolean = true,
    initialOdometer: String = "",
    recordTime: String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")),
    gpsLocation: String = "ORLEN Benzina",
    isSaving: Boolean = false,
    saveError: String? = null,
    ocrWarning: String? = null,
    isDeleting: Boolean = false,
    onDelete: (() -> Unit)? = null
) {
    val isBusy = isSaving || isDeleting

    BackHandler(enabled = isBusy) {}

    var selectedDate by remember(initialDate) {
        mutableStateOf(parseInitialFuelRecordDate(initialDate))
    }

    var showDatePicker by remember { mutableStateOf(false) }

    val formattedDate = remember(selectedDate) {
        formatFuelRecordDate(selectedDate)
    }

    var liters by remember(initialLiters) {
        mutableStateOf(initialLiters)
    }

    var price by remember(initialPrice) {
        mutableStateOf(initialPrice)
    }

    var unitPrice by remember(
        initialUnitPrice, initialPrice, initialLiters
    ) {
        mutableStateOf(
            if (initialUnitPrice.isNotBlank()) {
                initialUnitPrice
            } else {
                val total =
                    (validateFuelNumericInput(initialPrice) as? FuelNumericValidationResult.Valid)?.decimal
                val amount =
                    (validateFuelNumericInput(initialLiters) as? FuelNumericValidationResult.Valid)?.decimal
                if (total != null && amount != null) {
                    val computed = total.divide(amount, 2, RoundingMode.HALF_UP)
                    if (computed > BigDecimal.ZERO) formatDecimal(computed) else ""
                } else {
                    ""
                }
            }
        )
    }

    var fullTank by remember(initialFullTank) {
        mutableStateOf(initialFullTank)
    }

    var odometer by remember(initialOdometer) {
        mutableStateOf(initialOdometer)
    }

    var submitted by remember {
        mutableStateOf(false)
    }

    var showDeleteDialog by remember { mutableStateOf(false) }

    val formValidation = validateFuelRecordForm(
        liters = liters,
        totalPrice = price,
        unitPrice = unitPrice,
        odometer = odometer
    )
    val litersError = formValidation.liters.visibleFieldErrorMessage(submitted)
    val priceError = formValidation.totalPrice.visibleFieldErrorMessage(submitted)
    val unitPriceError = formValidation.unitPrice.visibleFieldErrorMessage(submitted)
    val odometerError = formValidation.odometer.visibleFieldErrorMessage()

    fun updateUnitPrice(
        currentLiters: String = liters,
        currentPrice: String = price
    ) {
        val total =
            (validateFuelNumericInput(currentPrice) as? FuelNumericValidationResult.Valid)?.decimal
        val amount =
            (validateFuelNumericInput(currentLiters) as? FuelNumericValidationResult.Valid)?.decimal

        if (total != null && amount != null) {
            val computed = total.divide(amount, 2, RoundingMode.HALF_UP)
            if (computed > BigDecimal.ZERO) {
                unitPrice = formatDecimal(computed)
            }
        }
    }

    fun updateTotalPrice(
        currentLiters: String = liters,
        currentUnitPrice: String = unitPrice
    ) {
        val amount =
            (validateFuelNumericInput(currentLiters) as? FuelNumericValidationResult.Valid)?.decimal
        val unit =
            (validateFuelNumericInput(currentUnitPrice) as? FuelNumericValidationResult.Valid)?.decimal

        if (amount != null && unit != null) {
            val computed = amount.multiply(unit).setScale(2, RoundingMode.HALF_UP)
            if (computed > BigDecimal.ZERO) {
                price = formatDecimal(computed)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    enabled = !isBusy
                ) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = "Zpět",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (mode == FuelRecordFormMode.EDIT_EXISTING) {
                        "Upravit tankování"
                    } else {
                        "Nové tankování"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = "Kontrola záznamu",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = vehicleName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(20.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {
                if (ocrWarning != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Text(
                            text = "⚠ $ocrWarning",
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                // Karta 1: Údaje o tankování
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement =
                            Arrangement.spacedBy(12.dp)
                    ) {

                        Text(
                            "Množství paliva",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )

                        OutlinedTextField(
                            value = liters,
                            onValueChange = {
                                liters = it
                                if (validateFuelNumericInput(unitPrice) is FuelNumericValidationResult.Valid) {
                                    updateTotalPrice(
                                        currentLiters = it,
                                        currentUnitPrice = unitPrice
                                    )
                                } else {
                                    updateUnitPrice(
                                        currentLiters = it,
                                        currentPrice = price
                                    )
                                }
                            },
                            placeholder = {
                                Text("Např. 42,5")
                            },
                            suffix = { Text("l") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Next
                            ),
                            singleLine = true,
                            enabled = !isBusy,
                            isError = litersError != null,
                            supportingText = litersError?.let { error ->
                                { Text(text = error) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            "Celková cena",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )

                        OutlinedTextField(
                            value = price,
                            onValueChange = {
                                price = it
                                updateUnitPrice(
                                    currentLiters = liters,
                                    currentPrice = it
                                )
                            },
                            placeholder = {
                                Text("Např. 1 520")
                            },
                            suffix = { Text("Kč") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Next
                            ),
                            singleLine = true,
                            enabled = !isBusy,
                            isError = priceError != null,
                            supportingText = priceError?.let { error ->
                                { Text(text = error) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            "Jednotková cena",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )

                        OutlinedTextField(
                            value = unitPrice,
                            onValueChange = {
                                unitPrice = it
                                updateTotalPrice(
                                    currentLiters = liters,
                                    currentUnitPrice = it
                                )
                            },
                            placeholder = {
                                Text("Např. 35,90")
                            },
                            suffix = { Text("Kč/l") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Next
                            ),
                            singleLine = true,
                            enabled = !isBusy,
                            isError = unitPriceError != null,
                            supportingText = unitPriceError?.let { error ->
                                { Text(text = error) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            "Stav odometru (nepovinné)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )

                        OutlinedTextField(
                            value = odometer,
                            onValueChange = { odometer = it },
                            placeholder = {
                                Text("Např. 125 000")
                            },
                            suffix = { Text("km") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            singleLine = true,
                            enabled = !isBusy,
                            isError = odometerError != null,
                            supportingText = odometerError?.let { error ->
                                { Text(text = error) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(
                                    value = fullTank,
                                    enabled = !isBusy,
                                    role = Role.Checkbox,
                                    onValueChange = { fullTank = it }
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = fullTank,
                                onCheckedChange = null,
                                enabled = !isBusy
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Text(
                                text = "Plné tankování",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                // Karta 2: Informace o záznamu
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(
                            start = 16.dp,
                            top = 16.dp,
                            end = 16.dp,
                            bottom = 8.dp
                        )
                    ) {

                        Text(
                            text = "Informace o záznamu",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Datum",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Surface(
                                onClick = { showDatePicker = true },
                                enabled = !isBusy,
                                shape = MaterialTheme.shapes.small,
                                color = Color.Transparent,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (!isBusy) {
                                        MaterialTheme.colorScheme.outline
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        horizontal = 12.dp,
                                        vertical = 8.dp
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = formattedDate,
                                        fontWeight = FontWeight.Medium,
                                        color = if (!isBusy) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                        }
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.DateRange,
                                        contentDescription = "Vybrat datum",
                                        modifier = Modifier.size(18.dp),
                                        tint = if (!isBusy) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                alpha = 0.38f
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        InfoRow("Čas", recordTime)
                        InfoRow("GPS poloha", gpsLocation)
                    }
                }

                if (saveError != null) {
                    Text(
                        text = saveError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Button(
                    onClick = {
                        submitted = true

                        if (formValidation.isValid) {
                            onSave(
                                selectedDate.toString(),
                                liters,
                                price,
                                unitPrice,
                                fullTank,
                                odometer
                            )
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Uložit tankování")
                    }
                }

                if (mode == FuelRecordFormMode.CAMERA_CREATE) {
                    OutlinedButton(
                        onClick = onRetakePhoto,
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Vyfotit znovu")
                    }
                }

                if (mode != FuelRecordFormMode.EDIT_EXISTING) {
                    TextButton(
                        onClick = onDiscard,
                        enabled = !isBusy,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Zahodit záznam")
                    }
                }
                onDelete?.let { deleteRecord ->
                    TextButton(
                        onClick = { showDeleteDialog = true },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Smazat uložené tankování")
                    }

                    if (showDeleteDialog) {
                        DeleteFuelRecordDialog(
                            date = initialDate,
                            onConfirm = {
                                showDeleteDialog = false
                                deleteRecord()
                            },
                            onDismiss = { showDeleteDialog = false }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
        }
    }

    if (showDatePicker && !isBusy) {
        FuelDatePickerDialog(
            initialDate = selectedDate,
            onDateSelected = { pickedDate ->
                selectedDate = pickedDate
            },
            onDismiss = { showDatePicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FuelDatePickerDialog(
    initialDate: LocalDate,
    onDateSelected: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val initialMillis = remember(initialDate) {
        initialDate.toDatePickerUtcMillis()
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialMillis,
        initialDisplayedMonthMillis = initialMillis
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        onDateSelected(utcMillisToLocalDate(millis))
                    }
                    onDismiss()
                },
                enabled = datePickerState.selectedDateMillis != null
            ) {
                Text("Potvrdit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Zrušit")
            }
        }
    ) {
        DatePicker(state = datePickerState)
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontWeight = FontWeight.Medium
        )
    }
}

@Preview(
    name = "Kontrola OCR - světlý režim",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_NO
)
@Composable
private fun EditFuelRecordLightPreview() {
    FuelingManagementToolTheme(
        darkTheme = false,
        dynamicColor = false
    ) {
        EditFuelRecordScreen(
            mode = FuelRecordFormMode.CAMERA_CREATE,
            initialDate = "18.10.2026",
            initialLiters = "42,5",
            initialPrice = "1520",
            initialOdometer = "125000"
        )
    }
}

@Preview(
    name = "Kontrola OCR - tmavý režim",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun EditFuelRecordDarkPreview() {
    FuelingManagementToolTheme(
        darkTheme = true,
        dynamicColor = false
    ) {
        EditFuelRecordScreen(
            mode = FuelRecordFormMode.CAMERA_CREATE,
            initialDate = "18.10.2026",
            initialLiters = "42,5",
            initialPrice = "1520",
            initialOdometer = "125000"
        )
    }
}
