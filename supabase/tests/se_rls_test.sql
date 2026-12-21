-- 星域臻旅 Stellar Elite · 数据库 / RLS 测试
-- 运行：scripts/db-test.sh（本地临时 Postgres：stub → migrations → 本文件），任一断言失败即退出非 0。
-- 下面的账号、订单只在测试库的事务里临时创建，测试结束整体回滚；不是应用里的演示数据。
\set ON_ERROR_STOP on
\set QUIET on
\o /dev/null
begin;

create schema se_test;
create table se_test.results (n serial, ok boolean, name text);

create function se_test.ok(p_ok boolean, p_name text) returns void language plpgsql as $$
begin
  insert into se_test.results (ok, name) values (coalesce(p_ok, false), p_name);
  raise notice '% - %', case when coalesce(p_ok, false) then 'ok  ' else 'FAIL' end, p_name;
end $$;

-- 以某个用户身份执行（模拟 PostgREST：切到 authenticated 角色 + JWT claims）
create function se_test.login(p_uid uuid) returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', json_build_object('sub', p_uid, 'role', 'authenticated')::text, true);
  execute 'set local role authenticated';
end $$;
create function se_test.logout() returns void language plpgsql as $$
begin
  execute 'reset role';
  perform set_config('request.jwt.claims', '', true);
end $$;

-- 执行一段 SQL，期望报错
create function se_test.throws(p_sql text, p_name text) returns void language plpgsql as $$
begin
  begin
    execute p_sql;
  exception when others then
    perform se_test.ok(true, p_name || '（' || sqlerrm || '）');
    return;
  end;
  perform se_test.ok(false, p_name || '（没有报错）');
end $$;

-- 执行一段 SQL，期望不报错
create function se_test.lives(p_sql text, p_name text) returns void language plpgsql as $$
begin
  execute p_sql;
  perform se_test.ok(true, p_name);
exception when others then
  perform se_test.ok(false, p_name || '（' || sqlerrm || '）');
end $$;

-- 执行一段写操作，期望「被拒绝」：报错，或者被 RLS 过滤成 0 行
create function se_test.denied(p_sql text, p_name text) returns void language plpgsql as $$
declare v_rows bigint;
begin
  begin
    execute p_sql;
    get diagnostics v_rows = row_count;
  exception when others then
    perform se_test.ok(true, p_name || '（' || sqlerrm || '）');
    return;
  end;
  perform se_test.ok(v_rows = 0, p_name || case when v_rows = 0 then '（0 行受影响）' else '（影响了 ' || v_rows || ' 行）' end);
end $$;

grant usage on schema se_test to authenticated, anon;
grant all on all tables in schema se_test to authenticated, anon;
grant all on all sequences in schema se_test to authenticated, anon;
grant execute on all functions in schema se_test to authenticated, anon;

-- ---------- 测试账号（固定 uuid，方便阅读） ----------
insert into auth.users (id, email) values
  ('00000000-0000-0000-0000-00000000000a', 'admin@test.local'),
  ('00000000-0000-0000-0000-00000000000d', 'dispatcher@test.local'),
  ('00000000-0000-0000-0000-00000000000f', 'finance@test.local'),
  ('00000000-0000-0000-0000-0000000000d1', 'driver1@test.local'),
  ('00000000-0000-0000-0000-0000000000d2', 'driver2@test.local'),
  ('00000000-0000-0000-0000-0000000000d3', 'driver3@test.local'),
  ('00000000-0000-0000-0000-0000000000ee', 'other-product@test.local');  -- 公司其他产品的账号，无 se_profiles

insert into public.se_profiles (id, full_name, role) values
  ('00000000-0000-0000-0000-00000000000a', 'T Admin', 'admin'),
  ('00000000-0000-0000-0000-00000000000d', 'T Dispatcher', 'dispatcher'),
  ('00000000-0000-0000-0000-00000000000f', 'T Finance', 'finance'),
  ('00000000-0000-0000-0000-0000000000d1', 'T Driver 1', 'driver'),
  ('00000000-0000-0000-0000-0000000000d2', 'T Driver 2', 'driver'),
  ('00000000-0000-0000-0000-0000000000d3', 'T Driver 3', 'driver');
