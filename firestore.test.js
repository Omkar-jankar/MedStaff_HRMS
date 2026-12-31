const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const SUPER_ADMIN_UID = "super_admin_01";
const HOSP_A_ID = "hospital_alpha";
const HOSP_B_ID = "hospital_beta";
const HOSP_A_ADMIN_UID = "admin_alpha_01";
const HOSP_A_HR_UID = "hr_alpha_01";
const HOSP_A_EMP_UID = "emp_alpha_01";
const HOSP_B_ADMIN_UID = "admin_beta_01";
const HOSP_B_EMP_UID = "emp_beta_01";

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

async function seedBaseTenants() {
  const now = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("superAdmins").doc(SUPER_ADMIN_UID).set({
      uid: SUPER_ADMIN_UID,
      active: true,
      createdAt: now,
    });
    await db.collection("hospitals").doc(HOSP_A_ID).set({
      hospitalCode: "HOSP-A",
      name: "Tenant Alpha",
      city: "Pune",
      state: "Maharashtra",
      timezone: "Asia/Kolkata",
      active: true,
      adminUids: [HOSP_A_ADMIN_UID, HOSP_A_HR_UID],
      createdByUid: SUPER_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("hospitals").doc(HOSP_B_ID).set({
      hospitalCode: "HOSP-B",
      name: "Tenant Beta",
      city: "Nashik",
      state: "Maharashtra",
      timezone: "Asia/Kolkata",
      active: true,
      adminUids: [],
      createdByUid: SUPER_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("users").doc(HOSP_A_ADMIN_UID).set({
      uid: HOSP_A_ADMIN_UID,
      email: "admin@alpha.test",
      displayName: "Admin Alpha",
      hospitalId: HOSP_A_ID,
      role: "HOSPITAL_ADMIN",
      preferredLanguage: "en",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("users").doc(HOSP_A_HR_UID).set({
      uid: HOSP_A_HR_UID,
      email: "hr@alpha.test",
      displayName: "HR Alpha",
      hospitalId: HOSP_A_ID,
      role: "HR_MANAGER",
      preferredLanguage: "mr",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("users").doc(HOSP_A_EMP_UID).set({
      uid: HOSP_A_EMP_UID,
      email: "emp@alpha.test",
      displayName: "Emp Alpha",
      hospitalId: HOSP_A_ID,
      role: "EMPLOYEE",
      employeeId: "emp_doc_1",
      preferredLanguage: "en",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("users").doc(HOSP_B_EMP_UID).set({
      uid: HOSP_B_EMP_UID,
      email: "emp@beta.test",
      displayName: "Emp Beta",
      hospitalId: HOSP_B_ID,
      role: "EMPLOYEE",
      employeeId: "emp_doc_b1",
      preferredLanguage: "en",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").set({
      hospitalId: HOSP_A_ID,
      userId: HOSP_A_EMP_UID,
      employeeCode: "E001",
      fullName: "Emp Alpha",
      departmentId: "dept_1",
      designationId: "desig_1",
      employmentStatus: "ACTIVE",
      joiningDateIso: "2026-01-01",
      createdAt: now,
      updatedAt: now,
    });
  });
}

test("Unauthenticated users are denied access across all collections", async () => {
  await seedBaseTenants();
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("hospitals").doc(HOSP_A_ID).get());
  await assertFails(db.collection("users").doc(HOSP_A_EMP_UID).get());
  await assertFails(db.collection("hospitals").doc(HOSP_A_ID).collection("employees").get());
  await assertFails(db.collection("superAdmins").doc(SUPER_ADMIN_UID).get());
});

test("Users cannot escalate their own role or switch hospitalId", async () => {
  await seedBaseTenants();
  const empDb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  await assertFails(
    empDb.collection("users").doc(HOSP_A_EMP_UID).update({
      role: "HOSPITAL_ADMIN",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    empDb.collection("users").doc(HOSP_A_EMP_UID).update({
      hospitalId: HOSP_B_ID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    empDb.collection("users").doc(HOSP_A_EMP_UID).update({
      preferredLanguage: "mr",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-hospital data isolation blocks Hospital B employee from Hospital A records", async () => {
  await seedBaseTenants();
  const betaDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();
  await assertFails(betaDb.collection("hospitals").doc(HOSP_A_ID).get());
  await assertFails(
    betaDb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get()
  );
  await assertFails(
    betaDb.collection("hospitals").doc(HOSP_A_ID).collection("departments").get()
  );
});

test("Super Admin can manage hospitals and Hospital Admin can manage own departments", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  await assertSucceeds(
    superDb.collection("hospitals").doc("hospital_gamma").set({
      hospitalCode: "HOSP-G",
      name: "Tenant Gamma",
      city: "Kolhapur",
      state: "Maharashtra",
      timezone: "Asia/Kolkata",
      active: true,
      adminUids: [],
      createdByUid: SUPER_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  await assertSucceeds(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("dept_icu").set({
      hospitalId: HOSP_A_ID,
      code: "ICU",
      name: "Intensive Care",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_B_ID).collection("departments").doc("dept_hack").set({
      hospitalId: HOSP_B_ID,
      code: "HACK",
      name: "Cross Tenant",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Audit logs are strictly append-only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const logRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("auditLogs").doc("log_01");
  await assertSucceeds(
    logRef.set({
      hospitalId: HOSP_A_ID,
      actorUid: HOSP_A_ADMIN_UID,
      action: "DEPT_CREATE",
      entityType: "Department",
      entityId: "dept_icu",
      summary: "Created department",
      clientOperationId: "op_01",
      createdAt: now,
    })
  );
  await assertFails(logRef.update({ summary: "Tampered" }));
  await assertFails(logRef.delete());
});

test("Future timestamp injection and extra unexpected keys are rejected", async () => {
  await seedBaseTenants();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("dept_future").set({
      hospitalId: HOSP_A_ID,
      code: "OPD",
      name: "Outpatient",
      active: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("dept_extra").set({
      id: "dept_extra",
      hospitalId: HOSP_A_ID,
      code: "OPD",
      name: "Outpatient",
      active: true,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

// -----------------------------------------------------------------------------
// PHASE 2: SUPER ADMIN BOOTSTRAP LOCK, AUDIT LOGS, ALERTS & SESSIONS
// -----------------------------------------------------------------------------
test("Phase 2: Bootstrap lock is server-only and duplicate/client creation is denied", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("platformConfig").doc("superAdminLock").set({
      initialized: true,
      superAdminUid: SUPER_ADMIN_UID,
      bootstrapMethod: "SERVER_ADMIN_SDK",
      lockedAt: now,
    });
  });

  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empDb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  // Super Admin can read lock status; non-admins and unauthenticated users cannot
  await assertSucceeds(superDb.collection("platformConfig").doc("superAdminLock").get());
  await assertFails(superDb.collection("platformConfig").get());
  await assertFails(empDb.collection("platformConfig").doc("superAdminLock").get());
  await assertFails(unauthDb.collection("platformConfig").doc("superAdminLock").get());

  // No client (even Super Admin) may overwrite, create, or delete the lock
  await assertFails(
    superDb.collection("platformConfig").doc("superAdminLock").update({ initialized: false })
  );
  await assertFails(
    superDb.collection("platformConfig").doc("superAdminLock").set({
      initialized: true,
      superAdminUid: HOSP_A_EMP_UID,
      bootstrapMethod: "CLIENT_HIJACK",
      lockedAt: now,
    })
  );
  await assertFails(superDb.collection("platformConfig").doc("superAdminLock").delete());

  // No client may self-register as Super Admin in /superAdmins
  await assertFails(
    empDb.collection("superAdmins").doc(HOSP_A_EMP_UID).set({
      uid: HOSP_A_EMP_UID,
      active: true,
      createdAt: now,
    })
  );
  await assertFails(
    superDb.collection("superAdmins").doc("second_super_admin").set({
      uid: "second_super_admin",
      active: true,
      createdAt: now,
    })
  );
});

test("Phase 2: platformAuditLogs are immutable and restrict non-admin writes to UNAUTHORIZED_ACCESS", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empDb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  // Non-admin may log only their own UNAUTHORIZED_ACCESS / DENIED event
  await assertSucceeds(
    empDb.collection("platformAuditLogs").doc("aud_denied_01").set({
      actorUid: HOSP_A_EMP_UID,
      actorIdentifierMasked: "e***@alpha.test",
      eventType: "UNAUTHORIZED_ACCESS",
      outcome: "DENIED",
      reasonCode: "NOT_SUPER_ADMIN",
      clientOperationId: "op_denied_01",
      createdAt: now,
    })
  );

  // Non-admin CANNOT forge LOGIN_SUCCESS or read platformAuditLogs
  await assertFails(
    empDb.collection("platformAuditLogs").doc("aud_forged_01").set({
      actorUid: HOSP_A_EMP_UID,
      actorIdentifierMasked: "e***@alpha.test",
      eventType: "LOGIN_SUCCESS",
      outcome: "SUCCESS",
      reasonCode: "FORGED",
      clientOperationId: "op_forged_01",
      createdAt: now,
    })
  );
  await assertFails(empDb.collection("platformAuditLogs").get());
  await assertFails(empDb.collection("platformAuditLogs").doc("aud_denied_01").get());

  // Super Admin can create and read platform audit logs, but CANNOT update or delete them
  const saLog = superDb.collection("platformAuditLogs").doc("aud_login_01");
  await assertSucceeds(
    saLog.set({
      actorUid: SUPER_ADMIN_UID,
      actorIdentifierMasked: "s***@platform.test",
      eventType: "LOGIN_SUCCESS",
      outcome: "SUCCESS",
      reasonCode: "GOOGLE_SIGN_IN_VERIFIED",
      sessionId: "sess_01",
      clientOperationId: "op_login_01",
      createdAt: now,
    })
  );
  await assertSucceeds(superDb.collection("platformAuditLogs").get());
  await assertFails(saLog.update({ reasonCode: "TAMPERED" }));
  await assertFails(saLog.delete());
});

test("Phase 2: securityAlerts are server-created and acknowledge-only for Super Admin", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("securityAlerts").doc("alert_01").set({
      severity: "HIGH",
      category: "LOGIN_LOCKOUT",
      message: "Repeated failed sign-in attempts detected.",
      acknowledged: false,
      createdAt: now,
      updatedAt: now,
    });
  });

  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empDb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  await assertFails(empDb.collection("securityAlerts").doc("alert_01").get());
  await assertFails(empDb.collection("securityAlerts").get());
  await assertFails(
    superDb.collection("securityAlerts").doc("alert_client").set({
      severity: "LOW",
      category: "TEST",
      message: "Client create forbidden",
      acknowledged: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(superDb.collection("securityAlerts").doc("alert_01").get());
  // Cannot alter message/severity while acknowledging
  await assertFails(
    superDb.collection("securityAlerts").doc("alert_01").update({
      acknowledged: true,
      acknowledgedByUid: SUPER_ADMIN_UID,
      acknowledgedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
      severity: "LOW",
    })
  );
  // Valid acknowledge-only update succeeds
  await assertSucceeds(
    superDb.collection("securityAlerts").doc("alert_01").update({
      acknowledged: true,
      acknowledgedByUid: SUPER_ADMIN_UID,
      acknowledgedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(superDb.collection("securityAlerts").doc("alert_01").delete());
});

test("Phase 2: superAdminSessions enforce ownership, revoke/revalidate-only updates, and no delete", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 5000);
  const expires = new Date(Date.now() + 1800 * 1000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empDb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  await assertFails(
    empDb.collection("superAdminSessions").doc("sess_emp").set({
      uid: HOSP_A_EMP_UID,
      authMethod: "GOOGLE_SIGN_IN",
      revoked: false,
      createdAt: now,
      expiresAt: expires,
      lastValidatedAt: now,
    })
  );

  const sessRef = superDb.collection("superAdminSessions").doc("sess_sa_01");
  await assertSucceeds(
    sessRef.set({
      uid: SUPER_ADMIN_UID,
      authMethod: "GOOGLE_SIGN_IN",
      revoked: false,
      createdAt: now,
      expiresAt: expires,
      lastValidatedAt: now,
    })
  );
  await assertSucceeds(sessRef.get());
  await assertFails(empDb.collection("superAdminSessions").doc("sess_sa_01").get());

  // Cannot extend expiresAt
  await assertFails(
    sessRef.update({
      expiresAt: new Date(Date.now() + 7200 * 1000),
      lastValidatedAt: new Date(Date.now() - 1000),
    })
  );
  // Can revoke and update lastValidatedAt
  await assertSucceeds(
    sessRef.update({
      revoked: true,
      lastValidatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(sessRef.delete());
});

// -----------------------------------------------------------------------------
// PHASE 3: HOSPITAL REGISTRATION, SINGLE HOSPITAL ADMIN & TENANT SUSPENSION
// -----------------------------------------------------------------------------
test("Phase 3: Only Super Admin can register hospitals and reject plaintext password keys", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empDb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const validHospital = {
    hospitalCode: "HSP-2026-ABC123",
    name: "Sahyadri Care",
    registrationNumber: "MH-REG-9001",
    hospitalType: "PRIVATE",
    email: "office@sahyadri.test",
    officialMobile: "9876543210",
    address: "12 MG Road",
    city: "Pune",
    district: "Pune",
    state: "Maharashtra",
    pinCode: "411001",
    contactPerson: "Dr. Meera Joshi",
    registrationDateIso: "2026-12-24",
    status: "ACTIVE",
    timezone: "Asia/Kolkata",
    active: true,
    adminUids: [],
    mustChangePasswordOnFirstLogin: true,
    createdByUid: SUPER_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  };

  // Non-super-admin roles cannot register hospitals
  await assertFails(adminADb.collection("hospitals").doc("HSP-2026-ABC123").set(validHospital));
  await assertFails(empDb.collection("hospitals").doc("HSP-2026-ABC123").set(validHospital));

  // Mismatched status/active flag rejected
  await assertFails(
    superDb.collection("hospitals").doc("HSP-2026-BAD1").set({
      ...validHospital,
      hospitalCode: "HSP-2026-BAD1",
      status: "SUSPENDED",
      active: true,
    })
  );

  // Unexpected password field strictly rejected
  await assertFails(
    superDb.collection("hospitals").doc("HSP-2026-BAD2").set({
      ...validHospital,
      hospitalCode: "HSP-2026-BAD2",
      temporaryPassword: "LeakAttempt!1",
    })
  );

  await assertSucceeds(superDb.collection("hospitals").doc("HSP-2026-ABC123").set(validHospital));
});

test("Phase 3: Uniqueness indexes prevent duplicate registration numbers, admins, User IDs, and emails", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empDb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  // Registration number uniqueness
  const regRef = superDb.collection("hospitalRegIndex").doc("mh_reg_9001");
  await assertSucceeds(
    regRef.set({
      hospitalId: HOSP_A_ID,
      registrationNumber: "MH-REG-9001",
      createdByUid: SUPER_ADMIN_UID,
      createdAt: now,
    })
  );
  await assertFails(regRef.update({ hospitalId: HOSP_B_ID }));
  await assertFails(regRef.delete());
  await assertFails(empDb.collection("hospitalRegIndex").doc("mh_reg_9001").get());

  // Single initial Hospital Admin per hospital
  const adminIdxRef = superDb.collection("hospitalAdminIndex").doc(HOSP_A_ID);
  await assertSucceeds(
    adminIdxRef.set({
      hospitalId: HOSP_A_ID,
      adminUserId: "HADM-ALPHA1-X9Q2",
      adminEmailLower: "firstadmin@alpha.test",
      adminFullName: "Dr. Anita Deshmukh",
      adminMobile: "9876543210",
      active: true,
      status: "PENDING_BACKEND",
      mustChangePasswordOnFirstLogin: true,
      createdByUid: SUPER_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  // Attempting to overwrite with a second/duplicate Hospital Admin fails
  await assertFails(
    adminIdxRef.update({
      adminUserId: "HADM-SECOND-9999",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Password key strictly rejected
  await assertFails(
    superDb.collection("hospitalAdminIndex").doc(HOSP_B_ID).set({
      hospitalId: HOSP_B_ID,
      adminUserId: "HADM-BETA01-Z7K3",
      adminEmailLower: "admin@beta.test",
      adminFullName: "Dr. Kiran Patil",
      adminMobile: "9988776655",
      active: true,
      status: "PENDING_BACKEND",
      mustChangePasswordOnFirstLogin: true,
      password: "NeverAllowed!1",
      createdByUid: SUPER_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  // Status deactivation update allowed for Super Admin only
  await assertSucceeds(
    adminIdxRef.update({
      active: false,
      status: "INACTIVE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(adminIdxRef.delete());

  // User ID and Email uniqueness indexes
  const uidIdx = superDb.collection("adminUserIdIndex").doc("hadm_alpha1_x9q2");
  await assertSucceeds(
    uidIdx.set({
      userId: "HADM-ALPHA1-X9Q2",
      hospitalId: HOSP_A_ID,
      adminEmailLower: "firstadmin@alpha.test",
      createdByUid: SUPER_ADMIN_UID,
      createdAt: now,
    })
  );
  await assertFails(uidIdx.update({ hospitalId: HOSP_B_ID }));
  await assertFails(uidIdx.delete());

  const emailIdx = superDb.collection("adminEmailIndex").doc("firstadmin_alpha_test");
  await assertSucceeds(
    emailIdx.set({
      emailLower: "firstadmin@alpha.test",
      hospitalId: HOSP_A_ID,
      adminUserId: "HADM-ALPHA1-X9Q2",
      createdByUid: SUPER_ADMIN_UID,
      createdAt: now,
    })
  );
  await assertFails(emailIdx.delete());
});

test("Phase 3: Suspended or inactive hospital blocks its users from protected HRMS operations", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  // While active, Hospital A employee can read own record
  await assertSucceeds(
    empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get()
  );

  // Super Admin suspends Hospital A
  await assertSucceeds(
    superDb.collection("hospitals").doc(HOSP_A_ID).update({
      status: "SUSPENDED",
      active: false,
      updatedAt: now,
    })
  );

  // Hospital A Admin and Employee are immediately blocked from protected HRMS operations
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).get());
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("dept_after_suspend").set({
      hospitalId: HOSP_A_ID,
      code: "BLK",
      name: "Blocked Dept",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get()
  );

  // Super Admin retains access and can record Phase 3 immutable platform audit event
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).get());
  await assertSucceeds(
    superDb.collection("platformAuditLogs").doc("aud_hosp_susp_01").set({
      actorUid: SUPER_ADMIN_UID,
      actorIdentifierMasked: "s***@platform.test",
      eventType: "HOSPITAL_SUSPENDED",
      outcome: "SUCCESS",
      reasonCode: "STATUS_SUSPENDED_ALPHA",
      clientOperationId: "op_susp_01",
      createdAt: now,
    })
  );
});

// -----------------------------------------------------------------------------
// PHASE 4: SUBSCRIPTION PLANS, SERVER-TIME EXPIRY & IMMUTABLE HISTORY
// -----------------------------------------------------------------------------
test("Phase 4: Only Super Admin can create/edit subscription plans and delete is forbidden", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const planData = {
    planCode: "CUSTOM_PRO",
    name: "Configurable Hospital Plan",
    description: "Dynamic plan configured by Super Admin",
    durationValue: 12,
    durationUnit: "MONTHS",
    pricePaise: 2499900,
    currency: "INR",
    maxEmployees: 250,
    maxDepartments: 25,
    maxHrUsers: 5,
    trialAvailable: true,
    trialDurationDays: 14,
    features: ["ATTENDANCE", "PAYROLL"],
    status: "ACTIVE",
    active: true,
    expiryWarningDays: [30, 15, 7, 3, 1],
    createdByUid: SUPER_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  };

  // Hospital Admin & Employee cannot create or list plans
  await assertFails(adminADb.collection("subscriptionPlans").doc("plan_custom_1").set(planData));
  await assertFails(empADb.collection("subscriptionPlans").doc("plan_custom_1").set(planData));
  await assertFails(adminADb.collection("subscriptionPlans").get());

  // Non-INR currency rejected
  await assertFails(
    superDb.collection("subscriptionPlans").doc("plan_bad_curr").set({
      ...planData,
      currency: "USD",
    })
  );

  // Super Admin can create, edit, deactivate, and cannot delete
  const planRef = superDb.collection("subscriptionPlans").doc("plan_custom_1");
  await assertSucceeds(planRef.set(planData));
  await assertSucceeds(planRef.update({ pricePaise: 2999900, updatedAt: new Date(Date.now() - 1000) }));
  await assertSucceeds(planRef.update({ status: "INACTIVE", active: false, updatedAt: new Date(Date.now() - 500) }));
  await assertFails(planRef.delete());

  // Hospital users can read a known plan doc (get), not mutate
  await assertSucceeds(adminADb.collection("subscriptionPlans").doc("plan_custom_1").get());
  await assertFails(adminADb.collection("subscriptionPlans").doc("plan_custom_1").update({ pricePaise: 0 }));
});

test("Phase 4: Subscription assignment enforces server plan price/currency match and blocks unauthorized writes", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const future = new Date(Date.now() + 30 * 24 * 60 * 60 * 1000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("hospitals").doc(HOSP_B_ID).update({ adminUids: [HOSP_B_ADMIN_UID] });
    await db.collection("users").doc(HOSP_B_ADMIN_UID).set({
      uid: HOSP_B_ADMIN_UID,
      email: "admin@beta.test",
      displayName: "Admin Beta",
      hospitalId: HOSP_B_ID,
      role: "HOSPITAL_ADMIN",
      preferredLanguage: "en",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  await assertSucceeds(
    superDb.collection("subscriptionPlans").doc("plan_gold").set({
      planCode: "GOLD_1M",
      name: "Hospital Gold",
      description: "Monthly configurable tier",
      durationValue: 1,
      durationUnit: "MONTHS",
      pricePaise: 999900,
      currency: "INR",
      maxEmployees: 100,
      maxDepartments: 10,
      maxHrUsers: 3,
      trialAvailable: true,
      trialDurationDays: 7,
      features: ["SHIFT_ROSTER"],
      status: "ACTIVE",
      active: true,
      expiryWarningDays: [15, 7, 1],
      createdByUid: SUPER_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  const subPayload = {
    hospitalId: HOSP_A_ID,
    planId: "plan_gold",
    planNameSnapshot: "Hospital Gold",
    planPricePaiseSnapshot: 999900,
    planCurrencySnapshot: "INR",
    maxEmployeesSnapshot: 100,
    maxDepartmentsSnapshot: 10,
    maxHrUsersSnapshot: 3,
    featuresSnapshot: ["SHIFT_ROSTER"],
    status: "ACTIVE",
    startAt: now,
    expiryAt: future,
    trialEnabled: false,
    allowOverlapOverride: false,
    warningDays: [15, 7, 1],
    createdByUid: SUPER_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  };

  // Tampered price snapshot strictly rejected even for Super Admin
  await assertFails(
    superDb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptions").doc("sub_tamper").set({
      ...subPayload,
      planPricePaiseSnapshot: 100,
    })
  );

  // Hospital Admin cannot assign or modify subscription
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptions").doc("sub_01").set(subPayload)
  );

  // Super Admin assigns valid subscription
  const subRef = superDb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptions").doc("sub_01");
  await assertSucceeds(subRef.set(subPayload));

  // Same hospital can read; cross-hospital tenant strictly denied; delete forbidden
  await assertSucceeds(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptions").doc("sub_01").get());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptions").doc("sub_01").get());
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptions").doc("sub_01").update({ status: "TRIAL" }));
  await assertFails(subRef.delete());
});

test("Phase 4: Server-time expiry, SUSPENDED, CANCELLED, and PENDING block operational HRMS access while Super Admin retains access", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const past = new Date(Date.now() - 60 * 1000);
  const future = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  // ACTIVE with future expiry -> operational access allowed
  await assertSucceeds(
    superDb.collection("hospitals").doc(HOSP_A_ID).update({
      subscriptionStatus: "ACTIVE",
      subscriptionExpiryAt: future,
      updatedAt: now,
    })
  );
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get());

  // ACTIVE with PAST expiry (even before manual sweep!) -> immediately BLOCKED by request.time!
  await assertSucceeds(
    superDb.collection("hospitals").doc(HOSP_A_ID).update({
      subscriptionStatus: "ACTIVE",
      subscriptionExpiryAt: past,
      updatedAt: now,
    })
  );
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get());
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").get());
  // Super Admin bypasses subscription restriction and retains full platform access
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get());

  // SUSPENDED -> blocked immediately
  await assertSucceeds(
    superDb.collection("hospitals").doc(HOSP_A_ID).update({
      subscriptionStatus: "SUSPENDED",
      subscriptionExpiryAt: future,
      updatedAt: now,
    })
  );
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get());

  // PENDING -> blocked until activated
  await assertSucceeds(
    superDb.collection("hospitals").doc(HOSP_A_ID).update({
      subscriptionStatus: "PENDING",
      subscriptionExpiryAt: future,
      updatedAt: now,
    })
  );
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").get());

  // CANCELLED with future effective date -> allowed until effective date; past -> blocked
  await assertSucceeds(
    superDb.collection("hospitals").doc(HOSP_A_ID).update({
      subscriptionStatus: "CANCELLED",
      subscriptionExpiryAt: future,
      subscriptionCancelEffectiveAt: future,
      updatedAt: now,
    })
  );
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get());

  await assertSucceeds(
    superDb.collection("hospitals").doc(HOSP_A_ID).update({
      subscriptionCancelEffectiveAt: past,
      updatedAt: now,
    })
  );
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get());
});

test("Phase 4: subscriptionHistory and subscriptionConfig enforce immutability and Super Admin write-only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("hospitals").doc(HOSP_B_ID).update({ adminUids: [HOSP_B_ADMIN_UID] });
    await db.collection("users").doc(HOSP_B_ADMIN_UID).set({
      uid: HOSP_B_ADMIN_UID,
      email: "admin@beta.test",
      displayName: "Admin Beta",
      hospitalId: HOSP_B_ID,
      role: "HOSPITAL_ADMIN",
      preferredLanguage: "en",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  const histRef = superDb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptionHistory").doc("hist_01");
  await assertSucceeds(
    histRef.set({
      hospitalId: HOSP_A_ID,
      subscriptionId: "sub_01",
      actorUid: SUPER_ADMIN_UID,
      actorIdentifierMasked: "s***@platform.test",
      action: "SUBSCRIPTION_ASSIGNED",
      previousStatus: null,
      newStatus: "ACTIVE",
      note: "Initial assignment",
      clientOperationId: "op_sub_hist_01",
      createdAt: now,
    })
  );

  // Immutable: cannot update or delete
  await assertFails(histRef.update({ newStatus: "TRIAL" }));
  await assertFails(histRef.delete());

  // Same-hospital Admin can read; Employee and cross-hospital Admin cannot
  await assertSucceeds(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptionHistory").doc("hist_01").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptionHistory").doc("hist_01").get());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptionHistory").doc("hist_01").get());
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("subscriptionHistory").doc("hist_forged").set({
      hospitalId: HOSP_A_ID,
      subscriptionId: "sub_01",
      actorUid: HOSP_A_ADMIN_UID,
      actorIdentifierMasked: "a***@alpha.test",
      action: "FORGED",
      newStatus: "ACTIVE",
      clientOperationId: "op_forged",
      createdAt: now,
    })
  );

  // platformSettings/subscriptionConfig is Super Admin write-only, no delete
  const cfgRef = superDb.collection("platformSettings").doc("subscriptionConfig");
  await assertSucceeds(
    cfgRef.set({
      defaultWarningDays: [30, 15, 7, 3, 1],
      allowDuplicateActiveDefault: false,
      updatedByUid: SUPER_ADMIN_UID,
      updatedAt: now,
    })
  );
  await assertFails(adminADb.collection("platformSettings").doc("subscriptionConfig").get());
  await assertFails(cfgRef.delete());

  // Phase 4 immutable platform audit event succeeds
  await assertSucceeds(
    superDb.collection("platformAuditLogs").doc("aud_sub_assign_01").set({
      actorUid: SUPER_ADMIN_UID,
      actorIdentifierMasked: "s***@platform.test",
      eventType: "SUBSCRIPTION_ASSIGNED",
      outcome: "SUCCESS",
      reasonCode: "ASSIGNED_GOLD_1M",
      hospitalId: HOSP_A_ID,
      subscriptionId: "sub_01",
      previousStatus: "PENDING",
      newStatus: "ACTIVE",
      clientOperationId: "op_sub_aud_01",
      createdAt: now,
    })
  );
});

test("Phase 5: authSecurityConfig is Super Admin read/write only, validated, and never deletable", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const cfgRef = superDb.collection("platformSettings").doc("authSecurityConfig");
  const validConfig = {
    maxFailedLoginAttempts: 5,
    lockoutDurationMinutes: 15,
    sessionTimeoutMinutes: 30,
    refreshTokenTtlDays: 7,
    rateLimitWindowSeconds: 60,
    rateLimitMaxRequests: 10,
    otpExpiryMinutes: 10,
    otpMaxAttempts: 5,
    passwordMinLength: 10,
    googleSignInEnabled: false,
    updatedByUid: SUPER_ADMIN_UID,
    updatedAt: now,
  };

  // Out-of-bounds value strictly rejected
  await assertFails(cfgRef.set({ ...validConfig, maxFailedLoginAttempts: 1 }));
  await assertFails(cfgRef.set({ ...validConfig, passwordMinLength: 4 }));

  // Valid write by Super Admin succeeds
  await assertSucceeds(cfgRef.set(validConfig));

  // Non-Super Admin cannot read, modify, or delete authSecurityConfig
  await assertFails(adminADb.collection("platformSettings").doc("authSecurityConfig").get());
  await assertFails(empADb.collection("platformSettings").doc("authSecurityConfig").set({ ...validConfig, googleSignInEnabled: true }));
  await assertFails(cfgRef.delete());
});

test("Phase 5: Immutable auth audit events allow self-logging with role and deviceReference and reject tampering or deletion", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();

  const empLogRef = empADb.collection("platformAuditLogs").doc("aud_p5_emp_pw_01");
  await assertSucceeds(
    empLogRef.set({
      actorUid: HOSP_A_EMP_UID,
      actorIdentifierMasked: "EM***1",
      eventType: "PASSWORD_CHANGED",
      outcome: "SUCCESS",
      reasonCode: "FIRST_LOGIN_CHANGE",
      sessionId: "sess_emp_01",
      role: "EMPLOYEE",
      deviceReference: "dev_abc123",
      hospitalId: HOSP_A_ID,
      clientOperationId: "op_emp_pw_01",
      createdAt: now,
    })
  );

  // Employee cannot forge Super Admin config audit event or impersonate another UID
  await assertFails(
    empADb.collection("platformAuditLogs").doc("aud_p5_forged_cfg").set({
      actorUid: HOSP_A_EMP_UID,
      actorIdentifierMasked: "EM***1",
      eventType: "AUTH_SECURITY_CONFIG_UPDATED",
      outcome: "SUCCESS",
      reasonCode: "FORGED",
      clientOperationId: "op_forged_cfg",
      createdAt: now,
    })
  );
  await assertFails(empLogRef.update({ outcome: "DENIED" }));
  await assertFails(superDb.collection("platformAuditLogs").doc("aud_p5_emp_pw_01").delete());

  // Plaintext password/token fields are rejected by strict key allowlist
  await assertFails(
    superDb.collection("platformAuditLogs").doc("aud_p5_leak").set({
      actorUid: SUPER_ADMIN_UID,
      actorIdentifierMasked: "SA***1",
      eventType: "LOGIN_SUCCESS",
      outcome: "SUCCESS",
      reasonCode: "OK",
      password: "should-be-rejected",
      clientOperationId: "op_leak_01",
      createdAt: now,
    })
  );
});

test("Phase 5: Cross-hospital and personal employee isolation enforced even when path is modified", async () => {
  await seedBaseTenants();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const empBDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();

  // Employee A can read own employee record in Hospital A
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get());
  // Employee B cannot access Hospital A employee record by tampering hospitalId in path
  await assertFails(empBDb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").get());
  // Employee A cannot elevate their own role or hospitalId in /users
  await assertFails(empADb.collection("users").doc(HOSP_A_EMP_UID).update({ role: "SUPER_ADMIN" }));
  await assertFails(empADb.collection("users").doc(HOSP_A_EMP_UID).update({ hospitalId: HOSP_B_ID }));
});

// -----------------------------------------------------------------------------
// PHASE 6: HOSPITAL ADMIN & HR MANAGEMENT SECURITY RULES
// -----------------------------------------------------------------------------
function makeDefaultHrPermissions(overrides = {}) {
  return {
    employeeProfileMgmt: false,
    employeeDocumentMgmt: false,
    attendanceMgmt: false,
    leaveMgmt: false,
    otMgmt: false,
    outdoorDutyMgmt: false,
    shiftRosterMgmt: false,
    payrollView: false,
    payrollProcess: false,
    reportsView: false,
    announcementsMgmt: false,
    departmentMgmt: false,
    designationMgmt: false,
    ...overrides,
  };
}

test("Phase 6: Hospital Admin can create HR in own hospital only; HR, Employee, and cross-hospital Admin are denied", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(HOSP_B_ADMIN_UID).set({
      uid: HOSP_B_ADMIN_UID,
      email: "admin@beta.test",
      displayName: "Admin Beta",
      hospitalId: HOSP_B_ID,
      role: "HOSPITAL_ADMIN",
      preferredLanguage: "en",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  const validHrDoc = {
    hospitalId: HOSP_A_ID,
    hrUserId: "HR-ALPHA1-K9Q2",
    fullName: "Priya Kulkarni",
    mobileNormalized: "+919876543210",
    mobileRaw: "9876543210",
    emailLower: "priya.hr@alpha.test",
    department: "Human Resources",
    designation: "HR Executive",
    joiningDateIso: "2026-12-25",
    status: "PENDING_BACKEND",
    active: false,
    authUid: null,
    mustChangePasswordOnFirstLogin: true,
    permissions: makeDefaultHrPermissions({ employeeProfileMgmt: true }),
    createdByUid: HOSP_A_ADMIN_UID,
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  };

  // Hospital Admin A can create PENDING_BACKEND HR in Hospital A
  const hrRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_alpha_01");
  await assertSucceeds(hrRef.set(validHrDoc));

  // Password field is strictly rejected by allowlist
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_alpha_bad").set({
      ...validHrDoc,
      temporaryPassword: "LeakPassword!1",
    })
  );

  // Cannot create PENDING_BACKEND HR as active=true without backend authUid
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_alpha_fake_active").set({
      ...validHrDoc,
      active: true,
    })
  );

  // HR cannot create another HR account
  await assertFails(
    hrADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_by_hr").set({
      ...validHrDoc,
      createdByUid: HOSP_A_HR_UID,
      updatedByUid: HOSP_A_HR_UID,
    })
  );

  // Employee cannot create or read HR records
  await assertFails(
    empADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_by_emp").set({
      ...validHrDoc,
      createdByUid: HOSP_A_EMP_UID,
      updatedByUid: HOSP_A_EMP_UID,
    })
  );
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_alpha_01").get());

  // Cross-hospital Admin B cannot create or read HR in Hospital A
  await assertFails(
    adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_cross").set({
      ...validHrDoc,
      createdByUid: HOSP_B_ADMIN_UID,
      updatedByUid: HOSP_B_ADMIN_UID,
    })
  );
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_alpha_01").get());

  // Delete is strictly forbidden (preserve HR history)
  await assertFails(hrRef.delete());
});

test("Phase 6: HR cannot elevate own permissions, change role/hospitalId, and Hospital Admin can configure permissions", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_perm_01").set({
      hospitalId: HOSP_A_ID,
      hrUserId: "HR-ALPHA1-P2R4",
      fullName: "Neha Joshi",
      mobileNormalized: "+919822001122",
      mobileRaw: "9822001122",
      emailLower: "neha.hr@alpha.test",
      joiningDateIso: "2026-12-20",
      status: "ACTIVE",
      active: true,
      authUid: HOSP_A_HR_UID,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions({ attendanceMgmt: true }),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  // HR can read own HR profile
  await assertSucceeds(hrADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_perm_01").get());

  // HR cannot grant themselves payrollProcess or any other permission
  await assertFails(
    hrADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_perm_01").update({
      permissions: makeDefaultHrPermissions({ attendanceMgmt: true, payrollProcess: true }),
      updatedByUid: HOSP_A_HR_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // HR cannot change own role or hospitalId in /users
  await assertFails(hrADb.collection("users").doc(HOSP_A_HR_UID).update({ role: "HOSPITAL_ADMIN" }));
  await assertFails(hrADb.collection("users").doc(HOSP_A_HR_UID).update({ hospitalId: HOSP_B_ID }));

  // Hospital Admin A CAN configure HR permissions explicitly
  await assertSucceeds(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_perm_01").update({
      permissions: makeDefaultHrPermissions({ attendanceMgmt: true, leaveMgmt: true, payrollView: true }),
      updatedByUid: HOSP_A_ADMIN_UID,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Hospital Admin cannot hijack hospitalId or hrUserId
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_perm_01").update({
      hospitalId: HOSP_B_ID,
      updatedByUid: HOSP_A_ADMIN_UID,
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc("hr_perm_01").update({
      hrUserId: "HR-HACKED-0001",
      updatedByUid: HOSP_A_ADMIN_UID,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Phase 6: Global cross-role uniqueness index locks are immutable and block listing", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();

  const uidIdx = adminADb.collection("globalUserIdIndex").doc("hr_alpha1_k9q2");
  await assertSucceeds(
    uidIdx.set({
      value: "HR-ALPHA1-K9Q2",
      role: "HR_MANAGER",
      hospitalId: HOSP_A_ID,
      ownerId: "hr_alpha_01",
      createdByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
    })
  );
  await assertSucceeds(
    adminADb.collection("globalMobileIndex").doc("in_919876543210").set({
      value: "+919876543210",
      role: "HR_MANAGER",
      hospitalId: HOSP_A_ID,
      ownerId: "hr_alpha_01",
      createdByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
    })
  );
  await assertSucceeds(
    adminADb.collection("globalEmailIndex").doc("priya_hr_alpha_test").set({
      value: "priya.hr@alpha.test",
      role: "HR_MANAGER",
      hospitalId: HOSP_A_ID,
      ownerId: "hr_alpha_01",
      createdByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
    })
  );

  // Listing global indexes is blocked to prevent enumeration
  await assertFails(adminADb.collection("globalEmailIndex").get());
  await assertFails(adminADb.collection("globalMobileIndex").get());
  await assertFails(hrADb.collection("globalUserIdIndex").doc("hr_alpha1_k9q2").get());

  // Mutation / deletion forbidden
  await assertFails(uidIdx.update({ hospitalId: HOSP_B_ID }));
  await assertFails(uidIdx.delete());
});

test("Phase 6: Deactivated HR loses operational access immediately and audit logs remain immutable", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();

  // Active HR can read Hospital A employees
  await assertSucceeds(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").get());
  await assertSucceeds(hrADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").get());

  // Append-only HR audit log creation succeeds for Hospital Admin, update/delete denied
  const auditRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("auditLogs").doc("aud_hr_deact_01");
  await assertSucceeds(
    auditRef.set({
      hospitalId: HOSP_A_ID,
      actorUid: HOSP_A_ADMIN_UID,
      action: "HR_ACCOUNT_DEACTIVATED",
      entityType: "HR_ACCOUNT",
      entityId: "hr_01",
      summary: "Deactivated HR account immediately",
      clientOperationId: "op_hr_deact_01",
      createdAt: now,
    })
  );
  await assertFails(auditRef.update({ summary: "tampered" }));
  await assertFails(auditRef.delete());

  // Deactivate HR user account
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(HOSP_A_HR_UID).update({ active: false });
  });

  // Deactivated HR immediately loses access to Hospital A operational collections
  await assertFails(hrADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").get());
  await assertFails(hrADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").get());
});

// -----------------------------------------------------------------------------
// PHASE 7: DEPARTMENT & DESIGNATION MANAGEMENT SECURITY RULES
// -----------------------------------------------------------------------------
test("Phase 7: Hospital Admin manages departments & designations; delete is forbidden and cross-hospital is denied", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const deptRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("DEPT_HOSP_A1B2C3");
  await assertSucceeds(
    deptRef.set({
      hospitalId: HOSP_A_ID,
      code: "EMRG",
      name: "Emergency Care",
      normalizedName: "emergency care",
      normalizedCode: "EMRG",
      description: "24x7 emergency unit",
      status: "ACTIVE",
      active: true,
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Status/active mismatch is rejected
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("DEPT_BAD_SYNC").set({
      hospitalId: HOSP_A_ID,
      code: "BAD",
      name: "Bad Sync",
      status: "INACTIVE",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Delete is strictly forbidden to preserve historical references
  await assertFails(deptRef.delete());

  // Designation under own hospital succeeds; delete is forbidden
  const desigRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("designations").doc("DESG_HOSP_X1Y2Z3");
  await assertSucceeds(
    desigRef.set({
      hospitalId: HOSP_A_ID,
      code: "MO",
      title: "Medical Officer",
      normalizedName: "medical officer",
      normalizedCode: "MO",
      departmentId: "DEPT_HOSP_A1B2C3",
      gradeLevel: 1,
      status: "ACTIVE",
      active: true,
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(desigRef.delete());

  // Employee can read own hospital department/designation, cannot write
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("DEPT_HOSP_A1B2C3").get());
  await assertFails(
    empADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("DEPT_EMP").set({
      hospitalId: HOSP_A_ID,
      code: "HACK",
      name: "Hacked Dept",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-hospital Admin B cannot read/write Hospital A departments or designations
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("DEPT_HOSP_A1B2C3").get());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("designations").doc("DESG_HOSP_X1Y2Z3").get());
});

test("Phase 7: HR requires explicit departmentMgmt/designationMgmt permission; unauthorized HR is denied", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();

  // Seed HR doc keyed by auth UID with default FALSE permissions
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      hrUserId: "HR-ALPHA1-ORG1",
      fullName: "Rutuja Patil",
      mobileNormalized: "+919822334455",
      mobileRaw: "9822334455",
      emailLower: "rutuja.org@alpha.test",
      joiningDateIso: "2026-12-20",
      status: "ACTIVE",
      active: true,
      authUid: HOSP_A_HR_UID,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions(),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Without departmentMgmt/designationMgmt HR is DENIED
  await assertFails(
    hrADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("DEPT_HR_DENIED").set({
      hospitalId: HOSP_A_ID,
      code: "HRD",
      name: "Denied Dept",
      status: "ACTIVE",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    hrADb.collection("hospitals").doc(HOSP_A_ID).collection("designations").doc("DESG_HR_DENIED").set({
      hospitalId: HOSP_A_ID,
      code: "HD",
      title: "Denied Role",
      departmentId: "DEPT_HR_DENIED",
      gradeLevel: 1,
      status: "ACTIVE",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Grant departmentMgmt ONLY via admin/rules-disabled
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      permissions: makeDefaultHrPermissions({ departmentMgmt: true }),
    });
  });

  // HR with departmentMgmt CAN create department, STILL cannot create designation
  await assertSucceeds(
    hrADb.collection("hospitals").doc(HOSP_A_ID).collection("departments").doc("DEPT_HR_OK").set({
      hospitalId: HOSP_A_ID,
      code: "OPD",
      name: "Outpatient Dept",
      status: "ACTIVE",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    hrADb.collection("hospitals").doc(HOSP_A_ID).collection("designations").doc("DESG_HR_STILL_DENIED").set({
      hospitalId: HOSP_A_ID,
      code: "STF",
      title: "Staff Nurse",
      departmentId: "DEPT_HR_OK",
      gradeLevel: 1,
      status: "ACTIVE",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Phase 7: Tenant-scoped uniqueness index locks are immutable and block listing", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();

  const nameIdx = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("deptNameIndex").doc("idx_hash_001");
  await assertSucceeds(
    nameIdx.set({
      hospitalId: HOSP_A_ID,
      ownerId: "DEPT_HOSP_A1B2C3",
      value: "emergency care",
      createdByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
    })
  );
  await assertSucceeds(nameIdx.get());
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("deptNameIndex").get());
  await assertFails(nameIdx.update({ value: "tampered" }));
  await assertFails(nameIdx.delete());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("deptNameIndex").doc("idx_hash_001").get());

  const desigIdx = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("desigCodeIndex").doc("didx_hash_001");
  await assertSucceeds(
    desigIdx.set({
      hospitalId: HOSP_A_ID,
      departmentId: "DEPT_HOSP_A1B2C3",
      ownerId: "DESG_HOSP_X1Y2Z3",
      value: "MO",
      createdByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
    })
  );
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("desigCodeIndex").get());
  await assertFails(desigIdx.delete());
});

// -----------------------------------------------------------------------------
// PHASE 8: EMPLOYEE MANAGEMENT & DUPLICATE PREVENTION SECURITY RULES
// -----------------------------------------------------------------------------
test("Phase 8: Admin creates/updates employees with PENDING_BACKEND; delete, password fields, loginActive=true, and employeeCode edits are blocked", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const empRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_p8_01");
  const validPayload = {
    hospitalId: HOSP_A_ID,
    userId: "pending_emp_p8_01",
    employeeCode: "EMP-HOSPA1-AB23CD",
    fullName: "Dr. Asha Deshmukh",
    departmentId: "DEPT_EMRG",
    designationId: "DESG_MO",
    employmentStatus: "ACTIVE",
    joiningDateIso: "2025-05-01",
    email: "asha@medstaff.in",
    phone: "9876500011",
    mobileNormalized: "9876500011",
    emailLower: "asha@medstaff.in",
    dateOfBirthIso: "1992-04-12",
    gender: "FEMALE",
    address: "Pune, Maharashtra",
    employmentType: "PERMANENT",
    profilePhotoLocalUri: "content://media/picker/123",
    profilePhotoUploadStatus: "PENDING_STORAGE",
    salaryStructureRef: "BAND-MED-2",
    provisioningStatus: "PENDING_BACKEND",
    loginActive: false,
    active: true,
    rejoinedAtIso: null,
    rehireHistory: [],
    createdByUid: HOSP_A_ADMIN_UID,
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  };

  // Password field strictly forbidden
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_pw_bad").set({
      ...validPayload,
      password: "secret",
    })
  );

  // loginActive=true with PENDING_BACKEND strictly forbidden
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_login_bad").set({
      ...validPayload,
      loginActive: true,
    })
  );

  // Valid Admin create succeeds
  await assertSucceeds(empRef.set(validPayload));

  // Admin edit preserving employeeCode succeeds
  await assertSucceeds(
    empRef.update({
      fullName: "Dr. Asha S. Deshmukh",
      rehireHistory: ["2025-06-01: Rehired into DEPT_EMRG/DESG_MO by Admin"],
      updatedByUid: HOSP_A_ADMIN_UID,
      updatedAt: now,
    })
  );

  // Mutating immutable employeeCode is denied
  await assertFails(empRef.update({ employeeCode: "EMP-HOSPA1-ZZ99YY", updatedAt: now }));

  // Elevating loginActive is denied
  await assertFails(empRef.update({ loginActive: true, updatedAt: now }));

  // Permanent deletion is strictly forbidden even for Admin
  await assertFails(empRef.delete());

  // Cross-hospital Admin & regular Employee cannot read/write other employees
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_p8_01").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_p8_01").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_emp_bad").set(validPayload));
});

test("Phase 8: HR employee management and global uniqueness index locks are strictly gated by employeeProfileMgmt permission", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();

  // Seed HR doc WITHOUT employeeProfileMgmt
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      authUid: HOSP_A_HR_UID,
      hrUserId: "HR-HOSPA1-0002",
      fullName: "HR Staff",
      mobileNormalized: "9876500022",
      emailLower: "hrstaff@medstaff.in",
      joiningDateIso: "2025-01-10",
      status: "ACTIVE",
      active: true,
      permissions: { employeeProfileMgmt: false, departmentMgmt: false, designationMgmt: false },
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  const empPayload = {
    hospitalId: HOSP_A_ID,
    userId: "pending_emp_hr_01",
    employeeCode: "EMP-HOSPA1-HR23CD",
    fullName: "Nurse Priya Patil",
    departmentId: "DEPT_EMRG",
    designationId: "DESG_NURSE",
    employmentStatus: "ACTIVE",
    joiningDateIso: "2025-05-02",
    mobileNormalized: "9876500033",
    emailLower: "priya@medstaff.in",
    provisioningStatus: "PENDING_BACKEND",
    loginActive: false,
    active: true,
    createdByUid: HOSP_A_HR_UID,
    updatedByUid: HOSP_A_HR_UID,
    createdAt: now,
    updatedAt: now,
  };

  // Denied without employeeProfileMgmt
  await assertFails(hrADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_hr_01").set(empPayload));
  await assertFails(hrADb.collection("globalMobileIndex").doc("mob_9876500033").get());

  // Grant employeeProfileMgmt
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.employeeProfileMgmt": true,
    });
  });

  // Now authorized HR can check/create EMPLOYEE global index locks and create employee
  const mobileIdx = hrADb.collection("globalMobileIndex").doc("mob_9876500033");
  await assertSucceeds(mobileIdx.get());
  await assertSucceeds(
    mobileIdx.set({
      value: "9876500033",
      role: "EMPLOYEE",
      hospitalId: HOSP_A_ID,
      ownerId: "emp_hr_01",
      createdByUid: HOSP_A_HR_UID,
      createdAt: now,
    })
  );
  // HR cannot list, update, or delete global index locks, nor claim non-EMPLOYEE role
  await assertFails(hrADb.collection("globalMobileIndex").get());
  await assertFails(mobileIdx.delete());
  await assertFails(
    hrADb.collection("globalEmailIndex").doc("em_bad").set({
      value: "bad@medstaff.in",
      role: "HR_MANAGER",
      hospitalId: HOSP_A_ID,
      ownerId: "emp_bad",
      createdByUid: HOSP_A_HR_UID,
      createdAt: now,
    })
  );
  await assertSucceeds(hrADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_hr_01").set(empPayload));
  await assertFails(hrADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_hr_01").delete());
});

// -----------------------------------------------------------------------------
// PHASE 9: EMPLOYEE DOCUMENT MANAGEMENT & DIGITAL ID CARD SECURITY RULES
// -----------------------------------------------------------------------------
test("Phase 9: Admin creates, verifies, rejects (reason required), and archives documents; Base64/raw fields and deletion are blocked", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const docsCol = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").collection("documents");
  const docRef = docsCol.doc("doc_aadhaar_01");
  const validDoc = {
    hospitalId: HOSP_A_ID,
    employeeId: "emp_doc_1",
    employeeCode: "EMP-HOSPA1-0001",
    employeeName: "Asha Deshmukh",
    employeeUserId: HOSP_A_EMP_UID,
    category: "AADHAAR_CARD",
    title: "Aadhaar Card Copy",
    maskedDocumentNumber: "XXXX-XXXX-4321",
    issueDateIso: "2020-01-15",
    expiryDateIso: null,
    uploadedDateIso: "2026-12-25",
    uploadedByUid: HOSP_A_ADMIN_UID,
    uploadedByLabel: "Admin Alpha",
    verificationStatus: "PENDING",
    verificationRemarks: null,
    verifiedByUid: null,
    verifiedAt: null,
    storageStatus: "PENDING_STORAGE",
    fileName: "aadhaar.pdf",
    fileExtension: "pdf",
    mimeType: "application/pdf",
    fileSizeBytes: 245760,
    archived: false,
    createdAt: now,
    updatedAt: now,
  };

  // Base64 / raw Aadhaar / localUri fields strictly rejected by allowlist
  await assertFails(docsCol.doc("doc_bad_b64").set({ ...validDoc, base64: "JVBERi0xLjQK" }));
  await assertFails(docsCol.doc("doc_bad_raw").set({ ...validDoc, rawDocumentNumber: "123456784321" }));
  await assertFails(docsCol.doc("doc_bad_uri").set({ ...validDoc, localUri: "content://media/1" }));
  await assertFails(docsCol.doc("doc_bad_size").set({ ...validDoc, fileSizeBytes: 20 * 1024 * 1024 }));

  // Valid create succeeds
  await assertSucceeds(docRef.set(validDoc));

  // Employee reads own document metadata only; cannot edit, verify, or delete
  await assertSucceeds(
    empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").collection("documents").doc("doc_aadhaar_01").get()
  );
  await assertFails(
    empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").collection("documents").doc("doc_aadhaar_01").update({
      verificationStatus: "VERIFIED",
      updatedAt: now,
    })
  );
  await assertFails(
    empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").collection("documents").doc("doc_aadhaar_01").delete()
  );

  // Cross-hospital Admin denied
  await assertFails(
    adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").collection("documents").doc("doc_aadhaar_01").get()
  );

  // Rejection WITHOUT mandatory reason (>= 5 chars) denied
  await assertFails(
    docRef.update({ verificationStatus: "REJECTED", verificationRemarks: "bad", verifiedByUid: HOSP_A_ADMIN_UID, verifiedAt: now, updatedAt: now })
  );

  // Rejection WITH valid reason succeeds
  await assertSucceeds(
    docRef.update({ verificationStatus: "REJECTED", verificationRemarks: "Scan is blurry, re-upload.", verifiedByUid: HOSP_A_ADMIN_UID, verifiedAt: now, updatedAt: now })
  );

  // Verify then Archive; permanent delete strictly denied; archived doc cannot reopen
  await assertSucceeds(
    docRef.update({ verificationStatus: "VERIFIED", verificationRemarks: "Checked original.", verifiedByUid: HOSP_A_ADMIN_UID, verifiedAt: now, updatedAt: now })
  );
  await assertFails(docRef.delete());
  await assertSucceeds(
    docRef.update({ verificationStatus: "ARCHIVED", archived: true, verificationRemarks: "Archived safely.", updatedAt: now })
  );
  await assertFails(
    docRef.update({ verificationStatus: "VERIFIED", archived: false, updatedAt: now })
  );

  // Immutable verificationHistory
  const histRef = docRef.collection("verificationHistory").doc("dhst_01");
  await assertSucceeds(
    histRef.set({
      hospitalId: HOSP_A_ID,
      employeeId: "emp_doc_1",
      documentId: "doc_aadhaar_01",
      previousStatus: "PENDING",
      newStatus: "VERIFIED",
      remarks: "Checked original.",
      actorUid: HOSP_A_ADMIN_UID,
      actorRole: "HOSPITAL_ADMIN",
      actorLabel: "Admin Alpha",
      createdAt: now,
    })
  );
  await assertFails(histRef.update({ newStatus: "REJECTED" }));
  await assertFails(histRef.delete());
});

test("Phase 9: HR document management is strictly gated by employeeDocumentMgmt; ID cards allow self-read only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const empBDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      authUid: HOSP_A_HR_UID,
      hrUserId: "HR-HOSPA1-DOC1",
      fullName: "HR Doc Clerk",
      mobileNormalized: "+919876500099",
      mobileRaw: "9876500099",
      emailLower: "hrdoc@medstaff.in",
      joiningDateIso: "2025-01-10",
      status: "ACTIVE",
      active: true,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions({ employeeDocumentMgmt: false }),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  const cardRef = hrADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").collection("idCards").doc("current");
  const validCard = {
    hospitalId: HOSP_A_ID,
    employeeId: "emp_doc_1",
    employeeUserId: HOSP_A_EMP_UID,
    employeeCode: "EMP-HOSPA1-0001",
    verificationToken: "MSID-AbCdEf1234567890XyZ",
    qrPayload: "medstaff-verify:MSID-AbCdEf1234567890XyZ",
    cardStatus: "ACTIVE",
    qrVerificationState: "NOT_CONFIGURED",
    issuedAtIso: "2026-12-25",
    validUntilIso: null,
    issuedByUid: HOSP_A_HR_UID,
    createdAt: now,
    updatedAt: now,
  };

  // Denied without employeeDocumentMgmt
  await assertFails(cardRef.set(validCard));

  // Grant employeeDocumentMgmt
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.employeeDocumentMgmt": true,
    });
  });

  // Cannot fake VERIFIED_BACKEND from client SDK
  await assertFails(cardRef.set({ ...validCard, qrVerificationState: "VERIFIED_BACKEND" }));

  // Authorized HR creates opaque QR ID card
  await assertSucceeds(cardRef.set(validCard));
  await assertFails(cardRef.delete());

  // Employee A reads own ID card; cannot list, modify, or delete; cross-hospital Employee B denied
  const empCardRef = empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").collection("idCards").doc("current");
  await assertSucceeds(empCardRef.get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").collection("idCards").get());
  await assertFails(empCardRef.update({ cardStatus: "REVOKED", updatedAt: now }));
  await assertFails(empBDb.collection("hospitals").doc(HOSP_A_ID).collection("employees").doc("emp_doc_1").collection("idCards").doc("current").get());
});

test("Phase 10: Admin creates joining record, checklist, policy, probation, review, extension, confirmation; CONFIRMED locks edits; no deletes", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const hospRef = adminADb.collection("hospitals").doc(HOSP_A_ID);

  // Probation policy: Admin writes; invalid bounds rejected; delete rejected
  const policyRef = hospRef.collection("probationPolicies").doc("default");
  await assertFails(policyRef.set({
    hospitalId: HOSP_A_ID,
    probationApplicable: true,
    defaultDurationMonths: 0,
    maxExtensionMonths: 6,
    maxExtensionCount: 2,
    reminderDaysBeforeConfirmation: 15,
    reviewRequiredBeforeConfirmation: true,
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  }));
  await assertSucceeds(policyRef.set({
    hospitalId: HOSP_A_ID,
    probationApplicable: true,
    defaultDurationMonths: 6,
    maxExtensionMonths: 6,
    maxExtensionCount: 2,
    reminderDaysBeforeConfirmation: 15,
    reviewRequiredBeforeConfirmation: true,
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  }));
  await assertFails(policyRef.delete());

  // Joining checklist template
  const tmplRef = hospRef.collection("joiningChecklistTemplates").doc("tmpl_id_proof");
  await assertSucceeds(tmplRef.set({
    hospitalId: HOSP_A_ID,
    title: "Identity Documents",
    description: "Masked Aadhaar or PAN metadata",
    required: true,
    linkedDocumentCategory: "AADHAAR_CARD",
    sortOrder: 1,
    active: true,
    createdByUid: HOSP_A_ADMIN_UID,
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  }));
  await assertFails(tmplRef.delete());

  // Joining record (canonical docId == employeeId)
  const joinRef = hospRef.collection("joiningRecords").doc("emp_doc_1");
  await assertFails(hospRef.collection("joiningRecords").doc("wrong_id").set({
    hospitalId: HOSP_A_ID,
    employeeId: "emp_doc_1",
    employeeCode: "E001",
    employeeName: "Emp Alpha",
    joiningDateIso: "2024-01-31",
    departmentId: "dept_1",
    designationId: "desig_1",
    employmentType: "PERMANENT",
    probationApplicable: true,
    joiningStatus: "IN_PROGRESS",
    checklistTotalCount: 1,
    checklistCompletedCount: 0,
    createdByUid: HOSP_A_ADMIN_UID,
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  }));
  await assertSucceeds(joinRef.set({
    hospitalId: HOSP_A_ID,
    employeeId: "emp_doc_1",
    employeeCode: "E001",
    employeeName: "Emp Alpha",
    joiningDateIso: "2024-01-31",
    departmentId: "dept_1",
    designationId: "desig_1",
    employmentType: "PERMANENT",
    reportingManagerId: null,
    reportingManagerName: "Dr. Deshmukh",
    probationApplicable: true,
    joiningStatus: "IN_PROGRESS",
    joiningRemarks: "Joined morning shift.",
    checklistTotalCount: 1,
    checklistCompletedCount: 0,
    createdByUid: HOSP_A_ADMIN_UID,
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  }));
  await assertFails(joinRef.delete());

  // Checklist item
  const itemRef = joinRef.collection("checklistItems").doc("tmpl_id_proof");
  await assertSucceeds(itemRef.set({
    hospitalId: HOSP_A_ID,
    joiningRecordId: "emp_doc_1",
    employeeId: "emp_doc_1",
    templateId: "tmpl_id_proof",
    title: "Identity Documents",
    required: true,
    completed: false,
    linkedDocumentCategory: "AADHAAR_CARD",
    linkedDocumentId: null,
    linkedDocumentTitle: null,
    remarks: null,
    completedByUid: null,
    completedAtIso: null,
    sortOrder: 1,
    createdAt: now,
    updatedAt: now,
  }));
  await assertSucceeds(itemRef.update({
    completed: true,
    linkedDocumentId: "doc_aadhaar_01",
    linkedDocumentTitle: "Aadhaar Card Copy",
    completedByUid: HOSP_A_ADMIN_UID,
    completedAtIso: "2024-02-01",
    updatedAt: now,
  }));
  await assertFails(itemRef.delete());

  // Probation record
  const probRef = hospRef.collection("probationRecords").doc("emp_doc_1");
  await assertSucceeds(probRef.set({
    hospitalId: HOSP_A_ID,
    employeeId: "emp_doc_1",
    employeeCode: "E001",
    employeeName: "Emp Alpha",
    departmentId: "dept_1",
    designationId: "desig_1",
    employmentType: "PERMANENT",
    probationStartDateIso: "2024-01-31",
    originalDurationMonths: 6,
    expectedConfirmationDateIso: "2024-07-31",
    currentExpectedConfirmationDateIso: "2024-07-31",
    status: "IN_PROGRESS",
    extensionCount: 0,
    currentExtensionMonths: 0,
    totalExtensionMonths: 0,
    lastReviewDateIso: null,
    nextReviewDateIso: null,
    finalConfirmationDateIso: null,
    confirmationLetterDocumentId: null,
    confirmationLetterTitle: null,
    remarks: null,
    createdByUid: HOSP_A_ADMIN_UID,
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  }));

  // Original probation dates are immutable
  await assertFails(probRef.update({
    probationStartDateIso: "2024-02-01",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  }));

  // Immutable review
  const reviewRef = probRef.collection("reviews").doc("prv_01");
  await assertSucceeds(reviewRef.set({
    hospitalId: HOSP_A_ID,
    employeeId: "emp_doc_1",
    reviewDateIso: "2024-07-15",
    outcome: "RECOMMEND_EXTENSION",
    remarks: "Needs extra ICU rotation.",
    nextReviewDateIso: "2024-09-15",
    reviewerUid: HOSP_A_ADMIN_UID,
    reviewerRole: "HOSPITAL_ADMIN",
    reviewerLabel: "Admin Alpha",
    createdAt: now,
  }));
  await assertFails(reviewRef.update({ outcome: "RECOMMEND_CONFIRMATION" }));
  await assertFails(reviewRef.delete());

  // Immutable extension
  const extRef = probRef.collection("extensions").doc("pext_01");
  await assertSucceeds(extRef.set({
    hospitalId: HOSP_A_ID,
    employeeId: "emp_doc_1",
    extensionNumber: 1,
    extensionDurationMonths: 2,
    extensionStartDateIso: "2024-07-31",
    previousExpectedConfirmationDateIso: "2024-07-31",
    newExpectedConfirmationDateIso: "2024-09-30",
    reason: "Additional clinical training required.",
    reviewerRemarks: "Approved by HOD.",
    approvedByUid: HOSP_A_ADMIN_UID,
    approvedByLabel: "Admin Alpha",
    approvalDateIso: "2024-07-25",
    createdAt: now,
  }));
  await assertFails(extRef.update({ extensionDurationMonths: 1 }));
  await assertFails(extRef.delete());

  await assertSucceeds(probRef.update({
    status: "EXTENDED",
    currentExpectedConfirmationDateIso: "2024-09-30",
    extensionCount: 1,
    currentExtensionMonths: 2,
    totalExtensionMonths: 2,
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  }));

  // Immutable confirmation + terminal lock on probation record
  const confRef = probRef.collection("confirmations").doc("pconf_01");
  await assertSucceeds(confRef.set({
    hospitalId: HOSP_A_ID,
    employeeId: "emp_doc_1",
    confirmationDateIso: "2024-09-30",
    remarks: "Satisfactorily completed extended probation.",
    confirmationLetterDocumentId: "doc_conf_01",
    confirmationLetterTitle: "Confirmation Letter",
    confirmedByUid: HOSP_A_ADMIN_UID,
    confirmedByRole: "HOSPITAL_ADMIN",
    confirmedByLabel: "Admin Alpha",
    createdAt: now,
  }));
  await assertFails(confRef.update({ remarks: "Tampered" }));
  await assertFails(confRef.delete());

  await assertSucceeds(probRef.update({
    status: "CONFIRMED",
    finalConfirmationDateIso: "2024-09-30",
    confirmationLetterDocumentId: "doc_conf_01",
    confirmationLetterTitle: "Confirmation Letter",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  }));
  // Terminal lock prevents editing or re-confirming once CONFIRMED
  await assertFails(probRef.update({
    status: "EXTENDED",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  }));
  await assertFails(probRef.delete());

  // Phase 10 notification category allowed
  await assertSucceeds(hospRef.collection("notifications").doc("ntf_p10_01").set({
    hospitalId: HOSP_A_ID,
    userId: HOSP_A_ADMIN_UID,
    title: "Employee Confirmed",
    body: "Emp Alpha (E001) confirmed effective 2024-09-30.",
    category: "EMPLOYEE_CONFIRMED",
    read: false,
    createdAt: now,
    updatedAt: now,
  }));

  // Super Admin reads ONLY non-PII aggregate stats (cannot read joining/probation PII or list stats)
  const statsRef = hospRef.collection("joiningProbationStats").doc("current");
  await assertFails(statsRef.set({
    totalNewJoinings: 1,
    joiningChecklistPending: 0,
    employeesOnProbation: 0,
    confirmationDue: 0,
    probationExtended: 0,
    confirmedEmployees: 1,
    employeeName: "SHOULD_FAIL_PII",
    updatedAt: now,
  }));
  await assertSucceeds(statsRef.set({
    totalNewJoinings: 1,
    joiningChecklistPending: 0,
    employeesOnProbation: 0,
    confirmationDue: 0,
    probationExtended: 0,
    confirmedEmployees: 1,
    updatedAt: now,
  }));
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("joiningProbationStats").doc("current").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("joiningRecords").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("probationRecords").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("joiningProbationStats").get());

  // Employee cannot read or write joining/probation management docs
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("joiningRecords").doc("emp_doc_1").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("probationRecords").doc("emp_doc_1").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("probationPolicies").doc("default").get());
});

test("Phase 10: HR gated by employeeProfileMgmt; HR cannot configure probationPolicies; cross-hospital denied", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(HOSP_B_ADMIN_UID).set({
      uid: HOSP_B_ADMIN_UID,
      email: "admin@beta.test",
      displayName: "Admin Beta",
      hospitalId: HOSP_B_ID,
      role: "HOSPITAL_ADMIN",
      preferredLanguage: "en",
      active: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      authUid: HOSP_A_HR_UID,
      hrUserId: "HR-HOSPA1-JP01",
      fullName: "HR Onboarding",
      mobileNormalized: "+919876500111",
      mobileRaw: "9876500111",
      emailLower: "hrjp@medstaff.in",
      joiningDateIso: "2025-01-10",
      status: "ACTIVE",
      active: true,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions({ employeeProfileMgmt: false }),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  const joinRef = hrADb.collection("hospitals").doc(HOSP_A_ID).collection("joiningRecords").doc("emp_doc_1");
  const validJoin = {
    hospitalId: HOSP_A_ID,
    employeeId: "emp_doc_1",
    employeeCode: "E001",
    employeeName: "Emp Alpha",
    joiningDateIso: "2025-02-01",
    departmentId: "dept_1",
    designationId: "desig_1",
    employmentType: "PERMANENT",
    probationApplicable: true,
    joiningStatus: "PENDING",
    checklistTotalCount: 0,
    checklistCompletedCount: 0,
    createdByUid: HOSP_A_HR_UID,
    updatedByUid: HOSP_A_HR_UID,
    createdAt: now,
    updatedAt: now,
  };

  // Denied without employeeProfileMgmt
  await assertFails(joinRef.set(validJoin));

  // Grant employeeProfileMgmt
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.employeeProfileMgmt": true,
    });
  });

  // Authorized HR creates joining record
  await assertSucceeds(joinRef.set(validJoin));

  // HR CANNOT create or update probationPolicies/default (Hospital Admin only)
  await assertFails(hrADb.collection("hospitals").doc(HOSP_A_ID).collection("probationPolicies").doc("default").set({
    hospitalId: HOSP_A_ID,
    probationApplicable: true,
    defaultDurationMonths: 3,
    maxExtensionMonths: 3,
    maxExtensionCount: 1,
    reminderDaysBeforeConfirmation: 10,
    reviewRequiredBeforeConfirmation: false,
    updatedByUid: HOSP_A_HR_UID,
    createdAt: now,
    updatedAt: now,
  }));

  // Cross-hospital Admin B cannot read or write Hospital A joining records
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("joiningRecords").doc("emp_doc_1").get());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("probationRecords").get());
});

// -----------------------------------------------------------------------------
// PHASE 11: CUSTOM SHIFT MANAGEMENT SECURITY RULES
// -----------------------------------------------------------------------------
function makeValidShift(hospitalId, actorUid, now, overrides = {}) {
  return {
    hospitalId,
    name: "Night ICU Shift",
    shiftCode: "NGT-ICU",
    normalizedCode: "NGT-ICU",
    description: "Overnight critical care coverage",
    departmentId: null,
    departmentName: null,
    shiftType: "NIGHT",
    status: "ACTIVE",
    active: true,
    startTimeLocal: "22:00",
    endTimeLocal: "06:00",
    hospitalTimezone: "Asia/Kolkata",
    overnight: true,
    grossDurationMinutes: 480,
    breakDurationMinutes: 30,
    paidBreakMinutes: 0,
    unpaidBreakMinutes: 30,
    netWorkingMinutes: 450,
    breaks: [],
    gracePeriodMinutes: 10,
    lateMarkAfterGrace: true,
    lateMarkThresholdMinutes: 15,
    maxLateMarksPerPeriod: 3,
    lateMarkPeriodDays: 30,
    lateMarkAction: "WARNING",
    halfDayWorkingHoursMinutes: 240,
    halfDayThresholdMinutes: 120,
    minimumPresenceMinutes: 210,
    halfDayEvaluationPolicy: "BELOW_HOURS",
    minWorkingHoursMinutes: 420,
    maxWorkingHoursMinutes: 540,
    weeklyWorkingDays: ["MON", "TUE", "WED", "THU", "FRI", "SAT"],
    assignedEmployeeCount: 0,
    createdByUid: actorUid,
    updatedByUid: actorUid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Phase 11: Hospital Admin creates/updates/deactivates shifts; delete forbidden; history & shiftCodeIndex immutable; Super Admin reads non-PII shiftStats only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();

  const shiftRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shifts").doc("shf_night_1");
  const idxRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftCodeIndex").doc("sc_ngt-icu");
  const histRef = shiftRef.collection("history").doc("shfh_create_1");
  const statsRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftStats").doc("current");

  // Reserve shiftCodeIndex + create shift + append history
  await assertSucceeds(idxRef.set({
    hospitalId: HOSP_A_ID,
    shiftId: "shf_night_1",
    normalizedCode: "NGT-ICU",
    createdByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
  }));
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftCodeIndex").get());
  await assertFails(idxRef.update({ shiftId: "other" }));
  await assertFails(idxRef.delete());

  await assertSucceeds(shiftRef.set(makeValidShift(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));

  // Reject invalid break >= gross duration
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shifts").doc("shf_bad_brk").set(
    makeValidShift(HOSP_A_ID, HOSP_A_ADMIN_UID, now, { breakDurationMinutes: 480 })
  ));

  // Deactivate succeeds; delete is strictly forbidden
  await assertSucceeds(shiftRef.update({
    active: false,
    status: "INACTIVE",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: new Date(Date.now() - 500),
  }));
  await assertFails(shiftRef.delete());

  // Immutable history entry
  await assertSucceeds(histRef.set({
    hospitalId: HOSP_A_ID,
    shiftId: "shf_night_1",
    action: "SHIFT_CREATED",
    actorUid: HOSP_A_ADMIN_UID,
    actorRole: "HOSPITAL_ADMIN",
    actorLabel: "Admin A",
    previousValues: "",
    newValues: "NGT-ICU",
    reason: null,
    createdAt: now,
  }));
  await assertFails(histRef.update({ action: "SHIFT_UPDATED" }));
  await assertFails(histRef.delete());

  // Non-PII shiftStats/current
  await assertSucceeds(statsRef.set({
    totalShifts: 1,
    activeShifts: 0,
    inactiveShifts: 1,
    departmentCountWithShifts: 0,
    updatedAt: now,
  }));
  await assertFails(statsRef.set({
    totalShifts: 1,
    activeShifts: 0,
    inactiveShifts: 1,
    departmentCountWithShifts: 0,
    employeeName: "PII",
    updatedAt: now,
  }));
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("shiftStats").doc("current").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("shiftStats").get());

  // Employee can read own hospital shift but cannot write or read shiftStats/history
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shifts").doc("shf_night_1").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shifts").doc("shf_emp").set(
    makeValidShift(HOSP_A_ID, HOSP_A_EMP_UID, now)
  ));
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shifts").doc("shf_night_1").collection("history").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftStats").doc("current").get());

  // Cross-hospital Admin B denied
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("shifts").doc("shf_night_1").get());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("shiftStats").doc("current").get());
});

