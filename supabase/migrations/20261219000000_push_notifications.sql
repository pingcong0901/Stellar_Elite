-- =====================================================================
-- 推送通知（Android = Firebase Cloud Messaging，iOS = Apple Push Notification service）
--
-- 1. push_devices：每台设备的推送令牌（登录后 App 调用 register_push_device 登记，退出登录时注销）。
-- 2. 新站内通知 / 新聊天讯息 / 来电时，触发器经 pg_net 通知 Edge Function `push-dispatch`，
--    只传「类型 + 记录 ID」；推送内容由函数用 service_role 读取后组装，且不含讯息正文（只写“发来一条讯息”“[图片]”等）。
-- 3. 推送的 URL 与校验密钥放在 push_config（任何客户端角色都读不到）；Edge Function 用 service_role 读取后比对请求头。
-- 4. PDPA：导出包含本人设备；注销时删除；超过 270 天未更新的令牌自动清理；保存期限表新增一项。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 设备令牌
-- ---------------------------------------------------------------------
create table public.push_devices (
    token        text primary key check (length(token) between 16 and 4096),
    user_id      uuid not null references public.profiles (id) on delete cascade,
    platform     text not null check (platform in ('android', 'ios')),
    app          text not null check (app in ('driver', 'admin', 'passenger')),
    environment  text not null default 'production' check (environment in ('production', 'sandbox')),
    language     text check (language in ('zh', 'en', 'ms')),
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);
create index push_devices_user on public.push_devices (user_id);
alter table public.push_devices enable row level security;
revoke all on public.push_devices from public, anon, authenticated;
grant select on public.push_devices to authenticated;
create policy push_devices_own on public.push_devices for select to authenticated using (user_id = auth.uid());

-- 登记（同一令牌换了登录用户时归新用户；每人最多保留 10 台设备）
create or replace function public.register_push_device(p_token text, p_platform text, p_app text, p_environment text, p_language text)
returns void
language plpgsql security definer set search_path = public as $$
declare v_me uuid := auth.uid();
begin
    if v_me is null then raise exception 'not_authenticated'; end if;
    if p_token is null or length(p_token) not between 16 and 4096 then raise exception 'invalid_token'; end if;
    insert into push_devices (token, user_id, platform, app, environment, language, updated_at)
    values (p_token, v_me, p_platform, p_app, coalesce(p_environment, 'production'),
            case when p_language in ('zh', 'en', 'ms') then p_language end, clock_timestamp())
    on conflict (token) do update
       set user_id = excluded.user_id, platform = excluded.platform, app = excluded.app,
           environment = excluded.environment, language = excluded.language, updated_at = clock_timestamp();
    delete from push_devices
     where user_id = v_me
       and token not in (select token from push_devices where user_id = v_me order by updated_at desc limit 10);
end $$;

create or replace function public.unregister_push_device(p_token text) returns void
language sql security definer set search_path = public as $$
    delete from public.push_devices where token = p_token and user_id = auth.uid();
$$;

revoke execute on function public.register_push_device(text, text, text, text, text), public.unregister_push_device(text) from public, anon;
grant execute on function public.register_push_device(text, text, text, text, text), public.unregister_push_device(text) to authenticated;

-- ---------------------------------------------------------------------
-- 2. 推送配置（只有数据库内部与 service_role 能读）
-- ---------------------------------------------------------------------
create table public.push_config (
    id        boolean primary key default true check (id),
    endpoint  text,          -- https://<project>.supabase.co/functions/v1/push-dispatch
    secret    text           -- 随机字符串；触发器放在请求头 x-push-secret，Edge Function 比对
);
alter table public.push_config enable row level security;
revoke all on public.push_config from public, anon, authenticated;
insert into public.push_config (id) values (true);

-- 平台在生产环境执行一次即可启用（不在迁移里写死项目地址与密钥）：
--   update public.push_config set endpoint = 'https://<ref>.supabase.co/functions/v1/push-dispatch',
--          secret = encode(gen_random_bytes(32), 'hex');

do $$
begin
    create extension if not exists pg_net with schema extensions;
exception when others then
    raise notice 'pg_net 不可用（本地测试环境），推送触发器只记录不发送：%', sqlerrm;
end $$;

-- 发给 Edge Function；pg_net 不可用或未配置时什么都不做（绝不影响原来的写入）
create or replace function public.push_dispatch(p_type text, p_id uuid) returns void
language plpgsql security definer set search_path = public as $$
declare cfg push_config;
begin
    select * into cfg from push_config where id;
    if cfg.endpoint is null or cfg.secret is null then return; end if;
    begin
        execute 'select net.http_post(url := $1, body := $2, headers := $3, timeout_milliseconds := 5000)'
          using cfg.endpoint, jsonb_build_object('type', p_type, 'id', p_id),
                jsonb_build_object('Content-Type', 'application/json', 'x-push-secret', cfg.secret);
    exception when others then
        raise notice 'push_dispatch 跳过：%', sqlerrm;
    end;
