import type { Locale, PaymentStatus } from "./types";

const INTL_LOCALE: Record<Locale, string> = { zh: "zh-MY", en: "en-MY", ms: "ms-MY" };

/** 金额统一用 MYR、两位小数 */
export function formatMYR(amount: number | string | null | undefined, locale: Locale = "en"): string {
  const n = Number(amount ?? 0);
  return new Intl.NumberFormat(INTL_LOCALE[locale], {
    style: "currency",
    currency: "MYR",
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(Number.isFinite(n) ? n : 0);
}

/** 以「分」计算避免浮点误差 */
export function toCents(v: number | string | null | undefined): number {
  return Math.round(Number(v ?? 0) * 100);
}
export function fromCents(c: number): number {
  return c / 100;
}

/** 与数据库 se_record_payment 的规则一致 */
export function paymentStatusOf(amount: number, paid: number): PaymentStatus {
  if (toCents(paid) === 0) return "unpaid";
  if (toCents(paid) >= toCents(amount)) return "paid";
  return "partial";
}
