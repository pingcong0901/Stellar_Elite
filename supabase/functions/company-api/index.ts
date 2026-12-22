// 开放 API（Enterprise 套餐的 api 模块）：企业用老板在后台生成的密钥，让自己的 ERP / 会计 / 自建系统访问本公司数据。
//
// 认证：请求头 x-api-key: tpk_…（不使用 Supabase 登录令牌，所以部署时关闭 JWT 校验：--no-verify-jwt）。
// 所有校验都在数据库函数 api_* 里完成：密钥摘要比对、是否停用、套餐是否含 api、公司服务状态、每分钟 120 次限流、
// 只读 / 可写；之后以该公司老板的身份执行，复用 save_booking 等全部业务校验。这里只做路由与参数整理。
// service_role 密钥只存在于 Supabase 服务器端的环境变量，从不下发到任何客户端。
//
//   GET  /company-api/bookings?from=2027-01-01T00:00:00Z&to=…&status=completed
//   GET  /company-api/drivers
//   GET  /company-api/vehicles
//   GET  /company-api/report?from=…&to=…
//   POST /company-api/bookings   { customer_name, pickup_address, vehicle_class, city_code, scheduled_at, agreed_price, … }
import { createClient } from "npm:@supabase/supabase-js@2.49.4";
import { json } from "../_shared/auth.ts";

const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

// 数据库错误前缀 → HTTP 状态
function fail(message: string): Response {
  const code = message.match(/^(api_[a-z_]+|feature_[a-z_]+|no_permission|branch_scope)/)?.[1] ?? "bad_request";
  const status = code === "api_unauthorized" ? 401
    : code === "api_rate_limited" ? 429
    : code.startsWith("api_") || code.startsWith("feature_") || code === "no_permission" ? 403
    : 400;
  return json({ error: code, message: message.split("\n")[0].slice(0, 200) }, status);
}

function isoOrNull(v: string | null): string | null {
  if (!v) return null;
  const d = new Date(v);
  return isNaN(d.getTime()) ? null : d.toISOString();
}

Deno.serve(async (req) => {
  const key = req.headers.get("x-api-key") ?? "";
  if (!key.startsWith("tpk_")) return json({ error: "api_unauthorized", message: "缺少 x-api-key" }, 401);

  const url = new URL(req.url);
  const path = url.pathname.replace(/^.*\/company-api/, "").replace(/\/+$/, "") || "/";
  const q = url.searchParams;

  let result;
  if (req.method === "GET" && path === "/bookings") {
    result = await admin.rpc("api_bookings", {
      p_key: key, p_from: isoOrNull(q.get("from")), p_to: isoOrNull(q.get("to")), p_status: q.get("status"),
    });
  } else if (req.method === "GET" && path === "/drivers") {
    result = await admin.rpc("api_drivers", { p_key: key });
  } else if (req.method === "GET" && path === "/vehicles") {
    result = await admin.rpc("api_vehicles", { p_key: key });
  } else if (req.method === "GET" && path === "/report") {
    const from = isoOrNull(q.get("from")) ?? new Date(Date.now() - 30 * 86400_000).toISOString();
    const to = isoOrNull(q.get("to")) ?? new Date().toISOString();
    result = await admin.rpc("api_report", { p_key: key, p_from: from, p_to: to });
  } else if (req.method === "POST" && path === "/bookings") {
    // deno-lint-ignore no-explicit-any
    let body: any;
    try { body = await req.json(); } catch { return json({ error: "bad_request", message: "请求体必须是 JSON" }, 400); }
    if (typeof body !== "object" || body === null || Array.isArray(body)) {
      return json({ error: "bad_request", message: "请求体必须是 JSON 对象" }, 400);
    }
    result = await admin.rpc("api_create_booking", { p_key: key, p_data: body });
    if (!result.error) return json({ data: result.data }, 201);
  } else {
    return json({ error: "not_found", message: "支持 GET /bookings、/drivers、/vehicles、/report 与 POST /bookings" }, 404);
  }
  if (result.error) return fail(result.error.message);
  return json({ data: result.data });
});
