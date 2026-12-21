import type { Session } from "@supabase/supabase-js";
import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from "react";
import { isLocale, type Driver, type Profile } from "@se/shared";
import { useI18n } from "./i18n";
import { supabase } from "./supabase";

interface AuthValue {
  loading: boolean;
  session: Session | null;
  profile: Profile | null;
  driver: Driver | null;
  /** 已登录但不是有效的司机账号（无档案、非司机、已停用） */
  noAccess: boolean;
  signIn: (email: string, password: string) => Promise<boolean>;
  signOut: () => Promise<void>;
  refreshDriver: () => Promise<void>;
}

const Ctx = createContext<AuthValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const { setLocale } = useI18n();
  const [loading, setLoading] = useState(true);
  const [session, setSession] = useState<Session | null>(null);
  const [profile, setProfile] = useState<Profile | null>(null);
  const [driver, setDriver] = useState<Driver | null>(null);

  const load = useCallback(async (s: Session | null) => {
    setSession(s);
    if (!s) {
      setProfile(null);
      setDriver(null);
      setLoading(false);
      return;
    }
    const [p, d] = await Promise.all([
      supabase.from("se_profiles").select("*").eq("id", s.user.id).maybeSingle(),
      supabase.from("se_drivers").select("*").eq("id", s.user.id).maybeSingle(),
    ]);
    setProfile((p.data as Profile | null) ?? null);
    setDriver((d.data as Driver | null) ?? null);
    if (p.data && isLocale(p.data.locale)) setLocale(p.data.locale);
    setLoading(false);
  }, [setLocale]);

  useEffect(() => {
    supabase.auth.getSession().then(({ data }) => load(data.session));
    const { data: sub } = supabase.auth.onAuthStateChange((event, s) => {
      if (event === "SIGNED_IN" || event === "SIGNED_OUT") {
        setLoading(true);
        load(s);
      } else {
        setSession(s);
      }
    });
    return () => sub.subscription.unsubscribe();
  }, [load]);

  const refreshDriver = useCallback(async () => {
    if (!session) return;
    const { data } = await supabase.from("se_drivers").select("*").eq("id", session.user.id).maybeSingle();
    setDriver((data as Driver | null) ?? null);
  }, [session]);

  const valid = !!profile && profile.role === "driver" && profile.is_active && !!driver && driver.status === "active";

  return (
    <Ctx.Provider
      value={{
        loading,
        session,
        profile,
        driver,
        noAccess: !!session && !loading && !valid,
        signIn: async (email, password) => !(await supabase.auth.signInWithPassword({ email, password })).error,
        signOut: async () => {
          await supabase.auth.signOut();
        },
        refreshDriver,
      }}
    >
      {children}
    </Ctx.Provider>
  );
}

export function useAuth(): AuthValue {
  const v = useContext(Ctx);
  if (!v) throw new Error("useAuth outside AuthProvider");
  return v;
}
