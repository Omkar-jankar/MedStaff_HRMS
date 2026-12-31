// Shared constants, normalization (matching Android AuthSecurityPolicy /
// HospitalIdGenerator / HrAccountPolicy verbatim), validation, and safe helpers.

export const ROLES = Object.freeze({
  SUPER_ADMIN: 'SUPER_ADMIN',
  HOSPITAL_ADMIN: 'HOSPITAL_ADMIN',
  HR_MANAGER: 'HR_MANAGER',
  EMPLOYEE: 'EMPLOYEE',
});

export const VALID_ROLES = new Set(Object.values(ROLES));

// Exact 63 granular HR permission keys from app/src/main/java/com/example/models/HrModels.kt
// and firestore.rules isValidHrPermissions(). All default to false (least privilege).
export const HR_PERMISSION_KEYS = Object.freeze([
  'employeeProfileMgmt',
  'employeeDocumentMgmt',
  'attendanceMgmt',
  'leaveMgmt',
  'otMgmt',
  'outdoorDutyMgmt',
  'shiftRosterMgmt',
  'payrollView',
  'payrollProcess',
  'reportsView',
  'announcementsMgmt',
  'departmentMgmt',
  'designationMgmt',
  'holidayCalendarMgmt',
  'staffShortageMgmt',
  'shiftReplacementMgmt',
  'leavePolicyMgmt',
  'leaveRequestMgmt',
  'leaveBalanceMgmt',
  'leaveAccrualMgmt',
  'leaveReportView',
  'overtimePolicyMgmt',
  'overtimeRequestMgmt',
  'overtimeApprovalMgmt',
  'overtimeAssignmentMgmt',
  'overtimeRateMgmt',
  'overtimeReportView',
  'outdoorDutyPolicyMgmt',
  'outdoorDutyRequestMgmt',
  'outdoorDutyApprovalMgmt',
  'outdoorDutyReportView',
  'salaryComponentMgmt',
  'salaryStructureMgmt',
  'payrollGenerate',
  'payrollVerify',
  'payrollApprove',
  'payrollReportView',
  'salaryHoldMgmt',
  'salarySlipGenerate',
  'salarySlipView',
  'payrollReportExport',
  'salaryPaymentHistoryView',
  'loanPolicyMgmt',
  'loanRequestMgmt',
  'loanApprovalMgmt',
  'loanDisbursementMgmt',
  'loanRepaymentMgmt',
  'loanReportView',
  'resignationPolicyMgmt',
  'resignationReviewMgmt',
  'resignationApprovalMgmt',
  'noticePeriodMgmt',
  'handoverMgmt',
  'assetReturnMgmt',
  'exitInterviewMgmt',
  'exitClearanceMgmt',
  'finalSettlementMgmt',
  'exitDocumentMgmt',
  'exitReportView',
  'employeeDashboardConfig',
  'employeeProfileRequestMgmt',
  'employeeSupportMgmt',
  'employeeAnnouncementMgmt',
]);

export const DEFAULT_AUTH_SECURITY_CONFIG = Object.freeze({
  maxFailedLoginAttempts: 5,
  lockoutDurationMinutes: 15,
  sessionTimeoutMinutes: 30,
  refreshTokenTtlDays: 7,
  rateLimitWindowSeconds: 60,
  rateLimitMaxRequests: 10,
  otpExpiryMinutes: 10,
  otpMaxAttempts: 5,
  passwordMinLength: 8,
  googleSignInEnabled: false,
});

const USER_ID_REGEX = /^[A-Za-z0-9._@-]{3,64}$/;
const SAFE_ID_REGEX = /^[a-zA-Z0-9_-]{1,128}$/;
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const INDIAN_MOBILE_10 = /^[6-9][0-9]{9}$/;
const ISO_DATE_REGEX = /^\d{4}-\d{2}-\d{2}$/;

export function normalizeUserId(raw) {
  return String(raw ?? '').trim().replace(/\s+/g, '').toUpperCase();
}

export function isValidUserIdFormat(raw) {
  return USER_ID_REGEX.test(String(raw ?? '').trim());
}

