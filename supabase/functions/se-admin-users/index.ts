// Edge Function：se-admin-users —— 后台开通 / 停用 / 重置司机和后台账号
// 只有本系统的管理员（全部角色）和调度（仅司机）能调用；权限以数据库里的 se_profiles 为准。
// 需要的环境变量（Supabase 自动注入，无需另设）：SUPABASE_URL、SUPABASE_ANON_KEY、SUPABASE_SERVICE_ROLE_KEY
// 注意：auth 是公司多个产品共用的。停用只改 se_profiles.is_active（RLS 随即拒绝一切访问），
// 不封禁 auth 账号，避免影响同一账号在其他产品里的使用。
import { createClient } from "npm:@supabase/supabase-js@2.119.2";
import {
  canManage,
  type CreateUserInput,
  emptyToNull,
  isUuid,
  type SeRole,
  validateCreate,
  validatePassword,
} from "./rules.ts";

const ALLOWED_ORIGIN = Deno.env.get("SE_ADMIN_ORIGIN") ?? "*";
const cors = {
  "Access-Control-Allow-Origin": ALLOWED_ORIGIN,
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json" },
  });
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json(405, { error: "method_not_allowed" });

  const url = Deno.env.get("SUPABASE_URL")!;
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY")!;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const authHeader = req.headers.get("Authorization") ?? "";
  if (!authHeader.startsWith("Bearer ")) return json(401, { error: "unauthorized" });

  // 以调用者身份确认角色（走 RLS + se_my_role）
  const asCaller = createClient(url, anonKey, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false },
  });
  const { data: userData, error: userErr } = await asCaller.auth.getUser();
  if (userErr || !userData.user) return json(401, { error: "unauthorized" });
  const callerId = userData.user.id;
  const { data: callerRole, error: roleErr } = await asCaller.rpc("se_my_role");
  if (roleErr) return json(500, { error: "role_lookup_failed" });
  const role = (callerRole ?? null) as SeRole | null;
  if (role !== "admin" && role !== "dispatcher") return json(403, { error: "forbidden" });

  const admin = createClient(url, serviceKey, { auth: { persistSession: false } });

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return json(400, { error: "invalid_json" });
  }

  const audit = (action: string, recordId: string, data: Record<string, unknown>) =>
    admin.from("se_audit_logs").insert({
      actor_id: callerId,
      action,
      table_name: "se_profiles",
      record_id: recordId,
      new_data: data,
    });

  switch (body.action) {
    case "create": {
      const input = body.user as CreateUserInput;
      const errors = validateCreate(input);
      if (errors.length) return json(400, { error: "validation_failed", details: errors });
      if (!canManage(role, input.role, "create")) return json(403, { error: "forbidden" });

      const { data: created, error: createErr } = await admin.auth.admin.createUser({
        email: input.email.trim().toLowerCase(),
        password: input.password,
        email_confirm: true,
      });
      if (createErr || !created.user) {
        // 同一邮箱可能已在公司其他产品里注册过：不在这里自动关联，交给管理员确认
        return json(409, { error: "auth_create_failed", message: createErr?.message });
      }
      const uid = created.user.id;

      const { error: profileErr } = await admin.from("se_profiles").insert({
        id: uid,
        full_name: input.full_name.trim(),
        phone: input.phone ?? null,
        email: input.email.trim().toLowerCase(),
        role: input.role,
        locale: input.locale ?? "zh",
      });
      let driverErr = null;
      if (!profileErr && input.role === "driver") {
        ({ error: driverErr } = await admin.from("se_drivers").insert({ id: uid, ...emptyToNull(input.driver) }));
      }
      if (profileErr || driverErr) {
        // 回滚：删掉本次刚建、尚未使用的 auth 账号（se_profiles 会级联删除）
        await admin.auth.admin.deleteUser(uid);
        return json(500, { error: "profile_create_failed", message: (profileErr ?? driverErr)?.message });
      }
      await audit("ADMIN_CREATE_USER", uid, { role: input.role });
      return json(200, { id: uid });
    }

    case "set_active": {
      const userId = body.user_id;
      const active = body.active;
      if (!isUuid(userId) || typeof active !== "boolean") return json(400, { error: "validation_failed" });
      if (userId === callerId) return json(400, { error: "cannot_change_self" });
      const { data: target } = await admin.from("se_profiles").select("role").eq("id", userId).maybeSingle();
      if (!target) return json(404, { error: "not_found" });
      if (!canManage(role, target.role as SeRole, "set_active")) return json(403, { error: "forbidden" });

      const { error } = await admin.from("se_profiles").update({ is_active: active }).eq("id", userId);
      if (error) return json(500, { error: "update_failed", message: error.message });
      if (target.role === "driver" && !active) {
        // 停用时顺便下班，避免看板上残留「在岗」
        await admin.from("se_drivers").update({ on_duty: false, on_duty_since: null }).eq("id", userId);
        await admin.from("se_driver_shifts").update({ clock_out_at: new Date().toISOString() })
          .eq("driver_id", userId).is("clock_out_at", null);
      }
      await audit(active ? "ADMIN_ACTIVATE_USER" : "ADMIN_DEACTIVATE_USER", userId, { active });
      return json(200, { ok: true });
    }

    case "reset_password": {
      const userId = body.user_id;
      if (!isUuid(userId)) return json(400, { error: "validation_failed" });
      const pwErr = validatePassword(body.password);
      if (pwErr) return json(400, { error: "validation_failed", details: [pwErr] });
      const { data: target } = await admin.from("se_profiles").select("role").eq("id", userId).maybeSingle();
      if (!target) return json(404, { error: "not_found" });
      if (!canManage(role, target.role as SeRole, "reset_password")) return json(403, { error: "forbidden" });

      const { error } = await admin.auth.admin.updateUserById(userId, { password: body.password as string });
      if (error) return json(500, { error: "update_failed", message: error.message });
      await audit("ADMIN_RESET_PASSWORD", userId, {});
      return json(200, { ok: true });
    }

    default:
      return json(400, { error: "unknown_action" });
  }
});
