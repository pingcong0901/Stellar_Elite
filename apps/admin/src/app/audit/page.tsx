"use client";
import { useState } from "react";
import { Shell } from "@/components/Shell";
import { EmptyRow, ErrorBanner, Input, PageHeader, Table, Td, Th } from "@/components/ui";
import { fmtDateTime } from "@/lib/download";
import { useI18n } from "@/lib/i18n";
import { supabase } from "@/lib/supabase";
import { must, useLoad } from "@/lib/useData";

interface AuditRow {
  id: number; actor_id: string | null; action: string; table_name: string; record_id: string | null;
  old_data: Record<string, unknown> | null; new_data: Record<string, unknown> | null; created_at: string;
}

export default function AuditPage() {
  return (
    <Shell roles={["admin"]}>
      <Audit />
    </Shell>
  );
}

/** 只显示变化了的字段 */
function diff(a: Record<string, unknown> | null, b: Record<string, unknown> | null): string {
  if (!a) return b ? Object.keys(b).length + " fields" : "";
  if (!b) return "";
  return Object.keys(b)
    .filter((k) => k !== "updated_at" && JSON.stringify(a[k]) !== JSON.stringify(b[k]))
    .map((k) => `${k}: ${JSON.stringify(a[k])} → ${JSON.stringify(b[k])}`)
    .join("; ");
}

function Audit() {
  const { t, locale } = useI18n();
  const [table, setTable] = useState("");
  const logs = useLoad(async () => {
    let q = supabase().from("se_audit_logs").select("*").order("created_at", { ascending: false }).limit(300);
    if (table.trim()) q = q.eq("table_name", table.trim());
    return must<AuditRow[]>(await q);
  }, [table]);
  const names = useLoad(async () => must<{ id: string; full_name: string }[]>(await supabase().from("se_profiles").select("id,full_name")));
  const name = new Map((names.data ?? []).map((p) => [p.id, p.full_name]));

  return (
    <>
      <PageHeader title={t("admin.audit")} />
      <div className="mb-3"><Input placeholder="se_orders" value={table} onChange={(e) => setTable(e.target.value)} className="!w-60" /></div>
      <ErrorBanner error={logs.error} />
      <Table>
        <thead className="bg-slate-50"><tr><Th>{t("admin.audit_time")}</Th><Th>{t("admin.audit_actor")}</Th><Th>{t("admin.audit_action")}</Th><Th>{t("admin.audit_table")}</Th><Th>ID</Th><Th /></tr></thead>
        <tbody className="divide-y divide-slate-100">
          {(logs.data ?? []).length === 0 ? <EmptyRow cols={6} /> : logs.data!.map((l) => (
            <tr key={l.id}>
              <Td className="whitespace-nowrap">{fmtDateTime(l.created_at, locale)}</Td>
              <Td>{l.actor_id ? name.get(l.actor_id) ?? l.actor_id.slice(0, 8) : "system"}</Td>
              <Td>{l.action}</Td><Td>{l.table_name}</Td><Td className="font-mono text-xs">{l.record_id?.slice(0, 8)}</Td>
              <Td className="max-w-md break-words text-xs text-slate-500">{diff(l.old_data, l.new_data)}</Td>
            </tr>
          ))}
        </tbody>
      </Table>
    </>
  );
}
