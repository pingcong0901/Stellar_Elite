-- =====================================================================
-- 车队数字化 SaaS（第一阶段）
--
-- 定位：途脉 Transit Pulse 是旅游运输 / 车队企业的内部管理工具。平台不提供客运服务、
-- 不参与派单履约、不代收车费；派单、定价、收款均由运输企业自己在系统里记录与决定。
--
--   1. 公司自助入驻：后台 App 注册时提交公司资料 → 平台审核 → 通过后开始试用（默认 14 天）。
--   2. 订单台账：公司自己录入订单（客户、人数、航班、包车时长、跨境、约定价格、收款状态）。
--   3. 企业自主调度：公司调度员把订单指派给本公司司机 + 车辆；取消司机抢单池，司机只看到指派给自己的任务。
--   4. 车辆车队：车辆归公司所有，记录路税 / 保险 / 准证 / 验车到期日与保养记录。
--   5. 司机人事：工号、在职状态、驾照与 PSV 到期日、入职日期、紧急联系人。
--   6. 行程台账：实际开始 / 结束时间、里程表读数、过路费 / 油费 / 停车费 / 其他费用。
--   7. 营运报表：按期间汇总总量、司机、车辆、服务类型。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 公司入驻与审核
-- ---------------------------------------------------------------------
alter table public.companies
    add column status          text not null default 'active' check (status in ('pending', 'active', 'rejected')),
    add column applicant_id    uuid references public.profiles (id) on delete set null,
    add column business_reg_no text,          -- 公司注册号（如 SSM），由公司提供，平台不担保
    add column address         text,
    add column reject_reason   text,
    add column reviewed_at     timestamptz;
alter table public.companies drop constraint companies_plan_check;
alter table public.companies add constraint companies_plan_check check (plan in ('trial', 'monthly', 'yearly'));
create index companies_pending_idx on public.companies (created_at) where status = 'pending';

-- 审核通过才算开通
create or replace function public.company_service_active(p_company uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.companies c
                    where c.id = p_company and c.status = 'active' and not c.suspended
                      and now() < c.subscription_ends_at + make_interval(days => c.grace_days));
$$;

-- 删除公司时，先把它的管理员降为普通账号：否则 company_id 被置空后会变成“平台管理员”
create or replace function public.guard_company_delete() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    perform begin_system_op();
    update profiles set role = 'passenger', company_id = null where company_id = old.id and role = 'admin';
    return old;
end $$;
create trigger companies_guard_delete before delete on public.companies
    for each row execute function public.guard_company_delete();

-- 生成不重复的公司简称（申请人没填或已被占用时用）
create or replace function public.generate_company_code() returns text
language plpgsql volatile set search_path = public as $$
declare
    candidate text;
begin
    loop
        candidate := 'T' || upper(substr(md5(gen_random_uuid()::text), 1, 5));
        exit when not exists (select 1 from companies where code = candidate);
    end loop;
    return candidate;
end $$;

-- 注册：metadata.role = 'company' 表示“公司入驻申请”，同时建一家待审核公司，申请人成为该公司管理员。
-- 待审核公司不在服务期内（company_service_active = false），不能录单、派车；只能看到自己的申请。
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    meta jsonb := coalesce(new.raw_user_meta_data, '{}'::jsonb);
    requested public.user_role;
    meta_phone text := nullif(trim(meta ->> 'phone'), '');
    v_company uuid;
    v_code text;
    v_name_zh text;
    v_name_en text;