insert into public.se_drivers (id) values
  ('00000000-0000-0000-0000-0000000000d1'),
  ('00000000-0000-0000-0000-0000000000d2'),
  ('00000000-0000-0000-0000-0000000000d3');
insert into public.se_vehicles (id, plate_no, model, vehicle_type, seats) values
  ('00000000-0000-0000-0000-0000000000c1', 'TEST 1001', 'Test MPV', 'mpv', 7);
insert into public.se_pricing_rules (name, vehicle_type, base_fare_myr) values ('T rule', 'mpv', 80);

-- =====================================================================
-- 1. 结构：所有 se_ 表开启 RLS；迁移没有创建非 se_ 前缀的 public 对象
-- =====================================================================
select se_test.ok(
  not exists (
    select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
    where n.nspname = 'public' and c.relkind = 'r' and c.relname like 'se\_%' and not c.relrowsecurity
  ),
  '所有 public.se_* 表都开启了 RLS');
select se_test.ok(
  (select count(*) from pg_class c join pg_namespace n on n.oid = c.relnamespace
   where n.nspname = 'public' and c.relkind = 'r' and c.relname like 'se\_%') = 12,
  'se_ 核心表数量 = 12');
select se_test.ok(
  not exists (
    select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
    where n.nspname = 'public' and c.relkind in ('r', 'v', 'm', 'S', 'i') and c.relname not like 'se\_%'
  ),
  'public 下没有非 se_ 前缀的表 / 视图 / 序列 / 索引');
select se_test.ok(
  not exists (
    select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
    where n.nspname = 'public' and p.proname not like 'se\_%'
  ),
  'public 下没有非 se_ 前缀的函数');
select se_test.ok(
  not exists (
    select 1 from pg_type t join pg_namespace n on n.oid = t.typnamespace
    where n.nspname = 'public' and t.typtype = 'e' and t.typname not like 'se\_%'
  ),
  'public 下没有非 se_ 前缀的枚举');
select se_test.ok(
  not exists (
    select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
    where n.nspname = 'public' and p.proname like 'se\_%' and p.prosecdef
      and not coalesce(array_to_string(p.proconfig, ',') like '%search_path=%', false)
  ),
  '所有 security definer 函数都固定了 search_path');

-- =====================================================================
-- 2. anon 和「其他产品账号」没有权限
-- =====================================================================
set local role anon;
select se_test.throws('select * from public.se_orders', 'anon 不能读订单');
select se_test.throws('select * from public.se_profiles', 'anon 不能读档案');
reset role;

select se_test.login('00000000-0000-0000-0000-0000000000ee');
select se_test.ok((select count(*) from public.se_pricing_rules) = 0, '无 se_profiles 的账号看不到计价规则');
select se_test.ok((select count(*) from public.se_profiles) = 0, '无 se_profiles 的账号看不到任何档案');
select se_test.throws($$select public.se_clock_in()$$, '无 se_profiles 的账号不能打卡');
select se_test.logout();

