"use client";
import { useState } from "react";
import { Shell } from "@/components/Shell";
import {
  Badge, Button, EmptyRow, ErrorBanner, ExpiryCell, Field, Input, Modal, PageHeader, Select, STATUS_TONE, Table, Td, Textarea, Th,
} from "@/components/ui";
import { useAuth } from "@/lib/auth";
import { fmtDateTime } from "@/lib/download";
import { useI18n } from "@/lib/i18n";
import { adminUsers, errorText, supabase } from "@/lib/supabase";
import { loadDrivers, loadVehicles, useLoad, type DriverRow } from "@/lib/useData";

export default function DriversPage() {
  return (
    <Shell>
      <Drivers />
    </Shell>
  );
}

function Drivers() {
  const { t, locale } = useI18n();
  const { can } = useAuth();
  const canEdit = can("admin", "dispatcher");
  const drivers = useLoad(loadDrivers);
  const vehicles = useLoad(loadVehicles);
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<DriverRow | null>(null);
  const [error, setError] = useState<string | null>(null);
  const plate = new Map((vehicles.data ?? []).map((v) => [v.id, v.plate_no]));

  async function toggleAccount(d: DriverRow) {
    setError(null);
    try {
      await adminUsers({ action: "set_active", user_id: d.id, active: !d.profile.is_active });
      drivers.reload();
    } catch (e) {
      setError(errorText(e));
    }
  }

  return (
    <>
      <PageHeader title={t("admin.drivers")} actions={canEdit && <Button onClick={() => setCreating(true)}>{t("admin.new_driver")}</Button>} />
      <ErrorBanner error={error ?? drivers.error} />
      <Table>
        <thead className="bg-slate-50">
          <tr>
            <Th>{t("admin.full_name")}</Th><Th>{t("admin.phone")}</Th><Th>{t("admin.account_active")}</Th><Th>{t("common.status")}</Th>
            <Th>{t("admin.license_expiry")}</Th><Th>{t("admin.psv_expiry")}</Th><Th>{t("admin.default_vehicle")}</Th>
            <Th>{t("driver.on_duty")}</Th>{canEdit && <Th>{t("common.actions")}</Th>}
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100">
          {(drivers.data ?? []).length === 0 ? <EmptyRow cols={9} /> : drivers.data!.map((d) => (
            <tr key={d.id}>
              <Td>{d.profile.full_name}<div className="text-xs text-slate-400">{d.profile.email}</div></Td>
              <Td>{d.profile.phone ?? "—"}</Td>
              <Td><Badge tone={d.profile.is_active ? "green" : "gray"}>{d.profile.is_active ? t("admin.active") : t("admin.inactive")}</Badge></Td>
              <Td><Badge tone={STATUS_TONE[d.status]}>{t(`driver_status.${d.status}`)}</Badge></Td>
              <Td><ExpiryCell date={d.license_expiry} /></Td>
              <Td><ExpiryCell date={d.psv_license_expiry} /></Td>
              <Td>{d.default_vehicle_id ? plate.get(d.default_vehicle_id) ?? "—" : "—"}</Td>
              <Td>{d.on_duty ? <Badge tone="green">{t("driver.on_duty")}</Badge> : <span className="text-slate-400">{t("driver.off_duty")}</span>}
                {d.last_located_at && <div className="text-xs text-slate-400">{fmtDateTime(d.last_located_at, locale)}</div>}</Td>
              {canEdit && (
                <Td className="whitespace-nowrap">
                  <Button variant="ghost" onClick={() => setEditing(d)}>{t("common.edit")}</Button>
                  <Button variant="ghost" onClick={() => toggleAccount(d)}>{d.profile.is_active ? t("admin.deactivate") : t("admin.activate")}</Button>
                </Td>
              )}
            </tr>
          ))}
        </tbody>
      </Table>
      {creating && <CreateDriver vehicles={vehicles.data ?? []} onClose={() => setCreating(false)} onDone={() => { setCreating(false); drivers.reload(); }} />}
      {editing && <EditDriver driver={editing} vehicles={vehicles.data ?? []} onClose={() => setEditing(null)} onDone={() => { setEditing(null); drivers.reload(); }} />}
    </>
  );
}

type Vehicles = Awaited<ReturnType<typeof loadVehicles>>;

