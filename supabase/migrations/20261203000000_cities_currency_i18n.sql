-- =====================================================================
-- 城市、币种、按城市计价、汇率、用户偏好（语言 / 显示币种 / 国际手机号）
--
-- 运营城市：吉隆坡（MYR）、新加坡（SGD）。订单按所在城市的币种计价收费；
-- 用户可选显示币种（MYR / SGD / USD / CNY），客户端用汇率表给出参考换算。
-- 价格表 fare_rules 与汇率表 exchange_rates 都由管理员维护，下面的种子数据是占位值。
-- =====================================================================

create type public.currency_code as enum ('MYR', 'SGD', 'USD', 'CNY');
create type public.app_language as enum ('zh', 'en');

-- ---------------------------------------------------------------------
-- 运营城市
-- ---------------------------------------------------------------------
create table public.cities (
    code        text primary key,                 -- KUL / SIN
    name_zh     text not null,
    name_en     text not null,
    country     text not null,                    -- ISO 3166-1 alpha-2
    currency    public.currency_code not null,
    timezone    text not null,
    center_lat  double precision not null,
    center_lng  double precision not null,
    is_active   boolean not null default true,
    sort_order  int not null default 0
);

insert into public.cities (code, name_zh, name_en, country, currency, timezone, center_lat, center_lng, sort_order) values
    ('KUL', '吉隆坡', 'Kuala Lumpur', 'MY', 'MYR', 'Asia/Kuala_Lumpur', 3.1390, 101.6869, 1),
    ('SIN', '新加坡', 'Singapore',    'SG', 'SGD', 'Asia/Singapore',    1.3521, 103.8198, 2);

-- ---------------------------------------------------------------------
-- 计价规则：起步价 + 每公里 + 每分钟，且不低于最低消费（金额以城市币种计）
-- ---------------------------------------------------------------------
create table public.fare_rules (
    city_code      text not null references public.cities (code) on delete cascade,
    vehicle_class  public.vehicle_class not null,
    base_fare      numeric(10, 2) not null check (base_fare >= 0),
    per_km         numeric(10, 2) not null check (per_km >= 0),
    per_minute     numeric(10, 2) not null default 0 check (per_minute >= 0),
    minimum_fare   numeric(10, 2) not null default 0 check (minimum_fare >= 0),
    updated_at     timestamptz not null default now(),
    primary key (city_code, vehicle_class)
);
create trigger fare_rules_updated_at before update on public.fare_rules for each row execute function public.set_updated_at();

-- 占位价格，正式价格确定后在后台修改
insert into public.fare_rules (city_code, vehicle_class, base_fare, per_km, per_minute, minimum_fare) values
    ('KUL', 'comfort',       8.00, 1.60, 0.30, 15.00),
    ('KUL', 'premium',      12.00, 2.40, 0.40, 25.00),
    ('KUL', 'luxury',       25.00, 4.50, 0.80, 50.00),
    ('KUL', 'business_van', 20.00, 3.50, 0.60, 40.00),
    ('SIN', 'comfort',       6.00, 1.20, 0.25, 12.00),
    ('SIN', 'premium',       9.00, 1.80, 0.35, 20.00),
    ('SIN', 'luxury',       18.00, 3.20, 0.60, 40.00),
    ('SIN', 'business_van', 15.00, 2.60, 0.50, 30.00);

-- ---------------------------------------------------------------------
-- 汇率：1 单位该币种 = rate_to_usd 美元。仅用于界面参考换算，不用于实际收费。
-- ---------------------------------------------------------------------
create table public.exchange_rates (
    currency     public.currency_code primary key,
    rate_to_usd  numeric(18, 8) not null check (rate_to_usd > 0),
    updated_at   timestamptz not null default now()
);
create trigger exchange_rates_updated_at before update on public.exchange_rates for each row execute function public.set_updated_at();

-- 占位汇率（参考值），请在后台按实际汇率更新
insert into public.exchange_rates (currency, rate_to_usd) values
    ('USD', 1.0), ('MYR', 0.2300), ('SGD', 0.7600), ('CNY', 0.1400);