-- =====================================================================
-- 3. 调度建单、派单；财务不能派单
-- =====================================================================
select se_test.login('00000000-0000-0000-0000-00000000000d');
select se_test.lives($$
  insert into public.se_orders (id, customer_name, customer_phone, pickup_address, dropoff_address, pickup_at, vehicle_type, amount_myr)
  values ('00000000-0000-0000-0000-0000000000a1', 'Test Customer A', '+60100000001', 'KLIA T1', 'KLCC', now() + interval '1 day', 'mpv', 200),
         ('00000000-0000-0000-0000-0000000000a2', 'Test Customer B', '+60100000002', 'KL Sentral', 'Genting', now() + interval '2 day', 'mpv', 350),
         ('00000000-0000-0000-0000-0000000000a3', 'Test Customer C', '+60100000003', 'Hotel', 'KLIA T2', now() + interval '3 day', 'mpv', 150)
$$, '调度可以新建订单');
select se_test.ok((select count(*) from public.se_orders where order_no like 'SE%') = 3, '订单号自动生成（SE 开头）');
select se_test.throws($$
  insert into public.se_orders (customer_name, customer_phone, pickup_address, dropoff_address, pickup_at, vehicle_type, status, driver_id)
  values ('X', '1', 'a', 'b', now(), 'mpv', 'assigned', '00000000-0000-0000-0000-0000000000d1')
$$, '新建订单不能绕过派单直接指定司机');
select se_test.lives($$select public.se_assign_order('00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000d1', '00000000-0000-0000-0000-0000000000c1')$$,
  '调度派单 a1 → 司机 1');
select se_test.lives($$select public.se_assign_order('00000000-0000-0000-0000-0000000000a2', '00000000-0000-0000-0000-0000000000d1')$$,
  '调度派单 a2 → 司机 1');
select se_test.lives($$select public.se_assign_order('00000000-0000-0000-0000-0000000000a2', '00000000-0000-0000-0000-0000000000d2', null, '改派测试')$$,
  '调度改派 a2 → 司机 2');
select se_test.ok(
  (select count(*) from public.se_order_assignments where order_id = '00000000-0000-0000-0000-0000000000a2') = 2
  and (select count(*) from public.se_order_assignments where order_id = '00000000-0000-0000-0000-0000000000a2' and unassigned_at is null) = 1,
  '改派留下两条派单记录，只有一条有效');
select se_test.throws($$update public.se_orders set status = 'completed' where id = '00000000-0000-0000-0000-0000000000a3'$$,
  '调度不能直接改 status 列（列权限）');
select se_test.throws($$update public.se_orders set paid_myr = 100 where id = '00000000-0000-0000-0000-0000000000a3'$$,
  '调度不能直接改实收金额');
select se_test.lives($$update public.se_orders set notes = '儿童座椅' where id = '00000000-0000-0000-0000-0000000000a3'$$,
  '调度可以编辑订单资料');
select se_test.throws($$select public.se_record_payment('00000000-0000-0000-0000-0000000000a1', 200)$$, '调度不能登记收款');
select se_test.denied($$delete from public.se_orders where id = '00000000-0000-0000-0000-0000000000a3'$$,
  '调度不能删除订单');
select se_test.ok((select count(*) from public.se_orders where id = '00000000-0000-0000-0000-0000000000a3') = 1, '订单 a3 仍在');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-00000000000f');
select se_test.throws($$select public.se_assign_order('00000000-0000-0000-0000-0000000000a3', '00000000-0000-0000-0000-0000000000d1')$$, '财务不能派单');
select se_test.throws($$insert into public.se_orders (customer_name, customer_phone, pickup_address, dropoff_address, pickup_at, vehicle_type) values ('X','1','a','b',now(),'mpv')$$,
  '财务不能建单');
select se_test.ok((select count(*) from public.se_orders) = 3, '财务能看到全部订单');
select se_test.lives($$select public.se_record_payment('00000000-0000-0000-0000-0000000000a1', 120)$$, '财务登记部分收款');
select se_test.ok((select payment_status from public.se_orders where id = '00000000-0000-0000-0000-0000000000a1') = 'partial', '部分收款 → partial');
select se_test.logout();

