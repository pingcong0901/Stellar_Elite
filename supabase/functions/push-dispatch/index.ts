// 推送通知发送：由数据库触发器（pg_net）调用，请求体 { "type": "notification" | "message" | "call", "id": "<记录 ID>" }。
//
// - 请求头 x-push-secret 必须等于 push_config.secret（数据库内部表，客户端读不到），否则 403；
// - 用 service_role 读取记录、收件人与其设备（只在本函数内部使用）；
// - 推送内容不含聊天正文：只有发送人名字与“发来一条讯息 / [图片] / [语音]…”，来电只写“邀请你语音 / 视频通话”；
// - Android 经 Firebase Cloud Messaging HTTP v1（密钥 FCM_SERVICE_ACCOUNT：服务账号 JSON）；
//   iOS 经 Apple Push Notification service（APNS_KEY_ID、APNS_TEAM_ID、APNS_PRIVATE_KEY：.p8 内容）；
//   没配置的平台直接跳过。失效的令牌自动删除。
import { createClient } from "npm:@supabase/supabase-js@2.49.4";
import { json } from "../_shared/auth.ts";

const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

type Lang = "zh" | "en" | "ms";
type Text = Record<Lang, string>;
interface Device { token: string; user_id: string; platform: "android" | "ios"; app: string; environment: string; language: Lang | null }
interface Push { title: string; body: string; channel: "messages" | "calls" | "general"; ttl: number; thread?: string }

const BUNDLE: Record<string, string> = {
  driver: "com.transitpulse.driver",
  admin: "com.transitpulse.admin",
  passenger: "com.transitpulse.passenger",
};

// ---------------------------------------------------------------------
// 文案（与 App 内 WorkspaceStrings 对应；推送只写标题级别的信息）
// ---------------------------------------------------------------------
const T = (zh: string, en: string, ms: string): Text => ({ zh, en, ms });
const NOTIFICATION_TITLES: Record<string, Text> = {
  order_assigned: T("新任务", "New job", "Tugasan baharu"),
  order_unassigned: T("任务已改派", "Job reassigned", "Tugasan diagihkan semula"),
  order_cancelled: T("任务已取消", "Job cancelled", "Tugasan dibatalkan"),
  order_progress: T("行程更新", "Trip update", "Kemas kini perjalanan"),
  kyc_reviewed: T("KYC 审核结果", "KYC review result", "Keputusan semakan KYC"),
  company_reviewed: T("入驻审核结果", "Application review result", "Keputusan semakan permohonan"),
  company_profile_reviewed: T("企业资料审核结果", "Company profile review result", "Keputusan semakan profil syarikat"),
  vehicle_reviewed: T("车辆认证结果", "Vehicle review result", "Keputusan semakan kenderaan"),
  driver_joined: T("新司机加入", "New driver joined", "Pemandu baharu menyertai"),
  manager_joined: T("新管理者加入", "New manager joined", "Pengurus baharu menyertai"),
  subscription_updated: T("套餐已开通", "Plan activated", "Pelan diaktifkan"),
  subscription_rejected: T("套餐申请被退回", "Plan request returned", "Permohonan pelan dikembalikan"),
  shift_assigned: T("新班次", "New shift", "Syif baharu"),
  shift_changed: T("班次已调整", "Shift changed", "Syif diubah"),
  shift_cancelled: T("班次已取消", "Shift cancelled", "Syif dibatalkan"),
  expense_submitted: T("新的报销申请", "New expense claim", "Tuntutan perbelanjaan baharu"),
  expense_reviewed: T("报销审核结果", "Expense claim result", "Keputusan tuntutan"),
  chat_report: T("新的聊天举报", "New chat report", "Laporan sembang baharu"),
  privacy_request: T("新的个人资料请求", "New personal data request", "Permintaan data peribadi baharu"),
  privacy_request_handled: T("你的个人资料请求已处理", "Your personal data request was handled", "Permintaan data peribadi anda telah diproses"),
};
const GENERIC_NOTIFICATION = T("你有一条新通知", "You have a new notification", "Anda ada pemberitahuan baharu");
const OPEN_APP = T("打开途脉查看详情", "Open Transit Pulse for details", "Buka Transit Pulse untuk butiran");
const MESSAGE_BODY: Record<string, Text> = {
  text: T("发来一条讯息", "sent you a message", "menghantar mesej"),
  image: T("[图片]", "[Photo]", "[Foto]"),
  video: T("[视频]", "[Video]", "[Video]"),
  audio: T("[语音]", "[Voice message]", "[Mesej suara]"),
  file: T("[文件]", "[File]", "[Fail]"),
  location: T("[位置]", "[Location]", "[Lokasi]"),
  live_location: T("[实时位置]", "[Live location]", "[Lokasi langsung]"),
};
const SUPPORT = T("途脉官方客服", "Transit Pulse Support", "Sokongan Transit Pulse");
const SOMEONE = T("有人", "Someone", "Seseorang");
const VOICE_CALL = T("邀请你语音通话", "is calling you (voice)", "memanggil anda (suara)");
const VIDEO_CALL = T("邀请你视频通话", "is calling you (video)", "memanggil anda (video)");

