import AsyncStorage from "@react-native-async-storage/async-storage";
import { createClient, type SupabaseClient } from "@supabase/supabase-js";
import { AppState } from "react-native";

const url = process.env.EXPO_PUBLIC_SUPABASE_URL;
const anonKey = process.env.EXPO_PUBLIC_SUPABASE_ANON_KEY;

export const configMissing = !url || !anonKey;

// 未配置时用占位地址创建客户端，界面会提示「缺少配置」而不是闪退
export const supabase: SupabaseClient = createClient(url ?? "http://localhost", anonKey ?? "missing", {
  auth: {
    storage: AsyncStorage,
    autoRefreshToken: true,
    persistSession: true,
    detectSessionInUrl: false,
  },
});

// 前台时自动刷新会话，后台时暂停（Supabase 官方 React Native 用法）
AppState.addEventListener("change", (state) => {
  if (state === "active") supabase.auth.startAutoRefresh();
  else supabase.auth.stopAutoRefresh();
});

export function errorText(e: unknown): string {
  if (!e) return "";
  const m = typeof e === "string" ? e : (e as { message?: string }).message ?? String(e);
  return m.replace(/^se:\s*/, "");
}