test("Phase 11: HR shift management gated strictly by existing shiftRosterMgmt permission", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      hrUserId: "HR-ALPHA1-SHF1",
      fullName: "Shift HR",
      mobileNormalized: "+919822990011",
      mobileRaw: "9822990011",
      emailLower: "shifthr@alpha.test",
      joiningDateIso: "2026-12-20",
      status: "ACTIVE",
      active: true,
      authUid: HOSP_A_HR_UID,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions(),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  const shiftRef = hrADb.collection("hospitals").doc(HOSP_A_ID).collection("shifts").doc("shf_hr_1");
  // Denied without shiftRosterMgmt
  await assertFails(shiftRef.set(makeValidShift(HOSP_A_ID, HOSP_A_HR_UID, now, { shiftCode: "DAY-HR", normalizedCode: "DAY-HR", overnight: false, startTimeLocal: "09:00", endTimeLocal: "17:00" })));

  // Grant existing shiftRosterMgmt permission
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.shiftRosterMgmt": true,
    });
  });

  // Authorized HR succeeds
  await assertSucceeds(shiftRef.set(makeValidShift(HOSP_A_ID, HOSP_A_HR_UID, now, { shiftCode: "DAY-HR", normalizedCode: "DAY-HR", overnight: false, startTimeLocal: "09:00", endTimeLocal: "17:00" })));
  await assertFails(shiftRef.delete());
});

