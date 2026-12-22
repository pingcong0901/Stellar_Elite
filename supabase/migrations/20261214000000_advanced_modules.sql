-- 第三、四阶段功能（都由套餐控制，company_has_feature）：
--   departments          部门：司机、车辆归属部门，报表可按部门统计
--   branches             多分行：订单、司机、车辆归属分行；管理者可限定只管一个分行
--   advanced_permissions 进阶权限：老板为每位管理者勾选可操作的模块
--   advanced_reports     进阶报表：按日 / 周 / 月的趋势
--   multi_reports        多维报表：任选两个维度交叉分析
--   advanced_finance     进阶财务：应收账龄、批量对账收款、单车利润
--   api                  开放 API：老板生成密钥，经 Edge Function company-api 访问本公司数据
-- 管理者的权限与分行限制一旦设置就始终生效（降级后仍保留，老板可随时清除）；只有“设置”需要对应模块。

-- ---------------------------------------------------------------------
-- 1. 部门与分行
-- ---------------------------------------------------------------------
create table public.departments (
    id          uuid primary key default gen_random_uuid(),
    company_id  uuid not null references public.companies (id) on delete cascade,
    name        text not null check (char_length(trim(name)) between 1 and 60),
    note        text check (char_length(note) <= 300),
    created_at  timestamptz not null default now(),
    unique (company_id, name)
);

create table public.branches (
    id          uuid primary key default gen_random_uuid(),
    company_id  uuid not null references public.companies (id) on delete cascade,
    name        text not null check (char_length(trim(name)) between 1 and 60),
    city_code   text references public.cities (code),
    address     text check (char_length(address) <= 300),
    phone       text check (char_length(phone) <= 30),
    created_at  timestamptz not null default now(),
    unique (company_id, name)
);

alter table public.drivers
    add column department_id uuid references public.departments (id) on delete set null,
    add column branch_id     uuid references public.branches (id) on delete set null;
alter table public.vehicles
    add column department_id uuid references public.departments (id) on delete set null,
    add column branch_id     uuid references public.branches (id) on delete set null;
alter table public.orders
    add column branch_id     uuid references public.branches (id) on delete set null;
create index orders_company_branch on public.orders (company_id, branch_id);

create or replace function public.guard_org_structure() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    feature text := case tg_table_name when 'departments' then 'departments' else 'branches' end;
begin
    if tg_op = 'INSERT' and auth.uid() is not null and not public.company_has_feature(new.company_id, feature) then
        raise exception 'feature_%: 该功能不在当前套餐内，请升级套餐或加购', feature using errcode = '42501';
    end if;
    new.name := trim(new.name);
    return new;
end $$;
create trigger departments_guard before insert or update on public.departments
    for each row execute function public.guard_org_structure();
create trigger branches_guard before insert or update on public.branches
    for each row execute function public.guard_org_structure();

alter table public.departments enable row level security;
alter table public.branches enable row level security;
revoke all on public.departments, public.branches from anon;
-- 本公司成员（老板、管理者、司机）可看；只有老板可以增删改
create policy departments_select on public.departments for select to authenticated
    using (company_id = public.my_company_id());
create policy departments_write on public.departments for all to authenticated
    using (public.is_company_owner(company_id)) with check (public.is_company_owner(company_id));
create policy branches_select on public.branches for select to authenticated
    using (company_id = public.my_company_id());
create policy branches_write on public.branches for all to authenticated
    using (public.is_company_owner(company_id)) with check (public.is_company_owner(company_id));

-- 司机 / 车辆 / 订单引用的部门、分行必须属于本公司；首次设置需要对应模块；司机不能改自己的归属
create or replace function public.guard_org_refs() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    n jsonb := to_jsonb(new);
    o jsonb := case when tg_op = 'UPDATE' then to_jsonb(old) else '{}'::jsonb end;
    cid uuid := case when tg_table_name = 'drivers' then public.profile_company(new.id) else (n ->> 'company_id')::uuid end;
begin
    if (n ->> 'department_id') is distinct from (o ->> 'department_id') and (n ->> 'department_id') is not null then
        if not exists (select 1 from departments where id = (n ->> 'department_id')::uuid and company_id = cid) then
            raise exception '部门不属于本公司' using errcode = '42501';
        end if;
        if auth.uid() is not null and not public.company_has_feature(cid, 'departments') then
            raise exception 'feature_departments: 部门管理为 Professional 版功能，请升级套餐' using errcode = '42501';
        end if;
    end if;
    if (n ->> 'branch_id') is distinct from (o ->> 'branch_id') and (n ->> 'branch_id') is not null then
        if not exists (select 1 from branches where id = (n ->> 'branch_id')::uuid and company_id = cid) then
            raise exception '分行不属于本公司' using errcode = '42501';
        end if;
        if auth.uid() is not null and not public.company_has_feature(cid, 'branches') then
            raise exception 'feature_branches: 多分行为 Enterprise 版功能（Business / Professional 可加购），请升级套餐或加购' using errcode = '42501';
        end if;
    end if;
    if tg_table_name = 'drivers' and tg_op = 'UPDATE' and auth.uid() is not null and not public.in_system_op()
       and not public.can_manage_company(cid)
       and ((n ->> 'department_id') is distinct from (o ->> 'department_id') or (n ->> 'branch_id') is distinct from (o ->> 'branch_id')) then
        raise exception '只有公司后台可以调整部门或分行' using errcode = '42501';
    end if;
    return new;
