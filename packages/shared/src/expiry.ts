export type ExpiryLevel = "none" | "expired" | "soon" | "ok";

/** 证件 / 保险 / 年检到期提醒：已过期、30 天内到期、正常 */
export function expiryLevel(dateStr: string | null | undefined, today: Date = new Date(), soonDays = 30): ExpiryLevel {
  if (!dateStr) return "none";
  const d = new Date(`${dateStr.slice(0, 10)}T00:00:00Z`);
  if (Number.isNaN(d.getTime())) return "none";
  const t = Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate());
  const days = Math.round((d.getTime() - t) / 86_400_000);
  if (days < 0) return "expired";
  if (days <= soonDays) return "soon";
  return "ok";
}

export function daysUntil(dateStr: string, today: Date = new Date()): number {
  const d = new Date(`${dateStr.slice(0, 10)}T00:00:00Z`);
  const t = Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate());
  return Math.round((d.getTime() - t) / 86_400_000);
}