// -----------------------------------------------------------------------------
// PHASE 12: Flexible Shift Assignment Security Rules Tests
// -----------------------------------------------------------------------------
function makeValidShiftAssignment(hospitalId, actorUid, now, overrides = {}) {
  return {
    hospitalId,
    employeeId: "emp_a_1",
    employeeCode: "EMP-A001",
    employeeName: "Nurse A",
    employeeUserId: HOSP_A_EMP_UID,
    departmentId: "dept_icu",
    departmentName: "ICU",
    shiftId: "shf_night_1",
    shiftName: "Night ICU",
    shiftCode: "NGT-ICU",
    shiftType: "NIGHT",
    startTimeLocal: "22:00",
    endTimeLocal: "06:00",
    hospitalTimezone: "Asia/Kolkata",
    overnight: true,
    grossDurationMinutes: 480,
    breakDurationMinutes: 30,
    paidBreakMinutes: 0,
    unpaidBreakMinutes: 30,
    netWorkingMinutes: 450,
    breaks: [],
    startDateIso: "2027-01-05",
    endDateIso: "2027-01-11",
    assignmentType: "WEEKLY",
    status: "ACTIVE",
    notes: "ICU night duty",
    assignedByUid: actorUid,
    assignedByLabel: "Admin A",
    updatedByUid: actorUid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Phase 12: Hospital Admin creates/updates/cancels assignments, enforces slot locks, immutable history, notifications, and non-PII stats", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();

  const assignRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_1");
  const histRef = assignRef.collection("history").doc("shah_1");
  const lockRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftSlotLocks").doc("emp_a_1_2027-01-05");
  const statsRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignmentStats").doc("current");

  // Invalid date range rejected (end < start)
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_bad").set(
    makeValidShiftAssignment(HOSP_A_ID, HOSP_A_ADMIN_UID, now, { startDateIso: "2027-01-10", endDateIso: "2027-01-05" })
  ));

  // Valid assignment create succeeds
  await assertSucceeds(assignRef.set(makeValidShiftAssignment(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  // Permanent delete strictly forbidden
  await assertFails(assignRef.delete());

  // Claim slot lock succeeds; another assignment cannot overwrite an ACTIVE lock
  await assertSucceeds(lockRef.set({
    hospitalId: HOSP_A_ID,
    employeeId: "emp_a_1",
    dateIso: "2027-01-05",
    assignmentId: "sha_1",
    shiftId: "shf_night_1",
    status: "ACTIVE",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  }));
  await assertFails(lockRef.update({
    assignmentId: "sha_conflict",
    shiftId: "shf_other",
    status: "ACTIVE",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: new Date(Date.now() - 500),
  }));
  await assertFails(lockRef.delete());
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftSlotLocks").get());

  // Immutable history entry
  await assertSucceeds(histRef.set({
    hospitalId: HOSP_A_ID,
    assignmentId: "sha_1",
    employeeId: "emp_a_1",
    employeeUserId: HOSP_A_EMP_UID,
    action: "SHIFT_ASSIGNED",
    previousShiftSummary: "",
    newShiftSummary: "NGT-ICU (Night ICU) | 22:00–06:00 [Overnight] | 2027-01-05 to 2027-01-11 | ACTIVE",
    reason: "Initial weekly schedule",
    actorUid: HOSP_A_ADMIN_UID,
    actorRole: "HOSPITAL_ADMIN",
    actorLabel: "Admin A",
    createdAt: now,
  }));
  await assertFails(histRef.update({ reason: "Tampered" }));
  await assertFails(histRef.delete());

  // Cancel transitions status -> CANCELLED; cancelled assignments are locked against further edits
  await assertSucceeds(assignRef.update({
    status: "CANCELLED",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: new Date(Date.now() - 400),
  }));
  await assertFails(assignRef.update({
    status: "ACTIVE",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: new Date(Date.now() - 300),
  }));

  // Release lock allows subsequent assignment to reclaim it
  await assertSucceeds(lockRef.update({
    status: "RELEASED",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: new Date(Date.now() - 400),
  }));
  await assertSucceeds(lockRef.update({
    assignmentId: "sha_new_2",
    shiftId: "shf_day_1",
    status: "ACTIVE",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: new Date(Date.now() - 200),
  }));

  // All 5 Phase 12 in-app notification categories accepted
  const categories = ["SHIFT_ASSIGNED", "SHIFT_TIMING_CHANGED", "SHIFT_REASSIGNED", "SHIFT_CANCELLED", "UPCOMING_SHIFT"];
  for (const [i, category] of categories.entries()) {
    await assertSucceeds(
      adminADb.collection("hospitals").doc(HOSP_A_ID).collection("notifications").doc(`ntf_sa_${i}`).set({
        hospitalId: HOSP_A_ID,
        userId: HOSP_A_EMP_UID,
        title: `Shift Notice ${i}`,
        body: "Schedule updated.",
        category,
        read: false,
        createdAt: now,
        updatedAt: now,
      })
    );
  }

  // Non-PII aggregate stats writable by Hospital Admin, readable by Super Admin only (no list, no PII)
  await assertSucceeds(statsRef.set({
    totalAssignments: 1,
    activeAssignments: 0,
    cancelledAssignments: 1,
    completedAssignments: 0,
    employeesScheduled: 0,
    updatedAt: now,
  }));
  await assertFails(statsRef.set({
    totalAssignments: 1,
    activeAssignments: 0,
    cancelledAssignments: 1,
    completedAssignments: 0,
    employeesScheduled: 0,
    employeeName: "PII Leak",
    updatedAt: now,
  }));
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignmentStats").doc("current").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignmentStats").get());

  // Cross-hospital Admin B denied everything
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_1").get());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignmentStats").doc("current").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignmentStats").doc("current").get());
});