begin
    requested := case meta ->> 'role' when 'driver' then 'driver'::public.user_role
                                      when 'company' then 'admin'::public.user_role
                                      else 'passenger'::public.user_role end;
    if meta_phone is not null and meta_phone !~ '^\+[1-9][0-9]{6,14}$' then
        meta_phone := null;
    end if;

    if requested = 'driver' then
        select id into v_company from companies
         where join_code = upper(trim(coalesce(meta ->> 'company_code', '')));
    elsif requested = 'admin' then
        v_name_zh := nullif(trim(meta ->> 'company_name_zh'), '');
        v_name_en := nullif(trim(meta ->> 'company_name_en'), '');
        if v_name_zh is null and v_name_en is null then
            raise exception '请填写公司名称' using errcode = '22023';
        end if;
        v_code := upper(trim(coalesce(meta ->> 'company_short', '')));
        if v_code !~ '^[A-Z0-9]{2,8}$' or exists (select 1 from companies where code = v_code) then
            v_code := generate_company_code();
        end if;
        insert into companies (code, name_zh, name_en, license_no, business_reg_no, contact_phone, contact_email,
                               address, subscription_ends_at, status, plan)
        values (v_code, coalesce(v_name_zh, v_name_en), coalesce(v_name_en, v_name_zh),
                nullif(trim(meta ->> 'company_license_no'), ''), nullif(trim(meta ->> 'company_reg_no'), ''),
                coalesce(meta_phone, nullif(trim(meta ->> 'company_phone'), '')),
                coalesce(nullif(trim(meta ->> 'company_email'), ''), new.email),
                nullif(trim(meta ->> 'company_address'), ''), now(), 'pending', 'trial')
        returning id into v_company;
    end if;

    insert into public.profiles (id, role, full_name, phone, preferred_language, company_id)
    values (new.id, requested, meta ->> 'full_name', coalesce(new.phone, meta_phone),
            case meta ->> 'language' when 'en' then 'en'::public.app_language
                                     when 'zh' then 'zh'::public.app_language end,
            v_company);
    if requested = 'driver' then
        insert into public.drivers (id) values (new.id);
    elsif requested = 'admin' then
        update companies set applicant_id = new.id where id = v_company;
    end if;
    return new;
end $$;

-- 被退回 / 待审核的公司修改资料后重新提交
create or replace function public.resubmit_company_application(
    p_name_zh text, p_name_en text, p_license_no text, p_business_reg_no text,
    p_contact_phone text, p_contact_email text, p_address text
) returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    result public.companies;
begin
    if coalesce(nullif(trim(p_name_zh), ''), nullif(trim(p_name_en), '')) is null then
        raise exception '请填写公司名称' using errcode = '22023';
    end if;
    update companies
       set name_zh = coalesce(nullif(trim(p_name_zh), ''), trim(p_name_en)),
           name_en = coalesce(nullif(trim(p_name_en), ''), trim(p_name_zh)),
           license_no = nullif(trim(p_license_no), ''),
           business_reg_no = nullif(trim(p_business_reg_no), ''),
           contact_phone = nullif(trim(p_contact_phone), ''),
           contact_email = nullif(trim(p_contact_email), ''),
           address = nullif(trim(p_address), ''),
           status = 'pending', reject_reason = null
     where id = public.my_company_id() and public.is_company_admin(id) and status in ('pending', 'rejected')
    returning * into result;
    if not found then
        raise exception '没有可修改的入驻申请' using errcode = '42501';
    end if;
    return result;
end $$;

-- 平台审核：通过即开始试用；退回需写原因
create or replace function public.review_company_application(
    p_company_id uuid, p_approve boolean, p_reason text default null, p_trial_days int default 14
) returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    result public.companies;
begin
    if not public.is_admin() then
        raise exception '仅平台管理员可操作' using errcode = '42501';
    end if;
    if p_approve and (p_trial_days is null or p_trial_days < 0 or p_trial_days > 90) then
        raise exception '试用天数不正确' using errcode = '22023';
    end if;
    if not p_approve and nullif(trim(p_reason), '') is null then
        raise exception '退回申请需填写原因' using errcode = '22023';
    end if;
    update companies
       set status = case when p_approve then 'active' else 'rejected' end,
           plan = case when p_approve then 'trial' else plan end,
           subscription_ends_at = case when p_approve then now() + make_interval(days => p_trial_days) else subscription_ends_at end,
           reject_reason = case when p_approve then null else trim(p_reason) end,
           reviewed_at = now()
     where id = p_company_id and status = 'pending'
    returning * into result;
    if not found then
        raise exception '该申请不存在或已处理' using errcode = 'P0002';
    end if;
    return result;
end $$;

-- 乘客端只列出已开通的公司
create or replace function public.public_companies()
returns table (id uuid, code text, name_zh text, name_en text, license_no text, contact_phone text,
               service_active boolean, city_codes text[])