const lang = (d: Device, profileLang?: string | null): Lang =>
  (d.language ?? (["zh", "en", "ms"].includes(profileLang ?? "") ? profileLang : null) ?? "zh") as Lang;

// ---------------------------------------------------------------------
// 签名工具
// ---------------------------------------------------------------------
const enc = new TextEncoder();
const b64url = (bytes: Uint8Array | string): string => {
  const raw = typeof bytes === "string" ? enc.encode(bytes) : bytes;
  let s = "";
  for (const b of raw) s += String.fromCharCode(b);
  return btoa(s).replaceAll("+", "-").replaceAll("/", "_").replaceAll("=", "");
};
const pemToDer = (pem: string): Uint8Array => {
  const body = pem.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  return Uint8Array.from(atob(body), (c) => c.charCodeAt(0));
};
async function signJwt(header: object, claims: object, keyPem: string, alg: "ES256" | "RS256"): Promise<string> {
  const params = alg === "ES256"
    ? { import: { name: "ECDSA", namedCurve: "P-256" }, sign: { name: "ECDSA", hash: "SHA-256" } }
    : { import: { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, sign: { name: "RSASSA-PKCS1-v1_5" } };
  const key = await crypto.subtle.importKey("pkcs8", pemToDer(keyPem), params.import, false, ["sign"]);
  const input = `${b64url(JSON.stringify(header))}.${b64url(JSON.stringify(claims))}`;
  const sig = new Uint8Array(await crypto.subtle.sign(params.sign, key, enc.encode(input)));
  return `${input}.${b64url(sig)}`;
}

// ---------------------------------------------------------------------
// APNs（iOS）
// ---------------------------------------------------------------------
let apnsToken: { value: string; at: number } | null = null;
async function apnsJwt(): Promise<string | null> {
  const keyId = Deno.env.get("APNS_KEY_ID"), teamId = Deno.env.get("APNS_TEAM_ID"), key = Deno.env.get("APNS_PRIVATE_KEY");
  if (!keyId || !teamId || !key) return null;
  const now = Math.floor(Date.now() / 1000);
  if (apnsToken && now - apnsToken.at < 50 * 60) return apnsToken.value;
  apnsToken = { value: await signJwt({ alg: "ES256", kid: keyId }, { iss: teamId, iat: now }, key, "ES256"), at: now };
  return apnsToken.value;
}

async function sendApns(d: Device, p: Push, data: Record<string, string>): Promise<boolean | "invalid"> {
  const jwt = await apnsJwt();
  if (!jwt) return false;
  const host = d.environment === "sandbox" ? "api.sandbox.push.apple.com" : "api.push.apple.com";
  const res = await fetch(`https://${host}/3/device/${d.token}`, {
    method: "POST",
    headers: {
      authorization: `bearer ${jwt}`,
      "apns-topic": BUNDLE[d.app] ?? BUNDLE.driver,
      "apns-push-type": "alert",
      "apns-priority": "10",
      "apns-expiration": String(Math.floor(Date.now() / 1000) + p.ttl),
    },
    body: JSON.stringify({
      aps: { alert: { title: p.title, body: p.body }, sound: "default", ...(p.thread ? { "thread-id": p.thread } : {}) },
      ...data,
    }),
  });
  if (res.ok) return true;
  const reason = (await res.json().catch(() => ({})))?.reason;
  return res.status === 410 || reason === "BadDeviceToken" || reason === "Unregistered" ? "invalid" : false;
}

// ---------------------------------------------------------------------
// FCM（Android）
// ---------------------------------------------------------------------
let fcmToken: { value: string; at: number; project: string } | null = null;
async function fcmAccess(): Promise<{ value: string; project: string } | null> {
  const raw = Deno.env.get("FCM_SERVICE_ACCOUNT");
  if (!raw) return null;
  const now = Math.floor(Date.now() / 1000);
  if (fcmToken && now - fcmToken.at < 50 * 60) return fcmToken;
  const sa = JSON.parse(raw);
  const assertion = await signJwt({ alg: "RS256", typ: "JWT" }, {
    iss: sa.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600,
  }, sa.private_key, "RS256");
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }),
  });
  if (!res.ok) return null;
  fcmToken = { value: (await res.json()).access_token, at: now, project: sa.project_id };
  return fcmToken;
}