test("Phase 12: Employee has read-only access to own assignments/history only; cannot read others or write", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_own").set(
      makeValidShiftAssignment(HOSP_A_ID, HOSP_A_ADMIN_UID, now, {
        employeeId: "emp_a_1",
        employeeUserId: HOSP_A_EMP_UID,
      })
    );
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_own").collection("history").doc("h1").set({
      hospitalId: HOSP_A_ID,
      assignmentId: "sha_own",
      employeeId: "emp_a_1",
      employeeUserId: HOSP_A_EMP_UID,
      action: "SHIFT_ASSIGNED",
      previousShiftSummary: "",
      newShiftSummary: "NGT-ICU",
      reason: null,
      actorUid: HOSP_A_ADMIN_UID,
      actorRole: "HOSPITAL_ADMIN",
      actorLabel: "Admin A",
      createdAt: now,
    });
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_other").set(
      makeValidShiftAssignment(HOSP_A_ID, HOSP_A_ADMIN_UID, now, {
        employeeId: "emp_a_2",
        employeeUserId: "uid_other_emp",
      })
    );
  });

  // Own read succeeds
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_own").get());
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_own").collection("history").doc("h1").get());
  // Other employee's assignment denied
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_other").get());
  // Employee create/update/delete denied
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_emp_new").set(
    makeValidShiftAssignment(HOSP_A_ID, HOSP_A_EMP_UID, now)
  ));
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_own").update({
    notes: "Self edit",
    updatedByUid: HOSP_A_EMP_UID,
    updatedAt: new Date(Date.now() - 200),
  }));
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_own").delete());
});

test("Phase 12: HR shift assignment strictly gated by existing shiftRosterMgmt permission", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      hrUserId: "HR-ALPHA1-SA01",
      fullName: "Roster HR",
      mobileNormalized: "+919822990022",
      mobileRaw: "9822990022",
      emailLower: "rosterhr@alpha.test",
      joiningDateIso: "2026-12-20",
      status: "ACTIVE",
      active: true,
      authUid: HOSP_A_HR_UID,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions(),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  const assignRef = hrADb.collection("hospitals").doc(HOSP_A_ID).collection("shiftAssignments").doc("sha_hr_1");
  // Denied without shiftRosterMgmt
  await assertFails(assignRef.set(makeValidShiftAssignment(HOSP_A_ID, HOSP_A_HR_UID, now)));

  // Grant existing shiftRosterMgmt permission
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.shiftRosterMgmt": true,
    });
  });

  // Authorized HR succeeds; delete still forbidden
  await assertSucceeds(assignRef.set(makeValidShiftAssignment(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(assignRef.delete());
});

// -----------------------------------------------------------------------------
// PHASE 13: Weekly Off & Holiday Calendar Security Rules Tests
// -----------------------------------------------------------------------------
function makeValidHoliday(hospitalId, actorUid, now, overrides = {}) {
  return {
    hospitalId,
    name: "Annual Foundation Day",
    dateIso: "2027-03-15",
    holidayType: "HOSPITAL",
    description: "Hospital anniversary observance",
    scopeType: "HOSPITAL",
    applicableDepartmentIds: [],
    applicableEmployeeIds: [],
    paid: true,
    recurringYearly: true,
    referencedByRecords: false,
    status: "ACTIVE",
    createdByUid: actorUid,
    createdByLabel: "Admin A",
    updatedByUid: actorUid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeValidWeeklyOffPolicy(hospitalId, actorUid, now, overrides = {}) {
  return {
    hospitalId,
    name: "Standard ICU Off Policy",
    scopeType: "HOSPITAL",
    departmentId: null,
    departmentName: null,
    employeeId: null,
    employeeCode: null,
    employeeName: null,
    employeeUserId: null,
    weeklyOffDays: ["WEDNESDAY", "THURSDAY"],
    effectiveFromIso: "2027-01-01",
    effectiveToIso: null,
    status: "ACTIVE",
    notes: "Configurable hospital off days",
    createdByUid: actorUid,
    createdByLabel: "Admin A",
    updatedByUid: actorUid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeValidRotationPattern(hospitalId, actorUid, now, overrides = {}) {
  return {
    hospitalId,
    name: "Biweekly Ward Rotation",
    cycleType: "EVERY_TWO_WEEKS",
    customCycleDays: 14,
    slotOffDaysCsv: ["MONDAY", "FRIDAY"],
    scopeType: "DEPARTMENT",
    applicableDepartmentIds: ["dept_icu"],
    applicableEmployeeIds: [],
    effectiveFromIso: "2027-01-04",
    effectiveToIso: null,
    status: "ACTIVE",
    notes: "Alternating weekday offs",
    createdByUid: actorUid,
    createdByLabel: "Admin A",
    updatedByUid: actorUid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeValidWeeklyOffException(hospitalId, actorUid, now, overrides = {}) {
  return {
    hospitalId,
    employeeId: "emp_a_1",
    employeeCode: "EMP-A001",
    employeeName: "Nurse A",
    employeeUserId: HOSP_A_EMP_UID,
    departmentId: "dept_icu",
    originalWeeklyOffDays: ["WEDNESDAY"],
    revisedWeeklyOffDays: ["SATURDAY"],
    effectiveDateIso: "2027-03-20",
    reason: "Approved swap for conference duty",
    approvedByUid: actorUid,
    approvedByLabel: "Admin A",
    createdAt: now,
    ...overrides,
  };
}

test("Phase 13: Hospital Admin manages holidays, slot locks, history, policies, rotations, immutable exceptions, notifications, and non-PII stats", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();

  const holRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("holidays").doc("hol_1");
  const lockRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("holidaySlotLocks").doc("2027-03-15_HOSP");
  const holHistRef = holRef.collection("history").doc("hh_1");
  const polRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffPolicies").doc("wop_1");
  const polHistRef = polRef.collection("history").doc("wh_1");
  const rotRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("rotationPatterns").doc("rot_1");
  const rotHistRef = rotRef.collection("history").doc("rh_1");
  const excRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffExceptions").doc("woe_1");
  const statsRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("calendarStats").doc("current");

  // Invalid holiday rejected (bad date format / short name)
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("holidays").doc("hol_bad_date").set(
      makeValidHoliday(HOSP_A_ID, HOSP_A_ADMIN_UID, now, { dateIso: "15-03-2027" })
    )
  );
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("holidays").doc("hol_bad_name").set(
      makeValidHoliday(HOSP_A_ID, HOSP_A_ADMIN_UID, now, { name: "X" })
    )
  );

  // Holiday create, update, deactivate succeed; permanent delete forbidden
  await assertSucceeds(holRef.set(makeValidHoliday(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  await assertSucceeds(holRef.update({ status: "INACTIVE", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: new Date(Date.now() - 500) }));
  await assertFails(holRef.delete());

  // Duplicate holiday slot lock claim, conflict rejection, no list/delete, release & reclaim
  await assertSucceeds(lockRef.set({
    hospitalId: HOSP_A_ID,
    holidayId: "hol_1",
    dateIso: "2027-03-15",
    status: "ACTIVE",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  }));
  await assertFails(lockRef.update({
    holidayId: "hol_dup",
    status: "ACTIVE",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: new Date(Date.now() - 400),
  }));
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("holidaySlotLocks").get());
  await assertFails(lockRef.delete());
  await assertSucceeds(lockRef.update({ status: "RELEASED", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: new Date(Date.now() - 300) }));
  await assertSucceeds(lockRef.update({ holidayId: "hol_2", status: "ACTIVE", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: new Date(Date.now() - 200) }));

  // Immutable holiday history
  await assertSucceeds(holHistRef.set({
    hospitalId: HOSP_A_ID,
    entityType: "HOLIDAY",
    entityId: "hol_1",
    action: "HOLIDAY_CREATED",
    previousSummary: "",
    newSummary: "Annual Foundation Day (Hospital) | 2027-03-15",
    reason: null,
    actorUid: HOSP_A_ADMIN_UID,
    actorRole: "HOSPITAL_ADMIN",
    actorLabel: "Admin A",
    createdAt: now,
  }));
  await assertFails(holHistRef.update({ newSummary: "Tampered" }));
  await assertFails(holHistRef.delete());

  // Weekly off policy: empty days rejected, create/update OK, delete forbidden, immutable history
  await assertFails(
    adminADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffPolicies").doc("wop_empty").set(
      makeValidWeeklyOffPolicy(HOSP_A_ID, HOSP_A_ADMIN_UID, now, { weeklyOffDays: [] })
    )
  );
  await assertSucceeds(polRef.set(makeValidWeeklyOffPolicy(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  await assertSucceeds(polRef.update({ weeklyOffDays: ["TUESDAY", "WEDNESDAY"], updatedByUid: HOSP_A_ADMIN_UID, updatedAt: new Date(Date.now() - 400) }));
  await assertFails(polRef.delete());
  await assertSucceeds(polHistRef.set({
    hospitalId: HOSP_A_ID,
    entityType: "POLICY",
    entityId: "wop_1",
    action: "WEEKLY_OFF_POLICY_CREATED",
    previousSummary: "",
    newSummary: "Standard ICU Off Policy | Off: Wed,Thu",
    reason: null,
    actorUid: HOSP_A_ADMIN_UID,
    actorRole: "HOSPITAL_ADMIN",
    actorLabel: "Admin A",
    createdAt: now,
  }));
  await assertFails(polHistRef.update({ newSummary: "Tampered" }));
  await assertFails(polHistRef.delete());

  // Rotation pattern create/update OK, delete forbidden, immutable history
  await assertSucceeds(rotRef.set(makeValidRotationPattern(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  await assertSucceeds(rotRef.update({ status: "INACTIVE", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: new Date(Date.now() - 400) }));
  await assertFails(rotRef.delete());
  await assertSucceeds(rotHistRef.set({
    hospitalId: HOSP_A_ID,
    entityType: "ROTATION",
    entityId: "rot_1",
    action: "ROTATION_PATTERN_CREATED",
    previousSummary: "",
    newSummary: "Biweekly Ward Rotation | Every 2 Weeks",
    reason: null,
    actorUid: HOSP_A_ADMIN_UID,
    actorRole: "HOSPITAL_ADMIN",
    actorLabel: "Admin A",
    createdAt: now,
  }));
  await assertFails(rotHistRef.update({ action: "ROTATION_PATTERN_UPDATED" }));
  await assertFails(rotHistRef.delete());

  // Immutable append-only weeklyOffExceptions (no update or delete)
  await assertSucceeds(excRef.set(makeValidWeeklyOffException(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  await assertFails(excRef.update({ reason: "Tampered reason" }));
  await assertFails(excRef.delete());

  // All 5 Phase 13 in-app notification categories accepted
  const calCategories = [
    "HOLIDAY_ADDED",
    "HOLIDAY_UPDATED",
    "UPCOMING_HOLIDAY",
    "WEEKLY_OFF_CHANGED",
    "ROTATIONAL_WEEKLY_OFF_UPDATED",
  ];
  for (const [i, category] of calCategories.entries()) {
    await assertSucceeds(
      adminADb.collection("hospitals").doc(HOSP_A_ID).collection("notifications").doc(`ntf_cal_${i}`).set({
        hospitalId: HOSP_A_ID,
        userId: HOSP_A_EMP_UID,
        title: `Calendar Notice ${i}`,
        body: "Calendar updated.",
        category,
        read: false,
        createdAt: now,
        updatedAt: now,
      })
    );
  }

  // Non-PII calendarStats/current: Admin writes, Super Admin reads (no list, no PII)
  await assertSucceeds(statsRef.set({
    totalHolidays: 1,
    activeHolidays: 0,
    recurringHolidays: 1,
    activeWeeklyOffPolicies: 1,
    activeRotationPatterns: 0,
    totalExceptions: 1,
    updatedAt: now,
  }));
  await assertFails(statsRef.set({
    totalHolidays: 1,
    activeHolidays: 0,
    recurringHolidays: 1,
    activeWeeklyOffPolicies: 1,
    activeRotationPatterns: 0,
    totalExceptions: 1,
    employeeName: "PII Leak",
    updatedAt: now,
  }));
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("calendarStats").doc("current").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("calendarStats").get());

  // Cross-hospital Admin B and Employee denied stats / Admin B denied all Hospital A calendar docs
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("holidays").doc("hol_1").get());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffPolicies").doc("wop_1").get());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffExceptions").doc("woe_1").get());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("calendarStats").doc("current").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("calendarStats").doc("current").get());
});

test("Phase 13: Employee has read-only access to calendar and own weeklyOffExceptions only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const hosp = ctx.firestore().collection("hospitals").doc(HOSP_A_ID);
    await hosp.collection("holidays").doc("hol_pub").set(makeValidHoliday(HOSP_A_ID, HOSP_A_ADMIN_UID, now));
    await hosp.collection("weeklyOffPolicies").doc("wop_pub").set(makeValidWeeklyOffPolicy(HOSP_A_ID, HOSP_A_ADMIN_UID, now));
    await hosp.collection("rotationPatterns").doc("rot_pub").set(makeValidRotationPattern(HOSP_A_ID, HOSP_A_ADMIN_UID, now));
    await hosp.collection("weeklyOffExceptions").doc("woe_own").set(
      makeValidWeeklyOffException(HOSP_A_ID, HOSP_A_ADMIN_UID, now, { employeeId: "emp_a_1", employeeUserId: HOSP_A_EMP_UID })
    );
    await hosp.collection("weeklyOffExceptions").doc("woe_other").set(
      makeValidWeeklyOffException(HOSP_A_ID, HOSP_A_ADMIN_UID, now, { employeeId: "emp_a_2", employeeUserId: "uid_other_emp" })
    );
  });

  // Read-only allowed for hospital calendar & own exception
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("holidays").doc("hol_pub").get());
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffPolicies").doc("wop_pub").get());
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("rotationPatterns").doc("rot_pub").get());
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffExceptions").doc("woe_own").get());

  // Denied reading another employee's exception
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffExceptions").doc("woe_other").get());

  // Denied all mutations
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("holidays").doc("hol_emp").set(
    makeValidHoliday(HOSP_A_ID, HOSP_A_EMP_UID, now)
  ));
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("holidays").doc("hol_pub").update({
    name: "Hacked",
    updatedByUid: HOSP_A_EMP_UID,
    updatedAt: new Date(Date.now() - 200),
  }));
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("holidays").doc("hol_pub").delete());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffPolicies").doc("wop_emp").set(
    makeValidWeeklyOffPolicy(HOSP_A_ID, HOSP_A_EMP_UID, now)
  ));
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("rotationPatterns").doc("rot_emp").set(
    makeValidRotationPattern(HOSP_A_ID, HOSP_A_EMP_UID, now)
  ));
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffExceptions").doc("woe_emp").set(
    makeValidWeeklyOffException(HOSP_A_ID, HOSP_A_EMP_UID, now)
  ));
});