language sql stable security definer set search_path = public as $$
    select c.id, c.code, c.name_zh, c.name_en, c.license_no, c.contact_phone,
           public.company_service_active(c.id),
           coalesce((select array_agg(distinct f.city_code order by f.city_code) from fare_rules f where f.company_id = c.id), '{}')
      from companies c
     where c.status = 'active'
     order by c.name_en;
$$;

-- ---------------------------------------------------------------------
-- 2. 车辆归公司 + 车队档案 + 保养记录
-- ---------------------------------------------------------------------
alter table public.vehicles
    add column company_id         uuid references public.companies (id) on delete cascade,
    add column fleet_status       text not null default 'active' check (fleet_status in ('active', 'maintenance', 'retired')),
    add column seats              int check (seats between 1 and 80),
    add column year               int check (year between 1950 and 2100),
    add column road_tax_expiry    date,
    add column insurance_expiry   date,
    add column permit_no          text,
    add column permit_expiry      date,
    add column inspection_expiry  date,
    add column odometer_km        int check (odometer_km >= 0),
    add column note               text;
update public.vehicles v set company_id = p.company_id from public.profiles p where p.id = v.driver_id;
update public.vehicles set fleet_status = case when is_active then 'active' else 'retired' end;
-- driver_id 改为“常用司机”，可为空；司机离职不删车
alter table public.vehicles alter column driver_id drop not null;
alter table public.vehicles drop constraint vehicles_driver_id_fkey;
alter table public.vehicles add constraint vehicles_driver_id_fkey
    foreign key (driver_id) references public.drivers (id) on delete set null;
-- 车牌只在公司内唯一
alter table public.vehicles drop constraint vehicles_plate_number_key;
create unique index vehicles_company_plate_key on public.vehicles (company_id, plate_number);
create index vehicles_company_idx on public.vehicles (company_id);

-- is_active 跟随 fleet_status；常用司机必须是本公司司机
create or replace function public.guard_vehicle() returns trigger
language plpgsql as $$
begin
    new.is_active := new.fleet_status = 'active';
    new.plate_number := upper(trim(new.plate_number));
    if new.driver_id is not null and public.profile_company(new.driver_id) is distinct from new.company_id then
        raise exception '常用司机必须是本公司司机' using errcode = '42501';
    end if;
    return new;
end $$;
create trigger vehicles_guard before insert or update on public.vehicles
    for each row execute function public.guard_vehicle();

drop policy vehicles_select on public.vehicles;
drop policy vehicles_insert_self on public.vehicles;
drop policy vehicles_update_self on public.vehicles;
drop policy vehicles_admin_all on public.vehicles;
create policy vehicles_select on public.vehicles for select to authenticated
    using (driver_id = auth.uid() or public.can_manage_company(company_id)
           or exists (select 1 from public.orders o
                       where o.vehicle_id = vehicles.id and (o.passenger_id = auth.uid() or o.driver_id = auth.uid())));
create policy vehicles_company_write on public.vehicles for all to authenticated
    using (company_id is not null and public.can_manage_company(company_id))
    with check (company_id is not null and public.can_manage_company(company_id));

create table public.vehicle_maintenance (
    id             uuid primary key default gen_random_uuid(),
    company_id     uuid not null references public.companies (id) on delete cascade,
    vehicle_id     uuid not null references public.vehicles (id) on delete cascade,
    service_date   date not null,
    kind           text not null,              -- 保养 / 维修 / 换胎 / 验车……
    odometer_km    int check (odometer_km >= 0),
    cost           numeric(10, 2) check (cost >= 0),
    vendor         text,
    note           text,
    next_due_date  date,
    created_by     uuid default auth.uid(),
    created_at     timestamptz not null default now()
);
create index vehicle_maintenance_vehicle_idx on public.vehicle_maintenance (vehicle_id, service_date desc);
alter table public.vehicle_maintenance enable row level security;
create policy vehicle_maintenance_company on public.vehicle_maintenance for all to authenticated
    using (public.can_manage_company(company_id))
    with check (public.can_manage_company(company_id)
                and exists (select 1 from public.vehicles v where v.id = vehicle_id and v.company_id = vehicle_maintenance.company_id));
revoke all on public.vehicle_maintenance from anon;

