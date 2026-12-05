-- =====================================================================
-- 聊天开放到全平台：跨公司单聊、用户号 / 手机号查找、官方客服、拉黑、举报
-- =====================================================================
-- * 本公司同事：照旧直接列出，可单聊、拉群。
-- * 其他用户（其他公司、将来的客户端乘客）：只能凭“用户号”或“手机号”精确查找后联系，没有可浏览的目录、
--   模糊搜索或推荐（符合“不做公开企业列表 / 撮合”的规定）；每人可关闭“允许别人用手机号找到我”。
--   查找每人每天最多 30 次，查到的人才能发起聊天（chat_lookups 记录）。
-- * 单聊不再属于某家公司（company_id 为空），换公司后仍保留；公司群（全是同事）仍随离职退出。
-- * 官方客服：每位用户一个客服会话（kind = 'support'），全部平台管理员都能查看、回复；不能通话。
-- * 拉黑：被拉黑后对方不能再给我发单聊讯息、不能呼叫我、不能再发起聊天。
-- * 举报：保存举报人当时看到的讯息内容快照，平台管理员处理；平台管理员看不到其他任何聊天。

-- ---------------------------------------------------------------------
-- 1. 用户号与手机号查找
-- ---------------------------------------------------------------------
alter table public.profiles
    add column user_code          text unique,
    add column phone_discoverable boolean not null default true;

-- 8 位，去掉容易看错的 0 O 1 I
create or replace function public.new_user_code() returns text
language plpgsql volatile set search_path = public as $$
declare
    alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    v text;
begin
    loop
        select string_agg(substr(alphabet, 1 + floor(random() * 32)::int, 1), '') into v from generate_series(1, 8);
        exit when not exists (select 1 from public.profiles where user_code = v);
    end loop;
    return v;
end $$;

update public.profiles set user_code = public.new_user_code() where user_code is null;
alter table public.profiles alter column user_code set not null;

create or replace function public.profile_user_code() returns trigger
language plpgsql set search_path = public as $$
begin
    if tg_op = 'INSERT' then
        new.user_code := coalesce(new.user_code, public.new_user_code());
    elsif new.user_code is distinct from old.user_code then
        raise exception '用户号不能修改' using errcode = '42501';
    end if;
    return new;
end $$;
create trigger profile_user_code before insert or update of user_code on public.profiles
    for each row execute function public.profile_user_code();

-- 手机号比对：只留数字，+60 / 60 开头统一成 0 开头
create or replace function public.phone_key(p text) returns text
language sql immutable as $$
    select case when d like '60%' and length(d) >= 10 then '0' || substr(d, 3) else d end
      from (select regexp_replace(coalesce(p, ''), '\D', '', 'g') as d) s;
$$;
create index profiles_phone_key on public.profiles (public.phone_key(phone)) where phone is not null;

create table public.chat_lookups (
    user_id    uuid not null references public.profiles (id) on delete cascade,
    target_id  uuid not null references public.profiles (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, target_id)
);
create table public.chat_lookup_usage (
    user_id uuid not null references public.profiles (id) on delete cascade,
    day     date not null default current_date,
    count   int not null default 0,
    primary key (user_id, day)
);
create table public.chat_blocks (
    user_id    uuid not null references public.profiles (id) on delete cascade,
    blocked_id uuid not null references public.profiles (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, blocked_id),
    check (user_id <> blocked_id)
);
create table public.chat_reports (
    id               uuid primary key default gen_random_uuid(),
    reporter_id      uuid references public.profiles (id) on delete set null,
    reported_user_id uuid references public.profiles (id) on delete set null,
    conversation_id  uuid references public.conversations (id) on delete set null,
    message_id       uuid,
    reason           text not null check (length(btrim(reason)) between 1 and 500),
    snapshot         jsonb not null default '{}',
    status           text not null default 'open' check (status in ('open', 'resolved', 'dismissed')),
    platform_note    text check (platform_note is null or length(platform_note) <= 500),
    handled_by       uuid references public.profiles (id) on delete set null,
    handled_at       timestamptz,
    created_at       timestamptz not null default now()
);
create index chat_reports_open on public.chat_reports (created_at desc) where status = 'open';

