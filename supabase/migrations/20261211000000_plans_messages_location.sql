-- =====================================================================
-- 套餐、配额与功能模块；站内讯息；司机实时位置
--
-- 1. 套餐（tier）：starter / business / professional / enterprise，付费周期仍用 plan（trial / monthly / yearly）。
--    年付 = 月费 × 10。试用期按 business 的功能与配额。
--    配额：车辆、管理账号（老板 + 管理者）、司机账号；可按月增购。用满后数据库拒绝新增（已有资料保留）。
--    功能模块：套餐自带，或单独加购（addons）；已含在套餐里的不重复计费。
--    付款走线下：老板提交变更申请，平台确认收款后开通（apply_subscription）。
-- 2. 站内讯息：派单、行程进度、审核结果、成员加入等由触发器写入；到期提醒由 my_alerts() 实时计算。
-- 3. 司机位置：只在上班（online / busy）时上报；下班即清除。公司后台查看本公司司机位置。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 套餐与配额
-- ---------------------------------------------------------------------
alter table public.companies
    add column tier                text not null default 'business'
        check (tier in ('starter', 'business', 'professional', 'enterprise')),
    add column extra_vehicles      int not null default 0 check (extra_vehicles between 0 and 9999),
    add column extra_managers      int not null default 0 check (extra_managers between 0 and 9999),
    add column extra_drivers       int not null default 0 check (extra_drivers between 0 and 9999),
    add column addons              text[] not null default '{}'
        check (addons <@ array['finance_ledger', 'maintenance', 'advanced_finance', 'advanced_reports', 'branches']),
    -- 企业定制版：平台按合同填写配额与月费（为空则用默认值）
    add column custom_vehicles     int check (custom_vehicles >= 0),
    add column custom_managers     int check (custom_managers >= 1),
    add column custom_drivers      int check (custom_drivers >= 0),
    add column custom_monthly_fee  numeric(10, 2) check (custom_monthly_fee >= 0);

-- 套餐默认配额与月费（客户端 Plans.kt 同步）
create or replace function public.tier_quota(p_tier text, out vehicles int, out managers int, out drivers int, out monthly_fee numeric)
language sql immutable as $$
    select v, m, d, f from (values
        ('starter', 3, 2, 3, 129::numeric),
        ('business', 10, 5, 10, 249),
        ('professional', 30, 10, 30, 449),
        ('enterprise', 50, 20, 50, 899)) t(k, v, m, d, f)
     where k = p_tier;
$$;

-- 套餐自带的功能模块（客户端 Plans.kt 同步）
create or replace function public.tier_features(p_tier text) returns text[]
language sql immutable as $$
    select case p_tier
        when 'starter' then '{}'::text[]
        when 'business' then array['excel_export', 'advanced_reports', 'maintenance', 'finance_ledger', 'driver_schedule']
        when 'professional' then array['excel_export', 'advanced_reports', 'maintenance', 'finance_ledger', 'driver_schedule',
                                       'departments', 'advanced_permissions', 'advanced_finance', 'multi_reports', 'priority_support']
        when 'enterprise' then array['excel_export', 'advanced_reports', 'maintenance', 'finance_ledger', 'driver_schedule',
                                     'departments', 'advanced_permissions', 'advanced_finance', 'multi_reports', 'priority_support',
                                     'branches', 'api']
        else '{}'::text[] end;
$$;

create or replace function public.addon_price(p_addon text) returns numeric
language sql immutable as $$
    select case p_addon
        when 'finance_ledger' then 49 when 'maintenance' then 29 when 'advanced_finance' then 49
        when 'advanced_reports' then 39 when 'branches' then 99 else 0 end::numeric;
$$;

create or replace function public.company_limits(c public.companies, out vehicles int, out managers int, out drivers int)
language sql stable as $$
    select coalesce(c.custom_vehicles, q.vehicles) + c.extra_vehicles,
           coalesce(c.custom_managers, q.managers) + c.extra_managers,
           coalesce(c.custom_drivers, q.drivers) + c.extra_drivers
      from public.tier_quota(c.tier) q;
$$;

create or replace function public.subscription_monthly_fee(p_tier text, p_extra_vehicles int, p_extra_managers int,
                                                           p_extra_drivers int, p_addons text[], p_custom_fee numeric default null)
