package cz.ddt.fuelingmanagementtool.feature.fuel_record

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import cz.ddt.fuelingmanagementtool.ui.theme.FuelingManagementToolTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditFuelRecordOdometerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun emptyOdometerAllowsSave() {
        var saveCalled = false
        var savedOdometer: String? = null

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    onSave = { _, _, _, _, _, odometer ->
                        saveCalled = true
                        savedOdometer = odometer
                    }
                )
            }
        }

        composeTestRule.onNodeWithText("Stav odometru (nepovinné)")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertTrue(saveCalled)
        assertEquals("", savedOdometer)
    }

    @Test
    fun filledValidOdometerSavesEnteredValue() {
        var saveCalled = false
        var savedOdometer: String? = null

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    onSave = { _, _, _, _, _, odometer ->
                        saveCalled = true
                        savedOdometer = odometer
                    }
                )
            }
        }

        val odometerField = composeTestRule.onAllNodes(hasSetTextAction())[3]
        odometerField.performScrollTo()
        odometerField.performTextReplacement("125430")

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertTrue(saveCalled)
        assertEquals("125430", savedOdometer)
    }

    @Test
    fun editMode_displaysInitialOdometerAndAllowsEditingAndClearing() {
        var savedOdometer: String? = null

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    mode = FuelRecordFormMode.EDIT_EXISTING,
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    initialOdometer = "98500",
                    onSave = { _, _, _, _, _, odometer -> savedOdometer = odometer }
                )
            }
        }

        composeTestRule.onNodeWithText("98500")
            .performScrollTo()
            .assertIsDisplayed()

        val odometerField = composeTestRule.onAllNodes(hasSetTextAction())[3]
        odometerField.performScrollTo()
        odometerField.performTextReplacement("99120")

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertEquals("99120", savedOdometer)

        odometerField.performScrollTo()
        odometerField.performTextReplacement("")

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertEquals("", savedOdometer)
    }

    @Test
    fun invalidOdometerShowsWarningAndBlocksSaveUntilFixed() {
        var saveCalled = false
        var savedOdometer: String? = null

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    onSave = { _, _, _, _, _, odometer ->
                        saveCalled = true
                        savedOdometer = odometer
                    }
                )
            }
        }

        val odometerField = composeTestRule.onAllNodes(hasSetTextAction())[3]

        // Negative value
        odometerField.performScrollTo()
        odometerField.performTextReplacement("-50")
        composeTestRule.onNodeWithText("Hodnota musí být větší než 0.")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()
        assertFalse(saveCalled)

        // Zero value
        odometerField.performScrollTo()
        odometerField.performTextReplacement("0")
        composeTestRule.onNodeWithText("Hodnota musí být větší než 0.")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()
        assertFalse(saveCalled)

        // Decimal (non-integer) value
        odometerField.performScrollTo()
        odometerField.performTextReplacement("125,5")
        composeTestRule.onNodeWithText("Zadej celé číslo.")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()
        assertFalse(saveCalled)

        // Fix with valid integer
        odometerField.performScrollTo()
        odometerField.performTextReplacement("125500")
        composeTestRule.onAllNodesWithText("Zadej celé číslo.").assertCountEquals(0)
        composeTestRule.onAllNodesWithText("Hodnota musí být větší než 0.").assertCountEquals(0)

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertTrue(saveCalled)
        assertEquals("125500", savedOdometer)
    }
}
