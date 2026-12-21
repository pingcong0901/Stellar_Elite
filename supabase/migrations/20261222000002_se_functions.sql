-- 星域臻旅 Stellar Elite · M1 权限辅助函数、订单状态机、业务 RPC、审计触发器
-- 所有 security definer 函数固定 search_path = ''，对象全部写全名。
-- 本迁移无删除类操作。

-- =====================================================================
-- 权限辅助
-- =====================================================================

-- 当前登录者在本系统的角色；账号停用、没有档案或司机被停用时返回 null（=没有任何权限）
create or replace function public.se_my_role()
returns public.se_user_role
language sql
stable
security definer
set search_path = ''
as $$
  select p.role
  from public.se_profiles p
  left join public.se_drivers d on d.id = p.id
  where p.id = auth.uid()
    and p.is_active
    and (p.role <> 'driver' or d.status = 'active');
$$;

create or replace function public.se_has_role(variadic roles public.se_user_role[])
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select coalesce(public.se_my_role() = any (roles), false);
$$;

create or replace function public.se_is_staff()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select public.se_has_role('admin', 'dispatcher', 'finance');
$$;

-- =====================================================================
-- 订单状态机
-- =====================================================================
create or replace function public.se_order_transition_allowed(
  p_from public.se_order_status,
  p_to public.se_order_status
)
returns boolean
language sql
immutable
set search_path = ''
as $$
  select (p_from, p_to) in (
    ('pending'::public.se_order_status,     'assigned'::public.se_order_status),
    ('assigned'::public.se_order_status,    'pending'::public.se_order_status),   -- 取消派单，回到待派
    ('assigned'::public.se_order_status,    'en_route'::public.se_order_status),
    ('en_route'::public.se_order_status,    'arrived'::public.se_order_status),
    ('arrived'::public.se_order_status,     'in_progress'::public.se_order_status),
    ('in_progress'::public.se_order_status, 'completed'::public.se_order_status),
    ('pending'::public.se_order_status,     'cancelled'::public.se_order_status),
    ('assigned'::public.se_order_status,    'cancelled'::public.se_order_status),
    ('en_route'::public.se_order_status,    'cancelled'::public.se_order_status),
    ('arrived'::public.se_order_status,     'cancelled'::public.se_order_status),
    ('in_progress'::public.se_order_status, 'cancelled'::public.se_order_status)
  );
$$;

-- 状态变更校验（任何途径改 status 都要过这里）
create or replace function public.se_orders_before_write()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if tg_op = 'INSERT' then
    if new.status not in ('pending', 'assigned') then
      raise exception 'se: 新订单只能是 pending 或 assigned' using errcode = 'check_violation';
    end if;
    return new;
  end if;

  if new.status is distinct from old.status then
    if not public.se_order_transition_allowed(old.status, new.status) then
      raise exception 'se: 不允许的状态流转 % -> %', old.status, new.status using errcode = 'check_violation';
    end if;
    if new.status = 'completed' then new.completed_at := now(); end if;
    if new.status = 'cancelled' then new.cancelled_at := now(); end if;
    if new.status = 'pending' then new.driver_id := null; new.vehicle_id := null; end if;
  elsif old.status in ('completed', 'cancelled')
        and (new.driver_id is distinct from old.driver_id) then
    raise exception 'se: 已结束的订单不能改派' using errcode = 'check_violation';
  end if;
  return new;
end;
$$;

create trigger se_orders_before_write
  before insert or update on public.se_orders
  for each row execute function public.se_orders_before_write();

-- 状态流转写时间轴；备注和位置由 RPC 通过事务内设置传入
create or replace function public.se_orders_log_status()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  if tg_op = 'INSERT' or new.status is distinct from old.status then
    insert into public.se_order_status_logs (order_id, from_status, to_status, changed_by, note, lat, lng)
    values (
      new.id,
      case when tg_op = 'INSERT' then null else old.status end,
      new.status,
      auth.uid(),
      nullif(current_setting('se.status_note', true), ''),
      nullif(current_setting('se.status_lat', true), '')::double precision,
      nullif(current_setting('se.status_lng', true), '')::double precision
    );
  end if;
  return null;
end;
$$;

create trigger se_orders_log_status
  after insert or update of status on public.se_orders
  for each row execute function public.se_orders_log_status();

-- =====================================================================
-- 审计
-- =====================================================================
create or replace function public.se_audit_row()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_old jsonb := case when tg_op in ('UPDATE', 'DELETE') then to_jsonb(old) end;
  v_new jsonb := case when tg_op in ('INSERT', 'UPDATE') then to_jsonb(new) end;