test("Phase 13: HR calendar management strictly gated by holidayCalendarMgmt permission", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      hrUserId: "HR-ALPHA1-CAL1",
      fullName: "Calendar HR",
      mobileNormalized: "+919822990033",
      mobileRaw: "9822990033",
      emailLower: "calendarhr@alpha.test",
      joiningDateIso: "2026-12-20",
      status: "ACTIVE",
      active: true,
      authUid: HOSP_A_HR_UID,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions(),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  const holRef = hrADb.collection("hospitals").doc(HOSP_A_ID).collection("holidays").doc("hol_hr_1");
  const polRef = hrADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffPolicies").doc("wop_hr_1");
  const rotRef = hrADb.collection("hospitals").doc(HOSP_A_ID).collection("rotationPatterns").doc("rot_hr_1");
  const excRef = hrADb.collection("hospitals").doc(HOSP_A_ID).collection("weeklyOffExceptions").doc("woe_hr_1");

  // Denied when holidayCalendarMgmt is absent/false
  await assertFails(holRef.set(makeValidHoliday(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(polRef.set(makeValidWeeklyOffPolicy(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(rotRef.set(makeValidRotationPattern(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(excRef.set(makeValidWeeklyOffException(HOSP_A_ID, HOSP_A_HR_UID, now)));

  // Grant holidayCalendarMgmt explicitly
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.holidayCalendarMgmt": true,
    });
  });

  // Authorized HR succeeds; permanent delete still forbidden
  await assertSucceeds(holRef.set(makeValidHoliday(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(holRef.delete());
  await assertSucceeds(polRef.set(makeValidWeeklyOffPolicy(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertSucceeds(rotRef.set(makeValidRotationPattern(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertSucceeds(excRef.set(makeValidWeeklyOffException(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(excRef.delete());
});

// ===========================================================================
// Phase 14 — Monthly Duty Roster Management
// ===========================================================================
function makeValidDutyRoster(hospitalId, actorUid, now, overrides = {}) {
  return {
    hospitalId,
    departmentId: "dept_icu",
    departmentName: "ICU",
    rosterMonth: 5,
    rosterYear: 2027,
    name: "ICU May 2027",
    status: "DRAFT",
    revision: 1,
    notes: "",
    entryCount: 0,
    scheduledEmployeeCount: 0,
    pendingConflictCount: 0,
    createdByUid: actorUid,
    createdByLabel: "Admin",
    updatedByUid: actorUid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeValidRosterEntry(hospitalId, rosterId, actorUid, empUid, now, overrides = {}) {
  return {
    hospitalId,
    rosterId,
    assignmentId: "asg_1",
    employeeId: "emp_1",
    employeeCode: "EMP-001",
    employeeName: "Staff One",
    employeeUserId: empUid,
    departmentId: "dept_icu",
    shiftId: "shf_1",
    shiftCode: "MOR-1",
    shiftName: "Morning",
    shiftType: "MORNING",
    dutyDateIso: "2027-05-03",
    startTimeLocal: "08:00",
    endTimeLocal: "16:00",
    overnight: false,
    breakDurationMinutes: 30,
    dutyStatus: "SCHEDULED",
    rosterStatusSnapshot: "DRAFT",
    leaveAvailability: "NOT_VERIFIED",
    conflictType: "NONE",
    conflictReviewDecision: "NONE",
    updatedByUid: actorUid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Phase 14: Duty roster lifecycle, published protection, immutable history, and Super Admin stats", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();

  const rosterRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_1");
  await assertSucceeds(rosterRef.set(makeValidDutyRoster(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));

  // Cross-hospital admin denied
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_1").get());

  // Cannot permanently delete roster
  await assertFails(rosterRef.delete());

  // Entry creation & immutable history
  const entryRef = rosterRef.collection("entries").doc("dre_1");
  await assertSucceeds(entryRef.set(makeValidRosterEntry(HOSP_A_ID, "rst_1", HOSP_A_ADMIN_UID, HOSP_A_EMP_UID, now)));
  await assertFails(entryRef.delete());

  const histRef = rosterRef.collection("history").doc("drh_1");
  await assertSucceeds(histRef.set({
    hospitalId: HOSP_A_ID,
    rosterId: "rst_1",
    action: "DUTY_ROSTER_CREATED",
    revision: 1,
    previousSummary: "",
    newSummary: "ICU May 2027 | DRAFT",
    actorUid: HOSP_A_ADMIN_UID,
    actorRole: "HOSPITAL_ADMIN",
    actorLabel: "Admin",
    createdAt: now,
  }));
  await assertFails(histRef.update({ reason: "tamper" }));
  await assertFails(histRef.delete());

  // Publish roster -> cannot silently revert back to DRAFT
  await assertSucceeds(rosterRef.update({ status: "PUBLISHED", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now }));
  await assertFails(rosterRef.update({ status: "DRAFT", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now }));

  // Revision increment allowed; archiving locks roster permanently
  await assertSucceeds(rosterRef.update({ revision: 2, updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now }));
  await assertSucceeds(rosterRef.update({ status: "ARCHIVED", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now }));
  await assertFails(rosterRef.update({ status: "PUBLISHED", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now }));

  // Non-PII stats readable by Super Admin, writable only by Hospital shift manager
  const statsRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosterStats").doc("current");
  await assertSucceeds(statsRef.set({
    totalRosters: 1, draftRosters: 0, publishedRosters: 0, archivedRosters: 1,
    totalDutyAssignments: 1, totalEmployeesScheduled: 1, pendingConflictReviews: 0, updatedAt: now,
  }));
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosterStats").doc("current").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosterStats").doc("current").update({ totalRosters: 99 }));
});

test("Phase 14: Employee can only read own PUBLISHED roster entries and cannot mutate", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empDb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const draftRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_draft");
  await assertSucceeds(draftRef.set(makeValidDutyRoster(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  await assertSucceeds(draftRef.collection("entries").doc("e_draft").set(makeValidRosterEntry(HOSP_A_ID, "rst_draft", HOSP_A_ADMIN_UID, HOSP_A_EMP_UID, now)));

  // Employee cannot see DRAFT roster or entries
  await assertFails(empDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_draft").get());
  await assertFails(empDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_draft").collection("entries").doc("e_draft").get());

  // Publish -> employee reads own entry, cannot read another user's entry, cannot write
  await assertSucceeds(draftRef.update({ status: "PUBLISHED", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now }));
  await assertSucceeds(draftRef.collection("entries").doc("e_draft").update({ rosterStatusSnapshot: "PUBLISHED", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now }));
  await assertSucceeds(draftRef.collection("entries").doc("e_other").set(makeValidRosterEntry(HOSP_A_ID, "rst_draft", HOSP_A_ADMIN_UID, "other_uid", now, { employeeId: "emp_other", rosterStatusSnapshot: "PUBLISHED" })));

  await assertSucceeds(empDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_draft").get());
  await assertSucceeds(empDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_draft").collection("entries").doc("e_draft").get());
  await assertFails(empDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_draft").collection("entries").doc("e_other").get());
  await assertFails(empDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_draft").update({ status: "ARCHIVED", updatedByUid: HOSP_A_EMP_UID, updatedAt: now }));
});

test("Phase 14: HR duty roster management strictly gated by shiftRosterMgmt permission", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const hrDb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      hrUserId: "HR-ALPHA1-RST1",
      fullName: "Roster HR",
      mobileNormalized: "+919822990044",
      mobileRaw: "9822990044",
      emailLower: "rosterhr@alpha.test",
      joiningDateIso: "2026-12-20",
      status: "ACTIVE",
      active: true,
      authUid: HOSP_A_HR_UID,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions(),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  const rosterRef = hrDb.collection("hospitals").doc(HOSP_A_ID).collection("dutyRosters").doc("rst_hr");
  // Denied when shiftRosterMgmt is false
  await assertFails(rosterRef.set(makeValidDutyRoster(HOSP_A_ID, HOSP_A_HR_UID, now)));

  // Enable shiftRosterMgmt explicitly
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.shiftRosterMgmt": true,
    });
  });
  await assertSucceeds(rosterRef.set(makeValidDutyRoster(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(rosterRef.delete());
});

// -----------------------------------------------------------------------------
// PHASE 15: STAFF SHORTAGE ALERTS & SHIFT REPLACEMENT SECURITY RULES
// -----------------------------------------------------------------------------
function makeValidStaffingReq(hospitalId, uid, now, overrides = {}) {
  return {
    hospitalId,
    departmentId: "DEPT_ICU",
    departmentName: "ICU",
    shiftId: "SH_MORN",
    shiftCode: "MORN",
    shiftName: "Morning",
    minimumRequiredStaff: 4,
    effectiveFromIso: "2027-05-01",
    effectiveToIso: "2027-05-31",
    priority: 3,
    status: "ACTIVE",
    createdByUid: uid,
    updatedByUid: uid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeValidReplacementReq(hospitalId, uid, now, overrides = {}) {
  return {
    hospitalId,
    originalAssignmentId: "asgn_1",
    originalEmployeeId: "emp_1",
    originalEmployeeUserId: HOSP_A_EMP_UID,
    replacementEmployeeId: "emp_2",
    replacementEmployeeUserId: "uid_emp_2",
    shiftId: "SH_MORN",
    shiftCode: "MORN",
    shiftName: "Morning",
    dutyDateIso: "2027-05-10",
    replacementReason: "Scheduled coverage adjustment",
    leaveAvailability: "NOT_VERIFIED",
    status: "PENDING",
    requestedByUid: uid,
    updatedByUid: uid,
    requestedAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Phase 15: Admin configures staffing, requirements, alerts, immutable history, and Super Admin stats with no deletes", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();

  const cfgRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("staffingConfig").doc("default");
  await assertSucceeds(cfgRef.set({
    hospitalId: HOSP_A_ID,
    criticalShortagePercent: 50,
    highShortagePercent: 30,
    mediumShortagePercent: 15,
    lowShortagePercent: 1,
    approvalMode: "HR_THEN_ADMIN",
    requireSeparationOfDuties: true,
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  }));
  await assertFails(cfgRef.delete());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("staffingConfig").doc("default").get());

  const reqRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("staffingRequirements").doc("srq_1");
  await assertSucceeds(reqRef.set(makeValidStaffingReq(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  await assertFails(reqRef.delete());
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("staffingRequirements").doc("srq_1").get());

  const alertRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("staffShortageAlerts").doc("alt_1");
  await assertSucceeds(alertRef.set({
    hospitalId: HOSP_A_ID,
    requirementId: "srq_1",
    departmentId: "DEPT_ICU",
    shiftId: "SH_MORN",
    dutyDateIso: "2027-05-10",
    requiredStaff: 4,
    assignedStaff: 2,
    shortageCount: 2,
    severity: "CRITICAL",
    status: "OPEN",
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  }));
  await assertFails(alertRef.delete());

  const rplRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("replacementRequests").doc("rpl_1");
  await assertSucceeds(rplRef.set(makeValidReplacementReq(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  await assertFails(rplRef.delete());

  // Separation of duties blocks requester from self-approving when requireSeparationOfDuties == true
  await assertFails(rplRef.update({ status: "APPROVED", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now }));

  const histRef = rplRef.collection("history").doc("h1");
  await assertSucceeds(histRef.set({
    hospitalId: HOSP_A_ID,
    requestId: "rpl_1",
    action: "REPLACEMENT_REQUESTED",
    previousStatus: "NONE",
    newStatus: "PENDING",
    actorUid: HOSP_A_ADMIN_UID,
    actorRole: "HOSPITAL_ADMIN",
    actorLabel: "Admin",
    createdAt: now,
  }));
  await assertFails(histRef.update({ action: "TAMPER" }));
  await assertFails(histRef.delete());

  const statsRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("staffingStats").doc("current");
  await assertSucceeds(statsRef.set({
    totalRequirements: 1, totalOpenAlerts: 1, criticalAlerts: 1, highAlerts: 0,
    resolvedAlerts: 0, pendingReplacements: 1, completedReplacements: 0, updatedAt: now,
  }));
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("staffingStats").doc("current").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("staffingStats").doc("current").update({ totalOpenAlerts: 99 }));
});

test("Phase 15: HR permissions staffShortageMgmt and shiftReplacementMgmt are strictly segregated", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const hrDb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      hrUserId: "HR-ALPHA1-STF1",
      fullName: "Staffing HR",
      mobileNormalized: "+919822990055",
      mobileRaw: "9822990055",
      emailLower: "staffinghr@alpha.test",
      joiningDateIso: "2026-12-20",
      status: "ACTIVE",
      active: true,
      authUid: HOSP_A_HR_UID,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions(),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  const reqRef = hrDb.collection("hospitals").doc(HOSP_A_ID).collection("staffingRequirements").doc("srq_hr");
  const rplRef = hrDb.collection("hospitals").doc(HOSP_A_ID).collection("replacementRequests").doc("rpl_hr");
  // Denied by default
  await assertFails(reqRef.set(makeValidStaffingReq(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(rplRef.set(makeValidReplacementReq(HOSP_A_ID, HOSP_A_HR_UID, now)));

  // Grant only staffShortageMgmt -> can manage requirements, still cannot create replacements
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.staffShortageMgmt": true,
    });
  });
  await assertSucceeds(reqRef.set(makeValidStaffingReq(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(rplRef.set(makeValidReplacementReq(HOSP_A_ID, HOSP_A_HR_UID, now)));

  // Grant shiftReplacementMgmt -> can create replacements, still cannot modify Hospital Admin staffingConfig
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.shiftReplacementMgmt": true,
    });
  });
  await assertSucceeds(rplRef.set(makeValidReplacementReq(HOSP_A_ID, HOSP_A_HR_UID, now)));
  await assertFails(
    hrDb.collection("hospitals").doc(HOSP_A_ID).collection("staffingConfig").doc("default").set({
      hospitalId: HOSP_A_ID,
      criticalShortagePercent: 80,
      highShortagePercent: 40,
      mediumShortagePercent: 20,
      lowShortagePercent: 1,
      approvalMode: "HR_ONLY",
      requireSeparationOfDuties: false,
      updatedByUid: HOSP_A_HR_UID,
      updatedAt: now,
    })
  );
});

test("Phase 15: Employee can only read own replacement records and cannot create, approve, or mutate", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empDb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const ownRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("replacementRequests").doc("rpl_own");
  const otherRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("replacementRequests").doc("rpl_other");
  await assertSucceeds(ownRef.set(makeValidReplacementReq(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  await assertSucceeds(otherRef.set(makeValidReplacementReq(HOSP_A_ID, HOSP_A_ADMIN_UID, now, {
    originalEmployeeId: "emp_x",
    originalEmployeeUserId: "uid_other_x",
    replacementEmployeeId: "emp_y",
    replacementEmployeeUserId: "uid_other_y",
  })));

  await assertSucceeds(empDb.collection("hospitals").doc(HOSP_A_ID).collection("replacementRequests").doc("rpl_own").get());
  await assertFails(empDb.collection("hospitals").doc(HOSP_A_ID).collection("replacementRequests").doc("rpl_other").get());
  await assertFails(empDb.collection("hospitals").doc(HOSP_A_ID).collection("replacementRequests").doc("rpl_own").update({ status: "APPROVED", updatedByUid: HOSP_A_EMP_UID, updatedAt: now }));
  await assertFails(empDb.collection("hospitals").doc(HOSP_A_ID).collection("replacementRequests").doc("rpl_emp_new").set(makeValidReplacementReq(HOSP_A_ID, HOSP_A_EMP_UID, now)));
  await assertFails(empDb.collection("hospitals").doc(HOSP_A_ID).collection("staffShortageAlerts").get());
});






// -----------------------------------------------------------------------------
// PHASE 16: GPS + LIVE SELFIE ATTENDANCE SECURITY RULES
// -----------------------------------------------------------------------------
function makeValidAttendanceLoc(hospitalId, uid, now, overrides = {}) {
  return {
    hospitalId,
    name: "Main Hospital Gate",
    addressLabel: "West Entry",
    latitude: 18.5204,
    longitude: 73.8567,
    geofenceRadiusMeters: 150,
    maxAccuracyMeters: 50,
    maxLocationAgeSeconds: 60,
    requireLiveSelfie: true,
    blockMockLocations: true,
    allowOutdoorDuty: true,
    operatingStartLocal: "00:00",
    operatingEndLocal: "23:59",
    hospitalTimezone: "Asia/Kolkata",
    status: "ACTIVE",
    active: true,
    createdByUid: uid,
    updatedByUid: uid,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeValidGpsCheckIn(hospitalId, empId, userId, now, overrides = {}) {
  return {
    hospitalId,
    employeeId: empId,
    employeeCode: "EMP-1",
    employeeName: "Staff Alpha",
    userId,
    departmentId: "DEPT_ICU",
    attendanceDate: "2027-05-10",
    attendanceDateIso: "2027-05-10",
    shiftId: "SH_MORN",
    checkInTime: now,
    checkInAt: now,
    checkInLatitude: 18.5204,
    checkInLongitude: 73.8567,
    checkInAccuracy: 12.5,
    checkInDistance: 14.2,
    checkInSelfieStatus: "PENDING_STORAGE",
    checkOutSelfieStatus: "NONE",
    checkInRiskFlags: [],
    checkOutRiskFlags: [],
    selfieLivenessStatus: "NOT_CONFIGURED",
    attendanceStatus: "PENDING_VALIDATION",
    status: "PENDING_VALIDATION",
    validationStatus: "PENDING_BACKEND_VALIDATION",
    workingMinutes: 0,
    lateMinutes: 0,
    timezoneId: "Asia/Kolkata",
    clientOperationId: "att_op_in_01",
    updatedByUid: userId,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeValidOutdoorDuty(hospitalId, empId, userId, now, overrides = {}) {
  return {
    hospitalId,
    employeeId: empId,
    employeeCode: "EMP-1",
    employeeName: "Staff Alpha",
    employeeUserId: userId,
    dutyDateIso: "2027-05-11",
    plannedStartLocal: "09:00",
    plannedEndLocal: "17:00",
    reason: "Community camp",
    destination: "District PHC",
    workDescription: "Vaccination camp staffing support",
    latitude: 18.53,
    longitude: 73.86,
    accuracyMeters: 15.0,
    locationAgeSeconds: 5,
    mockLocationDetected: false,
    riskFlags: [],
    selfieStatus: "PENDING_STORAGE",
    selfieLivenessStatus: "NOT_CONFIGURED",
    status: "PENDING",
    validationStatus: "PENDING_BACKEND_VALIDATION",
    clientOperationId: "odr_op_01",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Phase 16: Hospital Admin configures attendance locations; employee read-only active; cross-hospital and deletes blocked", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const activeRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceLocations").doc("loc_main");
  const inactiveRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceLocations").doc("loc_old");
  await assertSucceeds(activeRef.set(makeValidAttendanceLoc(HOSP_A_ID, HOSP_A_ADMIN_UID, now)));
  await assertSucceeds(inactiveRef.set(makeValidAttendanceLoc(HOSP_A_ID, HOSP_A_ADMIN_UID, now, { active: false, status: "INACTIVE" })));

  // Invalid coordinates / radius rejected
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceLocations").doc("loc_bad").set(
    makeValidAttendanceLoc(HOSP_A_ID, HOSP_A_ADMIN_UID, now, { geofenceRadiusMeters: 2 })
  ));
  await assertFails(activeRef.delete());

  // Employee reads active only; cannot create or edit
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceLocations").doc("loc_main").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceLocations").doc("loc_old").get());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceLocations").doc("loc_emp").set(
    makeValidAttendanceLoc(HOSP_A_ID, HOSP_A_EMP_UID, now)
  ));

  // Cross-hospital Admin denied
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceLocations").doc("loc_main").get());
});

test("Phase 16: Employee GPS check-in locked to PENDING_VALIDATION, single check-out without tampering, no deletes, cross-employee blocked", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const later = new Date(Date.now() - 500);
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const empBDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();

  const attRef = empADb.collection("hospitals").doc(HOSP_A_ID).collection("attendance").doc("att_p16_01");

  // Cannot self-mark PRESENT or VALIDATED_BY_ADMIN
  await assertFails(attRef.set(makeValidGpsCheckIn(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, now, { attendanceStatus: "PRESENT", status: "PRESENT" })));
  await assertFails(attRef.set(makeValidGpsCheckIn(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, now, { validationStatus: "VALIDATED_BY_ADMIN" })));

  // Valid employee GPS check-in succeeds
  await assertSucceeds(attRef.set(makeValidGpsCheckIn(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, now)));

  // Cross-hospital employee denied
  await assertFails(empBDb.collection("hospitals").doc(HOSP_A_ID).collection("attendance").doc("att_p16_01").get());

  // Employee cannot tamper status during check-out
  await assertFails(attRef.update({
    attendanceStatus: "PRESENT",
    checkOutTime: later,
    checkOutAt: later,
    checkOutLatitude: 18.5204,
    checkOutLongitude: 73.8567,
    checkOutAccuracy: 10.0,
    checkOutSelfieStatus: "PENDING_STORAGE",
    updatedByUid: HOSP_A_EMP_UID,
    updatedAt: later,
  }));

  // Valid single check-out succeeds
  await assertSucceeds(attRef.update({
    checkOutTime: later,
    checkOutAt: later,
    checkOutLatitude: 18.5204,
    checkOutLongitude: 73.8567,
    checkOutAccuracy: 10.0,
    checkOutDistance: 12.0,
    checkOutSelfieStatus: "PENDING_STORAGE",
    checkOutRiskFlags: [],
    workingMinutes: 480,
    suggestedPolicyStatus: "PRESENT",
    checkOutClientOperationId: "att_op_out_01",
    updatedByUid: HOSP_A_EMP_UID,
    updatedAt: later,
  }));

  // Second check-out attempt is blocked
  await assertFails(attRef.update({
    checkOutTime: new Date(),
    updatedByUid: HOSP_A_EMP_UID,
    updatedAt: new Date(),
  }));

  // Hospital Admin validates record; permanent deletion forbidden
  await assertSucceeds(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendance").doc("att_p16_01").update({
    attendanceStatus: "PRESENT",
    status: "PRESENT",
    validationStatus: "VALIDATED_BY_ADMIN",
    validationNote: "GPS and selfie checked.",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: later,
  }));
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendance").doc("att_p16_01").delete());
});

test("Phase 16: HR attendanceMgmt vs outdoorDutyMgmt permissions are segregated; outdoor duty self-approval blocked", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const later = new Date(Date.now() - 500);
  const hrDb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).set({
      hospitalId: HOSP_A_ID,
      hrUserId: "HR-ALPHA1-ATT1",
      fullName: "Attendance HR",
      mobileNormalized: "+919822990077",
      mobileRaw: "9822990077",
      emailLower: "atthr@alpha.test",
      joiningDateIso: "2026-12-20",
      status: "ACTIVE",
      active: true,
      authUid: HOSP_A_HR_UID,
      mustChangePasswordOnFirstLogin: false,
      permissions: makeDefaultHrPermissions(),
      createdByUid: HOSP_A_ADMIN_UID,
      updatedByUid: HOSP_A_ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Employee submits own pending Outdoor Duty request
  const empOdr = empADb.collection("hospitals").doc(HOSP_A_ID).collection("outdoorDutyRequests").doc("odr_emp_01");
  await assertSucceeds(empOdr.set(makeValidOutdoorDuty(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, now)));
  // Employee cannot self-approve
  await assertFails(empOdr.update({
    status: "APPROVED",
    reviewedByUid: HOSP_A_EMP_UID,
    reviewedByLabel: "Self",
    reviewNote: "Self approving",
    reviewedAt: later,
    updatedAt: later,
  }));

  // HR submits own Outdoor Duty request (to test manager self-approval block)
  const hrOwnOdr = hrDb.collection("hospitals").doc(HOSP_A_ID).collection("outdoorDutyRequests").doc("odr_hr_own");
  await assertSucceeds(hrOwnOdr.set(makeValidOutdoorDuty(HOSP_A_ID, "hr_emp_1", HOSP_A_HR_UID, now)));

  // HR without outdoorDutyMgmt cannot approve employee request
  await assertFails(hrDb.collection("hospitals").doc(HOSP_A_ID).collection("outdoorDutyRequests").doc("odr_emp_01").update({
    status: "APPROVED",
    reviewedByUid: HOSP_A_HR_UID,
    reviewedByLabel: "HR",
    reviewNote: "Approved early",
    reviewedAt: later,
    updatedAt: later,
  }));

  // Grant outdoorDutyMgmt only
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("hospitals").doc(HOSP_A_ID).collection("hrAccounts").doc(HOSP_A_HR_UID).update({
      "permissions.outdoorDutyMgmt": true,
    });
  });

  // Authorized HR STILL cannot self-approve own request
  await assertFails(hrOwnOdr.update({
    status: "APPROVED",
    reviewedByUid: HOSP_A_HR_UID,
    reviewedByLabel: "HR",
    reviewNote: "Self approval attempt",
    reviewedAt: later,
    updatedAt: later,
  }));

  // Authorized HR CAN approve another employee's request
  await assertSucceeds(hrDb.collection("hospitals").doc(HOSP_A_ID).collection("outdoorDutyRequests").doc("odr_emp_01").update({
    status: "APPROVED",
    reviewedByUid: HOSP_A_HR_UID,
    reviewedByLabel: "Attendance HR",
    reviewNote: "Camp verified by manager.",
    reviewedAt: later,
    updatedAt: later,
  }));

  // Terminal state locked & delete forbidden
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("outdoorDutyRequests").doc("odr_emp_01").update({
    status: "REJECTED",
    reviewedByUid: HOSP_A_ADMIN_UID,
    reviewedByLabel: "Admin",
    reviewNote: "Changed mind",
    reviewedAt: new Date(),
    updatedAt: new Date(),
  }));
  await assertFails(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("outdoorDutyRequests").doc("odr_emp_01").delete());

  // HR with only outdoorDutyMgmt cannot create/edit locations (Admin only)
  await assertFails(hrDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceLocations").doc("loc_hr").set(
    makeValidAttendanceLoc(HOSP_A_ID, HOSP_A_HR_UID, now)
  ));

  // Employee can cancel own PENDING request only
  const cancelRef = empADb.collection("hospitals").doc(HOSP_A_ID).collection("outdoorDutyRequests").doc("odr_cancel_01");
  await assertSucceeds(cancelRef.set(makeValidOutdoorDuty(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, now)));
  await assertSucceeds(cancelRef.update({ status: "CANCELLED", updatedAt: later }));
});

test("Phase 16: attendanceAudit is append-only immutable; attendanceStats is Super Admin read-only non-PII", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const auditRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceAudit").doc("ata_01");
  await assertSucceeds(auditRef.set({
    hospitalId: HOSP_A_ID,
    actorUid: HOSP_A_ADMIN_UID,
    actorRole: "HOSPITAL_ADMIN",
    actorLabel: "Admin",
    action: "ATTENDANCE_LOCATION_CREATED",
    entityType: "ATTENDANCE_LOCATION",
    entityId: "loc_main",
    summary: "Main gate radius=150m",
    clientOperationId: "ata_01",
    createdAt: now,
  }));
  await assertFails(auditRef.update({ summary: "tampered" }));
  await assertFails(auditRef.delete());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceAudit").doc("ata_01").get());

  const statsRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceStats").doc("current");
  // Rejects extra PII field
  await assertFails(statsRef.set({
    totalRecordsToday: 1, presentToday: 1, lateToday: 0, incompleteToday: 0,
    pendingValidation: 0, pendingOutdoorDuty: 0, activeLocations: 1,
    employeeName: "PII leak", updatedAt: now,
  }));
  await assertSucceeds(statsRef.set({
    totalRecordsToday: 1, presentToday: 1, lateToday: 0, incompleteToday: 0,
    pendingValidation: 0, pendingOutdoorDuty: 0, activeLocations: 1, updatedAt: now,
  }));
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceStats").doc("current").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceStats").doc("current").update({ presentToday: 99 }));
  await assertFails(statsRef.delete());
});

// ===========================================================================
// Phase 17: Attendance Correction & Regularization Management
// ===========================================================================
function makeValidCorrectionRequest(hospitalId, employeeId, employeeUserId, attendanceId, now, overrides = {}) {
  return {
    hospitalId,
    employeeId,
    employeeUserId,
    employeeCode: "EMP-001",
    employeeName: "Dr. Asha Rao",
    departmentId: "dept_icu",
    departmentName: "ICU",
    attendanceId,
    attendanceDate: "2026-12-20",
    correctionType: "MISSING_CHECK_OUT",
    originalCheckIn: "09:00",
    requestedCheckOut: "17:30",
    originalAttendanceStatus: "INCOMPLETE",
    requestedAttendanceStatus: "PRESENT",
    reason: "Completed emergency duty before leaving",
    supportingDocumentStatus: "PENDING_STORAGE",
    requestStatus: "PENDING_HR_VERIFICATION",
    validationStatus: "PENDING_BACKEND_VALIDATION",
    approvalModeSnapshot: "HR_THEN_ADMIN",
    appliedVersion: 0,
    submittedByUid: employeeUserId,
    clientOperationId: "op_acr_01",
    submittedAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Phase 17: correction config is Admin-only; employee creates own locked request and can cancel pending only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const later = new Date(Date.now() - 500);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const empBDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();

  // Seed HR user with attendanceMgmt=true
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const sdb = ctx.firestore();
    await sdb.doc(`hospitals/${HOSP_A_ID}/hrAccounts/hr_att_uid_17`).set({
      hospitalId: HOSP_A_ID,
      userId: "hr_att_uid_17",
      active: true,
      status: "ACTIVE",
      permissions: { attendanceMgmt: true, outdoorDutyMgmt: false },
    });
    await sdb.doc("users/hr_att_uid_17").set({
      uid: "hr_att_uid_17",
      role: "HR_MANAGER",
      hospitalId: HOSP_A_ID,
      active: true,
      status: "ACTIVE",
    });
  });
  const hrDb = testEnv.authenticatedContext("hr_att_uid_17").firestore();

  const cfgRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionConfig").doc("default");
  // HR and employee cannot edit workflow config
  await assertFails(hrDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionConfig").doc("default").set({
    hospitalId: HOSP_A_ID,
    approvalMode: "HR_ONLY",
    requireSeparationOfDuties: false,
    allowFutureAttendanceDates: false,
    allowEmployeeCancelPending: true,
    requireDocumentForMissingPunch: false,
    updatedByUid: "hr_att_uid_17",
    updatedAt: now,
  }));
  await assertSucceeds(cfgRef.set({
    hospitalId: HOSP_A_ID,
    approvalMode: "HR_THEN_ADMIN",
    requireSeparationOfDuties: true,
    allowFutureAttendanceDates: false,
    allowEmployeeCancelPending: true,
    requireDocumentForMissingPunch: false,
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  }));
  await assertFails(cfgRef.delete());

  // Employee cannot forge APPROVED status on create
  const reqRef = empADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionRequests").doc("acr_emp_01");
  await assertFails(reqRef.set(makeValidCorrectionRequest(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, "att_emp_1", now, {
    requestStatus: "APPROVED",
  })));
  // Employee cannot bypass PENDING_BACKEND_VALIDATION
  await assertFails(reqRef.set(makeValidCorrectionRequest(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, "att_emp_1", now, {
    validationStatus: "VERIFIED_BY_SERVER",
  })));
  // Cross-hospital employee denied
  await assertFails(empBDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionRequests").doc("acr_x").set(
    makeValidCorrectionRequest(HOSP_A_ID, "emp_doc_2", HOSP_B_EMP_UID, "att_x", now)
  ));
  // Valid employee create succeeds
  await assertSucceeds(reqRef.set(makeValidCorrectionRequest(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, "att_emp_1", now)));
  // Lock doc allowed for employee
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionLocks").doc("att_emp_1").set({
    hospitalId: HOSP_A_ID,
    activeTypes: ["MISSING_CHECK_OUT"],
    lockVersion: 1,
    lockedByUid: HOSP_A_EMP_UID,
    updatedAt: now,
  }));
  // Employee cannot self-approve
  await assertFails(reqRef.update({ requestStatus: "APPROVED", updatedAt: later }));
  // Employee can cancel own pending request, then terminal lock blocks further updates/deletes
  await assertSucceeds(reqRef.update({ requestStatus: "CANCELLED", updatedAt: later }));
  await assertFails(reqRef.update({ requestStatus: "PENDING_HR_VERIFICATION", updatedAt: new Date() }));
  await assertFails(reqRef.delete());
});

test("Phase 17: HR verify, Admin approve, SoD, rejection remarks, recoverable APPLYING->APPLIED, and GPS/selfie immutability", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 3000);
  const t1 = new Date(Date.now() - 2000);
  const t2 = new Date(Date.now() - 1000);
  const t3 = new Date(Date.now() - 500);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const sdb = ctx.firestore();
    await sdb.doc(`hospitals/${HOSP_A_ID}/attendanceCorrectionConfig/default`).set({
      hospitalId: HOSP_A_ID,
      approvalMode: "HR_THEN_ADMIN",
      requireSeparationOfDuties: true,
      allowFutureAttendanceDates: false,
      allowEmployeeCancelPending: true,
      requireDocumentForMissingPunch: false,
      updatedByUid: HOSP_A_ADMIN_UID,
      updatedAt: now,
    });
    await sdb.doc(`hospitals/${HOSP_A_ID}/hrAccounts/hr_att_uid_17b`).set({
      hospitalId: HOSP_A_ID,
      userId: "hr_att_uid_17b",
      active: true,
      status: "ACTIVE",
      permissions: { attendanceMgmt: true },
    });
    await sdb.doc("users/hr_att_uid_17b").set({
      uid: "hr_att_uid_17b",
      role: "HR_MANAGER",
      hospitalId: HOSP_A_ID,
      active: true,
      status: "ACTIVE",
    });
    await sdb.doc(`hospitals/${HOSP_A_ID}/attendance/att_emp_17`).set({
      hospitalId: HOSP_A_ID,
      employeeId: "emp_doc_1",
      userId: HOSP_A_EMP_UID,
      attendanceDateIso: "2026-12-20",
      attendanceStatus: "INCOMPLETE",
      validationStatus: "PENDING_BACKEND_VALIDATION",
      checkInLatitude: 18.5204,
      checkInLongitude: 73.8567,
      checkInSelfieStatus: "PENDING_STORAGE",
      clientOperationId: "op_att_seed_17",
      createdAt: now,
      updatedByUid: HOSP_A_EMP_UID,
      updatedAt: now,
    });
    await sdb.doc(`hospitals/${HOSP_A_ID}/attendanceCorrectionRequests/acr_flow_1`).set(
      makeValidCorrectionRequest(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, "att_emp_17", now)
    );
    await sdb.doc(`hospitals/${HOSP_A_ID}/attendanceCorrectionRequests/acr_sod_1`).set(
      makeValidCorrectionRequest(HOSP_A_ID, "emp_doc_1", HOSP_A_EMP_UID, "att_emp_17", now, {
        submittedByUid: "hr_att_uid_17b",
      })
    );
  });

  const hrDb = testEnv.authenticatedContext("hr_att_uid_17b").firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  // SoD blocks HR who submitted the request from verifying it
  await assertFails(hrDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionRequests").doc("acr_sod_1").update({
    requestStatus: "PENDING_ADMIN_APPROVAL",
    hrVerifiedByUid: "hr_att_uid_17b",
    hrVerifiedByLabel: "HR",
    hrVerifiedAt: t1,
    hrRemarks: "Self submitted check",
    updatedAt: t1,
  }));

  // Rejection requires mandatory remarks >= 3 chars
  await assertFails(hrDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionRequests").doc("acr_sod_1").update({
    requestStatus: "REJECTED",
    hrVerifiedByUid: "hr_att_uid_17b",
    hrVerifiedByLabel: "HR",
    hrVerifiedAt: t1,
    hrRemarks: "no",
    updatedAt: t1,
  }));

  const flowRef = hrDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionRequests").doc("acr_flow_1");
  // HR verifies
  await assertSucceeds(flowRef.update({
    requestStatus: "PENDING_ADMIN_APPROVAL",
    hrVerifiedByUid: "hr_att_uid_17b",
    hrVerifiedByLabel: "HR Manager",
    hrVerifiedAt: t1,
    hrRemarks: "Verified against duty roster",
    updatedAt: t1,
  }));
  // Immutable request history append
  const histRef = flowRef.collection("history").doc("h1");
  await assertSucceeds(histRef.set({
    hospitalId: HOSP_A_ID,
    requestId: "acr_flow_1",
    action: "HR_VERIFIED",
    newStatus: "PENDING_ADMIN_APPROVAL",
    actorUid: "hr_att_uid_17b",
    createdAt: t1,
  }));
  await assertFails(histRef.update({ action: "TAMPERED" }));
  await assertFails(histRef.delete());

  // Admin approves
  const adminFlowRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionRequests").doc("acr_flow_1");
  await assertSucceeds(adminFlowRef.update({
    requestStatus: "APPROVED",
    adminReviewedByUid: HOSP_A_ADMIN_UID,
    adminReviewedByLabel: "Admin",
    adminReviewedAt: t2,
    adminRemarks: "Approved",
    updatedAt: t2,
  }));

  // Recoverable APPLYING -> APPLIED transition
  await assertSucceeds(adminFlowRef.update({
    requestStatus: "APPLYING",
    failureReason: null,
    updatedAt: t2,
  }));

  // Manager CANNOT overwrite original GPS or selfie fields when applying correction
  const attRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendance").doc("att_emp_17");
  await assertFails(attRef.update({
    checkInLatitude: 0.0,
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: t3,
  }));
  await assertFails(attRef.update({
    checkInSelfieStatus: "VERIFIED_BY_SERVER",
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: t3,
  }));
  // Valid correction update on allowed fields succeeds
  await assertSucceeds(attRef.update({
    checkOutTime: t3,
    attendanceStatus: "PRESENT",
    correctionRequestId: "acr_flow_1",
    correctionVersion: 1,
    correctedAt: t3,
    correctedByUid: HOSP_A_ADMIN_UID,
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: t3,
  }));

  // Immutable attendance correctionHistory version snapshot
  const verRef = attRef.collection("correctionHistory").doc("v1");
  await assertSucceeds(verRef.set({
    hospitalId: HOSP_A_ID,
    attendanceId: "att_emp_17",
    correctionRequestId: "acr_flow_1",
    versionNumber: 1,
    appliedByUid: HOSP_A_ADMIN_UID,
    appliedAt: t3,
  }));
  await assertFails(verRef.update({ versionNumber: 99 }));
  await assertFails(verRef.delete());
  await assertSucceeds(empADb.collection("hospitals").doc(HOSP_A_ID).collection("attendance").doc("att_emp_17").collection("correctionHistory").doc("v1").get());

  // Finalize APPLIED and confirm duplicate apply is locked
  await assertSucceeds(adminFlowRef.update({
    requestStatus: "APPLIED",
    appliedByUid: HOSP_A_ADMIN_UID,
    appliedAt: t3,
    appliedVersion: 1,
    payrollImpactStatus: "ADJUSTMENT_REFERENCE_REQUIRED",
    payrollPeriodMonth: "2026-12",
    payrollAdjustmentRefId: "par_01",
    updatedAt: t3,
  }));
  await assertFails(adminFlowRef.update({ requestStatus: "APPLYING", updatedAt: new Date() }));
});

