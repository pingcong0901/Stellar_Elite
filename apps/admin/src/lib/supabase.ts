import { createClient, type SupabaseClient } from "@supabase/supabase-js";

let client: SupabaseClient | null = null;

/** 浏览器端 Supabase 客户端（anon key + 用户会话；权限完全由 RLS 决定） */
export function supabase(): SupabaseClient {
  if (client) return client;
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const key = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  if (!url || !key) {
    throw new Error("缺少 NEXT_PUBLIC_SUPABASE_URL / NEXT_PUBLIC_SUPABASE_ANON_KEY（见 apps/admin/.env.example）");
  }
  client = createClient(url, key, { auth: { persistSession: true, autoRefreshToken: true } });
  return client;
}

/** 把 Supabase / Postgres 报错转成可读文字（数据库 RPC 的报错以「se: 」开头） */
export function errorText(e: unknown): string {
  if (!e) return "";
  if (typeof e === "string") return e;
  const anyE = e as { message?: string; details?: string };
  return (anyE.message ?? String(e)).replace(/^se:\s*/, "");
}

/** 调用 Edge Function se-admin-users（开通 / 停用 / 重置账号） */
export async function adminUsers(body: Record<string, unknown>): Promise<{ id?: string; ok?: boolean }> {
  const { data, error } = await supabase().functions.invoke("se-admin-users", { body });
  if (error) {
    let detail = error.message;
    const ctx = (error as { context?: Response }).context;
    if (ctx && typeof ctx.json === "function") {
      try {
        const j = await ctx.json();
        detail = [j.error, j.message, ...(j.details ?? [])].filter(Boolean).join(" · ");
      } catch {
        /* 保留原始信息 */
      }
    }
    throw new Error(detail);
  }
  return data;
}