alter table public.chat_lookups enable row level security;
alter table public.chat_lookup_usage enable row level security;
alter table public.chat_blocks enable row level security;
alter table public.chat_reports enable row level security;
revoke all on public.chat_lookups, public.chat_lookup_usage, public.chat_blocks, public.chat_reports from public, anon, authenticated;
grant select on public.chat_blocks, public.chat_reports to authenticated;
create policy chat_blocks_select on public.chat_blocks for select to authenticated using (user_id = auth.uid());
create policy chat_reports_select on public.chat_reports for select to authenticated
    using (reporter_id = auth.uid() or public.is_admin());

-- ---------------------------------------------------------------------
-- 2. 会话：单聊 / 客服不属于公司
-- ---------------------------------------------------------------------
alter table public.conversations alter column company_id drop not null;
alter table public.conversations drop constraint conversations_kind_check;
alter table public.conversations add constraint conversations_kind_check check (kind in ('direct', 'group', 'support'));
alter table public.conversations drop constraint conversations_check;
alter table public.conversations add constraint conversations_key_check check ((kind in ('direct', 'support')) = (direct_key is not null));
update public.conversations set company_id = null where kind = 'direct';

-- 平台管理员
create or replace function public.is_platform_user(p_user uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.profiles where id = p_user and role = 'admin' and company_id is null);
$$;

