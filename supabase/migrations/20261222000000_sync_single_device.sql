-- 同步讯息 / 同步数据、单设备登录、聊天与通知的保存期限（3 + 3 + 3 个月）。
--
-- 1. profiles：sync_messages / sync_data（默认关）、app_settings（同步数据时保存的个人设置）、
--    active_session_id / active_device（单设备登录：新设备登录后旧设备被踢出）。
-- 2. 讯息（关闭“同步讯息”，像 WhatsApp）：服务器只做中转，所有收件人送达 24 小时后删除（含附件），
--    30 天仍未送达也删除；记录保存在用户自己的设备上。
--    开启“同步讯息”（会话中任何一位成员开启，或客服会话）：满 3 个月压缩（照片降画质，其余归档），
--    满 6 个月软删除（用户看不到，可申请恢复），软删除满 3 个月永久删除（含附件）。
-- 3. 会话列表的最后一条讯息与未读数改为冗余字段（讯息删除后列表仍正常）。
-- 4. 通知：关闭“同步数据”时服务器保存 30 天；开启时满 6 个月软删除、再满 3 个月永久删除。
-- 5. 保存期限表、资料导出、注销清理同步更新。

-- ---------------------------------------------------------------------
-- 1. 账号字段
-- ---------------------------------------------------------------------
alter table public.profiles
    add column sync_messages     boolean not null default false,
    add column sync_data         boolean not null default false,
    add column app_settings      jsonb check (app_settings is null or (jsonb_typeof(app_settings) = 'object' and length(app_settings::text) <= 4000)),
    add column active_session_id uuid,
    add column active_device     text check (active_device is null or length(active_device) <= 80),
    add column active_since      timestamptz;

-- 当前登录会话（Supabase JWT 的 session_id）
create or replace function public.current_session_id() returns uuid
language sql stable set search_path = public as $$
    select nullif(nullif(current_setting('request.jwt.claims', true), '')::jsonb ->> 'session_id', '')::uuid;
$$;

-- 设置同步开关；同步数据关闭时清除服务器上的个人设置
create or replace function public.set_sync_settings(p_messages boolean, p_data boolean, p_settings jsonb default null)
returns table (sync_messages boolean, sync_data boolean, app_settings jsonb)
language plpgsql security definer set search_path = public as $$
begin
    if auth.uid() is null then raise exception 'not_authenticated'; end if;
    if p_settings is not null and (jsonb_typeof(p_settings) <> 'object' or length(p_settings::text) > 4000) then
        raise exception 'invalid_settings';
    end if;
    return query
    update profiles p
       set sync_messages = coalesce(p_messages, p.sync_messages),
           sync_data = coalesce(p_data, p.sync_data),
           app_settings = case when coalesce(p_data, p.sync_data) then coalesce(p_settings, p.app_settings) end
     where p.id = auth.uid()
    returning p.sync_messages, p.sync_data, p.app_settings;
end $$;

-- 单设备登录：登录后调用，记下当前会话；其他设备的推送令牌一并删除（旧设备不再收到推送）
create or replace function public.claim_device(p_device text, p_push_token text default null) returns void
language plpgsql security definer set search_path = public as $$
declare v_sid uuid := public.current_session_id();
begin
    if auth.uid() is null then raise exception 'not_authenticated'; end if;
    if v_sid is null then raise exception 'no_session'; end if;
    update profiles set active_session_id = v_sid, active_device = left(nullif(btrim(p_device), ''), 80), active_since = now()
     where id = auth.uid();
    delete from push_devices where user_id = auth.uid() and token is distinct from p_push_token;
end $$;

-- 这台设备是否仍是账号当前登录的设备（false = 已在其他设备登录，应退出）
create or replace function public.is_active_session() returns boolean
language sql stable security definer set search_path = public as $$
    select coalesce((select p.active_session_id is null or public.current_session_id() is null
                            or p.active_session_id = public.current_session_id()
                       from profiles p where p.id = auth.uid()), true);
$$;

-- 注册推送令牌时：不是当前登录设备的不登记
create or replace function public.push_devices_active_only() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if auth.uid() is not null and not public.is_active_session() then raise exception 'session_replaced'; end if;
    return new;
end $$;
create trigger push_devices_active_only before insert or update on public.push_devices
    for each row execute function public.push_devices_active_only();

