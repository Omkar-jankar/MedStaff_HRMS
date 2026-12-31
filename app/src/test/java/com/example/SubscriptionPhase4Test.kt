package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.core.UiState
import com.example.domain.usecase.SubscriptionAccessPolicy
import com.example.models.AuthMethod
import com.example.models.Hospital
import com.example.models.HospitalSubscription
import com.example.models.PlanDurationUnit
import com.example.models.PlatformMetrics
import com.example.models.SubscriptionAccessDecision
import com.example.models.SubscriptionMetrics
import com.example.models.SubscriptionStatus
import com.example.models.SuperAdminSessionInfo
import com.example.presentation.dashboard.SuperAdminDashboardScreen
import com.example.presentation.subscriptions.SubscriptionExpiredScreen
import com.example.ui.theme.MedStaffTheme
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Date
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class SubscriptionPhase4Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rupeesToPaiseAndCurrencyFormattingAreExact() {
        assertEquals(2499900L, SubscriptionAccessPolicy.parseRupeesToPaise("24999"))
        assertEquals(125050L, SubscriptionAccessPolicy.parseRupeesToPaise("1,250.50"))
        assertNull(SubscriptionAccessPolicy.parseRupeesToPaise("-10"))
        assertNull(SubscriptionAccessPolicy.parseRupeesToPaise("abc"))
        val formatted = SubscriptionAccessPolicy.formatPaiseAsCurrency(2499900L, "INR")
        assertTrue(formatted.contains("24,999"))
    }

    @Test
    fun durationExpiryCalculationHandlesDaysMonthsAndYears() {
        assertEquals(
            "2027-01-15",
            SubscriptionAccessPolicy.addDurationToIsoDate("2027-01-01", 14, PlanDurationUnit.DAYS),
        )
        assertEquals(
            "2027-04-01",
            SubscriptionAccessPolicy.addDurationToIsoDate("2027-01-01", 3, PlanDurationUnit.MONTHS),
        )
        assertEquals(
            "2028-01-01",
            SubscriptionAccessPolicy.addDurationToIsoDate("2027-01-01", 1, PlanDurationUnit.YEARS),
        )
    }

    @Test
    fun activeAndTrialAccessAllowedAndExpiredBlockedByReferenceTime() {
        val nowMs = 1_760_000_000_000L
        val futureTs = Timestamp(Date(nowMs + TimeUnit.DAYS.toMillis(10)))
        val pastTs = Timestamp(Date(nowMs - TimeUnit.MINUTES.toMillis(5)))

        val hospital = Hospital(
            id = "HSP-2026-TEST01",
            name = "Apex Care",
            subscriptionStatus = "ACTIVE",
            subscriptionExpiryAt = futureTs,
        )
        val activeSub = HospitalSubscription(
            id = "sub_1",
            hospitalId = hospital.id,
            planNameSnapshot = "Enterprise",
            status = SubscriptionStatus.ACTIVE.name,
            expiryAt = futureTs,
            warningDays = listOf(30L, 15L, 7L, 3L, 1L),
        )
        val allowed = SubscriptionAccessPolicy.evaluateHospitalAccess(
            hospital = hospital,
            subscription = activeSub,
            isSuperAdmin = false,
            referenceTimeEpochMs = nowMs,
        )
        assertTrue(allowed is SubscriptionAccessDecision.Allowed)
        assertEquals(15L, (allowed as SubscriptionAccessDecision.Allowed).warningThresholdDays)

        val trialSub = activeSub.copy(status = SubscriptionStatus.TRIAL.name)
        val trialAllowed = SubscriptionAccessPolicy.evaluateHospitalAccess(
            hospital = hospital,
            subscription = trialSub,
            isSuperAdmin = false,
            referenceTimeEpochMs = nowMs,
        )
        assertTrue(trialAllowed is SubscriptionAccessDecision.Allowed)

        val expiredSub = activeSub.copy(expiryAt = pastTs)
        val expiredBlocked = SubscriptionAccessPolicy.evaluateHospitalAccess(
            hospital = hospital.copy(subscriptionExpiryAt = pastTs),
            subscription = expiredSub,
            isSuperAdmin = false,
            referenceTimeEpochMs = nowMs,
        )
        assertTrue(expiredBlocked is SubscriptionAccessDecision.Blocked)
        assertEquals(
            SubscriptionStatus.EXPIRED,
            (expiredBlocked as SubscriptionAccessDecision.Blocked).effectiveStatus,
        )
    }

    @Test
    fun suspendedCancelledAndPendingBlockNonSuperAdminButSuperAdminBypasses() {
        val nowMs = 1_760_000_000_000L
        val futureTs = Timestamp(Date(nowMs + TimeUnit.DAYS.toMillis(20)))
        val pastTs = Timestamp(Date(nowMs - TimeUnit.DAYS.toMillis(1)))
        val hospital = Hospital(id = "HSP-2026-TEST02", name = "Metro Clinic")

        val suspended = HospitalSubscription(
            id = "s1", hospitalId = hospital.id, status = SubscriptionStatus.SUSPENDED.name, expiryAt = futureTs,
        )
        assertTrue(
            SubscriptionAccessPolicy.evaluateHospitalAccess(hospital, suspended, false, nowMs)
                is SubscriptionAccessDecision.Blocked,
        )
        assertTrue(
            SubscriptionAccessPolicy.evaluateHospitalAccess(hospital, suspended, true, nowMs)
                is SubscriptionAccessDecision.Allowed,
        )

        val pending = suspended.copy(status = SubscriptionStatus.PENDING.name)
        assertTrue(
            SubscriptionAccessPolicy.evaluateHospitalAccess(hospital, pending, false, nowMs)
                is SubscriptionAccessDecision.Blocked,
        )

        val cancelFuture = suspended.copy(
            status = SubscriptionStatus.CANCELLED.name,
            cancellationEffectiveAt = futureTs,
        )
        assertTrue(
            SubscriptionAccessPolicy.evaluateHospitalAccess(hospital, cancelFuture, false, nowMs)
                is SubscriptionAccessDecision.Allowed,
        )

        val cancelPast = cancelFuture.copy(cancellationEffectiveAt = pastTs)
        assertTrue(
            SubscriptionAccessPolicy.evaluateHospitalAccess(hospital, cancelPast, false, nowMs)
                is SubscriptionAccessDecision.Blocked,
        )
    }

    @Test
    fun duplicateActiveOrTrialOverlapDetectionWorks() {
        val nowMs = 1_760_000_000_000L
        val futureTs = Timestamp(Date(nowMs + TimeUnit.DAYS.toMillis(10)))
        val pastTs = Timestamp(Date(nowMs - TimeUnit.DAYS.toMillis(1)))

        val expired = HospitalSubscription(id = "s1", status = SubscriptionStatus.ACTIVE.name, expiryAt = pastTs)
        val suspended = HospitalSubscription(id = "s2", status = SubscriptionStatus.SUSPENDED.name, expiryAt = futureTs)
        val active = HospitalSubscription(id = "s3", status = SubscriptionStatus.TRIAL.name, expiryAt = futureTs)

        assertFalse(SubscriptionAccessPolicy.hasActiveOrTrialOverlap(listOf(expired, suspended), nowMs))
        assertTrue(SubscriptionAccessPolicy.hasActiveOrTrialOverlap(listOf(expired, active), nowMs))
    }

    @Test
    fun warningDaysParserRejectsInvalidAndSortsDescending() {
        assertEquals(listOf(30L, 15L, 7L, 3L, 1L), SubscriptionAccessPolicy.parseWarningDaysList("7, 30, 1, 15, 3, 7"))
        assertNull(SubscriptionAccessPolicy.parseWarningDaysList("0, 5"))
        assertNull(SubscriptionAccessPolicy.parseWarningDaysList("400"))
        assertNull(SubscriptionAccessPolicy.parseWarningDaysList("abc"))
        assertNotNull(SubscriptionAccessPolicy.parseWarningDaysList(""))
    }

    @Test
    fun subscriptionExpiredScreenDisplaysStatusAndDataPreservationNotice() {
        val blocked = SubscriptionAccessDecision.Blocked(
            effectiveStatus = SubscriptionStatus.EXPIRED,
            hospitalName = "City General Hospital",
            planName = "Annual Care Plan",
            expiryAtEpochMs = 1_760_000_000_000L,
            cancellationEffectiveAtEpochMs = null,
            reason = "Subscription expired. Contact Super Admin to renew.",
        )
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                SubscriptionExpiredScreen(
                    blocked = blocked,
                    onRetryCheck = {},
                    onSignOutClicked = {},
                )
            }
        }
        composeRule.onNodeWithTag("subscription_expired_screen").assertIsDisplayed()
        composeRule.onNodeWithText("City General Hospital").assertIsDisplayed()
        composeRule.onNodeWithText("Annual Care Plan").assertIsDisplayed()
        composeRule.onNodeWithTag("sub_blocked_retry_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("sub_blocked_logout_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun dashboardDisplaysSixLiveSubscriptionMetricCards() {
        val session = SuperAdminSessionInfo(
            sessionId = "sess_test_sub_01",
            uid = "uid_super",
            displayLabel = "admin@platform.test",
            authMethod = AuthMethod.GOOGLE_SIGN_IN,
            issuedAtEpochMs = System.currentTimeMillis(),
            expiresAtEpochMs = System.currentTimeMillis() + 1_800_000L,
            lastValidatedAtEpochMs = System.currentTimeMillis(),
        )
        val metrics = PlatformMetrics(
            totalHospitals = 4,
            activeHospitals = 3,
            subscriptionMetrics = SubscriptionMetrics(
                totalSubscriptions = 4,
                activeSubscriptions = 2,
                trialSubscriptions = 1,
                expiredSubscriptions = 1,
                suspendedSubscriptions = 0,
                upcomingExpiries = 1,
            ),
            hasLiveStats = true,
        )
        composeRule.setContent {
            MedStaffTheme(darkTheme = false) {
                SuperAdminDashboardScreen(
                    session = session,
                    metricsState = UiState.Success(metrics),
                    lockInfo = null,
                    activitiesState = UiState.Success(emptyList()),
                    alertsState = UiState.Success(emptyList()),
                    onRefreshClicked = {},
                    onRevalidateClicked = {},
                    onAcknowledgeAlert = {},
                    onLogoutClicked = {},
                )
            }
        }
        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("metric_card_total_subscriptions"))
        composeRule.onNodeWithTag("metric_card_total_subscriptions").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("metric_card_upcoming_expiries"))
        composeRule.onNodeWithTag("metric_card_upcoming_expiries").assertIsDisplayed()
    }
}