begin
  insert into public.se_audit_logs (actor_id, action, table_name, record_id, old_data, new_data)
  values (auth.uid(), tg_op, tg_table_name, coalesce(v_new ->> 'id', v_old ->> 'id'), v_old, v_new);
  return null;
end;
$$;

create trigger se_profiles_audit after insert or update or delete on public.se_profiles
  for each row execute function public.se_audit_row();
create trigger se_drivers_audit after insert or update or delete on public.se_drivers
  for each row execute function public.se_audit_row();
create trigger se_vehicles_audit after insert or update or delete on public.se_vehicles
  for each row execute function public.se_audit_row();
create trigger se_orders_audit after insert or update or delete on public.se_orders
  for each row execute function public.se_audit_row();
create trigger se_order_assignments_audit after insert or update or delete on public.se_order_assignments
  for each row execute function public.se_audit_row();
create trigger se_trip_expenses_audit after insert or update or delete on public.se_trip_expenses
  for each row execute function public.se_audit_row();
create trigger se_pricing_rules_audit after insert or update or delete on public.se_pricing_rules
  for each row execute function public.se_audit_row();
create trigger se_driver_schedules_audit after insert or update or delete on public.se_driver_schedules
  for each row execute function public.se_audit_row();

-- =====================================================================
-- 费用报销：司机只能提交 / 修改待审核的单据，审核字段只有财务和管理员能动
-- =====================================================================
create or replace function public.se_trip_expenses_guard()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if public.se_has_role('admin', 'finance') then
    return new;
  end if;
  if new.status <> 'pending' or new.reviewed_by is not null
     or new.reviewed_at is not null or new.review_note is not null then
    raise exception 'se: 只有财务可以审核费用' using errcode = 'insufficient_privilege';
  end if;
  if tg_op = 'UPDATE' and old.status <> 'pending' then
    raise exception 'se: 已审核的费用不能修改' using errcode = 'insufficient_privilege';
  end if;
  return new;
end;
$$;

create trigger se_trip_expenses_guard
  before insert or update on public.se_trip_expenses
  for each row execute function public.se_trip_expenses_guard();

-- =====================================================================
-- 业务 RPC（后台）
-- =====================================================================

-- 派单 / 改派：仅 admin、dispatcher；订单须为 pending 或 assigned
create or replace function public.se_assign_order(
  p_order_id uuid,
  p_driver_id uuid,
  p_vehicle_id uuid default null,
  p_reason text default null
)
returns public.se_orders
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_order public.se_orders;
begin
  if not public.se_has_role('admin', 'dispatcher') then
    raise exception 'se: 无权派单' using errcode = 'insufficient_privilege';
  end if;

  select * into v_order from public.se_orders where id = p_order_id for update;
  if not found then
    raise exception 'se: 订单不存在' using errcode = 'no_data_found';
  end if;
  if v_order.status not in ('pending', 'assigned') then
    raise exception 'se: 当前状态 % 不能派单', v_order.status using errcode = 'check_violation';
  end if;

  if not exists (
    select 1 from public.se_drivers d join public.se_profiles p on p.id = d.id
    where d.id = p_driver_id and d.status = 'active' and p.is_active and p.role = 'driver'
  ) then
    raise exception 'se: 司机不存在或已停用' using errcode = 'check_violation';
  end if;

  if p_vehicle_id is not null and not exists (
    select 1 from public.se_vehicles v where v.id = p_vehicle_id and v.status = 'active'
  ) then
    raise exception 'se: 车辆不存在或不可用' using errcode = 'check_violation';
  end if;

  update public.se_order_assignments
     set unassigned_at = now(), reason = coalesce(reason, p_reason)
   where order_id = p_order_id and unassigned_at is null;

  insert into public.se_order_assignments (order_id, driver_id, vehicle_id, assigned_by, reason)
  values (p_order_id, p_driver_id, p_vehicle_id, auth.uid(), p_reason);

  perform set_config('se.status_note', coalesce(p_reason, ''), true);
  update public.se_orders
     set driver_id = p_driver_id,
         vehicle_id = p_vehicle_id,
         status = 'assigned'
   where id = p_order_id
  returning * into v_order;
  perform set_config('se.status_note', '', true);

  return v_order;
end;
$$;

-- 撤回派单：assigned -> pending
create or replace function public.se_unassign_order(p_order_id uuid, p_reason text default null)
returns public.se_orders
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_order public.se_orders;
begin
  if not public.se_has_role('admin', 'dispatcher') then
    raise exception 'se: 无权撤回派单' using errcode = 'insufficient_privilege';
  end if;

  update public.se_order_assignments
     set unassigned_at = now(), reason = coalesce(reason, p_reason)
   where order_id = p_order_id and unassigned_at is null;

  perform set_config('se.status_note', coalesce(p_reason, ''), true);
  update public.se_orders set status = 'pending' where id = p_order_id
  returning * into v_order;
  perform set_config('se.status_note', '', true);

  if v_order.id is null then
    raise exception 'se: 订单不存在' using errcode = 'no_data_found';
  end if;
  return v_order;
