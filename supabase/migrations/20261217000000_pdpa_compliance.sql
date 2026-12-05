-- =====================================================================
-- 马来西亚合规整理：PDPA 2010 及《个人资料保护（修订）法令 2024》（2025 年分阶段生效）
-- =====================================================================
-- 1. 安全加固：未登录（anon）不能调用任何数据库函数；函数固定 search_path；以后新建的函数默认也不给 anon。
-- 2. 资料保护主任（DPO）与平台联系方式：platform_settings（App 内与隐私政策引用）。
-- 3. 个人资料权利请求（查阅、更正、删除、资料可携、撤回同意、其他）：privacy_requests，21 天内答复（PDPA 第 31 条）。
-- 4. 资料可携 / 查阅：export_my_data() 一次导出本人资料（JSON）。
-- 5. 注销账号：平台处理删除请求时匿名化个人资料，删除聊天、证件文件；法定须保留的订单 / 财务 / 操作日志保留 7 年
--    （《1967 年所得税法令》第 82 条、《2016 年公司法令》第 245 条），只保留匿名化后的记录。
-- 6. 保存期限表 data_retention_policies + 每日自动清理 purge_expired_data()（pg_cron）。
-- 7. 资料外泄事件登记 data_breach_incidents：记录发现时间、通报专员 / 当事人时间（通报期限按指引，默认 72 小时）。
-- 平台管理员只能看到请求、事件与 DPO 设置，看不到用户之间的聊天（沿用聊天规则）。

-- ---------------------------------------------------------------------
-- 1. 安全加固
-- ---------------------------------------------------------------------
-- 1a. 函数固定 search_path（防止通过同名对象劫持）
do $$
declare r record;
begin
    for r in
        select p.oid::regprocedure as sig
          from pg_proc p join pg_namespace n on n.oid = p.pronamespace
         where n.nspname = 'public' and p.prokind = 'f' and p.proconfig is null
           and not exists (select 1 from pg_depend d where d.objid = p.oid and d.deptype = 'e')
    loop
        execute format('alter function %s set search_path = public, extensions', r.sig);
    end loop;
end $$;

-- 1b. 未登录不能调用函数：先把 PUBLIC 的默认执行权转给 authenticated，再收回 PUBLIC / anon；
--     触发器函数只由触发器调用，连 authenticated 也收回。
do $$
declare r record;
begin
    for r in
        select p.oid::regprocedure as sig, p.prorettype = 'trigger'::regtype as is_trigger
          from pg_proc p join pg_namespace n on n.oid = p.pronamespace
         where n.nspname = 'public' and p.prokind = 'f'
           and not exists (select 1 from pg_depend d where d.objid = p.oid and d.deptype = 'e')
    loop
        if r.is_trigger then
            execute format('revoke execute on function %s from public, anon, authenticated', r.sig);
        else
            if has_function_privilege('public', r.sig, 'execute') then
                execute format('grant execute on function %s to authenticated', r.sig);
            end if;
            execute format('revoke execute on function %s from public, anon', r.sig);
        end if;
    end loop;
end $$;

-- 服务端（Edge Functions 的 service_role）保留全部函数的执行权
do $$
begin
    if exists (select 1 from pg_roles where rolname = 'service_role') then
        execute 'grant execute on all functions in schema public to service_role';
    end if;
end $$;

-- 1c. 以后新建的函数默认不给 PUBLIC / anon
--     （按 schema 的默认权限只能“追加”，收回 PUBLIC 的全局默认执行权要用不带 IN SCHEMA 的写法）
alter default privileges revoke execute on functions from public;
do $$
begin
    alter default privileges in schema public revoke execute on functions from anon;
    if exists (select 1 from pg_roles where rolname = 'postgres') then
        alter default privileges for role postgres revoke execute on functions from public;
        alter default privileges for role postgres in schema public revoke execute on functions from anon;
    end if;
exception when others then
    raise notice '默认权限调整失败：%', sqlerrm;
end $$;

