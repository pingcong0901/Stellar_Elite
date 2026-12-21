"use client";
import { useMemo, useState, type ReactNode } from "react";
import {
  canAssign, canCancel, estimateFare, formatMYR, isTerminal, ORDER_STATUSES, VEHICLE_TYPES,
  type Order, type OrderStatus, type OrderStatusLog, type PricingRule, type VehicleType,
} from "@se/shared";
import { Shell } from "@/components/Shell";
import {
  Badge, Button, EmptyRow, ErrorBanner, Field, Input, Modal, PageHeader, Select, STATUS_TONE, Table, Td, Textarea, Th,
} from "@/components/ui";
import { useAuth } from "@/lib/auth";
import { fmtDateTime, fromLocalInput, toLocalInput } from "@/lib/download";
import { useI18n } from "@/lib/i18n";
import { errorText, supabase } from "@/lib/supabase";
import { loadDrivers, loadVehicles, must, useLoad } from "@/lib/useData";

type OrderForm = {
  customer_name: string; customer_phone: string; customer_whatsapp: string;
  pickup_address: string; pickup_lat: string; pickup_lng: string;
  dropoff_address: string; dropoff_lat: string; dropoff_lng: string;
  pickup_at: string; vehicle_type: VehicleType; passengers: string; luggage: string;
  flight_no: string; notes: string; amount_myr: string; pricing_rule_id: string;
};

const EMPTY_FORM: OrderForm = {
  customer_name: "", customer_phone: "", customer_whatsapp: "",
  pickup_address: "", pickup_lat: "", pickup_lng: "",
  dropoff_address: "", dropoff_lat: "", dropoff_lng: "",
  pickup_at: "", vehicle_type: "mpv", passengers: "1", luggage: "0",
  flight_no: "", notes: "", amount_myr: "0", pricing_rule_id: "",
};

function toForm(o: Order): OrderForm {
  const s = (v: unknown) => (v === null || v === undefined ? "" : String(v));
  return {
    customer_name: o.customer_name, customer_phone: o.customer_phone, customer_whatsapp: s(o.customer_whatsapp),
    pickup_address: o.pickup_address, pickup_lat: s(o.pickup_lat), pickup_lng: s(o.pickup_lng),
    dropoff_address: o.dropoff_address, dropoff_lat: s(o.dropoff_lat), dropoff_lng: s(o.dropoff_lng),
    pickup_at: toLocalInput(o.pickup_at), vehicle_type: o.vehicle_type, passengers: s(o.passengers), luggage: s(o.luggage),
    flight_no: s(o.flight_no), notes: s(o.notes), amount_myr: s(o.amount_myr), pricing_rule_id: s(o.pricing_rule_id),
  };
}

function fromForm(f: OrderForm) {
  const num = (v: string) => (v.trim() === "" ? null : Number(v));
  const str = (v: string) => (v.trim() === "" ? null : v.trim());
  return {
    customer_name: f.customer_name.trim(), customer_phone: f.customer_phone.trim(), customer_whatsapp: str(f.customer_whatsapp),
    pickup_address: f.pickup_address.trim(), pickup_lat: num(f.pickup_lat), pickup_lng: num(f.pickup_lng),
    dropoff_address: f.dropoff_address.trim(), dropoff_lat: num(f.dropoff_lat), dropoff_lng: num(f.dropoff_lng),
    pickup_at: fromLocalInput(f.pickup_at), vehicle_type: f.vehicle_type,
    passengers: Number(f.passengers || 1), luggage: Number(f.luggage || 0),
    flight_no: str(f.flight_no), notes: str(f.notes), amount_myr: Number(f.amount_myr || 0),
    pricing_rule_id: str(f.pricing_rule_id),
  };
}

export default function OrdersPage() {
  return (
    <Shell>
      <Orders />
    </Shell>
  );
}

