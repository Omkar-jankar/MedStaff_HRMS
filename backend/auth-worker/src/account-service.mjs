// Authoritative server-side identity resolution, eligibility checks, and provisioning
// service for MedStaff HRMS. Firestore remains the SINGLE source of truth for users,
// roles, hospitals, subscriptions, HR permissions (63 flags), and employees.

import {
  DEFAULT_AUTH_SECURITY_CONFIG,
  ROLES,
  emailIndexKey,
  generateId,
  generateSecurePassword,
  isValidEmail,
  isValidIsoDate,
  isValidSafeId,
  mobileIndexKey,
  normalizeEmail,
  normalizeIndianMobile,
  normalizeUserId,
  sanitizeAuthConfig,
  sanitizePermissions,
  userIdIndexKey,
} from './constants.mjs';

export function resolveEffectiveSubscriptionStatus(hospital, nowMs) {
  const raw = hospital?.subscriptionStatus ? String(hospital.subscriptionStatus).toUpperCase() : null;
  if (!raw) return null;
  const expiry = typeof hospital.subscriptionExpiryAt === 'number' ? hospital.subscriptionExpiryAt : null;
  const cancelAt = typeof hospital.subscriptionCancelEffectiveAt === 'number'
    ? hospital.subscriptionCancelEffectiveAt
    : null;

  if (raw === 'SUSPENDED' || raw === 'PENDING') return raw;
  if (raw === 'EXPIRED') return 'EXPIRED';
  if (raw === 'CANCELLED') {
    if (cancelAt !== null && cancelAt <= nowMs) return 'CANCELLED';
    if (expiry !== null && expiry <= nowMs) return 'EXPIRED';
    return 'CANCELLED';
  }
  if ((raw === 'ACTIVE' || raw === 'TRIAL') && expiry !== null && expiry <= nowMs) {
    return 'EXPIRED';
  }
  return raw;
}

export function isSubscriptionAllowed(hospital, nowMs) {
  const raw = hospital?.subscriptionStatus ? String(hospital.subscriptionStatus).toUpperCase() : null;
  if (!raw) return { allowed: true, status: null, code: null };
  const effective = resolveEffectiveSubscriptionStatus(hospital, nowMs);
  const expiry = typeof hospital.subscriptionExpiryAt === 'number' ? hospital.subscriptionExpiryAt : null;
  const cancelAt = typeof hospital.subscriptionCancelEffectiveAt === 'number'
    ? hospital.subscriptionCancelEffectiveAt
    : null;

  const allowed =
    effective === 'ACTIVE' ||
    effective === 'TRIAL' ||
    (effective === 'CANCELLED' &&
      cancelAt !== null &&
      cancelAt > nowMs &&
      (expiry === null || expiry > nowMs));

  if (allowed) return { allowed: true, status: effective, code: null };

  const codeMap = {
    EXPIRED: 'SUBSCRIPTION_EXPIRED',
    SUSPENDED: 'SUBSCRIPTION_SUSPENDED',
    PENDING: 'SUBSCRIPTION_PENDING',
    CANCELLED: 'SUBSCRIPTION_CANCELLED',
  };
  return {
    allowed: false,
    status: effective,
    code: codeMap[effective] || 'SUBSCRIPTION_EXPIRED',
  };
}

export class AccountService {
  constructor({ firestore, identity, d1Store, configCacheMs = 60_000 }) {
    this.firestore = firestore;
    this.identity = identity;
    this.d1Store = d1Store;
    this.configCacheMs = configCacheMs;
    this._cfgCache = null;
    this._cfgExpiresAt = 0;
  }

  async loadSecurityConfig(nowMs = Date.now()) {
    if (this._cfgCache && this._cfgExpiresAt > nowMs) {
      return this._cfgCache;
    }
    try {
      const doc = await this.firestore.getDoc('platformSettings/authSecurityConfig');
      const cfg = doc ? sanitizeAuthConfig(doc) : { ...DEFAULT_AUTH_SECURITY_CONFIG };
      this._cfgCache = cfg;
      this._cfgExpiresAt = nowMs + this.configCacheMs;
      return cfg;
    } catch {
      return { ...DEFAULT_AUTH_SECURITY_CONFIG };
    }
  }

  async getAuthoritativeCaller(uid) {
    if (!uid) return null;
    const superDoc = await this.firestore.getDoc(`superAdmins/${uid}`);
    if (superDoc && superDoc.active === true) {
      return {
        uid,
        role: ROLES.SUPER_ADMIN,
        hospitalId: null,
        employeeId: null,
        active: true,
      };
    }
    const userDoc = await this.firestore.getDoc(`users/${uid}`);
    if (!userDoc || userDoc.active !== true) return null;
    return {
      uid,
      role: String(userDoc.role || '').toUpperCase(),
      hospitalId: userDoc.hospitalId || null,
      employeeId: userDoc.employeeId || null,
      displayName: userDoc.displayName || 'MedStaff User',
      email: userDoc.email || '',
      active: userDoc.active === true,
    };
  }

  async resolveAccountByUserId(rawUserId) {
    const normalized = normalizeUserId(rawUserId);
    const key = userIdIndexKey(normalized);
    if (!normalized || !key) return null;

    // 1. Check D1 runtime pointer first (fast path for Super Admin & provisioned accounts)
    const stateRow = await this.d1Store.getUserStateByUserIdNorm(normalized);
    if (stateRow?.uid) {
      return {
        uid: stateRow.uid,
        userIdNorm: stateRow.user_id_norm,
        authEmail: stateRow.auth_email,
        mustChangePassword: Number(stateRow.must_change_password) === 1,
      };
    }

    // 2. Fallback: Hospital Admin index in Firestore
    const adminIdx = await this.firestore.getDoc(`adminUserIdIndex/${key}`);
    if (adminIdx?.hospitalId) {
      const hAdmin = await this.firestore.getDoc(`hospitalAdminIndex/${adminIdx.hospitalId}`);
      if (hAdmin?.adminUid && hAdmin?.adminEmailLower) {
        return {
          uid: hAdmin.adminUid,
          userIdNorm: normalized,
          authEmail: normalizeEmail(hAdmin.adminEmailLower),
          mustChangePassword: hAdmin.mustChangePasswordOnFirstLogin === true,
        };
      }
    }

    // 3. Fallback: Global index (HR Manager / Employee) in Firestore
    const globalIdx = await this.firestore.getDoc(`globalUserIdIndex/${key}`);
    if (globalIdx?.hospitalId && globalIdx?.ownerId && globalIdx?.role) {
      const role = String(globalIdx.role).toUpperCase();
      if (role === ROLES.HR_MANAGER) {
        // Prefer doc keyed by authUid; also support legacy ownerId
        const hrDoc = await this.firestore.getDoc(`hospitals/${globalIdx.hospitalId}/hrAccounts/${globalIdx.ownerId}`);
        if (hrDoc?.authUid && hrDoc?.emailLower) {
          return {
            uid: hrDoc.authUid,
            userIdNorm: normalized,
            authEmail: normalizeEmail(hrDoc.emailLower),
            mustChangePassword: hrDoc.mustChangePasswordOnFirstLogin === true,
          };
        }
      } else if (role === ROLES.EMPLOYEE) {
        const empDoc = await this.firestore.getDoc(`hospitals/${globalIdx.hospitalId}/employees/${globalIdx.ownerId}`);
        if (empDoc?.userId && !String(empDoc.userId).startsWith('pending_') && (empDoc.emailLower || empDoc.email)) {
          return {
            uid: empDoc.userId,
            userIdNorm: normalized,
            authEmail: normalizeEmail(empDoc.emailLower || empDoc.email),
            mustChangePassword: false,
          };
        }
      }
    }

    return null;
  }