-- ---------------------------------------------------------------------
-- 2. 资料使用者（平台）与资料保护主任（DPO）联系方式
-- ---------------------------------------------------------------------
create table public.platform_settings (
    id               int primary key default 1 check (id = 1),
    controller_name  text not null,
    registration_no  text,
    address          text,
    dpo_name         text,
    dpo_email        text not null,
    dpo_phone        text,
    privacy_email    text not null,
    data_location    text not null,
    updated_by       uuid references public.profiles (id) on delete set null,
    updated_at       timestamptz not null default now()
);
alter table public.platform_settings enable row level security;
revoke all on public.platform_settings from public, anon, authenticated;
insert into public.platform_settings (controller_name, dpo_email, privacy_email, data_location)
values ('Stellar Elite Enterprise', 'info@stellartechstudio.com', 'info@stellartechstudio.com',
        'Supabase（AWS 新加坡区域 ap-southeast-1）');

-- 未登录也能看（隐私政策、注册页引用）
create or replace function public.privacy_contact()
returns table (controller_name text, registration_no text, address text, dpo_name text, dpo_email text, dpo_phone text,
               privacy_email text, data_location text, updated_at timestamptz)
language sql stable security definer set search_path = public as $$
    select controller_name, registration_no, address, dpo_name, dpo_email, dpo_phone, privacy_email, data_location, updated_at
      from platform_settings where id = 1;
$$;
grant execute on function public.privacy_contact() to anon, authenticated;

create or replace function public.update_privacy_contact(
    p_controller_name text, p_registration_no text, p_address text, p_dpo_name text, p_dpo_email text,
    p_dpo_phone text, p_privacy_email text, p_data_location text) returns void
language plpgsql security definer set search_path = public as $$
begin
    if not public.is_admin() then raise exception 'no_permission' using errcode = '42501'; end if;
    if coalesce(btrim(p_controller_name), '') = '' or not public.valid_email(p_dpo_email) or not public.valid_email(p_privacy_email) then
        raise exception 'invalid_privacy_contact';
    end if;
    update platform_settings
       set controller_name = btrim(p_controller_name), registration_no = nullif(btrim(coalesce(p_registration_no, '')), ''),
           address = nullif(btrim(coalesce(p_address, '')), ''), dpo_name = nullif(btrim(coalesce(p_dpo_name, '')), ''),
           dpo_email = lower(btrim(p_dpo_email)), dpo_phone = nullif(btrim(coalesce(p_dpo_phone, '')), ''),
           privacy_email = lower(btrim(p_privacy_email)),
           data_location = coalesce(nullif(btrim(coalesce(p_data_location, '')), ''), data_location),
           updated_by = auth.uid(), updated_at = now()
     where id = 1;
end $$;
revoke execute on function public.update_privacy_contact(text, text, text, text, text, text, text, text) from public, anon;
grant execute on function public.update_privacy_contact(text, text, text, text, text, text, text, text) to authenticated;

-- ---------------------------------------------------------------------
-- 3. 保存期限（对外公示，App“隐私与个人资料”显示）
-- ---------------------------------------------------------------------
create table public.data_retention_policies (
    category     text primary key,
    sort         int not null,
    title_zh     text not null,
    title_en     text not null,
    title_ms     text not null,
    retention_zh text not null,
    retention_en text not null,
    retention_ms text not null,
    legal_basis  text not null
);
alter table public.data_retention_policies enable row level security;
revoke all on public.data_retention_policies from public, anon, authenticated;
grant select on public.data_retention_policies to anon, authenticated;
create policy data_retention_policies_read on public.data_retention_policies for select to anon, authenticated using (true);

