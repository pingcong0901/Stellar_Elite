-- =====================================================================
-- 星域臻旅 Stellar Elite —— 初始数据库结构
--
-- 设计原则：
--   1. 三端都用 anon key 直连 Supabase，权限完全由 RLS 控制。
--   2. 订单状态的任何变化都必须走 security definer 的 RPC 函数，
--      客户端对 orders 表没有 INSERT/UPDATE 权限，状态机在服务端强制执行。
--   3. 敏感字段（角色、司机审核状态、评分）由触发器守护，只有管理员可改。
--
-- 状态机须与 shared/core 中的 OrderStatus.kt 保持一致。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 枚举
-- ---------------------------------------------------------------------
create type public.user_role as enum ('passenger', 'driver', 'admin');
create type public.vehicle_class as enum ('comfort', 'premium', 'luxury', 'business_van');
create type public.driver_verification_status as enum ('pending', 'approved', 'rejected', 'suspended');
create type public.driver_online_status as enum ('offline', 'online', 'busy');
create type public.order_status as enum (
    'pending', 'assigned', 'driver_arriving', 'driver_arrived', 'in_progress', 'completed', 'cancelled'
);

-- ---------------------------------------------------------------------
-- 表
-- ---------------------------------------------------------------------
create table public.profiles (
    id          uuid primary key references auth.users (id) on delete cascade,
    role        public.user_role not null default 'passenger',
    full_name   text,
    phone       text,
    avatar_url  text,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);

create table public.drivers (
    id                   uuid primary key references public.profiles (id) on delete cascade,
    license_number       text,
    verification_status  public.driver_verification_status not null default 'pending',
    online_status        public.driver_online_status not null default 'offline',
    current_lat          double precision,
    current_lng          double precision,
    last_located_at      timestamptz,
    rating               numeric(3, 2) check (rating between 0 and 5),
    created_at           timestamptz not null default now(),
    updated_at           timestamptz not null default now()
);

create table public.vehicles (
    id             uuid primary key default gen_random_uuid(),
    driver_id      uuid not null references public.drivers (id) on delete cascade,
    plate_number   text not null unique,
    brand          text not null,
    model          text not null,
    color          text,
    vehicle_class  public.vehicle_class not null,
    is_active      boolean not null default true,
    created_at     timestamptz not null default now(),
    updated_at     timestamptz not null default now()
);
create index vehicles_driver_idx on public.vehicles (driver_id);

create sequence public.order_no_seq;

create table public.orders (
    id               uuid primary key default gen_random_uuid(),
    order_no         text not null unique,
    passenger_id     uuid not null references public.profiles (id),
    driver_id        uuid references public.drivers (id),
    vehicle_id       uuid references public.vehicles (id),
    vehicle_class    public.vehicle_class not null,
    status           public.order_status not null default 'pending',
    pickup_address   text not null,
    pickup_lat       double precision not null,
    pickup_lng       double precision not null,
    dropoff_address  text not null,
    dropoff_lat      double precision not null,
    dropoff_lng      double precision not null,
    scheduled_at     timestamptz,
    estimated_fare   numeric(10, 2),
    final_fare       numeric(10, 2),
    passenger_note   text,
    cancel_reason    text,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now(),
    assigned_at      timestamptz,
    completed_at     timestamptz,
    cancelled_at     timestamptz,
    -- 已接单之后必须有司机和车辆
    constraint orders_driver_required check (status in ('pending', 'cancelled') or (driver_id is not null and vehicle_id is not null))
);
create index orders_passenger_idx on public.orders (passenger_id, created_at desc);
create index orders_driver_idx on public.orders (driver_id, created_at desc);
create index orders_pending_idx on public.orders (vehicle_class, created_at) where status = 'pending';

create table public.order_status_logs (
    id           bigint generated always as identity primary key,
    order_id     uuid not null references public.orders (id) on delete cascade,
    from_status  public.order_status,
    to_status    public.order_status not null,
    changed_by   uuid,
    created_at   timestamptz not null default now()
);
create index order_status_logs_order_idx on public.order_status_logs (order_id, created_at);

-- ---------------------------------------------------------------------
-- 通用工具函数
-- ---------------------------------------------------------------------
create or replace function public.set_updated_at() returns trigger
language plpgsql as $$
begin
    new.updated_at := now();
    return new;
end $$;

create trigger profiles_updated_at before update on public.profiles for each row execute function public.set_updated_at();
create trigger drivers_updated_at  before update on public.drivers  for each row execute function public.set_updated_at();
create trigger vehicles_updated_at before update on public.vehicles for each row execute function public.set_updated_at();
create trigger orders_updated_at   before update on public.orders   for each row execute function public.set_updated_at();