end $$;

-- 站内通知 → 本人
create or replace function public.push_on_notification() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if exists (select 1 from push_devices where user_id = new.user_id) then
        perform public.push_dispatch('notification', new.id);
    end if;
    return new;
end $$;

-- 聊天讯息 → 会话其他成员（客服会话里用户发的讯息 → 平台管理员）；通话记录讯息不推送（来电另有推送）
create or replace function public.push_on_chat_message() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if new.kind = 'call' then return new; end if;
    if exists (
        select 1 from push_devices d
         where d.user_id <> new.sender_id
           and (d.user_id in (select m.user_id from conversation_members m where m.conversation_id = new.conversation_id)
                or (d.user_id in (select p.id from profiles p where p.role = 'admin' and p.company_id is null)
                    and exists (select 1 from conversations c where c.id = new.conversation_id and c.kind = 'support'))))
    then
        perform public.push_dispatch('message', new.id);
    end if;
    return new;
end $$;

-- 来电 → 被叫
create or replace function public.push_on_call() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if new.status = 'ringing' and exists (select 1 from push_devices where user_id = new.callee_id) then
        perform public.push_dispatch('call', new.id);
    end if;
    return new;
end $$;

create trigger notifications_push after insert on public.notifications for each row execute function public.push_on_notification();
create trigger chat_messages_push after insert on public.chat_messages for each row execute function public.push_on_chat_message();
create trigger calls_push after insert on public.calls for each row execute function public.push_on_call();

revoke execute on function public.push_dispatch(text, uuid), public.push_on_notification(), public.push_on_chat_message(),
    public.push_on_call() from public, anon, authenticated;

-- ---------------------------------------------------------------------
-- 3. PDPA：导出、注销、保存期限、到期清理
-- ---------------------------------------------------------------------
insert into public.data_retention_policies values
 ('push_devices', 95, '推送令牌（设备推送标识）', 'Push tokens (device notification identifiers)', 'Token pemberitahuan tolak (pengecam peranti)',
  '退出登录或注销时删除；270 天未使用自动删除', 'Deleted on sign-out or account deletion; removed after 270 days unused',
  'Dipadam apabila log keluar atau akaun dipadam; dibuang selepas 270 hari tidak digunakan', 'PDPA s.10 保存原则');

-- 导出：在原有内容上加本人设备（不含完整令牌）
alter function public.export_my_data() rename to export_my_data_base;
revoke execute on function public.export_my_data_base() from public, anon, authenticated;

create or replace function public.export_my_data() returns jsonb
language plpgsql stable security definer set search_path = public as $$
begin
    if auth.uid() is null then raise exception 'not_authenticated'; end if;
    return public.export_my_data_base() || jsonb_build_object(
        'push_devices', (select coalesce(jsonb_agg(jsonb_build_object('platform', d.platform, 'app', d.app,
                                 'token_suffix', right(d.token, 8), 'registered_at', d.created_at, 'updated_at', d.updated_at)
                                 order by d.created_at), '[]') from push_devices d where d.user_id = auth.uid()));
end $$;
revoke execute on function public.export_my_data() from public, anon;
grant execute on function public.export_my_data() to authenticated;

-- 注销：process_account_deletion 会把用户放进 pending_auth_cleanups，这时一并删除推送令牌
create or replace function public.push_devices_on_account_cleanup() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    delete from push_devices where user_id = new.user_id;
    return new;
end $$;
create trigger pending_auth_cleanups_push after insert on public.pending_auth_cleanups
    for each row execute function public.push_devices_on_account_cleanup();
revoke execute on function public.push_devices_on_account_cleanup() from public, anon, authenticated;

-- 到期清理：在原有清理上加“270 天未更新的令牌”
alter function public.purge_expired_data() rename to purge_expired_data_base;
revoke execute on function public.purge_expired_data_base() from public, anon, authenticated;

create or replace function public.purge_expired_data() returns jsonb
language plpgsql security definer set search_path = public as $$
declare v jsonb; n_push int;
begin
    if auth.uid() is not null and not public.is_admin() then raise exception 'no_permission' using errcode = '42501'; end if;
    v := public.purge_expired_data_base();
    delete from push_devices where updated_at < now() - interval '270 days';
    get diagnostics n_push = row_count;
    return v || jsonb_build_object('push_devices', n_push);
end $$;
revoke execute on function public.purge_expired_data() from public, anon;
grant execute on function public.purge_expired_data() to authenticated;