insert into public.data_retention_policies values
 ('account', 10, '账号资料（姓名、手机号、邮箱）', 'Account details (name, phone, email)', 'Butiran akaun (nama, telefon, e-mel)',
  '账号存续期间；注销后匿名化', 'While the account exists; anonymised on deletion', 'Selagi akaun wujud; dianonimkan apabila dipadam',
  'PDPA s.10 保存原则'),
 ('kyc', 20, '身份认证资料与证件照片（KYC、企业资料、车辆证件）', 'Verification data and document photos (KYC, company profile, vehicle papers)',
  'Data pengesahan dan foto dokumen (KYC, profil syarikat, dokumen kenderaan)',
  '账号存续期间；注销或证件被替换后删除', 'While the account exists; deleted on account deletion or when replaced',
  'Selagi akaun wujud; dipadam apabila akaun dipadam atau dokumen diganti', 'PDPA s.10；APAD / JPJ 对运营方的核查要求由企业承担'),
 ('orders', 30, '订单、行程台账、收款与费用记录', 'Bookings, trip records, payments and expenses', 'Tempahan, rekod perjalanan, bayaran dan perbelanjaan',
  '7 年（注销后匿名化保留）', '7 years (kept anonymised after account deletion)', '7 tahun (disimpan tanpa nama selepas akaun dipadam)',
  'Income Tax Act 1967 s.82；Companies Act 2016 s.245'),
 ('audit', 40, '操作日志', 'Audit log', 'Log audit', '7 年', '7 years', '7 tahun', 'Companies Act 2016 s.245；PDPA s.9 安全原则'),
 ('consents', 50, '协议同意记录', 'Consent records', 'Rekod persetujuan', '7 年', '7 years', '7 tahun', 'PDPA s.6 同意的举证'),
 ('chat', 60, '聊天讯息与附件', 'Chat messages and attachments', 'Mesej sembang dan lampiran',
  '会话存续期间；注销账号时删除本人发送的讯息', 'While the chat exists; your sent messages are deleted with your account',
  'Selagi sembang wujud; mesej anda dipadam bersama akaun', 'PDPA s.10'),
 ('location', 70, '司机实时位置', 'Driver live location', 'Lokasi langsung pemandu',
  '只在上班时上报，下班即清除；共享实时位置到期即停止', 'Reported only while on duty and cleared at sign-off; live sharing stops when it expires',
  'Dilaporkan semasa bertugas sahaja dan dipadam apabila tamat; perkongsian langsung berhenti apabila tamat tempoh', 'PDPA s.6 / s.10'),
 ('calls', 80, '通话记录（不含录音）', 'Call records (no recordings)', 'Rekod panggilan (tiada rakaman)', '2 年', '2 years', '2 tahun', 'PDPA s.10'),
 ('notifications', 90, '站内通知', 'In-app notifications', 'Pemberitahuan dalam aplikasi', '已读 1 年；未读 2 年', 'Read: 1 year; unread: 2 years',
  'Dibaca: 1 tahun; belum dibaca: 2 tahun', 'PDPA s.10'),
 ('lookups', 100, '查找记录与识别次数（用户号 / 手机号查找、证件识别）', 'Lookup and OCR usage records', 'Rekod carian dan penggunaan OCR',
  '查找记录 90 天；次数统计 30 天', 'Lookups: 90 days; usage counters: 30 days', 'Carian: 90 hari; kiraan penggunaan: 30 hari', 'PDPA s.10'),
 ('privacy_requests', 110, '个人资料权利请求与外泄事件记录', 'Data-rights requests and breach records', 'Permintaan hak data dan rekod pelanggaran',
  '7 年', '7 years', '7 tahun', 'PDPA s.12B 通报义务的举证');

-- ---------------------------------------------------------------------
-- 4. 个人资料权利请求
-- ---------------------------------------------------------------------
create table public.privacy_requests (
    id           uuid primary key default gen_random_uuid(),
    user_id      uuid references public.profiles (id) on delete set null,
    kind         text not null check (kind in ('access', 'correction', 'deletion', 'portability', 'withdraw_consent', 'other')),
    details      text check (details is null or length(details) <= 2000),
    status       text not null default 'pending' check (status in ('pending', 'processing', 'completed', 'rejected')),
    response     text check (response is null or length(response) <= 2000),
    created_at   timestamptz not null default now(),
    due_at       timestamptz not null default now() + interval '21 days',
    handled_by   uuid references public.profiles (id) on delete set null,
    handled_at   timestamptz
);
create index privacy_requests_user on public.privacy_requests (user_id, created_at desc);
create index privacy_requests_open on public.privacy_requests (due_at) where status in ('pending', 'processing');
alter table public.privacy_requests enable row level security;
revoke all on public.privacy_requests from public, anon, authenticated;
grant select on public.privacy_requests to authenticated;
create policy privacy_requests_select on public.privacy_requests for select to authenticated
    using (user_id = auth.uid() or public.is_admin());

create or replace function public.submit_privacy_request(p_kind text, p_details text) returns uuid
language plpgsql security definer set search_path = public as $$
declare v_id uuid;
begin
    if auth.uid() is null then raise exception 'not_authenticated'; end if;
    if p_kind not in ('access', 'correction', 'deletion', 'portability', 'withdraw_consent', 'other') then raise exception 'invalid_kind'; end if;
    if exists (select 1 from privacy_requests where user_id = auth.uid() and kind = p_kind and status in ('pending', 'processing')) then
        raise exception 'privacy_request_open';
    end if;
    insert into privacy_requests (user_id, kind, details) values (auth.uid(), p_kind, nullif(btrim(coalesce(p_details, '')), ''))
    returning id into v_id;
    insert into notifications (user_id, kind, params, ref_id)
    select p.id, 'privacy_request', jsonb_build_object('kind', p_kind), v_id
      from profiles p where p.role = 'admin' and p.company_id is null;
    return v_id;