-- ---------------------------------------------------------------------
-- 2. 会话冗余字段：最后一条讯息、成员未读数
-- ---------------------------------------------------------------------
alter table public.conversations
    add column last_kind      text,
    add column last_body      text,
    add column last_sender_id uuid references public.profiles (id) on delete set null;
alter table public.conversation_members add column unread_count int not null default 0;
alter table public.chat_messages
    add column compressed_at timestamptz,
    add column deleted_at    timestamptz,
    add column retain_until  timestamptz;

update public.conversations c
   set last_kind = l.kind, last_body = l.body, last_sender_id = l.sender_id
  from (select distinct on (conversation_id) conversation_id, kind, body, sender_id
          from public.chat_messages order by conversation_id, created_at desc) l
 where l.conversation_id = c.id;
update public.conversation_members m
   set unread_count = (select count(*) from public.chat_messages u
                        where u.conversation_id = m.conversation_id and u.created_at > m.last_read_at
                          and u.sender_id is distinct from m.user_id);

create or replace function public.chat_message_after_insert() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    update public.conversations
       set last_message_at = new.created_at, last_kind = new.kind, last_body = new.body, last_sender_id = new.sender_id
     where id = new.conversation_id;
    update public.conversation_members set unread_count = unread_count + 1
     where conversation_id = new.conversation_id and user_id is distinct from new.sender_id;
    if new.sender_id is not null then
        insert into public.conversation_members (conversation_id, user_id)
        select new.conversation_id, new.sender_id
         where public.is_platform_user(new.sender_id)
           and exists (select 1 from public.conversations where id = new.conversation_id and kind = 'support')
        on conflict do nothing;
        update public.conversation_members
           set last_read_at = greatest(last_read_at, new.created_at),
               last_delivered_at = greatest(last_delivered_at, new.created_at),
               unread_count = 0
         where conversation_id = new.conversation_id and user_id = new.sender_id;
    end if;
    return null;
end $$;

create or replace function public.mark_conversation_read(p_conversation uuid) returns void
language plpgsql security definer set search_path = public as $$
begin
    if not public.is_conversation_member(p_conversation) then return; end if;
    if public.is_admin() then
        insert into public.conversation_members (conversation_id, user_id) values (p_conversation, auth.uid()) on conflict do nothing;
    end if;
    update public.conversation_members set last_read_at = now(), last_delivered_at = now(), unread_count = 0
     where conversation_id = p_conversation and user_id = auth.uid();
end $$;

create or replace function public.my_conversations()
returns table (
    id uuid, kind text, title text, peer_id uuid, peer_name text, peer_avatar text, member_count int,
    last_message_at timestamptz, last_kind text, last_body text, last_sender_id uuid, last_sender_name text,
    unread bigint
)
language sql stable security definer set search_path = public as $$
    select c.id, c.kind, c.title, peer.id, peer.full_name, peer.avatar_url,
           (select count(*)::int from public.conversation_members x where x.conversation_id = c.id),
           c.last_message_at, c.last_kind, c.last_body, c.last_sender_id, ls.full_name,
           case when m.user_id is not null then m.unread_count::bigint
                else (select count(*) from public.chat_messages u
                       where u.conversation_id = c.id and u.deleted_at is null
                         and u.sender_id is distinct from auth.uid()
                         and not (public.is_admin() and public.is_platform_user(u.sender_id))) end
      from public.conversations c
      left join public.conversation_members m on m.conversation_id = c.id and m.user_id = auth.uid()
      left join lateral (
            select p.id, p.full_name, p.avatar_url from public.profiles p
             where (c.kind = 'direct' and p.id = (select o.user_id from public.conversation_members o
                                                   where o.conversation_id = c.id and o.user_id <> auth.uid() limit 1))
                or (c.kind = 'support' and public.is_admin() and p.id = c.created_by)) peer on true
      left join public.profiles ls on ls.id = c.last_sender_id
     where public.is_conversation_member(c.id)
       and (m.user_id is not null or c.kind = 'support')
       and (not public.is_admin() or c.kind = 'support')
       and (not public.is_admin() or c.last_message_at is not null)
     order by coalesce(c.last_message_at, c.created_at) desc;
$$;

-- ---------------------------------------------------------------------
-- 3. 讯息与通知的生命周期字段
-- ---------------------------------------------------------------------
create index chat_messages_lifecycle on public.chat_messages (created_at) where deleted_at is null;
create index chat_messages_soft_deleted on public.chat_messages (deleted_at) where deleted_at is not null;