returns numeric language sql immutable as $$
    select coalesce(p_custom_fee, (select monthly_fee from public.tier_quota(p_tier)))
         + 8 * p_extra_vehicles + 12 * p_extra_managers + 4 * p_extra_drivers
         + coalesce((select sum(public.addon_price(a)) from unnest(p_addons) a
                      where not (a = any (public.tier_features(p_tier)))), 0);
$$;

create or replace function public.company_vehicle_count(p_company uuid) returns int
language sql stable security definer set search_path = public as $$
    select count(*)::int from vehicles where company_id = p_company and fleet_status <> 'retired';
$$;
create or replace function public.company_manager_count(p_company uuid) returns int
language sql stable security definer set search_path = public as $$
    select count(*)::int from profiles where company_id = p_company and role = 'admin';
$$;
create or replace function public.company_driver_count(p_company uuid) returns int
language sql stable security definer set search_path = public as $$
    select count(*)::int from profiles p left join drivers d on d.id = p.id
     where p.company_id = p_company and p.role = 'driver' and coalesce(d.employment_status, 'active') <> 'resigned';
$$;

create or replace function public.company_has_feature(p_company uuid, p_feature text) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from companies c
                    where c.id = p_company and (p_feature = any (public.tier_features(c.tier)) or p_feature = any (c.addons)));
$$;

-- 本公司的套餐、配额用量、功能与月费（公司后台与平台可看）
create or replace function public.company_entitlements(p_company uuid default null)
returns table (company_id uuid, tier text, plan text, subscription_ends_at timestamptz,
               vehicle_limit int, manager_limit int, driver_limit int,
               vehicles_used int, managers_used int, drivers_used int,
               extra_vehicles int, extra_managers int, extra_drivers int,
               addons text[], features text[], monthly_fee numeric, yearly_fee numeric)
language sql stable security definer set search_path = public as $$
    select c.id, c.tier, c.plan, c.subscription_ends_at,
           l.vehicles, l.managers, l.drivers,
           public.company_vehicle_count(c.id), public.company_manager_count(c.id), public.company_driver_count(c.id),
           c.extra_vehicles, c.extra_managers, c.extra_drivers, c.addons,
           (select array_agg(distinct f) from unnest(public.tier_features(c.tier) || c.addons) f),
           fee.m, fee.m * 10
      from companies c
      cross join lateral public.company_limits(c) l
      cross join lateral (select public.subscription_monthly_fee(c.tier, c.extra_vehicles, c.extra_managers,
                                                                 c.extra_drivers, c.addons, c.custom_monthly_fee) m) fee
     where c.id = coalesce(p_company, public.my_company_id())
       and (public.is_admin() or public.is_company_admin(c.id));
$$;

-- ---- 配额强制 ----
create or replace function public.guard_vehicle_quota() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    lim int;
begin
    if new.company_id is null or new.fleet_status = 'retired' then return new; end if;
    if tg_op = 'UPDATE' and old.company_id is not distinct from new.company_id and old.fleet_status <> 'retired' then
        return new;
    end if;
    select l.vehicles into lim from companies c cross join lateral public.company_limits(c) l where c.id = new.company_id;
    if public.company_vehicle_count(new.company_id) >= lim then
        raise exception 'quota_vehicles: 车辆数量已达套餐上限（%），请增购车辆配额或升级套餐', lim using errcode = 'P0001';
    end if;
    return new;
end $$;
create trigger vehicles_quota before insert or update of company_id, fleet_status on public.vehicles
    for each row execute function public.guard_vehicle_quota();

create or replace function public.guard_profile_quota() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    l record;
begin
    if new.company_id is null or new.role not in ('driver', 'admin') then return new; end if;
    if tg_op = 'UPDATE' and old.company_id is not distinct from new.company_id and old.role = new.role then return new; end if;
    select lim.* into l from companies c cross join lateral public.company_limits(c) lim where c.id = new.company_id;
    if new.role = 'driver' and public.company_driver_count(new.company_id) >= l.drivers then
        if tg_op = 'INSERT' then
            new.company_id := null;     -- 注册时的公司邀请码：名额已满视同无效，注册后可再加入
            return new;
        end if;
        raise exception 'quota_drivers: 该公司司机名额已满（%），请联系公司增购司机配额', l.drivers using errcode = 'P0001';
    end if;
    if new.role = 'admin' and public.company_manager_count(new.company_id) >= l.managers then
        raise exception 'quota_managers: 管理账号已达套餐上限（%），请增购管理账号或升级套餐', l.managers using errcode = 'P0001';
    end if;
    return new;
