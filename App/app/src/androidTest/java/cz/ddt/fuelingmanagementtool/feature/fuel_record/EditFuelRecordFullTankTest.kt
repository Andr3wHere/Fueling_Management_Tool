package cz.ddt.fuelingmanagementtool.feature.fuel_record

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import cz.ddt.fuelingmanagementtool.ui.theme.FuelingManagementToolTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditFuelRecordFullTankTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun createMode_defaultsToFullTankCheckedAndSavesTrue() {
        var savedFullTank: Boolean? = null

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    onSave = { _, _, _, _, fullTank, _ -> savedFullTank = fullTank }
                )
            }
        }

        composeTestRule.onNodeWithText("Plné tankování")
            .performScrollTo()
            .assertIsOn()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertEquals(true, savedFullTank)
    }

    @Test
    fun createMode_uncheckingFullTankSavesFalse() {
        var savedFullTank: Boolean? = null

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    onSave = { _, _, _, _, fullTank, _ -> savedFullTank = fullTank }
                )
            }
        }

        composeTestRule.onNodeWithText("Plné tankování")
            .performScrollTo()
            .performClick()
            .assertIsOff()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertEquals(false, savedFullTank)
    }

    @Test
    fun editMode_initialFullTankFalseDisplaysUncheckedAndSavesFalse() {
        var savedFullTank: Boolean? = null

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    mode = FuelRecordFormMode.EDIT_EXISTING,
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    initialFullTank = false,
                    onSave = { _, _, _, _, fullTank, _ -> savedFullTank = fullTank }
                )
            }
        }

        composeTestRule.onNodeWithText("Plné tankování")
            .performScrollTo()
            .assertIsOff()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertEquals(false, savedFullTank)
    }

    @Test
    fun editMode_togglingFullTankFromFalseToTrueAndBackSavesUpdatedValue() {
        var savedFullTank: Boolean? = null

        composeTestRule.setContent {
            FuelingManagementToolTheme(dynamicColor = false) {
                EditFuelRecordScreen(
                    mode = FuelRecordFormMode.EDIT_EXISTING,
                    initialDate = "18.10.2026",
                    initialLiters = "42,5",
                    initialPrice = "1520",
                    initialFullTank = false,
                    onSave = { _, _, _, _, fullTank, _ -> savedFullTank = fullTank }
                )
            }
        }

        composeTestRule.onNodeWithText("Plné tankování")
            .performScrollTo()
            .performClick()
            .assertIsOn()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertEquals(true, savedFullTank)

        composeTestRule.onNodeWithText("Plné tankování")
            .performScrollTo()
            .performClick()
            .assertIsOff()

        composeTestRule.onNodeWithText("Uložit tankování")
            .performScrollTo()
            .performClick()

        assertEquals(false, savedFullTank)
    }
}