-- ---------------------------------------------------------------------
-- 用户偏好与国际手机号
-- ---------------------------------------------------------------------
update public.profiles set phone = null where phone is not null and phone !~ '^\+[1-9][0-9]{6,14}$';
alter table public.profiles
    add column preferred_language public.app_language,
    add column preferred_currency public.currency_code,
    add constraint profiles_phone_e164 check (phone is null or phone ~ '^\+[1-9][0-9]{6,14}$');

-- 注册时从 metadata 读取手机号（E.164 格式，如 +60123456789）；格式不对就不保存，避免注册失败
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    requested public.user_role;
    meta_phone text := nullif(trim(new.raw_user_meta_data ->> 'phone'), '');
begin
    requested := case new.raw_user_meta_data ->> 'role' when 'driver' then 'driver'::public.user_role
                                                        else 'passenger'::public.user_role end;
    if meta_phone is not null and meta_phone !~ '^\+[1-9][0-9]{6,14}$' then
        meta_phone := null;
    end if;
    insert into public.profiles (id, role, full_name, phone, preferred_language)
    values (new.id, requested, new.raw_user_meta_data ->> 'full_name', coalesce(new.phone, meta_phone),
            case new.raw_user_meta_data ->> 'language' when 'en' then 'en'::public.app_language
                                                       when 'zh' then 'zh'::public.app_language end);
    if requested = 'driver' then
        insert into public.drivers (id) values (new.id);
    end if;
    return new;
end $$;

-- 司机所属运营城市（决定能接哪个城市的单），由管理员设置
alter table public.drivers add column city_code text references public.cities (code);

create or replace function public.guard_driver_update() returns trigger
language plpgsql as $$
begin
    if auth.uid() is not null and not public.in_system_op() and not public.is_admin() then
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
        end if;
    end if;
    return new;
end $$;

-- ---------------------------------------------------------------------
-- 订单：城市与币种
-- ---------------------------------------------------------------------
alter table public.orders
    add column city_code text references public.cities (code),
    add column currency public.currency_code,
    add column estimated_distance_km numeric(8, 2);
update public.orders set city_code = 'KUL', currency = 'MYR' where city_code is null;
alter table public.orders
    alter column city_code set not null,
    alter column currency set not null;
create index orders_city_pending_idx on public.orders (city_code, vehicle_class, created_at) where status = 'pending';

-- 球面距离（公里）
create or replace function public.distance_km(
    lat1 double precision, lng1 double precision, lat2 double precision, lng2 double precision
) returns numeric language sql immutable as $$
    select round((2 * 6371 * asin(sqrt(
        power(sin(radians(lat2 - lat1) / 2), 2) +
        cos(radians(lat1)) * cos(radians(lat2)) * power(sin(radians(lng2 - lng1) / 2), 2)
    )))::numeric, 2);
$$;

-- 按城市价格表估价。时长按平均 30 km/h 估算；正式上线后改为地图路线的距离与时长。
drop function if exists public.estimate_fare(public.vehicle_class, double precision, double precision, double precision, double precision);
create or replace function public.estimate_fare(p_city text, p_class public.vehicle_class, p_km numeric)
returns numeric language plpgsql stable as $$
declare
    r public.fare_rules;
begin
    select * into r from public.fare_rules where city_code = p_city and vehicle_class = p_class;
    if not found then
        raise exception '该城市暂未开通此车型' using errcode = 'P0001';
    end if;
    return round(greatest(r.minimum_fare, r.base_fare + r.per_km * p_km + r.per_minute * (p_km / 30.0 * 60)), 2);
end $$;

