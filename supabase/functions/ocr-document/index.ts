// 证件识别：读取调用者有权访问的证件文件（存储桶 verification），交给 Google Cloud Vision 识别文字，
// 返回原始文字；字段提取在 App 内完成（shared/core 的 DocumentParsers），只用于“一键填充”，
// 是否有效以数据库的自动检测为准。
//
// 请求：POST { "path": "kyc/<用户id>/<文件>.jpg" }
// 响应：{ "text": "..." }；未配置 Key → 503 { "error": "not_configured" }；超出每日次数 → 429。
import { googleKey, json, userClient } from "../_shared/auth.ts";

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
  return json({ text });
});