-- 当前用户是否为管理员。security definer 避免在 profiles 的 RLS 中递归。
create or replace function public.is_admin() returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.profiles where id = auth.uid() and role = 'admin');
$$;

-- 订单状态机（与 OrderStatus.kt 一致）
create or replace function public.order_transition_allowed(from_s public.order_status, to_s public.order_status)
returns boolean language sql immutable as $$
    select case from_s
        when 'pending'         then to_s in ('assigned', 'cancelled')
        when 'assigned'        then to_s in ('driver_arriving', 'cancelled')
        when 'driver_arriving' then to_s in ('driver_arrived', 'cancelled')
        when 'driver_arrived'  then to_s in ('in_progress', 'cancelled')
        when 'in_progress'     then to_s = 'completed'
        else false
    end;
$$;

-- 预估价（占位规则：起步价 + 每公里单价，按车型）。正式计价规则确定后替换。
create or replace function public.estimate_fare(
    p_class public.vehicle_class, p_from_lat double precision, p_from_lng double precision,
    p_to_lat double precision, p_to_lng double precision
) returns numeric language plpgsql immutable as $$
declare
    km numeric;
    base numeric;
    per_km numeric;
begin
    -- 球面距离（haversine），单位公里
    km := 2 * 6371 * asin(sqrt(
        power(sin(radians(p_to_lat - p_from_lat) / 2), 2) +
        cos(radians(p_from_lat)) * cos(radians(p_to_lat)) * power(sin(radians(p_to_lng - p_from_lng) / 2), 2)
    ));
    select b, k into base, per_km from (values
        ('comfort'::public.vehicle_class,      30::numeric, 3.5::numeric),
        ('premium'::public.vehicle_class,      50::numeric, 5.0::numeric),
        ('luxury'::public.vehicle_class,       88::numeric, 8.0::numeric),
        ('business_van'::public.vehicle_class, 68::numeric, 6.5::numeric)
    ) as t(c, b, k) where c = p_class;
    return round(base + per_km * km, 2);
end $$;

-- ---------------------------------------------------------------------
-- 新用户注册：自动建 profile（及司机资料）。永远不会通过注册得到 admin。
-- ---------------------------------------------------------------------
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    requested public.user_role;
begin
    requested := case new.raw_user_meta_data ->> 'role' when 'driver' then 'driver'::public.user_role
                                                        else 'passenger'::public.user_role end;
    insert into public.profiles (id, role, full_name, phone)
    values (new.id, requested, new.raw_user_meta_data ->> 'full_name', new.phone);
    if requested = 'driver' then
        insert into public.drivers (id) values (new.id);
    end if;
    return new;
end $$;

create trigger on_auth_user_created after insert on auth.users
    for each row execute function public.handle_new_user();

-- ---------------------------------------------------------------------
-- 敏感字段守护
-- auth.uid() 为空表示 service_role / SQL 编辑器等后台操作，放行。
-- 业务 RPC 内部通过 begin_system_op() 打开事务级标记，同样放行（例如接单时把司机置为 busy）。
-- ---------------------------------------------------------------------
create or replace function public.begin_system_op() returns void
language sql as $$ select set_config('stellar.system_op', 'on', true); $$;

create or replace function public.in_system_op() returns boolean
language sql stable as $$ select coalesce(current_setting('stellar.system_op', true), '') = 'on'; $$;

revoke execute on function public.begin_system_op() from public, anon, authenticated;

create or replace function public.guard_profile_update() returns trigger
language plpgsql as $$
begin
    if new.role is distinct from old.role and auth.uid() is not null and not public.is_admin() then
        raise exception '无权修改账号角色' using errcode = '42501';
    end if;
    return new;
end $$;
create trigger profiles_guard before update on public.profiles for each row execute function public.guard_profile_update();

create or replace function public.guard_driver_update() returns trigger
language plpgsql as $$
begin
    if auth.uid() is not null and not public.in_system_op() and not public.is_admin() then
        if new.verification_status is distinct from old.verification_status
           or new.rating is distinct from old.rating then
            raise exception '无权修改审核状态或评分' using errcode = '42501';
        end if;
        -- 司机自己只能在 offline/online 之间切换；busy 由接单/完单函数维护
        if new.online_status is distinct from old.online_status then
            if new.online_status = 'busy' or old.online_status = 'busy' then
                raise exception '行程进行中不能手动切换状态' using errcode = '42501';
            end if;
            if new.online_status = 'online' and new.verification_status <> 'approved' then
                raise exception '资质审核通过后才能上线' using errcode = '42501';
            end if;
        end if;
    end if;
    return new;
end $$;
create trigger drivers_guard before update on public.drivers for each row execute function public.guard_driver_update();

