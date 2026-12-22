-- =====================================================================
-- 站内聊天（单聊、群聊）、已送达 / 已读回执、附件、实时位置、通话信令
-- =====================================================================
-- * 只能和本公司成员聊天（老板、管理者、司机）；不同公司之间、平台管理员都看不到任何聊天。
-- * 成员资格每次都按 profiles.company_id 重新核对：离开公司后立即失去全部聊天的访问权。
-- * 讯息 id 由客户端生成（离线时先存本地，联网后补发；重复发送 on conflict 忽略），时间一律用服务器时间。
-- * 回执：每位成员的 last_delivered_at / last_read_at；讯息对发送者显示
--     时钟 = 还没发出（客户端本地）；1 勾 = 已到服务器；2 勾 = 其他成员都已收到；蓝色 2 勾 = 都已读。
-- * 附件存私有 bucket “chat”，路径 <会话 id>/<讯息 id>/<文件名>，只有会话成员可上传 / 读取；单个文件上限 50MB。
-- * 通话：calls 表做呼叫信令（振铃 / 接听 / 拒绝 / 结束），音视频由腾讯云 TRTC 传输（另行接入）。

-- ---------------------------------------------------------------------
-- 1. 表
-- ---------------------------------------------------------------------
create table public.conversations (
    id               uuid primary key default gen_random_uuid(),
    company_id       uuid not null references public.companies (id) on delete cascade,
    kind             text not null check (kind in ('direct', 'group')),
    title            text check (title is null or length(btrim(title)) between 1 and 60),
    direct_key       text unique,
    created_by       uuid references public.profiles (id) on delete set null,
    created_at       timestamptz not null default now(),
    last_message_at  timestamptz,
    check ((kind = 'direct') = (direct_key is not null))
);
create index conversations_company on public.conversations (company_id, last_message_at desc nulls last);

create table public.conversation_members (
    conversation_id    uuid not null references public.conversations (id) on delete cascade,
    user_id            uuid not null references public.profiles (id) on delete cascade,
    role               text not null default 'member' check (role in ('owner', 'member')),
    joined_at          timestamptz not null default now(),
    last_delivered_at  timestamptz not null default now(),
    last_read_at       timestamptz not null default now(),
    primary key (conversation_id, user_id)
);
create index conversation_members_user on public.conversation_members (user_id);

create table public.chat_messages (
    id               uuid primary key,
    conversation_id  uuid not null references public.conversations (id) on delete cascade,
    sender_id        uuid references public.profiles (id) on delete set null,
    kind             text not null check (kind in ('text', 'image', 'video', 'audio', 'file', 'location', 'live_location', 'call')),
    body             text check (body is null or length(body) <= 4000),
    attachment_path  text,
    attachment_name  text check (attachment_name is null or length(attachment_name) <= 255),
    attachment_size  bigint check (attachment_size is null or attachment_size between 0 and 52428800),
    attachment_mime  text,
    duration_ms      int check (duration_ms is null or duration_ms between 0 and 86400000),
    width            int,
    height           int,
    waveform         smallint[] check (waveform is null or cardinality(waveform) <= 120),
    lat              double precision check (lat is null or lat between -90 and 90),
    lng              double precision check (lng is null or lng between -180 and 180),
    place_name       text check (place_name is null or length(place_name) <= 200),
    live_until       timestamptz,
    metadata         jsonb not null default '{}',
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now(),
    check (kind not in ('location', 'live_location') or (lat is not null and lng is not null)),
    check (kind not in ('image', 'video', 'audio', 'file') or attachment_path is not null),
    check (kind <> 'text' or length(btrim(coalesce(body, ''))) > 0)
);
create index chat_messages_conversation on public.chat_messages (conversation_id, created_at desc);

