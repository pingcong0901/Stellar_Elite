-- 星域臻旅 Stellar Elite · M1 核心表结构
-- 约定：本项目所有对象（表、类型、函数、触发器、索引、序列、Storage bucket）一律以 se_ 开头。
-- 本文件不引用、不修改任何非 se_ 业务对象；只依赖 Supabase 自带的 auth.users / auth.uid()。
-- 本迁移无删除类操作（无 drop / truncate / delete / 删列 / 改类型）。

-- ---------- 枚举 ----------
create type public.se_user_role as enum ('admin', 'dispatcher', 'finance', 'driver');
create type public.se_order_status as enum (
  'pending',      -- 已建单、未派司机（后台）
  'assigned',     -- 已派单
  'en_route',     -- 司机出发前往上车点
  'arrived',      -- 已到达上车点
  'in_progress',  -- 行程中（客人已上车）
  'completed',    -- 已完成（终态）
  'cancelled'     -- 已取消（终态，仅后台）
);
create type public.se_payment_status as enum ('unpaid', 'partial', 'paid');
create type public.se_driver_status as enum ('active', 'suspended');
create type public.se_vehicle_status as enum ('active', 'maintenance', 'inactive');
create type public.se_expense_type as enum ('toll', 'fuel', 'parking', 'mileage', 'other');
create type public.se_expense_status as enum ('pending', 'approved', 'rejected');

-- ---------- 通用：updated_at ----------
create or replace function public.se_touch_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

-- ---------- 用户档案与角色 ----------
-- 账号由后台（Edge Function se-admin-users，service_role）开通；不在 auth.users 上挂触发器，
-- 因为 auth 是公司多个产品共用的，没有 se_profiles 记录的账号在本系统里没有任何权限。
create table public.se_profiles (
  id          uuid primary key references auth.users (id) on delete cascade,
  full_name   text not null check (length(trim(full_name)) > 0),
  phone       text,
  email       text,
  role        public.se_user_role not null,
  locale      text not null default 'zh' check (locale in ('zh', 'en', 'ms')),
  is_active   boolean not null default true,
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now()
);
create index se_profiles_role_idx on public.se_profiles (role);

-- ---------- 车辆档案 ----------
create table public.se_vehicles (
  id                 uuid primary key default gen_random_uuid(),
  plate_no           text not null unique check (length(trim(plate_no)) > 0),
  model              text not null,
  vehicle_type       text not null check (vehicle_type in ('sedan', 'mpv', 'van', 'coach', 'luxury')),
  seats              integer not null default 4 check (seats > 0),
  color              text,
  insurance_expiry   date,
  inspection_expiry  date,           -- 年检到期
  road_tax_expiry    date,
  status             public.se_vehicle_status not null default 'active',
  notes              text,
  created_at         timestamptz not null default now(),
  updated_at         timestamptz not null default now()
);

-- ---------- 司机档案（与 se_profiles 一对一） ----------
create table public.se_drivers (
  id                  uuid primary key references public.se_profiles (id) on delete cascade,
  status              public.se_driver_status not null default 'active',
  license_no          text,
  license_expiry      date,
  psv_license_no      text,           -- 营运执照 / 证件
  psv_license_expiry  date,
  id_doc_no           text,
  default_vehicle_id  uuid references public.se_vehicles (id) on delete set null,
  on_duty             boolean not null default false,
  on_duty_since       timestamptz,
  last_lat            double precision,
  last_lng            double precision,
  last_located_at     timestamptz,
  notes               text,
  created_at          timestamptz not null default now(),
  updated_at          timestamptz not null default now()
);

-- ---------- 排班 ----------
create table public.se_driver_schedules (
  id          uuid primary key default gen_random_uuid(),
  driver_id   uuid not null references public.se_drivers (id) on delete cascade,
  work_date   date not null,
  start_time  time not null,
  end_time    time not null,
  note        text,
  created_by  uuid references public.se_profiles (id) on delete set null,
  created_at  timestamptz not null default now(),
  unique (driver_id, work_date, start_time)
);
create index se_driver_schedules_date_idx on public.se_driver_schedules (work_date);