  async evaluateEligibility(uid, nowMs = Date.now(), sessionRow = null) {
    const superDoc = await this.firestore.getDoc(`superAdmins/${uid}`);
    const userDoc = await this.firestore.getDoc(`users/${uid}`);
    const userState = await this.d1Store.getUserStateByUid(uid);

    if (superDoc) {
      if (superDoc.active !== true) {
        return {
          allowed: false,
          status: 403,
          code: 'ACCOUNT_INACTIVE',
          message: 'This Super Admin account is inactive.',
        };
      }
      const mustChange = Number(userState?.must_change_password) === 1 || Number(sessionRow?.must_change_password) === 1;
      return {
        allowed: true,
        snapshot: {
          uid,
          userId: userState?.user_id_norm || sessionRow?.user_id_norm || normalizeUserId(userDoc?.email || 'SUPERADMIN'),
          displayName: userDoc?.displayName || 'Super Admin',
          role: ROLES.SUPER_ADMIN,
          accountStatus: 'ACTIVE',
          hospitalId: null,
          hospitalName: null,
          hospitalStatus: null,
          subscriptionStatus: null,
          subscriptionExpiryAtEpochMs: null,
          subscriptionCancelEffectiveAtEpochMs: null,
          employeeId: null,
          employmentStatus: null,
          mustChangePassword: mustChange,
          sessionRevoked: Number(sessionRow?.revoked) === 1,
        },
      };
    }

    if (!userDoc) {
      return {
        allowed: false,
        status: 403,
        code: 'UNAUTHORIZED_ROLE',
        message: 'Account profile is not provisioned in the system.',
      };
    }

    const role = String(userDoc.role || '').toUpperCase();
    if (![ROLES.HOSPITAL_ADMIN, ROLES.HR_MANAGER, ROLES.EMPLOYEE].includes(role)) {
      return {
        allowed: false,
        status: 403,
        code: 'UNAUTHORIZED_ROLE',
        message: 'Account role is not authorized.',
      };
    }

    if (userDoc.active !== true) {
      return {
        allowed: false,
        status: 403,
        code: 'ACCOUNT_INACTIVE',
        message: 'Your account is inactive. Contact your administrator.',
      };
    }

    const hospitalId = userDoc.hospitalId ? String(userDoc.hospitalId).trim() : '';
    if (!hospitalId) {
      return {
        allowed: false,
        status: 403,
        code: 'UNAUTHORIZED_ROLE',
        message: 'Account is not assigned to a valid hospital tenant.',
      };
    }

    const hospital = await this.firestore.getDoc(`hospitals/${hospitalId}`);
    if (!hospital) {
      return {
        allowed: false,
        status: 403,
        code: 'HOSPITAL_INACTIVE',
        message: 'Assigned hospital record was not found.',
      };
    }

    const hospitalStatus = String(hospital.status || (hospital.active ? 'ACTIVE' : 'INACTIVE')).toUpperCase();
    if (hospital.active !== true || hospitalStatus !== 'ACTIVE') {
      return {
        allowed: false,
        status: 403,
        code: hospitalStatus === 'SUSPENDED' ? 'HOSPITAL_SUSPENDED' : 'HOSPITAL_INACTIVE',
        message:
          hospitalStatus === 'SUSPENDED'
            ? 'Your hospital account has been suspended by platform administration.'
            : 'Your hospital account is currently inactive.',
      };
    }

    const subCheck = isSubscriptionAllowed(hospital, nowMs);
    let employmentStatus = null;
    let mustChange = Number(userState?.must_change_password) === 1;

    if (role === ROLES.HOSPITAL_ADMIN) {
      const adminIdx = await this.firestore.getDoc(`hospitalAdminIndex/${hospitalId}`);
      if (adminIdx && adminIdx.active === false) {
        return {
          allowed: false,
          status: 403,
          code: 'ACCOUNT_INACTIVE',
          message: 'Hospital Admin account is inactive.',
        };
      }
      if (adminIdx?.mustChangePasswordOnFirstLogin === true) mustChange = true;
    }

    if (role === ROLES.HR_MANAGER) {
      // CRITICAL Firestore Rules alignment: HR permissions are looked up at /hrAccounts/{authUid}
      const hrDoc = await this.firestore.getDoc(`hospitals/${hospitalId}/hrAccounts/${uid}`);
      if (!hrDoc || hrDoc.active !== true || String(hrDoc.status || '').toUpperCase() !== 'ACTIVE') {
        return {
          allowed: false,
          status: 403,
          code: 'ACCOUNT_INACTIVE',
          message: 'HR account is inactive or pending activation.',
        };
      }
      if (hrDoc.mustChangePasswordOnFirstLogin === true) mustChange = true;
    }

    if (role === ROLES.EMPLOYEE && userDoc.employeeId) {
      const empDoc = await this.firestore.getDoc(`hospitals/${hospitalId}/employees/${userDoc.employeeId}`);
      if (!empDoc || empDoc.active === false || empDoc.loginActive !== true) {
        return {
          allowed: false,
          status: 403,
          code: 'EMPLOYEE_INACTIVE',
          message: 'Employee login is inactive. Contact Hospital HR.',
        };
      }
      employmentStatus = String(empDoc.employmentStatus || 'ACTIVE').toUpperCase();
      if (['SUSPENDED', 'RESIGNED', 'TERMINATED', 'EXITED'].includes(employmentStatus)) {
        return {
          allowed: false,
          status: 403,
          code: 'EMPLOYEE_INACTIVE',
          message: 'Your employee profile is no longer active.',
        };
      }
    }

    const snapshot = {
      uid,
      userId: userState?.user_id_norm || sessionRow?.user_id_norm || normalizeUserId(userDoc.email || uid),
      displayName: userDoc.displayName || 'MedStaff User',
      role,
      accountStatus: 'ACTIVE',
      hospitalId,
      hospitalName: hospital.name || null,
      hospitalStatus,
      subscriptionStatus: subCheck.status,
      subscriptionExpiryAtEpochMs: typeof hospital.subscriptionExpiryAt === 'number' ? hospital.subscriptionExpiryAt : null,
      subscriptionCancelEffectiveAtEpochMs:
        typeof hospital.subscriptionCancelEffectiveAt === 'number'
          ? hospital.subscriptionCancelEffectiveAt
          : null,
      employeeId: userDoc.employeeId || null,
      employmentStatus,
      mustChangePassword: mustChange,
      sessionRevoked: Number(sessionRow?.revoked) === 1,
    };

    return {
      allowed: true,
      subscriptionBlocked: !subCheck.allowed,
      subscriptionCode: subCheck.code,
      snapshot,
    };
  }

