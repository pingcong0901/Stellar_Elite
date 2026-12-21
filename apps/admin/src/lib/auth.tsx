"use client";
import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from "react";
import type { Session } from "@supabase/supabase-js";
import { isLocale, type Profile, type SeRole } from "@se/shared";
import { supabase } from "./supabase";
import { useI18n } from "./i18n";

export type StaffRole = Exclude<SeRole, "driver">;

interface AuthValue {
  loading: boolean;
  session: Session | null;
  profile: Profile | null;
  /** 有会话但不是有效的后台账号（无档案、已停用、或是司机） */
  noAccess: boolean;
  role: StaffRole | null;
  signIn: (email: string, password: string) => Promise<string | null>;
  signOut: () => Promise<void>;
  can: (...roles: StaffRole[]) => boolean;
}

const AuthContext = createContext<AuthValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const { setLocale } = useI18n();
  const [loading, setLoading] = useState(true);
  const [session, setSession] = useState<Session | null>(null);
  const [profile, setProfile] = useState<Profile | null>(null);

  const loadProfile = useCallback(
    async (s: Session | null) => {
      setSession(s);
      if (!s) {
        setProfile(null);
        setLoading(false);
        return;
      }
      const { data } = await supabase().from("se_profiles").select("*").eq("id", s.user.id).maybeSingle();
      setProfile((data as Profile | null) ?? null);
      if (data && isLocale(data.locale)) setLocale(data.locale);
      setLoading(false);
    },
    [setLocale],
  );

  useEffect(() => {
    const sb = supabase();
    sb.auth.getSession().then(({ data }) => loadProfile(data.session));
    const { data: sub } = sb.auth.onAuthStateChange((event, s) => {
      if (event === "SIGNED_IN" || event === "SIGNED_OUT" || event === "USER_UPDATED") {
        setLoading(true);
        loadProfile(s);
      } else {
        setSession(s);
      }
    });
    return () => sub.subscription.unsubscribe();
  }, [loadProfile]);

  const role: StaffRole | null =
    profile && profile.is_active && profile.role !== "driver" ? (profile.role as StaffRole) : null;

  const value: AuthValue = {
    loading,
    session,
    profile,
    noAccess: !!session && !loading && !role,
    role,
    signIn: async (email, password) => {
      const { error } = await supabase().auth.signInWithPassword({ email, password });
      return error ? error.message : null;
    },
    signOut: async () => {
      await supabase().auth.signOut();
    },
    can: (...roles) => !!role && roles.includes(role),
  };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthValue {
  const v = useContext(AuthContext);
  if (!v) throw new Error("useAuth 必须在 AuthProvider 内使用");
  return v;
}
