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
class EditFuelRecordValidationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun submittingEmptyFormShowsRequiredErrorsAndBlocksSave() {
        var saveCalled = false

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    initialDate = "18.10.2026",
                    onSave = { _, _, _, _, _, _ -> saveCalled = true }
                )
            }
        }

        composeTestRule.onAllNodesWithText("Toto pole je povinné.").assertCountEquals(0)

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertFalse(saveCalled)
        composeTestRule.onAllNodesWithText("Toto pole je povinné.").assertCountEquals(3)
    }

    @Test
    fun enteringNegativeOrZeroValueShowsWarningWithoutWipingOtherFieldsAndBlocksSave() {
        var saveCalled = false

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    onSave = { _, _, _, _, _, _ -> saveCalled = true }
                )
            }
        }

        val textFields = composeTestRule.onAllNodes(hasSetTextAction())

        // Negative liters
        textFields[0].performTextReplacement("-5")
        composeTestRule.onNodeWithText("Hodnota musí být větší než 0.").assertIsDisplayed()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertFalse(saveCalled)
        composeTestRule.onAllNodesWithText("Toto pole je povinné.").assertCountEquals(0)

        // Restore valid liters, then enter zero total price
        textFields[0].performTextReplacement("42,5")
        textFields[1].performTextReplacement("0")
        composeTestRule.onNodeWithText("Hodnota musí být větší než 0.").assertIsDisplayed()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertFalse(saveCalled)

        // Restore valid total price, then enter negative unit price
        textFields[1].performTextReplacement("1520")
        textFields[2].performTextReplacement("-1")
        composeTestRule.onNodeWithText("Hodnota musí být větší než 0.").assertIsDisplayed()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertFalse(saveCalled)
    }

    @Test
    fun enteringNonNumericValueShowsFormatWarningAndBlocksSave() {
        var saveCalled = false

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    onSave = { _, _, _, _, _, _ -> saveCalled = true }
                )
            }
        }

        composeTestRule.onAllNodes(hasSetTextAction())[0].performTextReplacement("abc")
        composeTestRule.onNodeWithText("Zadej platné číslo.").assertIsDisplayed()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertFalse(saveCalled)
    }

    @Test
    fun fixingInvalidValueClearsWarningAndAllowsSave() {
        var saveCalled = false
        var savedPrice: String? = null

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    onSave = { _, _, price, _, _, _ ->
                        saveCalled = true
                        savedPrice = price
                    }
                )
            }
        }

        val totalPriceField = composeTestRule.onAllNodes(hasSetTextAction())[1]
        totalPriceField.performTextReplacement("-100")
        composeTestRule.onNodeWithText("Hodnota musí být větší než 0.").assertIsDisplayed()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()
        assertFalse(saveCalled)

        totalPriceField.performTextReplacement("1600")
        composeTestRule.onAllNodesWithText("Hodnota musí být větší než 0.").assertCountEquals(0)

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertTrue(saveCalled)
        assertEquals("1600", savedPrice)
    }
}