function Orders() {
  const { t, locale } = useI18n();
  const { can } = useAuth();
  const canEdit = can("admin", "dispatcher");
  const [statusFilter, setStatusFilter] = useState<OrderStatus | "">("");
  const [date, setDate] = useState("");
  const [q, setQ] = useState("");

  const orders = useLoad(async () => {
    let query = supabase().from("se_orders").select("*").order("pickup_at", { ascending: false }).limit(500);
    if (statusFilter) query = query.eq("status", statusFilter);
    if (date) {
      const start = new Date(`${date}T00:00:00+08:00`);
      const end = new Date(start.getTime() + 86_400_000);
      query = query.gte("pickup_at", start.toISOString()).lt("pickup_at", end.toISOString());
    }
    return must<Order[]>(await query);
  }, [statusFilter, date]);
  const drivers = useLoad(loadDrivers);
  const vehicles = useLoad(loadVehicles);
  const rules = useLoad(async () => must<PricingRule[]>(await supabase().from("se_pricing_rules").select("*").eq("is_active", true)));

  const driverName = useMemo(() => new Map((drivers.data ?? []).map((d) => [d.id, d.profile.full_name])), [drivers.data]);
  const plate = useMemo(() => new Map((vehicles.data ?? []).map((v) => [v.id, v.plate_no])), [vehicles.data]);

  const [editing, setEditing] = useState<Order | "new" | null>(null);
  const [detail, setDetail] = useState<Order | null>(null);

  const list = (orders.data ?? []).filter((o) => {
    if (!q.trim()) return true;
    const s = q.trim().toLowerCase();
    return [o.order_no, o.customer_name, o.customer_phone, o.pickup_address, o.dropoff_address, o.flight_no ?? ""]
      .some((v) => v.toLowerCase().includes(s));
  });

  return (
    <>
      <PageHeader
        title={t("admin.orders")}
        actions={
          <>
            <Button variant="secondary" onClick={orders.reload}>{t("common.retry")}</Button>
            {canEdit && <Button onClick={() => setEditing("new")}>{t("order.new")}</Button>}
          </>
        }
      />
      <div className="mb-3 flex flex-wrap gap-2">
        <Select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value as OrderStatus | "")} className="!w-40">
          <option value="">{t("common.all")}</option>
          {ORDER_STATUSES.map((s) => <option key={s} value={s}>{t(`status.${s}`)}</option>)}
        </Select>
        <Input type="date" value={date} onChange={(e) => setDate(e.target.value)} className="!w-44" />
        <Input placeholder={t("common.search")} value={q} onChange={(e) => setQ(e.target.value)} className="!w-60" />
      </div>
      <ErrorBanner error={orders.error ?? drivers.error ?? vehicles.error} />
      <Table>
        <thead className="bg-slate-50">
          <tr>
            <Th>{t("order.no")}</Th><Th>{t("order.pickup_at")}</Th><Th>{t("order.customer")}</Th>
            <Th>{t("order.pickup")} → {t("order.dropoff")}</Th><Th>{t("order.vehicle_type")}</Th>
            <Th>{t("order.driver")}</Th><Th>{t("common.status")}</Th><Th className="text-right">{t("order.amount")}</Th>
            <Th>{t("order.payment_status")}</Th>
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100">
          {orders.loading && !orders.data ? (
            <tr><td colSpan={9} className="p-6 text-center text-slate-400">{t("common.loading")}</td></tr>
          ) : list.length === 0 ? <EmptyRow cols={9} /> : list.map((o) => (
            <tr key={o.id} className="cursor-pointer hover:bg-indigo-50/40" onClick={() => setDetail(o)}>
              <Td className="font-mono text-xs">{o.order_no}</Td>
              <Td className="whitespace-nowrap">{fmtDateTime(o.pickup_at, locale)}</Td>
              <Td>{o.customer_name}<div className="text-xs text-slate-400">{o.customer_phone}</div></Td>
              <Td className="max-w-xs">{o.pickup_address}<div className="text-xs text-slate-400">→ {o.dropoff_address}</div></Td>
              <Td>{t(`vehicle_type.${o.vehicle_type}`)}{o.vehicle_id && <div className="text-xs text-slate-400">{plate.get(o.vehicle_id)}</div>}</Td>
              <Td>{o.driver_id ? driverName.get(o.driver_id) ?? "—" : "—"}</Td>
              <Td><Badge tone={STATUS_TONE[o.status]}>{t(`status.${o.status}`)}</Badge></Td>
              <Td className="whitespace-nowrap text-right">{formatMYR(o.amount_myr, locale)}</Td>
              <Td><Badge tone={STATUS_TONE[o.payment_status]}>{t(`payment.${o.payment_status}`)}</Badge></Td>
            </tr>
          ))}
        </tbody>
      </Table>

      {editing && (
        <OrderEditor
          order={editing === "new" ? null : editing}
          rules={rules.data ?? []}
          onClose={() => setEditing(null)}
          onSaved={() => { setEditing(null); setDetail(null); orders.reload(); }}
        />
      )}
      {detail && (
        <OrderDetail
          order={detail}
          canEdit={canEdit}
          drivers={(drivers.data ?? []).filter((d) => d.status === "active" && d.profile.is_active)}
          vehicles={(vehicles.data ?? []).filter((v) => v.status === "active")}
          driverName={driverName}
          plate={plate}
          onClose={() => setDetail(null)}
          onEdit={() => setEditing(detail)}
          onChanged={(o) => { setDetail(o); orders.reload(); }}
        />
      )}
    </>
  );
}