end $$;

create or replace function public.cancel_privacy_request(p_id uuid) returns void
language sql security definer set search_path = public as $$
    update privacy_requests set status = 'rejected', response = '用户撤回', handled_at = now()
     where id = p_id and user_id = auth.uid() and status = 'pending';
$$;

-- 平台：全部请求（含申请人联系方式，便于核实身份）
create or replace function public.privacy_requests_admin()
returns table (id uuid, user_id uuid, user_name text, user_code text, user_email text, user_phone text, user_role text,
               kind text, details text, status text, response text, created_at timestamptz, due_at timestamptz, handled_at timestamptz)
language sql stable security definer set search_path = public as $$
    select r.id, r.user_id, p.full_name, p.user_code, u.email::text, p.phone, p.role,
           r.kind, r.details, r.status, r.response, r.created_at, r.due_at, r.handled_at
      from privacy_requests r
      left join profiles p on p.id = r.user_id
      left join auth.users u on u.id = r.user_id
     where public.is_admin()
     order by (r.status in ('pending', 'processing')) desc, r.due_at
     limit 500;
$$;

create or replace function public.handle_privacy_request(p_id uuid, p_status text, p_response text) returns void
language plpgsql security definer set search_path = public as $$
declare r privacy_requests;
begin
    if not public.is_admin() then raise exception 'no_permission' using errcode = '42501'; end if;
    if p_status not in ('processing', 'completed', 'rejected') then raise exception 'invalid_status'; end if;
    if p_status = 'rejected' and coalesce(btrim(p_response), '') = '' then raise exception 'privacy_reason_required'; end if;
    update privacy_requests set status = p_status, response = nullif(btrim(coalesce(p_response, '')), ''),
           handled_by = auth.uid(), handled_at = case when p_status = 'processing' then handled_at else now() end
     where id = p_id returning * into r;
    if r.id is null then raise exception 'not_found'; end if;
    if p_status <> 'processing' then
        perform public.notify(r.user_id, 'privacy_request_handled',
            jsonb_build_object('kind', r.kind, 'status', p_status, 'note', r.response), r.id);
    end if;
end $$;

-- ---------------------------------------------------------------------
-- 5. 导出本人资料（查阅 / 资料可携）
-- ---------------------------------------------------------------------
create or replace function public.export_my_data() returns jsonb
language plpgsql stable security definer set search_path = public as $$
declare
    v_me uuid := auth.uid();