end $$;
create trigger drivers_org_refs before insert or update on public.drivers
    for each row execute function public.guard_org_refs();
create trigger vehicles_org_refs before insert or update on public.vehicles
    for each row execute function public.guard_org_refs();
create trigger orders_org_refs before insert or update on public.orders
    for each row execute function public.guard_org_refs();

-- ---------------------------------------------------------------------
-- 2. 管理者权限与分行范围
-- ---------------------------------------------------------------------
-- permissions 为空 = 全部模块；branch_id 为空 = 全部分行
create table public.manager_access (
    user_id     uuid primary key references public.profiles (id) on delete cascade,
    company_id  uuid not null references public.companies (id) on delete cascade,
    permissions text[] check (permissions <@ array['bookings', 'dispatch', 'finance', 'drivers', 'fleet', 'schedule', 'reports', 'fares']),
    branch_id   uuid references public.branches (id) on delete set null,
    updated_by  uuid,
    updated_at  timestamptz not null default now()
);
alter table public.manager_access enable row level security;
revoke all on public.manager_access from anon;
revoke insert, update, delete on public.manager_access from authenticated;
create policy manager_access_select on public.manager_access for select to authenticated
    using (user_id = auth.uid() or public.is_company_owner(company_id));

-- 当前用户在该公司是否有某个模块的权限（老板、未受限的管理者都有）
create or replace function public.has_company_permission(p_company uuid, p_perm text) returns boolean
language sql stable security definer set search_path = public as $$
    select public.can_manage_company(p_company)
       and coalesce((select a.permissions is null or p_perm = any (a.permissions)
                       from manager_access a where a.user_id = auth.uid() and a.company_id = p_company), true);
$$;

-- 当前管理者被限定的分行（未受限为空）
create or replace function public.manager_branch(p_company uuid) returns uuid
language sql stable security definer set search_path = public as $$
    select a.branch_id from manager_access a where a.user_id = auth.uid() and a.company_id = p_company;
$$;