drop policy chat_messages_select on public.chat_messages;
create policy chat_messages_select on public.chat_messages for select to authenticated
    using (deleted_at is null and public.is_conversation_member(conversation_id));

alter table public.notifications add column deleted_at timestamptz, add column retain_until timestamptz;
drop policy notifications_select on public.notifications;
create policy notifications_select on public.notifications for select to authenticated
    using (user_id = auth.uid() and deleted_at is null);

create or replace function public.unread_notification_count() returns int
language sql stable security definer set search_path = public as $$
    select count(*)::int from notifications where user_id = auth.uid() and read_at is null and deleted_at is null;
$$;

-- 中转删除的启用时间：旧版 App 不会把记录存到本机，所以上线后留 14 天让用户更新；
-- 只删除这个时间之后发出的讯息（更早的按 3 + 3 + 3 期限处理）。平台可提前或延后：
--   update public.platform_settings set chat_relay_since = now();
alter table public.platform_settings add column chat_relay_since timestamptz;
update public.platform_settings set chat_relay_since = now() + interval '14 days';

-- 会话是否在服务器上保存历史：客服会话，或任何一位成员开启了“同步讯息”
create or replace function public.conversation_synced(p_conversation uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from conversations c where c.id = p_conversation and c.kind = 'support')
        or exists (select 1 from conversation_members m join profiles p on p.id = m.user_id
                    where m.conversation_id = p_conversation and p.sync_messages);
$$;

-- 每小时执行：中转删除 + 同步保存期限
create or replace function public.purge_chat_lifecycle() returns jsonb
language plpgsql security definer set search_path = public as $$
declare n_relay int; n_x int; n_compress int; n_soft int; n_hard int; n_notif_soft int; n_notif_hard int;
begin
    if auth.uid() is not null and not public.is_admin() then raise exception 'no_permission' using errcode = '42501'; end if;
    perform public.begin_system_op();

    -- 没有人同步的会话：所有收件人送达满 24 小时（留时间下载附件）或 30 天仍未送达 → 删除
    with gone as (
        delete from chat_messages m
         where m.created_at >= coalesce((select chat_relay_since from platform_settings where id = 1), 'infinity'::timestamptz)
           and not public.conversation_synced(m.conversation_id)
           and (m.live_until is null or m.live_until < now())
           and (m.created_at < now() - interval '30 days'
                or (m.created_at < now() - interval '24 hours'
                    and not exists (select 1 from conversation_members r
                                     where r.conversation_id = m.conversation_id
                                       and r.user_id is distinct from m.sender_id
                                       and r.last_delivered_at < m.created_at)))
        returning m.attachment_path),
    queued as (
        insert into pending_file_deletions (bucket, path)
        select 'chat', attachment_path from gone where attachment_path is not null on conflict do nothing
        returning 1)
    select count(*) into n_relay from gone;


    -- 同步的会话：满 3 个月压缩（照片由 privacy-purge 降画质后标记，其余直接归档）
    update chat_messages set compressed_at = now()
     where compressed_at is null and deleted_at is null and kind <> 'image' and created_at < now() - interval '3 months';
    get diagnostics n_compress = row_count;
    -- 满 6 个月软删除（申请恢复后 retain_until 期间保留）
    update chat_messages set deleted_at = now()
     where deleted_at is null and created_at < now() - interval '6 months' and (retain_until is null or retain_until < now());
    get diagnostics n_soft = row_count;
    -- 软删除满 3 个月永久删除
    insert into pending_file_deletions (bucket, path)
    select 'chat', attachment_path from chat_messages
     where deleted_at < now() - interval '3 months' and attachment_path is not null on conflict do nothing;
    delete from chat_messages where deleted_at < now() - interval '3 months';
    get diagnostics n_hard = row_count;

    -- 会话列表上的最后一条讯息已删除时清掉正文（只留类型与时间）
    update conversations c set last_body = null
     where c.last_body is not null
       and not exists (select 1 from chat_messages m where m.conversation_id = c.id and m.created_at = c.last_message_at and m.deleted_at is null);

    -- 通知：未开同步数据保存 30 天；开启时满 6 个月软删除、再满 3 个月永久删除
    delete from notifications n using profiles p
     where p.id = n.user_id and not p.sync_data and n.created_at < now() - interval '30 days';
    get diagnostics n_notif_hard = row_count;
    update notifications n set deleted_at = now() from profiles p
     where p.id = n.user_id and p.sync_data and n.deleted_at is null and n.created_at < now() - interval '6 months'
       and (n.retain_until is null or n.retain_until < now());
    get diagnostics n_notif_soft = row_count;
    delete from notifications where deleted_at < now() - interval '3 months';
    get diagnostics n_x = row_count;
    n_notif_hard := n_notif_hard + n_x;

    return jsonb_build_object('relayed', n_relay, 'compressed', n_compress, 'soft_deleted', n_soft, 'deleted', n_hard,
        'notifications_soft_deleted', n_notif_soft, 'notifications_deleted', n_notif_hard);
