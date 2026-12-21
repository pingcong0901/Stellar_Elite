"use client";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { LOCALE_LABELS, LOCALES, type Locale, type MessageKey } from "@se/shared";
import { useAuth, type StaffRole } from "@/lib/auth";
import { useI18n } from "@/lib/i18n";
import { supabase } from "@/lib/supabase";
import { Button } from "./ui";

const NAV: { href: string; key: MessageKey; roles: StaffRole[] }[] = [
  { href: "/dashboard/", key: "admin.dashboard", roles: ["admin", "dispatcher", "finance"] },
  { href: "/orders/", key: "admin.orders", roles: ["admin", "dispatcher", "finance"] },
  { href: "/board/", key: "admin.board", roles: ["admin", "dispatcher"] },
  { href: "/drivers/", key: "admin.drivers", roles: ["admin", "dispatcher", "finance"] },
  { href: "/vehicles/", key: "admin.vehicles", roles: ["admin", "dispatcher", "finance"] },
  { href: "/finance/", key: "admin.finance", roles: ["admin", "finance"] },
  { href: "/pricing/", key: "admin.pricing", roles: ["admin", "dispatcher", "finance"] },
  { href: "/users/", key: "admin.users", roles: ["admin"] },
  { href: "/audit/", key: "admin.audit", roles: ["admin"] },
];

export function LocaleSwitch() {
  const { locale, setLocale, t } = useI18n();
  const { role } = useAuth();
  return (
    <select
      aria-label={t("common.language")}
      value={locale}
      onChange={(e) => {
        const l = e.target.value as Locale;
        setLocale(l);
        if (role) supabase().rpc("se_set_my_locale", { p_locale: l }).then(() => undefined);
      }}
      className="rounded-md border-0 bg-transparent py-1 text-sm text-slate-600 ring-1 ring-slate-300"
    >
      {LOCALES.map((l) => (
        <option key={l} value={l}>{LOCALE_LABELS[l]}</option>
      ))}
    </select>
  );
}

/** 已登录后台的页面外壳；roles 为空表示所有后台角色可进 */
export function Shell({ children, roles }: { children: ReactNode; roles?: StaffRole[] }) {
  const { loading, session, role, profile, noAccess, signOut } = useAuth();
  const { t } = useI18n();
  const pathname = usePathname();
  const [menuOpen, setMenuOpen] = useState(false);

  useEffect(() => {
    if (!loading && !session) window.location.replace("/login/");
  }, [loading, session]);

  if (loading || !session) {
    return <div className="flex min-h-screen items-center justify-center text-slate-500">{t("common.loading")}</div>;
  }
  if (noAccess || !role) {
    return (
      <div className="flex min-h-screen flex-col items-center justify-center gap-4 p-6 text-center">
        <p className="max-w-md text-slate-700">{t("auth.no_access")}</p>
        <Button onClick={signOut}>{t("auth.logout")}</Button>
      </div>
    );
  }

  const allowed = !roles || roles.includes(role);
  const nav = NAV.filter((n) => n.roles.includes(role));

  return (
    <div className="min-h-screen bg-slate-50 lg:flex">
      <aside className={`${menuOpen ? "block" : "hidden"} border-b border-slate-200 bg-white lg:block lg:min-h-screen lg:w-56 lg:shrink-0 lg:border-b-0 lg:border-r`}>
        <div className="hidden px-4 py-4 lg:block">
          <div className="text-lg font-bold text-indigo-700">{t("app.name")}</div>
          <div className="text-xs text-slate-500">{t("app.admin")}</div>
        </div>
        <nav className="flex flex-col gap-0.5 px-2 pb-4">
          {nav.map((n) => (
            <Link
              key={n.href}
              href={n.href}
              onClick={() => setMenuOpen(false)}
              className={`rounded-md px-3 py-2 text-sm ${pathname?.startsWith(n.href.slice(0, -1)) ? "bg-indigo-50 font-medium text-indigo-700" : "text-slate-700 hover:bg-slate-100"}`}
            >
              {t(n.key)}
            </Link>
          ))}
        </nav>
      </aside>
      <div className="min-w-0 flex-1">
        <header className="flex items-center justify-between gap-2 border-b border-slate-200 bg-white px-4 py-2">
          <button type="button" className="text-sm font-semibold text-indigo-700 lg:hidden" onClick={() => setMenuOpen((v) => !v)}>
            ☰ {t("app.name")}
          </button>
          <div className="hidden lg:block" />
          <div className="flex items-center gap-3 text-sm">
            <LocaleSwitch />
            <span className="hidden text-slate-600 sm:inline">{profile?.full_name} · {t(`role.${role}`)}</span>
            <Button variant="secondary" onClick={signOut}>{t("auth.logout")}</Button>
          </div>
        </header>
        <main className="mx-auto max-w-7xl p-4 sm:p-6">
          {allowed ? children : <p className="text-slate-600">{t("admin.forbidden")}</p>}
        </main>
      </div>
    </div>
  );
}
