// 证件识别：读取调用者有权访问的证件文件（存储桶 verification），交给 Google Cloud Vision 识别文字，
// 返回原始文字；字段提取在 App 内完成（shared/core 的 DocumentParsers），只用于“一键填充”，
// 是否有效以数据库的自动检测为准。
// KYC 证件（身份证正面 / 背面、护照）另在服务器端核对真伪并记录（record_document_check，只有 service_role 能写），
// App 无法伪造；核对规则见迁移 20261223000000_document_authenticity.sql。service_role 只在本函数内部使用。
//
// 请求：POST { "path": "kyc/<用户id>/<文件>.jpg" }
// 响应：{ "text": "..." }；未配置 Key → 503 { "error": "not_configured" }；超出每日次数 → 429。
import { createClient } from "npm:@supabase/supabase-js@2.49.4";
import { googleKey, json, userClient } from "../_shared/auth.ts";

const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

// ---------- 证件核对 ----------
const IC = /(?<![0-9A-Z])([0-9OISBL|]{6})\s*[-–—~.]?\s*([0-9OISBL|]{2})\s*[-–—~.]?\s*([0-9OISBL|]{4})(?![0-9A-Z])/g;
const ocrDigit = (s: string) => s.replace(/O/g, "0").replace(/[IL|]/g, "1").replace(/S/g, "5").replace(/B/g, "8");

function validBirth(n: string): boolean {
  const yy = +n.slice(0, 2), mm = +n.slice(2, 4), dd = +n.slice(4, 6);
  const nowYY = new Date().getUTCFullYear() % 100;
  const year = yy > nowYY ? 1900 + yy : 2000 + yy;
  const d = new Date(Date.UTC(year, mm - 1, dd));
  return d.getUTCFullYear() === year && d.getUTCMonth() === mm - 1 && d.getUTCDate() === dd;
}

/** 出生日期有效的 12 位身份证号（避开卡上其他数字）。 */
function findMyKad(text: string): string | null {
  for (const m of text.toUpperCase().matchAll(IC)) {
    const raw = m[1] + m[2] + m[3];
    if ((raw.match(/\d/g) ?? []).length < 8) continue;
    const n = ocrDigit(raw);
    if (/^\d{12}$/.test(n) && validBirth(n)) return n;
  }
  return null;
}

const mrzValue = (c: string) => /\d/.test(c) ? +c : /[A-Z]/.test(c) ? c.charCodeAt(0) - 55 : 0;
const mrzCheck = (f: string) => [...f].reduce((sum, c, i) => sum + mrzValue(c) * [7, 3, 1][i % 3], 0) % 10;

/** 护照机读码第二行：号码、出生日期、到期日期的校验位都要对。 */
function checkPassport(text: string): string | null {
  const lines = text.toUpperCase().split("\n").map((l) => l.replace(/\s/g, "").replace(/[«‹]/g, "<"));
  const re = /([A-Z0-9<]{9})([0-9O<])([A-Z<]{3})([0-9OIS]{6})([0-9OIS])([MF<])([0-9OIS]{6})([0-9OIS])/;
  for (const line of lines) {
    const m = line.match(re);
    if (!m) continue;
    // 只有日期与校验位是纯数字，护照号本身可含字母
    const num = m[1], numCk = ocrDigit(m[2]), dob = ocrDigit(m[4]), dobCk = ocrDigit(m[5]), exp = ocrDigit(m[7]), expCk = ocrDigit(m[8]);
    if (+numCk === mrzCheck(num) && +dobCk === mrzCheck(dob) && +expCk === mrzCheck(exp)) return num.replace(/<+$/, "");
  }
  return null;
}

function checkKyc(kind: string, text: string): { genuine: boolean; number: string | null } {
  const upper = text.toUpperCase();
  if (kind === "passport_front") {
    const n = checkPassport(text);
    return { genuine: n !== null, number: n };
  }
  const n = findMyKad(text);
  if (kind === "id_front") {
    const header = /KAD\s*PENGENALAN|MY\s*KAD|IDENTITY\s*CARD/.test(upper);
    return { genuine: header && n !== null, number: n };
  }
  // 身份证背面：印有同一个身份证号
  return { genuine: n !== null, number: n };
}

async function recordCheck(path: string, text: string) {
  if (!path.startsWith("kyc/")) return;
  const { data: doc } = await admin.from("verification_documents").select("kind").eq("storage_path", path).maybeSingle();
  if (!doc || !["id_front", "id_back", "passport_front"].includes(doc.kind)) return;
  const r = checkKyc(doc.kind, text);
  await admin.rpc("record_document_check", { p_path: path, p_genuine: r.genuine, p_number: r.number });
}

const MAX_BYTES = 10 * 1024 * 1024;

function toBase64(bytes: Uint8Array): string {
  let binary = "";
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  const key = googleKey();
  if (!key) return json({ error: "not_configured" }, 503);
  const supabase = await userClient(req);
  if (!supabase) return json({ error: "unauthorized" }, 401);

  let path = "";
  try {
    path = String((await req.json()).path ?? "");
  } catch {
    return json({ error: "bad_request" }, 400);
  }
  if (!/^(kyc|company|vehicle)\/[0-9a-f-]{36}\//.test(path)) return json({ error: "bad_path" }, 400);

  const { data: allowed } = await supabase.rpc("consume_ocr_quota");
  if (allowed !== true) return json({ error: "quota_exceeded" }, 429);

  // 用调用者身份下载：存储桶 RLS 保证只能读自己有权访问的文件
  const { data: file, error } = await supabase.storage.from("verification").download(path);
  if (error || !file) return json({ error: "not_found" }, 404);
  const bytes = new Uint8Array(await file.arrayBuffer());
  if (bytes.length > MAX_BYTES) return json({ error: "too_large" }, 413);
  const content = toBase64(bytes);
  const isPdf = path.toLowerCase().endsWith(".pdf") || file.type === "application/pdf";

  const endpoint = isPdf
    ? `https://vision.googleapis.com/v1/files:annotate?key=${key}`
    : `https://vision.googleapis.com/v1/images:annotate?key=${key}`;
  const body = isPdf
    ? { requests: [{ inputConfig: { content, mimeType: "application/pdf" }, features: [{ type: "DOCUMENT_TEXT_DETECTION" }], pages: [1, 2] }] }
    : { requests: [{ image: { content }, features: [{ type: "DOCUMENT_TEXT_DETECTION" }], imageContext: { languageHints: ["en", "ms", "zh"] } }] };

  const resp = await fetch(endpoint, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
  if (!resp.ok) return json({ error: "vision_failed", status: resp.status }, 502);
  const result = await resp.json();
  // deno-lint-ignore no-explicit-any
  const responses: any[] = isPdf ? (result.responses?.[0]?.responses ?? []) : (result.responses ?? []);
  const text = responses.map((r) => r?.fullTextAnnotation?.text ?? "").join("\n").trim();
  try {
    await recordCheck(path, text);
  } catch (e) {
    console.error("record_document_check failed", e);
  }
  return json({ text });
});
