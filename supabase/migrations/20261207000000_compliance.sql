-- =====================================================================
-- 合规与运营支持（对应《21 份政策与协议》V1.0）
--
--   1. 协议与政策：legal_documents 存放平台政策全文（App 内可随时查看，平台可更新而不用发版）；
--      legal_consents 记录每个账号同意了哪一版、什么时间同意（入驻注册时勾选 + 登录后补签新版本）。
--   2. 企业自有文件：company_documents 由企业自己填写乘客协议、隐私政策、乘车规则、司机协议、保险说明
--      （协议第 1 号 2.3 条、手册第 34 号第 1 条）。司机在司机端可看到本公司的文件。
--   3. 取消订阅：企业管理员可随时取消，权益持续到当期结束，到期不再续费（第 1、12 号）。
--   4. 企业联系方式：企业管理员可自行修改客服电话（司机端紧急按钮拨打这个号码）。
--   5. 操作日志：订单、司机、车辆、保养、价格、公司、企业文件、账号的增删改全部记录（第 4 号）。
--   6. 客户端预留：companies.customer_channel 先固定为 off。以后开放时采用“企业专属入口”模式：
--      乘客只能通过企业给的专属链接 / 企业代码进入该企业，平台不公开列出、不推荐、不撮合企业。
--      开关只有平台管理员能改（开放前需要律师确认）。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 0. 身份类型：平台管理员 / 企业管理员 / 司机 / 乘客
-- ---------------------------------------------------------------------
create or replace function public.identity_kind(p_user uuid) returns text
language sql stable security definer set search_path = public as $$
    select case
             when p.role = 'admin' and p.company_id is null then 'platform_admin'
             when p.role = 'admin' then 'company_admin'
             when p.role = 'driver' then 'driver'
             else 'passenger'
           end
      from public.profiles p where p.id = p_user;
$$;
revoke execute on function public.identity_kind(uuid) from public, anon, authenticated;

-- ---------------------------------------------------------------------
-- 1. 协议与政策
-- ---------------------------------------------------------------------
create table public.legal_documents (
    code          text primary key check (code ~ '^[a-z0-9_]{2,40}$'),
    doc_no        int not null unique,          -- 对外编号（与政策文件编号一致）
    version       text not null,
    effective_on  date not null,
    title_zh      text not null,
    title_en      text not null,
    audience      text not null check (audience in ('company', 'end_user', 'public', 'manual')),
    -- 需要明确同意的身份：company_admin / driver / passenger
    required_for  text[] not null default '{}',
    body_zh       text not null,
    body_en       text,                          -- 英文版由平台后续补充；为空时 App 显示中文
    updated_at    timestamptz not null default now()
);
create trigger legal_documents_updated_at before update on public.legal_documents
    for each row execute function public.set_updated_at();

alter table public.legal_documents enable row level security;
-- 注册前也要能看协议，所以 anon 可读
create policy legal_documents_read on public.legal_documents for select to anon, authenticated using (true);
create policy legal_documents_platform_write on public.legal_documents for all to authenticated
    using (public.is_admin()) with check (public.is_admin());
revoke insert, update, delete on public.legal_documents from anon;

create table public.legal_consents (
    id           bigint generated always as identity primary key,
    user_id      uuid not null references auth.users (id) on delete cascade,
    company_id   uuid references public.companies (id) on delete set null,
    doc_code     text not null references public.legal_documents (code) on delete cascade,
    doc_version  text not null,
    source       text not null check (source in ('signup', 'app')),
    accepted_at  timestamptz not null default now(),
    unique (user_id, doc_code, doc_version)
);
create index legal_consents_company_idx on public.legal_consents (company_id, accepted_at desc);
alter table public.legal_consents enable row level security;
create policy legal_consents_select on public.legal_consents for select to authenticated
    using (user_id = auth.uid() or public.is_admin() or public.is_company_admin(company_id));
revoke all on public.legal_consents from anon;
revoke insert, update, delete on public.legal_consents from authenticated;

-- 当前账号还需要同意（或新版本需要重新同意）的文件
create or replace function public.pending_legal_documents()
returns table (code text, doc_no int, version text, title_zh text, title_en text)
language sql stable security definer set search_path = public as $$
    select d.code, d.doc_no, d.version, d.title_zh, d.title_en
      from legal_documents d
     where public.identity_kind(auth.uid()) = any (d.required_for)
       and not exists (select 1 from legal_consents c
                        where c.user_id = auth.uid() and c.doc_code = d.code and c.doc_version = d.version)
     order by d.doc_no;
$$;

-- 记录同意（按文件的当前版本）；返回新记录条数
create or replace function public.accept_legal_documents(p_codes text[]) returns int
language plpgsql security definer set search_path = public as $$
declare
    n int;
begin
    if auth.uid() is null then
        raise exception '请先登录' using errcode = '42501';
    end if;
    insert into legal_consents (user_id, company_id, doc_code, doc_version, source)
    select auth.uid(), public.my_company_id(), d.code, d.version, 'app'
      from legal_documents d where d.code = any (coalesce(p_codes, '{}'))
    on conflict (user_id, doc_code, doc_version) do nothing;
    get diagnostics n = row_count;
    return n;