end;
$$;

-- 取消订单：仅 admin、dispatcher
create or replace function public.se_cancel_order(p_order_id uuid, p_reason text)
returns public.se_orders
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_order public.se_orders;
begin
  if not public.se_has_role('admin', 'dispatcher') then
    raise exception 'se: 无权取消订单' using errcode = 'insufficient_privilege';
  end if;
  if coalesce(trim(p_reason), '') = '' then
    raise exception 'se: 取消原因必填' using errcode = 'check_violation';
  end if;

  update public.se_order_assignments
     set unassigned_at = now()
   where order_id = p_order_id and unassigned_at is null;

  perform set_config('se.status_note', p_reason, true);
  update public.se_orders
     set status = 'cancelled', cancel_reason = p_reason
   where id = p_order_id
  returning * into v_order;
  perform set_config('se.status_note', '', true);

  if v_order.id is null then
    raise exception 'se: 订单不存在' using errcode = 'no_data_found';
  end if;
  return v_order;
end;
$$;

-- 登记收款：仅 admin、finance
create or replace function public.se_record_payment(p_order_id uuid, p_paid_myr numeric)
returns public.se_orders
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_order public.se_orders;
begin
  if not public.se_has_role('admin', 'finance') then
    raise exception 'se: 无权登记收款' using errcode = 'insufficient_privilege';
  end if;
  if p_paid_myr is null or p_paid_myr < 0 then
    raise exception 'se: 金额无效' using errcode = 'check_violation';
  end if;

  update public.se_orders
     set paid_myr = p_paid_myr,
         payment_status = case
           when p_paid_myr = 0 then 'unpaid'::public.se_payment_status
           when p_paid_myr >= amount_myr then 'paid'::public.se_payment_status
           else 'partial'::public.se_payment_status
         end
   where id = p_order_id
  returning * into v_order;

  if v_order.id is null then
    raise exception 'se: 订单不存在' using errcode = 'no_data_found';
  end if;
  return v_order;
end;
$$;

-- 审核报销：仅 admin、finance；只能审核待审核的单据
create or replace function public.se_review_expense(p_expense_id uuid, p_approve boolean, p_note text default null)
returns public.se_trip_expenses
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_row public.se_trip_expenses;
begin
  if not public.se_has_role('admin', 'finance') then
    raise exception 'se: 无权审核费用' using errcode = 'insufficient_privilege';
  end if;

  update public.se_trip_expenses
     set status = case when p_approve then 'approved'::public.se_expense_status
                       else 'rejected'::public.se_expense_status end,
         reviewed_by = auth.uid(),
         reviewed_at = now(),
         review_note = p_note
   where id = p_expense_id and status = 'pending'
  returning * into v_row;

  if v_row.id is null then
    raise exception 'se: 费用单不存在或已审核' using errcode = 'no_data_found';
  end if;
  return v_row;
end;
$$;

-- =====================================================================
-- 业务 RPC（司机端）
-- =====================================================================

-- 司机推进自己订单的状态：assigned -> en_route -> arrived -> in_progress -> completed
create or replace function public.se_advance_order_status(
  p_order_id uuid,
  p_to_status public.se_order_status,
  p_lat double precision default null,
  p_lng double precision default null,
  p_note text default null
)
returns public.se_orders
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_order public.se_orders;
begin
  if not public.se_has_role('driver') then
    raise exception 'se: 仅司机可推进行程状态' using errcode = 'insufficient_privilege';
  end if;
  if p_to_status not in ('en_route', 'arrived', 'in_progress', 'completed') then
    raise exception 'se: 司机不能把订单改为 %', p_to_status using errcode = 'insufficient_privilege';
  end if;

  select * into v_order from public.se_orders
   where id = p_order_id and driver_id = auth.uid()
   for update;
  if not found then
    raise exception 'se: 订单不存在或不是派给你的' using errcode = 'no_data_found';
  end if;
  if not public.se_order_transition_allowed(v_order.status, p_to_status) then
    raise exception 'se: 不允许的状态流转 % -> %', v_order.status, p_to_status using errcode = 'check_violation';
  end if;

  perform set_config('se.status_note', coalesce(p_note, ''), true);
  perform set_config('se.status_lat', coalesce(p_lat::text, ''), true);
  perform set_config('se.status_lng', coalesce(p_lng::text, ''), true);
  update public.se_orders set status = p_to_status where id = p_order_id
  returning * into v_order;
  perform set_config('se.status_note', '', true);
  perform set_config('se.status_lat', '', true);
  perform set_config('se.status_lng', '', true);

  return v_order;
