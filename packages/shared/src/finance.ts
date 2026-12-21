import type { ExpenseStatus, OrderStatus } from "./types";
import { fromCents, toCents } from "./money";

export type FinanceGroupBy = "day" | "month" | "vehicle";
export const BUSINESS_TZ = "Asia/Kuala_Lumpur";

export interface FinanceOrder {
  id: string;
  pickup_at: string;
  status: OrderStatus;
  amount_myr: number | string;
  paid_myr: number | string;
  vehicle_id: string | null;
}

export interface FinanceExpense {
  order_id: string | null;
  incurred_at: string;
  amount_myr: number | string;
  status: ExpenseStatus;
}

export interface FinanceRow {
  key: string;            // 日期 YYYY-MM-DD / 月份 YYYY-MM / 车辆 id（无车辆为 "-"）
  order_count: number;
  receivable_myr: number; // 应收：未取消订单金额
  received_myr: number;   // 实收
  outstanding_myr: number;
  expenses_myr: number;   // 已批准的报销
  net_myr: number;        // 实收 - 报销
}

const dayFmt = new Intl.DateTimeFormat("en-CA", {
  timeZone: BUSINESS_TZ,
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

/** 按马来西亚时间取日期 YYYY-MM-DD */
export function businessDay(iso: string): string {
  return dayFmt.format(new Date(iso));
}

function keyOf(groupBy: FinanceGroupBy, iso: string, vehicleId: string | null): string {
  if (groupBy === "vehicle") return vehicleId ?? "-";
  const d = businessDay(iso);
  return groupBy === "day" ? d : d.slice(0, 7);
}

/** 财务台账汇总。已取消订单不计应收；只统计已批准的报销。 */
export function summarizeFinance(
  orders: FinanceOrder[],
  expenses: FinanceExpense[],
  groupBy: FinanceGroupBy,
): FinanceRow[] {
  const acc = new Map<string, { n: number; rec: number; got: number; exp: number }>();
  const get = (k: string) => {
    let v = acc.get(k);
    if (!v) acc.set(k, (v = { n: 0, rec: 0, got: 0, exp: 0 }));
    return v;
  };
  const orderVehicle = new Map<string, string | null>();

  for (const o of orders) {
    orderVehicle.set(o.id, o.vehicle_id);
    if (o.status === "cancelled") continue;
    const g = get(keyOf(groupBy, o.pickup_at, o.vehicle_id));
    g.n += 1;
    g.rec += toCents(o.amount_myr);
    g.got += toCents(o.paid_myr);
  }
  for (const e of expenses) {
    if (e.status !== "approved") continue;
    const vehicle = e.order_id ? orderVehicle.get(e.order_id) ?? null : null;
    get(keyOf(groupBy, e.incurred_at, vehicle)).exp += toCents(e.amount_myr);
  }

  return [...acc.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([key, v]) => ({
      key,
      order_count: v.n,
      receivable_myr: fromCents(v.rec),
      received_myr: fromCents(v.got),
      outstanding_myr: fromCents(v.rec - v.got),
      expenses_myr: fromCents(v.exp),
      net_myr: fromCents(v.got - v.exp),
    }));
}

export function totalFinance(rows: FinanceRow[]): Omit<FinanceRow, "key"> {
  const sum = (f: (r: FinanceRow) => number) => fromCents(rows.reduce((s, r) => s + toCents(f(r)), 0));
  return {
    order_count: rows.reduce((s, r) => s + r.order_count, 0),
    receivable_myr: sum((r) => r.receivable_myr),
    received_myr: sum((r) => r.received_myr),
    outstanding_myr: sum((r) => r.outstanding_myr),
    expenses_myr: sum((r) => r.expenses_myr),
    net_myr: sum((r) => r.net_myr),
  };
}