end $$;

-- 注册时勾选“我已阅读并同意”：metadata.legal_accepted = true，按新账号身份记录同意。
-- 触发器名排在 on_auth_user_created 之后，确保 profiles / companies 已建好。
create or replace function public.record_signup_consent() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    v_kind text;
begin
    if coalesce(new.raw_user_meta_data ->> 'legal_accepted', '') <> 'true' then
        return new;
    end if;
    v_kind := public.identity_kind(new.id);
    insert into legal_consents (user_id, company_id, doc_code, doc_version, source)
    select new.id, (select company_id from profiles where id = new.id), d.code, d.version, 'signup'
      from legal_documents d where v_kind = any (d.required_for)
    on conflict (user_id, doc_code, doc_version) do nothing;
    return new;
end $$;
create trigger on_auth_user_legal_consent after insert on auth.users
    for each row execute function public.record_signup_consent();

-- ---------------------------------------------------------------------
-- 2. 企业自有文件（企业负责内容真实合法，平台不做审核背书）
-- ---------------------------------------------------------------------
create table public.company_documents (
    company_id  uuid not null references public.companies (id) on delete cascade,
    kind        text not null check (kind in ('passenger_terms', 'passenger_privacy', 'ride_rules',
                                              'driver_agreement', 'insurance_note')),
    body        text not null default '' check (length(body) <= 50000),
    updated_by  uuid default auth.uid(),
    updated_at  timestamptz not null default now(),
    primary key (company_id, kind)
);
create trigger company_documents_updated_at before update on public.company_documents
    for each row execute function public.set_updated_at();
alter table public.company_documents enable row level security;
-- 平台管理员只读（处理投诉时核查）；本公司成员（管理员、司机）可读；只有本公司管理员可写
create policy company_documents_select on public.company_documents for select to authenticated
    using (public.is_admin() or company_id = public.my_company_id());
create policy company_documents_write on public.company_documents for all to authenticated
    using (public.is_company_admin(company_id)) with check (public.is_company_admin(company_id));
revoke all on public.company_documents from anon;

-- ---------------------------------------------------------------------
-- 3. 取消订阅 / 4. 企业联系方式 / 6. 客户端预留
-- ---------------------------------------------------------------------
alter table public.companies
    add column cancel_at_period_end boolean not null default false,
    add column cancel_requested_at  timestamptz,
    add column customer_channel     text not null default 'off' check (customer_channel in ('off', 'invite_only'));

-- 企业管理员取消（p_cancel = true）或恢复（false）订阅。取消后服务持续到当期结束，平台不再为其续费。
create or replace function public.set_subscription_cancellation(p_cancel boolean) returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    result public.companies;
begin
    update companies
       set cancel_at_period_end = coalesce(p_cancel, false),
           cancel_requested_at = case when coalesce(p_cancel, false) then now() end
     where id = public.my_company_id() and public.is_company_admin(id) and status = 'active'
    returning * into result;
    if not found then
        raise exception '仅已开通企业的管理员可操作' using errcode = '42501';
    end if;
    return result;
end $$;

-- 企业管理员自行修改联系方式（司机端紧急按钮拨打 contact_phone）
create or replace function public.update_company_contact(p_contact_phone text, p_contact_email text, p_address text)
returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    result public.companies;
    v_phone text := nullif(regexp_replace(coalesce(p_contact_phone, ''), '[\s-]', '', 'g'), '');
begin
    if v_phone is not null and v_phone !~ '^\+?[0-9]{6,15}$' then
        raise exception '电话号码格式不正确' using errcode = '22023';
    end if;
    update companies
       set contact_phone = v_phone,
           contact_email = nullif(trim(p_contact_email), ''),
           address = nullif(trim(p_address), '')
     where id = public.my_company_id() and public.is_company_admin(id)
    returning * into result;
    if not found then
        raise exception '仅企业管理员可操作' using errcode = '42501';
    end if;
    return result;
end $$;

-- 司机 / 企业管理员查看所属公司的联系方式（紧急求助、联系客服）
create or replace function public.my_company_contact()
returns table (id uuid, code text, name_zh text, name_en text, contact_phone text, contact_email text, address text)
language sql stable security definer set search_path = public as $$
    select c.id, c.code, c.name_zh, c.name_en, c.contact_phone, c.contact_email, c.address
      from companies c where c.id = public.my_company_id();
$$;

-- ---------------------------------------------------------------------
-- 5. 操作日志
-- ---------------------------------------------------------------------
create table public.audit_log (
    id          bigint generated always as identity primary key,
    at          timestamptz not null default now(),
    actor_id    uuid,                 -- 为空表示系统（注册触发器等）
    company_id  uuid,                 -- 不设外键：公司删除后日志仍保留
    entity      text not null,
    entity_id   text,
    action      text not null check (action in ('insert', 'update', 'delete')),
    changes     jsonb not null default '{}'::jsonb
);
create index audit_log_company_idx on public.audit_log (company_id, at desc);
create index audit_log_entity_idx on public.audit_log (entity, entity_id, at desc);
alter table public.audit_log enable row level security;
create policy audit_log_select on public.audit_log for select to authenticated
    using (public.is_admin() or public.is_company_admin(company_id));