function OrderEditor({ order, rules, onClose, onSaved }: {
  order: Order | null; rules: PricingRule[]; onClose: () => void; onSaved: () => void;
}) {
  const { t } = useI18n();
  const [f, setF] = useState<OrderForm>(order ? toForm(order) : EMPTY_FORM);
  const [est, setEst] = useState({ km: "", hours: "", airport: false, night: false });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const set = (k: keyof OrderForm) => (e: { target: { value: string } }) => setF((p) => ({ ...p, [k]: e.target.value }));
  const ruleOptions = rules.filter((r) => r.vehicle_type === f.vehicle_type);

  function applyEstimate() {
    const rule = rules.find((r) => r.id === f.pricing_rule_id);
    if (!rule) return;
    const v = estimateFare(rule, { km: Number(est.km || 0), hours: Number(est.hours || 0), airport: est.airport, night: est.night });
    setF((p) => ({ ...p, amount_myr: v.toFixed(2) }));
  }

  async function save() {
    if (!f.customer_name.trim() || !f.customer_phone.trim() || !f.pickup_address.trim() || !f.dropoff_address.trim() || !f.pickup_at) {
      setError(t("common.required"));
      return;
    }
    setBusy(true);
    setError(null);
    const payload = fromForm(f);
    const res = order
      ? await supabase().from("se_orders").update(payload).eq("id", order.id)
      : await supabase().from("se_orders").insert(payload);
    setBusy(false);
    if (res.error) setError(errorText(res.error));
    else onSaved();
  }

  return (
    <Modal
      wide
      open
      title={order ? `${t("order.edit")} · ${order.order_no}` : t("order.new")}
      onClose={onClose}
      footer={<><Button variant="secondary" onClick={onClose}>{t("common.cancel")}</Button><Button disabled={busy} onClick={save}>{t("common.save")}</Button></>}
    >
      <ErrorBanner error={error} />
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label={`${t("order.customer")} *`}><Input value={f.customer_name} onChange={set("customer_name")} /></Field>
        <Field label={`${t("order.customer_phone")} *`}><Input value={f.customer_phone} onChange={set("customer_phone")} placeholder="+60…" /></Field>
        <Field label={t("order.customer_whatsapp")}><Input value={f.customer_whatsapp} onChange={set("customer_whatsapp")} /></Field>
        <Field label={`${t("order.pickup")} *`} className="sm:col-span-3"><Input value={f.pickup_address} onChange={set("pickup_address")} /></Field>
        <Field label={`${t("order.pickup")} · ${t("order.lat")}`}><Input inputMode="decimal" value={f.pickup_lat} onChange={set("pickup_lat")} /></Field>
        <Field label={`${t("order.pickup")} · ${t("order.lng")}`}><Input inputMode="decimal" value={f.pickup_lng} onChange={set("pickup_lng")} /></Field>
        <div />
        <Field label={`${t("order.dropoff")} *`} className="sm:col-span-3"><Input value={f.dropoff_address} onChange={set("dropoff_address")} /></Field>
        <Field label={`${t("order.dropoff")} · ${t("order.lat")}`}><Input inputMode="decimal" value={f.dropoff_lat} onChange={set("dropoff_lat")} /></Field>
        <Field label={`${t("order.dropoff")} · ${t("order.lng")}`}><Input inputMode="decimal" value={f.dropoff_lng} onChange={set("dropoff_lng")} /></Field>
        <div />
        <Field label={`${t("order.pickup_at")} *`}><Input type="datetime-local" value={f.pickup_at} onChange={set("pickup_at")} /></Field>
        <Field label={t("order.vehicle_type")}>
          <Select value={f.vehicle_type} onChange={set("vehicle_type")}>
            {VEHICLE_TYPES.map((v) => <option key={v} value={v}>{t(`vehicle_type.${v}`)}</option>)}
          </Select>
        </Field>
        <Field label={t("order.flight_no")}><Input value={f.flight_no} onChange={set("flight_no")} /></Field>
        <Field label={t("order.passengers")}><Input type="number" min={1} value={f.passengers} onChange={set("passengers")} /></Field>
        <Field label={t("order.luggage")}><Input type="number" min={0} value={f.luggage} onChange={set("luggage")} /></Field>
        <Field label={t("order.amount")}><Input type="number" min={0} step="0.01" value={f.amount_myr} onChange={set("amount_myr")} /></Field>
        <Field label={t("order.notes")} className="sm:col-span-3"><Textarea value={f.notes} onChange={set("notes")} /></Field>
      </div>
      <div className="mt-4 rounded-lg bg-slate-50 p-3">
        <div className="mb-2 text-xs font-semibold text-slate-600">{t("order.estimate")}</div>
        <div className="grid items-end gap-2 sm:grid-cols-6">
          <Field label={t("admin.pricing")} className="sm:col-span-2">
            <Select value={f.pricing_rule_id} onChange={set("pricing_rule_id")}>
              <option value="">—</option>
              {ruleOptions.map((r) => <option key={r.id} value={r.id}>{r.name}</option>)}
            </Select>
          </Field>
          <Field label={t("order.km")}><Input type="number" min={0} value={est.km} onChange={(e) => setEst({ ...est, km: e.target.value })} /></Field>
          <Field label={t("order.hours")}><Input type="number" min={0} value={est.hours} onChange={(e) => setEst({ ...est, hours: e.target.value })} /></Field>
          <div className="flex flex-col gap-1 text-xs text-slate-600">
            <label><input type="checkbox" checked={est.airport} onChange={(e) => setEst({ ...est, airport: e.target.checked })} /> {t("order.airport")}</label>
            <label><input type="checkbox" checked={est.night} onChange={(e) => setEst({ ...est, night: e.target.checked })} /> {t("order.night")}</label>
          </div>
          <Button variant="secondary" disabled={!f.pricing_rule_id} onClick={applyEstimate}>{t("common.confirm")}</Button>
        </div>
      </div>
    </Modal>
  );
}