-- ---------------------------------------------------------------------
-- 3. 司机人事档案（只有公司管理员能改）
-- ---------------------------------------------------------------------
alter table public.drivers
    add column employee_no        text,
    add column employment_status  text not null default 'active' check (employment_status in ('active', 'on_leave', 'resigned')),
    add column id_number          text,       -- 身份证 / 护照号
    add column license_class      text,
    add column license_expiry     date,
    add column psv_expiry         date,       -- 职业驾照（如 PSV）到期日，由公司自行管理
    add column joined_on          date,
    add column emergency_contact  text,
    add column hr_note            text;

create or replace function public.guard_driver_update() returns trigger
language plpgsql as $$
begin
    if auth.uid() is not null and not public.in_system_op()
       and not public.can_manage_company(public.profile_company(old.id)) then
        if new.verification_status is distinct from old.verification_status
           or new.rating is distinct from old.rating
           or new.city_code is distinct from old.city_code
           or new.employee_no is distinct from old.employee_no
           or new.employment_status is distinct from old.employment_status
           or new.id_number is distinct from old.id_number
           or new.license_class is distinct from old.license_class
           or new.license_expiry is distinct from old.license_expiry
           or new.psv_expiry is distinct from old.psv_expiry
           or new.joined_on is distinct from old.joined_on
           or new.emergency_contact is distinct from old.emergency_contact
           or new.hr_note is distinct from old.hr_note then
            raise exception '无权修改审核状态、运营城市或人事档案' using errcode = '42501';
        end if;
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
-- 4. 订单台账 + 行程台账
-- ---------------------------------------------------------------------
alter table public.orders
    alter column passenger_id drop not null,       -- 公司录入的订单没有乘客账号
    alter column pickup_lat drop not null,
    alter column pickup_lng drop not null,
    alter column dropoff_lat drop not null,
    alter column dropoff_lng drop not null,
    add column source          text not null default 'app' check (source in ('app', 'manual')),
    add column service_type    text not null default 'transfer'
        check (service_type in ('airport_pickup', 'airport_dropoff', 'transfer', 'charter', 'tour', 'cross_border')),
    add column customer_name   text,
    add column customer_phone  text,
    add column pax             int check (pax between 1 and 99),
    add column luggage         int check (luggage between 0 and 99),
    add column flight_no       text,
    add column charter_hours   numeric(5, 1) check (charter_hours > 0),
    add column cross_border    boolean not null default false,
    add column agreed_price    numeric(10, 2) check (agreed_price >= 0),   -- 公司与客户约定的价格（只记录，平台不收款）
    add column payment_status  text not null default 'unpaid' check (payment_status in ('unpaid', 'partial', 'paid')),
    add column paid_amount     numeric(10, 2) check (paid_amount >= 0),
    add column payment_method  text,
    add column payment_note    text,
    add column internal_note   text,
    add column created_by      uuid,
    add column actual_start_at timestamptz,
    add column actual_end_at   timestamptz,
    add column odometer_start  int check (odometer_start >= 0),
    add column odometer_end    int check (odometer_end >= 0),
    add column toll_fee        numeric(10, 2) check (toll_fee >= 0),
    add column fuel_fee        numeric(10, 2) check (fuel_fee >= 0),
    add column parking_fee     numeric(10, 2) check (parking_fee >= 0),
    add column other_fee       numeric(10, 2) check (other_fee >= 0),
    add column trip_note       text,
    add constraint orders_customer_required check (passenger_id is not null or customer_name is not null),
    add constraint orders_odometer_order check (odometer_end is null or odometer_start is null or odometer_end >= odometer_start);
-- 平台删除公司（合约结束清除数据）时一并删除其订单
alter table public.orders drop constraint orders_company_id_fkey;
alter table public.orders add constraint orders_company_id_fkey
    foreign key (company_id) references public.companies (id) on delete cascade;
create index orders_company_schedule_idx on public.orders (company_id, coalesce(scheduled_at, created_at));
create index orders_driver_schedule_idx on public.orders (driver_id, scheduled_at) where driver_id is not null;

-- 状态机：新增“撤回指派”（assigned → pending）。客户端 OrderStatus.kt 同步修改。
create or replace function public.order_transition_allowed(from_s public.order_status, to_s public.order_status)
returns boolean language sql immutable as $$
    select case from_s
        when 'pending'         then to_s in ('assigned', 'cancelled')
        when 'assigned'        then to_s in ('pending', 'driver_arriving', 'cancelled')
        when 'driver_arriving' then to_s in ('driver_arrived', 'cancelled')
        when 'driver_arrived'  then to_s in ('in_progress', 'cancelled')
        when 'in_progress'     then to_s = 'completed'
        else false
    end;
