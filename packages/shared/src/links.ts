// 一键拨号 / WhatsApp / 导航链接

/** 规范化电话号码为 E.164 数字串（不含 +）。马来西亚本地号码 0 开头默认补 60。 */
export function normalizePhone(raw: string, defaultCountry = "60"): string {
  const trimmed = raw.trim();
  let digits = trimmed.replace(/[^\d]/g, "");
  if (trimmed.startsWith("+")) return digits;
  if (digits.startsWith("00")) return digits.slice(2);
  if (digits.startsWith("0")) digits = defaultCountry + digits.slice(1);
  return digits;
}

export function telUrl(phone: string): string {
  return `tel:+${normalizePhone(phone)}`;
}

export function whatsappUrl(phone: string, text?: string): string {
  const base = `https://wa.me/${normalizePhone(phone)}`;
  return text ? `${base}?text=${encodeURIComponent(text)}` : base;
}

export interface NavTarget {
  address: string;
  lat?: number | null;
  lng?: number | null;
}

function hasCoords(t: NavTarget): t is NavTarget & { lat: number; lng: number } {
  return typeof t.lat === "number" && typeof t.lng === "number" && Number.isFinite(t.lat) && Number.isFinite(t.lng);
}

export function googleMapsUrl(t: NavTarget): string {
  const dest = hasCoords(t) ? `${t.lat},${t.lng}` : t.address;
  return `https://www.google.com/maps/dir/?api=1&destination=${encodeURIComponent(dest)}&travelmode=driving`;
}

export function appleMapsUrl(t: NavTarget): string {
  const dest = hasCoords(t) ? `${t.lat},${t.lng}` : t.address;
  return `https://maps.apple.com/?daddr=${encodeURIComponent(dest)}&dirflg=d`;
}

export function wazeUrl(t: NavTarget): string {
  if (hasCoords(t)) return `https://waze.com/ul?ll=${t.lat},${t.lng}&navigate=yes`;
  return `https://waze.com/ul?q=${encodeURIComponent(t.address)}&navigate=yes`;
}