end $$;
create trigger profiles_quota before insert or update of company_id, role on public.profiles
    for each row execute function public.guard_profile_quota();

-- 管理者邀请码：现有管理账号 + 未使用的邀请码不能超过上限
create or replace function public.guard_invite_quota() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    lim int;
begin
    select l.managers into lim from companies c cross join lateral public.company_limits(c) l where c.id = new.company_id;
    if public.company_manager_count(new.company_id)
       + (select count(*) from company_invites i where i.company_id = new.company_id and i.used_at is null and i.expires_at > now())
       >= lim then
        raise exception 'quota_managers: 管理账号已达套餐上限（%），请增购管理账号或升级套餐', lim using errcode = 'P0001';
    end if;
    return new;
end $$;
create trigger company_invites_quota before insert on public.company_invites
    for each row execute function public.guard_invite_quota();

-- 功能模块：车辆维修保养
create or replace function public.guard_maintenance_feature() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    cid uuid;
begin
    select company_id into cid from vehicles where id = new.vehicle_id;
    if auth.uid() is not null and not public.is_admin() and not public.company_has_feature(cid, 'maintenance') then
        raise exception 'feature_maintenance: 车辆维修保养为 Business 版功能，请升级或加购' using errcode = '42501';
    end if;
    return new;
end $$;
create trigger vehicle_maintenance_feature before insert on public.vehicle_maintenance
    for each row execute function public.guard_maintenance_feature();

-- ---- 套餐变更申请（老板提交，平台确认收款后开通）----
create table public.subscription_requests (
    id              uuid primary key default gen_random_uuid(),
    company_id      uuid not null references public.companies (id) on delete cascade,
    requested_by    uuid references public.profiles (id) on delete set null,
    tier            text not null check (tier in ('starter', 'business', 'professional', 'enterprise')),
    plan            text not null check (plan in ('monthly', 'yearly')),
    extra_vehicles  int not null default 0 check (extra_vehicles between 0 and 9999),
    extra_managers  int not null default 0 check (extra_managers between 0 and 9999),
    extra_drivers   int not null default 0 check (extra_drivers between 0 and 9999),
    addons          text[] not null default '{}',
    note            text check (length(note) <= 500),
    monthly_fee     numeric(10, 2) not null,
    status          text not null default 'pending' check (status in ('pending', 'approved', 'rejected', 'cancelled')),
    platform_note   text,
    created_at      timestamptz not null default now(),
    handled_at      timestamptz
);
create index subscription_requests_company on public.subscription_requests (company_id, created_at desc);
create index subscription_requests_pending on public.subscription_requests (created_at) where status = 'pending';
alter table public.subscription_requests enable row level security;
revoke all on public.subscription_requests from public, anon, authenticated;
grant select on public.subscription_requests to authenticated;
create policy subscription_requests_select on public.subscription_requests for select to authenticated
    using (public.is_admin() or public.is_company_owner(company_id));

create or replace function public.request_subscription_change(p jsonb)
returns public.subscription_requests
language plpgsql security definer set search_path = public as $$
declare
    cid uuid := public.my_company_id();
    v_addons text[] := coalesce(array(select jsonb_array_elements_text(coalesce(p -> 'addons', '[]'))), '{}');
    result public.subscription_requests;
begin
    if not public.is_company_owner(cid) then
        raise exception '只有企业老板可以变更订阅' using errcode = '42501';
    end if;
    if not v_addons <@ array['finance_ledger', 'maintenance', 'advanced_finance', 'advanced_reports', 'branches'] then
        raise exception '加购模块不正确' using errcode = '22023';
    end if;
    update subscription_requests set status = 'cancelled', handled_at = now() where company_id = cid and status = 'pending';
    insert into subscription_requests (company_id, requested_by, tier, plan, extra_vehicles, extra_managers, extra_drivers, addons, note, monthly_fee)
    values (cid, auth.uid(), p ->> 'tier', coalesce(p ->> 'plan', 'monthly'),
            coalesce((p ->> 'extra_vehicles')::int, 0), coalesce((p ->> 'extra_managers')::int, 0),
            coalesce((p ->> 'extra_drivers')::int, 0), v_addons, nullif(trim(p ->> 'note'), ''),
            public.subscription_monthly_fee(p ->> 'tier', coalesce((p ->> 'extra_vehicles')::int, 0),
                coalesce((p ->> 'extra_managers')::int, 0), coalesce((p ->> 'extra_drivers')::int, 0), v_addons))
    returning * into result;
    return result;
