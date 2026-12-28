package com.example

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.components.CollapsibleInstrumentPanel
import com.example.ui.components.LabBottomBar
import com.example.ui.components.LabTab
import com.example.ui.theme.SonicManifoldTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NavigationAndPanelUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun bottomDockCollapsesExpandsAndSwitchesTabs() {
        var selectedTab = LabTab.SPECTRUM
        composeTestRule.setContent {
            SonicManifoldTheme {
                var expanded by remember { mutableStateOf(true) }
                var tab by remember { mutableStateOf(LabTab.SPECTRUM) }
                LabBottomBar(
                    currentTab = tab,
                    isRecording = false,
                    isExpanded = expanded,
                    onToggleExpanded = { expanded = !expanded },
                    onSetExpanded = { expanded = it },
                    onSelect = {
                        tab = it
                        selectedTab = it
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Switch to MANIFOLD tab
        composeTestRule.onNodeWithTag("nav_manifold").performClick()
        composeTestRule.waitForIdle()
        assertEquals(LabTab.MANIFOLD, selectedTab)

        // Collapse dock into compact pill handle
        composeTestRule.onNodeWithTag("nav_collapse_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_expand_button").assertIsDisplayed()

        // Expand dock back
        composeTestRule.onNodeWithTag("nav_expand_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_spectrum").assertIsDisplayed()
    }

    @Test
    fun collapsibleInstrumentPanelTogglesContentVisibility() {
        composeTestRule.setContent {
            SonicManifoldTheme {
                CollapsibleInstrumentPanel(
                    title = "Processing Engine",
                    subtitle = "1024 pt",
                    initiallyExpanded = false,
                    testTag = "test_panel_toggle"
                ) {
                    Text("PANEL_INNER_CONTENT")
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PANEL_INNER_CONTENT").assertDoesNotExist()

        composeTestRule.onNodeWithTag("test_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PANEL_INNER_CONTENT").assertIsDisplayed()

        composeTestRule.onNodeWithTag("test_panel_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PANEL_INNER_CONTENT").assertDoesNotExist()
    }
}