end $$;

-- 照片压缩完成（privacy-purge Edge Function 用 service_role 调用）
create or replace function public.mark_chat_compressed(p_message uuid, p_size bigint) returns void
language sql security definer set search_path = public as $$
    update chat_messages set compressed_at = now(), attachment_size = coalesce(p_size, attachment_size) where id = p_message;
$$;

-- 待压缩的照片（满 3 个月、未软删除）
create or replace function public.chat_images_to_compress(p_limit int default 20)
returns table (id uuid, attachment_path text, attachment_mime text)
language sql stable security definer set search_path = public as $$
    select m.id, m.attachment_path, m.attachment_mime from chat_messages m
     where m.kind = 'image' and m.compressed_at is null and m.deleted_at is null and m.attachment_path is not null
       and m.created_at < now() - interval '3 months'
     order by m.created_at limit least(greatest(coalesce(p_limit, 20), 1), 100);
$$;

-- 平台管理员处理“恢复”申请：恢复该用户会话中软删除的讯息与通知，保留 30 天供其备份
create or replace function public.restore_user_history(p_user uuid) returns jsonb
language plpgsql security definer set search_path = public as $$
declare n_msg int; n_notif int;
begin
    if not (public.is_admin() and public.my_company_id() is null) then raise exception 'no_permission' using errcode = '42501'; end if;
    update chat_messages m set deleted_at = null, retain_until = now() + interval '30 days'
     where m.deleted_at is not null
       and exists (select 1 from conversation_members cm where cm.conversation_id = m.conversation_id and cm.user_id = p_user);
    get diagnostics n_msg = row_count;
    update notifications set deleted_at = null, retain_until = now() + interval '30 days'
     where user_id = p_user and deleted_at is not null;
    get diagnostics n_notif = row_count;
    return jsonb_build_object('messages', n_msg, 'notifications', n_notif);
end $$;

-- 删除排队的存储文件、压缩照片：经 pg_net 调用 Edge Function privacy-purge（地址与密钥沿用 push_config）
create or replace function public.call_privacy_purge() returns void
language plpgsql security definer set search_path = public as $$
declare cfg push_config;
begin
    select * into cfg from push_config where id;
    if cfg.endpoint is null or cfg.secret is null then return; end if;
    begin
        execute 'select net.http_post(url := $1, body := $2, headers := $3, timeout_milliseconds := 60000)'
          using replace(cfg.endpoint, '/push-dispatch', '/privacy-purge'), '{}'::jsonb,
                jsonb_build_object('Content-Type', 'application/json', 'x-push-secret', cfg.secret);
    exception when others then
        raise notice 'privacy-purge 调用失败：%', sqlerrm;
    end;
end $$;

-- 每小时执行一次；没有 pg_cron 的环境（本地测试）跳过
do $$
begin
    create extension if not exists pg_cron with schema pg_catalog;
    perform cron.unschedule(jobid) from cron.job where jobname = 'purge-chat-lifecycle';
    perform cron.schedule('purge-chat-lifecycle', '23 * * * *', 'select public.purge_chat_lifecycle(); select public.call_privacy_purge();');
exception when others then
    raise notice 'pg_cron 不可用，跳过定时清理：%', sqlerrm;
end $$;