-- 订单：任何路径改状态都必须符合状态机，并写日志
create or replace function public.guard_order_status() returns trigger
language plpgsql as $$
begin
    if new.status is distinct from old.status
       and not public.order_transition_allowed(old.status, new.status) then
        raise exception '非法的订单状态流转: % -> %', old.status, new.status using errcode = '22023';
    end if;
    return new;
end $$;
create trigger orders_guard_status before update on public.orders for each row execute function public.guard_order_status();

create or replace function public.log_order_status() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if tg_op = 'INSERT' then
        insert into public.order_status_logs (order_id, from_status, to_status, changed_by)
        values (new.id, null, new.status, auth.uid());
    elsif new.status is distinct from old.status then
        insert into public.order_status_logs (order_id, from_status, to_status, changed_by)
        values (new.id, old.status, new.status, auth.uid());
    end if;
    return null;
end $$;
create trigger orders_log_status after insert or update on public.orders for each row execute function public.log_order_status();

-- ---------------------------------------------------------------------
-- 业务 RPC（客户端唯一的订单写入口）
-- ---------------------------------------------------------------------

-- 乘客下单
create or replace function public.create_order(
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
    result public.orders;
begin
    if uid is null or not exists (select 1 from profiles where id = uid and role = 'passenger') then
        raise exception '只有乘客账号可以下单' using errcode = '42501';
    end if;
    if exists (select 1 from orders where passenger_id = uid
               and status not in ('completed', 'cancelled') and scheduled_at is null)
       and p_scheduled_at is null then
        raise exception '您有进行中的订单' using errcode = 'P0001';
    end if;

    insert into orders (order_no, passenger_id, vehicle_class,
                        pickup_address, pickup_lat, pickup_lng,
                        dropoff_address, dropoff_lat, dropoff_lng,
                        scheduled_at, passenger_note, estimated_fare)
    values ('SE' || to_char(now() at time zone 'Asia/Shanghai', 'YYMMDD') || lpad(nextval('order_no_seq')::text, 6, '0'),
            uid, p_vehicle_class,
            p_pickup_address, p_pickup_lat, p_pickup_lng,
            p_dropoff_address, p_dropoff_lat, p_dropoff_lng,
            p_scheduled_at, p_passenger_note,
            estimate_fare(p_vehicle_class, p_pickup_lat, p_pickup_lng, p_dropoff_lat, p_dropoff_lng))
    returning * into result;
    return result;
end $$;

-- 司机接单（抢单）。用 status='pending' 条件更新保证并发下只有一个司机成功。
create or replace function public.accept_order(p_order_id uuid, p_vehicle_id uuid)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    v public.vehicles;
    result public.orders;
begin
    if not exists (select 1 from drivers where id = uid and verification_status = 'approved' and online_status = 'online') then
        raise exception '需审核通过且在线才能接单' using errcode = '42501';
    end if;
    select * into v from vehicles where id = p_vehicle_id and driver_id = uid and is_active;
    if not found then
        raise exception '车辆不可用' using errcode = '42501';
    end if;

    update orders
       set status = 'assigned', driver_id = uid, vehicle_id = v.id, assigned_at = now()
     where id = p_order_id and status = 'pending' and vehicle_class = v.vehicle_class
    returning * into result;
    if not found then
        raise exception '订单已被接走或车型不匹配' using errcode = 'P0002';
    end if;

    perform begin_system_op();
    update drivers set online_status = 'busy' where id = uid;
    return result;
end $$;

-- 司机推进行程状态（出发 → 到达 → 开始行程 → 完成）
create or replace function public.advance_order_status(p_order_id uuid, p_next_status public.order_status)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    result public.orders;
begin
    if p_next_status in ('pending', 'assigned', 'cancelled') then
        raise exception '该接口不能设置状态 %', p_next_status using errcode = '22023';
    end if;

    update orders
       set status = p_next_status,
           completed_at = case when p_next_status = 'completed' then now() else completed_at end,
           final_fare   = case when p_next_status = 'completed' then coalesce(final_fare, estimated_fare) else final_fare end
     where id = p_order_id and driver_id = uid
    returning * into result;
    if not found then
        raise exception '订单不存在或不属于你' using errcode = '42501';
    end if;

    if p_next_status = 'completed' then
        perform begin_system_op();
        update drivers set online_status = 'online' where id = uid;
    end if;
    return result;
end $$;

-- 乘客（或管理员）取消订单
create or replace function public.cancel_order(p_order_id uuid, p_reason text default null)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    result public.orders;
begin
    update orders
       set status = 'cancelled', cancel_reason = p_reason, cancelled_at = now()
     where id = p_order_id and (passenger_id = uid or public.is_admin())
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

-- 后台审核司机
create or replace function public.set_driver_verification(p_driver_id uuid, p_status public.driver_verification_status)
returns public.drivers
language plpgsql security definer set search_path = public as $$
declare
    result public.drivers;
begin
    if not public.is_admin() then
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

-- 函数执行权限：只给登录用户
revoke execute on function public.create_order(public.vehicle_class, text, double precision, double precision, text, double precision, double precision, timestamptz, text) from public, anon;
revoke execute on function public.accept_order(uuid, uuid) from public, anon;
revoke execute on function public.advance_order_status(uuid, public.order_status) from public, anon;
revoke execute on function public.cancel_order(uuid, text) from public, anon;
revoke execute on function public.set_driver_verification(uuid, public.driver_verification_status) from public, anon;
grant execute on function public.create_order(public.vehicle_class, text, double precision, double precision, text, double precision, double precision, timestamptz, text) to authenticated;
grant execute on function public.accept_order(uuid, uuid) to authenticated;
grant execute on function public.advance_order_status(uuid, public.order_status) to authenticated;
grant execute on function public.cancel_order(uuid, text) to authenticated;
grant execute on function public.set_driver_verification(uuid, public.driver_verification_status) to authenticated;

-- ---------------------------------------------------------------------
-- 行级安全（RLS）
-- ---------------------------------------------------------------------
alter table public.profiles          enable row level security;
alter table public.drivers           enable row level security;
alter table public.vehicles          enable row level security;
alter table public.orders            enable row level security;
alter table public.order_status_logs enable row level security;

-- 订单双方关系（用于互相查看资料）。security definer 避免 RLS 互相递归。
create or replace function public.shares_active_order_with(other uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (
        select 1 from orders o
         where o.status not in ('completed', 'cancelled')
           and ((o.passenger_id = auth.uid() and o.driver_id = other)
             or (o.driver_id = auth.uid() and o.passenger_id = other))
    );
$$;

-- 当前司机可抢的车型（已审核、在线、有可用车辆）
create or replace function public.my_dispatchable_classes() returns setof public.vehicle_class
language sql stable security definer set search_path = public as $$
    select distinct v.vehicle_class
      from drivers d join vehicles v on v.driver_id = d.id and v.is_active
     where d.id = auth.uid() and d.verification_status = 'approved' and d.online_status = 'online';
$$;

-- profiles
create policy profiles_select on public.profiles for select to authenticated
    using (id = auth.uid() or public.is_admin() or public.shares_active_order_with(id));
create policy profiles_update_self on public.profiles for update to authenticated
    using (id = auth.uid()) with check (id = auth.uid());
create policy profiles_admin_update on public.profiles for update to authenticated
    using (public.is_admin()) with check (public.is_admin());

-- drivers
create policy drivers_select on public.drivers for select to authenticated
    using (id = auth.uid() or public.is_admin() or public.shares_active_order_with(id));
create policy drivers_update_self on public.drivers for update to authenticated
    using (id = auth.uid()) with check (id = auth.uid());
create policy drivers_admin_update on public.drivers for update to authenticated
    using (public.is_admin()) with check (public.is_admin());

-- vehicles
create policy vehicles_select on public.vehicles for select to authenticated
    using (driver_id = auth.uid() or public.is_admin()
           or exists (select 1 from public.orders o where o.vehicle_id = vehicles.id and o.passenger_id = auth.uid()));
create policy vehicles_insert_self on public.vehicles for insert to authenticated
    with check (driver_id = auth.uid());
create policy vehicles_update_self on public.vehicles for update to authenticated
    using (driver_id = auth.uid()) with check (driver_id = auth.uid());
create policy vehicles_admin_all on public.vehicles for all to authenticated
    using (public.is_admin()) with check (public.is_admin());

-- orders：只读策略；写入全部走 RPC
create policy orders_select_party on public.orders for select to authenticated
    using (passenger_id = auth.uid() or driver_id = auth.uid() or public.is_admin());
create policy orders_select_dispatch on public.orders for select to authenticated
    using (status = 'pending' and vehicle_class in (select public.my_dispatchable_classes()));

-- order_status_logs
create policy order_logs_select on public.order_status_logs for select to authenticated
    using (public.is_admin() or exists (
        select 1 from public.orders o
         where o.id = order_status_logs.order_id and (o.passenger_id = auth.uid() or o.driver_id = auth.uid())));

-- 表级权限：去掉匿名访问，登录用户也不能直接写订单
revoke all on public.profiles, public.drivers, public.vehicles, public.orders, public.order_status_logs from anon;
revoke insert, update, delete on public.orders, public.order_status_logs from authenticated;
revoke insert, delete on public.profiles, public.drivers from authenticated;

-- ---------------------------------------------------------------------
-- Realtime：订单与司机位置变化推送给三端（同样受 RLS 约束）
-- ---------------------------------------------------------------------
alter publication supabase_realtime add table public.orders, public.drivers;