begin
    if v_me is null then raise exception 'not_authenticated'; end if;
    return jsonb_build_object(
        'generated_at', now(),
        'controller', (select to_jsonb(c) from public.privacy_contact() c),
        'account', (select jsonb_build_object('email', u.email, 'created_at', to_jsonb(u) -> 'created_at', 'last_sign_in_at', to_jsonb(u) -> 'last_sign_in_at')
                      from auth.users u where u.id = v_me),
        'profile', (select to_jsonb(p) - 'avatar_url' from profiles p where p.id = v_me),
        'kyc', (select to_jsonb(k) - 'reviewed_by' from kyc_profiles k where k.user_id = v_me),
        'driver', (select to_jsonb(d) - 'hr_note' - 'department_id' - 'branch_id' from drivers d where d.id = v_me),
        'verification_documents', (select coalesce(jsonb_agg(jsonb_build_object('kind', v.kind, 'mime_type', v.mime_type,
                                        'size_bytes', v.size_bytes, 'uploaded_at', v.uploaded_at) order by v.uploaded_at), '[]')
                                     from verification_documents v where v.subject = 'kyc' and v.subject_id = v_me),
        'consents', (select coalesce(jsonb_agg(jsonb_build_object('doc', l.doc_code, 'version', l.doc_version, 'accepted_at', l.accepted_at)
                                     order by l.accepted_at), '[]') from legal_consents l where l.user_id = v_me),
        'bookings_as_passenger', (select coalesce(jsonb_agg(jsonb_build_object('order_no', o.order_no, 'status', o.status,
                                        'pickup', o.pickup_address, 'dropoff', o.dropoff_address, 'scheduled_at', o.scheduled_at,
                                        'price', coalesce(o.agreed_price, o.final_fare, o.estimated_fare), 'currency', o.currency,
                                        'created_at', o.created_at) order by o.created_at), '[]')
                                    from orders o where o.passenger_id = v_me),
        'trips_as_driver', (select coalesce(jsonb_agg(jsonb_build_object('order_no', o.order_no, 'status', o.status,
                                   'pickup', o.pickup_address, 'dropoff', o.dropoff_address, 'scheduled_at', o.scheduled_at,
                                   'actual_start_at', o.actual_start_at, 'actual_end_at', o.actual_end_at,
                                   'odometer_start', o.odometer_start, 'odometer_end', o.odometer_end,
                                   'toll_fee', o.toll_fee, 'fuel_fee', o.fuel_fee, 'parking_fee', o.parking_fee, 'other_fee', o.other_fee,
                                   'trip_note', o.trip_note) order by o.created_at), '[]')
                              from orders o where o.driver_id = v_me),
        'shifts', (select coalesce(jsonb_agg(jsonb_build_object('date', s.shift_date, 'start', s.start_time, 'end', s.end_time, 'note', s.note)
                                   order by s.shift_date), '[]') from driver_shifts s where s.driver_id = v_me),
        'expenses', (select coalesce(jsonb_agg(jsonb_build_object('date', e.expense_date, 'category', e.category, 'amount', e.amount,
                                     'currency', e.currency, 'description', e.description, 'status', e.status) order by e.expense_date), '[]')
                       from company_expenses e where e.submitted_by = v_me or e.driver_id = v_me),
        'chat_messages_sent', (select coalesce(jsonb_agg(jsonb_build_object('conversation', m.conversation_id, 'kind', m.kind,
                                       'body', m.body, 'attachment', m.attachment_name, 'lat', m.lat, 'lng', m.lng,
                                       'place', m.place_name, 'created_at', m.created_at) order by m.created_at), '[]')
                                 from (select * from chat_messages where sender_id = v_me order by created_at desc limit 20000) m),
        'blocked_users', (select coalesce(jsonb_agg(b.blocked_id), '[]') from chat_blocks b where b.user_id = v_me),
        'notifications', (select coalesce(jsonb_agg(jsonb_build_object('kind', n.kind, 'params', n.params, 'created_at', n.created_at,
                                          'read_at', n.read_at) order by n.created_at), '[]') from notifications n where n.user_id = v_me),
        'privacy_requests', (select coalesce(jsonb_agg(jsonb_build_object('kind', r.kind, 'status', r.status, 'created_at', r.created_at,
                                             'response', r.response) order by r.created_at), '[]') from privacy_requests r where r.user_id = v_me)
    );
end $$;

-- ---------------------------------------------------------------------
-- 6. 注销账号（平台处理删除请求）
-- ---------------------------------------------------------------------
-- 存储文件要经 Storage API 删除：先排队，由 Edge Function privacy-purge 执行
create table public.pending_file_deletions (
    bucket     text not null,
    path       text not null,
    queued_at  timestamptz not null default now(),
    primary key (bucket, path)
);
create table public.pending_auth_cleanups (
    user_id    uuid primary key,
    queued_at  timestamptz not null default now()
);
alter table public.pending_file_deletions enable row level security;
alter table public.pending_auth_cleanups enable row level security;
revoke all on public.pending_file_deletions, public.pending_auth_cleanups from public, anon, authenticated;

create or replace function public.process_account_deletion(p_request uuid) returns void
language plpgsql security definer set search_path = public as $$
declare
    r privacy_requests;
    v_user uuid;
