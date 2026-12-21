"use client";
import { useState } from "react";
import type { Profile } from "@se/shared";
import { Shell } from "@/components/Shell";
import { Badge, Button, EmptyRow, ErrorBanner, Field, Input, Modal, PageHeader, Select, Table, Td, Th } from "@/components/ui";
import { useAuth } from "@/lib/auth";
import { useI18n } from "@/lib/i18n";
import { adminUsers, errorText, supabase } from "@/lib/supabase";
import { must, useLoad } from "@/lib/useData";

export default function UsersPage() {
  return (
    <Shell roles={["admin"]}>
      <Users />
    </Shell>
  );
}

function Users() {
  const { t } = useI18n();
  const { profile: me } = useAuth();
  const users = useLoad(async () =>
    must<Profile[]>(await supabase().from("se_profiles").select("*").neq("role", "driver").order("full_name")));
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function run(body: Record<string, unknown>) {
    setError(null);
    try {
      await adminUsers(body);
      users.reload();
    } catch (e) {
      setError(errorText(e));
    }
  }

  return (
    <>
      <PageHeader title={t("admin.users")} actions={<Button onClick={() => setCreating(true)}>{t("admin.new_user")}</Button>} />
      <ErrorBanner error={error ?? users.error} />
      <Table>
        <thead className="bg-slate-50"><tr><Th>{t("admin.full_name")}</Th><Th>{t("auth.email")}</Th><Th>{t("admin.role")}</Th><Th>{t("admin.account_active")}</Th><Th>{t("common.actions")}</Th></tr></thead>
        <tbody className="divide-y divide-slate-100">
          {(users.data ?? []).length === 0 ? <EmptyRow cols={5} /> : users.data!.map((u) => (
            <tr key={u.id}>
              <Td>{u.full_name}</Td><Td>{u.email ?? "—"}</Td><Td>{t(`role.${u.role}`)}</Td>
              <Td><Badge tone={u.is_active ? "green" : "gray"}>{u.is_active ? t("admin.active") : t("admin.inactive")}</Badge></Td>
              <Td className="whitespace-nowrap">
                {u.id !== me?.id && (
                  <>
                    <Button variant="ghost" onClick={() => run({ action: "set_active", user_id: u.id, active: !u.is_active })}>
                      {u.is_active ? t("admin.deactivate") : t("admin.activate")}
                    </Button>
                    <Button variant="ghost" onClick={() => {
                      const pw = window.prompt(t("admin.reset_password"));
                      if (pw) run({ action: "reset_password", user_id: u.id, password: pw });
                    }}>{t("admin.reset_password")}</Button>
                  </>
                )}
              </Td>
            </tr>
          ))}
        </tbody>
      </Table>
      {creating && <CreateUser onClose={() => setCreating(false)} onDone={() => { setCreating(false); users.reload(); }} />}
    </>
  );
}

function CreateUser({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const { t } = useI18n();
  const [f, setF] = useState({ email: "", password: "", full_name: "", phone: "", role: "dispatcher", locale: "zh" });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF((p) => ({ ...p, [k]: e.target.value }));

  async function save() {
    setBusy(true);
    setError(null);
    try {
      await adminUsers({ action: "create", user: { ...f, phone: f.phone || null } });
      onDone();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }
  return (
    <Modal open title={t("admin.new_user")} onClose={onClose}
      footer={<><Button variant="secondary" onClick={onClose}>{t("common.cancel")}</Button><Button disabled={busy} onClick={save}>{t("common.create")}</Button></>}>
      <ErrorBanner error={error} />
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label={`${t("admin.full_name")} *`}><Input value={f.full_name} onChange={set("full_name")} /></Field>
        <Field label={t("admin.phone")}><Input value={f.phone} onChange={set("phone")} /></Field>
        <Field label={`${t("auth.email")} *`}><Input type="email" value={f.email} onChange={set("email")} /></Field>
        <Field label={`${t("auth.password")} *`}><Input value={f.password} onChange={set("password")} autoComplete="new-password" /></Field>
        <Field label={t("admin.role")}>
          <Select value={f.role} onChange={set("role")}>
            {(["admin", "dispatcher", "finance"] as const).map((r) => <option key={r} value={r}>{t(`role.${r}`)}</option>)}
          </Select>
        </Field>
        <Field label={t("common.language")}>
          <Select value={f.locale} onChange={set("locale")}><option value="zh">中文</option><option value="en">English</option><option value="ms">Bahasa Melayu</option></Select>
        </Field>
      </div>
    </Modal>
  );
}
