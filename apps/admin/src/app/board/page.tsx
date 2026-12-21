"use client";
import { useEffect, useMemo, useState } from "react";
import { businessDay, isActiveTrip, type DriverSchedule, type Order } from "@se/shared";
import { Shell } from "@/components/Shell";
import { Badge, Button, Card, EmptyRow, ErrorBanner, Field, Input, PageHeader, Select, STATUS_TONE, Table, Td, Th } from "@/components/ui";
import { fmtDateTime } from "@/lib/download";
import { useI18n } from "@/lib/i18n";
import { errorText, supabase } from "@/lib/supabase";
import { loadDrivers, must, useLoad } from "@/lib/useData";

export default function BoardPage() {
  return (
    <Shell roles={["admin", "dispatcher"]}>
      <Board />
    </Shell>
  );
}

function Board() {
  const { t, locale } = useI18n();
  const [day, setDay] = useState(businessDay(new Date().toISOString()));
  const drivers = useLoad(loadDrivers);
  const trips = useLoad(async () =>
    must<Order[]>(await supabase().from("se_orders").select("*").in("status", ["assigned", "en_route", "arrived", "in_progress"])));
  const schedules = useLoad(async () =>
    must<DriverSchedule[]>(await supabase().from("se_driver_schedules").select("*").eq("work_date", day).order("start_time")), [day]);

  // 在岗看板每 30 秒刷新
  useEffect(() => {
    const id = setInterval(() => { drivers.reload(); trips.reload(); }, 30_000);
    return () => clearInterval(id);
  }, [drivers.reload, trips.reload]);

  const tripByDriver = useMemo(() => {
    const m = new Map<string, Order[]>();
    for (const o of trips.data ?? []) if (o.driver_id) m.set(o.driver_id, [...(m.get(o.driver_id) ?? []), o]);
    return m;
  }, [trips.data]);
  const name = new Map((drivers.data ?? []).map((d) => [d.id, d.profile.full_name]));
  const activeDrivers = (drivers.data ?? []).filter((d) => d.status === "active" && d.profile.is_active);

  const [form, setForm] = useState({ driver_id: "", start_time: "08:00", end_time: "18:00", note: "" });
  const [error, setError] = useState<string | null>(null);

  async function addSchedule() {
    setError(null);
    const { error: err } = await supabase().from("se_driver_schedules").insert({ ...form, note: form.note || null, work_date: day });
    if (err) setError(errorText(err));
    else { setForm({ ...form, note: "" }); schedules.reload(); }
  }
  async function removeSchedule(id: string) {
    const { error: err } = await supabase().from("se_driver_schedules").delete().eq("id", id);
    if (err) setError(errorText(err));
    else schedules.reload();
  }

  return (
    <>
      <PageHeader title={t("admin.board")} actions={<Button variant="secondary" onClick={() => { drivers.reload(); trips.reload(); }}>{t("common.retry")}</Button>} />
      <ErrorBanner error={error ?? drivers.error ?? trips.error ?? schedules.error} />
      <h2 className="mb-2 text-sm font-semibold text-slate-700">{t("admin.on_duty_drivers")}</h2>
      <div className="mb-8 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {activeDrivers.map((d) => {
          const current = tripByDriver.get(d.id) ?? [];
          const live = current.find((o) => isActiveTrip(o.status));
          return (
            <Card key={d.id} className={d.on_duty ? "ring-emerald-300" : "opacity-70"}>
              <div className="flex items-center justify-between">
                <div className="font-medium text-slate-900">{d.profile.full_name}</div>
                {d.on_duty ? <Badge tone="green">{t("driver.on_duty")}</Badge> : <Badge>{t("driver.off_duty")}</Badge>}
              </div>
              <div className="mt-1 text-xs text-slate-500">
                {d.on_duty_since && <>{fmtDateTime(d.on_duty_since, locale)} · </>}
                {d.last_lat != null && d.last_lng != null ? (
                  <a className="text-indigo-600 underline" target="_blank" rel="noreferrer" href={`https://www.google.com/maps?q=${d.last_lat},${d.last_lng}`}>
                    {t("admin.last_location")} {fmtDateTime(d.last_located_at, locale)}
                  </a>
                ) : null}
              </div>
              <div className="mt-2 space-y-1">
                {current.map((o) => (
                  <div key={o.id} className="flex items-center justify-between text-xs">
                    <span className="truncate">{o.order_no} · {fmtDateTime(o.pickup_at, locale)}</span>
                    <Badge tone={STATUS_TONE[o.status]}>{t(`status.${o.status}`)}</Badge>
                  </div>
                ))}
                {live && <div className="text-xs text-slate-500">{live.pickup_address} → {live.dropoff_address}</div>}
              </div>
            </Card>
          );
        })}
      </div>

      <div className="mb-2 flex flex-wrap items-end justify-between gap-2">
        <h2 className="text-sm font-semibold text-slate-700">{t("admin.schedule")}</h2>
        <Input type="date" value={day} onChange={(e) => setDay(e.target.value)} className="!w-44" />
      </div>
      <Card className="mb-3">
        <div className="grid items-end gap-2 sm:grid-cols-5">
          <Field label={t("order.driver")}>
            <Select value={form.driver_id} onChange={(e) => setForm({ ...form, driver_id: e.target.value })}>
              <option value="">—</option>
              {activeDrivers.map((d) => <option key={d.id} value={d.id}>{d.profile.full_name}</option>)}
            </Select>
          </Field>
          <Field label={t("admin.start_time")}><Input type="time" value={form.start_time} onChange={(e) => setForm({ ...form, start_time: e.target.value })} /></Field>
          <Field label={t("admin.end_time")}><Input type="time" value={form.end_time} onChange={(e) => setForm({ ...form, end_time: e.target.value })} /></Field>
          <Field label={t("common.note")}><Input value={form.note} onChange={(e) => setForm({ ...form, note: e.target.value })} /></Field>
          <Button disabled={!form.driver_id} onClick={addSchedule}>{t("admin.add_schedule")}</Button>
        </div>
      </Card>
      <Table>
        <thead className="bg-slate-50"><tr><Th>{t("order.driver")}</Th><Th>{t("admin.start_time")}</Th><Th>{t("admin.end_time")}</Th><Th>{t("common.note")}</Th><Th /></tr></thead>
        <tbody className="divide-y divide-slate-100">
          {(schedules.data ?? []).length === 0 ? <EmptyRow cols={5} /> : schedules.data!.map((s) => (
            <tr key={s.id}>
              <Td>{name.get(s.driver_id) ?? "—"}</Td><Td>{s.start_time.slice(0, 5)}</Td><Td>{s.end_time.slice(0, 5)}</Td><Td>{s.note ?? ""}</Td>
              <Td><Button variant="ghost" onClick={() => removeSchedule(s.id)}>×</Button></Td>
            </tr>
          ))}
        </tbody>
      </Table>
    </>
  );
}