  // ---------------------------------------------------------------------------
  // Phase 3: Hospital Admin Provisioning (Super Admin only)
  // ---------------------------------------------------------------------------
  async provisionHospitalAdmin({ callerUid, hospitalId, body, nowMs = Date.now() }) {
    if (!isValidSafeId(hospitalId)) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Invalid hospital ID.' } };
    }
    const caller = await this.getAuthoritativeCaller(callerUid);
    if (!caller || caller.role !== ROLES.SUPER_ADMIN) {
      return { status: 403, body: { code: 'UNAUTHORIZED_ROLE', message: 'Only Super Admin can provision Hospital Admin accounts.' } };
    }

    const fullName = String(body.fullName || '').trim();
    const mobile = normalizeIndianMobile(body.mobile) || String(body.mobile || '').trim();
    const email = normalizeEmail(body.email);
    const userIdNorm = normalizeUserId(body.userId);
    const tempPassword = String(body.temporaryPassword || '') || generateSecurePassword(16);

    if (fullName.length < 2 || !isValidEmail(email) || !userIdNorm) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Valid full name, email, and User ID are required.' } };
    }

    const hospital = await this.firestore.getDoc(`hospitals/${hospitalId}`);
    if (!hospital) {
      return { status: 404, body: { code: 'NOT_FOUND', message: 'Hospital does not exist.' } };
    }

    const existingAdminIdx = await this.firestore.getDoc(`hospitalAdminIndex/${hospitalId}`);
    if (existingAdminIdx?.adminUid) {
      return { status: 409, body: { code: 'DUPLICATE', message: 'This hospital already has an active Hospital Admin account.' } };
    }

    const uKey = userIdIndexKey(userIdNorm);
    const eKey = emailIndexKey(email);
    const existingU = await this.firestore.getDoc(`adminUserIdIndex/${uKey}`);
    if (existingU && existingU.hospitalId !== hospitalId) {
      return { status: 409, body: { code: 'DUPLICATE', message: 'Admin User ID is already in use.' } };
    }
    const existingE = await this.firestore.getDoc(`adminEmailIndex/${eKey}`);
    if (existingE && existingE.hospitalId !== hospitalId) {
      return { status: 409, body: { code: 'DUPLICATE', message: 'Admin email is already assigned to another hospital.' } };
    }

    let createdAuthUser = null;
    try {
      createdAuthUser = await this.identity.createUser({
        email,
        password: tempPassword,
        displayName: fullName,
        disabled: false,
      });
    } catch (err) {
      if (String(err.firebaseCode || '').includes('EMAIL_EXISTS')) {
        return { status: 409, body: { code: 'DUPLICATE', message: 'An authentication account with this email already exists.' } };
      }
      throw err;
    }

    const uid = createdAuthUser.uid;
    const nowIso = new Date(nowMs);
    try {
      await this.firestore.setDoc(`users/${uid}`, {
        uid,
        email,
        displayName: fullName,
        hospitalId,
        role: ROLES.HOSPITAL_ADMIN,
        employeeId: null,
        preferredLanguage: 'en',
        fcmTokens: [],
        active: true,
        createdAt: nowIso,
        updatedAt: nowIso,
      });
      await this.d1Store.upsertUserState({
        uid,
        userIdNorm,
        authEmail: email,
        mustChangePassword: true,
        nowMs,
      });
      // Update hospitalAdminIndex & hospital only if already created by client or upsert cleanly
      await this.firestore.patchDoc(`hospitals/${hospitalId}`, {
        primaryAdminUid: uid,
        primaryAdminUserId: userIdNorm,
        primaryAdminName: fullName,
        primaryAdminEmail: email,
        primaryAdminMobile: mobile,
        primaryAdminStatus: 'ACTIVE',
        mustChangePasswordOnFirstLogin: true,
        adminUids: [uid],
        updatedAt: nowIso,
      });
      if (existingAdminIdx) {
        await this.firestore.patchDoc(`hospitalAdminIndex/${hospitalId}`, {
          adminUid: uid,
          active: true,
          status: 'ACTIVE',
          mustChangePasswordOnFirstLogin: true,
          updatedAt: nowIso,
        });
      } else {
        await this.firestore.setDoc(`hospitalAdminIndex/${hospitalId}`, {
          hospitalId,
          adminUserId: userIdNorm,
          adminEmailLower: email,
          adminFullName: fullName,
          adminMobile: mobile,
          adminUid: uid,
          active: true,
          status: 'ACTIVE',
          mustChangePasswordOnFirstLogin: true,
          createdByUid: callerUid,
          createdAt: nowIso,
          updatedAt: nowIso,
        });
      }
      if (!existingU) {
        await this.firestore.setDoc(`adminUserIdIndex/${uKey}`, {
          userId: userIdNorm,
          hospitalId,
          adminEmailLower: email,
          createdByUid: callerUid,
          createdAt: nowIso,
        });
      }
      if (!existingE) {
        await this.firestore.setDoc(`adminEmailIndex/${eKey}`, {
          emailLower: email,
          hospitalId,
          adminUserId: userIdNorm,
          createdByUid: callerUid,
          createdAt: nowIso,
        });
      }
    } catch (err) {
      // Roll back Firebase Auth user on Firestore failure
      await this.identity.deleteUser(uid).catch(() => {});
      throw err;
    }

    return {
      status: 201,
      body: {
        adminUid: uid,
        status: 'ACTIVE',
        message: 'Hospital Admin account created with forced first-login password change.',
      },
    };
  }

  async updateHospitalAdminStatus({ callerUid, hospitalId, body, nowMs = Date.now() }) {
    if (!isValidSafeId(hospitalId)) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Invalid hospital ID.' } };
    }
    const caller = await this.getAuthoritativeCaller(callerUid);
    if (!caller || caller.role !== ROLES.SUPER_ADMIN) {
      return { status: 403, body: { code: 'UNAUTHORIZED_ROLE', message: 'Only Super Admin can update Hospital Admin status.' } };
    }
    const adminUid = String(body.adminUid || '').trim();
    const active = body.active === true;
    if (!isValidSafeId(adminUid)) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Valid adminUid is required.' } };
    }
    const nowIso = new Date(nowMs);
    await this.identity.updateUser(adminUid, { disabled: !active });
    await this.firestore.patchDoc(`users/${adminUid}`, { active, updatedAt: nowIso });
    await this.firestore.patchDoc(`hospitalAdminIndex/${hospitalId}`, {
      active,
      status: active ? 'ACTIVE' : 'INACTIVE',
      updatedAt: nowIso,
    });
    if (!active) {
      await this.d1Store.revokeAllUserSessions(adminUid, body.reason || 'ADMIN_DEACTIVATED', nowMs);
      await this.identity.revokeRefreshTokens(adminUid).catch(() => {});
    }
    return { status: 200, body: { message: active ? 'Hospital Admin activated.' : 'Hospital Admin deactivated.' } };
  }

  async requestHospitalAdminReset({ callerUid, hospitalId, body, nowMs = Date.now() }) {
    if (!isValidSafeId(hospitalId)) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Invalid hospital ID.' } };
    }
    const caller = await this.getAuthoritativeCaller(callerUid);
    if (!caller || caller.role !== ROLES.SUPER_ADMIN) {
      return { status: 403, body: { code: 'UNAUTHORIZED_ROLE', message: 'Only Super Admin can reset Hospital Admin credentials.' } };
    }
    const adminIdx = await this.firestore.getDoc(`hospitalAdminIndex/${hospitalId}`);
    const adminUid = String(body.adminUid || adminIdx?.adminUid || '').trim();
    if (!isValidSafeId(adminUid)) {
      return { status: 404, body: { code: 'NOT_FOUND', message: 'Provisioned Hospital Admin not found.' } };
    }
    const tempPassword = generateSecurePassword(16);
    const nowIso = new Date(nowMs);
    await this.identity.updateUser(adminUid, { password: tempPassword });
    await this.identity.revokeRefreshTokens(adminUid).catch(() => {});
    await this.d1Store.setMustChangePassword(adminUid, true, nowMs);
    await this.d1Store.revokeAllUserSessions(adminUid, 'ADMIN_PASSWORD_RESET', nowMs);
    await this.firestore.patchDoc(`hospitalAdminIndex/${hospitalId}`, {
      status: 'RESET_REQUIRED',
      mustChangePasswordOnFirstLogin: true,
      updatedAt: nowIso,
    });
    return {
      status: 200,
      body: {
        temporaryPassword: tempPassword,
        mustChangePassword: true,
        message: 'Secure password reset triggered and first-login change enforced.',
      },
    };
  }

  // ---------------------------------------------------------------------------
  // Phase 6: HR Manager Provisioning (Hospital Admin of target hospital ONLY)
  // CRITICAL FIX: hrAccounts document ID === authUid AND authUid field === authUid
  // ---------------------------------------------------------------------------
  async _requireHospitalAdminCaller(callerUid, hospitalId, nowMs = Date.now()) {
    if (!isValidSafeId(hospitalId)) {
      return { error: { status: 400, body: { code: 'INVALID_INPUT', message: 'Invalid hospital ID.' } } };
    }
    const caller = await this.getAuthoritativeCaller(callerUid);
    if (!caller || caller.role !== ROLES.HOSPITAL_ADMIN || caller.hospitalId !== hospitalId) {
      return {
        error: {
          status: 403,
          body: { code: 'UNAUTHORIZED_ROLE', message: 'Only the Hospital Admin of this hospital can manage HR accounts.' },
        },
      };
    }
    const hospital = await this.firestore.getDoc(`hospitals/${hospitalId}`);
    if (!hospital || hospital.active !== true || String(hospital.status || 'ACTIVE').toUpperCase() !== 'ACTIVE') {
      return {
        error: {
          status: 403,
          body: { code: 'HOSPITAL_INACTIVE', message: 'Hospital is inactive or suspended.' },
        },
      };
    }
    const subCheck = isSubscriptionAllowed(hospital, nowMs);
    if (!subCheck.allowed) {
      return {
        error: {
          status: 403,
          body: { code: subCheck.code, message: 'Hospital subscription is not active.' },
        },
      };
    }
    return { caller, hospital };
  }

  async createHrAccount({ callerUid, hospitalId, body, nowMs = Date.now() }) {
    const authz = await this._requireHospitalAdminCaller(callerUid, hospitalId, nowMs);
    if (authz.error) return authz.error;

    const hrUserId = normalizeUserId(body.hrUserId);
    const fullName = String(body.fullName || '').trim();
    const mobileNormalized = normalizeIndianMobile(body.mobileNormalized || body.mobile);
    const emailLower = normalizeEmail(body.emailLower || body.email);
    const joiningDateIso = String(body.joiningDateIso || '').trim();
    const requestedActive = String(body.status || 'ACTIVE').toUpperCase() === 'ACTIVE';
    const permissions = sanitizePermissions(body.permissions);

    if (!hrUserId || hrUserId.length < 6 || hrUserId.length > 40) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Invalid HR User ID (6-40 characters).' } };
    }
    if (fullName.length < 2 || !mobileNormalized || !isValidEmail(emailLower) || !isValidIsoDate(joiningDateIso)) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Valid name, Indian mobile, email, and joining date are required.' } };
    }

    const uKey = userIdIndexKey(hrUserId);
    const mKey = mobileIndexKey(mobileNormalized);
    const eKey = emailIndexKey(emailLower);

    const [dupAdminU, dupAdminE, dupGlobalU, dupGlobalM, dupGlobalE] = await Promise.all([
      this.firestore.getDoc(`adminUserIdIndex/${uKey}`),
      this.firestore.getDoc(`adminEmailIndex/${eKey}`),
      this.firestore.getDoc(`globalUserIdIndex/${uKey}`),
      this.firestore.getDoc(`globalMobileIndex/${mKey}`),
      this.firestore.getDoc(`globalEmailIndex/${eKey}`),
    ]);

    if (dupAdminU || dupGlobalU) {
      return { status: 409, body: { field: 'hrUserId', message: 'An account with this User ID already exists.' } };
    }
    if (dupGlobalM) {
      return { status: 409, body: { field: 'mobile', message: 'An account with this mobile number already exists.' } };
    }
    if (dupAdminE || dupGlobalE) {
      return { status: 409, body: { field: 'email', message: 'An account with this email address already exists.' } };
    }

    const tempPassword = generateSecurePassword(16);
    let createdAuthUser;
    try {
      createdAuthUser = await this.identity.createUser({
        email: emailLower,
        password: tempPassword,
        displayName: fullName,
        disabled: !requestedActive,
      });
    } catch (err) {
      if (String(err.firebaseCode || '').includes('EMAIL_EXISTS')) {
        return { status: 409, body: { field: 'email', message: 'This email is already registered in authentication.' } };
      }
      throw err;
    }

    const authUid = createdAuthUser.uid;
    const nowIso = new Date(nowMs);
    const status = requestedActive ? 'ACTIVE' : 'INACTIVE';

    try {
      // CRITICAL FIX (Phase 31/32): hrAccounts document ID MUST equal authUid
      await this.firestore.commitWrites([
        {
          type: 'set',
          path: `globalUserIdIndex/${uKey}`,
          exists: false,
          data: {
            value: hrUserId,
            role: ROLES.HR_MANAGER,
            hospitalId,
            ownerId: authUid,
            createdByUid: callerUid,
            createdAt: nowIso,
          },
        },
        {
          type: 'set',
          path: `globalMobileIndex/${mKey}`,
          exists: false,
          data: {
            value: mobileNormalized,
            role: ROLES.HR_MANAGER,
            hospitalId,
            ownerId: authUid,
            createdByUid: callerUid,
            createdAt: nowIso,
          },
        },
        {
          type: 'set',
          path: `globalEmailIndex/${eKey}`,
          exists: false,
          data: {
            value: emailLower,
            role: ROLES.HR_MANAGER,
            hospitalId,
            ownerId: authUid,
            createdByUid: callerUid,
            createdAt: nowIso,
          },
        },
        {
          type: 'set',
          path: `users/${authUid}`,
          exists: false,
          data: {
            uid: authUid,
            email: emailLower,
            displayName: fullName,
            hospitalId,
            role: ROLES.HR_MANAGER,
            employeeId: null,
            preferredLanguage: 'en',
            fcmTokens: [],
            active: requestedActive,
            createdAt: nowIso,
            updatedAt: nowIso,
          },
        },
        {
          type: 'set',
          path: `hospitals/${hospitalId}/hrAccounts/${authUid}`,
          exists: false,
          data: {
            hospitalId,
            hrUserId,
            fullName,
            mobileNormalized,
            mobileRaw: String(body.mobileRaw || mobileNormalized).slice(0, 24),
            emailLower,
            department: String(body.department || '').trim().slice(0, 100),
            designation: String(body.designation || '').trim().slice(0, 100),
            joiningDateIso,
            status,
            active: requestedActive,
            authUid,
            mustChangePasswordOnFirstLogin: true,
            permissions,
            createdByUid: callerUid,
            updatedByUid: callerUid,
            createdAt: nowIso,
            updatedAt: nowIso,
          },
        },
      ]);

      await this.d1Store.upsertUserState({
        uid: authUid,
        userIdNorm: hrUserId,
        authEmail: emailLower,
        mustChangePassword: true,
        nowMs,
      });
    } catch (err) {
      await this.identity.deleteUser(authUid).catch(() => {});
      if (err.code === 'ALREADY_EXISTS') {
        return { status: 409, body: { field: 'account', message: 'Duplicate User ID, mobile number, or email.' } };
      }
      throw err;
    }

    return {
      status: 201,
      body: {
        hrId: authUid,
        authUid,
        hrUserId,
        status,
        temporaryPassword: tempPassword,
        message: 'HR account provisioned securely. First-login password change is mandatory.',
      },
    };
  }

  async updateHrAccount({ callerUid, hospitalId, hrId, body, nowMs = Date.now() }) {
    const authz = await this._requireHospitalAdminCaller(callerUid, hospitalId, nowMs);
    if (authz.error) return authz.error;
    if (!isValidSafeId(hrId)) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Invalid HR ID.' } };
    }
    const existing = await this.firestore.getDoc(`hospitals/${hospitalId}/hrAccounts/${hrId}`);
    if (!existing) {
      return { status: 404, body: { code: 'NOT_FOUND', message: 'HR account not found in this hospital.' } };
    }

    const fullName = String(body.fullName || existing.fullName || '').trim();
    const mobileNormalized = normalizeIndianMobile(body.mobileNormalized || existing.mobileNormalized);
    const emailLower = normalizeEmail(body.emailLower || existing.emailLower);
    const joiningDateIso = String(body.joiningDateIso || existing.joiningDateIso || '').trim();
    if (!fullName || !mobileNormalized || !isValidEmail(emailLower) || !isValidIsoDate(joiningDateIso)) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Invalid HR account update details.' } };
    }

    if (mobileNormalized !== existing.mobileNormalized) {
      const mDup = await this.firestore.getDoc(`globalMobileIndex/${mobileIndexKey(mobileNormalized)}`);
      if (mDup && mDup.ownerId !== hrId) {
        return { status: 409, body: { field: 'mobile', message: 'Mobile number already exists across platform accounts.' } };
      }
    }
    if (emailLower !== existing.emailLower) {
      const eDup = await this.firestore.getDoc(`globalEmailIndex/${emailIndexKey(emailLower)}`);
      if (eDup && eDup.ownerId !== hrId) {
        return { status: 409, body: { field: 'email', message: 'Email already exists across platform accounts.' } };
      }
    }

    const nowIso = new Date(nowMs);
    const authUid = existing.authUid || hrId;
    if (emailLower !== existing.emailLower || fullName !== existing.fullName) {
      await this.identity.updateUser(authUid, { email: emailLower, displayName: fullName });
      await this.firestore.patchDoc(`users/${authUid}`, {
        email: emailLower,
        displayName: fullName,
        updatedAt: nowIso,
      });
      await this.d1Store.upsertUserState({
        uid: authUid,
        userIdNorm: existing.hrUserId,
        authEmail: emailLower,
        mustChangePassword: existing.mustChangePasswordOnFirstLogin === true,
        nowMs,
      });
    }

    await this.firestore.patchDoc(`hospitals/${hospitalId}/hrAccounts/${hrId}`, {
      fullName,
      mobileNormalized,
      emailLower,
      department: String(body.department ?? existing.department ?? '').trim().slice(0, 100),
      designation: String(body.designation ?? existing.designation ?? '').trim().slice(0, 100),
      joiningDateIso,
      updatedByUid: callerUid,
      updatedAt: nowIso,
    });

    return {
      status: 200,
      body: {
        hrId,
        authUid,
        hrUserId: existing.hrUserId,
        status: existing.status,
        message: 'HR account updated.',
      },
    };
  }

  async updateHrAccountStatus({ callerUid, hospitalId, hrId, body, nowMs = Date.now() }) {
    const authz = await this._requireHospitalAdminCaller(callerUid, hospitalId, nowMs);
    if (authz.error) return authz.error;
    const existing = await this.firestore.getDoc(`hospitals/${hospitalId}/hrAccounts/${hrId}`);
    if (!existing) {
      return { status: 404, body: { code: 'NOT_FOUND', message: 'HR account not found in this hospital.' } };
    }
    const active = body.active === true;
    const authUid = existing.authUid;
    if (!authUid) {
      return { status: 409, body: { code: 'INVALID_STATE', message: 'HR account has no provisioned authUid.' } };
    }
    const nowIso = new Date(nowMs);
    await this.identity.updateUser(authUid, { disabled: !active });
    await this.firestore.patchDoc(`users/${authUid}`, { active, updatedAt: nowIso });
    await this.firestore.patchDoc(`hospitals/${hospitalId}/hrAccounts/${hrId}`, {
      active,
      status: active ? 'ACTIVE' : 'INACTIVE',
      updatedByUid: callerUid,
      updatedAt: nowIso,
    });
    if (!active || body.revokeActiveSessions === true) {
      await this.d1Store.revokeAllUserSessions(authUid, body.reason || 'HR_STATUS_CHANGED', nowMs);
      await this.identity.revokeRefreshTokens(authUid).catch(() => {});
    }
    return { status: 200, body: { message: active ? 'HR account activated.' : 'HR account deactivated.' } };
  }

  async updateHrPermissions({ callerUid, hospitalId, hrId, body, nowMs = Date.now() }) {
    const authz = await this._requireHospitalAdminCaller(callerUid, hospitalId, nowMs);
    if (authz.error) return authz.error;
    const existing = await this.firestore.getDoc(`hospitals/${hospitalId}/hrAccounts/${hrId}`);
    if (!existing) {
      return { status: 404, body: { code: 'NOT_FOUND', message: 'HR account not found in this hospital.' } };
    }
    const sanitized = sanitizePermissions(body.permissions);
    await this.firestore.patchDoc(`hospitals/${hospitalId}/hrAccounts/${hrId}`, {
      permissions: sanitized,
      updatedByUid: callerUid,
      updatedAt: new Date(nowMs),
    });
    return { status: 200, body: { message: 'HR permissions updated.', permissions: sanitized } };
  }

  async requestHrPasswordReset({ callerUid, hospitalId, hrId, nowMs = Date.now() }) {
    const authz = await this._requireHospitalAdminCaller(callerUid, hospitalId, nowMs);
    if (authz.error) return authz.error;
    const existing = await this.firestore.getDoc(`hospitals/${hospitalId}/hrAccounts/${hrId}`);
    if (!existing?.authUid) {
      return { status: 404, body: { code: 'NOT_FOUND', message: 'Provisioned HR account not found.' } };
    }
    const tempPassword = generateSecurePassword(16);
    const nowIso = new Date(nowMs);
    await this.identity.updateUser(existing.authUid, { password: tempPassword });
    await this.identity.revokeRefreshTokens(existing.authUid).catch(() => {});
    await this.d1Store.setMustChangePassword(existing.authUid, true, nowMs);
    await this.d1Store.revokeAllUserSessions(existing.authUid, 'HR_PASSWORD_RESET', nowMs);
    await this.firestore.patchDoc(`hospitals/${hospitalId}/hrAccounts/${hrId}`, {
      status: 'RESET_REQUIRED',
      mustChangePasswordOnFirstLogin: true,
      updatedByUid: callerUid,
      updatedAt: nowIso,
    });
    return {
      status: 200,
      body: {
        temporaryPassword: tempPassword,
        mustChangePassword: true,
        message: 'Secure password reset triggered on backend. First-login password change enforced.',
      },
    };
  }

  // ---------------------------------------------------------------------------
  // Phase 32: Employee Provisioning (Hospital Admin or HR w/ employeeProfileMgmt)
  // Activates existing PENDING_BACKEND employee OR creates new employee atomically.
  // ---------------------------------------------------------------------------
  async _requireEmployeeManagerCaller(callerUid, hospitalId, nowMs = Date.now()) {
    if (!isValidSafeId(hospitalId)) {
      return { error: { status: 400, body: { code: 'INVALID_INPUT', message: 'Invalid hospital ID.' } } };
    }
    const caller = await this.getAuthoritativeCaller(callerUid);
    if (!caller || caller.hospitalId !== hospitalId) {
      return { error: { status: 403, body: { code: 'UNAUTHORIZED_ROLE', message: 'Access denied for this hospital.' } } };
    }
    const hospital = await this.firestore.getDoc(`hospitals/${hospitalId}`);
    if (!hospital || hospital.active !== true || String(hospital.status || 'ACTIVE').toUpperCase() !== 'ACTIVE') {
      return { error: { status: 403, body: { code: 'HOSPITAL_INACTIVE', message: 'Hospital is inactive or suspended.' } } };
    }
    const subCheck = isSubscriptionAllowed(hospital, nowMs);
    if (!subCheck.allowed) {
      return { error: { status: 403, body: { code: subCheck.code, message: 'Hospital subscription is not active.' } } };
    }
    if (caller.role === ROLES.HOSPITAL_ADMIN) return { caller, hospital };
    if (caller.role === ROLES.HR_MANAGER) {
      const hrDoc = await this.firestore.getDoc(`hospitals/${hospitalId}/hrAccounts/${callerUid}`);
      if (
        hrDoc &&
        hrDoc.active === true &&
        String(hrDoc.status || '').toUpperCase() === 'ACTIVE' &&
        hrDoc.permissions?.employeeProfileMgmt === true
      ) {
        return { caller, hospital };
      }
    }
    return {
      error: {
        status: 403,
        body: { code: 'UNAUTHORIZED_ROLE', message: 'Requires Hospital Admin or HR with employeeProfileMgmt permission.' },
      },
    };
  }

  async provisionEmployeeAccount({ callerUid, hospitalId, employeeId = null, body, nowMs = Date.now() }) {
    const authz = await this._requireEmployeeManagerCaller(callerUid, hospitalId, nowMs);
    if (authz.error) return authz.error;

    const existingEmp = employeeId && isValidSafeId(employeeId)
      ? await this.firestore.getDoc(`hospitals/${hospitalId}/employees/${employeeId}`)
      : null;

    if (employeeId && !existingEmp) {
      return { status: 404, body: { code: 'NOT_FOUND', message: 'Employee record not found in this hospital.' } };
    }
    if (existingEmp && existingEmp.loginActive === true && existingEmp.userId && !String(existingEmp.userId).startsWith('pending_')) {
      return { status: 409, body: { code: 'DUPLICATE', message: 'Employee login account is already provisioned and active.' } };
    }

    const empDocId = existingEmp ? employeeId : generateId('emp');
    const employeeCode = normalizeUserId(existingEmp?.employeeCode || body.employeeCode);
    const fullName = String(existingEmp?.fullName || body.fullName || '').trim();
    const mobileNormalized = normalizeIndianMobile(existingEmp?.mobileNormalized || existingEmp?.phone || body.mobileNormalized || body.mobile);
    const emailLower = normalizeEmail(existingEmp?.emailLower || existingEmp?.email || body.emailLower || body.email);
    const departmentId = String(existingEmp?.departmentId || body.departmentId || '').trim();
    const designationId = String(existingEmp?.designationId || body.designationId || '').trim();
    const joiningDateIso = String(existingEmp?.joiningDateIso || body.joiningDateIso || '').trim();

    if (!employeeCode || fullName.length < 2 || !mobileNormalized || !isValidEmail(emailLower)) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Valid employee code, name, Indian mobile, and email are required.' } };
    }
    if (!existingEmp && (!isValidSafeId(departmentId) || !isValidSafeId(designationId) || !isValidIsoDate(joiningDateIso))) {
      return { status: 400, body: { code: 'INVALID_INPUT', message: 'Valid departmentId, designationId, and joiningDateIso are required.' } };
    }

    const uKey = userIdIndexKey(employeeCode);
    const mKey = mobileIndexKey(mobileNormalized);
    const eKey = emailIndexKey(emailLower);

    const [dupAdminU, dupAdminE, dupGlobalU, dupGlobalM, dupGlobalE] = await Promise.all([
      this.firestore.getDoc(`adminUserIdIndex/${uKey}`),
      this.firestore.getDoc(`adminEmailIndex/${eKey}`),
      this.firestore.getDoc(`globalUserIdIndex/${uKey}`),
      this.firestore.getDoc(`globalMobileIndex/${mKey}`),
      this.firestore.getDoc(`globalEmailIndex/${eKey}`),
    ]);

    if (dupAdminU || (dupGlobalU && dupGlobalU.ownerId !== empDocId)) {
      return { status: 409, body: { field: 'employeeCode', message: 'Duplicate User ID / Employee Code already exists.' } };
    }
    if (dupGlobalM && dupGlobalM.ownerId !== empDocId) {
      return { status: 409, body: { field: 'mobile', message: 'Duplicate mobile number already exists across platform accounts.' } };
    }
    if (dupAdminE || (dupGlobalE && dupGlobalE.ownerId !== empDocId)) {
      return { status: 409, body: { field: 'email', message: 'Duplicate email address already exists across platform accounts.' } };
    }

    const tempPassword = generateSecurePassword(16);
    let createdAuthUser;
    try {
      createdAuthUser = await this.identity.createUser({
        email: emailLower,
        password: tempPassword,
        displayName: fullName,
        disabled: false,
      });
    } catch (err) {
      if (String(err.firebaseCode || '').includes('EMAIL_EXISTS')) {
        return { status: 409, body: { field: 'email', message: 'An authentication account with this email already exists.' } };
      }
      throw err;
    }

    const authUid = createdAuthUser.uid;
    const nowIso = new Date(nowMs);
    try {
      const writes = [
        {
          type: 'set',
          path: `users/${authUid}`,
          exists: false,
          data: {
            uid: authUid,
            email: emailLower,
            displayName: fullName,
            hospitalId,
            role: ROLES.EMPLOYEE,
            employeeId: empDocId,
            preferredLanguage: 'en',
            fcmTokens: [],
            active: true,
            createdAt: nowIso,
            updatedAt: nowIso,
          },
        },
      ];

      if (!dupGlobalU) {
        writes.push({
          type: 'set',
          path: `globalUserIdIndex/${uKey}`,
          exists: false,
          data: { value: employeeCode, role: ROLES.EMPLOYEE, hospitalId, ownerId: empDocId, createdByUid: callerUid, createdAt: nowIso },
        });
      }
      if (!dupGlobalM) {
        writes.push({
          type: 'set',
          path: `globalMobileIndex/${mKey}`,
          exists: false,
          data: { value: mobileNormalized, role: ROLES.EMPLOYEE, hospitalId, ownerId: empDocId, createdByUid: callerUid, createdAt: nowIso },
        });
      }
      if (!dupGlobalE) {
        writes.push({
          type: 'set',
          path: `globalEmailIndex/${eKey}`,
          exists: false,
          data: { value: emailLower, role: ROLES.EMPLOYEE, hospitalId, ownerId: empDocId, createdByUid: callerUid, createdAt: nowIso },
        });
      }

      if (existingEmp) {
        writes.push({
          type: 'set',
          path: `hospitals/${hospitalId}/employees/${empDocId}`,
          updateMask: ['userId', 'provisioningStatus', 'loginActive', 'active', 'updatedByUid', 'updatedAt'],
          data: {
            userId: authUid,
            provisioningStatus: 'ACTIVE',
            loginActive: true,
            active: true,
            updatedByUid: callerUid,
            updatedAt: nowIso,
          },
        });
      } else {
        writes.push({
          type: 'set',
          path: `hospitals/${hospitalId}/employees/${empDocId}`,
          exists: false,
          data: {
            hospitalId,
            userId: authUid,
            employeeCode,
            fullName,
            departmentId,
            designationId,
            employmentStatus: 'ACTIVE',
            joiningDateIso,
            email: emailLower,
            phone: mobileNormalized,
            mobileNormalized,
            emailLower,
            dateOfBirthIso: body.dateOfBirthIso || null,
            gender: body.gender || null,
            address: body.address ? String(body.address).slice(0, 300) : null,
            employmentType: body.employmentType === 'CONTRACT' ? 'CONTRACT' : 'PERMANENT',
            profilePhotoLocalUri: null,
            profilePhotoUploadStatus: 'NONE',
            salaryStructureRef: body.salaryStructureRef ? String(body.salaryStructureRef).slice(0, 80) : null,
            provisioningStatus: 'ACTIVE',
            loginActive: true,
            active: true,
            rejoinedAtIso: null,
            rehireHistory: [],
            createdByUid: callerUid,
            updatedByUid: callerUid,
            createdAt: nowIso,
            updatedAt: nowIso,
          },
        });
      }

      await this.firestore.commitWrites(writes);
      await this.d1Store.upsertUserState({
        uid: authUid,
        userIdNorm: employeeCode,
        authEmail: emailLower,
        mustChangePassword: true,
        nowMs,
      });
    } catch (err) {
      await this.identity.deleteUser(authUid).catch(() => {});
      if (err.code === 'ALREADY_EXISTS') {
        return { status: 409, body: { field: 'account', message: 'Duplicate Employee ID, mobile number, or email.' } };
      }
      throw err;
    }

    return {
      status: 201,
      body: {
        employeeId: empDocId,
        authUid,
        employeeCode,
        status: 'ACTIVE',
        temporaryPassword: tempPassword,
        mustChangePassword: true,
        message: 'Employee account provisioned securely. First-login password change is mandatory.',
      },
    };
  }
}