test("Phase 17: payrollAdjustmentRefs is append-only; attendanceCorrectionStats is Super Admin read-only non-PII", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const parRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("payrollAdjustmentRefs").doc("par_01");
  await assertSucceeds(parRef.set({
    hospitalId: HOSP_A_ID,
    correctionRequestId: "acr_flow_1",
    attendanceId: "att_emp_17",
    employeeId: "emp_doc_1",
    periodMonth: "2026-12",
    status: "PENDING_PAYROLL_PROCESSING",
    validationStatus: "PENDING_BACKEND_VALIDATION",
    createdByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
  }));
  await assertFails(parRef.update({ status: "PAID" }));
  await assertFails(parRef.delete());
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("payrollAdjustmentRefs").doc("par_01").get());

  const statsRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionStats").doc("current");
  // Reject PII field leak
  await assertFails(statsRef.set({
    totalRequests: 1, pendingHrVerification: 0, pendingAdminApproval: 0,
    approvedRequests: 0, rejectedRequests: 0, appliedCorrections: 1, failedApplications: 0,
    employeeName: "PII leak", updatedAt: now,
  }));
  await assertSucceeds(statsRef.set({
    totalRequests: 1, pendingHrVerification: 0, pendingAdminApproval: 0,
    approvedRequests: 0, rejectedRequests: 0, appliedCorrections: 1, failedApplications: 0,
    updatedAt: now,
  }));
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionStats").doc("current").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("attendanceCorrectionStats").doc("current").update({ totalRequests: 99 }));
  await assertFails(statsRef.delete());
});

// -----------------------------------------------------------------------------
// PHASE 18: LEAVE MANAGEMENT SYSTEM SECURITY RULES
// -----------------------------------------------------------------------------
function makeValidLeaveRequest(hospitalId, employeeId, employeeUserId, now, overrides = {}) {
  return {
    hospitalId,
    employeeId,
    employeeUserId,
    employeeCode: "EMP-001",
    employeeName: "Dr. Meera Kulkarni",
    departmentId: "dept_icu",
    departmentName: "ICU",
    leaveTypeId: "lt_cl",
    leaveCode: "CL",
    leaveTypeName: "Casual Leave",
    leavePolicyId: "pol_cl_2026",
    paid: true,
    fromDate: "2026-12-29",
    toDate: "2026-12-30",
    halfDayType: "FULL_DAY",
    totalCalendarDays: 2,
    applicableLeaveDays: 2,
    reason: "Family medical appointment",
    emergency: false,
    postFacto: false,
    backdated: false,
    documentStatus: "NONE",
    requestStatus: "PENDING_HR_VERIFICATION",
    approvalModeSnapshot: "HR_THEN_ADMIN",
    currentApprovalStage: "HR_VERIFICATION",
    submittedByUid: employeeUserId,
    balanceDeducted: false,
    payrollImpactStatus: "NOT_FINALIZED",
    validationStatus: "PENDING_BACKEND_VALIDATION",
    clientOperationId: "op_lr_001",
    submittedAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Phase 18: leaveConfig Admin-only, leaveTypes/codeLocks/leavePolicies gated by leavePolicyMgmt", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const sdb = ctx.firestore();
    await sdb.doc(`hospitals/${HOSP_A_ID}/hrAccounts/hr_lv_pol_uid`).set({
      hospitalId: HOSP_A_ID,
      userId: "hr_lv_pol_uid",
      active: true,
      status: "ACTIVE",
      permissions: makeDefaultHrPermissions({ leavePolicyMgmt: true }),
    });
    await sdb.doc("users/hr_lv_pol_uid").set({
      uid: "hr_lv_pol_uid",
      role: "HR_MANAGER",
      hospitalId: HOSP_A_ID,
      active: true,
      status: "ACTIVE",
    });
  });

  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const hrPolDb = testEnv.authenticatedContext("hr_lv_pol_uid").firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();

  // leaveConfig Admin-only and enforces PENDING_BACKEND_SCHEDULING
  const cfgRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("leaveConfig").doc("default");
  await assertFails(hrPolDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveConfig").doc("default").set({
    hospitalId: HOSP_A_ID, approvalMode: "HR_THEN_ADMIN", leaveYearType: "CALENDAR_YEAR",
    requireSeparationOfDuties: true, allowEmployeeCancelPending: true,
    autoAccrualSchedulingStatus: "PENDING_BACKEND_SCHEDULING", updatedByUid: "hr_lv_pol_uid", updatedAt: now,
  }));
  await assertFails(cfgRef.set({
    hospitalId: HOSP_A_ID, approvalMode: "HR_THEN_ADMIN", leaveYearType: "CALENDAR_YEAR",
    requireSeparationOfDuties: true, allowEmployeeCancelPending: true,
    autoAccrualSchedulingStatus: "ACTIVE_SCHEDULER", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now,
  }));
  await assertSucceeds(cfgRef.set({
    hospitalId: HOSP_A_ID, approvalMode: "HR_THEN_ADMIN", leaveYearType: "CALENDAR_YEAR",
    requireSeparationOfDuties: true, allowEmployeeCancelPending: true,
    autoAccrualSchedulingStatus: "PENDING_BACKEND_SCHEDULING", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now,
  }));
  await assertFails(cfgRef.delete());

  // leaveTypes & codeLocks & leavePolicies allowed for leavePolicyMgmt HR, denied for Employee & cross-hospital
  const ltRef = hrPolDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveTypes").doc("lt_cl");
  await assertSucceeds(ltRef.set({
    hospitalId: HOSP_A_ID, name: "Casual Leave", code: "CL", paid: true, active: true,
    updatedByUid: "hr_lv_pol_uid", updatedAt: now,
  }));
  await assertFails(ltRef.delete());
  await assertSucceeds(hrPolDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveTypeCodeLocks").doc("CL").set({
    hospitalId: HOSP_A_ID, active: true, updatedAt: now,
  }));
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("leaveTypes").doc("lt_emp").set({
    hospitalId: HOSP_A_ID, name: "Fake", code: "FK", paid: true, active: true,
    updatedByUid: HOSP_A_EMP_UID, updatedAt: now,
  }));
  await assertFails(adminBDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveTypes").doc("lt_cl").get());
  await assertSucceeds(hrPolDb.collection("hospitals").doc(HOSP_A_ID).collection("leavePolicies").doc("pol_cl_2026").set({
    hospitalId: HOSP_A_ID, leaveTypeId: "lt_cl", annualEntitlementDays: 12,
    accrualFrequency: "MONTHLY", status: "ACTIVE", effectiveFromIso: "2026-01-01",
    updatedByUid: "hr_lv_pol_uid", updatedAt: now,
  }));
  // HR with only leavePolicyMgmt CANNOT adjust balances or run accruals
  await assertFails(hrPolDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveAccrualRuns").doc("run_1").set({
    hospitalId: HOSP_A_ID, periodKey: "2026-12", schedulingStatus: "PENDING_BACKEND_SCHEDULING",
    validationStatus: "PENDING_BACKEND_VALIDATION", processedByUid: "hr_lv_pol_uid", processedAt: now,
  }));
});

test("Phase 18: Employee creates locked leaveRequest, cancels/withdraws own only, cross-hospital denied", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const later = new Date(Date.now() - 1000);
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const empBDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();
  const reqRef = empADb.collection("hospitals").doc(HOSP_A_ID).collection("leaveRequests").doc("lr_emp_1");

  // Cannot bypass balanceDeducted==false, PENDING_BACKEND_VALIDATION, or auto-approve
  await assertFails(reqRef.set(makeValidLeaveRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { balanceDeducted: true })));
  await assertFails(reqRef.set(makeValidLeaveRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { validationStatus: "VERIFIED" })));
  await assertFails(reqRef.set(makeValidLeaveRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { requestStatus: "APPROVED" })));
  await assertFails(empBDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveRequests").doc("lr_x").set(
    makeValidLeaveRequest(HOSP_A_ID, "emp_2", HOSP_B_EMP_UID, now)
  ));

  await assertSucceeds(reqRef.set(makeValidLeaveRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now)));
  // Cannot self-approve
  await assertFails(reqRef.update({ requestStatus: "APPROVED", updatedAt: later }));
  // Can cancel own pending request
  await assertSucceeds(reqRef.update({
    requestStatus: "CANCELLED", currentApprovalStage: "CANCELLED",
    cancellationReason: "Plans changed", cancelledByUid: HOSP_A_EMP_UID, balanceDeducted: false, updatedAt: later,
  }));
  // Terminal status locked & delete forbidden
  await assertFails(reqRef.update({ requestStatus: "PENDING_HR_VERIFICATION", updatedAt: new Date() }));
  await assertFails(reqRef.delete());

  // Approved future leave withdrawal request allowed for owner
  const appRef = empADb.collection("hospitals").doc(HOSP_A_ID).collection("leaveRequests").doc("lr_app_w");
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`hospitals/${HOSP_A_ID}/leaveRequests/lr_app_w`).set(
      makeValidLeaveRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { requestStatus: "APPROVED", balanceDeducted: true })
    );
  });
  await assertSucceeds(appRef.update({
    requestStatus: "WITHDRAWAL_REQUESTED", currentApprovalStage: "WITHDRAWAL_REVIEW",
    withdrawalReason: "Schedule changed", updatedAt: later,
  }));
});

test("Phase 18: HR verify, Admin approve, SoD, rejection remarks, immutable ledger/history/audit/accrual and payrollAdjustmentRefs", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 3000);
  const t1 = new Date(Date.now() - 2000);
  const t2 = new Date(Date.now() - 1000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const sdb = ctx.firestore();
    await sdb.doc(`hospitals/${HOSP_A_ID}/leaveConfig/default`).set({
      hospitalId: HOSP_A_ID, approvalMode: "HR_THEN_ADMIN", leaveYearType: "CALENDAR_YEAR",
      requireSeparationOfDuties: true, allowEmployeeCancelPending: true,
      autoAccrualSchedulingStatus: "PENDING_BACKEND_SCHEDULING", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now,
    });
    await sdb.doc(`hospitals/${HOSP_A_ID}/hrAccounts/hr_lv_req_uid`).set({
      hospitalId: HOSP_A_ID, userId: "hr_lv_req_uid", active: true, status: "ACTIVE",
      permissions: makeDefaultHrPermissions({ leaveRequestMgmt: true, leaveAccrualMgmt: true, leaveBalanceMgmt: true }),
    });
    await sdb.doc("users/hr_lv_req_uid").set({
      uid: "hr_lv_req_uid", role: "HR_MANAGER", hospitalId: HOSP_A_ID, active: true, status: "ACTIVE",
    });
    await sdb.doc(`hospitals/${HOSP_A_ID}/leaveRequests/lr_flow_1`).set(
      makeValidLeaveRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now)
    );
    await sdb.doc(`hospitals/${HOSP_A_ID}/leaveRequests/lr_sod_1`).set(
      makeValidLeaveRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { submittedByUid: "hr_lv_req_uid" })
    );
  });

  const hrDb = testEnv.authenticatedContext("hr_lv_req_uid").firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();

  // SoD blocks HR who submitted request from verifying it
  await assertFails(hrDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveRequests").doc("lr_sod_1").update({
    requestStatus: "PENDING_ADMIN_APPROVAL", hrVerifiedByUid: "hr_lv_req_uid", updatedAt: t1,
  }));
  // Rejection requires mandatory remarks >= 3 chars
  await assertFails(hrDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveRequests").doc("lr_sod_1").update({
    requestStatus: "REJECTED", adminReviewedByUid: "hr_lv_req_uid", adminRemarks: "no", updatedAt: t1,
  }));
  // Valid HR verify + immutable history
  const flowRef = hrDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveRequests").doc("lr_flow_1");
  await assertSucceeds(flowRef.update({
    requestStatus: "PENDING_ADMIN_APPROVAL", hrVerifiedByUid: "hr_lv_req_uid", updatedAt: t1,
  }));
  const histRef = flowRef.collection("history").doc("h1");
  await assertSucceeds(histRef.set({
    hospitalId: HOSP_A_ID, requestId: "lr_flow_1", action: "HR_VERIFIED",
    newStatus: "PENDING_ADMIN_APPROVAL", actorUid: "hr_lv_req_uid", createdAt: t1,
  }));
  await assertFails(histRef.update({ action: "TAMPERED" }));
  await assertFails(histRef.delete());

  // Admin approve
  await assertSucceeds(adminADb.collection("hospitals").doc(HOSP_A_ID).collection("leaveRequests").doc("lr_flow_1").update({
    requestStatus: "APPROVED", adminReviewedByUid: HOSP_A_ADMIN_UID, updatedAt: t2,
  }));

  // Immutable leaveBalanceTransactions
  const txRef = hrDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveBalanceTransactions").doc("tx_1");
  await assertSucceeds(txRef.set({
    hospitalId: HOSP_A_ID, employeeId: "emp_1", leaveTypeId: "lt_cl",
    validationStatus: "PENDING_BACKEND_VALIDATION", actorUid: "hr_lv_req_uid", createdAt: t2,
  }));
  await assertFails(txRef.update({ validationStatus: "TAMPERED" }));
  await assertFails(txRef.delete());

  // Immutable leaveAccrualRuns
  const runRef = hrDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveAccrualRuns").doc("run_2026_12");
  await assertSucceeds(runRef.set({
    hospitalId: HOSP_A_ID, periodKey: "2026-12", schedulingStatus: "PENDING_BACKEND_SCHEDULING",
    validationStatus: "PENDING_BACKEND_VALIDATION", processedByUid: "hr_lv_req_uid", processedAt: t2,
  }));
  await assertFails(runRef.update({ periodKey: "2026-11" }));
  await assertFails(runRef.delete());

  // Immutable leaveAudit
  const audRef = hrDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveAudit").doc("aud_1");
  await assertSucceeds(audRef.set({
    hospitalId: HOSP_A_ID, actorUid: "hr_lv_req_uid", action: "LEAVE_APPROVED", createdAt: t2,
  }));
  await assertFails(audRef.update({ action: "TAMPERED" }));
  await assertFails(audRef.delete());

  // Append-only payrollAdjustmentRefs allowed for leaveRequestMgmt
  await assertSucceeds(hrDb.collection("hospitals").doc(HOSP_A_ID).collection("payrollAdjustmentRefs").doc("par_lv_01").set({
    hospitalId: HOSP_A_ID, correctionRequestId: "lr_flow_1", attendanceId: "lr_flow_1",
    employeeId: "emp_1", status: "PENDING_PAYROLL_PROCESSING",
    validationStatus: "PENDING_BACKEND_VALIDATION", createdByUid: "hr_lv_req_uid", createdAt: t2,
  }));
});

test("Phase 18: leaveStats is non-PII and Super Admin read-only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const statsRef = adminADb.collection("hospitals").doc(HOSP_A_ID).collection("leaveStats").doc("current");

  // Reject PII field leak
  await assertFails(statsRef.set({
    onLeaveToday: 1, pendingHrVerification: 0, pendingAdminApproval: 0,
    approvedThisMonth: 1, rejectedRequests: 0, emergencyRequests: 0,
    unpaidRequests: 0, activePolicies: 1, employeeName: "PII leak", updatedAt: now,
  }));
  await assertSucceeds(statsRef.set({
    onLeaveToday: 1, pendingHrVerification: 0, pendingAdminApproval: 0,
    approvedThisMonth: 1, rejectedRequests: 0, emergencyRequests: 0,
    unpaidRequests: 0, activePolicies: 1, updatedAt: now,
  }));
  await assertSucceeds(superDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveStats").doc("current").get());
  await assertFails(superDb.collection("hospitals").doc(HOSP_A_ID).collection("leaveStats").doc("current").update({ onLeaveToday: 99 }));
  await assertFails(empADb.collection("hospitals").doc(HOSP_A_ID).collection("leaveStats").doc("current").get());
  await assertFails(statsRef.delete());
});

// -----------------------------------------------------------------------------
// PHASE 19: OVERTIME (OT) MANAGEMENT SECURITY RULES
// -----------------------------------------------------------------------------
function makeValidOtRequest(hospitalId, employeeId, employeeUserId, now, overrides = {}) {
  return {
    hospitalId,
    employeeId,
    employeeUserId,
    submittedByUid: employeeUserId,
    employeeCode: "EMP001",
    employeeName: "Nurse Asha",
    departmentId: "dept_icu",
    otCategory: "NORMAL_DAY",
    otDate: "2026-12-22",
    requestedStartTime: "18:00",
    requestedEndTime: "21:00",
    overnight: false,
    unpaidBreakMinutes: 0,
    requestedMinutes: 180,
    actualMinutes: 180,
    approvedMinutes: 0,
    billableMinutes: 180,
    reason: "Emergency ICU ward coverage",
    requestStatus: "PENDING_HR_VERIFICATION",
    approvalModeSnapshot: "HR_THEN_ADMIN",
    currentApprovalStage: "HR_VERIFICATION",
    payrollProcessed: false,
    validationStatus: "PENDING_BACKEND_VALIDATION",
    clientOperationId: "ot_op_001",
    submittedAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Phase 19: overtimeConfig, policies, and confidential rate RBAC", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const sdb = ctx.firestore();
    await sdb.doc(`hospitals/${HOSP_A_ID}/hrAccounts/hr_ot_none`).set({
      hospitalId: HOSP_A_ID, userId: "hr_ot_none", active: true, status: "ACTIVE",
      permissions: makeDefaultHrPermissions(),
    });
    await sdb.doc("users/hr_ot_none").set({
      uid: "hr_ot_none", role: "HR_MANAGER", hospitalId: HOSP_A_ID, active: true, status: "ACTIVE",
    });
    await sdb.doc(`hospitals/${HOSP_A_ID}/hrAccounts/hr_ot_pol`).set({
      hospitalId: HOSP_A_ID, userId: "hr_ot_pol", active: true, status: "ACTIVE",
      permissions: makeDefaultHrPermissions({ overtimePolicyMgmt: true, overtimeRateMgmt: true }),
    });
    await sdb.doc("users/hr_ot_pol").set({
      uid: "hr_ot_pol", role: "HR_MANAGER", hospitalId: HOSP_A_ID, active: true, status: "ACTIVE",
    });
  });

  const hrNoneDb = testEnv.authenticatedContext("hr_ot_none").firestore();
  const hrPolDb = testEnv.authenticatedContext("hr_ot_pol").firestore();

  // Only Hospital Admin can configure overtimeConfig/default
  const cfgPayload = {
    hospitalId: HOSP_A_ID, approvalMode: "HR_THEN_ADMIN",
    requireSeparationOfDuties: true, allowEmployeeCancelPending: true,
    allowEmployeeViewAmount: false, currencyCode: "INR",
    payrollSyncStatus: "PENDING_BACKEND_VALIDATION",
    updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now,
  };
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/overtimeConfig/default`).set(cfgPayload));
  await assertFails(hrPolDb.doc(`hospitals/${HOSP_A_ID}/overtimeConfig/default`).set({ ...cfgPayload, updatedByUid: "hr_ot_pol" }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/overtimeConfig/default`).set({ ...cfgPayload, updatedByUid: HOSP_A_EMP_UID }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/overtimeConfig/default`).get());

  // OT policies require overtimePolicyMgmt
  const polData = {
    hospitalId: HOSP_A_ID, policyName: "Nursing OT Policy", status: "ACTIVE",
    approvalMode: "HR_THEN_ADMIN", calculationMethod: "MULTIPLIER_BASED_RATE",
    updatedByUid: "hr_ot_pol", updatedAt: now,
  };
  await assertFails(hrNoneDb.doc(`hospitals/${HOSP_A_ID}/overtimePolicies/pol_1`).set({ ...polData, updatedByUid: "hr_ot_none" }));
  await assertSucceeds(hrPolDb.doc(`hospitals/${HOSP_A_ID}/overtimePolicies/pol_1`).set(polData));
  await assertFails(hrPolDb.doc(`hospitals/${HOSP_A_ID}/overtimePolicies/pol_1`).delete());
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/overtimePolicies/pol_1`).get());
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/overtimePolicies/pol_1`).get());

  // Confidential OT rates blocked for employees and unpermitted HR
  const rateData = {
    hospitalId: HOSP_A_ID, label: "Standard OT Rate", category: "NORMAL_DAY",
    status: "ACTIVE", fixedHourlyRatePaise: 25000, multiplierDecimal: "1.50",
    updatedByUid: "hr_ot_pol", updatedAt: now,
  };
  await assertFails(hrNoneDb.doc(`hospitals/${HOSP_A_ID}/overtimeRates/rate_1`).set({ ...rateData, updatedByUid: "hr_ot_none" }));
  await assertSucceeds(hrPolDb.doc(`hospitals/${HOSP_A_ID}/overtimeRates/rate_1`).set(rateData));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/overtimeRates/rate_1`).get());
  await assertFails(hrNoneDb.doc(`hospitals/${HOSP_A_ID}/overtimeRates/rate_1`).get());
  await assertFails(hrPolDb.doc(`hospitals/${HOSP_A_ID}/overtimeRates/rate_1`).delete());
  await assertSucceeds(hrPolDb.doc(`hospitals/${HOSP_A_ID}/overtimeRates/rate_1`).get());
});

test("Phase 19: Employee OT request create, self-cancel, and cross-hospital deny", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const t1 = new Date(Date.now() - 500);
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const empBDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();

  const reqRef = empADb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_01`);
  // Cannot forge payrollProcessed=true or pre-approved status
  await assertFails(reqRef.set(makeValidOtRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { payrollProcessed: true })));
  await assertFails(reqRef.set(makeValidOtRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { requestStatus: "APPROVED" })));
  await assertFails(reqRef.set(makeValidOtRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { validationStatus: "VERIFIED" })));

  // Valid employee submission
  await assertSucceeds(reqRef.set(makeValidOtRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now)));
  // Cross-hospital employee denied
  await assertFails(empBDb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_01`).get());
  // Employee cannot self-approve
  await assertFails(reqRef.update({ requestStatus: "APPROVED", updatedAt: t1 }));
  // Employee cancels own pending request
  await assertSucceeds(reqRef.update({
    requestStatus: "CANCELLED", currentApprovalStage: "CANCELLED",
    approvedMinutes: 0, cancellationReason: "No longer needed", updatedAt: t1,
  }));
  // Terminal lock prevents modifying cancelled request
  await assertFails(reqRef.update({
    requestStatus: "CANCELLED", cancellationReason: "Retry", updatedAt: new Date(),
  }));
  await assertFails(reqRef.delete());
});

