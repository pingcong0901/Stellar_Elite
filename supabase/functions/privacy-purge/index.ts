// 资料到期清理的收尾：
// 1. 删除排队的存储文件（注销的证件照片、聊天附件；讯息中转删除与保存期限到期的附件；换掉的头像）；
// 2. 停用已注销用户的登录账号（邮箱改为不可用地址、永久封禁）；
// 3. 压缩满 3 个月的聊天照片（缩到长边 1280、JPEG 质量 60，覆盖原文件），完成后 mark_chat_compressed()。
// 调用方：平台管理员（App 内手动），或数据库 pg_cron 每小时经 pg_net 调用（请求头 x-push-secret 与 push_config.secret 比对）。
// service_role 只在本函数内部使用，不会下发到任何客户端。
import { createClient } from "npm:@supabase/supabase-js@2.49.4";
import { Image } from "https://deno.land/x/imagescript@1.3.0/mod.ts";
import { json, userClient } from "../_shared/auth.ts";

const MAX_EDGE = 1280;
const QUALITY = 60;
const MAX_INPUT_BYTES = 12 * 1024 * 1024;

async function authorized(req: Request): Promise<boolean> {
  const given = req.headers.get("x-push-secret") ?? "";
  if (given) {
    const { data: cfg } = await admin.from("push_config").select("secret").eq("id", true).maybeSingle();
    return !!cfg?.secret && cfg.secret === given;
  }
  const client = await userClient(req);
  if (!client) return false;
  const { data: isAdmin, error } = await client.rpc("is_admin");
  return !error && isAdmin === true;
}

/** 压缩满 3 个月的聊天照片；失败的也标记为已处理（保留原图），避免反复重试。 */
async function compressImages(limit: number): Promise<{ compressed: number; skipped: number }> {
  let compressed = 0, skipped = 0;
  const { data: rows } = await admin.rpc("chat_images_to_compress", { p_limit: limit });
  for (const r of (rows ?? []) as { id: string; attachment_path: string; attachment_mime: string | null }[]) {
    try {
      const { data: blob, error } = await admin.storage.from("chat").download(r.attachment_path);
      if (error || !blob) throw error ?? new Error("missing");
      const input = new Uint8Array(await blob.arrayBuffer());
      if (input.length > MAX_INPUT_BYTES || (r.attachment_mime && !/jpe?g|png/i.test(r.attachment_mime))) throw new Error("unsupported");
      const img = await Image.decode(input);
      const scale = Math.min(1, MAX_EDGE / Math.max(img.width, img.height));
      if (scale < 1) img.resize(Math.round(img.width * scale), Math.round(img.height * scale));
      const out = await img.encodeJPEG(QUALITY);
      if (out.length < input.length) {
        const { error: upErr } = await admin.storage.from("chat")
          .update(r.attachment_path, out, { contentType: "image/jpeg", upsert: true });
        if (upErr) throw upErr;
        await admin.rpc("mark_chat_compressed", { p_message: r.id, p_size: out.length });
      } else {
        await admin.rpc("mark_chat_compressed", { p_message: r.id, p_size: input.length });
      }
      compressed++;
    } catch (_) {
      await admin.rpc("mark_chat_compressed", { p_message: r.id, p_size: null });
      skipped++;
    }
  }
  return { compressed, skipped };
}

const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false },
});

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  if (!(await authorized(req))) return json({ error: "forbidden" }, 403);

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

  // 3. 聊天照片压缩（每次最多 15 张，控制内存与时长）
  const images = await compressImages(15);

  return json({ files_deleted: filesDeleted, accounts_disabled: accounts, images_compressed: images.compressed, images_skipped: images.skipped,
    files_pending: Math.max(0, (files?.length ?? 0) - filesDeleted), accounts_pending: Math.max(0, (users?.length ?? 0) - accounts) });
});