// Protected one-time server-side bootstrap logic (NEVER exposed as a public HTTP route).
// Supports either:
//   - Creating a brand-new Firebase Auth user (linkExistingAuthUser = false, default)
//   - Explicitly linking an existing verified Email/Password Firebase Auth user
//     (linkExistingAuthUser = true; preserves UID & password, mustChangePassword = false)
export async function bootstrapSuperAdminOnce({
  firestore,
  identity,
  d1Store,
  userId,
  email,
  displayName = 'Super Admin',
  linkExistingAuthUser = false,
  nowMs = Date.now(),
}) {
  const normalizedUserId = normalizeUserId(userId);
  const normalizedEmail = normalizeEmail(email);
  if (!normalizedUserId || !isValidEmail(normalizedEmail)) {
    throw new Error('Valid Super Admin userId and email are required.');
  }

  const lock = await firestore.getDoc('platformConfig/superAdminLock');
  if (lock?.initialized === true) {
    throw new Error('SUPER_ADMIN_ALREADY_BOOTSTRAPPED');
  }

  // Check existing Firestore email & User ID index conflicts before any Auth/write action
  const eKey = emailIndexKey(normalizedEmail);
  const uKey = userIdIndexKey(normalizedUserId);
  const [adminEmailDup, globalEmailDup, adminUserDup, globalUserDup] = await Promise.all([
    firestore.getDoc(`adminEmailIndex/${eKey}`),
    firestore.getDoc(`globalEmailIndex/${eKey}`),
    firestore.getDoc(`adminUserIdIndex/${uKey}`),
    firestore.getDoc(`globalUserIdIndex/${uKey}`),
  ]);
  if (adminEmailDup || globalEmailDup) {
    throw new Error('FIRESTORE_EMAIL_INDEX_CONFLICT');
  }
  if (adminUserDup || globalUserDup) {
    throw new Error('FIRESTORE_USER_ID_INDEX_CONFLICT');
  }

  // Check D1 conflict if d1Store is supplied
  if (d1Store) {
    const existingD1ById = await d1Store.getUserStateByUserIdNorm(normalizedUserId);
    if (existingD1ById) {
      throw new Error('D1_USER_STATE_CONFLICT');
    }
  }

  let uid;
  let createdNewUser = false;
  let tempPassword = null;
  let mustChangePassword = false;

  if (linkExistingAuthUser) {
    if (typeof identity.lookupUserByEmail !== 'function') {
      throw new Error('IDENTITY_LOOKUP_NOT_SUPPORTED');
    }
    const existingUser = await identity.lookupUserByEmail(normalizedEmail);
    if (!existingUser || !existingUser.localId) {
      throw new Error('EXISTING_USER_NOT_FOUND');
    }
    if (normalizeEmail(existingUser.email) !== normalizedEmail) {
      throw new Error('EXISTING_USER_EMAIL_MISMATCH');
    }
    if (existingUser.disabled === true) {
      throw new Error('EXISTING_USER_DISABLED');
    }
    if (existingUser.emailVerified !== true) {
      throw new Error('EXISTING_USER_NOT_VERIFIED');
    }
    const hasPasswordProvider =
      (Array.isArray(existingUser.providerUserInfo) &&
        existingUser.providerUserInfo.some((p) => p?.providerId === 'password')) ||
      Boolean(existingUser.passwordHash);
    if (!hasPasswordProvider) {
      throw new Error('PASSWORD_PROVIDER_REQUIRED');
    }

    uid = existingUser.localId;
    createdNewUser = false;
    tempPassword = null;
    mustChangePassword = false;

    // Verify no pre-existing Firestore profile or D1 row for this UID (never overwrite)
    const [existingSuperDoc, existingUserDoc] = await Promise.all([
      firestore.getDoc(`superAdmins/${uid}`),
      firestore.getDoc(`users/${uid}`),
    ]);
    if (existingSuperDoc || existingUserDoc) {
      throw new Error('EXISTING_FIRESTORE_PROFILE_CONFLICT');
    }
    if (d1Store) {
      const existingD1ByUid = await d1Store.getUserStateByUid(uid);
      if (existingD1ByUid) {
        throw new Error('D1_USER_STATE_CONFLICT');
      }
    }
  } else {
    // Reject silently attaching to an existing account without explicit opt-in
    if (typeof identity.lookupUserByEmail === 'function') {
      const alreadyExists = await identity.lookupUserByEmail(normalizedEmail);
      if (alreadyExists) {
        throw new Error('EXISTING_USER_LINK_OPT_IN_REQUIRED');
      }
    }
    tempPassword = generateSecurePassword(20);
    const created = await identity.createUser({
      email: normalizedEmail,
      password: tempPassword,
      displayName,
      disabled: false,
    });
    uid = created.uid;
    createdNewUser = true;
    mustChangePassword = true;
  }

  const nowIso = new Date(nowMs);
  try {
    // Atomic preconditions: create lock + Super Admin profile + User binding ONLY if absent
    await firestore.commitWrites([
      {
        type: 'set',
        path: 'platformConfig/superAdminLock',
        exists: false,
        data: {
          initialized: true,
          superAdminUid: uid,
          bootstrapMethod: createdNewUser ? 'CLI_BOOTSTRAP' : 'CLI_LINK_EXISTING',
          lockedAt: nowIso,
        },
      },
      {
        type: 'set',
        path: `superAdmins/${uid}`,
        exists: false,
        data: {
          uid,
          email: normalizedEmail,
          active: true,
          createdAt: nowIso,
        },
      },
      {
        type: 'set',
        path: `users/${uid}`,
        exists: false,
        data: {
          uid,
          email: normalizedEmail,
          displayName,
          hospitalId: null,
          role: ROLES.SUPER_ADMIN,
          employeeId: null,
          preferredLanguage: 'en',
          fcmTokens: [],
          active: true,
          createdAt: nowIso,
          updatedAt: nowIso,
        },
      },
    ]);
    if (d1Store) {
      await d1Store.upsertUserState({
        uid,
        userIdNorm: normalizedUserId,
        authEmail: normalizedEmail,
        mustChangePassword,
        nowMs,
      });
    }
  } catch (err) {
    // CRITICAL ROLLBACK SAFETY: NEVER delete a pre-existing Firebase Auth user
    if (createdNewUser) {
      await identity.deleteUser(uid).catch(() => {});
    }
    throw err;
  }

  // Return details to CLI caller ONLY (never logged inside Worker).
  return {
    uid,
    userId: normalizedUserId,
    email: normalizedEmail,
    initialPassword: tempPassword,
    mustChangePassword,
    linkedExistingUser: !createdNewUser,
  };
}
