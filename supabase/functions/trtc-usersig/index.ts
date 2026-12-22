// 通话凭证：给本次通话的双方签发腾讯云 TRTC 的 UserSig 与房间号。
//
// POST { "callId": "<calls.id>" }
//   → { "sdkAppId": 1400000000, "userId": "<去掉横线的用户 UUID>", "userSig": "...", "roomId": "<房间号>", "expiresIn": 21600 }
//
// 安全：
// - 只用调用者自己的登录令牌读 calls（RLS：只有通话双方读得到），不使用 service_role；
// - 只给 caller / callee 本人、且通话仍在 响铃 / 已接通 时签发；
// - 房间号 = HMAC-SHA256(密钥, "room:" + callId) 的前 32 位十六进制：别人猜不到，不能凭递增的 calls.room_id 闯进别人的通话；
// - SDKAppID 与密钥只放在 Supabase Secrets（TRTC_SDK_APP_ID / TRTC_SECRET_KEY），App 里没有密钥。
// 算法与腾讯云官方 TLSSigAPIv2 一致：HMAC-SHA256 → JSON → zlib 压缩 → base64（+ / = 换成 * - _）。
import { json, userClient } from "../_shared/auth.ts";

const EXPIRE_SECONDS = 6 * 60 * 60;
const enc = new TextEncoder();

async function hmac(key: string, data: string): Promise<Uint8Array> {
  const k = await crypto.subtle.importKey("raw", enc.encode(key), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return new Uint8Array(await crypto.subtle.sign("HMAC", k, enc.encode(data)));
}

function base64(bytes: Uint8Array): string {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s);
}

async function zlib(data: Uint8Array): Promise<Uint8Array> {
  // CompressionStream("deflate") 输出带 zlib 头的数据，与官方 compress2 相同格式
  const stream = new Blob([data]).stream().pipeThrough(new CompressionStream("deflate"));
  return new Uint8Array(await new Response(stream).arrayBuffer());
}

export async function genUserSig(sdkAppId: number, secret: string, userId: string, expire: number, now: number): Promise<string> {
  const toSign = `TLS.identifier:${userId}\nTLS.sdkappid:${sdkAppId}\nTLS.time:${now}\nTLS.expire:${expire}\n`;
  const sig = base64(await hmac(secret, toSign));
  const doc = {
    "TLS.ver": "2.0",
    "TLS.identifier": userId,
    "TLS.sdkappid": sdkAppId,
    "TLS.expire": expire,
    "TLS.time": now,
    "TLS.sig": sig,
  };
  const packed = base64(await zlib(enc.encode(JSON.stringify(doc))));
  return packed.replaceAll("+", "*").replaceAll("/", "-").replaceAll("=", "_");
}

export async function roomFor(secret: string, callId: string): Promise<string> {
  const h = await hmac(secret, `room:${callId}`);
  return Array.from(h.slice(0, 16), (b) => b.toString(16).padStart(2, "0")).join("");
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  const sdkAppId = Number(Deno.env.get("TRTC_SDK_APP_ID") ?? "");
  const secret = Deno.env.get("TRTC_SECRET_KEY") ?? "";
  if (!Number.isInteger(sdkAppId) || sdkAppId <= 0 || !secret) return json({ error: "not_configured" }, 503);

  const client = await userClient(req);
  if (!client) return json({ error: "unauthorized" }, 401);
  const { data: me } = await client.auth.getUser();
  const uid = me.user?.id;
  if (!uid) return json({ error: "unauthorized" }, 401);

  // deno-lint-ignore no-explicit-any
  let body: any;
  try {
    body = await req.json();
  } catch {
    return json({ error: "bad_request" }, 400);
  }
  const callId = String(body?.callId ?? "");
  if (!/^[0-9a-f-]{36}$/i.test(callId)) return json({ error: "bad_request" }, 400);

  const { data: call, error } = await client
    .from("calls")
    .select("id, caller_id, callee_id, status")
    .eq("id", callId)
    .maybeSingle();
  if (error || !call) return json({ error: "call_not_found" }, 404);
  if (call.caller_id !== uid && call.callee_id !== uid) return json({ error: "forbidden" }, 403);
  if (call.status !== "ringing" && call.status !== "accepted") return json({ error: "call_not_active" }, 409);

  // TRTC userId 最长 32 字节：UUID 去掉横线正好 32 位
  const userId = uid.replaceAll("-", "");
  const now = Math.floor(Date.now() / 1000);
  return json({
    sdkAppId,
    userId,
    userSig: await genUserSig(sdkAppId, secret, userId, EXPIRE_SECONDS, now),
    roomId: await roomFor(secret, callId),
    expiresIn: EXPIRE_SECONDS,
  });
});
