import type { Locale } from "@se/shared";

const TAG: Record<Locale, string> = { zh: "zh-CN", en: "en-MY", ms: "ms-MY" };

/** 统一按马来西亚时间显示 */
export function fmtTime(iso: string | null | undefined, locale: Locale): string {
  if (!iso) return "—";
  try {
    return new Date(iso).toLocaleString(TAG[locale], {
      timeZone: "Asia/Kuala_Lumpur", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit",
    });
  } catch {
    return iso.slice(0, 16).replace("T", " ");
  }
}