create table public.calls (
    id               uuid primary key default gen_random_uuid(),
    conversation_id  uuid not null references public.conversations (id) on delete cascade,
    caller_id        uuid not null references public.profiles (id) on delete cascade,
    callee_id        uuid not null references public.profiles (id) on delete cascade,
    kind             text not null check (kind in ('voice', 'video')),
    status           text not null default 'ringing'
                     check (status in ('ringing', 'accepted', 'declined', 'missed', 'cancelled', 'ended', 'busy')),
    room_id          bigint generated always as identity,
    created_at       timestamptz not null default now(),
    answered_at      timestamptz,
    ended_at         timestamptz
);
create index calls_callee_active on public.calls (callee_id) where status in ('ringing', 'accepted');
create index calls_caller_active on public.calls (caller_id) where status in ('ringing', 'accepted');

alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.chat_messages enable row level security;
alter table public.calls enable row level security;
revoke all on public.conversations, public.conversation_members, public.chat_messages, public.calls from public, anon, authenticated;
grant select on public.conversations, public.conversation_members, public.calls to authenticated;
grant select, insert on public.chat_messages to authenticated;

-- ---------------------------------------------------------------------
-- 2. 成员资格（每次都核对仍属同一公司）
-- ---------------------------------------------------------------------
create or replace function public.is_conversation_member(p_conversation uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (
        select 1
          from public.conversation_members m
          join public.conversations c on c.id = m.conversation_id
          join public.profiles p on p.id = m.user_id
         where m.conversation_id = p_conversation
           and m.user_id = auth.uid()
           and p.company_id is not null
           and p.company_id = c.company_id);
$$;

-- 可以聊天的人：同一公司的老板、管理者、司机
create or replace function public.chat_peer_ok(p_user uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select p_user <> auth.uid() and exists (
        select 1 from public.profiles me, public.profiles p
         where me.id = auth.uid() and p.id = p_user
           and me.company_id is not null and p.company_id = me.company_id
           and (p.role = 'driver' or (p.role = 'admin' and p.company_role is not null)));
$$;

create policy conversations_select on public.conversations for select to authenticated
    using (public.is_conversation_member(id));
create policy conversation_members_select on public.conversation_members for select to authenticated
    using (public.is_conversation_member(conversation_id));
create policy chat_messages_select on public.chat_messages for select to authenticated
    using (public.is_conversation_member(conversation_id));
-- 客户端直接插入（离线补发）；通话记录只能由 RPC 写入；附件路径必须在本会话目录下
create policy chat_messages_insert on public.chat_messages for insert to authenticated
    with check (
        sender_id = auth.uid()
        and kind <> 'call'
        and public.is_conversation_member(conversation_id)
        and (attachment_path is null or attachment_path like conversation_id::text || '/' || id::text || '/%')
        and (kind <> 'live_location' or live_until between now() and now() + interval '8 hours 5 minutes')
    );
create policy calls_select on public.calls for select to authenticated
    using (auth.uid() in (caller_id, callee_id) and public.is_conversation_member(conversation_id));

-- ---------------------------------------------------------------------
-- 3. 触发器：服务器时间、会话最后讯息、发送者自己的回执
-- ---------------------------------------------------------------------
create or replace function public.chat_message_before_insert() returns trigger
language plpgsql set search_path = public as $$
begin
    new.created_at := now();
    new.updated_at := now();
    if new.kind <> 'live_location' then new.live_until := null; end if;
    if new.kind not in ('location', 'live_location') then new.lat := null; new.lng := null; new.place_name := null; end if;
    if new.kind not in ('image', 'video', 'audio', 'file') then
        new.attachment_path := null; new.attachment_name := null; new.attachment_size := null; new.attachment_mime := null;
    end if;
    return new;
end $$;
create trigger chat_message_before_insert before insert on public.chat_messages
    for each row execute function public.chat_message_before_insert();

create or replace function public.chat_message_after_insert() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    update public.conversations set last_message_at = new.created_at where id = new.conversation_id;
    if new.sender_id is not null then
        update public.conversation_members
           set last_read_at = greatest(last_read_at, new.created_at),
               last_delivered_at = greatest(last_delivered_at, new.created_at)
         where conversation_id = new.conversation_id and user_id = new.sender_id;
    end if;
    return null;
end $$;
create trigger chat_message_after_insert after insert on public.chat_messages
    for each row execute function public.chat_message_after_insert();

-- 换公司 / 离开公司：退出原公司的全部会话
create or replace function public.chat_cleanup_on_company_change() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if old.company_id is distinct from new.company_id and old.company_id is not null then
        delete from public.conversation_members m using public.conversations c
         where c.id = m.conversation_id and c.company_id = old.company_id and m.user_id = new.id;
    end if;
    return null;
end $$;
create trigger chat_cleanup_on_company_change after update of company_id on public.profiles
    for each row execute function public.chat_cleanup_on_company_change();

-- ---------------------------------------------------------------------
-- 4. 会话 RPC
-- ---------------------------------------------------------------------
-- 可选的联系人（本公司其他成员）
create or replace function public.chat_contacts()
returns table (user_id uuid, full_name text, avatar_url text, member_kind text)
language sql stable security definer set search_path = public as $$
    select p.id, p.full_name, p.avatar_url,
           case when p.role = 'driver' then 'driver' else p.company_role end
      from public.profiles p
     where public.chat_peer_ok(p.id)
     order by case when p.role = 'driver' then 2 when p.company_role = 'owner' then 0 else 1 end, p.full_name;
$$;

-- 单聊：已存在则返回原会话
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
        values (public.my_company_id(), 'direct', v_key, v_me)
        on conflict (direct_key) do nothing
        returning id into v_id;
        if v_id is null then select id into v_id from public.conversations where direct_key = v_key; end if;
    end if;
    -- 两人都在（之前离开过公司又回来时补回）
    insert into public.conversation_members (conversation_id, user_id) values (v_id, v_me), (v_id, p_user)
    on conflict do nothing;
    return v_id;
end $$;

create or replace function public.create_group_chat(p_title text, p_members uuid[]) returns uuid
language plpgsql security definer set search_path = public as $$
declare
    v_me uuid := auth.uid();
    v_id uuid;
    v_user uuid;
begin
    if v_me is null then raise exception 'not_authenticated'; end if;
    if p_title is null or length(btrim(p_title)) = 0 then raise exception 'group_title_required'; end if;
    if coalesce(cardinality(p_members), 0) = 0 then raise exception 'group_members_required'; end if;
    if cardinality(p_members) > 200 then raise exception 'group_too_large'; end if;
    foreach v_user in array p_members loop
        if v_user <> v_me and not public.chat_peer_ok(v_user) then raise exception 'chat_not_allowed'; end if;
    end loop;
    insert into public.conversations (company_id, kind, title, created_by)
    values (public.my_company_id(), 'group', btrim(p_title), v_me) returning id into v_id;
    insert into public.conversation_members (conversation_id, user_id, role) values (v_id, v_me, 'owner');
    insert into public.conversation_members (conversation_id, user_id)
    select v_id, u from unnest(p_members) u where u <> v_me on conflict do nothing;
    return v_id;
end $$;

create or replace function public.add_group_members(p_conversation uuid, p_members uuid[]) returns void
language plpgsql security definer set search_path = public as $$
declare v_user uuid;
begin
    if not public.is_conversation_member(p_conversation)
       or not exists (select 1 from public.conversations where id = p_conversation and kind = 'group') then
        raise exception 'chat_not_allowed';
    end if;
    foreach v_user in array coalesce(p_members, '{}') loop
        if not public.chat_peer_ok(v_user) then raise exception 'chat_not_allowed'; end if;
    end loop;
    insert into public.conversation_members (conversation_id, user_id)
    select p_conversation, u from unnest(p_members) u on conflict do nothing;
end $$;

create or replace function public.rename_group_chat(p_conversation uuid, p_title text) returns void
language plpgsql security definer set search_path = public as $$
begin
    if p_title is null or length(btrim(p_title)) = 0 then raise exception 'group_title_required'; end if;
    if not public.is_conversation_member(p_conversation) then raise exception 'chat_not_allowed'; end if;
    update public.conversations set title = btrim(p_title) where id = p_conversation and kind = 'group';
end $$;

create or replace function public.leave_group_chat(p_conversation uuid) returns void
language plpgsql security definer set search_path = public as $$
begin
    if not exists (select 1 from public.conversations where id = p_conversation and kind = 'group') then
        raise exception 'chat_not_allowed';
    end if;
    delete from public.conversation_members where conversation_id = p_conversation and user_id = auth.uid();
end $$;

-- 聊天列表：对方 / 群名、最后一条讯息、未读数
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
             where u.conversation_id = c.id and u.created_at > m.last_read_at
               and u.sender_id is distinct from auth.uid())
      from public.conversation_members m
      join public.conversations c on c.id = m.conversation_id
      join public.profiles me on me.id = m.user_id and me.company_id = c.company_id
      left join lateral (
            select p.id, p.full_name, p.avatar_url from public.conversation_members o
              join public.profiles p on p.id = o.user_id
             where c.kind = 'direct' and o.conversation_id = c.id and o.user_id <> auth.uid()
             limit 1) peer on true
      left join lateral (
            select l.kind, l.body, l.sender_id from public.chat_messages l
             where l.conversation_id = c.id order by l.created_at desc limit 1) last on true
      left join public.profiles ls on ls.id = last.sender_id
     where m.user_id = auth.uid()
     order by coalesce(c.last_message_at, c.created_at) desc;
$$;

-- 回执：已读（本会话）与已送达（全部会话，App 收到讯息时调用）
create or replace function public.mark_conversation_read(p_conversation uuid) returns void
language sql security definer set search_path = public as $$
    update public.conversation_members set last_read_at = now(), last_delivered_at = now()
     where conversation_id = p_conversation and user_id = auth.uid() and public.is_conversation_member(p_conversation);
$$;

create or replace function public.mark_chats_delivered() returns void
language sql security definer set search_path = public as $$
    update public.conversation_members set last_delivered_at = now() where user_id = auth.uid();
$$;

-- ---------------------------------------------------------------------
-- 5. 实时位置（发送者在共享期内更新坐标；可提前停止）
-- ---------------------------------------------------------------------
create or replace function public.update_live_location(p_message uuid, p_lat double precision, p_lng double precision) returns boolean
language plpgsql security definer set search_path = public as $$
declare v_count int;
begin
    update public.chat_messages set lat = p_lat, lng = p_lng, updated_at = now()
     where id = p_message and sender_id = auth.uid() and kind = 'live_location' and live_until > now()
       and public.is_conversation_member(conversation_id);
    get diagnostics v_count = row_count;
    return v_count > 0;
end $$;

create or replace function public.stop_live_location(p_message uuid) returns void
language sql security definer set search_path = public as $$
    update public.chat_messages set live_until = now(), updated_at = now()
     where id = p_message and sender_id = auth.uid() and kind = 'live_location' and live_until > now();
$$;

-- ---------------------------------------------------------------------
-- 6. 通话信令
-- ---------------------------------------------------------------------
create or replace function public.call_log_message(c public.calls) returns void
language plpgsql security definer set search_path = public as $$
begin
    insert into public.chat_messages (id, conversation_id, sender_id, kind, duration_ms, metadata)
    values (gen_random_uuid(), c.conversation_id, c.caller_id, 'call',
            case when c.answered_at is not null and c.ended_at is not null
                 then (extract(epoch from c.ended_at - c.answered_at) * 1000)::int end,
            jsonb_build_object('call_id', c.id, 'call_kind', c.kind, 'status', c.status));
end $$;

-- 振铃超过 45 秒自动记为未接
create or replace function public.expire_ringing_calls() returns void
language plpgsql security definer set search_path = public as $$
declare c public.calls;
begin
    for c in update public.calls set status = 'missed', ended_at = now()
              where status = 'ringing' and created_at < now() - interval '45 seconds'
                and auth.uid() in (caller_id, callee_id)
              returning * loop
        perform public.call_log_message(c);
    end loop;
end $$;

create or replace function public.start_call(p_conversation uuid, p_kind text) returns public.calls
language plpgsql security definer set search_path = public as $$
declare
    v_me uuid := auth.uid();
    v_peer uuid;
    c public.calls;
begin
    if p_kind not in ('voice', 'video') then raise exception 'invalid_call_kind'; end if;
    if not public.is_conversation_member(p_conversation) then raise exception 'chat_not_allowed'; end if;
    if (select kind from public.conversations where id = p_conversation) <> 'direct' then raise exception 'group_call_unsupported'; end if;
    select user_id into v_peer from public.conversation_members where conversation_id = p_conversation and user_id <> v_me limit 1;
    if v_peer is null or not public.chat_peer_ok(v_peer) then raise exception 'chat_not_allowed'; end if;
    perform public.expire_ringing_calls();
    -- 自己还有未结束的通话就先结束
    update public.calls set status = case when status = 'ringing' then 'cancelled' else 'ended' end, ended_at = now()
     where status in ('ringing', 'accepted') and v_me in (caller_id, callee_id);
    insert into public.calls (conversation_id, caller_id, callee_id, kind) values (p_conversation, v_me, v_peer, p_kind)
    returning * into c;
    -- 对方正在通话中：直接记为忙线
    if exists (select 1 from public.calls x where x.id <> c.id and x.status in ('ringing', 'accepted')
                and v_peer in (x.caller_id, x.callee_id) and x.created_at > now() - interval '4 hours') then
        update public.calls set status = 'busy', ended_at = now() where id = c.id returning * into c;
        perform public.call_log_message(c);
    end if;
    return c;
end $$;

create or replace function public.answer_call(p_call uuid) returns public.calls
language plpgsql security definer set search_path = public as $$
declare c public.calls;
begin
    update public.calls set status = 'accepted', answered_at = now()
     where id = p_call and callee_id = auth.uid() and status = 'ringing' and created_at > now() - interval '45 seconds'
    returning * into c;
    if c.id is null then raise exception 'call_not_ringing'; end if;
    return c;
end $$;

-- 结束：主叫振铃中挂断 = 取消；被叫振铃中挂断 = 拒绝；接通后任一方挂断 = 结束
create or replace function public.end_call(p_call uuid) returns public.calls
language plpgsql security definer set search_path = public as $$
declare c public.calls;
begin
    update public.calls
       set status = case when status = 'accepted' then 'ended'
                         when caller_id = auth.uid() then 'cancelled'
                         else 'declined' end,
           ended_at = now()
     where id = p_call and auth.uid() in (caller_id, callee_id) and status in ('ringing', 'accepted')
    returning * into c;
    if c.id is not null then perform public.call_log_message(c); end if;
    return c;
end $$;

-- 来电（App 启动 / 回到前台时检查；平时靠 Realtime 推送）
create or replace function public.my_incoming_call() returns setof public.calls
language sql security definer set search_path = public as $$
    select * from public.calls
     where callee_id = auth.uid() and status = 'ringing' and created_at > now() - interval '45 seconds'
       and public.is_conversation_member(conversation_id)
     order by created_at desc limit 1;
$$;

revoke execute on function public.call_log_message(public.calls) from public, anon, authenticated;
revoke execute on function public.chat_message_after_insert() from public, anon, authenticated;
revoke execute on function public.chat_cleanup_on_company_change() from public, anon, authenticated;

-- ---------------------------------------------------------------------
-- 7. 附件存储（私有 bucket，会话成员才能上传 / 读取，单个文件 50MB）
-- ---------------------------------------------------------------------
insert into storage.buckets (id, name, public, file_size_limit)
values ('chat', 'chat', false, 52428800)
on conflict (id) do update set public = false, file_size_limit = 52428800;

create or replace function public.chat_path_allowed(p_name text) returns boolean
language plpgsql stable security definer set search_path = public as $$
declare v_conversation uuid;
begin
    begin
        v_conversation := (string_to_array(p_name, '/'))[1]::uuid;
    exception when others then
        return false;
    end;
    return cardinality(string_to_array(p_name, '/')) >= 3 and public.is_conversation_member(v_conversation);
end $$;

create policy chat_objects_insert on storage.objects for insert to authenticated
    with check (bucket_id = 'chat' and public.chat_path_allowed(name));
create policy chat_objects_select on storage.objects for select to authenticated
    using (bucket_id = 'chat' and public.chat_path_allowed(name));

-- ---------------------------------------------------------------------
-- 8. Realtime：新讯息、回执变化、实时位置、来电
-- ---------------------------------------------------------------------
alter publication supabase_realtime add table public.chat_messages, public.conversation_members, public.calls, public.conversations;
