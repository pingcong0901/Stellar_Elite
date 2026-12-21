"use client";
import { useState } from "react";
import { VEHICLE_TYPES, type Vehicle, type VehicleStatus, type VehicleType } from "@se/shared";
import { Shell } from "@/components/Shell";
import { Badge, Button, EmptyRow, ErrorBanner, ExpiryCell, Field, Input, Modal, PageHeader, Select, STATUS_TONE, Table, Td, Textarea, Th } from "@/components/ui";
import { useAuth } from "@/lib/auth";
import { useI18n } from "@/lib/i18n";
import { errorText, supabase } from "@/lib/supabase";
import { loadVehicles, useLoad } from "@/lib/useData";

export default function VehiclesPage() {
  return (
    <Shell>
      <Vehicles />
    </Shell>
  );
}

function Vehicles() {
  const { t } = useI18n();
  const { can } = useAuth();
  const canEdit = can("admin", "dispatcher");
  const vehicles = useLoad(loadVehicles);
  const [editing, setEditing] = useState<Vehicle | "new" | null>(null);

  return (
    <>
      <PageHeader title={t("admin.vehicles")} actions={canEdit && <Button onClick={() => setEditing("new")}>{t("common.create")}</Button>} />
      <ErrorBanner error={vehicles.error} />
      <Table>
        <thead className="bg-slate-50">
          <tr>
            <Th>{t("admin.plate_no")}</Th><Th>{t("admin.model")}</Th><Th>{t("order.vehicle_type")}</Th><Th>{t("admin.seats")}</Th>
            <Th>{t("common.status")}</Th><Th>{t("admin.insurance_expiry")}</Th><Th>{t("admin.inspection_expiry")}</Th>
            <Th>{t("admin.road_tax_expiry")}</Th>{canEdit && <Th>{t("common.actions")}</Th>}
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100">
          {(vehicles.data ?? []).length === 0 ? <EmptyRow cols={9} /> : vehicles.data!.map((v) => (
            <tr key={v.id}>
              <Td className="font-medium">{v.plate_no}</Td>
              <Td>{v.model}{v.color && <span className="text-slate-400"> · {v.color}</span>}</Td>
              <Td>{t(`vehicle_type.${v.vehicle_type}`)}</Td>
              <Td>{v.seats}</Td>
              <Td><Badge tone={STATUS_TONE[v.status]}>{t(`vehicle_status.${v.status}`)}</Badge></Td>
              <Td><ExpiryCell date={v.insurance_expiry} /></Td>
              <Td><ExpiryCell date={v.inspection_expiry} /></Td>
              <Td><ExpiryCell date={v.road_tax_expiry} /></Td>
              {canEdit && <Td><Button variant="ghost" onClick={() => setEditing(v)}>{t("common.edit")}</Button></Td>}
            </tr>
          ))}
        </tbody>
      </Table>
      {editing && <VehicleEditor vehicle={editing === "new" ? null : editing} onClose={() => setEditing(null)} onDone={() => { setEditing(null); vehicles.reload(); }} />}
    </>
  );
}

function VehicleEditor({ vehicle, onClose, onDone }: { vehicle: Vehicle | null; onClose: () => void; onDone: () => void }) {
  const { t } = useI18n();
  const s = (v: string | number | null | undefined) => (v === null || v === undefined ? "" : String(v));
  const [f, setF] = useState({
    plate_no: s(vehicle?.plate_no), model: s(vehicle?.model), vehicle_type: (vehicle?.vehicle_type ?? "mpv") as VehicleType,
    seats: s(vehicle?.seats ?? 7), color: s(vehicle?.color), status: (vehicle?.status ?? "active") as VehicleStatus,
    insurance_expiry: s(vehicle?.insurance_expiry), inspection_expiry: s(vehicle?.inspection_expiry),
    road_tax_expiry: s(vehicle?.road_tax_expiry), notes: s(vehicle?.notes),
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF((p) => ({ ...p, [k]: e.target.value }));

  async function save() {
    if (!f.plate_no.trim() || !f.model.trim()) { setError(t("common.required")); return; }
    setBusy(true);
    const n = (v: string) => (v.trim() === "" ? null : v.trim());
    const payload = {
      plate_no: f.plate_no.trim().toUpperCase(), model: f.model.trim(), vehicle_type: f.vehicle_type, seats: Number(f.seats || 1),
      color: n(f.color), status: f.status, insurance_expiry: n(f.insurance_expiry), inspection_expiry: n(f.inspection_expiry),
      road_tax_expiry: n(f.road_tax_expiry), notes: n(f.notes),
    };
    const res = vehicle
      ? await supabase().from("se_vehicles").update(payload).eq("id", vehicle.id)
      : await supabase().from("se_vehicles").insert(payload);
    setBusy(false);
    if (res.error) setError(errorText(res.error));
    else onDone();
  }

  return (
    <Modal open title={vehicle ? `${t("common.edit")} · ${vehicle.plate_no}` : t("admin.vehicles")} onClose={onClose}
      footer={<><Button variant="secondary" onClick={onClose}>{t("common.cancel")}</Button><Button disabled={busy} onClick={save}>{t("common.save")}</Button></>}>
      <ErrorBanner error={error} />
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label={`${t("admin.plate_no")} *`}><Input value={f.plate_no} onChange={set("plate_no")} /></Field>
        <Field label={`${t("admin.model")} *`}><Input value={f.model} onChange={set("model")} /></Field>
        <Field label={t("order.vehicle_type")}>
          <Select value={f.vehicle_type} onChange={set("vehicle_type")}>{VEHICLE_TYPES.map((v) => <option key={v} value={v}>{t(`vehicle_type.${v}`)}</option>)}</Select>
        </Field>
        <Field label={t("admin.seats")}><Input type="number" min={1} value={f.seats} onChange={set("seats")} /></Field>
        <Field label={t("admin.color")}><Input value={f.color} onChange={set("color")} /></Field>
        <Field label={t("common.status")}>
          <Select value={f.status} onChange={set("status")}>
            {(["active", "maintenance", "inactive"] as const).map((v) => <option key={v} value={v}>{t(`vehicle_status.${v}`)}</option>)}
          </Select>
        </Field>
        <Field label={t("admin.insurance_expiry")}><Input type="date" value={f.insurance_expiry} onChange={set("insurance_expiry")} /></Field>
        <Field label={t("admin.inspection_expiry")}><Input type="date" value={f.inspection_expiry} onChange={set("inspection_expiry")} /></Field>
        <Field label={t("admin.road_tax_expiry")}><Input type="date" value={f.road_tax_expiry} onChange={set("road_tax_expiry")} /></Field>
        <Field label={t("common.note")} className="sm:col-span-2"><Textarea value={f.notes} onChange={set("notes")} /></Field>
      </div>
    </Modal>
  );
}
