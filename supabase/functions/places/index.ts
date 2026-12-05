// 地址搜索：转发到 Google Places API (New)，只搜马来西亚、新加坡、中国、香港。Key 只保存在服务器端。
//
// 自动补全：POST { "action": "autocomplete", "input": "...", "sessionToken": "...", "language": "en" }
//          → { "suggestions": [{ "placeId", "primary", "secondary" }] }
// 地址详情：POST { "action": "details", "placeId": "...", "sessionToken": "..." }
//          → { "formattedAddress", "components": [{ "longText", "shortText", "types" }] }
import { googleKey, json, userClient } from "../_shared/auth.ts";

const REGIONS = ["my", "sg", "cn", "hk"];

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  const key = googleKey();
  if (!key) return json({ error: "not_configured" }, 503);
  if (!(await userClient(req))) return json({ error: "unauthorized" }, 401);

  // deno-lint-ignore no-explicit-any
  let body: any;
  try {
    body = await req.json();
  } catch {
    return json({ error: "bad_request" }, 400);
  }
  const sessionToken = typeof body.sessionToken === "string" ? body.sessionToken.slice(0, 64) : undefined;

  if (body.action === "autocomplete") {
    const input = String(body.input ?? "").trim().slice(0, 200);
    if (input.length < 2) return json({ suggestions: [] });
    const resp = await fetch("https://places.googleapis.com/v1/places:autocomplete", {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-Goog-Api-Key": key },
      body: JSON.stringify({
        input,
        includedRegionCodes: REGIONS,
        languageCode: body.language === "zh" ? "zh-CN" : "en",
        sessionToken,
      }),
    });
    if (!resp.ok) return json({ error: "places_failed", status: resp.status }, 502);
    const data = await resp.json();
    // deno-lint-ignore no-explicit-any
    const suggestions = (data.suggestions ?? []).flatMap((s: any) => s.placePrediction ? [{
      placeId: s.placePrediction.placeId,
      primary: s.placePrediction.structuredFormat?.mainText?.text ?? s.placePrediction.text?.text ?? "",
      secondary: s.placePrediction.structuredFormat?.secondaryText?.text ?? "",
    }] : []);
    return json({ suggestions });
  }

  if (body.action === "details") {
    const placeId = String(body.placeId ?? "");
    if (!/^[A-Za-z0-9_-]{10,300}$/.test(placeId)) return json({ error: "bad_place" }, 400);
    const url = new URL(`https://places.googleapis.com/v1/places/${placeId}`);
    url.searchParams.set("languageCode", "en");     // 地址一律取英文（证件地址为英文）
    if (sessionToken) url.searchParams.set("sessionToken", sessionToken);
    const resp = await fetch(url, { headers: { "X-Goog-Api-Key": key, "X-Goog-FieldMask": "formattedAddress,addressComponents" } });
    if (!resp.ok) return json({ error: "places_failed", status: resp.status }, 502);
    const data = await resp.json();
    return json({ formattedAddress: data.formattedAddress ?? "", components: data.addressComponents ?? [] });
  }

  return json({ error: "bad_action" }, 400);
});
