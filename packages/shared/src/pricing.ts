import type { PricingRule } from "./types";
import { fromCents, toCents } from "./money";

export interface FareInput {
  km?: number;
  hours?: number;
  airport?: boolean;
  night?: boolean;
}

type RuleFields = Pick<
  PricingRule,
  "base_fare_myr" | "per_km_myr" | "per_hour_myr" | "airport_surcharge_myr" | "night_surcharge_pct" | "min_fare_myr"
>;

/** 按计价规则估算车费（MYR，两位小数）。后台建单时作为参考价，最终金额以调度填写为准。 */
export function estimateFare(rule: RuleFields, input: FareInput): number {
  const km = Math.max(0, input.km ?? 0);
  const hours = Math.max(0, input.hours ?? 0);
  let cents =
    toCents(rule.base_fare_myr) +
    Math.round(toCents(rule.per_km_myr) * km) +
    Math.round(toCents(rule.per_hour_myr) * hours);
  if (input.airport) cents += toCents(rule.airport_surcharge_myr);
  if (input.night) cents += Math.round((cents * Number(rule.night_surcharge_pct)) / 100);
  cents = Math.max(cents, toCents(rule.min_fare_myr));
  return fromCents(cents);
}
