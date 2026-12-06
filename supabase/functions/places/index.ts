// 地址搜索：转发到 Google Places API (New)，只搜马来西亚、新加坡、中国、香港。Key 只保存在服务器端。
//
// 自动补全：POST { "action": "autocomplete", "input": "...", "sessionToken": "...", "language": "en" }
//          → { "suggestions": [{ "placeId", "primary", "secondary" }] }
// 地址详情：POST { "action": "details", "placeId": "...", "sessionToken": "..." }
//          → { "formattedAddress", "components": [{ "longText", "shortText", "types" }] }
// 周边地点（聊天发送位置）：POST { "action": "nearby", "lat": 3.1, "lng": 101.6, "language": "zh" }
//          → { "places": [{ "name", "address", "lat", "lng" }] }
// 地址解析（订单进度用）：POST { "action": "geocode", "query": "KLIA Terminal 1", "language": "zh" }
//          → { "lat", "lng", "city", "formattedAddress" }，找不到时 { "found": false }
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

  if (body.action === "nearby") {
    const lat = Number(body.lat), lng = Number(body.lng);
    if (!Number.isFinite(lat) || !Number.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
      return json({ error: "bad_location" }, 400);
    }
    const resp = await fetch("https://places.googleapis.com/v1/places:searchNearby", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Goog-Api-Key": key,
        "X-Goog-FieldMask": "places.displayName,places.formattedAddress,places.location",
      },
      body: JSON.stringify({
        maxResultCount: 20,
        rankPreference: "DISTANCE",
        languageCode: body.language === "zh" ? "zh-CN" : "en",
        locationRestriction: { circle: { center: { latitude: lat, longitude: lng }, radius: 800 } },
      }),
    });
    if (!resp.ok) return json({ error: "places_failed", status: resp.status }, 502);
    const data = await resp.json();
    // deno-lint-ignore no-explicit-any
    const places = (data.places ?? []).flatMap((p: any) => p.location ? [{
      name: p.displayName?.text ?? "",
      address: p.formattedAddress ?? "",
      lat: p.location.latitude,
      lng: p.location.longitude,
    }] : []);
    return json({ places });
  }

  if (body.action === "geocode") {
    const query = String(body.query ?? "").trim().slice(0, 300);
    if (query.length < 2) return json({ found: false });
    const resp = await fetch("https://places.googleapis.com/v1/places:searchText", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Goog-Api-Key": key,
        "X-Goog-FieldMask": "places.location,places.addressComponents,places.formattedAddress",
      },
      body: JSON.stringify({
        textQuery: query,
        maxResultCount: 1,
        languageCode: body.language === "zh" ? "zh-CN" : "en",
        regionCode: typeof body.region === "string" && REGIONS.includes(body.region.toLowerCase()) ? body.region.toLowerCase() : "my",
      }),
    });
    if (!resp.ok) return json({ error: "places_failed", status: resp.status }, 502);
    const data = await resp.json();
    const p = (data.places ?? [])[0];
    if (!p?.location) return json({ found: false });
    // deno-lint-ignore no-explicit-any
    const comps: any[] = p.addressComponents ?? [];
    // deno-lint-ignore no-explicit-any
    const pick = (t: string) => comps.find((c: any) => (c.types ?? []).includes(t))?.longText;
    const city = pick("locality") ?? pick("postal_town") ?? pick("administrative_area_level_2") ??
      pick("administrative_area_level_1") ?? "";
    return json({ found: true, lat: p.location.latitude, lng: p.location.longitude, city, formattedAddress: p.formattedAddress ?? "" });
  }

  return json({ error: "bad_action" }, 400);
});
