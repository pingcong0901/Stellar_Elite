-- =====================================================================
-- 多公司（SaaS）：一个途脉 App 服务多家运营公司
--
-- 平台方（途脉）只提供软件，按月 / 年收取固定服务费；运营公司（承运方）自行负责执照、司机、车辆、保险、收款。
--
--   * 平台管理员：role = 'admin' 且 company_id 为空。管理公司、订阅、城市、汇率。
--   * 公司管理员：role = 'admin' 且 company_id = 该公司。只能看到 / 管理本公司的司机、订单、价格。
--   * 司机：用公司邀请码加入公司（profiles.company_id），只能接本公司的单，由本公司审核。
--   * 乘客：下单时选择城市与承运公司，订单记录承运公司（orders.company_id）。
--   * 订阅：subscription_ends_at + grace_days 之后（或被手动暂停）该公司停止接新单，进行中的行程可以走完。
--
-- 注意：is_admin() 从本迁移起表示“平台管理员”。已有的管理员账号（company_id 为空）自动成为平台管理员。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 公司
-- ---------------------------------------------------------------------
create table public.companies (
    id                    uuid primary key default gen_random_uuid(),
    code                  text not null unique check (code ~ '^[A-Z0-9]{2,8}$'),   -- 简称，用于订单号
    name_zh               text not null,
    name_en               text not null,
    license_no            text,              -- 运营执照号：由公司提供，平台不审核、不担保
    contact_phone         text,              -- 乘客可见的客服电话
    contact_email         text,
    join_code             text not null unique default upper(substr(md5(gen_random_uuid()::text), 1, 8)),  -- 司机邀请码
    plan                  text not null default 'monthly' check (plan in ('monthly', 'yearly')),
    subscription_ends_at  timestamptz not null,
    grace_days            int not null default 7 check (grace_days between 0 and 90),
    suspended             boolean not null default false,   -- 平台手动暂停
    note                  text,              -- 平台内部备注（合同号、联系人等）
    created_at            timestamptz not null default now(),
    updated_at            timestamptz not null default now()
);
create trigger companies_updated_at before update on public.companies for each row execute function public.set_updated_at();

-- 演示公司：承接本迁移之前的数据，方便测试。正式客户在后台新建。
insert into public.companies (id, code, name_zh, name_en, subscription_ends_at, note)
values ('00000000-0000-0000-0000-0000000d0001', 'DEMO', '演示运营公司', 'Demo Operator', now() + interval '30 days',
        '系统自动创建的演示公司，可改名或暂停');

-- ---------------------------------------------------------------------
-- 归属：管理员 / 司机属于公司；订单、价格按公司
-- ---------------------------------------------------------------------
alter table public.profiles add column company_id uuid references public.companies (id) on delete set null;
update public.profiles set company_id = '00000000-0000-0000-0000-0000000d0001' where role = 'driver';
create index profiles_company_idx on public.profiles (company_id) where company_id is not null;

alter table public.orders add column company_id uuid references public.companies (id);
update public.orders set company_id = '00000000-0000-0000-0000-0000000d0001' where company_id is null;
alter table public.orders alter column company_id set not null;
create index orders_company_idx on public.orders (company_id, created_at desc);
create index orders_company_pending_idx on public.orders (company_id, city_code, vehicle_class, created_at) where status = 'pending';

alter table public.fare_rules add column company_id uuid references public.companies (id) on delete cascade;
update public.fare_rules set company_id = '00000000-0000-0000-0000-0000000d0001' where company_id is null;
alter table public.fare_rules alter column company_id set not null;
alter table public.fare_rules drop constraint fare_rules_pkey;
alter table public.fare_rules add primary key (company_id, city_code, vehicle_class);

-- ---------------------------------------------------------------------
-- 身份判断（security definer，避免 RLS 递归）
-- ---------------------------------------------------------------------
create or replace function public.is_admin() returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.profiles where id = auth.uid() and role = 'admin' and company_id is null);
$$;

create or replace function public.my_company_id() returns uuid
language sql stable security definer set search_path = public as $$
    select company_id from public.profiles where id = auth.uid();
$$;