-- =====================================================================
-- 4. 司机只能看到、操作派给自己的订单
-- =====================================================================
select se_test.login('00000000-0000-0000-0000-0000000000d1');
select se_test.ok((select count(*) from public.se_orders) = 1, '司机 1 只看到 1 张订单（a1）');
select se_test.ok((select id from public.se_orders) = '00000000-0000-0000-0000-0000000000a1', '司机 1 看到的是 a1');
select se_test.ok((select count(*) from public.se_order_assignments where driver_id <> auth.uid()) = 0, '司机看不到别人的派单记录');
select se_test.ok((select count(*) from public.se_pricing_rules) = 0, '司机看不到计价规则');
select se_test.ok((select count(*) from public.se_profiles) = 1, '司机只能看到自己的档案');
select se_test.ok((select count(*) from public.se_vehicles) = 1, '司机能看到派给自己订单的车辆');
select se_test.ok((select count(*) from public.se_audit_logs) = 0, '司机看不到审计日志');
select se_test.denied($$update public.se_orders set notes = 'x' where id = '00000000-0000-0000-0000-0000000000a1'$$,
  '司机不能直接修改订单');
select se_test.denied($$update public.se_profiles set role = 'admin' where id = auth.uid()$$, '司机不能给自己升权');
select se_test.throws($$insert into public.se_orders (customer_name, customer_phone, pickup_address, dropoff_address, pickup_at, vehicle_type) values ('X','1','a','b',now(),'mpv')$$,
  '司机不能建单');
select se_test.throws($$select public.se_advance_order_status('00000000-0000-0000-0000-0000000000a2', 'en_route')$$, '司机不能推进别人的订单');
select se_test.throws($$select public.se_advance_order_status('00000000-0000-0000-0000-0000000000a1', 'arrived')$$, '司机不能跳过状态（assigned → arrived）');
select se_test.throws($$select public.se_advance_order_status('00000000-0000-0000-0000-0000000000a1', 'cancelled')$$, '司机不能取消订单');
select se_test.throws($$select public.se_assign_order('00000000-0000-0000-0000-0000000000a3', '00000000-0000-0000-0000-0000000000d1')$$, '司机不能给自己派单');

-- 全流程：en_route → arrived → in_progress → completed
select se_test.lives($$select public.se_advance_order_status('00000000-0000-0000-0000-0000000000a1', 'en_route', 3.1, 101.6)$$, '司机：出发');
select se_test.lives($$select public.se_advance_order_status('00000000-0000-0000-0000-0000000000a1', 'arrived', 2.74, 101.7)$$, '司机：到达');
select se_test.lives($$select public.se_advance_order_status('00000000-0000-0000-0000-0000000000a1', 'in_progress')$$, '司机：客人上车');
select se_test.lives($$select public.se_advance_order_status('00000000-0000-0000-0000-0000000000a1', 'completed', null, null, '顺利')$$, '司机：完成');
select se_test.ok(
  (select status from public.se_orders where id = '00000000-0000-0000-0000-0000000000a1') = 'completed'
  and (select completed_at from public.se_orders where id = '00000000-0000-0000-0000-0000000000a1') is not null,
  '订单 a1 已完成并记录完成时间');
select se_test.ok(
  (select array_agg(to_status::text order by id) from public.se_order_status_logs where order_id = '00000000-0000-0000-0000-0000000000a1')
    = array['pending', 'assigned', 'en_route', 'arrived', 'in_progress', 'completed'],
  '时间轴完整：pending → assigned → en_route → arrived → in_progress → completed');
select se_test.ok(
  (select lat from public.se_order_status_logs where order_id = '00000000-0000-0000-0000-0000000000a1' and to_status = 'arrived') = 2.74,
  '状态日志记录了上报位置');
select se_test.throws($$select public.se_advance_order_status('00000000-0000-0000-0000-0000000000a1', 'en_route')$$, '已完成订单不能再推进');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-0000000000d2');
select se_test.ok((select count(*) from public.se_orders) = 1 and (select id from public.se_orders) = '00000000-0000-0000-0000-0000000000a2',
  '司机 2 只看到改派给自己的 a2');
select se_test.ok((select count(*) from public.se_order_status_logs where order_id = '00000000-0000-0000-0000-0000000000a1') = 0,
  '司机 2 看不到别人订单的时间轴');
select se_test.logout();