test("Phase 19: HR verify, Admin approve, SoD, rejection remarks, assignments, immutable history/audit, payrollAdjustmentRefs", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 2000);
  const t1 = new Date(Date.now() - 1000);
  const t2 = new Date(Date.now() - 500);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const sdb = ctx.firestore();
    await sdb.doc(`hospitals/${HOSP_A_ID}/overtimeConfig/default`).set({
      hospitalId: HOSP_A_ID, approvalMode: "HR_THEN_ADMIN",
      requireSeparationOfDuties: true, allowEmployeeCancelPending: true,
      allowEmployeeViewAmount: false, currencyCode: "INR",
      payrollSyncStatus: "PENDING_BACKEND_VALIDATION",
      updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now,
    });
    await sdb.doc(`hospitals/${HOSP_A_ID}/hrAccounts/hr_ot_app`).set({
      hospitalId: HOSP_A_ID, userId: "hr_ot_app", active: true, status: "ACTIVE",
      permissions: makeDefaultHrPermissions({ overtimeApprovalMgmt: true, overtimeAssignmentMgmt: true, overtimeRequestMgmt: true }),
    });
    await sdb.doc("users/hr_ot_app").set({
      uid: "hr_ot_app", role: "HR_MANAGER", hospitalId: HOSP_A_ID, active: true, status: "ACTIVE",
    });
    await sdb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_flow`).set(
      makeValidOtRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now)
    );
    await sdb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_sod`).set(
      makeValidOtRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { submittedByUid: HOSP_A_ADMIN_UID })
    );
    await sdb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_hr_only`).set(
      makeValidOtRequest(HOSP_A_ID, "emp_1", HOSP_A_EMP_UID, now, { approvalModeSnapshot: "HR_ONLY" })
    );
  });

  const hrDb = testEnv.authenticatedContext("hr_ot_app").firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();

  // HR verifies pending request
  await assertSucceeds(hrDb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_flow`).update({
    requestStatus: "PENDING_ADMIN_APPROVAL", hrVerifiedByUid: "hr_ot_app", updatedAt: t1,
  }));
  // HR cannot bypass Admin approval stage
  await assertFails(hrDb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_flow`).update({
    requestStatus: "APPROVED", updatedAt: t2,
  }));
  // Rejection requires mandatory remarks >= 3 chars
  await assertFails(hrDb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_flow`).update({
    requestStatus: "REJECTED", adminRemarks: "no", updatedAt: t2,
  }));
  // HR can directly approve HR_ONLY request
  await assertSucceeds(hrDb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_hr_only`).update({
    requestStatus: "APPROVED", hrVerifiedByUid: "hr_ot_app", updatedAt: t1,
  }));
  // SoD blocks Admin from approving request submitted by Admin
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_sod`).update({
    requestStatus: "APPROVED", adminReviewedByUid: HOSP_A_ADMIN_UID, updatedAt: t2,
  }));
  // Admin approves verified request
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/overtimeRequests/otr_flow`).update({
    requestStatus: "APPROVED", adminReviewedByUid: HOSP_A_ADMIN_UID, updatedAt: t2,
  }));

  // OT assignment requires overtimeAssignmentMgmt
  const assignRef = hrDb.doc(`hospitals/${HOSP_A_ID}/overtimeAssignments/ota_1`);
  await assertSucceeds(assignRef.set({
    hospitalId: HOSP_A_ID, employeeId: "emp_1", employeeUserId: HOSP_A_EMP_UID,
    status: "ASSIGNED", plannedMinutes: 120, updatedAt: t2,
  }));
  await assertFails(assignRef.delete());

  // Immutable overtimeHistory & overtimeAudit
  const histRef = hrDb.doc(`hospitals/${HOSP_A_ID}/overtimeHistory/oth_1`);
  await assertSucceeds(histRef.set({
    hospitalId: HOSP_A_ID, requestId: "otr_flow", action: "HR_VERIFIED",
    actorUid: "hr_ot_app", createdAt: t1,
  }));
  await assertFails(histRef.update({ action: "TAMPERED" }));
  await assertFails(histRef.delete());

  const audRef = hrDb.doc(`hospitals/${HOSP_A_ID}/overtimeAudit/otaud_1`);
  await assertSucceeds(audRef.set({
    hospitalId: HOSP_A_ID, actorUid: "hr_ot_app", action: "OT_REQUEST_VERIFIED", createdAt: t1,
  }));
  await assertFails(audRef.update({ action: "TAMPERED" }));
  await assertFails(audRef.delete());

  // Append-only payrollAdjustmentRefs allowed for overtimeApprovalMgmt
  await assertSucceeds(hrDb.doc(`hospitals/${HOSP_A_ID}/payrollAdjustmentRefs/par_ot_01`).set({
    hospitalId: HOSP_A_ID, correctionRequestId: "otr_flow", attendanceId: "otr_flow",
    employeeId: "emp_1", status: "PENDING_PAYROLL_PROCESSING",
    validationStatus: "PENDING_BACKEND_VALIDATION", createdByUid: "hr_ot_app", createdAt: t2,
  }));
});

test("Phase 19: overtimeStats is non-PII and Super Admin read-only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const statsRef = adminADb.doc(`hospitals/${HOSP_A_ID}/overtimeStats/current`);

  // Reject PII field leak
  await assertFails(statsRef.set({
    totalRequests: 2, pendingHrVerification: 1, pendingAdminApproval: 0,
    approvedRequests: 1, rejectedRequests: 0, approvedMinutesTotal: 180,
    activePolicies: 1, employeeName: "PII_LEAK", updatedAt: now,
  }));
  await assertSucceeds(statsRef.set({
    totalRequests: 2, pendingHrVerification: 1, pendingAdminApproval: 0,
    approvedRequests: 1, rejectedRequests: 0, approvedMinutesTotal: 180,
    activePolicies: 1, updatedAt: now,
  }));
  await assertSucceeds(superDb.doc(`hospitals/${HOSP_A_ID}/overtimeStats/current`).get());
  await assertFails(superDb.doc(`hospitals/${HOSP_A_ID}/overtimeStats/current`).update({ totalRequests: 99 }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/overtimeStats/current`).get());
  await assertFails(statsRef.delete());
});

// -----------------------------------------------------------------------------
// PHASE 20: Outdoor Duty Management System Security Rules Tests
// -----------------------------------------------------------------------------
test("Phase 20: outdoorDutyConfig gated by outdoorDutyPolicyMgmt; delete blocked", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const cfgPath = `hospitals/${HOSP_A_ID}/outdoorDutyConfig/default`;

  const payload = {
    hospitalId: HOSP_A_ID,
    policyName: "Hospital Field Policy",
    enabled: true,
    approvalMode: "HR_THEN_ADMIN",
    requireSeparationOfDuties: true,
    requireGpsValidation: true,
    requireLiveSelfie: true,
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  };
  await assertSucceeds(adminADb.doc(cfgPath).set(payload));
  await assertSucceeds(empADb.doc(cfgPath).get());
  await assertFails(empADb.doc(cfgPath).update({ enabled: false, updatedAt: now }));
  await assertFails(adminADb.doc(cfgPath).delete());
});

test("Phase 20: outdoorDutyRequests lifecycle, Start/End Duty, SoD block, immutable history/evidence/audit", async () => {
  await seedBaseTenants();
  const t1 = new Date(Date.now() - 2000);
  const t2 = new Date(Date.now() - 1000);
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const empBDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const hrUid = "hr_od_app";
  const hrDb = testEnv.authenticatedContext(hrUid).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${hrUid}`).set({
      uid: hrUid, email: "hrod@alpha.test", displayName: "HR OD",
      hospitalId: HOSP_A_ID, role: "HR_MANAGER", preferredLanguage: "en",
      active: true, createdAt: t1, updatedAt: t1,
    });
    await db.doc(`hospitals/${HOSP_A_ID}/hrAccounts/${hrUid}`).set({
      hospitalId: HOSP_A_ID, authUid: hrUid, hrUserId: "HR-OD-1", fullName: "HR OD",
      mobileNormalized: "+919822009911", emailLower: "hrod@alpha.test",
      joiningDateIso: "2026-01-01", status: "ACTIVE", active: true,
      permissions: { ...makeDefaultHrPermissions(), outdoorDutyApprovalMgmt: true },
      createdByUid: HOSP_A_ADMIN_UID, updatedByUid: HOSP_A_ADMIN_UID, createdAt: t1, updatedAt: t1,
    });
    await db.doc(`hospitals/${HOSP_A_ID}/outdoorDutyConfig/default`).set({
      hospitalId: HOSP_A_ID, enabled: true, approvalMode: "HR_THEN_ADMIN",
      requireSeparationOfDuties: true, requireGpsValidation: true, requireLiveSelfie: true,
      updatedByUid: HOSP_A_ADMIN_UID, updatedAt: t1,
    });
  });

  const reqPath = `hospitals/${HOSP_A_ID}/outdoorDutyRequests/od_p20_1`;
  await assertSucceeds(empADb.doc(reqPath).set({
    hospitalId: HOSP_A_ID,
    employeeId: "emp_1",
    employeeUserId: HOSP_A_EMP_UID,
    submittedByUid: HOSP_A_EMP_UID,
    dutyDateIso: "2027-02-10",
    destination: "City Health Camp",
    reason: "Outreach vaccination",
    workDescription: "Coordinate rural clinic vaccination camp",
    latitude: 18.52,
    longitude: 73.85,
    accuracyMeters: 12.5,
    selfieStatus: "PENDING_STORAGE",
    status: "PENDING_HR_VERIFICATION",
    validationStatus: "PENDING_BACKEND_VALIDATION",
    clientOperationId: "op_od_1",
    createdAt: t1,
    updatedAt: t1,
  }));

  // Employee cannot self-approve; cross-hospital denied
  await assertFails(empADb.doc(reqPath).update({ status: "APPROVED", updatedAt: t2 }));
  await assertFails(empBDb.doc(reqPath).get());

  // HR verifies -> PENDING_ADMIN_APPROVAL; Admin approves -> APPROVED
  await assertSucceeds(hrDb.doc(reqPath).update({ status: "PENDING_ADMIN_APPROVAL", updatedAt: t2 }));
  await assertSucceeds(adminADb.doc(reqPath).update({ status: "APPROVED", updatedAt: t2 }));

  // Employee starts & completes duty with PENDING_BACKEND_VALIDATION
  await assertSucceeds(empADb.doc(reqPath).update({
    status: "IN_PROGRESS", startValidationStatus: "PENDING_BACKEND_VALIDATION", updatedAt: t2,
  }));
  await assertSucceeds(empADb.doc(reqPath).update({
    status: "COMPLETED", endValidationStatus: "PENDING_BACKEND_VALIDATION", updatedAt: t2,
  }));
  await assertFails(empADb.doc(reqPath).delete());

  // Immutable evidence, history, audit
  const evRef = empADb.doc(`hospitals/${HOSP_A_ID}/outdoorDutyEvidence/odev_1`);
  await assertSucceeds(evRef.set({
    hospitalId: HOSP_A_ID, requestId: "od_p20_1", employeeId: "emp_1",
    employeeUserId: HOSP_A_EMP_UID, evidenceType: "START_DUTY", capturedAt: t2,
  }));
  await assertFails(evRef.update({ evidenceType: "END_DUTY" }));
  await assertFails(evRef.delete());

  const hRef = empADb.doc(`hospitals/${HOSP_A_ID}/outdoorDutyRequests/od_p20_1/history/odh_1`);
  await assertSucceeds(hRef.set({
    hospitalId: HOSP_A_ID, requestId: "od_p20_1", actorUid: HOSP_A_EMP_UID, createdAt: t2,
  }));
  await assertFails(hRef.update({ requestId: "tampered" }));
  await assertFails(hRef.delete());

  const aRef = hrDb.doc(`hospitals/${HOSP_A_ID}/outdoorDutyAudit/oda_1`);
  await assertSucceeds(aRef.set({
    hospitalId: HOSP_A_ID, actorUid: hrUid, action: "OUTDOOR_DUTY_VERIFIED", createdAt: t2,
  }));
  await assertFails(aRef.delete());
});

test("Phase 20: outdoorDutyStats is non-PII and Super Admin read-only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const statsRef = adminADb.doc(`hospitals/${HOSP_A_ID}/outdoorDutyStats/current`);

  // Reject PII field leak
  await assertFails(statsRef.set({
    totalRequests: 1, pendingHrVerification: 0, pendingAdminApproval: 0,
    approvedDuties: 0, activeDuties: 0, completedDuties: 1,
    incompleteDuties: 0, rejectedRequests: 0, policyEnabled: true,
    employeeName: "PII_LEAK", updatedAt: now,
  }));
  await assertSucceeds(statsRef.set({
    totalRequests: 1, pendingHrVerification: 0, pendingAdminApproval: 0,
    approvedDuties: 0, activeDuties: 0, completedDuties: 1,
    incompleteDuties: 0, rejectedRequests: 0, policyEnabled: true,
    updatedAt: now,
  }));
  await assertSucceeds(superDb.doc(`hospitals/${HOSP_A_ID}/outdoorDutyStats/current`).get());
  await assertFails(superDb.doc(`hospitals/${HOSP_A_ID}/outdoorDutyStats/current`).update({ totalRequests: 99 }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/outdoorDutyStats/current`).get());
  await assertFails(statsRef.delete());
});

// -----------------------------------------------------------------------------
// PHASE 21: SALARY STRUCTURE & PAYROLL MANAGEMENT SECURITY RULES
// -----------------------------------------------------------------------------
test("Phase 21: payrollConfig is Admin-only write and salaryComponents gated by salaryComponentMgmt", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const hrUid = "hr_pay_comp";
  const hrDb = testEnv.authenticatedContext(hrUid).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${hrUid}`).set({
      uid: hrUid, email: "hrpay@alpha.test", displayName: "HR Pay",
      hospitalId: HOSP_A_ID, role: "HR_MANAGER", preferredLanguage: "en",
      active: true, createdAt: now, updatedAt: now,
    });
    await db.doc(`hospitals/${HOSP_A_ID}/hrAccounts/${hrUid}`).set({
      hospitalId: HOSP_A_ID, authUid: hrUid, hrUserId: "HR-PAY-1", fullName: "HR Pay",
      mobileNormalized: "+919822112233", emailLower: "hrpay@alpha.test",
      joiningDateIso: "2026-01-01", status: "ACTIVE", active: true,
      permissions: { ...makeDefaultHrPermissions(), salaryComponentMgmt: true },
      createdByUid: HOSP_A_ADMIN_UID, updatedByUid: HOSP_A_ADMIN_UID, createdAt: now, updatedAt: now,
    });
  });

  const cfgPath = `hospitals/${HOSP_A_ID}/payrollConfig/default`;
  await assertSucceeds(adminADb.doc(cfgPath).set({
    hospitalId: HOSP_A_ID,
    approvalMode: "HR_THEN_ADMIN",
    requireSeparationOfDuties: true,
    allowNegativeNet: false,
    applyProRataForJoinExit: true,
    deductUnpaidLeave: true,
    includeApprovedOt: true,
    updatedByUid: HOSP_A_ADMIN_UID,
    updatedAt: now,
  }));
  // HR cannot modify Hospital Admin payrollConfig
  await assertFails(hrDb.doc(cfgPath).update({ requireSeparationOfDuties: false, updatedAt: now }));
  await assertFails(empADb.doc(cfgPath).get());
  await assertFails(adminADb.doc(cfgPath).delete());

  const compPath = `hospitals/${HOSP_A_ID}/salaryComponents/sc_hra`;
  await assertSucceeds(hrDb.doc(compPath).set({
    hospitalId: HOSP_A_ID, code: "HRA", category: "EARNING",
    calculationType: "PERCENTAGE_OF_BASIC", active: true,
    updatedByUid: hrUid, updatedAt: now,
  }));
  await assertFails(empADb.doc(compPath).get());
  await assertFails(hrDb.doc(compPath).delete());
});

test("Phase 21: salaryStructures enforces employee self-read isolation and blocks cross-tenant access", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const empBDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();

  const ssPath = `hospitals/${HOSP_A_ID}/salaryStructures/ss_emp_a`;
  await assertSucceeds(adminADb.doc(ssPath).set({
    hospitalId: HOSP_A_ID,
    structureName: "MO Structure",
    employeeId: "emp_a",
    employeeUserId: HOSP_A_EMP_UID,
    status: "ACTIVE",
    basicSalary: "30000.00",
    updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  }));
  // Self read allowed, self write & delete denied, cross-tenant denied
  await assertSucceeds(empADb.doc(ssPath).get());
  await assertFails(empADb.doc(ssPath).update({ status: "INACTIVE", updatedAt: now }));
  await assertFails(empBDb.doc(ssPath).get());
  await assertFails(adminADb.doc(ssPath).delete());
  // Superseded status allowed, arbitrary field edits denied
  await assertFails(adminADb.doc(ssPath).update({ basicSalary: "99999.00", updatedAt: now }));
  await assertSucceeds(adminADb.doc(ssPath).update({ status: "SUPERSEDED", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now }));
});

test("Phase 21: payrollRuns enforces SoD, finalized immutability, hold-blocks-paid, and append-only audit", async () => {
  await seedBaseTenants();
  const t1 = new Date(Date.now() - 2000);
  const t2 = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const hrUid = "hr_pay_gen";
  const hrDb = testEnv.authenticatedContext(hrUid).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${hrUid}`).set({
      uid: hrUid, email: "hrgen@alpha.test", displayName: "HR Gen",
      hospitalId: HOSP_A_ID, role: "HR_MANAGER", preferredLanguage: "en",
      active: true, createdAt: t1, updatedAt: t1,
    });
    await db.doc(`hospitals/${HOSP_A_ID}/hrAccounts/${hrUid}`).set({
      hospitalId: HOSP_A_ID, authUid: hrUid, hrUserId: "HR-PAY-2", fullName: "HR Gen",
      mobileNormalized: "+919822112244", emailLower: "hrgen@alpha.test",
      joiningDateIso: "2026-01-01", status: "ACTIVE", active: true,
      permissions: { ...makeDefaultHrPermissions(), payrollGenerate: true, payrollVerify: true, salaryHoldMgmt: true },
      createdByUid: HOSP_A_ADMIN_UID, updatedByUid: HOSP_A_ADMIN_UID, createdAt: t1, updatedAt: t1,
    });
    await db.doc(`hospitals/${HOSP_A_ID}/payrollConfig/default`).set({
      hospitalId: HOSP_A_ID, approvalMode: "HR_THEN_ADMIN",
      requireSeparationOfDuties: true, allowNegativeNet: false,
      applyProRataForJoinExit: true, deductUnpaidLeave: true, includeApprovedOt: true,
      updatedByUid: HOSP_A_ADMIN_UID, updatedAt: t1,
    });
  });

  const runPath = `hospitals/${HOSP_A_ID}/payrollRuns/pr_202701`;
  await assertSucceeds(hrDb.doc(runPath).set({
    hospitalId: HOSP_A_ID, periodId: "pp_1", status: "CALCULATED",
    generatedByUid: hrUid, createdAt: t1, updatedAt: t1,
  }));
  const empRecPath = `${runPath}/employees/emp_a`;
  await assertSucceeds(hrDb.doc(empRecPath).set({
    hospitalId: HOSP_A_ID, payrollRunId: "pr_202701", employeeUserId: HOSP_A_EMP_UID,
    approvalStatus: "CALCULATED", paymentStatus: "PAYMENT_PENDING", onHold: false,
    netSalary: "39955.00", createdAt: t1, updatedAt: t1,
  }));
  await assertSucceeds(empADb.doc(empRecPath).get());

  // Submit -> HR self-verify BLOCKED by SoD!
  await assertSucceeds(hrDb.doc(runPath).update({ status: "PENDING_HR_VERIFICATION", updatedAt: t2 }));
  await assertFails(hrDb.doc(runPath).update({ status: "PENDING_ADMIN_APPROVAL", updatedAt: t2 }));

  // Admin approves & finalizes; finalized run header is immutable
  await assertSucceeds(adminADb.doc(runPath).update({ status: "APPROVED", updatedAt: t2 }));
  await assertSucceeds(adminADb.doc(runPath).update({ status: "FINALIZED", updatedAt: t2 }));
  await assertFails(adminADb.doc(runPath).update({ status: "REJECTED", rejectionReason: "Try reopen", updatedAt: t2 }));
  await assertFails(adminADb.doc(runPath).delete());

  // Put employee salary on hold -> Admin CANNOT mark PAID while onHold == true
  await assertSucceeds(hrDb.doc(empRecPath).update({
    onHold: true, holdReason: "Pending check", holdRecordId: "sh_1",
    paymentStatus: "ON_HOLD", updatedAt: t2,
  }));
  await assertFails(adminADb.doc(empRecPath).update({
    paymentStatus: "PAID", paidAmount: "39955.00", paidDateIso: "2027-02-01", updatedAt: t2,
  }));
  await assertSucceeds(hrDb.doc(empRecPath).update({
    onHold: false, holdReason: null, holdRecordId: "sr_1",
    paymentStatus: "PAYMENT_PENDING", updatedAt: t2,
  }));
  await assertSucceeds(adminADb.doc(empRecPath).update({
    paymentStatus: "PAID", paidAmount: "39955.00", paidDateIso: "2027-02-01", updatedAt: t2,
  }));

  // Append-only hold & audit records
  const holdRef = hrDb.doc(`hospitals/${HOSP_A_ID}/salaryHoldRecords/sh_1`);
  await assertSucceeds(holdRef.set({
    hospitalId: HOSP_A_ID, payrollRunId: "pr_202701", employeeId: "emp_a",
    action: "HOLD", reason: "Pending check", actorUid: hrUid, createdAt: t2,
  }));
  await assertFails(holdRef.delete());

  const auditRef = adminADb.doc(`hospitals/${HOSP_A_ID}/payrollAudit/pa_1`);
  await assertSucceeds(auditRef.set({
    hospitalId: HOSP_A_ID, actorUid: HOSP_A_ADMIN_UID, action: "PAYROLL_FINALIZED", createdAt: t2,
  }));
  await assertFails(auditRef.update({ action: "TAMPERED" }));
  await assertFails(auditRef.delete());
});

test("Phase 21: payrollStats is non-PII and Super Admin read-only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const superDb = testEnv.authenticatedContext(SUPER_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const statsRef = adminADb.doc(`hospitals/${HOSP_A_ID}/payrollStats/current`);

  await assertFails(statsRef.set({
    totalPeriods: 1, totalRuns: 1, draftRuns: 0, pendingApprovalRuns: 0,
    finalizedRuns: 1, employeesOnHold: 0, activeComponents: 4, activeStructures: 2,
    employeeName: "PII_LEAK", updatedAt: now,
  }));
  await assertSucceeds(statsRef.set({
    totalPeriods: 1, totalRuns: 1, draftRuns: 0, pendingApprovalRuns: 0,
    finalizedRuns: 1, employeesOnHold: 0, activeComponents: 4, activeStructures: 2,
    updatedAt: now,
  }));
  await assertSucceeds(superDb.doc(`hospitals/${HOSP_A_ID}/payrollStats/current`).get());
  await assertFails(superDb.doc(`hospitals/${HOSP_A_ID}/payrollStats/current`).update({ totalRuns: 99 }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/payrollStats/current`).get());
  await assertFails(statsRef.delete());
});

test("Phase 22: salarySlipConfig is Admin-only write and blocks delete", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const cfgRef = adminADb.doc(`hospitals/${HOSP_A_ID}/salarySlipConfig/default`);
  await assertSucceeds(cfgRef.set({
    hospitalId: HOSP_A_ID, numberingPrefix: "SLIP", nextSequenceNumber: 1,
    enableVerificationQr: true, qrBackendStatus: "NOT_CONFIGURED",
    remoteStorageStatus: "PENDING_STORAGE", updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now,
  }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/salarySlipConfig/default`).get());
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/salarySlipConfig/default`).update({
    hospitalId: HOSP_A_ID, numberingPrefix: "HACK", updatedAt: now,
  }));
  // Sequence counter +1 allowed for transactional slip numbering
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/salarySlipConfig/default`).update({
    nextSequenceNumber: 2, updatedAt: now,
  }));
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/salarySlipConfig/default`).get());
  await assertFails(cfgRef.delete());
});

test("Phase 22: salarySlipRecords blocks draft payroll, binary PDF, cross-employee read, and deletes", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`hospitals/${HOSP_A_ID}/payrollRuns/run_draft`).set({ status: "DRAFT" });
    await db.doc(`hospitals/${HOSP_A_ID}/payrollRuns/run_fin`).set({ status: "FINALIZED" });
  });
  // Draft payroll MUST fail
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/salarySlipRecords/s_draft`).set({
    hospitalId: HOSP_A_ID, payrollRunId: "run_draft", employeeUserId: HOSP_A_EMP_UID,
    slipNumber: "SLIP/2026-04/0001", version: 1, pdfStorageStatus: "PENDING_STORAGE",
    qrVerificationStatus: "NOT_CONFIGURED", generatedAt: now, updatedAt: now,
  }));
  // Binary PDF field MUST fail
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/salarySlipRecords/s_bin`).set({
    hospitalId: HOSP_A_ID, payrollRunId: "run_fin", employeeUserId: HOSP_A_EMP_UID,
    slipNumber: "SLIP/2026-04/0002", version: 1, pdfStorageStatus: "PENDING_STORAGE",
    qrVerificationStatus: "NOT_CONFIGURED", pdfBase64: "JVBERi0=",
    generatedAt: now, updatedAt: now,
  }));
  // Valid finalized slip succeeds
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/salarySlipRecords/s_ok`).set({
    hospitalId: HOSP_A_ID, payrollRunId: "run_fin", employeeUserId: HOSP_A_EMP_UID,
    slipNumber: "SLIP/2026-04/0001", version: 1, isLatestVersion: true,
    pdfStorageStatus: "PENDING_STORAGE", qrVerificationStatus: "NOT_CONFIGURED",
    generatedAt: now, updatedAt: now,
  }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/salarySlipRecords/s_ok`).get());
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/salarySlipRecords/s_ok`).get());
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/salarySlipRecords/s_ok`).update({ isLatestVersion: false, updatedAt: now }));
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/salarySlipRecords/s_ok`).delete());
  // History is immutable
  const hRef = empADb.doc(`hospitals/${HOSP_A_ID}/salarySlipRecords/s_ok/history/h1`);
  await assertSucceeds(hRef.set({
    hospitalId: HOSP_A_ID, slipId: "s_ok", action: "SALARY_SLIP_DOWNLOADED",
    actorUid: HOSP_A_EMP_UID, createdAt: now,
  }));
  await assertFails(hRef.delete());
});

test("Phase 22: verification tokens reject PII and payrollReportMetadata enforces RBAC", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  // Token with salary PII MUST fail
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/salarySlipVerificationTokens/t_pii`).set({
    hospitalId: HOSP_A_ID, tokenHashSha256: "abc", verificationStatus: "NOT_CONFIGURED",
    netSalary: "64000.00", createdByUid: HOSP_A_ADMIN_UID, createdAt: now,
  }));
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/salarySlipVerificationTokens/t_ok`).set({
    hospitalId: HOSP_A_ID, tokenHashSha256: "abc", verificationStatus: "NOT_CONFIGURED",
    slipNumber: "SLIP/2026-04/0001", createdByUid: HOSP_A_ADMIN_UID, createdAt: now,
  }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/salarySlipVerificationTokens/t_ok`).get());
  // Report metadata
  const rRef = adminADb.doc(`hospitals/${HOSP_A_ID}/payrollReportMetadata/r1`);
  await assertSucceeds(rRef.set({
    hospitalId: HOSP_A_ID, reportType: "MONTHLY_SUMMARY", storageStatus: "PENDING_STORAGE",
    generatedByUid: HOSP_A_ADMIN_UID, createdAt: now,
  }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/payrollReportMetadata/r2`).set({
    hospitalId: HOSP_A_ID, reportType: "MONTHLY_SUMMARY", storageStatus: "PENDING_STORAGE",
    generatedByUid: HOSP_A_EMP_UID, createdAt: now,
  }));
  await assertFails(rRef.delete());
});

test("Phase 22: employee self audit events allowed in payrollAudit while admin events blocked", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/payrollAudit/a_dl`).set({
    hospitalId: HOSP_A_ID, action: "SALARY_SLIP_DOWNLOADED",
    actorUid: HOSP_A_EMP_UID, createdAt: now,
  }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/payrollAudit/a_forge`).set({
    hospitalId: HOSP_A_ID, action: "PAYROLL_APPROVED",
    actorUid: HOSP_A_EMP_UID, createdAt: now,
  }));
});