-- ---------- 上下班打卡 ----------
create table public.se_driver_shifts (
  id            uuid primary key default gen_random_uuid(),
  driver_id     uuid not null references public.se_drivers (id) on delete cascade,
  clock_in_at   timestamptz not null default now(),
  clock_out_at  timestamptz,
  check (clock_out_at is null or clock_out_at >= clock_in_at)
);
create unique index se_driver_shifts_open_idx on public.se_driver_shifts (driver_id) where clock_out_at is null;

-- ---------- 计价规则 ----------
create table public.se_pricing_rules (
  id                     uuid primary key default gen_random_uuid(),
  name                   text not null,
  vehicle_type           text not null check (vehicle_type in ('sedan', 'mpv', 'van', 'coach', 'luxury')),
  base_fare_myr          numeric(12, 2) not null default 0 check (base_fare_myr >= 0),
  per_km_myr             numeric(12, 2) not null default 0 check (per_km_myr >= 0),
  per_hour_myr           numeric(12, 2) not null default 0 check (per_hour_myr >= 0),
  airport_surcharge_myr  numeric(12, 2) not null default 0 check (airport_surcharge_myr >= 0),
  night_surcharge_pct    numeric(5, 2) not null default 0 check (night_surcharge_pct between 0 and 100),
  min_fare_myr           numeric(12, 2) not null default 0 check (min_fare_myr >= 0),
  is_active              boolean not null default true,
  valid_from             date,
  valid_to               date,
  created_at             timestamptz not null default now(),
  updated_at             timestamptz not null default now(),
  check (valid_to is null or valid_from is null or valid_to >= valid_from)
);

-- ---------- 订单 ----------
create sequence public.se_order_no_seq;

create table public.se_orders (
  id                 uuid primary key default gen_random_uuid(),
  order_no           text not null unique
                     default ('SE' || to_char(now() at time zone 'Asia/Kuala_Lumpur', 'YYMMDD')
                              || lpad(nextval('public.se_order_no_seq')::text, 5, '0')),
  customer_name      text not null check (length(trim(customer_name)) > 0),
  customer_phone     text not null,
  customer_whatsapp  text,
  pickup_address     text not null,
  pickup_lat         double precision,
  pickup_lng         double precision,
  dropoff_address    text not null,
  dropoff_lat        double precision,
  dropoff_lng        double precision,
  pickup_at          timestamptz not null,
  vehicle_type       text not null check (vehicle_type in ('sedan', 'mpv', 'van', 'coach', 'luxury')),
  passengers         integer not null default 1 check (passengers > 0),
  luggage            integer not null default 0 check (luggage >= 0),
  flight_no          text,
  notes              text,
  pricing_rule_id    uuid references public.se_pricing_rules (id) on delete set null,
  amount_myr         numeric(12, 2) not null default 0 check (amount_myr >= 0),
  paid_myr           numeric(12, 2) not null default 0 check (paid_myr >= 0),
  payment_status     public.se_payment_status not null default 'unpaid',
  status             public.se_order_status not null default 'pending',
  driver_id          uuid references public.se_drivers (id) on delete restrict,
  vehicle_id         uuid references public.se_vehicles (id) on delete set null,
  cancel_reason      text,
  created_by         uuid references public.se_profiles (id) on delete set null,
  completed_at       timestamptz,
  cancelled_at       timestamptz,
  created_at         timestamptz not null default now(),
  updated_at         timestamptz not null default now(),
  -- 已派单之后的状态必须有司机
  check (status in ('pending', 'cancelled') or driver_id is not null)
);
create index se_orders_driver_idx on public.se_orders (driver_id, status);
create index se_orders_pickup_idx on public.se_orders (pickup_at);
create index se_orders_status_idx on public.se_orders (status);

