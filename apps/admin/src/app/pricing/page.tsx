"use client";
import { useState } from "react";
import { formatMYR, VEHICLE_TYPES, type PricingRule, type VehicleType } from "@se/shared";
import { Shell } from "@/components/Shell";
import { Badge, Button, EmptyRow, ErrorBanner, Field, Input, Modal, PageHeader, Select, Table, Td, Th } from "@/components/ui";
import { useAuth } from "@/lib/auth";
import { useI18n } from "@/lib/i18n";
import { errorText, supabase } from "@/lib/supabase";
import { must, useLoad } from "@/lib/useData";

export default function PricingPage() {
  return (
    <Shell>
      <Pricing />
    </Shell>
  );
}

function Pricing() {
  const { t, locale } = useI18n();
  const { can } = useAuth();
  const canEdit = can("admin");
  const rules = useLoad(async () => must<PricingRule[]>(await supabase().from("se_pricing_rules").select("*").order("vehicle_type").order("name")));
  const [editing, setEditing] = useState<PricingRule | "new" | null>(null);

  return (
    <>
      <PageHeader title={t("admin.pricing")} actions={canEdit && <Button onClick={() => setEditing("new")}>{t("common.create")}</Button>} />
      <ErrorBanner error={rules.error} />
      <Table>
        <thead className="bg-slate-50"><tr>
          <Th>{t("admin.rule_name")}</Th><Th>{t("order.vehicle_type")}</Th><Th className="text-right">{t("admin.base_fare")}</Th>
          <Th className="text-right">{t("admin.per_km")}</Th><Th className="text-right">{t("admin.per_hour")}</Th>
          <Th className="text-right">{t("admin.airport_surcharge")}</Th><Th className="text-right">{t("admin.night_pct")}</Th>
          <Th className="text-right">{t("admin.min_fare")}</Th><Th>{t("common.status")}</Th>{canEdit && <Th />}
        </tr></thead>
        <tbody className="divide-y divide-slate-100">
          {(rules.data ?? []).length === 0 ? <EmptyRow cols={10} /> : rules.data!.map((r) => (
            <tr key={r.id}>
              <Td>{r.name}</Td><Td>{t(`vehicle_type.${r.vehicle_type}`)}</Td>
              <Td className="text-right">{formatMYR(r.base_fare_myr, locale)}</Td><Td className="text-right">{formatMYR(r.per_km_myr, locale)}</Td>
              <Td className="text-right">{formatMYR(r.per_hour_myr, locale)}</Td><Td className="text-right">{formatMYR(r.airport_surcharge_myr, locale)}</Td>
              <Td className="text-right">{Number(r.night_surcharge_pct)}%</Td><Td className="text-right">{formatMYR(r.min_fare_myr, locale)}</Td>
              <Td><Badge tone={r.is_active ? "green" : "gray"}>{r.is_active ? t("admin.active") : t("admin.inactive")}</Badge></Td>
              {canEdit && <Td><Button variant="ghost" onClick={() => setEditing(r)}>{t("common.edit")}</Button></Td>}
            </tr>
          ))}
        </tbody>
      </Table>
      {editing && <RuleEditor rule={editing === "new" ? null : editing} onClose={() => setEditing(null)} onDone={() => { setEditing(null); rules.reload(); }} />}
    </>
  );
}

function RuleEditor({ rule, onClose, onDone }: { rule: PricingRule | null; onClose: () => void; onDone: () => void }) {
  const { t } = useI18n();
  const s = (v: unknown) => (v === null || v === undefined ? "" : String(v));
  const [f, setF] = useState({
    name: s(rule?.name), vehicle_type: (rule?.vehicle_type ?? "mpv") as VehicleType,
    base_fare_myr: s(rule?.base_fare_myr ?? 0), per_km_myr: s(rule?.per_km_myr ?? 0), per_hour_myr: s(rule?.per_hour_myr ?? 0),
    airport_surcharge_myr: s(rule?.airport_surcharge_myr ?? 0), night_surcharge_pct: s(rule?.night_surcharge_pct ?? 0),
    min_fare_myr: s(rule?.min_fare_myr ?? 0), is_active: rule?.is_active ?? true,
    valid_from: s(rule?.valid_from), valid_to: s(rule?.valid_to),
  });
  const [error, setError] = useState<string | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF((p) => ({ ...p, [k]: e.target.value }));

  async function save() {
    if (!f.name.trim()) { setError(t("common.required")); return; }
    const payload = {
      name: f.name.trim(), vehicle_type: f.vehicle_type,
      base_fare_myr: Number(f.base_fare_myr || 0), per_km_myr: Number(f.per_km_myr || 0), per_hour_myr: Number(f.per_hour_myr || 0),
      airport_surcharge_myr: Number(f.airport_surcharge_myr || 0), night_surcharge_pct: Number(f.night_surcharge_pct || 0),
      min_fare_myr: Number(f.min_fare_myr || 0), is_active: f.is_active,
      valid_from: f.valid_from || null, valid_to: f.valid_to || null,
    };
    const res = rule
      ? await supabase().from("se_pricing_rules").update(payload).eq("id", rule.id)
      : await supabase().from("se_pricing_rules").insert(payload);
    if (res.error) setError(errorText(res.error));
    else onDone();
  }

  const num = (k: keyof typeof f, label: string) => (
    <Field label={label}><Input type="number" min={0} step="0.01" value={f[k] as string} onChange={set(k)} /></Field>
  );
  return (
    <Modal open title={t("admin.pricing")} onClose={onClose}
      footer={<><Button variant="secondary" onClick={onClose}>{t("common.cancel")}</Button><Button onClick={save}>{t("common.save")}</Button></>}>
      <ErrorBanner error={error} />
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label={`${t("admin.rule_name")} *`}><Input value={f.name} onChange={set("name")} /></Field>
        <Field label={t("order.vehicle_type")}>
          <Select value={f.vehicle_type} onChange={set("vehicle_type")}>{VEHICLE_TYPES.map((v) => <option key={v} value={v}>{t(`vehicle_type.${v}`)}</option>)}</Select>
        </Field>
        {num("base_fare_myr", t("admin.base_fare"))}{num("per_km_myr", t("admin.per_km"))}
        {num("per_hour_myr", t("admin.per_hour"))}{num("airport_surcharge_myr", t("admin.airport_surcharge"))}
        {num("night_surcharge_pct", t("admin.night_pct"))}{num("min_fare_myr", t("admin.min_fare"))}
        <Field label={t("common.from")}><Input type="date" value={f.valid_from} onChange={set("valid_from")} /></Field>
        <Field label={t("common.to")}><Input type="date" value={f.valid_to} onChange={set("valid_to")} /></Field>
        <label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={f.is_active} onChange={(e) => setF({ ...f, is_active: e.target.checked })} /> {t("admin.active")}</label>
      </div>
    </Modal>
  );
}
