// se-admin-users 的纯逻辑（权限判断、参数校验），不依赖 Deno / Supabase，便于单元测试。

export type SeRole = "admin" | "dispatcher" | "finance" | "driver";
export const SE_ROLES: readonly SeRole[] = ["admin", "dispatcher", "finance", "driver"];

export type AdminAction = "create" | "set_active" | "reset_password";

/** 谁可以管理哪种角色的账号：管理员管所有；调度只能开通 / 停用司机 */
export function canManage(caller: SeRole | null, target: SeRole, action: AdminAction): boolean {
  if (caller === "admin") return true;
  if (caller === "dispatcher") return target === "driver" && action !== "reset_password";
  return false;
}

export interface CreateUserInput {
  email: string;
  password: string;
  full_name: string;
  phone?: string | null;
  role: SeRole;
  locale?: "zh" | "en" | "ms";
  driver?: {
    license_no?: string | null;
    license_expiry?: string | null;
    psv_license_no?: string | null;
    psv_license_expiry?: string | null;
    default_vehicle_id?: string | null;
  };
}

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function isUuid(v: unknown): v is string {
  return typeof v === "string" && UUID_RE.test(v);
}

export function validatePassword(pw: unknown): string | null {
  if (typeof pw !== "string" || pw.length < 8) return "password_too_short";
  if (!/[A-Za-z]/.test(pw) || !/\d/.test(pw)) return "password_too_weak";
  return null;
}

/** 返回错误码列表；空数组表示通过 */
export function validateCreate(input: unknown): string[] {
  const errors: string[] = [];
  if (typeof input !== "object" || input === null) return ["invalid_body"];
  const i = input as Record<string, unknown>;
  if (typeof i.email !== "string" || !EMAIL_RE.test(i.email.trim())) errors.push("invalid_email");
  const pwErr = validatePassword(i.password);
  if (pwErr) errors.push(pwErr);
  if (typeof i.full_name !== "string" || i.full_name.trim() === "") errors.push("full_name_required");
  if (!SE_ROLES.includes(i.role as SeRole)) errors.push("invalid_role");
  if (i.locale !== undefined && !["zh", "en", "ms"].includes(i.locale as string)) errors.push("invalid_locale");
  if (i.driver !== undefined) {
    if (i.role !== "driver") errors.push("driver_fields_for_non_driver");
    const d = (i.driver ?? {}) as Record<string, unknown>;
    for (const k of ["license_expiry", "psv_license_expiry"]) {
      if (d[k] != null && d[k] !== "" && !(typeof d[k] === "string" && DATE_RE.test(d[k] as string))) {
        errors.push(`invalid_${k}`);
      }
    }
    if (d.default_vehicle_id != null && d.default_vehicle_id !== "" && !isUuid(d.default_vehicle_id)) {
      errors.push("invalid_default_vehicle_id");
    }
  }
  return errors;
}

/** 空字符串转 null，避免把 "" 写进 date 列 */
export function emptyToNull<T extends Record<string, unknown>>(o: T | undefined): Record<string, unknown> {
  const out: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(o ?? {})) out[k] = v === "" ? null : v;
  return out;
}
