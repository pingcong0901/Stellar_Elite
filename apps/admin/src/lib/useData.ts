"use client";
import { useCallback, useEffect, useState } from "react";
import type { Driver, Profile, Vehicle } from "@se/shared";
import { errorText, supabase } from "./supabase";

/** 通用加载：返回 data / error / reload */
export function useLoad<T>(loader: () => Promise<T>, deps: unknown[] = []) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const fn = useCallback(loader, deps);
  const reload = useCallback(async () => {
    setLoading(true);
    try {
      setData(await fn());
      setError(null);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setLoading(false);
    }
  }, [fn]);
  useEffect(() => {
    reload();
  }, [reload]);
  return { data, error, loading, reload, setError };
}

/** Supabase 查询结果：有错就抛 */
export function must<T>(res: { data: T | null; error: unknown }): T {
  if (res.error) throw res.error;
  return (res.data ?? ([] as unknown)) as T;
}

export type DriverRow = Driver & { profile: Profile };

/** 司机档案 + 登录账号资料 */
export async function loadDrivers(): Promise<DriverRow[]> {
  const sb = supabase();
  const [drivers, profiles] = await Promise.all([
    sb.from("se_drivers").select("*"),
    sb.from("se_profiles").select("*").eq("role", "driver"),
  ]);
  const byId = new Map(must<Profile[]>(profiles).map((p) => [p.id, p]));
  return must<Driver[]>(drivers)
    .filter((d) => byId.has(d.id))
    .map((d) => ({ ...d, profile: byId.get(d.id)! }))
    .sort((a, b) => a.profile.full_name.localeCompare(b.profile.full_name));
}

export async function loadVehicles(): Promise<Vehicle[]> {
  return must<Vehicle[]>(await supabase().from("se_vehicles").select("*").order("plate_no"));
}
