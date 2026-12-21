"use client";
import Link from "next/link";
import { businessDay, expiryLevel, isActiveTrip, type Order, type TripExpense } from "@se/shared";
import { Shell } from "@/components/Shell";
import { Card, ErrorBanner, ExpiryCell, PageHeader } from "@/components/ui";
import { useI18n } from "@/lib/i18n";
import { supabase } from "@/lib/supabase";
import { loadDrivers, loadVehicles, must, useLoad } from "@/lib/useData";

export default function DashboardPage() {
  return (
    <Shell>
      <Dashboard />
    </Shell>
  );
}

function Dashboard() {
  const { t } = useI18n();
  const data = useLoad(async () => {
    const since = new Date(Date.now() - 2 * 86_400_000).toISOString();
    const [orders, expenses, drivers, vehicles] = await Promise.all([
      supabase().from("se_orders").select("id,status,pickup_at").gte("pickup_at", since).limit(2000),
      supabase().from("se_trip_expenses").select("id,status").eq("status", "pending"),
      loadDrivers(),
      loadVehicles(),
    ]);
    return {
      orders: must<Pick<Order, "id" | "status" | "pickup_at">[]>(orders),
      pendingExpenses: must<Pick<TripExpense, "id">[]>(expenses).length,
      drivers,
      vehicles,
    };
  });

  const today = businessDay(new Date().toISOString());
  const d = data.data;
  const todayOrders = d?.orders.filter((o) => businessDay(o.pickup_at) === today) ?? [];
  const stats = [
    { label: t("admin.today_orders"), value: todayOrders.length, href: "/orders/" },
    { label: t("admin.pending_orders"), value: d?.orders.filter((o) => o.status === "pending").length ?? 0, href: "/orders/" },
    { label: t("admin.active_trips"), value: d?.orders.filter((o) => isActiveTrip(o.status)).length ?? 0, href: "/orders/" },
    { label: t("admin.on_duty_drivers"), value: d?.drivers.filter((x) => x.on_duty).length ?? 0, href: "/board/" },
    { label: t("admin.pending_expenses"), value: d?.pendingExpenses ?? 0, href: "/finance/" },
  ];

  const alerts: { who: string; what: string; date: string | null }[] = [];
  for (const dr of d?.drivers ?? []) {
    for (const [k, v] of [["admin.license_expiry", dr.license_expiry], ["admin.psv_expiry", dr.psv_license_expiry]] as const) {
      const lv = expiryLevel(v);
      if (lv === "expired" || lv === "soon") alerts.push({ who: dr.profile.full_name, what: t(k), date: v });
    }
  }
  for (const v of d?.vehicles ?? []) {
    for (const [k, val] of [["admin.insurance_expiry", v.insurance_expiry], ["admin.inspection_expiry", v.inspection_expiry], ["admin.road_tax_expiry", v.road_tax_expiry]] as const) {
      const lv = expiryLevel(val);
      if (lv === "expired" || lv === "soon") alerts.push({ who: v.plate_no, what: t(k), date: val });
    }
  }
  alerts.sort((a, b) => (a.date ?? "").localeCompare(b.date ?? ""));

  return (
    <>
      <PageHeader title={t("admin.dashboard")} />
      <ErrorBanner error={data.error} />
      <div className="grid grid-cols-2 gap-3 md:grid-cols-5">
        {stats.map((s) => (
          <Link key={s.label} href={s.href}>
            <Card className="hover:ring-indigo-300">
              <div className="text-xs text-slate-500">{s.label}</div>
              <div className="mt-1 text-2xl font-semibold text-slate-900">{data.loading && !d ? "…" : s.value}</div>
            </Card>
          </Link>
        ))}
      </div>
      <Card className="mt-6">
        <h2 className="mb-3 text-sm font-semibold text-slate-700">{t("admin.expiry_alerts")}</h2>
        {alerts.length === 0 ? (
          <p className="text-sm text-slate-400">{t("common.empty")}</p>
        ) : (
          <ul className="divide-y divide-slate-100">
            {alerts.map((a, i) => (
              <li key={i} className="flex flex-wrap items-center justify-between gap-2 py-2 text-sm">
                <span className="text-slate-800">{a.who} · {a.what}</span>
                <ExpiryCell date={a.date} />
              </li>
            ))}
          </ul>
        )}
      </Card>
    </>
  );
}