function CreateDriver({ vehicles, onClose, onDone }: { vehicles: Vehicles; onClose: () => void; onDone: () => void }) {
  const { t } = useI18n();
  const [f, setF] = useState({
    email: "", password: "", full_name: "", phone: "", locale: "zh",
    license_no: "", license_expiry: "", psv_license_no: "", psv_license_expiry: "", default_vehicle_id: "",
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF((p) => ({ ...p, [k]: e.target.value }));

  async function save() {
    setBusy(true);
    setError(null);
    try {
      await adminUsers({
        action: "create",
        user: {
          email: f.email, password: f.password, full_name: f.full_name, phone: f.phone || null, role: "driver", locale: f.locale,
          driver: {
            license_no: f.license_no || null, license_expiry: f.license_expiry || null,
            psv_license_no: f.psv_license_no || null, psv_license_expiry: f.psv_license_expiry || null,
            default_vehicle_id: f.default_vehicle_id || null,
          },
        },
      });
      onDone();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal open title={t("admin.new_driver")} onClose={onClose}
      footer={<><Button variant="secondary" onClick={onClose}>{t("common.cancel")}</Button><Button disabled={busy} onClick={save}>{t("common.create")}</Button></>}>
      <ErrorBanner error={error} />
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label={`${t("admin.full_name")} *`}><Input value={f.full_name} onChange={set("full_name")} /></Field>
        <Field label={t("admin.phone")}><Input value={f.phone} onChange={set("phone")} /></Field>
        <Field label={`${t("auth.email")} *`}><Input type="email" value={f.email} onChange={set("email")} /></Field>
        <Field label={`${t("auth.password")} *`}><Input type="text" value={f.password} onChange={set("password")} autoComplete="new-password" /></Field>
        <Field label={t("common.language")}>
          <Select value={f.locale} onChange={set("locale")}><option value="zh">中文</option><option value="en">English</option><option value="ms">Bahasa Melayu</option></Select>
        </Field>
        <Field label={t("admin.default_vehicle")}>
          <Select value={f.default_vehicle_id} onChange={set("default_vehicle_id")}>
            <option value="">—</option>
            {vehicles.map((v) => <option key={v.id} value={v.id}>{v.plate_no}</option>)}
          </Select>
        </Field>
        <Field label={t("admin.license_no")}><Input value={f.license_no} onChange={set("license_no")} /></Field>
        <Field label={t("admin.license_expiry")}><Input type="date" value={f.license_expiry} onChange={set("license_expiry")} /></Field>
        <Field label={t("admin.psv_no")}><Input value={f.psv_license_no} onChange={set("psv_license_no")} /></Field>
        <Field label={t("admin.psv_expiry")}><Input type="date" value={f.psv_license_expiry} onChange={set("psv_license_expiry")} /></Field>
      </div>
    </Modal>
  );
}

function EditDriver({ driver, vehicles, onClose, onDone }: { driver: DriverRow; vehicles: Vehicles; onClose: () => void; onDone: () => void }) {
  const { t } = useI18n();
  const s = (v: string | null) => v ?? "";
  const [f, setF] = useState({
    status: driver.status, license_no: s(driver.license_no), license_expiry: s(driver.license_expiry),
    psv_license_no: s(driver.psv_license_no), psv_license_expiry: s(driver.psv_license_expiry),
    id_doc_no: s(driver.id_doc_no), default_vehicle_id: s(driver.default_vehicle_id), notes: s(driver.notes),
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF((p) => ({ ...p, [k]: e.target.value }));

  async function save() {
    setBusy(true);
    const n = (v: string) => (v.trim() === "" ? null : v.trim());
    const { error: err } = await supabase().from("se_drivers").update({
      status: f.status, license_no: n(f.license_no), license_expiry: n(f.license_expiry),
      psv_license_no: n(f.psv_license_no), psv_license_expiry: n(f.psv_license_expiry),
      id_doc_no: n(f.id_doc_no), default_vehicle_id: n(f.default_vehicle_id), notes: n(f.notes),
    }).eq("id", driver.id);
    setBusy(false);
    if (err) setError(errorText(err));
    else onDone();
  }

  return (
    <Modal open title={`${t("common.edit")} · ${driver.profile.full_name}`} onClose={onClose}
      footer={<><Button variant="secondary" onClick={onClose}>{t("common.cancel")}</Button><Button disabled={busy} onClick={save}>{t("common.save")}</Button></>}>
      <ErrorBanner error={error} />
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label={t("common.status")}>
          <Select value={f.status} onChange={set("status")}>
            <option value="active">{t("driver_status.active")}</option>
            <option value="suspended">{t("driver_status.suspended")}</option>
          </Select>
        </Field>
        <Field label={t("admin.default_vehicle")}>
          <Select value={f.default_vehicle_id} onChange={set("default_vehicle_id")}>
            <option value="">—</option>
            {vehicles.map((v) => <option key={v.id} value={v.id}>{v.plate_no}</option>)}
          </Select>
        </Field>
        <Field label={t("admin.license_no")}><Input value={f.license_no} onChange={set("license_no")} /></Field>
        <Field label={t("admin.license_expiry")}><Input type="date" value={f.license_expiry} onChange={set("license_expiry")} /></Field>
        <Field label={t("admin.psv_no")}><Input value={f.psv_license_no} onChange={set("psv_license_no")} /></Field>
        <Field label={t("admin.psv_expiry")}><Input type="date" value={f.psv_license_expiry} onChange={set("psv_license_expiry")} /></Field>
        <Field label="ID"><Input value={f.id_doc_no} onChange={set("id_doc_no")} /></Field>
        <Field label={t("common.note")} className="sm:col-span-2"><Textarea value={f.notes} onChange={set("notes")} /></Field>
      </div>
    </Modal>
  );
}