end $$;

create or replace function public.cancel_subscription_request(p_id uuid) returns void
language plpgsql security definer set search_path = public as $$
begin
    update subscription_requests set status = 'cancelled', handled_at = now()
     where id = p_id and status = 'pending' and public.is_company_owner(company_id);
    if not found then
        raise exception '申请不存在或已处理' using errcode = 'P0002';
    end if;
end $$;

-- 平台：确认收款后开通套餐（p_months > 0 时同时续期）；可顺带处理某个申请
create or replace function public.apply_subscription(p_company_id uuid, p jsonb, p_months int default 0, p_request_id uuid default null)
returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    result public.companies;
    v_addons text[];
begin
    if not public.is_admin() then
        raise exception '仅平台管理员可操作' using errcode = '42501';
    end if;
    if p_months < 0 or p_months > 60 then
        raise exception '续期月数不正确' using errcode = '22023';
    end if;
    v_addons := case when p ? 'addons' then array(select jsonb_array_elements_text(p -> 'addons')) end;
    update companies set
        tier = coalesce(p ->> 'tier', tier),
        plan = case when p_months > 0 then case when coalesce(p ->> 'plan', plan) = 'yearly' then 'yearly' else 'monthly' end
                    else coalesce(nullif(p ->> 'plan', ''), plan) end,
        extra_vehicles = coalesce((p ->> 'extra_vehicles')::int, extra_vehicles),
        extra_managers = coalesce((p ->> 'extra_managers')::int, extra_managers),
        extra_drivers = coalesce((p ->> 'extra_drivers')::int, extra_drivers),
        addons = coalesce(v_addons, addons),
        custom_vehicles = case when p ? 'custom_vehicles' then (p ->> 'custom_vehicles')::int else custom_vehicles end,
        custom_managers = case when p ? 'custom_managers' then (p ->> 'custom_managers')::int else custom_managers end,
        custom_drivers = case when p ? 'custom_drivers' then (p ->> 'custom_drivers')::int else custom_drivers end,
        custom_monthly_fee = case when p ? 'custom_monthly_fee' then (p ->> 'custom_monthly_fee')::numeric else custom_monthly_fee end,
        subscription_ends_at = case when p_months > 0
                                    then greatest(subscription_ends_at, now()) + make_interval(months => p_months)
                                    else subscription_ends_at end
     where id = p_company_id
    returning * into result;
    if not found then
        raise exception '公司不存在' using errcode = 'P0002';
    end if;
    if p_request_id is not null then
        update subscription_requests set status = 'approved', handled_at = now(), platform_note = nullif(trim(p ->> 'note'), '')
         where id = p_request_id and company_id = p_company_id and status = 'pending';
    end if;
    perform public.notify_company_admins(p_company_id, 'subscription_updated',
        jsonb_build_object('tier', result.tier, 'ends_at', result.subscription_ends_at), p_request_id, true);
    return result;
end $$;

create or replace function public.reject_subscription_request(p_id uuid, p_note text) returns void
language plpgsql security definer set search_path = public as $$
declare
    r public.subscription_requests;
begin
    if not public.is_admin() then
        raise exception '仅平台管理员可操作' using errcode = '42501';
    end if;
    if nullif(trim(p_note), '') is null then
        raise exception '请填写原因' using errcode = '22023';
    end if;
    update subscription_requests set status = 'rejected', handled_at = now(), platform_note = trim(p_note)
     where id = p_id and status = 'pending' returning * into r;
    if not found then
        raise exception '申请不存在或已处理' using errcode = 'P0002';
    end if;
    perform public.notify_company_admins(r.company_id, 'subscription_rejected', jsonb_build_object('note', trim(p_note)), r.id, true);
end $$;

