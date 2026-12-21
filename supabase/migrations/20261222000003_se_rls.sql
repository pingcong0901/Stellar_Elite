-- 星域臻旅 Stellar Elite · M1 行级安全（RLS）
-- 原则：
--   1. 所有 se_ 表开启 RLS；anon 没有任何权限。
--   2. 角色来自 se_profiles（public.se_my_role()），停用账号 / 停用司机 = 无权限。
--   3. 状态推进、派单、收款、报销审核、打卡、位置上报只能走 se_ RPC（security definer，内部校验角色），
--      不给相应的直接 update 权限。
-- 本迁移无删除类操作（只有 revoke 表权限，不删数据）。

alter table public.se_profiles          enable row level security;
alter table public.se_drivers           enable row level security;
alter table public.se_vehicles          enable row level security;
alter table public.se_driver_schedules  enable row level security;
alter table public.se_driver_shifts     enable row level security;
alter table public.se_pricing_rules     enable row level security;
alter table public.se_orders            enable row level security;
alter table public.se_order_assignments enable row level security;
alter table public.se_order_status_logs enable row level security;
alter table public.se_driver_locations  enable row level security;
alter table public.se_trip_expenses     enable row level security;
alter table public.se_audit_logs        enable row level security;

-- anon 一律无权限（Supabase 默认会给 anon 表权限，这里收回）
revoke all on
  public.se_profiles, public.se_drivers, public.se_vehicles, public.se_driver_schedules,
  public.se_driver_shifts, public.se_pricing_rules, public.se_orders, public.se_order_assignments,
  public.se_order_status_logs, public.se_driver_locations, public.se_trip_expenses, public.se_audit_logs
from anon;
revoke all on sequence public.se_order_no_seq from anon;

-- 日志类表：登录用户只读，写入只由触发器 / RPC 完成
revoke insert, update, delete on
  public.se_order_assignments, public.se_order_status_logs, public.se_driver_locations,
  public.se_driver_shifts, public.se_audit_logs
from authenticated;

-- ---------- se_profiles ----------
create policy se_profiles_select_self on public.se_profiles
  for select to authenticated
  using (id = auth.uid());
create policy se_profiles_select_staff on public.se_profiles
  for select to authenticated
  using (public.se_is_staff());
create policy se_profiles_insert_admin on public.se_profiles
  for insert to authenticated
  with check (public.se_has_role('admin'));
create policy se_profiles_update_admin on public.se_profiles
  for update to authenticated
  using (public.se_has_role('admin'))
  with check (public.se_has_role('admin'));

-- ---------- se_drivers ----------
create policy se_drivers_select_self on public.se_drivers
  for select to authenticated
  using (id = auth.uid() and public.se_has_role('driver'));
create policy se_drivers_select_staff on public.se_drivers
  for select to authenticated
  using (public.se_is_staff());
create policy se_drivers_insert_ops on public.se_drivers
  for insert to authenticated
  with check (public.se_has_role('admin', 'dispatcher'));
create policy se_drivers_update_ops on public.se_drivers
  for update to authenticated
  using (public.se_has_role('admin', 'dispatcher'))
  with check (public.se_has_role('admin', 'dispatcher'));

-- ---------- se_vehicles ----------
create policy se_vehicles_select_staff on public.se_vehicles
  for select to authenticated
  using (public.se_is_staff());
-- 司机能看到自己的默认车辆和派给自己订单的车辆
create policy se_vehicles_select_driver on public.se_vehicles
  for select to authenticated
  using (
    public.se_has_role('driver') and (
      exists (select 1 from public.se_drivers d where d.id = auth.uid() and d.default_vehicle_id = se_vehicles.id)
      or exists (select 1 from public.se_orders o where o.driver_id = auth.uid() and o.vehicle_id = se_vehicles.id)
    )
  );
create policy se_vehicles_insert_ops on public.se_vehicles
  for insert to authenticated
  with check (public.se_has_role('admin', 'dispatcher'));
create policy se_vehicles_update_ops on public.se_vehicles
  for update to authenticated
  using (public.se_has_role('admin', 'dispatcher'))
  with check (public.se_has_role('admin', 'dispatcher'));

-- ---------- se_driver_schedules ----------
create policy se_driver_schedules_select_self on public.se_driver_schedules
  for select to authenticated
  using (driver_id = auth.uid() and public.se_has_role('driver'));
create policy se_driver_schedules_select_staff on public.se_driver_schedules
  for select to authenticated
  using (public.se_is_staff());
create policy se_driver_schedules_insert_ops on public.se_driver_schedules
  for insert to authenticated
  with check (public.se_has_role('admin', 'dispatcher'));
create policy se_driver_schedules_update_ops on public.se_driver_schedules
  for update to authenticated
  using (public.se_has_role('admin', 'dispatcher'))
  with check (public.se_has_role('admin', 'dispatcher'));
create policy se_driver_schedules_delete_ops on public.se_driver_schedules
  for delete to authenticated
  using (public.se_has_role('admin', 'dispatcher'));