$$;

-- 取消抢单池：司机只看到指派给自己的任务
drop policy orders_select_dispatch on public.orders;
revoke execute on function public.accept_order(uuid, uuid) from authenticated;

-- 录入 / 修改订单（整单覆盖）。p_order_id 为空表示新建；平台管理员新建时需传 p_company_id。
create or replace function public.save_booking(p_order_id uuid, p_company_id uuid, p_data jsonb)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    existing public.orders;
    v_company uuid;
    c public.cities;
    co public.companies;
    v_service text := coalesce(nullif(p_data ->> 'service_type', ''), 'transfer');
    v_customer text := nullif(trim(p_data ->> 'customer_name'), '');
    v_pickup text := nullif(trim(p_data ->> 'pickup_address'), '');
    v_dropoff text := coalesce(nullif(trim(p_data ->> 'dropoff_address'), ''), '');
    v_class public.vehicle_class := (nullif(p_data ->> 'vehicle_class', ''))::public.vehicle_class;
    v_city text := nullif(p_data ->> 'city_code', '');
    v_price numeric := (nullif(p_data ->> 'agreed_price', ''))::numeric;
    result public.orders;
begin
    if p_order_id is null then
        v_company := coalesce(p_company_id, public.my_company_id());
    else
        select * into existing from orders where id = p_order_id;
        if not found then
            raise exception '订单不存在' using errcode = 'P0002';
        end if;
        v_company := existing.company_id;
    end if;
    if v_company is null or not public.can_manage_company(v_company) then
        raise exception '仅本公司管理员可操作' using errcode = '42501';
    end if;
    if not public.company_service_active(v_company) then
        raise exception '所属公司未开通或已暂停服务' using errcode = '42501';
    end if;
    if v_customer is null or v_pickup is null or v_class is null or v_city is null then
        raise exception '请填写客户、上车地点、车型和城市' using errcode = '22023';
    end if;
    select * into c from cities where code = v_city;
    if not found then
        raise exception '该城市暂未开通服务' using errcode = 'P0001';
    end if;

    if existing.id is null then
        select * into co from companies where id = v_company;
        insert into orders (order_no, company_id, source, created_by, city_code, currency, vehicle_class, service_type,
                            customer_name, customer_phone, pax, luggage, flight_no,
                            pickup_address, dropoff_address, scheduled_at, charter_hours, cross_border,
                            agreed_price, estimated_fare, passenger_note, internal_note)
        values (co.code || c.code || to_char(now() at time zone c.timezone, 'YYMMDD') || lpad(nextval('order_no_seq')::text, 6, '0'),
                v_company, 'manual', uid, c.code, c.currency, v_class, v_service,
                v_customer, nullif(trim(p_data ->> 'customer_phone'), ''),
                (nullif(p_data ->> 'pax', ''))::int, (nullif(p_data ->> 'luggage', ''))::int,
                upper(nullif(trim(p_data ->> 'flight_no'), '')),
                v_pickup, v_dropoff, (nullif(p_data ->> 'scheduled_at', ''))::timestamptz,
                (nullif(p_data ->> 'charter_hours', ''))::numeric, coalesce((p_data ->> 'cross_border')::boolean, false),
                v_price, v_price, nullif(trim(p_data ->> 'passenger_note'), ''), nullif(trim(p_data ->> 'internal_note'), ''))
        returning * into result;
    else
        if existing.status = 'cancelled' then
            raise exception '已取消的订单不能修改' using errcode = 'P0001';
        end if;
        if existing.city_code is distinct from v_city and existing.status <> 'pending' then
            raise exception '已指派的订单不能更换城市' using errcode = 'P0001';
        end if;
        update orders
           set city_code = c.code, currency = c.currency, vehicle_class = v_class, service_type = v_service,
               customer_name = v_customer, customer_phone = nullif(trim(p_data ->> 'customer_phone'), ''),
               pax = (nullif(p_data ->> 'pax', ''))::int, luggage = (nullif(p_data ->> 'luggage', ''))::int,
               flight_no = upper(nullif(trim(p_data ->> 'flight_no'), '')),
               pickup_address = v_pickup, dropoff_address = v_dropoff,
               scheduled_at = (nullif(p_data ->> 'scheduled_at', ''))::timestamptz,
               charter_hours = (nullif(p_data ->> 'charter_hours', ''))::numeric,
               cross_border = coalesce((p_data ->> 'cross_border')::boolean, false),
               agreed_price = v_price,
               final_fare = case when status = 'completed' then coalesce(v_price, final_fare) else final_fare end,
               passenger_note = nullif(trim(p_data ->> 'passenger_note'), ''),
               internal_note = nullif(trim(p_data ->> 'internal_note'), '')
         where id = existing.id
        returning * into result;
    end if;
    return result;