-- =====================================================================
-- 5. 打卡与位置上报
-- =====================================================================
select se_test.login('00000000-0000-0000-0000-0000000000d1');
select se_test.throws($$select public.se_report_location(3.1, 101.6)$$, '下班状态不能上报位置');
select se_test.lives($$select public.se_clock_in()$$, '司机上班打卡');
select se_test.lives($$select public.se_clock_in()$$, '重复上班打卡是幂等的');
select se_test.ok((select count(*) from public.se_driver_shifts where clock_out_at is null) = 1, '只有一条在班记录');
select se_test.lives($$select public.se_report_location(3.1, 101.6, 5)$$, '在班可以上报位置');
select se_test.throws($$select public.se_report_location(3.1, 101.6, 5, null, null, '00000000-0000-0000-0000-0000000000a2')$$, '不能把位置挂到别人的订单');
select se_test.throws($$insert into public.se_driver_locations (driver_id, lat, lng) values ('00000000-0000-0000-0000-0000000000d2', 1, 1)$$, '不能直接写位置表（冒充别人）');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-00000000000d');
select se_test.ok((select on_duty from public.se_drivers where id = '00000000-0000-0000-0000-0000000000d1'), '调度看板：司机 1 在岗');
select se_test.ok((select last_lat from public.se_drivers where id = '00000000-0000-0000-0000-0000000000d1') = 3.1, '调度看板：司机 1 最新位置');
select se_test.ok((select count(*) from public.se_driver_locations) = 1, '调度能看到位置记录');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-0000000000d1');
select se_test.lives($$select public.se_clock_out()$$, '司机下班打卡');
select se_test.logout();

-- =====================================================================
-- 6. 费用报销
-- =====================================================================
select se_test.login('00000000-0000-0000-0000-0000000000d1');
select se_test.lives($$
  insert into public.se_trip_expenses (id, driver_id, order_id, expense_type, amount_myr, receipt_path)
  values ('00000000-0000-0000-0000-0000000000e1', auth.uid(), '00000000-0000-0000-0000-0000000000a1', 'toll', 12.5,
          '00000000-0000-0000-0000-0000000000d1/toll.jpg')
$$, '司机提交自己订单的过路费');
select se_test.throws($$
  insert into public.se_trip_expenses (driver_id, expense_type, amount_myr) values ('00000000-0000-0000-0000-0000000000d2', 'fuel', 50)
$$, '司机不能替别人报销');
select se_test.throws($$
  insert into public.se_trip_expenses (driver_id, order_id, expense_type, amount_myr) values (auth.uid(), '00000000-0000-0000-0000-0000000000a2', 'fuel', 50)
$$, '司机不能挂到别人的订单报销');
select se_test.throws($$
  insert into public.se_trip_expenses (driver_id, expense_type, amount_myr, status) values (auth.uid(), 'fuel', 50, 'approved')
$$, '司机不能提交已批准的费用');
select se_test.throws($$update public.se_trip_expenses set status = 'approved' where id = '00000000-0000-0000-0000-0000000000e1'$$, '司机不能自己批准');
select se_test.lives($$update public.se_trip_expenses set amount_myr = 13 where id = '00000000-0000-0000-0000-0000000000e1'$$, '司机可修改待审核的费用');
select se_test.throws($$select public.se_review_expense('00000000-0000-0000-0000-0000000000e1', true)$$, '司机不能调用审核');
-- Storage：只能上传到自己的目录
select se_test.lives($$insert into storage.objects (bucket_id, name) values ('se_receipts', '00000000-0000-0000-0000-0000000000d1/toll.jpg')$$, '司机上传凭证到自己的目录');
select se_test.throws($$insert into storage.objects (bucket_id, name) values ('se_receipts', '00000000-0000-0000-0000-0000000000d2/x.jpg')$$, '司机不能上传到别人的目录');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-00000000000d');
select se_test.throws($$select public.se_review_expense('00000000-0000-0000-0000-0000000000e1', true)$$, '调度不能审核费用');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-00000000000f');
select se_test.ok((select count(*) from storage.objects where bucket_id = 'se_receipts') = 1, '财务能看到凭证');
select se_test.lives($$select public.se_review_expense('00000000-0000-0000-0000-0000000000e1', true, 'ok')$$, '财务批准费用');
select se_test.throws($$select public.se_review_expense('00000000-0000-0000-0000-0000000000e1', false)$$, '已审核的费用不能重复审核');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-0000000000d1');
select se_test.denied($$update public.se_trip_expenses set amount_myr = 99 where id = '00000000-0000-0000-0000-0000000000e1'$$,
  '司机不能修改已批准的费用');
