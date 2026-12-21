import { readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import {
  appleMapsUrl, canAssign, canCancel, canTransition, csvCell, DRIVER_FLOW, estimateFare, expiryLevel,
  formatMYR, googleMapsUrl, isActiveTrip, MESSAGES, nextDriverStatus, normalizePhone, ORDER_STATUSES,
  ORDER_TRANSITIONS, paymentStatusOf, driverIncome, summarizeFinance, t, telUrl, toCsv, totalFinance, wazeUrl, whatsappUrl,
} from "../src";

describe("订单状态机", () => {
  it("与数据库迁移里的 se_order_transition_allowed 一致", () => {
    const sql = readFileSync(join(__dirname, "../../../supabase/migrations/20261222000002_se_functions.sql"), "utf8");
    const body = sql.slice(sql.indexOf("se_order_transition_allowed("), sql.indexOf("se_orders_before_write()"));
    const pairs = [...body.matchAll(/\('(\w+)'::public\.se_order_status,\s*'(\w+)'::public\.se_order_status\)/g)]
      .map((m) => `${m[1]}>${m[2]}`).sort();
    expect(pairs).toEqual(ORDER_TRANSITIONS.map(([f, to]) => `${f}>${to}`).sort());
  });

  it("司机主流程逐步推进，不能跳步，终态没有下一步", () => {
    expect(DRIVER_FLOW).toEqual(["assigned", "en_route", "arrived", "in_progress", "completed"]);
    expect(nextDriverStatus("assigned")).toBe("en_route");
    expect(nextDriverStatus("en_route")).toBe("arrived");
    expect(nextDriverStatus("arrived")).toBe("in_progress");
    expect(nextDriverStatus("in_progress")).toBe("completed");
    expect(nextDriverStatus("completed")).toBeNull();
    expect(nextDriverStatus("pending")).toBeNull();
    expect(nextDriverStatus("cancelled")).toBeNull();
    expect(canTransition("assigned", "arrived")).toBe(false);
    for (const s of DRIVER_FLOW.slice(0, -1)) expect(canTransition(s, nextDriverStatus(s)!)).toBe(true);
  });

  it("派单 / 取消 / 进行中判断", () => {
    expect(canAssign("pending")).toBe(true);
    expect(canAssign("assigned")).toBe(true);
    expect(canAssign("en_route")).toBe(false);
    expect(canCancel("in_progress")).toBe(true);
    expect(canCancel("completed")).toBe(false);
    expect(canCancel("cancelled")).toBe(false);
    expect(ORDER_STATUSES.filter(isActiveTrip)).toEqual(["en_route", "arrived", "in_progress"]);
  });
});

describe("联系与导航链接", () => {
  it("马来西亚号码规范化", () => {
    expect(normalizePhone("012-345 6789")).toBe("60123456789");
    expect(normalizePhone("+60 12-345 6789")).toBe("60123456789");
    expect(normalizePhone("+86 138 0000 0000")).toBe("8613800000000");
    expect(normalizePhone("0065 9123 4567")).toBe("6591234567");
    expect(telUrl("012-3456789")).toBe("tel:+60123456789");
  });
  it("WhatsApp 链接带预填文字", () => {
    expect(whatsappUrl("0123456789")).toBe("https://wa.me/60123456789");
    expect(whatsappUrl("0123456789", "Hi 你好")).toBe("https://wa.me/60123456789?text=Hi%20%E4%BD%A0%E5%A5%BD");
  });
  it("有坐标用坐标，没有坐标用地址", () => {
    const c = { address: "KLIA", lat: 2.7456, lng: 101.7072 };
    const a = { address: "Kuala Lumpur Sentral" };
    expect(googleMapsUrl(c)).toBe("https://www.google.com/maps/dir/?api=1&destination=2.7456%2C101.7072&travelmode=driving");
    expect(googleMapsUrl(a)).toContain("destination=Kuala%20Lumpur%20Sentral");
    expect(appleMapsUrl(c)).toBe("https://maps.apple.com/?daddr=2.7456%2C101.7072&dirflg=d");
    expect(wazeUrl(c)).toBe("https://waze.com/ul?ll=2.7456,101.7072&navigate=yes");
    expect(wazeUrl(a)).toBe("https://waze.com/ul?q=Kuala%20Lumpur%20Sentral&navigate=yes");
  });
});

describe("金额与计价", () => {
  it("MYR 格式化", () => {
    expect(formatMYR(1234.5, "en")).toMatch(/RM\s?1,234\.50/);
    expect(formatMYR(null)).toMatch(/0\.00/);
  });
  it("收款状态与数据库规则一致", () => {
    expect(paymentStatusOf(100, 0)).toBe("unpaid");
    expect(paymentStatusOf(100, 99.99)).toBe("partial");
    expect(paymentStatusOf(100, 100)).toBe("paid");
    expect(paymentStatusOf(0.3, 0.1 + 0.2)).toBe("paid");
  });
  it("计价规则估价", () => {
    const rule = { base_fare_myr: 50, per_km_myr: 1.2, per_hour_myr: 30, airport_surcharge_myr: 20, night_surcharge_pct: 10, min_fare_myr: 80 };
    expect(estimateFare(rule, { km: 10 })).toBe(80); // 62 < 最低 80
    expect(estimateFare(rule, { km: 50, airport: true })).toBe(130);
    expect(estimateFare(rule, { km: 50, airport: true, night: true })).toBe(143);
    expect(estimateFare(rule, { hours: 2.5 })).toBe(125);
  });
});

describe("到期提醒", () => {
  const today = new Date("2026-12-22T10:00:00Z");
  it("过期 / 30 天内 / 正常 / 未填", () => {
    expect(expiryLevel("2026-12-21", today)).toBe("expired");
    expect(expiryLevel("2026-12-22", today)).toBe("soon");
    expect(expiryLevel("2027-01-21", today)).toBe("soon");
    expect(expiryLevel("2027-01-22", today)).toBe("ok");
    expect(expiryLevel(null, today)).toBe("none");
  });
});

describe("财务台账", () => {
  const orders = [
    // 2026-12-21T17:00Z = 马来西亚 12-22 01:00
    { id: "o1", pickup_at: "2026-12-21T17:00:00Z", status: "completed" as const, amount_myr: 200, paid_myr: 200, vehicle_id: "v1" },
    { id: "o2", pickup_at: "2026-12-22T03:00:00Z", status: "completed" as const, amount_myr: "150.50", paid_myr: "50", vehicle_id: "v2" },
    { id: "o3", pickup_at: "2026-12-22T05:00:00Z", status: "cancelled" as const, amount_myr: 999, paid_myr: 0, vehicle_id: "v1" },
    { id: "o4", pickup_at: "2026-11-30T05:00:00Z", status: "assigned" as const, amount_myr: 100, paid_myr: 0, vehicle_id: null },
  ];
  const expenses = [
    { order_id: "o1", incurred_at: "2026-12-22T02:00:00Z", amount_myr: 12.3, status: "approved" as const },
    { order_id: "o2", incurred_at: "2026-12-22T04:00:00Z", amount_myr: 40, status: "pending" as const },
    { order_id: null, incurred_at: "2026-11-30T04:00:00Z", amount_myr: 5, status: "approved" as const },
  ];

  it("按日（马来西亚时区），已取消不计、只计已批准报销", () => {
    expect(summarizeFinance(orders, expenses, "day")).toEqual([
      { key: "2026-11-30", order_count: 1, receivable_myr: 100, received_myr: 0, outstanding_myr: 100, expenses_myr: 5, net_myr: -5 },
      { key: "2026-12-22", order_count: 2, receivable_myr: 350.5, received_myr: 250, outstanding_myr: 100.5, expenses_myr: 12.3, net_myr: 237.7 },
    ]);
  });
  it("按月、按车辆与合计", () => {
    const m = summarizeFinance(orders, expenses, "month");
    expect(m.map((r) => r.key)).toEqual(["2026-11", "2026-12"]);
    const v = summarizeFinance(orders, expenses, "vehicle");
    expect(v.find((r) => r.key === "v1")).toMatchObject({ order_count: 1, receivable_myr: 200, expenses_myr: 12.3 });
    expect(v.find((r) => r.key === "-")).toMatchObject({ order_count: 1, expenses_myr: 5 });
    expect(totalFinance(m)).toEqual({ order_count: 3, receivable_myr: 450.5, received_myr: 250, outstanding_myr: 200.5, expenses_myr: 17.3, net_myr: 232.7 });
  });
});

describe("司机收入记录", () => {
  it("按月汇总，只算已完成行程和已批准报销，新月份在前", () => {
    const rows = driverIncome(
      [
        { pickup_at: "2026-11-30T16:30:00Z", status: "completed", amount_myr: 100 }, // 马来西亚 12-01
        { pickup_at: "2026-11-15T03:00:00Z", status: "completed", amount_myr: "80.5" },
        { pickup_at: "2026-11-16T03:00:00Z", status: "cancelled", amount_myr: 999 },
      ],
      [
        { incurred_at: "2026-12-02T03:00:00Z", amount_myr: 10, status: "approved" },
        { incurred_at: "2026-12-02T03:00:00Z", amount_myr: 50, status: "rejected" },
      ],
    );
    expect(rows).toEqual([
      { month: "2026-12", trips: 1, trip_amount_myr: 100, approved_expenses_myr: 10 },
      { month: "2026-11", trips: 1, trip_amount_myr: 80.5, approved_expenses_myr: 0 },
    ]);
  });
});

describe("CSV", () => {
  it("转义与防公式注入", () => {
    expect(csvCell('a,"b"')).toBe('"a,""b"""');
    expect(csvCell("=SUM(A1)")).toBe("'=SUM(A1)");
    expect(csvCell("-1+1")).toBe("'-1+1");
    expect(csvCell(-12.5)).toBe("-12.5");
    expect(csvCell(null)).toBe("");
    expect(toCsv(["a", "b"], [[1, "x\ny"]])).toBe('\uFEFFa,b\r\n1,"x\ny"\r\n');
  });
});

describe("三语文案", () => {
  it("三种语言键完全一致且没有空值", () => {
    const keys = Object.keys(MESSAGES.zh).sort();
    for (const loc of ["en", "ms"] as const) {
      expect(Object.keys(MESSAGES[loc]).sort()).toEqual(keys);
    }
    for (const loc of ["zh", "en", "ms"] as const) {
      for (const [k, v] of Object.entries(MESSAGES[loc])) expect(v.trim(), `${loc}:${k}`).not.toBe("");
    }
  });
  it("占位符替换，三语占位符一致", () => {
    expect(t("en", "admin.expiring_soon", { days: 5 })).toBe("Expires in 5 days");
    expect(t("ms", "admin.expiring_soon", { days: 5 })).toBe("Tamat dalam 5 hari");
    for (const k of Object.keys(MESSAGES.zh) as (keyof typeof MESSAGES.zh)[]) {
      const ph = (s: string) => (s.match(/\{\w+\}/g) ?? []).sort().join();
      expect(ph(MESSAGES.en[k]), k).toBe(ph(MESSAGES.zh[k]));
      expect(ph(MESSAGES.ms[k]), k).toBe(ph(MESSAGES.zh[k]));
    }
  });
});