end $$;

-- 派车：指派本公司已审核、在职的司机 + 本公司可用车辆。已指派的订单可直接改派。
create or replace function public.assign_booking(p_order_id uuid, p_driver_id uuid, p_vehicle_id uuid)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    o public.orders;
    result public.orders;
begin
    select * into o from orders where id = p_order_id;
    if not found or not public.can_manage_company(o.company_id) then
        raise exception '订单不存在或无权操作' using errcode = '42501';
    end if;
    if not public.company_service_active(o.company_id) then
        raise exception '所属公司未开通或已暂停服务' using errcode = '42501';
    end if;
    if o.status not in ('pending', 'assigned') then
        raise exception '行程已开始或已结束，不能改派' using errcode = 'P0001';
    end if;
    if not exists (select 1 from drivers d join profiles p on p.id = d.id
                    where d.id = p_driver_id and p.company_id = o.company_id and p.role = 'driver'
                      and d.verification_status = 'approved' and d.employment_status = 'active') then
        raise exception '司机不可用（需本公司、已审核、在职）' using errcode = 'P0001';
    end if;
    if not exists (select 1 from vehicles where id = p_vehicle_id and company_id = o.company_id and fleet_status = 'active') then
        raise exception '车辆不可用（需本公司、可用状态）' using errcode = 'P0001';
    end if;
    update orders
       set status = 'assigned', driver_id = p_driver_id, vehicle_id = p_vehicle_id, assigned_at = now()
     where id = o.id
    returning * into result;
    return result;
end $$;

-- 撤回指派：回到待派车
create or replace function public.unassign_booking(p_order_id uuid)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    result public.orders;
begin
    update orders
       set status = 'pending', driver_id = null, vehicle_id = null, assigned_at = null
     where id = p_order_id and status = 'assigned' and public.can_manage_company(company_id)
    returning * into result;
    if not found then
        raise exception '只有已指派、未出发的订单可以撤回' using errcode = 'P0001';
    end if;
    return result;
end $$;

-- 推进行程：本单司机，或本公司管理员（代司机补录）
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
           actual_start_at = case when p_next_status = 'in_progress' then coalesce(actual_start_at, now()) else actual_start_at end,
           actual_end_at   = case when p_next_status = 'completed' then coalesce(actual_end_at, now()) else actual_end_at end,
           completed_at = case when p_next_status = 'completed' then now() else completed_at end,
           final_fare   = case when p_next_status = 'completed' then coalesce(final_fare, agreed_price, estimated_fare) else final_fare end
     where id = p_order_id and (driver_id = uid or public.can_manage_company(company_id))
    returning * into result;
    if not found then
        raise exception '订单不存在或不属于你' using errcode = '42501';
    end if;

    if p_next_status = 'completed' then
        perform begin_system_op();
        update drivers set online_status = 'online' where id = result.driver_id and online_status = 'busy';
    end if;
    return result;
end $$;

-- 收款记录（只记录公司自己收到的款，平台不经手资金）
create or replace function public.set_booking_payment(
    p_order_id uuid, p_status text, p_paid_amount numeric default null, p_method text default null, p_note text default null
) returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    result public.orders;
begin
    if p_status not in ('unpaid', 'partial', 'paid') then
        raise exception '收款状态不正确' using errcode = '22023';
    end if;
    update orders
       set payment_status = p_status,
           paid_amount = case p_status when 'unpaid' then null
                                       when 'paid' then coalesce(p_paid_amount, final_fare, agreed_price)
                                       else p_paid_amount end,
           payment_method = nullif(trim(p_method), ''),
           payment_note = nullif(trim(p_note), '')
     where id = p_order_id and public.can_manage_company(company_id)
    returning * into result;
    if not found then
        raise exception '订单不存在或无权操作' using errcode = '42501';
    end if;
    return result;