-- 下单：新增城市参数，币种取城市币种
drop function if exists public.create_order(public.vehicle_class, text, double precision, double precision, text, double precision, double precision, timestamptz, text);
create or replace function public.create_order(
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
    if exists (select 1 from orders where passenger_id = uid
               and status not in ('completed', 'cancelled') and scheduled_at is null)
       and p_scheduled_at is null then
        raise exception '您有进行中的订单' using errcode = 'P0001';
    end if;

    km := distance_km(p_pickup_lat, p_pickup_lng, p_dropoff_lat, p_dropoff_lng);
    insert into orders (order_no, passenger_id, city_code, currency, vehicle_class,
                        pickup_address, pickup_lat, pickup_lng,
                        dropoff_address, dropoff_lat, dropoff_lng,
                        scheduled_at, passenger_note, estimated_distance_km, estimated_fare)
    values ('SE' || c.code || to_char(now() at time zone c.timezone, 'YYMMDD') || lpad(nextval('order_no_seq')::text, 6, '0'),
            uid, c.code, c.currency, p_vehicle_class,
            p_pickup_address, p_pickup_lat, p_pickup_lng,
            p_dropoff_address, p_dropoff_lat, p_dropoff_lng,
            p_scheduled_at, p_passenger_note, km, estimate_fare(c.code, p_vehicle_class, km))
    returning * into result;
    return result;
end $$;

revoke execute on function public.create_order(text, public.vehicle_class, text, double precision, double precision, text, double precision, double precision, timestamptz, text) from public, anon;
grant execute on function public.create_order(text, public.vehicle_class, text, double precision, double precision, text, double precision, double precision, timestamptz, text) to authenticated;

-- 接单：司机设置了城市时，只能接本城市的单
create or replace function public.accept_order(p_order_id uuid, p_vehicle_id uuid)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    d public.drivers;
    v public.vehicles;
    result public.orders;
begin
    select * into d from drivers where id = uid and verification_status = 'approved' and online_status = 'online';
    if not found then
        raise exception '需审核通过且在线才能接单' using errcode = '42501';
    end if;
    select * into v from vehicles where id = p_vehicle_id and driver_id = uid and is_active;
    if not found then
        raise exception '车辆不可用' using errcode = '42501';
    end if;

    update orders
       set status = 'assigned', driver_id = uid, vehicle_id = v.id, assigned_at = now()
     where id = p_order_id and status = 'pending' and vehicle_class = v.vehicle_class
       and (d.city_code is null or city_code = d.city_code)
    returning * into result;
    if not found then
        raise exception '订单已被接走或车型不匹配' using errcode = 'P0002';
    end if;

    perform begin_system_op();
    update drivers set online_status = 'busy' where id = uid;
    return result;
end $$;

-- 抢单池：司机设置了城市时只看本城市
create or replace function public.my_dispatch_scope() returns table (vehicle_class public.vehicle_class, city_code text)
language sql stable security definer set search_path = public as $$
    select distinct v.vehicle_class, d.city_code
      from drivers d join vehicles v on v.driver_id = d.id and v.is_active
     where d.id = auth.uid() and d.verification_status = 'approved' and d.online_status = 'online';
$$;
drop policy orders_select_dispatch on public.orders;
create policy orders_select_dispatch on public.orders for select to authenticated
    using (status = 'pending' and exists (
        select 1 from public.my_dispatch_scope() s
         where s.vehicle_class = orders.vehicle_class and (s.city_code is null or s.city_code = orders.city_code)));
drop function public.my_dispatchable_classes();

-- ---------------------------------------------------------------------
-- 权限：城市、价格、汇率所有登录用户可读，仅管理员可写
-- ---------------------------------------------------------------------
alter table public.cities         enable row level security;
alter table public.fare_rules     enable row level security;
alter table public.exchange_rates enable row level security;

create policy cities_read on public.cities for select to authenticated using (true);
create policy cities_admin on public.cities for all to authenticated using (public.is_admin()) with check (public.is_admin());
create policy fare_rules_read on public.fare_rules for select to authenticated using (true);
create policy fare_rules_admin on public.fare_rules for all to authenticated using (public.is_admin()) with check (public.is_admin());
create policy exchange_rates_read on public.exchange_rates for select to authenticated using (true);
create policy exchange_rates_admin on public.exchange_rates for all to authenticated using (public.is_admin()) with check (public.is_admin());

revoke all on public.cities, public.fare_rules, public.exchange_rates from anon;
