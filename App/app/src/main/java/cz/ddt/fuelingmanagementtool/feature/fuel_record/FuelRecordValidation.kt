package cz.ddt.fuelingmanagementtool.feature.fuel_record

import java.math.BigDecimal
import java.math.RoundingMode

private val WHITESPACE_REGEX = Regex("[\\s\\u00A0\\u202F]")
private val SIGNED_DECIMAL_REGEX = Regex("^-?\\d+(\\.\\d+)?$")

enum class FuelRecordField {
    LITERS,
    TOTAL_PRICE,
    UNIT_PRICE
}

enum class FuelNumericError {
    EMPTY,
    INVALID_FORMAT,
    NON_POSITIVE,
    TOO_SMALL,
    TOO_LARGE
}

sealed class FuelNumericValidationResult {
    data class Valid(
        val decimal: BigDecimal,
        val scaledValue: Long
    ) : FuelNumericValidationResult()

    data class Invalid(
        val error: FuelNumericError
    ) : FuelNumericValidationResult()
}

data class FuelRecordFormValidation(
    val liters: FuelNumericValidationResult,
    val totalPrice: FuelNumericValidationResult,
    val unitPrice: FuelNumericValidationResult
) {
    val isValid: Boolean
        get() = liters is FuelNumericValidationResult.Valid &&
            totalPrice is FuelNumericValidationResult.Valid &&
            unitPrice is FuelNumericValidationResult.Valid
}

fun validateFuelNumericInput(
    raw: String,
    scale: Int = 100
): FuelNumericValidationResult {
    if (raw.isBlank()) {
        return FuelNumericValidationResult.Invalid(FuelNumericError.EMPTY)
    }

    val normalized = raw.replace(WHITESPACE_REGEX, "").replace(',', '.')
    if (!SIGNED_DECIMAL_REGEX.matches(normalized)) {
        return FuelNumericValidationResult.Invalid(FuelNumericError.INVALID_FORMAT)
    }

    val decimal = try {
        BigDecimal(normalized)
    } catch (_: NumberFormatException) {
        return FuelNumericValidationResult.Invalid(FuelNumericError.INVALID_FORMAT)
    }

    if (decimal <= BigDecimal.ZERO) {
        return FuelNumericValidationResult.Invalid(FuelNumericError.NON_POSITIVE)
    }

    val scaled = try {
        decimal.multiply(BigDecimal.valueOf(scale.toLong()))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    } catch (_: ArithmeticException) {
        return FuelNumericValidationResult.Invalid(FuelNumericError.TOO_LARGE)
    }

    if (scaled <= 0L) {
        return FuelNumericValidationResult.Invalid(FuelNumericError.TOO_SMALL)
    }

    return FuelNumericValidationResult.Valid(
        decimal = decimal,
        scaledValue = scaled
    )
}

fun validateFuelRecordForm(
    liters: String,
    totalPrice: String,
    unitPrice: String
): FuelRecordFormValidation = FuelRecordFormValidation(
    liters = validateFuelNumericInput(liters),
    totalPrice = validateFuelNumericInput(totalPrice),
    unitPrice = validateFuelNumericInput(unitPrice)
)

fun FuelNumericError.toFieldErrorMessage(): String = when (this) {
    FuelNumericError.EMPTY -> "Toto pole je povinné."
    FuelNumericError.NON_POSITIVE -> "Hodnota musí být větší než 0."
    FuelNumericError.INVALID_FORMAT -> "Zadej platné číslo."
    FuelNumericError.TOO_SMALL -> "Hodnota musí být alespoň 0,01."
    FuelNumericError.TOO_LARGE -> "Hodnota je příliš velká."
}

fun FuelNumericValidationResult.visibleFieldErrorMessage(submitted: Boolean): String? =
    when (this) {
        is FuelNumericValidationResult.Valid -> null
        is FuelNumericValidationResult.Invalid -> {
            if (error == FuelNumericError.EMPTY && !submitted) {
                null
            } else {
                error.toFieldErrorMessage()
            }
        }
    }

fun FuelNumericError.toSaveErrorMessage(field: FuelRecordField): String = when (this) {
    FuelNumericError.EMPTY -> when (field) {
        FuelRecordField.LITERS -> "Vyplň množství paliva."
        FuelRecordField.TOTAL_PRICE -> "Vyplň celkovou cenu."
        FuelRecordField.UNIT_PRICE -> "Vyplň jednotkovou cenu."
    }

    FuelNumericError.NON_POSITIVE -> when (field) {
        FuelRecordField.LITERS -> "Množství paliva musí být větší než 0."
        FuelRecordField.TOTAL_PRICE -> "Celková cena musí být větší než 0."
        FuelRecordField.UNIT_PRICE -> "Jednotková cena musí být větší než 0."
    }

    FuelNumericError.TOO_SMALL -> when (field) {
        FuelRecordField.LITERS -> "Množství paliva musí být alespoň 0,01."
        FuelRecordField.TOTAL_PRICE -> "Celková cena musí být alespoň 0,01."
        FuelRecordField.UNIT_PRICE -> "Jednotková cena musí být alespoň 0,01."
    }

    FuelNumericError.INVALID_FORMAT -> when (field) {
        FuelRecordField.LITERS -> "Zadej platné číslo pro množství paliva."
        FuelRecordField.TOTAL_PRICE -> "Zadej platné číslo pro celkovou cenu."
        FuelRecordField.UNIT_PRICE -> "Zadej platné číslo pro jednotkovou cenu."
    }

    FuelNumericError.TOO_LARGE -> when (field) {
        FuelRecordField.LITERS -> "Množství paliva je příliš velké."
        FuelRecordField.TOTAL_PRICE -> "Celková cena je příliš velká."
        FuelRecordField.UNIT_PRICE -> "Jednotková cena je příliš velká."
    }
}