-- 成员资格：公司群要求仍在该公司；单聊 / 客服不看公司；平台管理员可进入全部客服会话
create or replace function public.is_conversation_member(p_conversation uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (
        select 1
          from public.conversation_members m
          join public.conversations c on c.id = m.conversation_id
          join public.profiles p on p.id = m.user_id
         where m.conversation_id = p_conversation
           and m.user_id = auth.uid()
           and (c.company_id is null or p.company_id = c.company_id))
        or (public.is_admin() and exists (select 1 from public.conversations where id = p_conversation and kind = 'support'));
$$;

-- 双方任一拉黑了对方
create or replace function public.chat_blocked(p_a uuid, p_b uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.chat_blocks
                    where (user_id = p_a and blocked_id = p_b) or (user_id = p_b and blocked_id = p_a));
$$;

-- 同一公司的老板、管理者、司机
create or replace function public.chat_colleague(p_user uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (
        select 1 from public.profiles me, public.profiles p
         where me.id = auth.uid() and p.id = p_user
           and me.company_id is not null and p.company_id = me.company_id
           and (p.role = 'driver' or (p.role = 'admin' and p.company_role is not null)));
$$;

-- 可以联系的人：不是自己、不是平台管理员（只走客服）、没有互相拉黑，且是同事 / 已有单聊 / 我精确查找过
create or replace function public.chat_peer_ok(p_user uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select p_user is not null and p_user <> auth.uid()
       and exists (select 1 from public.profiles where id = p_user)
       and not public.is_platform_user(p_user)
       and not public.is_admin()
       and not public.chat_blocked(auth.uid(), p_user)
       and (public.chat_colleague(p_user)
            or exists (select 1 from public.chat_lookups where user_id = auth.uid() and target_id = p_user)
            or exists (select 1 from public.conversations c
                         join public.conversation_members a on a.conversation_id = c.id and a.user_id = auth.uid()
                         join public.conversation_members b on b.conversation_id = c.id and b.user_id = p_user
                        where c.kind = 'direct'));
$$;

-- 单聊里对方拉黑了我（或我拉黑了对方）就不能发
create or replace function public.chat_send_blocked(p_conversation uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (
        select 1 from public.conversations c
          join public.conversation_members o on o.conversation_id = c.id and o.user_id <> auth.uid()
         where c.id = p_conversation and c.kind = 'direct' and public.chat_blocked(auth.uid(), o.user_id));
$$;

drop policy chat_messages_insert on public.chat_messages;
create policy chat_messages_insert on public.chat_messages for insert to authenticated
    with check (
        sender_id = auth.uid()
        and kind <> 'call'
        and public.is_conversation_member(conversation_id)
        and not public.chat_send_blocked(conversation_id)
        and (attachment_path is null or attachment_path like conversation_id::text || '/' || id::text || '/%')
        and (kind <> 'live_location' or live_until between now() and now() + interval '8 hours 5 minutes')
    );

-- 平台管理员在客服会话里发讯息时自动成为成员（这样回执才能显示已读）
create or replace function public.chat_message_after_insert() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    update public.conversations set last_message_at = new.created_at where id = new.conversation_id;
    if new.sender_id is not null then
        insert into public.conversation_members (conversation_id, user_id)
        select new.conversation_id, new.sender_id
         where public.is_platform_user(new.sender_id)
           and exists (select 1 from public.conversations where id = new.conversation_id and kind = 'support')
        on conflict do nothing;
        update public.conversation_members
           set last_read_at = greatest(last_read_at, new.created_at),
               last_delivered_at = greatest(last_delivered_at, new.created_at)
         where conversation_id = new.conversation_id and user_id = new.sender_id;
    end if;
    return null;
end $$;

-- ---------------------------------------------------------------------
-- 3. 查找、联系人、会话
-- ---------------------------------------------------------------------
create or replace function public.chat_member_kind(p public.profiles) returns text
language sql stable as $$
    select case when p.role = 'driver' then 'driver' when p.role = 'passenger' then 'passenger'
                when p.role = 'admin' and p.company_id is null then 'platform' else p.company_role end;
$$;

-- 我的用户号与“手机号可被找到”设置
create or replace function public.my_chat_identity()
returns table (user_code text, phone_discoverable boolean)
language sql stable security definer set search_path = public as $$
    select user_code, phone_discoverable from public.profiles where id = auth.uid();
$$;

create or replace function public.set_phone_discoverable(p_on boolean) returns void
language sql security definer set search_path = public as $$
    update public.profiles set phone_discoverable = coalesce(p_on, true) where id = auth.uid();
$$;

-- 凭用户号或手机号精确查找（每天 30 次；查到才可以发起聊天）
create or replace function public.find_chat_user(p_query text)
returns table (user_id uuid, full_name text, avatar_url text, member_kind text, company_name text, user_code text)
language plpgsql security definer set search_path = public as $$
declare
    v_me uuid := auth.uid();
    v_q text := upper(regexp_replace(coalesce(p_query, ''), '\s', '', 'g'));
    v_n int;
    v_target uuid;
begin
    if v_me is null then raise exception 'not_authenticated'; end if;
    if length(v_q) < 6 then raise exception 'lookup_query_too_short'; end if;
    insert into public.chat_lookup_usage (user_id, count) values (v_me, 1)
    on conflict on constraint chat_lookup_usage_pkey do update set count = chat_lookup_usage.count + 1
    returning count into v_n;
    if v_n > 30 then raise exception 'lookup_rate_limited'; end if;

    select p.id into v_target from public.profiles p where p.user_code = v_q;
    if v_target is null and length(public.phone_key(v_q)) >= 9 then
        select p.id into v_target from public.profiles p
         where p.phone is not null and p.phone_discoverable and public.phone_key(p.phone) = public.phone_key(v_q)
         order by p.created_at limit 1;
    end if;
    -- 自己、平台管理员、拉黑了我的人都当作查不到
    if v_target is null or v_target = v_me or public.is_platform_user(v_target)
       or exists (select 1 from public.chat_blocks b where b.user_id = v_target and b.blocked_id = v_me) then
        return;
    end if;
    insert into public.chat_lookups (user_id, target_id) values (v_me, v_target)
    on conflict on constraint chat_lookups_pkey do update set created_at = now();
    return query
        select p.id, p.full_name, p.avatar_url, public.chat_member_kind(p), coalesce(nullif(co.name_zh, ''), co.name_en), p.user_code
          from public.profiles p left join public.companies co on co.id = p.company_id
         where p.id = v_target;
end $$;

-- 联系人：本公司同事 + 已经单聊过的其他用户（用于建群）
drop function public.chat_contacts();
create or replace function public.chat_contacts()
returns table (user_id uuid, full_name text, avatar_url text, member_kind text, company_name text, colleague boolean)
language sql stable security definer set search_path = public as $$
    select p.id, p.full_name, p.avatar_url, public.chat_member_kind(p), coalesce(nullif(co.name_zh, ''), co.name_en), public.chat_colleague(p.id)
      from public.profiles p left join public.companies co on co.id = p.company_id
     where public.chat_peer_ok(p.id)
       and (public.chat_colleague(p.id) or exists (
            select 1 from public.conversations c
              join public.conversation_members a on a.conversation_id = c.id and a.user_id = auth.uid()
              join public.conversation_members b on b.conversation_id = c.id and b.user_id = p.id
             where c.kind = 'direct'))
     order by public.chat_colleague(p.id) desc,
              case when p.role = 'driver' then 2 when p.company_role = 'owner' then 0 else 1 end, p.full_name;
$$;

-- 单聊：不属于公司
create or replace function public.start_direct_chat(p_user uuid) returns uuid
language plpgsql security definer set search_path = public as $$
declare
    v_me uuid := auth.uid();
    v_key text;
    v_id uuid;
begin
    if v_me is null then raise exception 'not_authenticated'; end if;
    if not public.chat_peer_ok(p_user) then raise exception 'chat_not_allowed'; end if;
    v_key := least(v_me::text, p_user::text) || ':' || greatest(v_me::text, p_user::text);
    select id into v_id from public.conversations where direct_key = v_key;
    if v_id is null then
        insert into public.conversations (company_id, kind, direct_key, created_by)
        values (null, 'direct', v_key, v_me)
        on conflict (direct_key) do nothing
        returning id into v_id;
        if v_id is null then select id into v_id from public.conversations where direct_key = v_key; end if;
    end if;
    insert into public.conversation_members (conversation_id, user_id) values (v_id, v_me), (v_id, p_user)
    on conflict do nothing;
    return v_id;
end $$;

-- 群聊：成员全是同事 = 公司群（离职自动退出）；有外部成员 = 普通群
create or replace function public.create_group_chat(p_title text, p_members uuid[]) returns uuid
language plpgsql security definer set search_path = public as $$
declare
    v_me uuid := auth.uid();
    v_id uuid;
    v_user uuid;
    v_company boolean := public.my_company_id() is not null;
begin
    if v_me is null then raise exception 'not_authenticated'; end if;
    if p_title is null or length(btrim(p_title)) = 0 then raise exception 'group_title_required'; end if;
    if coalesce(cardinality(p_members), 0) = 0 then raise exception 'group_members_required'; end if;
    if cardinality(p_members) > 200 then raise exception 'group_too_large'; end if;
    foreach v_user in array p_members loop
        if v_user <> v_me then
            if not public.chat_peer_ok(v_user) then raise exception 'chat_not_allowed'; end if;
            if not public.chat_colleague(v_user) then v_company := false; end if;
        end if;
    end loop;
    insert into public.conversations (company_id, kind, title, created_by)
    values (case when v_company then public.my_company_id() end, 'group', btrim(p_title), v_me) returning id into v_id;
    insert into public.conversation_members (conversation_id, user_id, role) values (v_id, v_me, 'owner');
    insert into public.conversation_members (conversation_id, user_id)
    select v_id, u from unnest(p_members) u where u <> v_me on conflict do nothing;
    return v_id;
end $$;

create or replace function public.add_group_members(p_conversation uuid, p_members uuid[]) returns void
language plpgsql security definer set search_path = public as $$
declare
    v_user uuid;
    v_company uuid;
begin
    if not public.is_conversation_member(p_conversation)
       or not exists (select 1 from public.conversations where id = p_conversation and kind = 'group') then
        raise exception 'chat_not_allowed';
    end if;
    select company_id into v_company from public.conversations where id = p_conversation;
    foreach v_user in array coalesce(p_members, '{}') loop
        if not public.chat_peer_ok(v_user) then raise exception 'chat_not_allowed'; end if;
        -- 公司群只能加同事
        if v_company is not null and not public.chat_colleague(v_user) then raise exception 'chat_not_allowed'; end if;
    end loop;
    insert into public.conversation_members (conversation_id, user_id)
    select p_conversation, u from unnest(p_members) u on conflict do nothing;
end $$;

-- 会话成员的名字与身份（群里可能有其他公司的人，profiles 本身读不到）
create or replace function public.conversation_people(p_conversation uuid)
returns table (user_id uuid, full_name text, avatar_url text, member_kind text, company_name text, colleague boolean)
language sql stable security definer set search_path = public as $$
    select p.id, p.full_name, p.avatar_url, public.chat_member_kind(p), coalesce(nullif(co.name_zh, ''), co.name_en),
           public.chat_colleague(p.id)
      from public.conversation_members m
      join public.profiles p on p.id = m.user_id
      left join public.companies co on co.id = p.company_id
     where m.conversation_id = p_conversation and public.is_conversation_member(p_conversation);
$$;

-- 官方客服会话（每人一个）
create or replace function public.support_chat() returns uuid
language plpgsql security definer set search_path = public as $$
declare
    v_me uuid := auth.uid();
    v_key text;
    v_id uuid;
begin
    if v_me is null then raise exception 'not_authenticated'; end if;
    if public.is_admin() then raise exception 'chat_not_allowed'; end if;
    v_key := 'support:' || v_me::text;
    select id into v_id from public.conversations where direct_key = v_key;
    if v_id is null then
        insert into public.conversations (company_id, kind, direct_key, created_by)
        values (null, 'support', v_key, v_me)
        on conflict (direct_key) do nothing returning id into v_id;
        if v_id is null then select id into v_id from public.conversations where direct_key = v_key; end if;
    end if;
    insert into public.conversation_members (conversation_id, user_id, role) values (v_id, v_me, 'owner') on conflict do nothing;
    return v_id;
end $$;

-- 聊天列表：普通用户 = 自己参与的会话；平台管理员 = 全部客服会话（对方 = 提问的用户）
create or replace function public.my_conversations()
returns table (
    id uuid, kind text, title text, peer_id uuid, peer_name text, peer_avatar text, member_count int,
    last_message_at timestamptz, last_kind text, last_body text, last_sender_id uuid, last_sender_name text,
    unread bigint
)
language sql stable security definer set search_path = public as $$
    select c.id, c.kind, c.title, peer.id, peer.full_name, peer.avatar_url,
           (select count(*)::int from public.conversation_members x where x.conversation_id = c.id),
           c.last_message_at, last.kind, last.body, last.sender_id, ls.full_name,
           (select count(*) from public.chat_messages u
             where u.conversation_id = c.id and u.created_at > coalesce(m.last_read_at, '-infinity'::timestamptz)
               and u.sender_id is distinct from auth.uid()
               and not (public.is_admin() and public.is_platform_user(u.sender_id)))
      from public.conversations c
      left join public.conversation_members m on m.conversation_id = c.id and m.user_id = auth.uid()
      left join lateral (
            select p.id, p.full_name, p.avatar_url from public.profiles p
             where (c.kind = 'direct' and p.id = (select o.user_id from public.conversation_members o
                                                   where o.conversation_id = c.id and o.user_id <> auth.uid() limit 1))
                or (c.kind = 'support' and public.is_admin() and p.id = c.created_by)) peer on true
      left join lateral (
            select l.kind, l.body, l.sender_id from public.chat_messages l
             where l.conversation_id = c.id order by l.created_at desc limit 1) last on true
      left join public.profiles ls on ls.id = last.sender_id
     where public.is_conversation_member(c.id)
       and (m.user_id is not null or c.kind = 'support')
       and (not public.is_admin() or c.kind = 'support')
       and (not public.is_admin() or c.last_message_at is not null)
     order by coalesce(c.last_message_at, c.created_at) desc;
$$;

-- 平台管理员第一次打开客服会话即成为成员（回执生效）
create or replace function public.mark_conversation_read(p_conversation uuid) returns void
language plpgsql security definer set search_path = public as $$
begin
    if not public.is_conversation_member(p_conversation) then return; end if;
    if public.is_admin() then
        insert into public.conversation_members (conversation_id, user_id) values (p_conversation, auth.uid()) on conflict do nothing;
    end if;
    update public.conversation_members set last_read_at = now(), last_delivered_at = now()
     where conversation_id = p_conversation and user_id = auth.uid();
end $$;

-- ---------------------------------------------------------------------
-- 4. 通话：拉黑后不能呼叫；客服、群聊不能通话
-- ---------------------------------------------------------------------
create or replace function public.start_call(p_conversation uuid, p_kind text) returns public.calls
language plpgsql security definer set search_path = public as $$
declare
    v_me uuid := auth.uid();
    v_peer uuid;
    v_kind text;
    c public.calls;
begin
    if p_kind not in ('voice', 'video') then raise exception 'invalid_call_kind'; end if;
    if not public.is_conversation_member(p_conversation) then raise exception 'chat_not_allowed'; end if;
    select kind into v_kind from public.conversations where id = p_conversation;
    if v_kind = 'support' then raise exception 'support_call_unsupported'; end if;
    if v_kind <> 'direct' then raise exception 'group_call_unsupported'; end if;
    select user_id into v_peer from public.conversation_members where conversation_id = p_conversation and user_id <> v_me limit 1;
    if v_peer is null or not public.chat_peer_ok(v_peer) then raise exception 'chat_not_allowed'; end if;
    perform public.expire_ringing_calls();
    update public.calls set status = case when status = 'ringing' then 'cancelled' else 'ended' end, ended_at = now()
     where status in ('ringing', 'accepted') and v_me in (caller_id, callee_id);
    insert into public.calls (conversation_id, caller_id, callee_id, kind) values (p_conversation, v_me, v_peer, p_kind)
    returning * into c;
    if exists (select 1 from public.calls x where x.id <> c.id and x.status in ('ringing', 'accepted')
                and v_peer in (x.caller_id, x.callee_id) and x.created_at > now() - interval '4 hours') then
        update public.calls set status = 'busy', ended_at = now() where id = c.id returning * into c;
        perform public.call_log_message(c);
    end if;
    return c;
end $$;

-- ---------------------------------------------------------------------
-- 5. 拉黑与举报
-- ---------------------------------------------------------------------
create or replace function public.block_chat_user(p_user uuid) returns void
language plpgsql security definer set search_path = public as $$
begin
    if auth.uid() is null or p_user is null or p_user = auth.uid() or public.is_platform_user(p_user) then
        raise exception 'chat_not_allowed';
    end if;
    insert into public.chat_blocks (user_id, blocked_id) values (auth.uid(), p_user) on conflict do nothing;
    -- 结束双方之间未结束的通话
    update public.calls set status = case when status = 'ringing' then 'cancelled' else 'ended' end, ended_at = now()
     where status in ('ringing', 'accepted')
       and ((caller_id = auth.uid() and callee_id = p_user) or (caller_id = p_user and callee_id = auth.uid()));
end $$;

create or replace function public.unblock_chat_user(p_user uuid) returns void
language sql security definer set search_path = public as $$
    delete from public.chat_blocks where user_id = auth.uid() and blocked_id = p_user;
$$;

create or replace function public.my_blocked_users()
returns table (user_id uuid, full_name text, avatar_url text, blocked_at timestamptz)
language sql stable security definer set search_path = public as $$
    select p.id, p.full_name, p.avatar_url, b.created_at
      from public.chat_blocks b join public.profiles p on p.id = b.blocked_id
     where b.user_id = auth.uid() order by b.created_at desc;
$$;

-- 举报：可附一条讯息（必须是举报人能看到的），保存内容快照供平台审核
create or replace function public.report_chat(p_conversation uuid, p_user uuid, p_message uuid, p_reason text) returns uuid
language plpgsql security definer set search_path = public as $$
declare
    v_id uuid;
    v_snapshot jsonb := '{}';
    v_user uuid := p_user;
begin
    if auth.uid() is null then raise exception 'not_authenticated'; end if;
    if p_reason is null or length(btrim(p_reason)) = 0 then raise exception 'report_reason_required'; end if;
    if p_conversation is null or not public.is_conversation_member(p_conversation) then raise exception 'chat_not_allowed'; end if;
    if p_message is not null then
        select jsonb_build_object('kind', m.kind, 'body', m.body, 'attachment_path', m.attachment_path,
                                  'attachment_name', m.attachment_name, 'sender_id', m.sender_id, 'created_at', m.created_at),
               coalesce(v_user, m.sender_id)
          into v_snapshot, v_user
          from public.chat_messages m where m.id = p_message and m.conversation_id = p_conversation;
        if v_snapshot is null then raise exception 'chat_not_allowed'; end if;
    end if;
    if (select count(*) from public.chat_reports where reporter_id = auth.uid() and created_at > now() - interval '1 day') >= 20 then
        raise exception 'report_rate_limited';
    end if;
    insert into public.chat_reports (reporter_id, reported_user_id, conversation_id, message_id, reason, snapshot)
    values (auth.uid(), v_user, p_conversation, p_message, btrim(p_reason), coalesce(v_snapshot, '{}'))
    returning id into v_id;
    -- 通知全部平台管理员
    insert into public.notifications (user_id, kind, params, ref_id)
    select p.id, 'chat_report', jsonb_build_object('reason', left(btrim(p_reason), 200)), v_id
      from public.profiles p where p.role = 'admin' and p.company_id is null;
    return v_id;
end $$;

-- 平台处理举报
create or replace function public.chat_reports_admin()
returns table (id uuid, reporter_id uuid, reporter_name text, reported_user_id uuid, reported_name text,
               reported_code text, reason text, snapshot jsonb, status text, platform_note text, created_at timestamptz)
language sql stable security definer set search_path = public as $$
    select r.id, r.reporter_id, rp.full_name, r.reported_user_id, tp.full_name, tp.user_code,
           r.reason, r.snapshot, r.status, r.platform_note, r.created_at
      from public.chat_reports r
      left join public.profiles rp on rp.id = r.reporter_id
      left join public.profiles tp on tp.id = r.reported_user_id
     where public.is_admin()
     order by (r.status = 'open') desc, r.created_at desc
     limit 300;
$$;

create or replace function public.handle_chat_report(p_report uuid, p_status text, p_note text default null) returns void
language plpgsql security definer set search_path = public as $$
begin
    if not public.is_admin() then raise exception 'chat_not_allowed' using errcode = '42501'; end if;
    if p_status not in ('resolved', 'dismissed') then raise exception 'invalid_status'; end if;
    update public.chat_reports set status = p_status, platform_note = nullif(btrim(coalesce(p_note, '')), ''),
           handled_by = auth.uid(), handled_at = now()
     where id = p_report;
end $$;

revoke execute on function public.new_user_code(), public.profile_user_code() from public, anon, authenticated;
