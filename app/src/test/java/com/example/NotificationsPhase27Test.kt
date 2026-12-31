package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedAnnouncementEntity
import com.example.data.local.CachedNotificationEntity
import com.example.data.local.MedStaffLocalDatabase
import com.example.models.AnnouncementAudience
import com.example.models.AnnouncementAudienceFilter
import com.example.models.AnnouncementFormInput
import com.example.models.AnnouncementPriority
import com.example.models.AnnouncementStatus
import com.example.models.AnnouncementValidationResult
import com.example.models.AnnouncementValidator
import com.example.models.HospitalAnnouncement
import com.example.models.HrPermissions
import com.example.models.NotificationCallerAccess
import com.example.models.NotificationCenterCategory
import com.example.models.NotificationConstants
import com.example.models.NotificationDeduplicationHelper
import com.example.models.NotificationSortOrder
import com.example.models.UnifiedNotificationItem
import com.example.models.UserRole
import com.example.presentation.notifications.AdminAnnouncementTab
import com.example.presentation.notifications.AdminAnnouncementsScreen
import com.example.presentation.notifications.AdminAnnouncementsUiState
import com.example.presentation.notifications.EmployeeNotificationCenterContent
import com.example.presentation.notifications.EmployeeNotificationCenterState
import com.example.repositories.FirebaseNotificationCenterRepository
import com.example.ui.theme.MedStaffTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class NotificationsPhase27Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun validator_checksTitleBodyAudienceAndExpiry() {
        val today = "2026-05-10"
        assertTrue(
            AnnouncementValidator.validate(AnnouncementFormInput(title = "Hi", body = "Valid body message"), today)
                is AnnouncementValidationResult.Invalid,
        )
        assertTrue(
            AnnouncementValidator.validate(AnnouncementFormInput(title = "Valid Title", body = "Bad"), today)
                is AnnouncementValidationResult.Invalid,
        )
        assertTrue(
            AnnouncementValidator.validate(
                AnnouncementFormInput(
                    title = "Dept Notice",
                    body = "Department meeting at 9 AM.",
                    audience = AnnouncementAudience.DEPARTMENT,
                    targetDepartmentId = "",
                ),
                today,
            ) is AnnouncementValidationResult.Invalid,
        )
        assertTrue(
            AnnouncementValidator.validate(
                AnnouncementFormInput(
                    title = "Selected Notice",
                    body = "Please complete your badge renewal.",
                    audience = AnnouncementAudience.SELECTED_EMPLOYEES,
                ),
                today,
            ) is AnnouncementValidationResult.Invalid,
        )
        assertTrue(
            AnnouncementValidator.validate(
                AnnouncementFormInput(
                    title = "Bad Expiry",
                    body = "Invalid date format check.",
                    expiryDateIso = "10/05/2026",
                ),
                today,
            ) is AnnouncementValidationResult.Invalid,
        )
        assertTrue(
            AnnouncementValidator.validate(
                AnnouncementFormInput(
                    title = "Past Expiry",
                    body = "Already expired announcement.",
                    expiryDateIso = "2026-05-09",
                ),
                today,
            ) is AnnouncementValidationResult.Invalid,
        )
        assertEquals(
            AnnouncementValidationResult.Valid,
            AnnouncementValidator.validate(
                AnnouncementFormInput(
                    title = "Annual Fire Safety Drill",
                    body = "All staff assemble at Gate B at 10:00 AM.",
                    category = NotificationCenterCategory.IMPORTANT_HR_NOTICE,
                    priority = AnnouncementPriority.URGENT,
                    audience = AnnouncementAudience.DEPARTMENT,
                    targetDepartmentId = "dept_icu",
                    targetDepartmentName = "ICU",
                    expiryDateIso = "2026-05-20",
                ),
                today,
            ),
        )
    }

    @Test
    fun accessControl_reusesExistingPermissionsAndPreventsPublishedDelete() {
        val defaultPerms = HrPermissions()
        assertFalse(defaultPerms.announcementsMgmt)
        assertFalse(defaultPerms.employeeAnnouncementMgmt)

        val admin = NotificationCallerAccess(uid = "a1", hospitalId = "h1", role = UserRole.HOSPITAL_ADMIN)
        val hrWithAnn = NotificationCallerAccess(
            uid = "hr1",
            hospitalId = "h1",
            role = UserRole.HR_MANAGER,
            hrPermissions = HrPermissions(announcementsMgmt = true),
            hrAccountActive = true,
        )
        val hrWithEssAnn = NotificationCallerAccess(
            uid = "hr2",
            hospitalId = "h1",
            role = UserRole.HR_MANAGER,
            hrPermissions = HrPermissions(employeeAnnouncementMgmt = true),
            hrAccountActive = true,
        )
        val hrInactive = hrWithAnn.copy(hrAccountActive = false)
        val hrZero = NotificationCallerAccess(
            uid = "hr3",
            hospitalId = "h1",
            role = UserRole.HR_MANAGER,
            hrPermissions = HrPermissions(),
            hrAccountActive = true,
        )
        val emp = NotificationCallerAccess(uid = "e1", hospitalId = "h1", role = UserRole.EMPLOYEE, employeeId = "emp1", departmentId = "d1")

        assertTrue(admin.canManageAnnouncements)
        assertTrue(hrWithAnn.canManageAnnouncements)
        assertTrue(hrWithEssAnn.canManageAnnouncements)
        assertFalse(hrInactive.canManageAnnouncements)
        assertFalse(hrZero.canManageAnnouncements)
        assertFalse(emp.canManageAnnouncements)

        // Archive-first rule: published announcements cannot be deleted directly by any role
        assertFalse(admin.canDeletePublishedAnnouncements)
        assertFalse(hrWithAnn.canDeletePublishedAnnouncements)
        assertTrue(admin.canDeleteDraftOrArchived)
        assertTrue(hrWithAnn.canDeleteDraftOrArchived)
        assertFalse(emp.canDeleteDraftOrArchived)
    }

    @Test
    fun audienceFilter_enforcesTenantStatusExpiryAndTarget() {
        val today = "2026-05-10"
        val empIcu = NotificationCallerAccess(
            uid = "u_icu",
            hospitalId = "h1",
            role = UserRole.EMPLOYEE,
            employeeId = "emp_icu",
            departmentId = "dept_icu",
        )
        val empWard = NotificationCallerAccess(
            uid = "u_ward",
            hospitalId = "h1",
            role = UserRole.EMPLOYEE,
            employeeId = "emp_ward",
            departmentId = "dept_ward",
        )
        val hrNoPerm = NotificationCallerAccess(
            uid = "u_hr",
            hospitalId = "h1",
            role = UserRole.HR_MANAGER,
            hrAccountActive = true,
        )
        val otherTenant = empIcu.copy(hospitalId = "h2")

        val allPub = HospitalAnnouncement(id = "1", hospitalId = "h1", status = "PUBLISHED", active = true, targetAudience = "ALL_EMPLOYEES")
        val draft = allPub.copy(id = "2", status = "DRAFT", active = false)
        val expired = allPub.copy(id = "3", expiryDateIso = "2026-05-01")
        val deptOnly = allPub.copy(id = "4", targetAudience = "DEPARTMENT", targetDepartmentId = "dept_icu")
        val selected = allPub.copy(id = "5", targetAudience = "SELECTED_EMPLOYEES", targetEmployeeIds = listOf("emp_ward"))
        val adminHrOnly = allPub.copy(id = "6", targetAudience = "ADMIN_HR_ONLY")

        assertTrue(AnnouncementAudienceFilter.isVisibleToCaller(allPub, empIcu, today))
        assertFalse(AnnouncementAudienceFilter.isVisibleToCaller(allPub, otherTenant, today))
        assertFalse(AnnouncementAudienceFilter.isVisibleToCaller(draft, empIcu, today))
        assertFalse(AnnouncementAudienceFilter.isVisibleToCaller(expired, empIcu, today))

        assertTrue(AnnouncementAudienceFilter.isVisibleToCaller(deptOnly, empIcu, today))
        assertFalse(AnnouncementAudienceFilter.isVisibleToCaller(deptOnly, empWard, today))

        assertTrue(AnnouncementAudienceFilter.isVisibleToCaller(selected, empWard, today))
        assertFalse(AnnouncementAudienceFilter.isVisibleToCaller(selected, empIcu, today))

        assertFalse(AnnouncementAudienceFilter.isVisibleToCaller(adminHrOnly, empIcu, today))
        assertTrue(AnnouncementAudienceFilter.isVisibleToCaller(adminHrOnly, hrNoPerm, today))
    }

    @Test
    fun deduplicationAndSorting_areStableAndMonotonic() {
        val id1 = NotificationDeduplicationHelper.buildStableNotificationId("Leave Approved", "LV-101", "User 1")
        val id2 = NotificationDeduplicationHelper.buildStableNotificationId("leave approved", "lv_101", "user_1")
        assertEquals(id1, id2)

        val merged = NotificationDeduplicationHelper.deduplicateAndMerge(
            listOf(
                UnifiedNotificationItem("a", "a", "Older Title", "Body", NotificationCenterCategory.LEAVE_STATUS, AnnouncementPriority.NORMAL, isAnnouncement = false, read = true, createdAtEpochMs = 100L),
                UnifiedNotificationItem("a", "a", "Newer Title", "Body", NotificationCenterCategory.LEAVE_STATUS, AnnouncementPriority.NORMAL, isAnnouncement = false, read = false, createdAtEpochMs = 200L),
                UnifiedNotificationItem("b", "b", "Urgent Notice", "Act now", NotificationCenterCategory.IMPORTANT_HR_NOTICE, AnnouncementPriority.URGENT, isAnnouncement = true, read = false, createdAtEpochMs = 150L),
            ),
        )
        assertEquals(2, merged.size)
        val mergedA = merged.first { it.id == "a" }
        assertTrue(mergedA.read) // monotonic: read=true wins over remote read=false
        assertEquals(200L, mergedA.createdAtEpochMs)

        val byPriority = NotificationDeduplicationHelper.filterAndSort(merged, NotificationCenterCategory.ALL, unreadOnly = false, sortOrder = NotificationSortOrder.PRIORITY_FIRST)
        assertEquals("b", byPriority.first().id)

        val unreadOnly = NotificationDeduplicationHelper.filterAndSort(merged, NotificationCenterCategory.ALL, unreadOnly = true, sortOrder = NotificationSortOrder.NEWEST_FIRST)
        assertEquals(listOf("b"), unreadOnly.map { it.id })

        val oldest = NotificationDeduplicationHelper.filterAndSort(merged, NotificationCenterCategory.ALL, unreadOnly = false, sortOrder = NotificationSortOrder.OLDEST_FIRST)
        assertEquals("b", oldest.first().id)
    }

    @Test
    fun announcementJsonCodec_roundTripsFields() {
        val orig = HospitalAnnouncement(
            id = "ann_99",
            hospitalId = "h1",
            title = "ICU Shift Update",
            body = "Night roster starts at 8 PM.",
            category = "ATTENDANCE",
            priority = "URGENT",
            targetAudience = "DEPARTMENT",
            targetDepartmentId = "dept_icu",
            targetDepartmentName = "ICU",
            targetEmployeeIds = listOf("e1", "e2"),
            targetUserIds = listOf("u1", "u2"),
            publishAtEpochMs = 123456L,
            expiryDateIso = "2026-12-31",
            status = "PUBLISHED",
            active = true,
            createdByUid = "admin1",
            createdByLabel = "Hospital Admin",
            readCount = 4,
        )
        val json = FirebaseNotificationCenterRepository.encodeAnnouncement(orig)
        val decoded = FirebaseNotificationCenterRepository.decodeAnnouncement(json)
        assertNotNull(decoded)
        assertEquals(orig.id, decoded!!.id)
        assertEquals(orig.title, decoded.title)
        assertEquals(orig.priority, decoded.priority)
        assertEquals(orig.targetDepartmentId, decoded.targetDepartmentId)
        assertEquals(orig.targetEmployeeIds, decoded.targetEmployeeIds)
        assertEquals(orig.expiryDateIso, decoded.expiryDateIso)
        assertEquals(orig.status, decoded.status)
    }

    @Test
    fun roomV5NotificationCache_persistsReadsAndAnnouncements() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, MedStaffLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.notificationCenterDao()
            dao.upsertNotifications(
                listOf(
                    CachedNotificationEntity(
                        cacheKey = "h1::u1::n1",
                        hospitalId = "h1",
                        userId = "u1",
                        notificationId = "n1",
                        title = "Leave Approved",
                        body = "Your CL is approved",
                        category = "LEAVE",
                        priority = "NORMAL",
                        isAnnouncement = false,
                        isRead = false,
                        pendingReadSync = false,
                        expiryDateIso = "",
                        targetDepartmentName = "",
                        createdAtEpochMs = 5000L,
                        updatedAtEpochMs = 5000L,
                    ),
                ),
            )
            dao.markRead("h1::u1::n1", pendingSync = true, nowMs = 6000L)
            assertEquals(1, dao.getPendingReadSync("h1", "u1").size)
            dao.clearPendingReadSync("h1::u1::n1", nowMs = 7000L)
            assertTrue(dao.getPendingReadSync("h1", "u1").isEmpty())
            assertTrue(dao.getNotification("h1::u1::n1")!!.isRead)

            dao.upsertAnnouncements(
                listOf(
                    CachedAnnouncementEntity(
                        cacheKey = "h1::ann_1",
                        hospitalId = "h1",
                        announcementId = "ann_1",
                        payloadJson = "{}",
                        status = "DRAFT",
                        updatedAtEpochMs = 5000L,
                    ),
                ),
            )
            assertEquals(1, dao.getAnnouncements("h1").size)
            dao.deleteAnnouncement("h1::ann_1")
            assertTrue(dao.getAnnouncements("h1").isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun adminAnnouncementsScreen_rendersTabsBannersAndDraftDeleteConfirm() {
        val draft = HospitalAnnouncement(
            id = "d1",
            hospitalId = "h1",
            title = "Draft Policy",
            body = "Review before publishing.",
            status = "DRAFT",
            active = false,
            priority = "IMPORTANT",
            targetAudience = "ALL_EMPLOYEES",
        )
        var deletedId: String? = null
        val access = NotificationCallerAccess(uid = "a1", hospitalId = "h1", role = UserRole.HOSPITAL_ADMIN)

        composeRule.setContent {
            MedStaffTheme {
                AdminAnnouncementsScreen(
                    state = AdminAnnouncementsUiState(
                        loading = false,
                        isOffline = true,
                        announcements = listOf(draft),
                        selectedTab = AdminAnnouncementTab.DRAFTS,
                    ),
                    access = access,
                    onBack = {},
                    onOpenEssAdmin = {},
                    onRefresh = {},
                    onLoadMore = {},
                    onSelectTab = {},
                    onOpenCreate = {},
                    onOpenEdit = {},
                    onCloseEditor = {},
                    onSave = {},
                    onChangeStatus = { _, _ -> },
                    onDelete = { deletedId = it.id },
                    onOpenReadReceipts = {},
                    onCloseReadReceipts = {},
                    onDismissError = {},
                    onDismissMessage = {},
                )
            }
        }

        composeRule.onNodeWithTag("admin_announcements_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("ntf_create_fab").assertIsDisplayed()
        composeRule.onNodeWithTag("ntf_tab_published").assertIsDisplayed()
        composeRule.onNodeWithTag("ntf_tab_drafts").assertIsDisplayed()
        composeRule.onNodeWithTag("ntf_tab_archived").assertIsDisplayed()
        composeRule.onNodeWithTag("ntf_card_d1").assertIsDisplayed()
        composeRule.onNodeWithText("Draft Policy").assertIsDisplayed()
        assertEquals("NOT_CONFIGURED", NotificationConstants.PUSH_BACKEND_STATUS)

        composeRule.onNodeWithTag("ntf_del_d1").performClick()
        composeRule.onNodeWithTag("ntf_confirm_delete_btn").performClick()
        assertEquals("d1", deletedId)
    }

    @Test
    fun employeeNotificationCenter_showsUnreadFiltersOfflineAndMarkAllRead() {
        var markAllCalled = false
        val item = UnifiedNotificationItem(
            id = "ann_1",
            sourceId = "1",
            title = "Mandatory Safety Briefing",
            body = "All staff please attend at 11 AM.",
            category = NotificationCenterCategory.IMPORTANT_HR_NOTICE,
            priority = AnnouncementPriority.URGENT,
            isAnnouncement = true,
            read = false,
            createdAtEpochMs = 1_700_000_000_000L,
        )

        composeRule.setContent {
            MedStaffTheme {
                EmployeeNotificationCenterContent(
                    state = EmployeeNotificationCenterState(
                        loading = false,
                        isOffline = true,
                        items = listOf(item),
                    ),
                    onRefresh = {},
                    onSelectCategory = {},
                    onSetUnreadOnly = {},
                    onSelectSortOrder = {},
                    onMarkRead = {},
                    onMarkAllRead = { markAllCalled = true },
                    onNavigateModule = {},
                )
            }
        }

        composeRule.onNodeWithTag("ess_notifications_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("ntf_unread_count_label").assertIsDisplayed()
        composeRule.onNodeWithTag("ntf_emp_offline_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("ntf_filter_unread_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("ntf_item_ann_1").assertIsDisplayed()
        composeRule.onNodeWithTag("ess_mark_all_read_btn").performClick()
        assertTrue(markAllCalled)
    }

    @Test
    fun marathiLocalization_containsPhase27Strings() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("mr"))
        }
        val mrCtx = base.createConfigurationContext(config)
        val enTitle = base.getString(R.string.ntf_admin_title)
        val mrTitle = mrCtx.getString(R.string.ntf_admin_title)
        assertTrue(enTitle.isNotBlank())
        assertTrue(mrTitle.isNotBlank())
        assertTrue(enTitle != mrTitle)
    }
}