-- ---------------------------------------------------------------------
-- 2. 站内讯息
-- ---------------------------------------------------------------------
create table public.notifications (
    id          uuid primary key default gen_random_uuid(),
    user_id     uuid not null references public.profiles (id) on delete cascade,
    kind        text not null,
    params      jsonb not null default '{}',
    ref_id      uuid,
    read_at     timestamptz,
    created_at  timestamptz not null default now()
);
create index notifications_user on public.notifications (user_id, created_at desc);
create index notifications_unread on public.notifications (user_id) where read_at is null;
alter table public.notifications enable row level security;
revoke all on public.notifications from public, anon, authenticated;
grant select on public.notifications to authenticated;
create policy notifications_select on public.notifications for select to authenticated using (user_id = auth.uid());

create or replace function public.notify(p_user uuid, p_kind text, p_params jsonb, p_ref uuid default null) returns void
language sql security definer set search_path = public as $$
    insert into notifications (user_id, kind, params, ref_id)
    select p_user, p_kind, coalesce(p_params, '{}'), p_ref where p_user is not null;
$$;

-- 发给公司后台账号（p_owner_only：只发老板）；不发给触发者本人
create or replace function public.notify_company_admins(p_company uuid, p_kind text, p_params jsonb, p_ref uuid default null,
                                                        p_owner_only boolean default false) returns void
language sql security definer set search_path = public as $$
    insert into notifications (user_id, kind, params, ref_id)
    select id, p_kind, coalesce(p_params, '{}'), p_ref from profiles
     where company_id = p_company and role = 'admin' and (not p_owner_only or company_role = 'owner')
       and id is distinct from auth.uid();
$$;

create or replace function public.mark_notifications_read(p_ids uuid[] default null) returns int
language sql security definer set search_path = public as $$
    with u as (
        update notifications set read_at = now()
         where user_id = auth.uid() and read_at is null and (p_ids is null or id = any (p_ids))
        returning 1)
    select count(*)::int from u;
$$;

create or replace function public.unread_notification_count() returns int
language sql stable security definer set search_path = public as $$
    select count(*)::int from notifications where user_id = auth.uid() and read_at is null;
$$;

-- 订单：派单 / 改派 / 取消通知司机；司机更新进度通知公司后台
create or replace function public.notify_order_change() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    info jsonb := jsonb_build_object('order_no', new.order_no, 'pickup', new.pickup_address,
                                     'dropoff', new.dropoff_address, 'scheduled_at', new.scheduled_at, 'status', new.status);
begin
    if new.driver_id is not null and new.driver_id is distinct from old.driver_id and new.status = 'assigned' then
        perform public.notify(new.driver_id, 'order_assigned', info, new.id);
    end if;
    if old.driver_id is not null and old.driver_id is distinct from new.driver_id then
        perform public.notify(old.driver_id, 'order_unassigned', info, new.id);
    end if;
    if new.status is distinct from old.status then
        if new.status = 'cancelled' and new.driver_id is not null and new.driver_id is not distinct from old.driver_id then
            perform public.notify(new.driver_id, 'order_cancelled', info, new.id);
        elsif new.status in ('driver_arriving', 'driver_arrived', 'in_progress', 'completed') then
            perform public.notify_company_admins(new.company_id, 'order_progress',
                info || jsonb_build_object('driver', (select full_name from profiles where id = new.driver_id)), new.id);
        end if;
    end if;
    return new;
end $$;
create trigger orders_notify after update on public.orders for each row execute function public.notify_order_change();

-- 审核结果
create or replace function public.notify_kyc_review() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if new.reviewed_at is not null and new.reviewed_at is distinct from old.reviewed_at then
        perform public.notify(new.user_id, 'kyc_reviewed', jsonb_build_object('status', new.status, 'note', new.review_note), new.user_id);
    end if;
    return new;
end $$;
create trigger kyc_profiles_notify after update on public.kyc_profiles for each row execute function public.notify_kyc_review();

create or replace function public.notify_company_change() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if new.status is distinct from old.status and new.status in ('active', 'rejected') then
        perform public.notify_company_admins(new.id, 'company_reviewed',
            jsonb_build_object('status', new.status, 'note', new.reject_reason), new.id, true);
    end if;
    if new.profile_reviewed_at is not null and new.profile_reviewed_at is distinct from old.profile_reviewed_at then
        perform public.notify_company_admins(new.id, 'company_profile_reviewed',
            jsonb_build_object('status', new.profile_status, 'note', new.profile_review_note), new.id, true);
    end if;
    return new;
