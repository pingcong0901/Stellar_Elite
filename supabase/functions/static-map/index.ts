// 桌面版（Windows / macOS）的司机位置地图：Google 没有桌面原生地图 SDK，由服务器生成静态地图图片。
// 司机位置用调用者自己的令牌通过 RPC company_driver_locations 读取（RLS / RPC 决定能看谁：只有公司后台能看本公司司机，
// 平台管理员看不到），客户端无法指定任意坐标，Key 只保存在服务器端。
//
// POST { "width": 640, "height": 400, "dark": false, "language": "zh" }
//   → { "image": "<base64 PNG>", "labels": [{ "driver_id": "...", "label": "A" }] }
import { googleKey, json, userClient } from "../_shared/auth.ts";

const LABELS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
const DARK_STYLE = [
  "element:geometry|color:0x1d1d1f", "element:labels.text.fill|color:0x9a9aa0", "element:labels.text.stroke|color:0x1d1d1f",
  "feature:road|element:geometry|color:0x3a3a3c", "feature:water|element:geometry|color:0x0b1a2e", "feature:poi|visibility:off",
];

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  const key = googleKey();
  if (!key) return json({ error: "not_configured" }, 503);
  const client = await userClient(req);
  if (!client) return json({ error: "unauthorized" }, 401);

  // deno-lint-ignore no-explicit-any
  let body: any = {};
  try { body = await req.json(); } catch { /* 用默认值 */ }
  const width = Math.min(640, Math.max(200, Number(body.width) || 640));
  const height = Math.min(640, Math.max(200, Number(body.height) || 400));

  const { data, error } = await client.rpc("company_driver_locations");
  if (error) return json({ error: "forbidden" }, 403);
  // deno-lint-ignore no-explicit-any
  const rows = ((data ?? []) as any[])
    .filter((r) => r.lat != null && r.lng != null && r.online_status !== "offline")
    .sort((a, b) => String(a.full_name ?? "").localeCompare(String(b.full_name ?? "")))
    .slice(0, LABELS.length);

  const url = new URL("https://maps.googleapis.com/maps/api/staticmap");
  url.searchParams.set("size", `${width}x${height}`);
  url.searchParams.set("scale", "2");
  url.searchParams.set("language", body.language === "zh" ? "zh-CN" : body.language === "ms" ? "ms" : "en");
  url.searchParams.set("key", key);
  if (body.dark === true) for (const s of DARK_STYLE) url.searchParams.append("style", s);
  const labels: { driver_id: string; label: string }[] = [];
  if (rows.length === 0) {
    // 没有上班中的司机：显示吉隆坡市区
    url.searchParams.set("center", "3.1390,101.6869");
    url.searchParams.set("zoom", "11");
  } else {
    rows.forEach((r, i) => {
      const label = LABELS[i];
      labels.push({ driver_id: r.driver_id, label });
      const color = r.online_status === "busy" ? "0x2F6BFF" : "0x22A06B";
      url.searchParams.append("markers", `color:${color}|label:${label}|${Number(r.lat).toFixed(5)},${Number(r.lng).toFixed(5)}`);
    });
    if (rows.length === 1) url.searchParams.set("zoom", "14");
  }
  const resp = await fetch(url);
  if (!resp.ok) return json({ error: "maps_failed", status: resp.status }, 502);
  const bytes = new Uint8Array(await resp.arrayBuffer());
  let bin = "";
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return json({ image: btoa(bin), labels });
});