function OrderDetail({ order, canEdit, drivers, vehicles, driverName, plate, onClose, onEdit, onChanged }: {
  order: Order; canEdit: boolean;
  drivers: Awaited<ReturnType<typeof loadDrivers>>; vehicles: Awaited<ReturnType<typeof loadVehicles>>;
  driverName: Map<string, string>; plate: Map<string, string>;
  onClose: () => void; onEdit: () => void; onChanged: (o: Order) => void;
}) {
  const { t, locale } = useI18n();
  const logs = useLoad(async () =>
    must<OrderStatusLog[]>(await supabase().from("se_order_status_logs").select("*").eq("order_id", order.id).order("changed_at")),
  [order.id, order.status]);
  const [driverId, setDriverId] = useState(order.driver_id ?? "");
  const [vehicleId, setVehicleId] = useState(order.vehicle_id ?? "");
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function call(fn: string, args: Record<string, unknown>) {
    setBusy(true);
    setError(null);
    const { data, error: err } = await supabase().rpc(fn, args);
    setBusy(false);
    if (err) setError(errorText(err));
    else { setReason(""); onChanged(data as Order); }
  }

  const row = (label: string, value: ReactNode) => (
    <div className="grid grid-cols-3 gap-2 py-1 text-sm"><div className="text-slate-500">{label}</div><div className="col-span-2 text-slate-800">{value || "—"}</div></div>
  );

  return (
    <Modal wide open title={`${order.order_no}`} onClose={onClose}
      footer={canEdit && !isTerminal(order.status) ? <Button variant="secondary" onClick={onEdit}>{t("common.edit")}</Button> : undefined}>
      <ErrorBanner error={error} />
      <div className="grid gap-6 md:grid-cols-2">
        <div>
          {row(t("common.status"), <Badge tone={STATUS_TONE[order.status]}>{t(`status.${order.status}`)}</Badge>)}
          {row(t("order.pickup_at"), fmtDateTime(order.pickup_at, locale))}
          {row(t("order.customer"), `${order.customer_name} · ${order.customer_phone}`)}
          {row(t("order.customer_whatsapp"), order.customer_whatsapp)}
          {row(t("order.pickup"), order.pickup_address)}
          {row(t("order.dropoff"), order.dropoff_address)}
          {row(t("order.vehicle_type"), t(`vehicle_type.${order.vehicle_type}`))}
          {row(`${t("order.passengers")} / ${t("order.luggage")}`, `${order.passengers} / ${order.luggage}`)}
          {row(t("order.flight_no"), order.flight_no)}
          {row(t("order.notes"), order.notes)}
          {row(t("order.driver"), order.driver_id ? driverName.get(order.driver_id) : null)}
          {row(t("order.vehicle"), order.vehicle_id ? plate.get(order.vehicle_id) : null)}
          {row(t("order.amount"), formatMYR(order.amount_myr, locale))}
          {row(t("order.paid"), `${formatMYR(order.paid_myr, locale)} · ${t(`payment.${order.payment_status}`)}`)}
          {order.cancel_reason && row(t("order.cancel_reason"), order.cancel_reason)}
        </div>
        <div>
          <h3 className="mb-2 text-sm font-semibold text-slate-700">{t("order.timeline")}</h3>
          <ol className="relative ml-2 border-l border-slate-200">
            {(logs.data ?? []).map((l) => (
              <li key={l.id} className="mb-3 ml-4">
                <span className="absolute -left-1.5 mt-1.5 h-3 w-3 rounded-full bg-indigo-400 ring-2 ring-white" />
                <div className="text-sm font-medium text-slate-800">{t(`status.${l.to_status}`)}</div>
                <div className="text-xs text-slate-500">
                  {fmtDateTime(l.changed_at, locale)}
                  {l.lat != null && l.lng != null && <> · <a className="text-indigo-600 underline" target="_blank" rel="noreferrer" href={`https://www.google.com/maps?q=${l.lat},${l.lng}`}>{l.lat.toFixed(4)},{l.lng.toFixed(4)}</a></>}
                </div>
                {l.note && <div className="text-xs text-slate-600">{l.note}</div>}
              </li>
            ))}
          </ol>
        </div>
      </div>

      {canEdit && (canAssign(order.status) || canCancel(order.status)) && (
        <div className="mt-4 space-y-3 rounded-lg bg-slate-50 p-3">
          {canAssign(order.status) && (
            <div className="grid items-end gap-2 sm:grid-cols-4">
              <Field label={t("order.select_driver")}>
                <Select value={driverId} onChange={(e) => setDriverId(e.target.value)}>
                  <option value="">—</option>
                  {drivers.map((d) => <option key={d.id} value={d.id}>{d.profile.full_name}{d.on_duty ? ` · ${t("driver.on_duty")}` : ""}</option>)}
                </Select>
              </Field>
              <Field label={t("order.select_vehicle")}>
                <Select value={vehicleId} onChange={(e) => setVehicleId(e.target.value)}>
                  <option value="">—</option>
                  {vehicles.map((v) => <option key={v.id} value={v.id}>{v.plate_no} · {t(`vehicle_type.${v.vehicle_type}`)}</option>)}
                </Select>
              </Field>
              <Field label={t("order.assign_reason")}><Input value={reason} onChange={(e) => setReason(e.target.value)} /></Field>
              <Button disabled={busy || !driverId} onClick={() => call("se_assign_order", {
                p_order_id: order.id, p_driver_id: driverId, p_vehicle_id: vehicleId || null, p_reason: reason || null,
              })}>{order.status === "assigned" ? t("order.reassign") : t("order.assign")}</Button>
            </div>
          )}
          <div className="flex flex-wrap gap-2">
            {order.status === "assigned" && (
              <Button variant="secondary" disabled={busy} onClick={() => call("se_unassign_order", { p_order_id: order.id, p_reason: reason || null })}>
                {t("order.unassign")}
              </Button>
            )}
            {canCancel(order.status) && (
              <Button variant="danger" disabled={busy} onClick={() => {
                const r = window.prompt(t("order.cancel_reason"));
                if (r && r.trim()) call("se_cancel_order", { p_order_id: order.id, p_reason: r.trim() });
              }}>{t("order.cancel")}</Button>
            )}
          </div>
        </div>
      )}
    </Modal>
  );
}
