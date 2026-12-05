package cz.ddt.fuelingmanagementtool.feature.fuel_record

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class FuelRecordValidationTest {

    @Test
    fun validateFuelNumericInput_emptyAndWhitespaceReturnEmpty() {
        val inputs = listOf("", "   ", "\u00A0", "\u202F", "\t\n")
        for (input in inputs) {
            assertEquals(
                "Expected EMPTY for '$input'",
                FuelNumericValidationResult.Invalid(FuelNumericError.EMPTY),
                validateFuelNumericInput(input)
            )
        }
    }

    @Test
    fun validateFuelNumericInput_negativeValuesReturnNonPositive() {
        val inputs = listOf("-1", "-42,5", "-0.01", "- 5", "-0", "-0,00")
        for (input in inputs) {
            assertEquals(
                "Expected NON_POSITIVE for '$input'",
                FuelNumericValidationResult.Invalid(FuelNumericError.NON_POSITIVE),
                validateFuelNumericInput(input)
            )
        }
    }

    @Test
    fun validateFuelNumericInput_zeroValuesReturnNonPositive() {
        val inputs = listOf("0", "0,0", "0.00", " 0,00 ")
        for (input in inputs) {
            assertEquals(
                "Expected NON_POSITIVE for '$input'",
                FuelNumericValidationResult.Invalid(FuelNumericError.NON_POSITIVE),
                validateFuelNumericInput(input)
            )
        }
    }

    @Test
    fun validateFuelNumericInput_invalidFormatsReturnInvalidFormat() {
        val inputs = listOf(
            "abc",
            "12abc",
            "12,3,4",
            "12.3.4",
            ".",
            ",",
            "-",
            "--5",
            "+5",
            "1e5",
            "1E-2",
            "42,",
            ",5"
        )
        for (input in inputs) {
            assertEquals(
                "Expected INVALID_FORMAT for '$input'",
                FuelNumericValidationResult.Invalid(FuelNumericError.INVALID_FORMAT),
                validateFuelNumericInput(input)
            )
        }
    }

    @Test
    fun validateFuelNumericInput_tooSmallPositiveValuesReturnTooSmall() {
        val inputs = listOf("0,001", "0.004")
        for (input in inputs) {
            assertEquals(
                "Expected TOO_SMALL for '$input'",
                FuelNumericValidationResult.Invalid(FuelNumericError.TOO_SMALL),
                validateFuelNumericInput(input)
            )
        }
    }

    @Test
    fun validateFuelNumericInput_overflowValueReturnsTooLarge() {
        assertEquals(
            FuelNumericValidationResult.Invalid(FuelNumericError.TOO_LARGE),
            validateFuelNumericInput("99999999999999999999")
        )
    }

    @Test
    fun validateFuelNumericInput_validPositiveValuesReturnDecimalAndScaledValue() {
        val cases = listOf(
            Triple("42", BigDecimal("42"), 4200L),
            Triple("42,5", BigDecimal("42.5"), 4250L),
            Triple("42.5", BigDecimal("42.5"), 4250L),
            Triple("0,01", BigDecimal("0.01"), 1L),
            Triple("0.005", BigDecimal("0.005"), 1L),
            Triple("1 520", BigDecimal("1520"), 152000L),
            Triple("1\u00A0520,50", BigDecimal("1520.50"), 152050L),
            Triple(" 35,90 ", BigDecimal("35.90"), 3590L)
        )

        for ((input, expectedDecimal, expectedScaled) in cases) {
            val result = validateFuelNumericInput(input)
            assertTrue("Expected Valid for '$input' but got $result", result is FuelNumericValidationResult.Valid)
            val valid = result as FuelNumericValidationResult.Valid
            assertEquals("Scaled mismatch for '$input'", expectedScaled, valid.scaledValue)
            assertEquals(
                "Decimal mismatch for '$input'",
                0,
                expectedDecimal.compareTo(valid.decimal)
            )
        }
    }

    @Test
    fun validateFuelRecordForm_isValidOnlyWhenAllFieldsAreValid() {
        assertTrue(validateFuelRecordForm("42,5", "1 520", "35,76").isValid)
        assertFalse(validateFuelRecordForm("", "1520", "35,76").isValid)
        assertFalse(validateFuelRecordForm("42,5", "0", "35,76").isValid)
        assertFalse(validateFuelRecordForm("42,5", "1520", "-35,76").isValid)
        assertFalse(validateFuelRecordForm("42,5", "abc", "35,76").isValid)
    }

    @Test
    fun visibleFieldErrorMessage_hidesEmptyBeforeSubmitAndShowsOtherErrorsImmediately() {
        val valid = FuelNumericValidationResult.Valid(BigDecimal("42.5"), 4250L)
        assertNull(valid.visibleFieldErrorMessage(submitted = false))
        assertNull(valid.visibleFieldErrorMessage(submitted = true))

        val empty = FuelNumericValidationResult.Invalid(FuelNumericError.EMPTY)
        assertNull(empty.visibleFieldErrorMessage(submitted = false))
        assertEquals("Toto pole je povinné.", empty.visibleFieldErrorMessage(submitted = true))

        val immediateErrors = listOf(
            FuelNumericError.NON_POSITIVE,
            FuelNumericError.INVALID_FORMAT,
            FuelNumericError.TOO_SMALL,
            FuelNumericError.TOO_LARGE
        )
        for (error in immediateErrors) {
            val invalid = FuelNumericValidationResult.Invalid(error)
            assertNotNull(invalid.visibleFieldErrorMessage(submitted = false))
            assertNotNull(invalid.visibleFieldErrorMessage(submitted = true))
            assertEquals(
                invalid.visibleFieldErrorMessage(submitted = false),
                invalid.visibleFieldErrorMessage(submitted = true)
            )
        }
    }

    @Test
    fun errorMessagesAreDistinctAcrossErrorsAndFields() {
        val fieldMessages = FuelNumericError.entries.map { it.toFieldErrorMessage() }
        assertEquals(FuelNumericError.entries.size, fieldMessages.toSet().size)

        for (field in FuelRecordField.entries) {
            val saveMessages = FuelNumericError.entries.map { it.toSaveErrorMessage(field) }
            assertEquals(
                "Expected distinct save error messages for $field",
                FuelNumericError.entries.size,
                saveMessages.toSet().size
            )
        }
    }
}
