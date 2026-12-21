"use client";
import { useEffect, useState, type FormEvent } from "react";
import { LocaleSwitch } from "@/components/Shell";
import { Button, Field, Input } from "@/components/ui";
import { useAuth } from "@/lib/auth";
import { useI18n } from "@/lib/i18n";

export default function LoginPage() {
  const { t } = useI18n();
  const { session, role, loading, signIn, signOut, noAccess } = useAuth();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!loading && session && role) window.location.replace("/dashboard/");
  }, [loading, session, role]);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const err = await signIn(email.trim(), password);
    if (err) setError(t("auth.failed"));
    setBusy(false);
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-gradient-to-br from-indigo-50 to-slate-100 p-4">
      <form onSubmit={submit} className="w-full max-w-sm space-y-4 rounded-2xl bg-white p-6 shadow-lg ring-1 ring-slate-200">
        <div className="flex items-start justify-between">
          <div>
            <div className="text-xl font-bold text-indigo-700">{t("app.name")}</div>
            <div className="text-sm text-slate-500">{t("app.admin")}</div>
          </div>
          <LocaleSwitch />
        </div>
        <p className="text-xs text-slate-500">{t("auth.login_hint")}</p>
        {noAccess && (
          <div className="space-y-2 rounded-md bg-amber-50 p-3 text-sm text-amber-800">
            <p>{t("auth.no_access")}</p>
            <Button variant="secondary" onClick={signOut}>{t("auth.logout")}</Button>
          </div>
        )}
        {error && <div className="rounded-md bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}
        <Field label={t("auth.email")}>
          <Input type="email" autoComplete="username" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label={t("auth.password")}>
          <Input type="password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} />
        </Field>
        <Button type="submit" className="w-full" disabled={busy}>{busy ? t("common.loading") : t("auth.login")}</Button>
      </form>
    </div>
  );
}