-- ---------------------------------------------------------------------
-- 4. 保存期限表、导出、注销
-- ---------------------------------------------------------------------
update public.data_retention_policies set
    retention_zh = '关闭“同步讯息”：服务器只做中转，送达后 24 小时内删除（30 天未送达也删除），记录只存在你的设备；开启“同步讯息”或客服会话：满 3 个月压缩，满 6 个月软删除（可申请恢复），再满 3 个月永久删除；注销账号时删除本人发送的讯息',
    retention_en = 'Sync messages off: the server only relays messages and deletes them within 24 hours of delivery (or after 30 days if undelivered); history stays on your device. Sync messages on, or support chats: compressed after 3 months, soft-deleted after 6 months (restorable on request), permanently deleted 3 months later. Your sent messages are deleted with your account.',
    retention_ms = 'Segerak mesej dimatikan: pelayan hanya menyampaikan mesej dan memadamnya dalam 24 jam selepas dihantar (atau selepas 30 hari jika tidak dihantar); sejarah kekal pada peranti anda. Segerak mesej dihidupkan, atau sembang sokongan: dimampatkan selepas 3 bulan, dipadam lembut selepas 6 bulan (boleh dipulihkan atas permintaan), dipadam kekal 3 bulan kemudian. Mesej yang anda hantar dipadam bersama akaun.'
 where category = 'chat';
update public.data_retention_policies set
    retention_zh = '关闭“同步数据”：30 天；开启：满 6 个月软删除（可申请恢复），再满 3 个月永久删除',
    retention_en = 'Sync data off: 30 days. On: soft-deleted after 6 months (restorable on request), permanently deleted 3 months later',
    retention_ms = 'Segerak data dimatikan: 30 hari. Dihidupkan: dipadam lembut selepas 6 bulan (boleh dipulihkan atas permintaan), dipadam kekal 3 bulan kemudian'
 where category = 'notifications';
insert into public.data_retention_policies values
 ('device', 16, '登录设备与个人设置（单设备登录、同步设置）', 'Signed-in device and personal settings (single-device sign-in, sync settings)',
  'Peranti log masuk dan tetapan peribadi (log masuk satu peranti, tetapan segerak)',
  '账号存续期间；换设备登录时覆盖，关闭“同步数据”时删除个人设置，注销时一并删除',
  'While the account exists; replaced when you sign in on another device, settings deleted when sync data is off, all removed on account deletion',
  'Selagi akaun wujud; diganti apabila log masuk pada peranti lain, tetapan dipadam apabila segerak data dimatikan, semua dibuang apabila akaun dipadam',
  'PDPA s.10 保存原则');

alter function public.export_my_data() rename to export_my_data_v14;
revoke execute on function public.export_my_data_v14() from public, anon, authenticated;
create or replace function public.export_my_data() returns jsonb
language plpgsql stable security definer set search_path = public as $$
begin
    if auth.uid() is null then raise exception 'not_authenticated'; end if;
    return public.export_my_data_v14() || jsonb_build_object(
        'sync', (select jsonb_build_object('sync_messages', p.sync_messages, 'sync_data', p.sync_data, 'app_settings', p.app_settings,
                                           'active_device', p.active_device, 'active_since', p.active_since)
                   from profiles p where p.id = auth.uid()));
end $$;
revoke execute on function public.export_my_data() from public, anon;
grant execute on function public.export_my_data() to authenticated;

create or replace function public.profile_sync_on_account_cleanup() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    update profiles set app_settings = null, active_session_id = null, active_device = null, active_since = null,
                        sync_messages = false, sync_data = false
     where id = new.user_id;
    return new;
end $$;
create trigger pending_auth_cleanups_sync after insert on public.pending_auth_cleanups
    for each row execute function public.profile_sync_on_account_cleanup();

-- ---------------------------------------------------------------------
-- 5. 权限
-- ---------------------------------------------------------------------
revoke execute on function public.current_session_id(), public.set_sync_settings(boolean, boolean, jsonb),
    public.claim_device(text, text), public.is_active_session(), public.push_devices_active_only(),
    public.conversation_synced(uuid), public.purge_chat_lifecycle(), public.mark_chat_compressed(uuid, bigint),
    public.chat_images_to_compress(int), public.restore_user_history(uuid), public.profile_sync_on_account_cleanup(),
    public.call_privacy_purge()
    from public, anon, authenticated;
grant execute on function public.set_sync_settings(boolean, boolean, jsonb), public.claim_device(text, text),
    public.is_active_session(), public.purge_chat_lifecycle(), public.restore_user_history(uuid) to authenticated;
grant execute on function public.mark_chat_compressed(uuid, bigint), public.chat_images_to_compress(int),
    public.purge_chat_lifecycle() to service_role;