begin
    if not public.is_admin() then raise exception 'no_permission' using errcode = '42501'; end if;
    select * into r from privacy_requests where id = p_request;
    if r.id is null or r.kind <> 'deletion' or r.status not in ('pending', 'processing') then raise exception 'invalid_request'; end if;
    v_user := r.user_id;
    if v_user is null then raise exception 'invalid_request'; end if;
    -- 仍在经营的企业老板：先结束订阅 / 转交，避免公司失去负责人
    if exists (select 1 from profiles p join companies c on c.id = p.company_id
                where p.id = v_user and p.company_role = 'owner' and c.status = 'active') then
        raise exception 'owner_has_active_company';
    end if;
    perform public.begin_system_op();

    -- 证件文件与记录
    insert into pending_file_deletions (bucket, path)
    select 'verification', v.storage_path from verification_documents v
     where v.subject = 'kyc' and v.subject_id = v_user
    on conflict do nothing;
    delete from verification_documents v where v.subject = 'kyc' and v.subject_id = v_user;
    delete from kyc_profiles where user_id = v_user;

    -- 聊天：本人发送的讯息与附件、会话成员资格、客服会话、拉黑与查找记录
    insert into pending_file_deletions (bucket, path)
    select 'chat', m.attachment_path from chat_messages m where m.sender_id = v_user and m.attachment_path is not null
    on conflict do nothing;
    delete from chat_messages where sender_id = v_user;
    delete from conversations where kind = 'support' and created_by = v_user;
    delete from conversation_members where user_id = v_user;
    delete from chat_blocks where user_id = v_user or blocked_id = v_user;
    delete from chat_lookups where user_id = v_user or target_id = v_user;
    update calls set status = 'ended', ended_at = now() where status in ('ringing', 'accepted') and v_user in (caller_id, callee_id);
    delete from notifications where user_id = v_user;

    -- 司机人事中的个人资料（订单与行程记录按法定期限匿名保留）
    update drivers set license_number = null, id_number = null, emergency_contact = null, hr_note = null,
           current_lat = null, current_lng = null, last_located_at = null, location_accuracy = null,
           location_speed = null, location_heading = null, online_status = 'offline', employment_status = 'resigned'
     where id = v_user;

    update profiles set full_name = '已注销用户', phone = null, avatar_url = null, company_id = null, company_role = null,
           phone_discoverable = false, preferred_language = null, preferred_theme = null
     where id = v_user;

    insert into pending_auth_cleanups (user_id) values (v_user) on conflict do nothing;
    update privacy_requests set status = 'completed', handled_by = auth.uid(), handled_at = now(),
           response = coalesce(response, '账号已注销：个人资料已匿名化，证件与聊天已删除；订单、财务与操作日志按法定期限匿名保留 7 年。')
     where id = p_request;
end $$;

-- ---------------------------------------------------------------------
-- 7. 资料外泄事件登记（PDPA s.12B）
-- ---------------------------------------------------------------------
create table public.data_breach_incidents (
    id                       uuid primary key default gen_random_uuid(),
    title                    text not null check (length(btrim(title)) between 1 and 200),
    description              text check (description is null or length(description) <= 4000),
    detected_at              timestamptz not null,
    data_categories          text[] not null default '{}',
    affected_count           int check (affected_count is null or affected_count >= 0),
    significant_harm         boolean not null default false,
    commissioner_due_at      timestamptz not null,   -- 发现后 72 小时（由 save_breach_incident 计算）
    commissioner_notified_at timestamptz,
    subjects_notified_at     timestamptz,
    containment              text check (containment is null or length(containment) <= 4000),
    status                   text not null default 'open' check (status in ('open', 'contained', 'closed')),
    recorded_by              uuid references public.profiles (id) on delete set null,
    created_at               timestamptz not null default now(),
    updated_at               timestamptz not null default now()
);
alter table public.data_breach_incidents enable row level security;
revoke all on public.data_breach_incidents from public, anon, authenticated;
grant select on public.data_breach_incidents to authenticated;
create policy data_breach_incidents_select on public.data_breach_incidents for select to authenticated using (public.is_admin());

create or replace function public.save_breach_incident(
    p_id uuid, p_title text, p_description text, p_detected_at timestamptz, p_categories text[], p_affected int,
    p_significant boolean, p_commissioner_notified_at timestamptz, p_subjects_notified_at timestamptz,
    p_containment text, p_status text) returns uuid
language plpgsql security definer set search_path = public as $$
declare v_id uuid := p_id;
begin
    if not public.is_admin() then raise exception 'no_permission' using errcode = '42501'; end if;
    if coalesce(p_status, 'open') not in ('open', 'contained', 'closed') then raise exception 'invalid_status'; end if;
    if v_id is null then
        insert into data_breach_incidents (title, description, detected_at, commissioner_due_at, data_categories, affected_count,
                                           significant_harm, commissioner_notified_at, subjects_notified_at, containment, status, recorded_by)
        values (btrim(p_title), p_description, coalesce(p_detected_at, now()), coalesce(p_detected_at, now()) + interval '72 hours',
                coalesce(p_categories, '{}'), p_affected,
                coalesce(p_significant, false), p_commissioner_notified_at, p_subjects_notified_at, p_containment,
                coalesce(p_status, 'open'), auth.uid())
        returning id into v_id;
    else
        update data_breach_incidents
           set title = btrim(p_title), description = p_description, detected_at = coalesce(p_detected_at, detected_at),
               commissioner_due_at = coalesce(p_detected_at, detected_at) + interval '72 hours',
               data_categories = coalesce(p_categories, '{}'), affected_count = p_affected, significant_harm = coalesce(p_significant, false),
               commissioner_notified_at = p_commissioner_notified_at, subjects_notified_at = p_subjects_notified_at,
               containment = p_containment, status = coalesce(p_status, status), updated_at = now()
         where id = v_id;
        if not found then raise exception 'not_found'; end if;
    end if;
    return v_id;