export function isValidSafeId(id) {
  return typeof id === 'string' && SAFE_ID_REGEX.test(id);
}

// Mirrors HospitalIdGenerator.normalizeIndexKey()
export function normalizeIndexKey(raw) {
  return String(raw ?? '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 120);
}

export function userIdIndexKey(rawUserId) {
  return normalizeIndexKey(normalizeUserId(rawUserId));
}

export function normalizeEmail(rawEmail) {
  return String(rawEmail ?? '').trim().toLowerCase();
}

export function isValidEmail(email) {
  const normalized = normalizeEmail(email);
  return normalized.length >= 5 && normalized.length <= 180 && EMAIL_REGEX.test(normalized);
}

export function emailIndexKey(rawEmail) {
  return normalizeIndexKey(normalizeEmail(rawEmail));
}

export function normalizeIndianMobile(rawMobile) {
  const digits = String(rawMobile ?? '').replace(/[^0-9]/g, '');
  if (digits.length === 10 && INDIAN_MOBILE_10.test(digits)) return `+91${digits}`;
  if (digits.length === 12 && digits.startsWith('91') && INDIAN_MOBILE_10.test(digits.slice(2))) {
    return `+${digits}`;
  }
  return null;
}

export function mobileIndexKey(normalizedMobile) {
  const digits = String(normalizedMobile ?? '').replace(/[^0-9]/g, '');
  return `in_${digits}`;
}

export function isValidIsoDate(raw) {
  return typeof raw === 'string' && ISO_DATE_REGEX.test(raw.trim());
}

export function sanitizePermissions(rawPerms) {
  const result = {};
  const input = rawPerms && typeof rawPerms === 'object' ? rawPerms : {};
  for (const key of HR_PERMISSION_KEYS) {
    // Strictly boolean; any missing/non-true value defaults to false (least privilege).
    result[key] = input[key] === true;
  }
  return result;
}

export function validatePasswordStrength(newPassword, confirmPassword, previousPassword = '', minLength = 8) {
  const effectiveMin = Math.min(32, Math.max(8, Number(minLength) || 8));
  const pw = String(newPassword ?? '');
  const confirm = String(confirmPassword ?? '');
  const prev = String(previousPassword ?? '');

  if (pw.length < effectiveMin) {
    return { valid: false, message: `Password must be at least ${effectiveMin} characters long.` };
  }
  if (!/[A-Z]/.test(pw)) {
    return { valid: false, message: 'Password must include at least one uppercase letter.' };
  }
  if (!/[a-z]/.test(pw)) {
    return { valid: false, message: 'Password must include at least one lowercase letter.' };
  }
  if (!/[0-9]/.test(pw)) {
    return { valid: false, message: 'Password must include at least one number.' };
  }
  if (!/[^A-Za-z0-9\s]/.test(pw)) {
    return { valid: false, message: 'Password must include at least one special character.' };
  }
  if (prev && pw === prev) {
    return { valid: false, message: 'New password cannot be the same as the temporary or current password.' };
  }
  if (pw !== confirm) {
    return { valid: false, message: 'New password and confirmation do not match.' };
  }
  return { valid: true, message: null };
}

export function sanitizeAuthConfig(raw) {
  const cfg = raw && typeof raw === 'object' ? raw : {};
  const clamp = (val, fallback, min, max) => {
    const n = Number(val);
    if (!Number.isFinite(n)) return fallback;
    return Math.min(max, Math.max(min, Math.trunc(n)));
  };
  return {
    maxFailedLoginAttempts: clamp(cfg.maxFailedLoginAttempts, 5, 3, 20),
    lockoutDurationMinutes: clamp(cfg.lockoutDurationMinutes, 15, 1, 1440),
    sessionTimeoutMinutes: clamp(cfg.sessionTimeoutMinutes, 30, 5, 720),
    refreshTokenTtlDays: clamp(cfg.refreshTokenTtlDays, 7, 1, 30),
    rateLimitWindowSeconds: clamp(cfg.rateLimitWindowSeconds, 60, 10, 600),
    rateLimitMaxRequests: clamp(cfg.rateLimitMaxRequests, 10, 3, 60),
    otpExpiryMinutes: clamp(cfg.otpExpiryMinutes, 10, 2, 60),
    otpMaxAttempts: clamp(cfg.otpMaxAttempts, 5, 3, 10),
    passwordMinLength: clamp(cfg.passwordMinLength, 8, 8, 32),
    googleSignInEnabled: cfg.googleSignInEnabled === true,
  };
}

export function maskIdentifier(raw) {
  const s = String(raw ?? '').trim();
  if (!s) return '***';
  const at = s.indexOf('@');
  if (at > 0) {
    const local = s.slice(0, at);
    const domain = s.slice(at + 1);
    const vis = local.length <= 2 ? local[0] : local.slice(0, 2);
    return `${vis}***@${domain}`;
  }
  if (s.length <= 4) return `${s[0]}***`;
  return `${s.slice(0, 2)}***${s.slice(-2)}`;
}

export function bytesToHex(bytes) {
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
}

export async function sha256Hex(value) {
  const data = new TextEncoder().encode(String(value));
  const digest = await crypto.subtle.digest('SHA-256', data);
  return bytesToHex(new Uint8Array(digest));
}

export function timingSafeEqualHex(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string' || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

export function generateOpaqueToken(byteLength = 32) {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  return base64UrlEncode(bytes);
}

export function generateId(prefix) {
  const bytes = new Uint8Array(12);
  crypto.getRandomValues(bytes);
  return `${prefix}_${bytesToHex(bytes)}`;
}

export function generateNumericOtp(digits = 6) {
  const max = 10 ** digits;
  const buf = new Uint32Array(1);
  // Rejection sampling avoids modulo bias
  const limit = Math.floor(0xffffffff / max) * max;
  let value;
  do {
    crypto.getRandomValues(buf);
    value = buf[0];
  } while (value >= limit);
  return String(value % max).padStart(digits, '0');
}

export function generateSecurePassword(length = 16) {
  const effective = Math.max(12, Math.min(32, length));
  const upper = 'ABCDEFGHJKLMNPQRSTUVWXYZ';
  const lower = 'abcdefghijkmnopqrstuvwxyz';
  const digits = '23456789';
  const symbols = '!@#$%^&*-_=+?';
  const all = upper + lower + digits + symbols;

  const pickChar = (alphabet) => {
    const buf = new Uint32Array(1);
    const limit = Math.floor(0xffffffff / alphabet.length) * alphabet.length;
    let n;
    do {
      crypto.getRandomValues(buf);
      n = buf[0];
    } while (n >= limit);
    return alphabet[n % alphabet.length];
  };

  const chars = [pickChar(upper), pickChar(lower), pickChar(digits), pickChar(symbols)];
  while (chars.length < effective) {
    chars.push(pickChar(all));
  }
  // Fisher-Yates shuffle using CSPRNG
  for (let i = chars.length - 1; i > 0; i--) {
    const buf = new Uint32Array(1);
    crypto.getRandomValues(buf);
    const j = buf[0] % (i + 1);
    [chars[i], chars[j]] = [chars[j], chars[i]];
  }
  return chars.join('');
}

export function base64UrlEncode(input) {
  const bytes = input instanceof Uint8Array
    ? input
    : new TextEncoder().encode(String(input));
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

export function base64UrlDecodeToBytes(input) {
  const padded = String(input).replace(/-/g, '+').replace(/_/g, '/');
  const padLen = (4 - (padded.length % 4)) % 4;
  const binary = atob(padded + '='.repeat(padLen));
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

export function base64UrlDecodeToString(input) {
  return new TextDecoder().decode(base64UrlDecodeToBytes(input));
}

export function jsonResponse(body, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'content-type': 'application/json; charset=utf-8',
      'cache-control': 'no-store',
      'x-content-type-options': 'nosniff',
      'x-frame-options': 'DENY',
      'referrer-policy': 'no-referrer',
      ...extraHeaders,
    },
  });
}

export function errorResponse(code, message, status = 400, extra = {}) {
  return jsonResponse({ code, message, ...extra }, status);
}