end $$;

-- 行程台账：本单司机或本公司管理员填写里程与费用
create or replace function public.save_trip_record(p_order_id uuid, p_data jsonb)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    o public.orders;
    result public.orders;
begin
    select * into o from orders where id = p_order_id;
    if not found or not (o.driver_id = uid or public.can_manage_company(o.company_id)) then
        raise exception '订单不存在或不属于你' using errcode = '42501';
    end if;
    if o.status in ('pending', 'cancelled') then
        raise exception '未指派或已取消的订单不能填写行程记录' using errcode = 'P0001';
    end if;
    update orders
       set odometer_start = (nullif(p_data ->> 'odometer_start', ''))::int,
           odometer_end   = (nullif(p_data ->> 'odometer_end', ''))::int,
           toll_fee       = (nullif(p_data ->> 'toll_fee', ''))::numeric,
           fuel_fee       = (nullif(p_data ->> 'fuel_fee', ''))::numeric,
           parking_fee    = (nullif(p_data ->> 'parking_fee', ''))::numeric,
           other_fee      = (nullif(p_data ->> 'other_fee', ''))::numeric,
           trip_note      = nullif(trim(p_data ->> 'trip_note'), ''),
           actual_start_at = coalesce((nullif(p_data ->> 'actual_start_at', ''))::timestamptz, actual_start_at),
           actual_end_at   = coalesce((nullif(p_data ->> 'actual_end_at', ''))::timestamptz, actual_end_at)
     where id = o.id
    returning * into result;
    -- 同步车辆最新里程
    if result.odometer_end is not null and result.vehicle_id is not null then
        update vehicles set odometer_km = greatest(coalesce(odometer_km, 0), result.odometer_end) where id = result.vehicle_id;
    end if;
    return result;
end $$;

-- ---------------------------------------------------------------------
-- 5. 营运报表：按期间汇总（总计 / 司机 / 车辆 / 服务类型），金额按币种分开
-- ---------------------------------------------------------------------
create or replace function public.company_report(p_company_id uuid, p_from timestamptz, p_to timestamptz)
returns table (dimension text, key text, label text, currency text,
               bookings bigint, completed bigint, cancelled bigint,
               revenue numeric, collected numeric, expenses numeric, distance_km bigint)
language plpgsql stable security definer set search_path = public as $$
#variable_conflict use_column
begin
    if not public.can_manage_company(p_company_id) then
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

-- ---------------------------------------------------------------------
-- 函数权限
-- ---------------------------------------------------------------------
revoke execute on function public.generate_company_code() from public, anon, authenticated;
revoke execute on function public.resubmit_company_application(text, text, text, text, text, text, text) from public, anon;
revoke execute on function public.review_company_application(uuid, boolean, text, int) from public, anon;
revoke execute on function public.save_booking(uuid, uuid, jsonb) from public, anon;
revoke execute on function public.assign_booking(uuid, uuid, uuid) from public, anon;
revoke execute on function public.unassign_booking(uuid) from public, anon;
revoke execute on function public.set_booking_payment(uuid, text, numeric, text, text) from public, anon;
revoke execute on function public.save_trip_record(uuid, jsonb) from public, anon;
revoke execute on function public.company_report(uuid, timestamptz, timestamptz) from public, anon;
grant execute on function public.resubmit_company_application(text, text, text, text, text, text, text) to authenticated;
grant execute on function public.review_company_application(uuid, boolean, text, int) to authenticated;
grant execute on function public.save_booking(uuid, uuid, jsonb) to authenticated;
grant execute on function public.assign_booking(uuid, uuid, uuid) to authenticated;
grant execute on function public.unassign_booking(uuid) to authenticated;
grant execute on function public.set_booking_payment(uuid, text, numeric, text, text) to authenticated;
grant execute on function public.save_trip_record(uuid, jsonb) to authenticated;
grant execute on function public.company_report(uuid, timestamptz, timestamptz) to authenticated;
