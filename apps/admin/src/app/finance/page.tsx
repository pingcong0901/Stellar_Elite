"use client";
import { useMemo, useState } from "react";
import {
  businessDay, formatMYR, summarizeFinance, toCsv, totalFinance,
  type FinanceGroupBy, type Order, type TripExpense,
} from "@se/shared";
import { Shell } from "@/components/Shell";
import { Badge, Button, EmptyRow, ErrorBanner, Field, Input, PageHeader, Select, STATUS_TONE, Table, Td, Th } from "@/components/ui";
import { downloadText, fmtDateTime } from "@/lib/download";
import { useI18n } from "@/lib/i18n";
import { errorText, supabase } from "@/lib/supabase";
import { loadDrivers, loadVehicles, must, useLoad } from "@/lib/useData";

export default function FinancePage() {
  return (
    <Shell roles={["admin", "finance"]}>
      <Finance />
    </Shell>
  );
}

function monthStart(): string {
  const d = businessDay(new Date().toISOString());
  return `${d.slice(0, 7)}-01`;
}

function Finance() {
  const { t, locale } = useI18n();
  const [from, setFrom] = useState(monthStart());
  const [to, setTo] = useState(businessDay(new Date().toISOString()));
  const [groupBy, setGroupBy] = useState<FinanceGroupBy>("day");
  const [tab, setTab] = useState<"summary" | "ledger" | "expenses">("summary");
  const [error, setError] = useState<string | null>(null);

  const range = useMemo(() => {
    const start = new Date(`${from}T00:00:00+08:00`).toISOString();
    const end = new Date(new Date(`${to}T00:00:00+08:00`).getTime() + 86_400_000).toISOString();
    return { start, end };
  }, [from, to]);

  const data = useLoad(async () => {
    const [orders, expenses] = await Promise.all([
      supabase().from("se_orders").select("*").gte("pickup_at", range.start).lt("pickup_at", range.end).order("pickup_at").limit(5000),
      supabase().from("se_trip_expenses").select("*").gte("incurred_at", range.start).lt("incurred_at", range.end).order("incurred_at").limit(5000),
    ]);
    return { orders: must<Order[]>(orders), expenses: must<TripExpense[]>(expenses) };
  }, [range]);
  const drivers = useLoad(loadDrivers);
  const vehicles = useLoad(loadVehicles);
  const driverName = new Map((drivers.data ?? []).map((d) => [d.id, d.profile.full_name]));
  const plate = new Map((vehicles.data ?? []).map((v) => [v.id, v.plate_no]));

  const rows = useMemo(() => summarizeFinance(data.data?.orders ?? [], data.data?.expenses ?? [], groupBy), [data.data, groupBy]);
  const total = totalFinance(rows);
  const keyLabel = (k: string) => (groupBy === "vehicle" ? (k === "-" ? "—" : plate.get(k) ?? k) : k);

  function exportSummary() {
    const csv = toCsv(
      [t("admin.group_by"), t("admin.order_count"), t("admin.receivable"), t("admin.received"), t("admin.outstanding"), t("admin.expenses"), t("admin.net")],
      [...rows.map((r) => [keyLabel(r.key), r.order_count, r.receivable_myr, r.received_myr, r.outstanding_myr, r.expenses_myr, r.net_myr]),
        [t("common.total"), total.order_count, total.receivable_myr, total.received_myr, total.outstanding_myr, total.expenses_myr, total.net_myr]],
    );
    downloadText(`stellar-elite-finance-${groupBy}-${from}_${to}.csv`, csv);
  }
  function exportLedger() {
    const csv = toCsv(
      [t("order.no"), t("order.pickup_at"), t("common.status"), t("order.driver"), t("order.vehicle"), t("order.amount"), t("order.paid"), t("order.payment_status")],
      (data.data?.orders ?? []).map((o) => [o.order_no, fmtDateTime(o.pickup_at, locale), t(`status.${o.status}`),
        o.driver_id ? driverName.get(o.driver_id) ?? "" : "", o.vehicle_id ? plate.get(o.vehicle_id) ?? "" : "",
        Number(o.amount_myr), Number(o.paid_myr), t(`payment.${o.payment_status}`)]),
    );
    downloadText(`stellar-elite-ledger-${from}_${to}.csv`, csv);
  }
  function exportExpenses() {
    const csv = toCsv(
      [t("common.date"), t("order.driver"), t("driver.expense_type"), t("driver.expense_amount"), t("driver.mileage_km"), t("common.status"), t("common.note")],
      (data.data?.expenses ?? []).map((e) => [fmtDateTime(e.incurred_at, locale), driverName.get(e.driver_id) ?? "", t(`expense.${e.expense_type}`),
        Number(e.amount_myr), e.mileage_km, t(`expense_status.${e.status}`), e.note]),
    );
    downloadText(`stellar-elite-expenses-${from}_${to}.csv`, csv);
  }

  async function recordPayment(o: Order) {
    const v = window.prompt(t("admin.record_payment"), String(o.paid_myr));
    if (v === null) return;
    const n = Number(v);
    if (!Number.isFinite(n) || n < 0) return;
    const { error: err } = await supabase().rpc("se_record_payment", { p_order_id: o.id, p_paid_myr: n });
    if (err) setError(errorText(err));
    else data.reload();
  }
  async function review(e: TripExpense, approve: boolean) {
    const note = approve ? null : window.prompt(t("common.note")) ?? null;
    const { error: err } = await supabase().rpc("se_review_expense", { p_expense_id: e.id, p_approve: approve, p_note: note });
    if (err) setError(errorText(err));
    else data.reload();
  }
  async function viewReceipt(path: string) {
    const { data: signed, error: err } = await supabase().storage.from("se_receipts").createSignedUrl(path, 300);
    if (err || !signed) setError(errorText(err));
    else window.open(signed.signedUrl, "_blank", "noopener");
  }

  const tabs = [["summary", t("admin.summary")], ["ledger", t("admin.ledger")], ["expenses", t("admin.expense_review")]] as const;

  return (
    <>
      <PageHeader title={t("admin.finance")} />
      <div className="mb-3 flex flex-wrap items-end gap-2">
        <Field label={t("common.from")}><Input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></Field>
        <Field label={t("common.to")}><Input type="date" value={to} onChange={(e) => setTo(e.target.value)} /></Field>
        <div className="ml-auto flex gap-1 rounded-lg bg-slate-100 p-1">
          {tabs.map(([k, label]) => (
            <button key={k} type="button" onClick={() => setTab(k)} className={`rounded-md px-3 py-1 text-sm ${tab === k ? "bg-white font-medium shadow" : "text-slate-600"}`}>{label}</button>
          ))}
        </div>
      </div>
      <ErrorBanner error={error ?? data.error} />

      {tab === "summary" && (
        <>
          <div className="mb-3 flex flex-wrap items-end gap-2">
            <Field label={t("admin.group_by")}>
              <Select value={groupBy} onChange={(e) => setGroupBy(e.target.value as FinanceGroupBy)}>
                <option value="day">{t("admin.by_day")}</option><option value="month">{t("admin.by_month")}</option><option value="vehicle">{t("admin.by_vehicle")}</option>
              </Select>
            </Field>
            <Button variant="secondary" onClick={exportSummary}>{t("common.export_csv")}</Button>
          </div>
          <Table>
            <thead className="bg-slate-50"><tr>
              <Th>{t("admin.group_by")}</Th><Th className="text-right">{t("admin.order_count")}</Th><Th className="text-right">{t("admin.receivable")}</Th>
              <Th className="text-right">{t("admin.received")}</Th><Th className="text-right">{t("admin.outstanding")}</Th>
              <Th className="text-right">{t("admin.expenses")}</Th><Th className="text-right">{t("admin.net")}</Th>
            </tr></thead>
            <tbody className="divide-y divide-slate-100">
              {rows.length === 0 ? <EmptyRow cols={7} /> : rows.map((r) => (
                <tr key={r.key}>
                  <Td>{keyLabel(r.key)}</Td><Td className="text-right">{r.order_count}</Td>
                  <Td className="text-right">{formatMYR(r.receivable_myr, locale)}</Td><Td className="text-right">{formatMYR(r.received_myr, locale)}</Td>
                  <Td className="text-right">{formatMYR(r.outstanding_myr, locale)}</Td><Td className="text-right">{formatMYR(r.expenses_myr, locale)}</Td>
                  <Td className="text-right font-medium">{formatMYR(r.net_myr, locale)}</Td>
                </tr>
              ))}
              {rows.length > 0 && (
                <tr className="bg-slate-50 font-semibold">
                  <Td>{t("common.total")}</Td><Td className="text-right">{total.order_count}</Td>
                  <Td className="text-right">{formatMYR(total.receivable_myr, locale)}</Td><Td className="text-right">{formatMYR(total.received_myr, locale)}</Td>
                  <Td className="text-right">{formatMYR(total.outstanding_myr, locale)}</Td><Td className="text-right">{formatMYR(total.expenses_myr, locale)}</Td>
                  <Td className="text-right">{formatMYR(total.net_myr, locale)}</Td>
                </tr>
              )}
            </tbody>
          </Table>
        </>
      )}

      {tab === "ledger" && (
        <>
          <div className="mb-3"><Button variant="secondary" onClick={exportLedger}>{t("common.export_csv")}</Button></div>
          <Table>
            <thead className="bg-slate-50"><tr>
              <Th>{t("order.no")}</Th><Th>{t("order.pickup_at")}</Th><Th>{t("common.status")}</Th><Th>{t("order.driver")}</Th>
              <Th className="text-right">{t("order.amount")}</Th><Th className="text-right">{t("order.paid")}</Th><Th>{t("order.payment_status")}</Th><Th />
            </tr></thead>
            <tbody className="divide-y divide-slate-100">
              {(data.data?.orders ?? []).length === 0 ? <EmptyRow cols={8} /> : data.data!.orders.map((o) => (
                <tr key={o.id}>
                  <Td className="font-mono text-xs">{o.order_no}</Td><Td className="whitespace-nowrap">{fmtDateTime(o.pickup_at, locale)}</Td>
                  <Td><Badge tone={STATUS_TONE[o.status]}>{t(`status.${o.status}`)}</Badge></Td>
                  <Td>{o.driver_id ? driverName.get(o.driver_id) ?? "—" : "—"}</Td>
                  <Td className="text-right">{formatMYR(o.amount_myr, locale)}</Td><Td className="text-right">{formatMYR(o.paid_myr, locale)}</Td>
                  <Td><Badge tone={STATUS_TONE[o.payment_status]}>{t(`payment.${o.payment_status}`)}</Badge></Td>
                  <Td>{o.status !== "cancelled" && <Button variant="ghost" onClick={() => recordPayment(o)}>{t("admin.record_payment")}</Button>}</Td>
                </tr>
              ))}
            </tbody>
          </Table>
        </>
      )}

      {tab === "expenses" && (
        <>
          <div className="mb-3"><Button variant="secondary" onClick={exportExpenses}>{t("common.export_csv")}</Button></div>
          <Table>
            <thead className="bg-slate-50"><tr>
              <Th>{t("common.date")}</Th><Th>{t("order.driver")}</Th><Th>{t("driver.expense_type")}</Th>
              <Th className="text-right">{t("driver.expense_amount")}</Th><Th>{t("driver.mileage_km")}</Th><Th>{t("common.note")}</Th>
              <Th>{t("common.status")}</Th><Th>{t("common.actions")}</Th>
            </tr></thead>
            <tbody className="divide-y divide-slate-100">
              {(data.data?.expenses ?? []).length === 0 ? <EmptyRow cols={8} /> : data.data!.expenses.map((e) => (
                <tr key={e.id}>
                  <Td className="whitespace-nowrap">{fmtDateTime(e.incurred_at, locale)}</Td><Td>{driverName.get(e.driver_id) ?? "—"}</Td>
                  <Td>{t(`expense.${e.expense_type}`)}</Td><Td className="text-right">{formatMYR(e.amount_myr, locale)}</Td>
                  <Td>{e.mileage_km ?? "—"}</Td><Td>{e.note ?? ""}{e.review_note && <div className="text-xs text-slate-400">{e.review_note}</div>}</Td>
                  <Td><Badge tone={STATUS_TONE[e.status]}>{t(`expense_status.${e.status}`)}</Badge></Td>
                  <Td className="whitespace-nowrap">
                    {e.receipt_path && <Button variant="ghost" onClick={() => viewReceipt(e.receipt_path!)}>{t("admin.view_receipt")}</Button>}
                    {e.status === "pending" && <>
                      <Button variant="ghost" onClick={() => review(e, true)}>{t("admin.approve")}</Button>
                      <Button variant="ghost" className="!text-rose-600" onClick={() => review(e, false)}>{t("admin.reject")}</Button>
                    </>}
                  </Td>
                </tr>
              ))}
            </tbody>
          </Table>
        </>
      )}
    </>
  );
}