-- 这一行（属于某分行）当前用户能否看到
create or replace function public.branch_visible(p_company uuid, p_branch uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select case when b is null then true else p_branch is not distinct from b end
      from (select public.manager_branch(p_company) as b) s;
$$;

-- 老板设置管理者的权限与分行；两者都为空即恢复全部权限
create or replace function public.set_manager_access(p_user uuid, p_permissions text[], p_branch uuid default null)
returns void
language plpgsql security definer set search_path = public as $$
declare
    cid uuid := public.my_company_id();
begin
    if cid is null or not public.is_company_owner(cid) then
        raise exception '仅企业老板可以设置管理者权限' using errcode = '42501';
    end if;
    if not exists (select 1 from profiles where id = p_user and company_id = cid and role = 'admin' and company_role = 'manager') then
        raise exception '只能设置本公司的管理者' using errcode = '42501';
    end if;
    if p_permissions is not null then
        if not public.company_has_feature(cid, 'advanced_permissions') then
            raise exception 'feature_advanced_permissions: 进阶权限为 Professional 版功能，请升级套餐' using errcode = '42501';
        end if;
        if not (p_permissions <@ array['bookings', 'dispatch', 'finance', 'drivers', 'fleet', 'schedule', 'reports', 'fares']) then
            raise exception '权限项不正确' using errcode = '22023';
        end if;
    end if;
    if p_branch is not null then
        if not public.company_has_feature(cid, 'branches') then
            raise exception 'feature_branches: 多分行为 Enterprise 版功能（Business / Professional 可加购），请升级套餐或加购' using errcode = '42501';
        end if;
        if not exists (select 1 from branches where id = p_branch and company_id = cid) then
            raise exception '分行不属于本公司' using errcode = '42501';
        end if;
    end if;
    if p_permissions is null and p_branch is null then
        delete from manager_access where user_id = p_user;
    else
        insert into manager_access (user_id, company_id, permissions, branch_id, updated_by, updated_at)
        values (p_user, cid, (select array_agg(distinct x order by x) from unnest(p_permissions) x), p_branch, auth.uid(), now())
        on conflict (user_id) do update
            set company_id = excluded.company_id, permissions = excluded.permissions, branch_id = excluded.branch_id,
                updated_by = excluded.updated_by, updated_at = excluded.updated_at;
    end if;
end $$;

-- 管理者离开公司或角色变化时清除其权限设置
create or replace function public.cleanup_manager_access() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if new.company_id is distinct from old.company_id or new.role is distinct from old.role
       or new.company_role is distinct from old.company_role then
        delete from manager_access where user_id = new.id;
    end if;
    return null;
end $$;
create trigger profiles_cleanup_manager_access after update on public.profiles
    for each row execute function public.cleanup_manager_access();

-- 受限管理者的写操作检查（RPC 是 security definer，所以在表上用触发器统一把关）。
-- 订单按改动内容判断：派车 = dispatch、收款 = finance、其他 = bookings。
create or replace function public.guard_manager_scope() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    r jsonb := to_jsonb(case when tg_op = 'DELETE' then old else new end);
    o jsonb := case when tg_op = 'UPDATE' then to_jsonb(old) end;
    n jsonb := case when tg_op = 'UPDATE' then to_jsonb(new) end;
    cid uuid;
    acc manager_access;
    need text[] := array[]::text[];
    skip text[] := array['updated_at'];
    missing text;
begin
    if auth.uid() is null or public.in_system_op() then
        return case when tg_op = 'DELETE' then old else new end;
    end if;
    cid := case when tg_table_name = 'drivers' then public.profile_company((r ->> 'id')::uuid) else (r ->> 'company_id')::uuid end;
    select a.* into acc
      from manager_access a join profiles p on p.id = a.user_id
     where a.user_id = auth.uid() and a.company_id = cid and p.company_id = cid
       and p.role = 'admin' and p.company_role = 'manager';
    if acc.user_id is null then
        return case when tg_op = 'DELETE' then old else new end;
    end if;

    -- 模块权限
    if tg_table_name = 'orders' and tg_op = 'UPDATE' then
        if (n ->> 'driver_id') is distinct from (o ->> 'driver_id') or (n ->> 'vehicle_id') is distinct from (o ->> 'vehicle_id') then
            need := need || 'dispatch'::text;
            skip := skip || array['driver_id', 'vehicle_id', 'status', 'assigned_at'];
        end if;
        if (n ->> 'payment_status') is distinct from (o ->> 'payment_status') or (n ->> 'paid_amount') is distinct from (o ->> 'paid_amount')
           or (n ->> 'payment_method') is distinct from (o ->> 'payment_method') or (n ->> 'payment_note') is distinct from (o ->> 'payment_note') then
            need := need || 'finance'::text;
            skip := skip || array['payment_status', 'paid_amount', 'payment_method', 'payment_note'];
        end if;
        if (n - skip) is distinct from (o - skip) then
            need := need || 'bookings'::text;
        end if;
    elsif tg_table_name = 'orders' then
        need := array['bookings'];
    else
        need := array[tg_argv[0]];
    end if;
    if acc.permissions is not null then
        select string_agg(x, ',') into missing from unnest(need) x where not (x = any (acc.permissions));
        if missing is not null then
            raise exception 'no_permission: 你没有该操作的权限（%），请联系企业老板开通', missing using errcode = '42501';
        end if;
    end if;

    -- 分行范围
    if acc.branch_id is not null and tg_table_name in ('orders', 'vehicles', 'drivers') then
        if tg_op = 'INSERT' and new.branch_id is null then
            new.branch_id := acc.branch_id;
        end if;
        -- 原来的行（修改 / 删除）与新的行（新增 / 修改）都必须属于该分行
        if (tg_op = 'UPDATE' and (o ->> 'branch_id') is distinct from acc.branch_id::text)
           or (tg_op = 'DELETE' and (r ->> 'branch_id') is distinct from acc.branch_id::text)
           or (tg_op <> 'DELETE' and new.branch_id is distinct from acc.branch_id) then
            raise exception 'branch_scope: 只能管理你负责的分行' using errcode = '42501';
        end if;
        if tg_table_name = 'orders' and tg_op = 'UPDATE' and new.driver_id is not null
           and (n ->> 'driver_id') is distinct from (o ->> 'driver_id')
           and (not exists (select 1 from drivers where id = new.driver_id and branch_id = acc.branch_id)
                or not exists (select 1 from vehicles where id = new.vehicle_id and branch_id = acc.branch_id)) then
            raise exception 'branch_scope: 只能指派本分行的司机和车辆' using errcode = '42501';
        end if;
    end if;
    return case when tg_op = 'DELETE' then old else new end;
end $$;

create trigger orders_manager_scope before insert or update or delete on public.orders
    for each row execute function public.guard_manager_scope('bookings');
create trigger vehicles_manager_scope before insert or update or delete on public.vehicles
    for each row execute function public.guard_manager_scope('fleet');
create trigger vehicle_maintenance_manager_scope before insert or update or delete on public.vehicle_maintenance
    for each row execute function public.guard_manager_scope('fleet');
create trigger drivers_manager_scope before update or delete on public.drivers
    for each row execute function public.guard_manager_scope('drivers');
create trigger driver_shifts_manager_scope before insert or update or delete on public.driver_shifts
    for each row execute function public.guard_manager_scope('schedule');
create trigger company_expenses_manager_scope before insert or update or delete on public.company_expenses
    for each row execute function public.guard_manager_scope('finance');
create trigger fare_rules_manager_scope before insert or update or delete on public.fare_rules
    for each row execute function public.guard_manager_scope('fares');

-- 读取范围：受限分行的管理者只看到本分行的订单、车辆、司机
drop policy orders_select_party on public.orders;
create policy orders_select_party on public.orders for select to authenticated
    using (passenger_id = auth.uid() or driver_id = auth.uid()
           or (public.can_manage_company(company_id) and public.branch_visible(company_id, branch_id)));
drop policy vehicles_select on public.vehicles;
create policy vehicles_select on public.vehicles for select to authenticated
    using (driver_id = auth.uid()
           or (public.can_manage_company(company_id) and public.branch_visible(company_id, branch_id))
           or exists (select 1 from public.orders o
                       where o.vehicle_id = vehicles.id and (o.passenger_id = auth.uid() or o.driver_id = auth.uid())));
drop policy vehicles_company_write on public.vehicles;
create policy vehicles_company_write on public.vehicles for all to authenticated
    using (company_id is not null and public.can_manage_company(company_id) and public.branch_visible(company_id, branch_id))
    with check (company_id is not null and public.can_manage_company(company_id) and public.branch_visible(company_id, branch_id));
drop policy drivers_select on public.drivers;
create policy drivers_select on public.drivers for select to authenticated
    using (id = auth.uid() or public.is_admin() or public.shares_active_order_with(id)
           or (public.is_company_admin(public.profile_company(id)) and public.branch_visible(public.profile_company(id), branch_id)));
drop policy drivers_admin_update on public.drivers;
create policy drivers_admin_update on public.drivers for update to authenticated
    using (public.can_manage_company(public.profile_company(id)) and public.branch_visible(public.profile_company(id), branch_id))
    with check (public.can_manage_company(public.profile_company(id)) and public.branch_visible(public.profile_company(id), branch_id));

-- 订单归属分行（save_booking 不含分行；受限管理者新建的订单自动归到其分行）
create or replace function public.set_booking_branch(p_order_id uuid, p_branch uuid) returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    result public.orders;
begin
    update orders set branch_id = p_branch
     where id = p_order_id and public.has_company_permission(company_id, 'bookings')
       and public.branch_visible(company_id, branch_id)
    returning * into result;
    if result.id is null then
        raise exception '订单不存在或无权操作' using errcode = '42501';
    end if;
    return result;
end $$;

-- ---------------------------------------------------------------------
-- 3. 报表
-- ---------------------------------------------------------------------
-- 基础营运报表：增加“报表”权限检查与分行范围（其余与原版相同）
create or replace function public.company_report(p_company_id uuid, p_from timestamptz, p_to timestamptz)
returns table (dimension text, key text, label text, currency text,
               bookings bigint, completed bigint, cancelled bigint,
               revenue numeric, collected numeric, expenses numeric, distance_km bigint)
language plpgsql stable security definer set search_path = public as $$
#variable_conflict use_column
begin
    if not public.has_company_permission(p_company_id, 'reports') then
        raise exception '仅本公司管理员可查看' using errcode = '42501';
    end if;
    return query
    with base as (
        select o.*, coalesce(o.final_fare, o.agreed_price, o.estimated_fare) as amount,
               coalesce(o.toll_fee, 0) + coalesce(o.fuel_fee, 0) + coalesce(o.parking_fee, 0) + coalesce(o.other_fee, 0) as cost,
               case when o.odometer_end is not null and o.odometer_start is not null then o.odometer_end - o.odometer_start end as km
          from orders o
         where o.company_id = p_company_id
           and coalesce(o.scheduled_at, o.created_at) >= p_from and coalesce(o.scheduled_at, o.created_at) < p_to
           and public.branch_visible(p_company_id, o.branch_id)
    ), keyed as (
        select 'total'::text as dim, ''::text as k, ''::text as lbl, b.* from base b
        union all
        select 'driver', b.driver_id::text, coalesce(p.full_name, ''), b.* from base b
          left join profiles p on p.id = b.driver_id where b.driver_id is not null
        union all
        select 'vehicle', b.vehicle_id::text, coalesce(v.plate_number, ''), b.* from base b
          left join vehicles v on v.id = b.vehicle_id where b.vehicle_id is not null
        union all
        select 'service', b.service_type, b.service_type, b.* from base b
    )
    select kd.dim, kd.k, max(kd.lbl), coalesce(kd.currency::text, ''),
           count(*), count(*) filter (where kd.status = 'completed'), count(*) filter (where kd.status = 'cancelled'),
           coalesce(sum(kd.amount) filter (where kd.status = 'completed'), 0),
           coalesce(sum(kd.paid_amount) filter (where kd.status <> 'cancelled'), 0),
           coalesce(sum(kd.cost) filter (where kd.status <> 'cancelled'), 0),
           coalesce(sum(kd.km) filter (where kd.status <> 'cancelled'), 0)::bigint
      from keyed kd
     group by kd.dim, kd.k, kd.currency
     order by kd.dim, count(*) desc;
end $$;

-- 报表类函数的共同检查：本公司、报表 / 财务权限、套餐模块、日期范围
create or replace function public.require_analytics(p_perm text, p_feature text, p_from date, p_to date, p_tz text) returns uuid
language plpgsql stable security definer set search_path = public as $$
declare
    cid uuid := public.my_company_id();
begin
    if cid is null or not public.has_company_permission(cid, p_perm) then
        raise exception '仅本公司管理员可查看' using errcode = '42501';
    end if;
    if not public.company_has_feature(cid, p_feature) then
        raise exception 'feature_%: 该功能不在当前套餐内，请升级套餐或加购', p_feature using errcode = '42501';
    end if;
    if p_from is null or p_to is null or p_to < p_from or p_to - p_from > 400 then
        raise exception '日期范围不正确（最长 400 天）' using errcode = '22023';
    end if;
    if not exists (select 1 from pg_timezone_names where name = p_tz) then
        raise exception '时区不正确' using errcode = '22023';
    end if;
    return cid;
end $$;

-- 订单金额、行程成本、本地日期（报表共用）
create or replace view public.order_figures with (security_invoker = true) as
select o.id, o.company_id, o.branch_id, o.driver_id, o.vehicle_id, o.passenger_id, o.status, o.service_type, o.city_code,
       o.customer_name, o.customer_phone, o.currency::text as currency, o.payment_status, o.scheduled_at, o.created_at, o.completed_at,
       coalesce(o.final_fare, o.agreed_price, o.estimated_fare) as amount,
       coalesce(o.paid_amount, 0) as paid,
       coalesce(o.toll_fee, 0) + coalesce(o.fuel_fee, 0) + coalesce(o.parking_fee, 0) + coalesce(o.other_fee, 0) as trip_cost,
       case when o.odometer_end is not null and o.odometer_start is not null then o.odometer_end - o.odometer_start end as km
  from public.orders o;
revoke all on public.order_figures from anon;

-- 进阶报表：趋势（按日 / 周 / 月），含公司费用
create or replace function public.report_trend(p_from date, p_to date, p_bucket text, p_tz text default 'Asia/Kuala_Lumpur')
returns table (period date, currency text, bookings bigint, completed bigint, cancelled bigint,
               revenue numeric, collected numeric, trip_cost numeric, expenses numeric)
language plpgsql stable security definer set search_path = public as $$
#variable_conflict use_column
declare
    cid uuid;
begin
    if p_bucket not in ('day', 'week', 'month') then
        raise exception '统计周期不正确' using errcode = '22023';
    end if;
    cid := public.require_analytics('reports', 'advanced_reports', p_from, p_to, p_tz);
    return query
    with o as (
        select date_trunc(p_bucket, (coalesce(f.scheduled_at, f.created_at) at time zone p_tz))::date as period, f.*
          from order_figures f
         where f.company_id = cid and public.branch_visible(cid, f.branch_id)
           and (coalesce(f.scheduled_at, f.created_at) at time zone p_tz)::date between p_from and p_to
    ), oa as (
        select o.period, o.currency, count(*) as b, count(*) filter (where o.status = 'completed') as c,
               count(*) filter (where o.status = 'cancelled') as x,
               coalesce(sum(o.amount) filter (where o.status = 'completed'), 0) as rev,
               coalesce(sum(o.paid) filter (where o.status <> 'cancelled'), 0) as col,
               coalesce(sum(o.trip_cost) filter (where o.status <> 'cancelled'), 0) as tc
          from o group by o.period, o.currency
    ), ea as (
        select date_trunc(p_bucket, e.expense_date)::date as period, e.currency::text as currency, sum(e.amount) as amt
          from company_expenses e
          left join vehicles v on v.id = e.vehicle_id
         where e.company_id = cid and e.status in ('approved', 'paid') and e.expense_date between p_from and p_to
           and public.branch_visible(cid, v.branch_id)
         group by 1, 2
    )
    select coalesce(oa.period, ea.period), coalesce(oa.currency, ea.currency),
           coalesce(oa.b, 0), coalesce(oa.c, 0), coalesce(oa.x, 0),
           coalesce(oa.rev, 0), coalesce(oa.col, 0), coalesce(oa.tc, 0), coalesce(ea.amt, 0)
      from oa full join ea on ea.period = oa.period and ea.currency = oa.currency
     order by 1, 2;
end $$;

-- 多维报表：行维度 × 列维度（列维度可为 none）
-- 维度：driver / vehicle / service / department / branch / month / customer / city
create or replace function public.report_pivot(p_from date, p_to date, p_row text, p_col text default 'none',
                                               p_tz text default 'Asia/Kuala_Lumpur')
returns table (row_key text, row_label text, col_key text, col_label text, currency text,
               bookings bigint, completed bigint, cancelled bigint, revenue numeric, collected numeric,
               trip_cost numeric, distance_km bigint)
language plpgsql stable security definer set search_path = public as $$
#variable_conflict use_column
declare
    cid uuid;
    dims text[] := array['driver', 'vehicle', 'service', 'department', 'branch', 'month', 'customer', 'city'];
begin
    if not (p_row = any (dims)) or not (coalesce(p_col, 'none') = any (dims || 'none'::text)) then
        raise exception '统计维度不正确' using errcode = '22023';
    end if;
    cid := public.require_analytics('reports', 'multi_reports', p_from, p_to, p_tz);
    return query
    with base as (
        select f.*,
               jsonb_build_object(
                   'driver', f.driver_id, 'vehicle', f.vehicle_id, 'service', f.service_type,
                   'department', coalesce(d.department_id, v.department_id), 'branch', f.branch_id,
                   'month', to_char(coalesce(f.scheduled_at, f.created_at) at time zone p_tz, 'YYYY-MM'),
                   'customer', coalesce(lower(trim(f.customer_name)), f.passenger_id::text), 'city', f.city_code,
                   'none', '') as k,
               jsonb_build_object(
                   'driver', p.full_name, 'vehicle', v.plate_number, 'service', f.service_type,
                   'department', dp.name, 'branch', br.name,
                   'month', to_char(coalesce(f.scheduled_at, f.created_at) at time zone p_tz, 'YYYY-MM'),
                   'customer', coalesce(f.customer_name, pp.full_name), 'city', f.city_code,
                   'none', '') as l
          from order_figures f
          left join drivers d on d.id = f.driver_id
          left join profiles p on p.id = f.driver_id
          left join vehicles v on v.id = f.vehicle_id
          left join departments dp on dp.id = coalesce(d.department_id, v.department_id)
          left join branches br on br.id = f.branch_id
          left join profiles pp on pp.id = f.passenger_id
         where f.company_id = cid and public.branch_visible(cid, f.branch_id)
           and (coalesce(f.scheduled_at, f.created_at) at time zone p_tz)::date between p_from and p_to
    )
    select coalesce(b.k ->> p_row, ''), coalesce(max(b.l ->> p_row), ''),
           coalesce(b.k ->> coalesce(p_col, 'none'), ''), coalesce(max(b.l ->> coalesce(p_col, 'none')), ''),
           b.currency, count(*), count(*) filter (where b.status = 'completed'), count(*) filter (where b.status = 'cancelled'),
           coalesce(sum(b.amount) filter (where b.status = 'completed'), 0),
           coalesce(sum(b.paid) filter (where b.status <> 'cancelled'), 0),
           coalesce(sum(b.trip_cost) filter (where b.status <> 'cancelled'), 0),
           coalesce(sum(b.km) filter (where b.status <> 'cancelled'), 0)::bigint
      from base b
     group by b.k ->> p_row, b.k ->> coalesce(p_col, 'none'), b.currency
     order by count(*) desc;
end $$;

-- ---------------------------------------------------------------------
-- 4. 进阶财务
-- ---------------------------------------------------------------------
-- 应收账龄：已完成未收清的订单，按客户与币种，按完成日期计账龄
create or replace function public.receivables_aging(p_as_of date default null, p_tz text default 'Asia/Kuala_Lumpur')
returns table (customer_key text, customer_name text, customer_phone text, currency text, orders bigint,
               outstanding numeric, d0_30 numeric, d31_60 numeric, d61_90 numeric, d90_plus numeric, oldest date)
language plpgsql stable security definer set search_path = public as $$
#variable_conflict use_column
declare
    as_of date := coalesce(p_as_of, (now() at time zone p_tz)::date);   -- 默认为当地今天
    cid uuid := public.require_analytics('finance', 'advanced_finance', as_of, as_of, p_tz);
begin
    return query
    with due as (
        select coalesce(lower(trim(f.customer_name)), f.passenger_id::text, '') as ck, f.customer_name as cn, f.customer_phone as cp,
               f.currency, greatest(f.amount - f.paid, 0) as owed,
               as_of - (coalesce(f.completed_at, f.scheduled_at, f.created_at) at time zone p_tz)::date as age,
               (coalesce(f.completed_at, f.scheduled_at, f.created_at) at time zone p_tz)::date as d
          from order_figures f
         where f.company_id = cid and f.status = 'completed' and f.payment_status <> 'paid'
           and public.branch_visible(cid, f.branch_id)
           and (coalesce(f.completed_at, f.scheduled_at, f.created_at) at time zone p_tz)::date <= as_of
    )
    select due.ck, max(due.cn), max(due.cp), due.currency, count(*), sum(due.owed),
           coalesce(sum(due.owed) filter (where due.age <= 30), 0),
           coalesce(sum(due.owed) filter (where due.age between 31 and 60), 0),
           coalesce(sum(due.owed) filter (where due.age between 61 and 90), 0),
           coalesce(sum(due.owed) filter (where due.age > 90), 0),
           min(due.d)
      from due where due.owed > 0
     group by due.ck, due.currency
     order by sum(due.owed) desc;
end $$;

-- 批量对账收款：把多张已完成的订单标记为已收清
create or replace function public.record_payments(p_order_ids uuid[], p_method text default null, p_note text default null)
returns int
language plpgsql security definer set search_path = public as $$
declare
    cid uuid := public.require_analytics('finance', 'advanced_finance', current_date, current_date, 'UTC');
    n int;
begin
    if coalesce(array_length(p_order_ids, 1), 0) = 0 or array_length(p_order_ids, 1) > 500 then
        raise exception '请选择 1–500 张订单' using errcode = '22023';
    end if;
    update orders
       set payment_status = 'paid',
           paid_amount = coalesce(final_fare, agreed_price, estimated_fare, paid_amount),
           payment_method = coalesce(nullif(trim(p_method), ''), payment_method),
           payment_note = coalesce(nullif(trim(p_note), ''), payment_note)
     where id = any (p_order_ids) and company_id = cid and status = 'completed' and payment_status <> 'paid'
       and public.branch_visible(cid, branch_id);
    get diagnostics n = row_count;
    return n;
end $$;

-- 单车利润：营收 − 行程成本（过路 / 油 / 停车等）− 该车的公司费用
create or replace function public.vehicle_profit(p_from date, p_to date, p_tz text default 'Asia/Kuala_Lumpur')
returns table (vehicle_id uuid, plate_number text, currency text, trips bigint, revenue numeric, collected numeric,
               trip_cost numeric, expenses numeric, profit numeric, distance_km bigint)
language plpgsql stable security definer set search_path = public as $$
#variable_conflict use_column
declare
    cid uuid := public.require_analytics('finance', 'advanced_finance', p_from, p_to, p_tz);
begin
    return query
    with oa as (
        select f.vehicle_id as vid, f.currency as cur, count(*) as t, sum(f.amount) as rev, sum(f.paid) as col,
               sum(f.trip_cost) as tc, coalesce(sum(f.km), 0) as km
          from order_figures f
         where f.company_id = cid and f.status = 'completed' and f.vehicle_id is not null
           and public.branch_visible(cid, f.branch_id)
           and (coalesce(f.scheduled_at, f.created_at) at time zone p_tz)::date between p_from and p_to
         group by 1, 2
    ), ea as (
        select e.vehicle_id as vid, e.currency::text as cur, sum(e.amount) as amt
          from company_expenses e
         where e.company_id = cid and e.vehicle_id is not null and e.status in ('approved', 'paid')
           and e.expense_date between p_from and p_to
         group by 1, 2
    )
    select v.id, v.plate_number, coalesce(oa.cur, ea.cur), coalesce(oa.t, 0), coalesce(oa.rev, 0), coalesce(oa.col, 0),
           coalesce(oa.tc, 0), coalesce(ea.amt, 0), coalesce(oa.rev, 0) - coalesce(oa.tc, 0) - coalesce(ea.amt, 0),
           coalesce(oa.km, 0)::bigint
      from oa full join ea on ea.vid = oa.vid and ea.cur = oa.cur
      join vehicles v on v.id = coalesce(oa.vid, ea.vid)
     where public.branch_visible(cid, v.branch_id)
     order by 9 desc;
end $$;

-- ---------------------------------------------------------------------
-- 5. 开放 API（密钥只保存 SHA-256 摘要；明文只在生成时显示一次）
-- ---------------------------------------------------------------------
create table public.company_api_keys (
    id            uuid primary key default gen_random_uuid(),
    company_id    uuid not null references public.companies (id) on delete cascade,
    name          text not null check (char_length(trim(name)) between 1 and 60),
    prefix        text not null,
    key_hash      text not null unique,
    can_write     boolean not null default false,
    created_by    uuid references public.profiles (id) on delete set null,
    created_at    timestamptz not null default now(),
    last_used_at  timestamptz,
    revoked_at    timestamptz
);
create index company_api_keys_company on public.company_api_keys (company_id);
alter table public.company_api_keys enable row level security;
revoke all on public.company_api_keys from anon;
revoke insert, update, delete on public.company_api_keys from authenticated;
create policy company_api_keys_select on public.company_api_keys for select to authenticated
    using (public.is_company_owner(company_id));

-- 每分钟调用次数（限流）
create table public.company_api_usage (
    key_id   uuid not null references public.company_api_keys (id) on delete cascade,
    minute   timestamptz not null,
    calls    int not null default 0,
    primary key (key_id, minute)
);
alter table public.company_api_usage enable row level security;
revoke all on public.company_api_usage from anon, authenticated;

create or replace function public.api_key_hash(p_key text) returns text
language sql immutable as $$ select encode(sha256(convert_to(p_key, 'UTF8')), 'hex'); $$;

create or replace function public.create_api_key(p_name text, p_write boolean default false)
returns table (id uuid, api_key text)
language plpgsql security definer set search_path = public as $$
#variable_conflict use_column
declare
    cid uuid := public.my_company_id();
    k text := 'tpk_' || replace(gen_random_uuid()::text, '-', '') || replace(gen_random_uuid()::text, '-', '');
    new_id uuid;
begin
    if cid is null or not public.is_company_owner(cid) then
        raise exception '仅企业老板可以管理 API 密钥' using errcode = '42501';
    end if;
    if not public.company_has_feature(cid, 'api') then
        raise exception 'feature_api: 开放 API 为 Enterprise 版功能，请升级套餐' using errcode = '42501';
    end if;
    if (select count(*) from company_api_keys where company_id = cid and revoked_at is null) >= 10 then
        raise exception '最多同时保留 10 个有效密钥，请先停用不用的密钥' using errcode = 'P0001';
    end if;
    insert into company_api_keys (company_id, name, prefix, key_hash, can_write, created_by)
    values (cid, trim(p_name), left(k, 12), public.api_key_hash(k), coalesce(p_write, false), auth.uid())
    returning company_api_keys.id into new_id;
    return query select new_id, k;
end $$;

create or replace function public.revoke_api_key(p_id uuid) returns void
language plpgsql security definer set search_path = public as $$
begin
    update company_api_keys set revoked_at = now()
     where id = p_id and revoked_at is null and public.is_company_owner(company_id);
    if not found then
        raise exception '密钥不存在或已停用' using errcode = 'P0002';
    end if;
end $$;

-- 以下 api_* 只给 Edge Function（service_role）调用：校验密钥、套餐、服务状态、限流后以老板身份执行
create or replace function public.api_authenticate(p_key text, p_write boolean default false)
returns public.company_api_keys
language plpgsql security definer set search_path = public as $$
declare
    k company_api_keys;
    n int;
    owner_id uuid;
begin
    select * into k from company_api_keys where key_hash = public.api_key_hash(coalesce(p_key, '')) and revoked_at is null;
    if k.id is null then
        raise exception 'api_unauthorized: API 密钥无效或已停用' using errcode = '28000';
    end if;
    if not public.company_has_feature(k.company_id, 'api') then
        raise exception 'api_feature: 当前套餐不含开放 API' using errcode = '42501';
    end if;
    if not public.company_service_active(k.company_id) then
        raise exception 'api_inactive: 公司服务未开通或已暂停' using errcode = '42501';
    end if;
    if p_write and not k.can_write then
        raise exception 'api_read_only: 该密钥只读' using errcode = '42501';
    end if;
    insert into company_api_usage (key_id, minute, calls) values (k.id, date_trunc('minute', now()), 1)
    on conflict (key_id, minute) do update set calls = company_api_usage.calls + 1
    returning calls into n;
    if n > 120 then
        raise exception 'api_rate_limited: 每分钟最多 120 次请求' using errcode = 'P0001';
    end if;
    delete from company_api_usage where key_id = k.id and minute < now() - interval '1 hour';
    update company_api_keys set last_used_at = now() where id = k.id;
    -- 之后的函数调用以企业老板身份执行，复用全部权限与校验
    select id into owner_id from profiles where company_id = k.company_id and role = 'admin' and company_role = 'owner' limit 1;
    if owner_id is null then
        raise exception 'api_inactive: 公司没有老板账号' using errcode = '42501';
    end if;
    perform set_config('request.jwt.claim.sub', owner_id::text, true);
    return k;
end $$;

create or replace function public.api_bookings(p_key text, p_from timestamptz, p_to timestamptz, p_status text default null)
returns jsonb
language plpgsql security definer set search_path = public as $$
declare
    k company_api_keys := public.api_authenticate(p_key);
begin
    return coalesce((
        select jsonb_agg(jsonb_build_object(
                   'id', o.id, 'order_no', o.order_no, 'status', o.status, 'service_type', o.service_type,
                   'vehicle_class', o.vehicle_class, 'city_code', o.city_code, 'currency', o.currency,
                   'customer_name', o.customer_name, 'customer_phone', o.customer_phone, 'pax', o.pax, 'flight_no', o.flight_no,
                   'pickup_address', o.pickup_address, 'dropoff_address', o.dropoff_address, 'scheduled_at', o.scheduled_at,
                   'agreed_price', o.agreed_price, 'final_fare', o.final_fare, 'payment_status', o.payment_status,
                   'paid_amount', o.paid_amount, 'driver_id', o.driver_id, 'vehicle_id', o.vehicle_id, 'branch_id', o.branch_id,
                   'created_at', o.created_at, 'completed_at', o.completed_at) order by coalesce(o.scheduled_at, o.created_at))
          from (select * from orders
                 where company_id = k.company_id
                   and coalesce(scheduled_at, created_at) >= coalesce(p_from, now() - interval '30 days')
                   and coalesce(scheduled_at, created_at) < coalesce(p_to, now() + interval '30 days')
                   and (p_status is null or status::text = p_status)
                 order by coalesce(scheduled_at, created_at) limit 500) o), '[]'::jsonb);
end $$;

create or replace function public.api_drivers(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
    k company_api_keys := public.api_authenticate(p_key);
begin
    return coalesce((
        select jsonb_agg(jsonb_build_object(
                   'id', d.id, 'full_name', p.full_name, 'employee_no', d.employee_no, 'employment_status', d.employment_status,
                   'verification_status', d.verification_status, 'online_status', d.online_status,
                   'department_id', d.department_id, 'branch_id', d.branch_id) order by p.full_name)
          from drivers d join profiles p on p.id = d.id
         where p.company_id = k.company_id and p.role = 'driver'), '[]'::jsonb);
end $$;

create or replace function public.api_vehicles(p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
    k company_api_keys := public.api_authenticate(p_key);
begin
    return coalesce((
        select jsonb_agg(jsonb_build_object(
                   'id', v.id, 'plate_number', v.plate_number, 'brand', v.brand, 'model', v.model,
                   'vehicle_class', v.vehicle_class, 'fleet_status', v.fleet_status,
                   'department_id', v.department_id, 'branch_id', v.branch_id) order by v.plate_number)
          from vehicles v where v.company_id = k.company_id), '[]'::jsonb);
end $$;

create or replace function public.api_report(p_key text, p_from timestamptz, p_to timestamptz) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
    k company_api_keys := public.api_authenticate(p_key);
begin
    return coalesce((select jsonb_agg(to_jsonb(r)) from public.company_report(k.company_id, p_from, p_to) r), '[]'::jsonb);
end $$;

create or replace function public.api_create_booking(p_key text, p_data jsonb) returns jsonb
language plpgsql security definer set search_path = public as $$
declare
    k company_api_keys := public.api_authenticate(p_key, true);
    o orders;
begin
    o := public.save_booking(null, k.company_id, p_data);
    if nullif(p_data ->> 'branch_id', '') is not null then
        o := public.set_booking_branch(o.id, (p_data ->> 'branch_id')::uuid);
    end if;
    return jsonb_build_object('id', o.id, 'order_no', o.order_no, 'status', o.status);
end $$;

-- ---------------------------------------------------------------------
-- 6. 函数权限
-- ---------------------------------------------------------------------
revoke all on function public.guard_org_structure(), public.guard_org_refs(), public.cleanup_manager_access(),
                       public.guard_manager_scope(), public.require_analytics(text, text, date, date, text)
    from public, anon, authenticated;
revoke all on function public.has_company_permission(uuid, text), public.manager_branch(uuid), public.branch_visible(uuid, uuid),
                       public.set_manager_access(uuid, text[], uuid), public.set_booking_branch(uuid, uuid),
                       public.report_trend(date, date, text, text), public.report_pivot(date, date, text, text, text),
                       public.receivables_aging(date, text), public.record_payments(uuid[], text, text),
                       public.vehicle_profit(date, date, text), public.create_api_key(text, boolean), public.revoke_api_key(uuid)
    from public, anon;
grant execute on function public.has_company_permission(uuid, text), public.manager_branch(uuid), public.branch_visible(uuid, uuid),
                          public.set_manager_access(uuid, text[], uuid), public.set_booking_branch(uuid, uuid),
                          public.report_trend(date, date, text, text), public.report_pivot(date, date, text, text, text),
                          public.receivables_aging(date, text), public.record_payments(uuid[], text, text),
                          public.vehicle_profit(date, date, text), public.create_api_key(text, boolean), public.revoke_api_key(uuid)
    to authenticated;
revoke all on function public.api_authenticate(text, boolean), public.api_bookings(text, timestamptz, timestamptz, text),
                       public.api_drivers(text), public.api_vehicles(text), public.api_report(text, timestamptz, timestamptz),
                       public.api_create_booking(text, jsonb)
    from public, anon, authenticated;
grant execute on function public.api_authenticate(text, boolean), public.api_bookings(text, timestamptz, timestamptz, text),
                          public.api_drivers(text), public.api_vehicles(text), public.api_report(text, timestamptz, timestamptz),
                          public.api_create_booking(text, jsonb)
    to service_role;