revoke all on public.audit_log from anon;
revoke insert, update, delete on public.audit_log from authenticated;

-- 参数：主键列名（可多个）。更新时只记录变化的列；位置、在线状态等高频字段不记录。
create or replace function public.audit_row() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    j_new jsonb := case when tg_op <> 'DELETE' then to_jsonb(new) end;
    j_old jsonb := case when tg_op <> 'INSERT' then to_jsonb(old) end;
    j jsonb := coalesce(j_new, j_old);
    ignored text[] := array['updated_at', 'created_at', 'current_lat', 'current_lng', 'last_located_at',
                            'online_status', 'preferred_currency', 'preferred_language', 'avatar_url'];
    diff jsonb := '{}'::jsonb;
    k text;
    v_id text;
    v_company uuid;
begin
    if tg_op = 'UPDATE' then
        for k in select jsonb_object_keys(j_new) loop
            if not (k = any (ignored)) and (j_new -> k) is distinct from (j_old -> k) then
                diff := diff || jsonb_build_object(k, jsonb_build_array(j_old -> k, j_new -> k));
            end if;
        end loop;
        if diff = '{}'::jsonb then
            return null;
        end if;
    else
        diff := j - ignored;
    end if;

    select string_agg(j ->> a, '/') into v_id from unnest(tg_argv) a;
    v_company := case tg_table_name
                     when 'companies' then (j ->> 'id')::uuid
                     when 'profiles' then (j ->> 'company_id')::uuid
                     when 'drivers' then public.profile_company((j ->> 'id')::uuid)
                     else (j ->> 'company_id')::uuid
                 end;
    if tg_table_name = 'profiles' and tg_op = 'UPDATE' and v_company is null then
        v_company := (j_old ->> 'company_id')::uuid;     -- 离开公司的记录仍归原公司
    end if;

    insert into audit_log (actor_id, company_id, entity, entity_id, action, changes)
    values (auth.uid(), v_company, tg_table_name, v_id, lower(tg_op), diff);
    return null;
end $$;
revoke execute on function public.audit_row() from public, anon, authenticated;

create trigger audit_orders after insert or update or delete on public.orders
    for each row execute function public.audit_row('order_no');
create trigger audit_drivers after insert or update or delete on public.drivers
    for each row execute function public.audit_row('id');
create trigger audit_vehicles after insert or update or delete on public.vehicles
    for each row execute function public.audit_row('plate_number');
create trigger audit_vehicle_maintenance after insert or update or delete on public.vehicle_maintenance
    for each row execute function public.audit_row('id');
create trigger audit_fare_rules after insert or update or delete on public.fare_rules
    for each row execute function public.audit_row('city_code', 'vehicle_class');
create trigger audit_companies after insert or update or delete on public.companies
    for each row execute function public.audit_row('code');
create trigger audit_company_documents after insert or update or delete on public.company_documents
    for each row execute function public.audit_row('kind');
create trigger audit_profiles after insert or update or delete on public.profiles
    for each row execute function public.audit_row('id');

-- 后台读取操作日志（带操作人姓名），按时间倒序分页
create or replace function public.audit_entries(p_company_id uuid, p_limit int default 100, p_before bigint default null)
returns table (id bigint, at timestamptz, actor_id uuid, actor_name text, entity text, entity_id text,
               action text, changes jsonb)
language plpgsql stable security definer set search_path = public as $$
begin
    if not public.can_manage_company(p_company_id) then
        raise exception '无权查看该公司的操作日志' using errcode = '42501';
    end if;
    return query
        select a.id, a.at, a.actor_id, p.full_name, a.entity, a.entity_id, a.action, a.changes
          from audit_log a left join profiles p on p.id = a.actor_id
         where a.company_id = p_company_id and (p_before is null or a.id < p_before)
         order by a.id desc
         limit least(greatest(coalesce(p_limit, 100), 1), 500);
end $$;

-- ---------------------------------------------------------------------
-- 函数权限
-- ---------------------------------------------------------------------
revoke execute on function public.pending_legal_documents() from public, anon;
revoke execute on function public.accept_legal_documents(text[]) from public, anon;
revoke execute on function public.record_signup_consent() from public, anon, authenticated;
revoke execute on function public.set_subscription_cancellation(boolean) from public, anon;
revoke execute on function public.update_company_contact(text, text, text) from public, anon;
revoke execute on function public.my_company_contact() from public, anon;
revoke execute on function public.audit_entries(uuid, int, bigint) from public, anon;
grant execute on function public.pending_legal_documents() to authenticated;
grant execute on function public.accept_legal_documents(text[]) to authenticated;
grant execute on function public.set_subscription_cancellation(boolean) to authenticated;
grant execute on function public.update_company_contact(text, text, text) to authenticated;
grant execute on function public.my_company_contact() to authenticated;
grant execute on function public.audit_entries(uuid, int, bigint) to authenticated;