create or replace function public.is_company_admin(p_company uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select p_company is not null and exists (
        select 1 from public.profiles where id = auth.uid() and role = 'admin' and company_id = p_company);
$$;

create or replace function public.can_manage_company(p_company uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select public.is_admin() or public.is_company_admin(p_company);
$$;

create or replace function public.profile_company(p_user uuid) returns uuid
language sql stable security definer set search_path = public as $$
    select company_id from public.profiles where id = p_user;
$$;

-- 公司当前是否可接新单（未暂停，且未超过到期日 + 宽限期）
create or replace function public.company_service_active(p_company uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.companies c
                    where c.id = p_company and not c.suspended
                      and now() < c.subscription_ends_at + make_interval(days => c.grace_days));
$$;

-- 公司管理员能看到的用户：本公司成员，以及本公司订单的乘客
create or replace function public.company_admin_sees_profile(p_user uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (
        select 1 from public.profiles me
         where me.id = auth.uid() and me.role = 'admin' and me.company_id is not null
           and (exists (select 1 from public.profiles t where t.id = p_user and t.company_id = me.company_id)
             or exists (select 1 from public.orders o where o.passenger_id = p_user and o.company_id = me.company_id)));
$$;

-- ---------------------------------------------------------------------
-- 注册：司机可在注册时填写公司邀请码（metadata.company_code）直接加入公司
-- ---------------------------------------------------------------------
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    requested public.user_role;
    meta_phone text := nullif(trim(new.raw_user_meta_data ->> 'phone'), '');
    v_company uuid;
begin
    requested := case new.raw_user_meta_data ->> 'role' when 'driver' then 'driver'::public.user_role
                                                        else 'passenger'::public.user_role end;
    if meta_phone is not null and meta_phone !~ '^\+[1-9][0-9]{6,14}$' then
        meta_phone := null;
    end if;
    if requested = 'driver' then
        select id into v_company from companies
         where join_code = upper(trim(coalesce(new.raw_user_meta_data ->> 'company_code', '')));
    end if;
    insert into public.profiles (id, role, full_name, phone, preferred_language, company_id)
    values (new.id, requested, new.raw_user_meta_data ->> 'full_name', coalesce(new.phone, meta_phone),
            case new.raw_user_meta_data ->> 'language' when 'en' then 'en'::public.app_language
                                                       when 'zh' then 'zh'::public.app_language end,
            v_company);
    if requested = 'driver' then
        insert into public.drivers (id) values (new.id);
    end if;
    return new;
end $$;

-- ---------------------------------------------------------------------
-- 敏感字段守护
-- ---------------------------------------------------------------------
create or replace function public.guard_profile_update() returns trigger
language plpgsql as $$
begin
    if auth.uid() is not null and not public.in_system_op() and not public.is_admin()
       and (new.role is distinct from old.role or new.company_id is distinct from old.company_id) then
        raise exception '无权修改账号角色或所属公司' using errcode = '42501';
    end if;
    return new;
end $$;

create or replace function public.guard_driver_update() returns trigger
language plpgsql as $$
begin
    if auth.uid() is not null and not public.in_system_op()
       and not public.can_manage_company(public.profile_company(old.id)) then
        if new.verification_status is distinct from old.verification_status
           or new.rating is distinct from old.rating
           or new.city_code is distinct from old.city_code then
            raise exception '无权修改审核状态、评分或运营城市' using errcode = '42501';
        end if;
        -- 司机自己只能在 offline/online 之间切换；busy 由接单/完单函数维护
        if new.online_status is distinct from old.online_status then
            if new.online_status = 'busy' or old.online_status = 'busy' then
                raise exception '行程进行中不能手动切换状态' using errcode = '42501';
            end if;
            if new.online_status = 'online' and new.verification_status <> 'approved' then
                raise exception '资质审核通过后才能上线' using errcode = '42501';
            end if;
            if new.online_status = 'online' and not public.company_service_active(public.profile_company(old.id)) then
                raise exception '所属公司未开通或已暂停服务' using errcode = '42501';
            end if;
        end if;
    end if;
    return new;
end $$;

-- ---------------------------------------------------------------------
-- 计价：按公司 + 城市 + 车型
-- ---------------------------------------------------------------------
drop function if exists public.estimate_fare(text, public.vehicle_class, numeric);
create or replace function public.estimate_fare(p_company uuid, p_city text, p_class public.vehicle_class, p_km numeric)
returns numeric language plpgsql stable as $$
declare
    r public.fare_rules;
begin
    select * into r from public.fare_rules where company_id = p_company and city_code = p_city and vehicle_class = p_class;
    if not found then
        raise exception '该公司在此城市未开通此车型' using errcode = 'P0001';
    end if;
    return round(greatest(r.minimum_fare, r.base_fare + r.per_km * p_km + r.per_minute * (p_km / 30.0 * 60)), 2);
end $$;

-- ---------------------------------------------------------------------
-- 乘客端用：所有公司的公开信息（不含邀请码、订阅、备注）
-- ---------------------------------------------------------------------
create or replace function public.public_companies()
returns table (id uuid, code text, name_zh text, name_en text, license_no text, contact_phone text,
               service_active boolean, city_codes text[])
language sql stable security definer set search_path = public as $$
    select c.id, c.code, c.name_zh, c.name_en, c.license_no, c.contact_phone,
           public.company_service_active(c.id),
           coalesce((select array_agg(distinct f.city_code order by f.city_code) from fare_rules f where f.company_id = c.id), '{}')
      from companies c
     order by c.name_en;
$$;

-- ---------------------------------------------------------------------
-- 订单 RPC
-- ---------------------------------------------------------------------
drop function if exists public.create_order(text, public.vehicle_class, text, double precision, double precision, text, double precision, double precision, timestamptz, text);
create or replace function public.create_order(
    p_company_id      uuid,
    p_city_code       text,
    p_vehicle_class   public.vehicle_class,
    p_pickup_address  text,
    p_pickup_lat      double precision,
    p_pickup_lng      double precision,
    p_dropoff_address text,
    p_dropoff_lat     double precision,
    p_dropoff_lng     double precision,
    p_scheduled_at    timestamptz default null,
    p_passenger_note  text default null
) returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    c public.cities;
    co public.companies;
    km numeric;
    result public.orders;
begin
    if uid is null or not exists (select 1 from profiles where id = uid and role = 'passenger') then
        raise exception '只有乘客账号可以下单' using errcode = '42501';
    end if;
    select * into c from cities where code = p_city_code and is_active;
    if not found then
        raise exception '该城市暂未开通服务' using errcode = 'P0001';
    end if;
    select * into co from companies where id = p_company_id;
    if not found or not company_service_active(co.id) then
        raise exception '该公司暂停服务' using errcode = 'P0001';
    end if;
    if exists (select 1 from orders where passenger_id = uid
               and status not in ('completed', 'cancelled') and scheduled_at is null)
       and p_scheduled_at is null then
        raise exception '您有进行中的订单' using errcode = 'P0001';
    end if;

    km := distance_km(p_pickup_lat, p_pickup_lng, p_dropoff_lat, p_dropoff_lng);
    insert into orders (order_no, passenger_id, company_id, city_code, currency, vehicle_class,
                        pickup_address, pickup_lat, pickup_lng,
                        dropoff_address, dropoff_lat, dropoff_lng,
                        scheduled_at, passenger_note, estimated_distance_km, estimated_fare)
    values (co.code || c.code || to_char(now() at time zone c.timezone, 'YYMMDD') || lpad(nextval('order_no_seq')::text, 6, '0'),
            uid, co.id, c.code, c.currency, p_vehicle_class,
            p_pickup_address, p_pickup_lat, p_pickup_lng,
            p_dropoff_address, p_dropoff_lat, p_dropoff_lng,
            p_scheduled_at, p_passenger_note, km, estimate_fare(co.id, c.code, p_vehicle_class, km))
    returning * into result;
    return result;
end $$;

revoke execute on function public.create_order(uuid, text, public.vehicle_class, text, double precision, double precision, text, double precision, double precision, timestamptz, text) from public, anon;
grant execute on function public.create_order(uuid, text, public.vehicle_class, text, double precision, double precision, text, double precision, double precision, timestamptz, text) to authenticated;

-- 接单：只能接本公司、本城市的单，且公司在服务期内
create or replace function public.accept_order(p_order_id uuid, p_vehicle_id uuid)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    d public.drivers;
    my_company uuid := public.profile_company(auth.uid());
    v public.vehicles;
    result public.orders;
begin
    select * into d from drivers where id = uid and verification_status = 'approved' and online_status = 'online';
    if not found then
        raise exception '需审核通过且在线才能接单' using errcode = '42501';
    end if;
    if not company_service_active(my_company) then
        raise exception '所属公司未开通或已暂停服务' using errcode = '42501';
    end if;
    select * into v from vehicles where id = p_vehicle_id and driver_id = uid and is_active;
    if not found then
        raise exception '车辆不可用' using errcode = '42501';
    end if;

    update orders
       set status = 'assigned', driver_id = uid, vehicle_id = v.id, assigned_at = now()
     where id = p_order_id and status = 'pending' and vehicle_class = v.vehicle_class
       and company_id = my_company
       and (d.city_code is null or city_code = d.city_code)
    returning * into result;
    if not found then
        raise exception '订单已被接走或车型不匹配' using errcode = 'P0002';
    end if;

    perform begin_system_op();
    update drivers set online_status = 'busy' where id = uid;
    return result;
end $$;

-- 取消：乘客本人、平台管理员、承运公司管理员
create or replace function public.cancel_order(p_order_id uuid, p_reason text default null)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    result public.orders;
begin
    update orders
       set status = 'cancelled', cancel_reason = p_reason, cancelled_at = now()
     where id = p_order_id and (passenger_id = uid or public.can_manage_company(company_id))
    returning * into result;
    if not found then
        raise exception '订单不存在或无权取消' using errcode = '42501';
    end if;

    if result.driver_id is not null then
        perform begin_system_op();
        update drivers set online_status = 'online' where id = result.driver_id and online_status = 'busy';
    end if;
    return result;
end $$;

-- 审核司机：平台管理员或司机所属公司的管理员
create or replace function public.set_driver_verification(p_driver_id uuid, p_status public.driver_verification_status)
returns public.drivers
language plpgsql security definer set search_path = public as $$
declare
    result public.drivers;
begin
    if not public.can_manage_company(public.profile_company(p_driver_id)) then
        raise exception '仅管理员可操作' using errcode = '42501';
    end if;
    update drivers
       set verification_status = p_status,
           online_status = case when p_status = 'approved' then online_status else 'offline' end
     where id = p_driver_id
    returning * into result;
    if not found then
        raise exception '司机不存在' using errcode = 'P0002';
    end if;
    return result;
end $$;

-- 抢单池范围：本公司 + 车型 + 城市
drop policy orders_select_dispatch on public.orders;
drop function public.my_dispatch_scope();
create or replace function public.my_dispatch_scope()
returns table (company_id uuid, vehicle_class public.vehicle_class, city_code text)
language sql stable security definer set search_path = public as $$
    select distinct p.company_id, v.vehicle_class, d.city_code
      from drivers d
      join profiles p on p.id = d.id
      join vehicles v on v.driver_id = d.id and v.is_active
     where d.id = auth.uid() and d.verification_status = 'approved' and d.online_status = 'online'
       and p.company_id is not null;
$$;
create policy orders_select_dispatch on public.orders for select to authenticated
    using (status = 'pending' and exists (
        select 1 from public.my_dispatch_scope() s
         where s.company_id = orders.company_id and s.vehicle_class = orders.vehicle_class
           and (s.city_code is null or s.city_code = orders.city_code)));

-- ---------------------------------------------------------------------
-- 司机用邀请码加入 / 更换公司（换公司后需新公司重新审核）
-- ---------------------------------------------------------------------
create or replace function public.join_company(p_join_code text)
returns uuid
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    target uuid;
begin
    if not exists (select 1 from profiles where id = uid and role = 'driver') then
        raise exception '只有司机账号可以加入公司' using errcode = '42501';
    end if;
    if exists (select 1 from drivers where id = uid and online_status = 'busy') then
        raise exception '行程进行中不能更换公司' using errcode = 'P0001';
    end if;
    select id into target from companies where join_code = upper(trim(p_join_code));
    if not found then
        raise exception '邀请码无效' using errcode = 'P0002';
    end if;
    if target is distinct from profile_company(uid) then
        perform begin_system_op();
        update profiles set company_id = target where id = uid;
        update drivers set verification_status = 'pending', online_status = 'offline', city_code = null where id = uid;
    end if;
    return target;
end $$;

-- ---------------------------------------------------------------------
-- 平台管理员：续费、指定 / 撤销公司管理员
-- ---------------------------------------------------------------------
create or replace function public.extend_company_subscription(p_company_id uuid, p_months int)
returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    result public.companies;
begin
    if not public.is_admin() then
        raise exception '仅平台管理员可操作' using errcode = '42501';
    end if;
    if p_months is null or p_months < 1 or p_months > 60 then
        raise exception '续费月数不正确' using errcode = '22023';
    end if;
    update companies
       set subscription_ends_at = greatest(subscription_ends_at, now()) + make_interval(months => p_months),
           plan = case when p_months >= 12 then 'yearly' else 'monthly' end
     where id = p_company_id
    returning * into result;
    if not found then
        raise exception '公司不存在' using errcode = 'P0002';
    end if;
    return result;
end $$;

create or replace function public.assign_company_admin(p_email text, p_company_id uuid)
returns uuid
language plpgsql security definer set search_path = public as $$
declare
    target uuid;
begin
    if not public.is_admin() then
        raise exception '仅平台管理员可操作' using errcode = '42501';
    end if;
    if p_company_id is null or not exists (select 1 from companies where id = p_company_id) then
        raise exception '公司不存在' using errcode = 'P0002';
    end if;
    select id into target from auth.users where lower(email) = lower(trim(p_email));
    if not found then
        raise exception '找不到该邮箱的账号，请对方先在 App 注册' using errcode = 'P0002';
    end if;
    if exists (select 1 from profiles where id = target and role = 'driver') then
        raise exception '司机账号不能设为管理员' using errcode = 'P0001';
    end if;
    if exists (select 1 from profiles where id = target and role = 'admin' and company_id is null) then
        raise exception '该账号是平台管理员' using errcode = 'P0001';
    end if;
    perform begin_system_op();
    update profiles set role = 'admin', company_id = p_company_id where id = target;
    return target;
end $$;

create or replace function public.remove_company_admin(p_user_id uuid)
returns void
language plpgsql security definer set search_path = public as $$
begin
    if not public.is_admin() then
        raise exception '仅平台管理员可操作' using errcode = '42501';
    end if;
    perform begin_system_op();
    update profiles set role = 'passenger', company_id = null
     where id = p_user_id and role = 'admin' and company_id is not null;
    if not found then
        raise exception '该账号不是公司管理员' using errcode = 'P0002';
    end if;
end $$;

revoke execute on function public.join_company(text) from public, anon;
revoke execute on function public.extend_company_subscription(uuid, int) from public, anon;
revoke execute on function public.assign_company_admin(text, uuid) from public, anon;
revoke execute on function public.remove_company_admin(uuid) from public, anon;
revoke execute on function public.public_companies() from public, anon;
grant execute on function public.join_company(text) to authenticated;
grant execute on function public.extend_company_subscription(uuid, int) to authenticated;
grant execute on function public.assign_company_admin(text, uuid) to authenticated;
grant execute on function public.remove_company_admin(uuid) to authenticated;
grant execute on function public.public_companies() to authenticated;

-- ---------------------------------------------------------------------
-- 行级安全：按公司隔离
-- ---------------------------------------------------------------------
alter table public.companies enable row level security;
create policy companies_select on public.companies for select to authenticated
    using (public.is_admin() or public.is_company_admin(id));
create policy companies_platform_write on public.companies for all to authenticated
    using (public.is_admin()) with check (public.is_admin());
revoke all on public.companies from anon;

drop policy profiles_select on public.profiles;
create policy profiles_select on public.profiles for select to authenticated
    using (id = auth.uid() or public.is_admin() or public.shares_active_order_with(id)
           or public.company_admin_sees_profile(id));

drop policy drivers_select on public.drivers;
create policy drivers_select on public.drivers for select to authenticated
    using (id = auth.uid() or public.is_admin() or public.shares_active_order_with(id)
           or public.is_company_admin(public.profile_company(id)));
drop policy drivers_admin_update on public.drivers;
create policy drivers_admin_update on public.drivers for update to authenticated
    using (public.can_manage_company(public.profile_company(id)))
    with check (public.can_manage_company(public.profile_company(id)));

drop policy vehicles_select on public.vehicles;
create policy vehicles_select on public.vehicles for select to authenticated
    using (driver_id = auth.uid() or public.is_admin()
           or public.is_company_admin(public.profile_company(driver_id))
           or exists (select 1 from public.orders o where o.vehicle_id = vehicles.id and o.passenger_id = auth.uid()));
drop policy vehicles_admin_all on public.vehicles;
create policy vehicles_admin_all on public.vehicles for all to authenticated
    using (public.can_manage_company(public.profile_company(driver_id)))
    with check (public.can_manage_company(public.profile_company(driver_id)));

drop policy orders_select_party on public.orders;
create policy orders_select_party on public.orders for select to authenticated
    using (passenger_id = auth.uid() or driver_id = auth.uid() or public.can_manage_company(company_id));

drop policy order_logs_select on public.order_status_logs;
create policy order_logs_select on public.order_status_logs for select to authenticated
    using (exists (
        select 1 from public.orders o
         where o.id = order_status_logs.order_id
           and (o.passenger_id = auth.uid() or o.driver_id = auth.uid() or public.can_manage_company(o.company_id))));

-- 价格表：所有登录用户可读；平台管理员或本公司管理员可改
drop policy fare_rules_admin on public.fare_rules;
create policy fare_rules_admin on public.fare_rules for all to authenticated
    using (public.can_manage_company(company_id)) with check (public.can_manage_company(company_id));