-- ---------- 派单 / 改派记录 ----------
create table public.se_order_assignments (
  id             uuid primary key default gen_random_uuid(),
  order_id       uuid not null references public.se_orders (id) on delete cascade,
  driver_id      uuid not null references public.se_drivers (id) on delete restrict,
  vehicle_id     uuid references public.se_vehicles (id) on delete set null,
  assigned_by    uuid references public.se_profiles (id) on delete set null,
  assigned_at    timestamptz not null default now(),
  unassigned_at  timestamptz,
  reason         text
);
create index se_order_assignments_order_idx on public.se_order_assignments (order_id);

-- ---------- 状态流转日志（时间轴） ----------
create table public.se_order_status_logs (
  id           bigint generated always as identity primary key,
  order_id     uuid not null references public.se_orders (id) on delete cascade,
  from_status  public.se_order_status,
  to_status    public.se_order_status not null,
  changed_by   uuid references public.se_profiles (id) on delete set null,
  changed_at   timestamptz not null default now(),
  note         text,
  lat          double precision,
  lng          double precision
);
create index se_order_status_logs_order_idx on public.se_order_status_logs (order_id, changed_at);

-- ---------- 司机位置上报 ----------
create table public.se_driver_locations (
  id           bigint generated always as identity primary key,
  driver_id    uuid not null references public.se_drivers (id) on delete cascade,
  order_id     uuid references public.se_orders (id) on delete set null,
  lat          double precision not null check (lat between -90 and 90),
  lng          double precision not null check (lng between -180 and 180),
  accuracy_m   double precision,
  heading      double precision,
  speed_mps    double precision,
  recorded_at  timestamptz not null default now()
);
create index se_driver_locations_driver_idx on public.se_driver_locations (driver_id, recorded_at desc);

-- ---------- 行程费用报销 ----------
create table public.se_trip_expenses (
  id            uuid primary key default gen_random_uuid(),
  driver_id     uuid not null references public.se_drivers (id) on delete restrict,
  order_id      uuid references public.se_orders (id) on delete set null,
  expense_type  public.se_expense_type not null,
  amount_myr    numeric(12, 2) not null default 0 check (amount_myr >= 0),
  mileage_km    numeric(10, 1) check (mileage_km is null or mileage_km >= 0),
  receipt_path  text,          -- Storage bucket se_receipts 内的对象路径：<driver_id>/<文件名>
  note          text,
  incurred_at   timestamptz not null default now(),
  status        public.se_expense_status not null default 'pending',
  reviewed_by   uuid references public.se_profiles (id) on delete set null,
  reviewed_at   timestamptz,
  review_note   text,
  created_at    timestamptz not null default now(),
  updated_at    timestamptz not null default now()
);
create index se_trip_expenses_driver_idx on public.se_trip_expenses (driver_id, incurred_at desc);
create index se_trip_expenses_status_idx on public.se_trip_expenses (status);

-- ---------- 审计日志 ----------
create table public.se_audit_logs (
  id          bigint generated always as identity primary key,
  actor_id    uuid,
  action      text not null,          -- INSERT / UPDATE / DELETE / 业务动作名
  table_name  text not null,
  record_id   text,
  old_data    jsonb,
  new_data    jsonb,
  created_at  timestamptz not null default now()
);
create index se_audit_logs_table_idx on public.se_audit_logs (table_name, created_at desc);

-- ---------- updated_at 触发器 ----------
create trigger se_profiles_touch before update on public.se_profiles
  for each row execute function public.se_touch_updated_at();
create trigger se_vehicles_touch before update on public.se_vehicles
  for each row execute function public.se_touch_updated_at();
create trigger se_drivers_touch before update on public.se_drivers
  for each row execute function public.se_touch_updated_at();
create trigger se_pricing_rules_touch before update on public.se_pricing_rules
  for each row execute function public.se_touch_updated_at();
create trigger se_orders_touch before update on public.se_orders
  for each row execute function public.se_touch_updated_at();
create trigger se_trip_expenses_touch before update on public.se_trip_expenses
  for each row execute function public.se_touch_updated_at();