end $$;

-- 外泄事件不可删除，只能更新状态（举证）
revoke delete on public.data_breach_incidents from authenticated;

-- ---------------------------------------------------------------------
-- 8. 按保存期限自动清理
-- ---------------------------------------------------------------------
create or replace function public.purge_expired_data() returns jsonb
language plpgsql security definer set search_path = public as $$
declare
    n_lookups int; n_usage int; n_ocr int; n_notif int; n_calls int; n_api int; n_loc int; n_req int;
begin
    -- 定时任务（无登录身份）或平台管理员手动执行
    if auth.uid() is not null and not public.is_admin() then raise exception 'no_permission' using errcode = '42501'; end if;
    perform public.begin_system_op();
    delete from chat_lookups where created_at < now() - interval '90 days';            get diagnostics n_lookups = row_count;
    delete from chat_lookup_usage where day < current_date - 30;                          get diagnostics n_usage = row_count;
    delete from ocr_usage where day < current_date - 30;                                  get diagnostics n_ocr = row_count;
    delete from notifications where (read_at is not null and read_at < now() - interval '1 year')
                                 or created_at < now() - interval '2 years';              get diagnostics n_notif = row_count;
    delete from calls where status not in ('ringing', 'accepted') and created_at < now() - interval '2 years';
                                                                                          get diagnostics n_calls = row_count;
    delete from company_api_usage where minute < now() - interval '400 days';             get diagnostics n_api = row_count;
    -- 超过一天未更新的司机位置一律清除（正常下班时已清除）
    update drivers set current_lat = null, current_lng = null, location_accuracy = null, location_speed = null, location_heading = null
     where current_lat is not null and (last_located_at is null or last_located_at < now() - interval '1 day');
                                                                                          get diagnostics n_loc = row_count;
    delete from privacy_requests where status in ('completed', 'rejected') and created_at < now() - interval '7 years';
                                                                                          get diagnostics n_req = row_count;
    return jsonb_build_object('chat_lookups', n_lookups, 'chat_lookup_usage', n_usage, 'ocr_usage', n_ocr,
        'notifications', n_notif, 'calls', n_calls, 'api_usage', n_api, 'stale_locations', n_loc, 'privacy_requests', n_req);
end $$;

-- 每天 03:17（UTC）自动清理；没有 pg_cron 的环境（本地测试）跳过
do $$
begin
    create extension if not exists pg_cron with schema pg_catalog;
    perform cron.unschedule(jobid) from cron.job where jobname = 'purge-expired-data';
    perform cron.schedule('purge-expired-data', '17 3 * * *', 'select public.purge_expired_data()');
exception when others then
    raise notice 'pg_cron 不可用，跳过定时清理：%', sqlerrm;
end $$;

-- ---------------------------------------------------------------------
-- 9. 权限
-- ---------------------------------------------------------------------
revoke execute on function public.privacy_requests_admin(), public.handle_privacy_request(uuid, text, text),
    public.process_account_deletion(uuid), public.save_breach_incident(uuid, text, text, timestamptz, text[], int, boolean,
    timestamptz, timestamptz, text, text), public.purge_expired_data(), public.submit_privacy_request(text, text),
    public.cancel_privacy_request(uuid), public.export_my_data() from public, anon;
grant execute on function public.privacy_requests_admin(), public.handle_privacy_request(uuid, text, text),
    public.process_account_deletion(uuid), public.save_breach_incident(uuid, text, text, timestamptz, text[], int, boolean,
    timestamptz, timestamptz, text, text), public.purge_expired_data(), public.submit_privacy_request(text, text),
    public.cancel_privacy_request(uuid), public.export_my_data() to authenticated;