end;
$$;

-- 上班打卡
create or replace function public.se_clock_in()
returns public.se_driver_shifts
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_shift public.se_driver_shifts;
begin
  if not public.se_has_role('driver') then
    raise exception 'se: 仅司机可打卡' using errcode = 'insufficient_privilege';
  end if;

  select * into v_shift from public.se_driver_shifts
   where driver_id = auth.uid() and clock_out_at is null;
  if found then
    return v_shift;  -- 已在班，幂等
  end if;

  insert into public.se_driver_shifts (driver_id) values (auth.uid()) returning * into v_shift;
  update public.se_drivers set on_duty = true, on_duty_since = v_shift.clock_in_at where id = auth.uid();
  return v_shift;
end;
$$;

-- 下班打卡
create or replace function public.se_clock_out()
returns public.se_driver_shifts
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_shift public.se_driver_shifts;
begin
  if not public.se_has_role('driver') then
    raise exception 'se: 仅司机可打卡' using errcode = 'insufficient_privilege';
  end if;

  update public.se_driver_shifts set clock_out_at = now()
   where driver_id = auth.uid() and clock_out_at is null
  returning * into v_shift;
  update public.se_drivers set on_duty = false, on_duty_since = null where id = auth.uid();
  return v_shift;  -- 本来就不在班时返回 null
end;
$$;

-- 在岗位置上报：只有在班时接受
create or replace function public.se_report_location(
  p_lat double precision,
  p_lng double precision,
  p_accuracy_m double precision default null,
  p_heading double precision default null,
  p_speed_mps double precision default null,
  p_order_id uuid default null
)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not public.se_has_role('driver') then
    raise exception 'se: 仅司机可上报位置' using errcode = 'insufficient_privilege';
  end if;
  if not exists (select 1 from public.se_drivers where id = auth.uid() and on_duty) then
    raise exception 'se: 下班状态不上报位置' using errcode = 'check_violation';
  end if;
  if p_order_id is not null and not exists (
    select 1 from public.se_orders where id = p_order_id and driver_id = auth.uid()
  ) then
    raise exception 'se: 订单不是派给你的' using errcode = 'insufficient_privilege';
  end if;

  insert into public.se_driver_locations (driver_id, order_id, lat, lng, accuracy_m, heading, speed_mps)
  values (auth.uid(), p_order_id, p_lat, p_lng, p_accuracy_m, p_heading, p_speed_mps);

  update public.se_drivers
     set last_lat = p_lat, last_lng = p_lng, last_located_at = now()
   where id = auth.uid();
end;
$$;

-- 修改自己的界面语言（任何有效角色）
create or replace function public.se_set_my_locale(p_locale text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if public.se_my_role() is null then
    raise exception 'se: 账号无效' using errcode = 'insufficient_privilege';
  end if;
  update public.se_profiles set locale = p_locale where id = auth.uid();
end;
$$;

-- =====================================================================
-- 函数执行权限：默认收回 public，只给登录用户
-- =====================================================================
revoke execute on function
  public.se_my_role(),
  public.se_has_role(public.se_user_role[]),
  public.se_is_staff(),
  public.se_assign_order(uuid, uuid, uuid, text),
  public.se_unassign_order(uuid, text),
  public.se_cancel_order(uuid, text),
  public.se_record_payment(uuid, numeric),
  public.se_review_expense(uuid, boolean, text),
  public.se_advance_order_status(uuid, public.se_order_status, double precision, double precision, text),
  public.se_clock_in(),
  public.se_clock_out(),
  public.se_report_location(double precision, double precision, double precision, double precision, double precision, uuid),
  public.se_set_my_locale(text)
from public, anon;

grant execute on function
  public.se_my_role(),
  public.se_has_role(public.se_user_role[]),
  public.se_is_staff(),
  public.se_assign_order(uuid, uuid, uuid, text),
  public.se_unassign_order(uuid, text),
  public.se_cancel_order(uuid, text),
  public.se_record_payment(uuid, numeric),
  public.se_review_expense(uuid, boolean, text),
  public.se_advance_order_status(uuid, public.se_order_status, double precision, double precision, text),
  public.se_clock_in(),
  public.se_clock_out(),
  public.se_report_location(double precision, double precision, double precision, double precision, double precision, uuid),
  public.se_set_my_locale(text)
to authenticated;

-- 触发器函数不需要被直接调用
revoke execute on function
  public.se_touch_updated_at(),
  public.se_orders_before_write(),
  public.se_orders_log_status(),
  public.se_audit_row(),
  public.se_trip_expenses_guard()
from public, anon, authenticated;