end $$;
create trigger companies_notify after update on public.companies for each row execute function public.notify_company_change();

create or replace function public.notify_vehicle_review() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if new.reviewed_at is not null and new.reviewed_at is distinct from old.reviewed_at then
        perform public.notify_company_admins(new.company_id, 'vehicle_reviewed',
            jsonb_build_object('plate', new.plate_number, 'status', new.verification_status, 'note', new.review_note), new.id, true);
    end if;
    return new;
end $$;
create trigger vehicles_notify after update on public.vehicles for each row execute function public.notify_vehicle_review();

-- 成员加入
create or replace function public.notify_member_joined() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if new.company_id is not null and (tg_op = 'INSERT' or old.company_id is distinct from new.company_id) then
        if new.role = 'driver' then
            perform public.notify_company_admins(new.company_id, 'driver_joined', jsonb_build_object('name', new.full_name), new.id);
        elsif new.role = 'admin' and new.company_role = 'manager' then
            perform public.notify_company_admins(new.company_id, 'manager_joined', jsonb_build_object('name', new.full_name), new.id, true);
        end if;
    end if;
    return new;
end $$;
create trigger profiles_notify_joined after insert or update of company_id on public.profiles
    for each row execute function public.notify_member_joined();

-- 到期提醒（30 天内，订阅 7 天内）：实时计算，不落库
create or replace function public.my_alerts()
returns table (kind text, subject text, due_on date, ref_id uuid)
language sql stable security definer set search_path = public as $$
    with me as (select id, role, company_id from profiles where id = auth.uid()),
    staff as (select me.company_id from me where me.role = 'admin' and me.company_id is not null)
    -- 公司后台：车辆证件
    select k, v.plate_number, d, v.id from staff
      join vehicles v on v.company_id = staff.company_id and v.fleet_status <> 'retired'
      cross join lateral (values ('road_tax', v.road_tax_expiry), ('insurance', v.insurance_expiry),
                                 ('permit', v.permit_expiry), ('inspection', v.inspection_expiry)) x(k, d)
     where d is not null and d <= current_date + 30
    union all
    -- 公司后台：司机证照
    select k, p.full_name, d, p.id from staff
      join profiles p on p.company_id = staff.company_id and p.role = 'driver'
      join drivers dr on dr.id = p.id and dr.employment_status <> 'resigned'
      cross join lateral (values ('driver_license', dr.license_expiry), ('driver_psv', dr.psv_expiry)) x(k, d)
     where d is not null and d <= current_date + 30
    union all
    -- 公司后台：公司注册、订阅
    select 'company_registration', c.name_zh, c.registration_expiry_date, c.id from staff join companies c on c.id = staff.company_id
     where c.registration_expiry_date is not null and c.registration_expiry_date <= current_date + 30
    union all
    select 'subscription', c.name_zh, c.subscription_ends_at::date, c.id from staff join companies c on c.id = staff.company_id
     where c.status = 'active' and c.subscription_ends_at <= now() + interval '7 days'
    union all
    -- 司机：自己的证照
    select k, null, d, me.id from me join drivers dr on dr.id = me.id
      cross join lateral (values ('driver_license', dr.license_expiry), ('driver_psv', dr.psv_expiry)) x(k, d)
     where me.role = 'driver' and d is not null and d <= current_date + 30
    union all
    -- 所有人：护照
    select 'passport', null, k.passport_expiry, me.id from me join kyc_profiles k on k.user_id = me.id
     where k.id_type = 'passport' and k.passport_expiry is not null and k.passport_expiry <= current_date + 30
    order by 3;
$$;

-- ---------------------------------------------------------------------
-- 3. 司机位置（只在上班时上报）
-- ---------------------------------------------------------------------
alter table public.drivers
    add column location_accuracy real check (location_accuracy >= 0),
    add column location_speed    real check (location_speed >= 0),
    add column location_heading  real check (location_heading >= 0 and location_heading < 360);

