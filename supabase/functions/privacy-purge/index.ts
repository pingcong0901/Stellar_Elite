// 注销账号的收尾（PDPA 删除请求）：数据库 process_account_deletion() 已匿名化资料，
// 这里删除排队的存储文件（证件照片、聊天附件），并停用已注销用户的登录账号（邮箱改为不可用地址、永久封禁）。
// 只有平台管理员可以调用；service_role 只在本函数内部使用，不会下发到任何客户端。
import { createClient } from "npm:@supabase/supabase-js@2.49.4";
import { json, userClient } from "../_shared/auth.ts";

const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  const client = await userClient(req);
  if (!client) return json({ error: "unauthorized" }, 401);
  const { data: isAdmin, error: adminError } = await client.rpc("is_admin");
  if (adminError || isAdmin !== true) return json({ error: "forbidden" }, 403);

  // 1. 存储文件
  let filesDeleted = 0;
  const { data: files } = await admin.from("pending_file_deletions").select("bucket,path").limit(1000);
  const byBucket = new Map<string, string[]>();
  for (const f of files ?? []) byBucket.set(f.bucket, [...(byBucket.get(f.bucket) ?? []), f.path]);
  for (const [bucket, paths] of byBucket) {
    for (let i = 0; i < paths.length; i += 100) {
      const chunk = paths.slice(i, i + 100);
      const { error } = await admin.storage.from(bucket).remove(chunk);
      if (!error) {
        await admin.from("pending_file_deletions").delete().eq("bucket", bucket).in("path", chunk);
        filesDeleted += chunk.length;
      }
    }
  }

  // 2. 登录账号：改为不可用邮箱并永久封禁（订单等法定记录仍关联该 id，所以不直接删除）
  let accounts = 0;
  const { data: users } = await admin.from("pending_auth_cleanups").select("user_id").limit(200);
  for (const u of users ?? []) {
    const { error } = await admin.auth.admin.updateUserById(u.user_id, {
      email: `deleted-${u.user_id}@deleted.invalid`,
      phone: "",
      ban_duration: "876000h",
      user_metadata: {},
    });
    if (!error) {
      await admin.from("pending_auth_cleanups").delete().eq("user_id", u.user_id);
      accounts++;
    }
  }

  return json({ files_deleted: filesDeleted, accounts_disabled: accounts,
    files_pending: Math.max(0, (files?.length ?? 0) - filesDeleted), accounts_pending: Math.max(0, (users?.length ?? 0) - accounts) });
});