-- ---------- se_driver_shifts（只读；写入走 se_clock_in / se_clock_out） ----------
create policy se_driver_shifts_select_self on public.se_driver_shifts
  for select to authenticated
  using (driver_id = auth.uid() and public.se_has_role('driver'));
create policy se_driver_shifts_select_staff on public.se_driver_shifts
  for select to authenticated
  using (public.se_is_staff());

-- ---------- se_pricing_rules（司机不可见） ----------
create policy se_pricing_rules_select_staff on public.se_pricing_rules
  for select to authenticated
  using (public.se_is_staff());
create policy se_pricing_rules_insert_admin on public.se_pricing_rules
  for insert to authenticated
  with check (public.se_has_role('admin'));
create policy se_pricing_rules_update_admin on public.se_pricing_rules
  for update to authenticated
  using (public.se_has_role('admin'))
  with check (public.se_has_role('admin'));

-- ---------- se_orders ----------
-- 司机：只能看派给自己的订单；不能直接改（状态推进走 se_advance_order_status）
create policy se_orders_select_driver on public.se_orders
  for select to authenticated
  using (driver_id = auth.uid() and public.se_has_role('driver'));
create policy se_orders_select_staff on public.se_orders
  for select to authenticated
  using (public.se_is_staff());
-- 新建只能是待派单；派单走 se_assign_order
create policy se_orders_insert_ops on public.se_orders
  for insert to authenticated
  with check (public.se_has_role('admin', 'dispatcher') and status = 'pending' and driver_id is null);
-- 编辑订单资料（客户、地点、时间、金额等）；状态、司机字段由列权限和触发器限制
create policy se_orders_update_ops on public.se_orders
  for update to authenticated
  using (public.se_has_role('admin', 'dispatcher'))
  with check (public.se_has_role('admin', 'dispatcher'));

-- 列级权限：登录用户直接 update 只能改订单资料列；status / driver_id / paid_myr 等走 RPC
revoke update on public.se_orders from authenticated;
grant update (
  customer_name, customer_phone, customer_whatsapp,
  pickup_address, pickup_lat, pickup_lng,
  dropoff_address, dropoff_lat, dropoff_lng,
  pickup_at, vehicle_type, passengers, luggage, flight_no, notes,
  pricing_rule_id, amount_myr
) on public.se_orders to authenticated;

-- ---------- se_order_assignments（只读） ----------
create policy se_order_assignments_select_driver on public.se_order_assignments
  for select to authenticated
  using (driver_id = auth.uid() and public.se_has_role('driver'));
create policy se_order_assignments_select_staff on public.se_order_assignments
  for select to authenticated
  using (public.se_is_staff());

-- ---------- se_order_status_logs（只读） ----------
create policy se_order_status_logs_select_driver on public.se_order_status_logs
  for select to authenticated
  using (
    public.se_has_role('driver')
    and exists (select 1 from public.se_orders o where o.id = order_id and o.driver_id = auth.uid())
  );
create policy se_order_status_logs_select_staff on public.se_order_status_logs
  for select to authenticated
  using (public.se_is_staff());

-- ---------- se_driver_locations（只读；写入走 se_report_location） ----------
create policy se_driver_locations_select_self on public.se_driver_locations
  for select to authenticated
  using (driver_id = auth.uid() and public.se_has_role('driver'));
create policy se_driver_locations_select_ops on public.se_driver_locations
  for select to authenticated
  using (public.se_has_role('admin', 'dispatcher'));

-- ---------- se_trip_expenses ----------
create policy se_trip_expenses_select_self on public.se_trip_expenses
  for select to authenticated
  using (driver_id = auth.uid() and public.se_has_role('driver'));
create policy se_trip_expenses_select_staff on public.se_trip_expenses
  for select to authenticated
  using (public.se_is_staff());
-- 司机提交自己的费用；关联订单必须是派给自己的
create policy se_trip_expenses_insert_driver on public.se_trip_expenses
  for insert to authenticated
  with check (
    public.se_has_role('driver')
    and driver_id = auth.uid()
    and status = 'pending'
    and (order_id is null or exists (
      select 1 from public.se_orders o where o.id = order_id and o.driver_id = auth.uid()
    ))
  );
-- 司机只能修改自己待审核的费用（审核字段由 se_trip_expenses_guard 触发器保护）
create policy se_trip_expenses_update_driver on public.se_trip_expenses
  for update to authenticated
  using (public.se_has_role('driver') and driver_id = auth.uid() and status = 'pending')
  with check (
    driver_id = auth.uid()
    and status = 'pending'
    and (order_id is null or exists (
      select 1 from public.se_orders o where o.id = order_id and o.driver_id = auth.uid()
    ))
  );
revoke delete on public.se_trip_expenses from authenticated;

-- ---------- se_audit_logs（仅管理员可读） ----------
create policy se_audit_logs_select_admin on public.se_audit_logs
  for select to authenticated
  using (public.se_has_role('admin'));