-- 下班即清除位置
create or replace function public.clear_location_off_duty() returns trigger
language plpgsql as $$
begin
    if new.online_status = 'offline' and old.online_status <> 'offline' then
        new.current_lat := null; new.current_lng := null; new.last_located_at := null;
        new.location_accuracy := null; new.location_speed := null; new.location_heading := null;
    end if;
    return new;
end $$;
create trigger drivers_clear_location before update of online_status on public.drivers
    for each row execute function public.clear_location_off_duty();

create or replace function public.report_location(p_lat double precision, p_lng double precision,
                                                  p_accuracy real default null, p_speed real default null,
                                                  p_heading real default null) returns boolean
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
begin
    if p_lat is null or p_lng is null or p_lat not between -90 and 90 or p_lng not between -180 and 180 then
        raise exception '坐标不正确' using errcode = '22023';
    end if;
    if public.actor_frozen() then return false; end if;
    perform begin_system_op();
    update drivers set current_lat = p_lat, current_lng = p_lng, last_located_at = now(),
                       location_accuracy = p_accuracy, location_speed = greatest(p_speed, 0),
                       location_heading = case when p_heading >= 0 and p_heading < 360 then p_heading end
     where id = uid and online_status <> 'offline';
    return found;
end $$;

-- 公司后台：本公司在班司机的位置与当前行程（平台管理员不看司机位置）
create or replace function public.company_driver_locations()
returns table (driver_id uuid, full_name text, phone text, online_status public.driver_online_status,
               lat double precision, lng double precision, accuracy real, speed real, heading real,
               located_at timestamptz, order_id uuid, order_no text, order_status public.order_status,
               plate_number text, pickup_address text, dropoff_address text)
language sql stable security definer set search_path = public as $$
    select d.id, p.full_name, p.phone, d.online_status, d.current_lat, d.current_lng, d.location_accuracy,
           d.location_speed, d.location_heading, d.last_located_at, o.id, o.order_no, o.status, v.plate_number,
           o.pickup_address, o.dropoff_address
      from profiles p
      join drivers d on d.id = p.id
      left join lateral (select * from orders o
                          where o.driver_id = d.id and o.company_id = p.company_id
                            and o.status in ('assigned', 'driver_arriving', 'driver_arrived', 'in_progress')
                          order by coalesce(o.scheduled_at, o.created_at) limit 1) o on true
      left join vehicles v on v.id = o.vehicle_id
     where p.role = 'driver' and p.company_id = public.my_company_id()
       and public.is_company_admin(p.company_id)
       and coalesce(d.employment_status, 'active') <> 'resigned'
     order by (d.online_status = 'offline'), p.full_name;
$$;

-- 修正：冻结检查不拦系统操作对司机表的更新（如 join_company 加入公司时重置审核状态；
-- 新司机加入公司时尚未做 KYC）。订单等其他表仍按冻结处理。
create or replace function public.guard_frozen_actor() returns trigger
language plpgsql as $$
begin
    if auth.uid() is not null and not (tg_table_name = 'drivers' and public.in_system_op()) and public.actor_frozen() then
        raise exception 'KYC 未通过或已过期，账号暂时冻结，请在设置中完成 KYC 认证' using errcode = '42501';
    end if;
    return case when tg_op = 'DELETE' then old else new end;
end $$;

-- ---------------------------------------------------------------------
-- 4. 权限
-- ---------------------------------------------------------------------
do $$
declare
    f text;
begin
    foreach f in array array[
        'company_entitlements(uuid)', 'company_has_feature(uuid, text)', 'request_subscription_change(jsonb)',
        'cancel_subscription_request(uuid)', 'apply_subscription(uuid, jsonb, int, uuid)', 'reject_subscription_request(uuid, text)',
        'mark_notifications_read(uuid[])', 'unread_notification_count()', 'my_alerts()',
        'report_location(double precision, double precision, real, real, real)', 'company_driver_locations()']
    loop
        execute format('revoke execute on function public.%s from public, anon', f);
        execute format('grant execute on function public.%s to authenticated', f);
    end loop;
    foreach f in array array[
        'notify(uuid, text, jsonb, uuid)', 'notify_company_admins(uuid, text, jsonb, uuid, boolean)',
        'company_vehicle_count(uuid)', 'company_manager_count(uuid)', 'company_driver_count(uuid)']
    loop
        execute format('revoke execute on function public.%s from public, anon, authenticated', f);
    end loop;
end $$;