async function sendFcm(d: Device, p: Push, data: Record<string, string>): Promise<boolean | "invalid"> {
  const access = await fcmAccess();
  if (!access) return false;
  const res = await fetch(`https://fcm.googleapis.com/v1/projects/${access.project}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${access.value}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      message: {
        token: d.token,
        notification: { title: p.title, body: p.body },
        data,
        android: {
          priority: "high",
          ttl: `${p.ttl}s`,
          notification: { channel_id: p.channel, sound: "default", ...(p.thread ? { tag: p.thread } : {}) },
        },
      },
    }),
  });
  if (res.ok) return true;
  const err = await res.json().catch(() => ({}));
  const code = err?.error?.details?.find?.((x: { errorCode?: string }) => x.errorCode)?.errorCode ?? err?.error?.status;
  return res.status === 404 || code === "UNREGISTERED" ? "invalid" : false;
}

// ---------------------------------------------------------------------
// 组装：收件人 + 文案
// ---------------------------------------------------------------------
async function devicesOf(userIds: string[]): Promise<Device[]> {
  if (userIds.length === 0) return [];
  const { data } = await admin.from("push_devices").select("token,user_id,platform,app,environment,language").in("user_id", userIds);
  return (data ?? []) as Device[];
}
async function langsOf(userIds: string[]): Promise<Map<string, string | null>> {
  const { data } = await admin.from("profiles").select("id,preferred_language").in("id", userIds);
  return new Map((data ?? []).map((p) => [p.id as string, p.preferred_language as string | null]));
}
async function nameOf(userId: string): Promise<string | null> {
  const { data } = await admin.from("profiles").select("full_name").eq("id", userId).maybeSingle();
  return (data?.full_name as string | null) ?? null;
}

type Plan = { recipients: string[]; build: (l: Lang) => Push; data: Record<string, string> };

async function plan(type: string, id: string): Promise<Plan | null> {
  if (type === "notification") {
    const { data: n } = await admin.from("notifications").select("user_id,kind").eq("id", id).maybeSingle();
    if (!n) return null;
    const title = NOTIFICATION_TITLES[n.kind as string] ?? GENERIC_NOTIFICATION;
    return {
      recipients: [n.user_id as string],
      build: (l) => ({ title: title[l], body: OPEN_APP[l], channel: "general", ttl: 7 * 86400 }),
      data: { type, id },
    };
  }
  if (type === "message") {
    const { data: m } = await admin.from("chat_messages").select("conversation_id,sender_id,kind").eq("id", id).maybeSingle();
    if (!m || m.kind === "call") return null;
    const { data: conv } = await admin.from("conversations").select("kind,title").eq("id", m.conversation_id).maybeSingle();
    const { data: members } = await admin.from("conversation_members").select("user_id").eq("conversation_id", m.conversation_id);
    const recipients = new Set((members ?? []).map((x) => x.user_id as string));
    if (conv?.kind === "support") {
      const { data: senderProfile } = await admin.from("profiles").select("role,company_id").eq("id", m.sender_id).maybeSingle();
      const senderIsPlatform = senderProfile?.role === "admin" && senderProfile?.company_id == null;
      if (!senderIsPlatform) {
        const { data: admins } = await admin.from("profiles").select("id").eq("role", "admin").is("company_id", null);
        for (const a of admins ?? []) recipients.add(a.id as string);
      }
    }
    recipients.delete(m.sender_id as string);
    const sender = await nameOf(m.sender_id as string);
    const isSupportReply = conv?.kind === "support" && !(members ?? []).some((x) => x.user_id === m.sender_id);
    const body = MESSAGE_BODY[m.kind as string] ?? MESSAGE_BODY.text;
    const group = conv?.kind === "group" ? (conv?.title as string | null) : null;
    return {
      recipients: [...recipients],
      build: (l) => {
        const who = isSupportReply ? SUPPORT[l] : (sender ?? SOMEONE[l]);
        return {
          title: group ?? who,
          body: group ? `${who}: ${body[l]}` : (m.kind === "text" ? `${who} ${body[l]}` : body[l]),
          channel: "messages", ttl: 7 * 86400, thread: m.conversation_id as string,
        };
      },
      data: { type, id, conversation_id: m.conversation_id as string },
    };
  }
  if (type === "call") {
    const { data: c } = await admin.from("calls").select("caller_id,callee_id,kind,status,conversation_id").eq("id", id).maybeSingle();
    if (!c || c.status !== "ringing") return null;
    const caller = await nameOf(c.caller_id as string);
    const text = c.kind === "video" ? VIDEO_CALL : VOICE_CALL;
    return {
      recipients: [c.callee_id as string],
      build: (l) => ({ title: caller ?? SOMEONE[l], body: text[l], channel: "calls", ttl: 45 }),
      data: { type, id, conversation_id: c.conversation_id as string },
    };
  }
  return null;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  const { data: cfg } = await admin.from("push_config").select("secret").eq("id", true).maybeSingle();
  const given = req.headers.get("x-push-secret") ?? "";
  if (!cfg?.secret || given.length !== cfg.secret.length || given !== cfg.secret) return json({ error: "forbidden" }, 403);

  // deno-lint-ignore no-explicit-any
  let body: any;
  try {
    body = await req.json();
  } catch {
    return json({ error: "bad_request" }, 400);
  }
  const type = String(body?.type ?? "");
  const id = String(body?.id ?? "");
  if (!/^[0-9a-f-]{36}$/i.test(id)) return json({ error: "bad_request" }, 400);

  const p = await plan(type, id);
  if (!p || p.recipients.length === 0) return json({ sent: 0 });
  const [devices, langs] = await Promise.all([devicesOf(p.recipients), langsOf(p.recipients)]);
  let sent = 0;
  const invalid: string[] = [];
  await Promise.all(devices.map(async (d) => {
    const push = p.build(lang(d, langs.get(d.user_id)));
    const r = await (d.platform === "ios" ? sendApns(d, push, p.data) : sendFcm(d, push, p.data)).catch(() => false);
    if (r === true) sent++;
    else if (r === "invalid") invalid.push(d.token);
  }));
  if (invalid.length) await admin.from("push_devices").delete().in("token", invalid);
  return json({ sent, removed: invalid.length });
});