select se_test.logout();

-- =====================================================================
-- 7. 取消、撤回派单
-- =====================================================================
select se_test.login('00000000-0000-0000-0000-00000000000d');
select se_test.lives($$select public.se_assign_order('00000000-0000-0000-0000-0000000000a3', '00000000-0000-0000-0000-0000000000d3')$$, '派单 a3 → 司机 3');
select se_test.lives($$select public.se_unassign_order('00000000-0000-0000-0000-0000000000a3', '客人改时间')$$, '撤回派单 a3');
select se_test.ok((select status = 'pending' and driver_id is null from public.se_orders where id = '00000000-0000-0000-0000-0000000000a3'),
  '撤回后回到 pending 且清空司机');
select se_test.throws($$select public.se_cancel_order('00000000-0000-0000-0000-0000000000a3', '')$$, '取消订单必须写原因');
select se_test.lives($$select public.se_cancel_order('00000000-0000-0000-0000-0000000000a3', '客人取消')$$, '调度取消订单');
select se_test.throws($$select public.se_assign_order('00000000-0000-0000-0000-0000000000a3', '00000000-0000-0000-0000-0000000000d1')$$, '已取消订单不能派单');
select se_test.throws($$select public.se_cancel_order('00000000-0000-0000-0000-0000000000a1', 'x')$$, '已完成订单不能取消');
select se_test.logout();

-- =====================================================================
-- 8. 停用账号 / 停用司机
-- =====================================================================
select se_test.login('00000000-0000-0000-0000-00000000000d');
select se_test.lives($$update public.se_drivers set status = 'suspended' where id = '00000000-0000-0000-0000-0000000000d2'$$, '调度停用司机 2');
select se_test.denied($$update public.se_profiles set is_active = false where id = '00000000-0000-0000-0000-0000000000d1'$$,
  '调度不能停用登录账号（仅管理员）');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-0000000000d2');
select se_test.ok((select count(*) from public.se_orders) = 0, '停用的司机看不到任何订单');
select se_test.throws($$select public.se_advance_order_status('00000000-0000-0000-0000-0000000000a2', 'en_route')$$, '停用的司机不能推进状态');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-00000000000a');
select se_test.lives($$update public.se_profiles set is_active = false where id = '00000000-0000-0000-0000-00000000000f'$$, '管理员停用财务账号');
select se_test.ok((select count(*) from public.se_audit_logs where table_name = 'se_orders') > 0, '管理员能看到订单审计日志');
select se_test.ok((select count(*) from public.se_audit_logs where table_name = 'se_profiles' and action = 'UPDATE') >= 1, '账号停用写入审计日志');
select se_test.logout();

select se_test.login('00000000-0000-0000-0000-00000000000f');
select se_test.ok((select count(*) from public.se_orders) = 0, '停用的财务看不到订单');
select se_test.throws($$select public.se_record_payment('00000000-0000-0000-0000-0000000000a1', 200)$$, '停用的财务不能登记收款');
select se_test.logout();

-- =====================================================================
-- 汇总
-- =====================================================================
\o
\set QUIET off
select count(*) filter (where ok) as passed, count(*) filter (where not ok) as failed from se_test.results;
do $$
declare v_failed int;
begin
  select count(*) into v_failed from se_test.results where not ok;
  if v_failed > 0 then
    raise exception '% 个断言失败', v_failed;
  end if;
end $$;
rollback;
