// 公共：用调用者自己的登录令牌创建 Supabase 客户端（所有读写都受 RLS 限制，不使用 service_role）。
import { createClient, type SupabaseClient } from "npm:@supabase/supabase-js@2.49.4";

export function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8" },
  });
}

/** 返回已登录用户的客户端；未登录返回 null。 */
export async function userClient(req: Request): Promise<SupabaseClient | null> {
  const auth = req.headers.get("Authorization");
  if (!auth?.startsWith("Bearer ")) return null;
  const client = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
    global: { headers: { Authorization: auth } },
    auth: { persistSession: false },
  });
  const { data, error } = await client.auth.getUser();
  if (error || !data.user) return null;
  return client;
}

/** Google Cloud API Key（Supabase 后台 → Edge Functions → Secrets：GOOGLE_CLOUD_API_KEY）。 */
export function googleKey(): string | null {
  return Deno.env.get("GOOGLE_CLOUD_API_KEY") || null;
}
