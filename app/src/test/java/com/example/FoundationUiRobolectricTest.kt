package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.core.UiState
import com.example.models.CheckState
import com.example.models.FoundationSnapshot
import com.example.models.SupportedLanguage
import com.example.presentation.foundation.OverviewScreen
import com.example.presentation.schema.SchemaScreen
import com.example.presentation.security.SecurityScreen
import com.example.presentation.settings.SettingsScreen
import com.example.repositories.SchemaRegistryRepository
import com.example.services.SyncReadinessState
import com.example.ui.theme.MedStaffTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FoundationUiRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun overviewScreenDisplaysVerifiedFoundationStatus() {
        var verifyClicks = 0
        val snapshot = FoundationSnapshot(
            firebaseInitialized = true,
            firebaseProjectId = "test-project",
            firestoreDatabaseId = "ai-studio-android-test-db",
            firestoreConnectedState = CheckState.VERIFIED,
            firestoreStatusMessage = "Reachable — zero-trust deny rules active",
            offlinePersistenceEnabled = true,
            offlineCacheSizeBytes = 100L * 1024L * 1024L,
            authSdkPrepared = true,
            fcmSdkPrepared = true,
            isOnline = true,
            pendingSyncOperations = 0,
            activeHospitalCountNote = "Phase 1",
            lastCheckedLabel = "24 Dec 2026, 10:00",
        )

        composeTestRule.setContent {
            MedStaffTheme {
                OverviewScreen(
                    foundationState = UiState.Success(snapshot),
                    syncReadiness = SyncReadinessState(isOnline = true, pendingOperations = 0),
                    isRefreshing = false,
                    onVerifyClicked = { verifyClicks++ },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Multi-Hospital Architecture Ready").assertIsDisplayed()
        composeTestRule.onNodeWithTag("verify_connection_button").performClick()
        assertEquals(1, verifyClicks)
    }

    @Test
    fun schemaScreenFiltersOfflineSafeCollections() {
        val collections = SchemaRegistryRepository().getAllCollections()
        var filterState = false

        composeTestRule.setContent {
            MedStaffTheme {
                SchemaScreen(
                    collections = collections,
                    showIdempotentOnly = filterState,
                    onFilterChanged = { filterState = it },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("hospitals").assertIsDisplayed()
        composeTestRule.onNodeWithTag("schema_filter_idempotent").performClick()
        assertEquals(true, filterState)
    }

    @Test
    fun securityScreenDisplaysPhase1Controls() {
        composeTestRule.setContent {
            MedStaffTheme { SecurityScreen() }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Default-Deny Catch-All").assertIsDisplayed()
    }

    @Test
    fun settingsScreenSwitchesLanguageToMarathi() {
        var chosen = SupportedLanguage.ENGLISH
        composeTestRule.setContent {
            MedStaffTheme {
                SettingsScreen(
                    selectedLanguage = chosen,
                    onLanguageSelected = { chosen = it },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lang_option_mr").performClick()
        assertEquals(SupportedLanguage.MARATHI, chosen)
    }
}