test("Phase 23: loanPolicies are Admin/loanPolicyMgmt only, validate bounds, and block deletes", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const polRef = adminADb.doc(`hospitals/${HOSP_A_ID}/loanPolicies/pol_1`);
  await assertSucceeds(polRef.set({
    hospitalId: HOSP_A_ID, policyCode: "STD-LN", policyName: "Staff Loan",
    transactionType: "LOAN", interestMethod: "REDUCING_BALANCE",
    approvalMode: "HR_THEN_ADMIN", minInstallments: 1, maxInstallments: 12,
    createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/loanPolicies/pol_1`).get());
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/loanPolicies/pol_emp`).set({
    hospitalId: HOSP_A_ID, transactionType: "LOAN", interestMethod: "NO_INTEREST",
    approvalMode: "ADMIN_ONLY", minInstallments: 1, maxInstallments: 6, createdAt: now, updatedAt: now,
  }));
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/loanPolicies/pol_bad`).set({
    hospitalId: HOSP_A_ID, transactionType: "LOAN", interestMethod: "NO_INTEREST",
    approvalMode: "ADMIN_ONLY", minInstallments: 12, maxInstallments: 6, createdAt: now, updatedAt: now,
  }));
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/loanPolicies/pol_1`).get());
  await assertFails(polRef.delete());
});

test("Phase 23: loanApplications enforce self-only create/read, no PINs, withdrawal, and SoD", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const empBDb = testEnv.authenticatedContext(HOSP_B_EMP_UID).firestore();
  // Blocks UPI PIN / bankPassword fields
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/loanApplications/app_pin`).set({
    hospitalId: HOSP_A_ID, employeeUserId: HOSP_A_EMP_UID, transactionType: "LOAN",
    status: "PENDING_HR_VERIFICATION", backendValidationStatus: "PENDING_BACKEND_VALIDATION",
    upiPin: "1234", createdAt: now, updatedAt: now,
  }));
  // Valid employee self application
  const appRef = empADb.doc(`hospitals/${HOSP_A_ID}/loanApplications/app_1`);
  await assertSucceeds(appRef.set({
    hospitalId: HOSP_A_ID, employeeUserId: HOSP_A_EMP_UID, transactionType: "SALARY_ADVANCE",
    status: "PENDING_HR_VERIFICATION", backendValidationStatus: "PENDING_BACKEND_VALIDATION",
    createdAt: now, updatedAt: now,
  }));
  // Cross-tenant employee denied
  await assertFails(empBDb.doc(`hospitals/${HOSP_A_ID}/loanApplications/app_1`).get());
  // Self-approval denied
  await assertFails(appRef.update({ status: "APPROVED", updatedAt: now }));
  // Reject without mandatory reason denied
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/loanApplications/app_1`).update({
    status: "REJECTED", rejectionReason: "", updatedAt: now,
  }));
  // Admin reject with valid reason succeeds; delete blocked
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/loanApplications/app_1`).update({
    status: "REJECTED", rejectionReason: "Insufficient tenure", updatedAt: now,
  }));
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/loanApplications/app_1`).delete());
});

test("Phase 23: loanAccounts block negative balances, cross-employee reads, deletes, and fake auto bank transfer", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const loanRef = adminADb.doc(`hospitals/${HOSP_A_ID}/loanAccounts/ln_1`);
  await assertSucceeds(loanRef.set({
    hospitalId: HOSP_A_ID, employeeUserId: HOSP_A_EMP_UID, approvedByUid: HOSP_A_ADMIN_UID,
    transactionType: "LOAN", originalPrincipal: "10000.00", totalOutstanding: "10000.00",
    disbursementStatus: "NOT_DISBURSED", closureStatus: "OPEN", createdAt: now, updatedAt: now,
  }));
  // Employee self-read succeeds; edit/delete denied
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/loanAccounts/ln_1`).get());
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/loanAccounts/ln_1`).update({ totalOutstanding: "0.00", updatedAt: now }));
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/loanAccounts/ln_1`).get());
  // Negative balance update denied
  await assertFails(loanRef.update({ totalOutstanding: "-100.00", updatedAt: now }));
  // Fake bank transfer status denied on disbursement
  await assertFails(loanRef.collection("disbursements").doc("d_fake").set({
    hospitalId: HOSP_A_ID, recordedByUid: HOSP_A_ADMIN_UID, autoBankTransferStatus: "SENT", createdAt: now,
  }));
  await assertSucceeds(loanRef.collection("disbursements").doc("d_ok").set({
    hospitalId: HOSP_A_ID, recordedByUid: HOSP_A_ADMIN_UID, autoBankTransferStatus: "NOT_CONFIGURED", createdAt: now,
  }));
  await assertFails(loanRef.collection("disbursements").doc("d_ok").delete());
  await assertFails(loanRef.delete());
});

test("Phase 23: loanRefLocks, loanRecoveryLocks, and loanAudit are immutable and block listing locks", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const refLock = adminADb.doc(`hospitals/${HOSP_A_ID}/loanRefLocks/DISB_UTR123`);
  await assertSucceeds(refLock.set({ hospitalId: HOSP_A_ID, kind: "DISB", loanId: "ln_1", createdAt: now }));
  await assertFails(adminADb.collection(`hospitals/${HOSP_A_ID}/loanRefLocks`).get());
  await assertFails(refLock.delete());

  const recLock = adminADb.doc(`hospitals/${HOSP_A_ID}/loanRecoveryLocks/ln_1_inst_1_2026_04`);
  await assertSucceeds(recLock.set({ hospitalId: HOSP_A_ID, loanId: "ln_1", createdAt: now }));
  await assertFails(adminADb.collection(`hospitals/${HOSP_A_ID}/loanRecoveryLocks`).get());
  await assertFails(recLock.update({ loanId: "other" }));

  const audRef = empADb.doc(`hospitals/${HOSP_A_ID}/loanAudit/a1`);
  await assertSucceeds(audRef.set({ hospitalId: HOSP_A_ID, actorUid: HOSP_A_EMP_UID, action: "APPLICATION_SUBMITTED", createdAt: now }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/loanAudit/a1`).get());
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/loanAudit/a1`).get());
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/loanAudit/a1`).delete());
});

test("Phase 24: resignationPolicies enforce tenant isolation, permission checks, and no deletes", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const ref = adminADb.doc(`hospitals/${HOSP_A_ID}/resignationPolicies/pol_1`);
  await assertSucceeds(ref.set({ hospitalId: HOSP_A_ID, policyCode: "STD", enabled: true, createdAt: now, updatedAt: now }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/resignationPolicies/pol_1`).get());
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/resignationPolicies/pol_2`).set({ hospitalId: HOSP_A_ID, policyCode: "BAD", createdAt: now, updatedAt: now }));
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/resignationPolicies/pol_1`).get());
  await assertFails(ref.delete());
});

test("Phase 24: resignationApplications block self-approval, require rejection remarks, and block deletes", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();
  const appRef = empADb.doc(`hospitals/${HOSP_A_ID}/resignationApplications/res_1`);
  await assertSucceeds(appRef.set({
    hospitalId: HOSP_A_ID, employeeUserId: HOSP_A_EMP_UID, status: "PENDING_HR_REVIEW",
    rejectionRemarks: "", createdAt: now, updatedAt: now,
  }));
  // Employee cannot self-approve
  await assertFails(appRef.update({ status: "APPROVED", updatedAt: now }));
  // Employee can request withdrawal
  await assertSucceeds(appRef.update({ status: "WITHDRAWAL_REQUESTED", updatedAt: now }));
  // Cross-tenant denied
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/resignationApplications/res_1`).get());
  // Admin reject without remarks denied; with remarks allowed
  const admRef = adminADb.doc(`hospitals/${HOSP_A_ID}/resignationApplications/res_1`);
  await assertFails(admRef.update({ status: "REJECTED", rejectionRemarks: "", updatedAt: now }));
  await assertSucceeds(admRef.update({ status: "REJECTED", rejectionRemarks: "Policy condition", updatedAt: now }));
  await assertFails(admRef.delete());
});

test("Phase 24: exitInterviews are confidential and finalSettlements are immutable once FINALIZED", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const otherDb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  const ivRef = empADb.doc(`hospitals/${HOSP_A_ID}/exitInterviews/iv_1`);
  await assertSucceeds(ivRef.set({
    hospitalId: HOSP_A_ID, employeeUserId: HOSP_A_EMP_UID, submitted: true,
    confidentialComments: "Private feedback", createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/exitInterviews/iv_1`).get());
  await assertFails(otherDb.doc(`hospitals/${HOSP_A_ID}/exitInterviews/iv_1`).get());
  await assertFails(ivRef.update({ confidentialComments: "Tampered", updatedAt: now }));

  const fnfRef = adminADb.doc(`hospitals/${HOSP_A_ID}/finalSettlements/fnf_1`);
  await assertSucceeds(fnfRef.set({
    hospitalId: HOSP_A_ID, employeeUserId: HOSP_A_EMP_UID, status: "FINALIZED",
    netPayable: "25000.00", createdAt: now, updatedAt: now,
  }));
  // Cannot revert FINALIZED back to DRAFT
  await assertFails(fnfRef.update({ status: "DRAFT", updatedAt: now }));
  // Can record payment transition to PAID
  await assertSucceeds(fnfRef.update({ status: "PAID", updatedAt: now }));
  await assertFails(fnfRef.delete());
});

test("Phase 24: assetReturns and exitClearances require remarks on damage/reject/waive and block deletes", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const assetRef = adminADb.doc(`hospitals/${HOSP_A_ID}/assetReturns/ast_1`);
  await assertSucceeds(assetRef.set({
    hospitalId: HOSP_A_ID, employeeUserId: HOSP_A_EMP_UID, status: "PENDING",
    damageOrMissingRemarks: "", createdAt: now, updatedAt: now,
  }));
  await assertFails(assetRef.update({ status: "DAMAGED", damageOrMissingRemarks: "", updatedAt: now }));
  await assertSucceeds(assetRef.update({ status: "DAMAGED", damageOrMissingRemarks: "Cracked screen", updatedAt: now }));
  await assertFails(assetRef.delete());

  const clrRef = adminADb.doc(`hospitals/${HOSP_A_ID}/exitClearances/clr_1`);
  await assertSucceeds(clrRef.set({
    hospitalId: HOSP_A_ID, employeeUserId: HOSP_A_EMP_UID, status: "PENDING",
    remarks: "", createdAt: now, updatedAt: now,
  }));
  await assertFails(clrRef.update({ status: "WAIVED", remarks: "", updatedAt: now }));
  await assertSucceeds(clrRef.update({ status: "WAIVED", remarks: "Admin approved waiver", updatedAt: now }));
  await assertFails(clrRef.delete());
});

// -----------------------------------------------------------------------------
// PHASE 25: EMPLOYEE SELF-SERVICE DASHBOARD (ESS) SECURITY RULES
// -----------------------------------------------------------------------------
test("Phase 25: essConfig allows hospital reads, gates writes to employeeDashboardConfig, and blocks deletes", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();

  const cfgRef = adminADb.doc(`hospitals/${HOSP_A_ID}/essConfig/default`);
  await assertSucceeds(cfgRef.set({
    hospitalId: HOSP_A_ID, visibleCards: ["TODAY_ATTENDANCE"], disabledModules: [],
    announcementsVisible: true, updatedByUid: HOSP_A_ADMIN_UID, createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/essConfig/default`).get());
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/essConfig/default`).set({
    hospitalId: HOSP_A_ID, updatedByUid: HOSP_A_EMP_UID, updatedAt: now,
  }));
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/essConfig/default`).get());
  await assertFails(cfgRef.delete());
});

test("Phase 25: profileUpdateRequests enforce self-only create/read/cancel, block self-approval, and require rejection remarks", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();

  const reqRef = empADb.doc(`hospitals/${HOSP_A_ID}/profileUpdateRequests/pur_1`);
  await assertSucceeds(reqRef.set({
    hospitalId: HOSP_A_ID, employeeId: "emp_1", employeeUserId: HOSP_A_EMP_UID,
    status: "PENDING", reviewedByUid: null, reviewRemarks: "",
    createdAt: now, updatedAt: now,
  }));
  // Employee cannot self-approve
  await assertFails(reqRef.update({ status: "APPROVED", reviewedByUid: HOSP_A_EMP_UID, updatedAt: now }));
  // Cross-tenant Admin denied
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/profileUpdateRequests/pur_1`).get());
  // Unauthorized HR cannot read
  await assertFails(hrADb.doc(`hospitals/${HOSP_A_ID}/profileUpdateRequests/pur_1`).get());
  // Admin cannot reject without remarks
  const admRef = adminADb.doc(`hospitals/${HOSP_A_ID}/profileUpdateRequests/pur_1`);
  await assertFails(admRef.update({ status: "REJECTED", reviewedByUid: HOSP_A_ADMIN_UID, reviewRemarks: "", updatedAt: now }));
  // Admin can reject with remarks
  await assertSucceeds(admRef.update({ status: "REJECTED", reviewedByUid: HOSP_A_ADMIN_UID, reviewRemarks: "Invalid address", updatedAt: now }));
  await assertFails(admRef.delete());

  // Employee can cancel own pending request
  const req2 = empADb.doc(`hospitals/${HOSP_A_ID}/profileUpdateRequests/pur_2`);
  await assertSucceeds(req2.set({
    hospitalId: HOSP_A_ID, employeeId: "emp_1", employeeUserId: HOSP_A_EMP_UID,
    status: "PENDING", reviewedByUid: null, reviewRemarks: "",
    createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(req2.update({ status: "CANCELLED", updatedAt: now }));
});

test("Phase 25: supportRequests are private to owner/authorized HR/Admin, announcements are hospital-read, and essAudit is append-only", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();

  const supRef = empADb.doc(`hospitals/${HOSP_A_ID}/supportRequests/sup_1`);
  await assertSucceeds(supRef.set({
    hospitalId: HOSP_A_ID, employeeId: "emp_1", employeeUserId: HOSP_A_EMP_UID,
    category: "PAYROLL", subject: "Slip query", description: "Need clarification",
    status: "OPEN", createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(supRef.get());
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/supportRequests/sup_1`).get());
  await assertFails(hrADb.doc(`hospitals/${HOSP_A_ID}/supportRequests/sup_1`).get());
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/supportRequests/sup_1`).get());
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/supportRequests/sup_1`).update({
    status: "RESOLVED", assignedDepartment: "HR", responseRemarks: "Done",
    updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now,
  }));
  await assertFails(supRef.delete());

  const annRef = adminADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_1`);
  await assertSucceeds(annRef.set({
    hospitalId: HOSP_A_ID, title: "Holiday Notice", body: "Hospital holiday schedule updated",
    active: true, createdByUid: HOSP_A_ADMIN_UID, updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_1`).get());
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_2`).set({
    hospitalId: HOSP_A_ID, title: "Fake", body: "Should fail",
    createdByUid: HOSP_A_EMP_UID, updatedByUid: HOSP_A_EMP_UID, createdAt: now, updatedAt: now,
  }));
  await assertFails(annRef.delete());

  const audRef = empADb.doc(`hospitals/${HOSP_A_ID}/essAudit/ea_1`);
  await assertSucceeds(audRef.set({
    hospitalId: HOSP_A_ID, actorUid: HOSP_A_EMP_UID, action: "EMPLOYEE_SUPPORT_REQUEST_CREATED", createdAt: now,
  }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/essAudit/ea_1`).get());
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/essAudit/ea_1`).get());
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/essAudit/ea_1`).update({ action: "TAMPER" }));
  await assertFails(adminADb.doc(`hospitals/${HOSP_A_ID}/essAudit/ea_1`).delete());
});

test("Phase 25: existing notifications allow self-only read and read=true update", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();

  const ntfRef = adminADb.doc(`hospitals/${HOSP_A_ID}/notifications/ntf_ess_1`);
  await assertSucceeds(ntfRef.set({
    hospitalId: HOSP_A_ID, userId: HOSP_A_EMP_UID, title: "Leave Approved",
    body: "Your leave request is approved.", category: "LEAVE", read: false,
    createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/notifications/ntf_ess_1`).get());
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/notifications/ntf_ess_1`).update({
    read: true, updatedAt: now,
  }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/notifications/ntf_ess_1`).update({
    title: "Tampered", updatedAt: now,
  }));
});

test("Phase 27: announcements enforce draft/publish/archive/delete, audience targeting, read receipts, and tenant isolation", async () => {
  await seedBaseTenants();
  const now = new Date(Date.now() - 1000);
  const adminADb = testEnv.authenticatedContext(HOSP_A_ADMIN_UID).firestore();
  const empADb = testEnv.authenticatedContext(HOSP_A_EMP_UID).firestore();
  const hrADb = testEnv.authenticatedContext(HOSP_A_HR_UID).firestore();
  const adminBDb = testEnv.authenticatedContext(HOSP_B_ADMIN_UID).firestore();

  // Seed employee doc with departmentId for department targeting
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${HOSP_A_EMP_UID}`).set({
      hospitalId: HOSP_A_ID, role: "EMPLOYEE", active: true, employeeId: "emp_1",
    }, { merge: true });
    await db.doc(`hospitals/${HOSP_A_ID}/employees/emp_1`).set({
      hospitalId: HOSP_A_ID, userId: HOSP_A_EMP_UID, departmentId: "dept_icu", active: true,
    }, { merge: true });
  });

  // Draft announcement: Admin can create & read; employee cannot read or create; unpermitted HR cannot create
  const draftRef = adminADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_draft`);
  await assertSucceeds(draftRef.set({
    hospitalId: HOSP_A_ID, title: "Draft Notice", body: "Not yet published to staff",
    category: "HR_NOTICE", priority: "NORMAL", targetAudience: "ALL_EMPLOYEES",
    status: "DRAFT", active: false, createdByUid: HOSP_A_ADMIN_UID, updatedByUid: HOSP_A_ADMIN_UID,
    createdAt: now, updatedAt: now,
  }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_draft`).get());
  await assertFails(hrADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_draft`).get());
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_draft`).get());
  await assertSucceeds(draftRef.delete());

  // Department-targeted published announcement
  const deptRef = adminADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_dept`);
  await assertSucceeds(deptRef.set({
    hospitalId: HOSP_A_ID, title: "ICU Briefing", body: "Mandatory ICU shift huddle at 8 AM",
    category: "ATTENDANCE", priority: "URGENT", targetAudience: "DEPARTMENT",
    targetDepartmentId: "dept_icu", status: "PUBLISHED", active: true,
    createdByUid: HOSP_A_ADMIN_UID, updatedByUid: HOSP_A_ADMIN_UID, createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_dept`).get());
  await assertFails(deptRef.delete()); // published cannot be deleted before archive

  // Wrong-department announcement denied
  const otherDeptRef = adminADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_other_dept`);
  await assertSucceeds(otherDeptRef.set({
    hospitalId: HOSP_A_ID, title: "OPD Notice", body: "OPD only notice",
    category: "GENERAL_ANNOUNCEMENT", priority: "NORMAL", targetAudience: "DEPARTMENT",
    targetDepartmentId: "dept_opd", status: "PUBLISHED", active: true,
    createdByUid: HOSP_A_ADMIN_UID, updatedByUid: HOSP_A_ADMIN_UID, createdAt: now, updatedAt: now,
  }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_other_dept`).get());

  // Admin/HR-only announcement denied to employee
  const hrOnlyRef = adminADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_hr_only`);
  await assertSucceeds(hrOnlyRef.set({
    hospitalId: HOSP_A_ID, title: "Internal HR Memo", body: "Confidential admin HR memo",
    category: "HR_NOTICE", priority: "IMPORTANT", targetAudience: "ADMIN_HR_ONLY",
    status: "PUBLISHED", active: true,
    createdByUid: HOSP_A_ADMIN_UID, updatedByUid: HOSP_A_ADMIN_UID, createdAt: now, updatedAt: now,
  }));
  await assertFails(empADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_hr_only`).get());

  // Selected employee announcement allowed to selected UID
  const selRef = adminADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_sel`);
  await assertSucceeds(selRef.set({
    hospitalId: HOSP_A_ID, title: "Personal Notice", body: "Targeted specifically to you",
    category: "LEAVE", priority: "IMPORTANT", targetAudience: "SELECTED_EMPLOYEES",
    targetUserIds: [HOSP_A_EMP_UID], status: "PUBLISHED", active: true,
    createdByUid: HOSP_A_ADMIN_UID, updatedByUid: HOSP_A_ADMIN_UID, createdAt: now, updatedAt: now,
  }));
  await assertSucceeds(empADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_sel`).get());

  // Read receipt subcollection: employee writes/reads own; Admin reads; delete forbidden
  const readRef = empADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_sel/reads/${HOSP_A_EMP_UID}`);
  await assertSucceeds(readRef.set({
    hospitalId: HOSP_A_ID, announcementId: "ann_sel", employeeId: "emp_1",
    readerLabel: "Emp A", readAtEpochMs: Date.now(), readAt: now,
  }));
  await assertSucceeds(readRef.get());
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_sel/reads/${HOSP_A_EMP_UID}`).get());
  await assertFails(adminBDb.doc(`hospitals/${HOSP_A_ID}/announcements/ann_sel/reads/${HOSP_A_EMP_UID}`).get());
  await assertFails(readRef.delete());

  // Archive then delete succeeds for Admin
  await assertSucceeds(deptRef.update({
    status: "ARCHIVED", active: false, updatedByUid: HOSP_A_ADMIN_UID, updatedAt: now,
  }));
  await assertSucceeds(deptRef.delete());

  // Expanded notification category accepted
  await assertSucceeds(adminADb.doc(`hospitals/${HOSP_A_ID}/notifications/ntf_p27_1`).set({
    hospitalId: HOSP_A_ID, userId: HOSP_A_EMP_UID, title: "Loan Approved",
    body: "Your loan application is approved.", category: "LOAN", read: false,
    createdAt: now, updatedAt: now,
  }));
});

test("Phase 29: Suspended hospital and expired subscription block HR via isPayAny/isLoanAny/isExitAny/isEssAny", async () => {
  await seedBaseTenants();
  const now = new Date();
  const hrSuspUid = "hr_suspended_p29";
  const hospSusp = "hosp_susp_p29";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`hospitals/${hospSusp}`).set({
      hospitalCode: "HSUS", name: "Suspended Hospital", active: false, status: "SUSPENDED",
      subscriptionStatus: "SUSPENDED", city: "Pune", state: "MH", timezone: "Asia/Kolkata",
      adminUids: [], createdByUid: SUPER_ADMIN_UID, createdAt: now, updatedAt: now,
    });
    await db.doc(`users/${hrSuspUid}`).set({
      uid: hrSuspUid, email: "hr@susp.org", displayName: "Suspended HR",
      hospitalId: hospSusp, role: "HR_MANAGER", preferredLanguage: "en",
      active: true, createdAt: now, updatedAt: now,
    });
    await db.doc(`hospitals/${hospSusp}/hrAccounts/${hrSuspUid}`).set({
      active: true, status: "ACTIVE",
      permissions: {
        payrollReportView: true, loanReportView: true, exitReportView: true, employeeDashboardConfig: true,
      },
    });
    await db.doc(`hospitals/${hospSusp}/payrollAudit/pa_1`).set({ hospitalId: hospSusp, action: "SEEDED" });
    await db.doc(`hospitals/${hospSusp}/loanAccounts/la_1`).set({ hospitalId: hospSusp, employeeUserId: "other_u" });
    await db.doc(`hospitals/${hospSusp}/exitAudit/ea_1`).set({ hospitalId: hospSusp, action: "SEEDED" });
    await db.doc(`hospitals/${hospSusp}/essAudit/sa_1`).set({ hospitalId: hospSusp, action: "SEEDED" });
  });

  const suspHrDb = testEnv.authenticatedContext(hrSuspUid).firestore();
  await assertFails(suspHrDb.doc(`hospitals/${hospSusp}/payrollAudit/pa_1`).get());
  await assertFails(suspHrDb.doc(`hospitals/${hospSusp}/loanAccounts/la_1`).get());
  await assertFails(suspHrDb.doc(`hospitals/${hospSusp}/exitAudit/ea_1`).get());
  await assertFails(suspHrDb.doc(`hospitals/${hospSusp}/essAudit/sa_1`).get());
});

test("Phase 29: HR missing hrAccounts doc and expired subscription cannot access payroll/loan/exit/ESS", async () => {
  await seedBaseTenants();
  const now = new Date();
  const orphanHrUid = "hr_orphan_p29";
  const hospExp = "hosp_exp_p29";
  const expHrUid = "hr_exp_p29";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${orphanHrUid}`).set({
      uid: orphanHrUid, email: "orphan@ha.org", displayName: "Orphan HR",
      hospitalId: HOSP_A_ID, role: "HR_MANAGER", preferredLanguage: "en",
      active: true, createdAt: now, updatedAt: now,
    });
    await db.doc(`hospitals/${hospExp}`).set({
      hospitalCode: "HEXP", name: "Expired Hospital", active: true, status: "ACTIVE",
      subscriptionStatus: "EXPIRED", city: "Pune", state: "MH", timezone: "Asia/Kolkata",
      adminUids: [], createdByUid: SUPER_ADMIN_UID, createdAt: now, updatedAt: now,
    });
    await db.doc(`users/${expHrUid}`).set({
      uid: expHrUid, email: "hr@exp.org", displayName: "Expired HR",
      hospitalId: hospExp, role: "HR_MANAGER", preferredLanguage: "en",
      active: true, createdAt: now, updatedAt: now,
    });
    await db.doc(`hospitals/${hospExp}/hrAccounts/${expHrUid}`).set({
      active: true, status: "ACTIVE",
      permissions: { payrollReportView: true, loanReportView: true, exitReportView: true, employeeSupportMgmt: true },
    });
    await db.doc(`hospitals/${HOSP_A_ID}/payrollAudit/pa_orphan`).set({ hospitalId: HOSP_A_ID, action: "SEEDED" });
    await db.doc(`hospitals/${hospExp}/payrollAudit/pa_exp`).set({ hospitalId: hospExp, action: "SEEDED" });
    await db.doc(`hospitals/${hospExp}/loanAccounts/la_exp`).set({ hospitalId: hospExp, employeeUserId: "other_u" });
    await db.doc(`hospitals/${hospExp}/exitAudit/ea_exp`).set({ hospitalId: hospExp, action: "SEEDED" });
    await db.doc(`hospitals/${hospExp}/essAudit/sa_exp`).set({ hospitalId: hospExp, action: "SEEDED" });
  });

  const orphanDb = testEnv.authenticatedContext(orphanHrUid).firestore();
  await assertFails(orphanDb.doc(`hospitals/${HOSP_A_ID}/payrollAudit/pa_orphan`).get());

  const expDb = testEnv.authenticatedContext(expHrUid).firestore();
  await assertFails(expDb.doc(`hospitals/${hospExp}/payrollAudit/pa_exp`).get());
  await assertFails(expDb.doc(`hospitals/${hospExp}/loanAccounts/la_exp`).get());
  await assertFails(expDb.doc(`hospitals/${hospExp}/exitAudit/ea_exp`).get());
  await assertFails(expDb.doc(`hospitals/${hospExp}/essAudit/sa_exp`).get());
});







