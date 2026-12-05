-- 司机排班与费用报销测试（在 addon_scope_test.sql 之后运行，先应用 20261213000000_schedule_expenses.sql）。
-- 全部通过时最后输出 “SCHEDULE EXPENSES TESTS PASSED”。

\set SO '''0d000000-0000-0000-0000-0000000000d1'''
\set SD1 '''0d000000-0000-0000-0000-0000000000d2'''
\set SD2 '''0d000000-0000-0000-0000-0000000000d3'''
\set XO '''0d000000-0000-0000-0000-0000000000d4'''
\set XD '''0d000000-0000-0000-0000-0000000000d5'''
\set A  '''44444444-4444-4444-4444-444444444444'''

create or replace function pg_temp.expect_error(sql text, label text) returns void language plpgsql as $$
begin
    execute sql;
    raise exception 'EXPECTED FAILURE BUT SUCCEEDED: %', label;
exception
    when raise_exception then
        if sqlerrm like 'EXPECTED FAILURE%' then raise; end if;
    when others then null;
end $$;
create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;
create or replace function pg_temp.act_as(uid text) returns void language sql as $$
    select set_config('request.jwt.claim.sub', uid, false);
$$;

reset role;
select pg_temp.act_as('');

-- 公司 S（Business，含排班与费用模块）+ 两名司机；公司 X 用来测试跨公司隔离
insert into auth.users (id, email, raw_user_meta_data) values
    (:SO, 'so@test', '{"full_name":"Sched Owner","role":"company","phone":"+60123460001"}'),
    (:XO, 'xo@test', '{"full_name":"Other Owner","role":"company","phone":"+60123460002"}');
select company_id as sc from profiles where id = :SO \gset
select company_id as xc from profiles where id = :XO \gset
update companies set status = 'active', tier = 'business', subscription_ends_at = now() + interval '30 days',
                     verification_grace_until = now() + interval '30 days' where id in (:'sc', :'xc');
select join_code as sjc from companies where id = :'sc' \gset
select join_code as xjc from companies where id = :'xc' \gset
insert into auth.users (id, email, raw_user_meta_data) values
    (:SD1, 'sd1@test', jsonb_build_object('full_name', 'Shift One', 'role', 'driver', 'company_code', :'sjc')),
    (:SD2, 'sd2@test', jsonb_build_object('full_name', 'Shift Two', 'role', 'driver', 'company_code', :'sjc')),
    (:XD,  'xd@test',  jsonb_build_object('full_name', 'Other Driver', 'role', 'driver', 'company_code', :'xjc'));
insert into vehicles (company_id, plate_number, brand, model, vehicle_class)
values (:'sc', 'SCH 1', 'TOYOTA', 'VELLFIRE', 'business_van'), (:'xc', 'OTH 1', 'TOYOTA', 'HIACE', 'business_van');
select id as sv from vehicles where plate_number = 'SCH 1' \gset
select id as xv from vehicles where plate_number = 'OTH 1' \gset

-- ---------------------------------------------------------------------
-- 排班
-- ---------------------------------------------------------------------
set role authenticated;
select pg_temp.act_as(:SO);
insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time, vehicle_id)
values (:'sc', :SD1, date '2027-01-04', '08:00', '17:00', :'sv') returning id as sh1 \gset
select pg_temp.expect_error(format($f$insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time)
    values (%L, %L, '2027-01-04', '16:00', '20:00')$f$, :'sc', :SD1), '同一司机班次不能重叠');
insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time)
values (:'sc', :SD1, date '2027-01-04', '17:00', '23:00');
select pg_temp.check(true, '首尾相接的班次可以');
-- 跨午夜：22:00–06:00 与次日 05:00 开始的班次重叠
insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time)
values (:'sc', :SD2, date '2027-01-05', '22:00', '06:00');
select pg_temp.expect_error(format($f$insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time)
    values (%L, %L, '2027-01-06', '05:00', '09:00')$f$, :'sc', :SD2), '跨午夜班次与次日早班重叠');
select pg_temp.expect_error(format($f$insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time)
    values (%L, %L, '2027-01-07', '08:00', '17:00')$f$, :'sc', :XD), '不能给其他公司的司机排班');
select pg_temp.expect_error(format($f$insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time, vehicle_id)
    values (%L, %L, '2027-01-07', '08:00', '17:00', %L)$f$, :'sc', :SD2, :'xv'), '不能安排其他公司的车辆');
select pg_temp.expect_error(format($f$insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time)
    values (%L, %L, '2027-01-07', '08:00', '17:00')$f$, :'xc', :XD), '不能替其他公司排班');

-- 复制到下一周：3 条全部复制；再复制一次全部因重叠跳过
select pg_temp.check(copy_week_shifts(date '2027-01-04', date '2027-01-11') = 3, '复制整周排班');
select pg_temp.check(copy_week_shifts(date '2027-01-04', date '2027-01-11') = 0, '重复复制时跳过已有班次');

-- 司机只看到自己的班次，不能改
select pg_temp.act_as(:SD1);
select pg_temp.check((select count(*) = 4 from driver_shifts), '司机一看到自己的 4 个班次');
select pg_temp.check((select count(*) >= 3 from notifications where kind = 'shift_assigned'), '排班通知司机');
update driver_shifts set end_time = '18:00' where id = :'sh1';
select pg_temp.check((select end_time = '17:00' from driver_shifts where id = :'sh1'), '司机不能改班次');
select pg_temp.expect_error(format($f$insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time)
    values (%L, %L, '2027-02-01', '08:00', '17:00')$f$, :'sc', :SD1), '司机不能自己排班');
select pg_temp.expect_error($f$select copy_week_shifts('2027-01-04', '2027-01-18')$f$, '司机不能复制排班');

select pg_temp.act_as(:XO);
select pg_temp.check((select count(*) = 0 from driver_shifts), '其他公司看不到排班');

select pg_temp.act_as(:SO);
update driver_shifts set start_time = '09:00' where id = :'sh1';
delete from driver_shifts where shift_date >= date '2027-01-11';
select pg_temp.act_as(:SD1);
select pg_temp.check((select count(*) = 1 from notifications where kind = 'shift_changed'), '改班通知司机');
select pg_temp.check((select count(*) = 2 from notifications where kind = 'shift_cancelled'), '取消班次通知司机');

-- 平台管理员不看排班
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) = 0 from driver_shifts), '平台管理员看不到排班');

-- 入门版没有排班模块
reset role;
select pg_temp.act_as('');
update companies set tier = 'starter' where id = :'xc';
set role authenticated;
select pg_temp.act_as(:XO);
select pg_temp.expect_error(format($f$insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time)
    values (%L, %L, '2027-01-07', '08:00', '17:00')$f$, :'xc', :XD), '入门版不能排班');

-- ---------------------------------------------------------------------
-- 费用与报销
-- ---------------------------------------------------------------------
select pg_temp.act_as(:SO);
insert into company_expenses (company_id, category, amount, expense_date, vehicle_id, description)
values (:'sc', 'insurance', 2400, date '2027-01-02', :'sv', '车险') returning id as e1, status as e1s \gset
select pg_temp.check(:'e1s' = 'approved', '公司直接记录的成本即为已批准');
select pg_temp.expect_error(format($f$insert into company_expenses (company_id, category, amount) values (%L, 'fuel', -5)$f$, :'sc'),
                            '金额必须大于 0');
select pg_temp.expect_error(format($f$insert into company_expenses (company_id, category, amount, vehicle_id) values (%L, 'fuel', 5, %L)$f$, :'sc', :'xv'),
                            '不能关联其他公司的车辆');

-- 司机提交报销：公司、类型、状态由数据库决定（即使伪造 approved 也会变成 pending）
select pg_temp.act_as(:SD1);
insert into company_expenses (company_id, kind, category, amount, status, description)
values (:'xc', 'cost', 'fuel', 120.50, 'approved', '加油') returning id as c1 \gset
select pg_temp.check((select company_id = :'sc' and kind = 'claim' and status = 'pending' and driver_id = :SD1
                        from company_expenses where id = :'c1'), '司机报销强制为本公司待审核');
select pg_temp.check((select count(*) = 1 from company_expenses), '司机只看到自己的报销');
update company_expenses set status = 'approved' where id = :'c1';
select pg_temp.check((select status = 'pending' from company_expenses where id = :'c1'), '司机不能自己批准');
select pg_temp.expect_error(format($f$select review_expense(%L, 'approved')$f$, :'c1'), '司机不能审核');
insert into company_expenses (category, amount, description) values ('parking', 8, '停车') returning id as c2 \gset
delete from company_expenses where id = :'c2';
select pg_temp.check((select count(*) = 1 from company_expenses), '司机可撤回待审核的报销');

select pg_temp.act_as(:SO);
select pg_temp.check((select count(*) = 2 from notifications where kind = 'expense_submitted'), '每次提交报销都通知公司后台');
select pg_temp.expect_error(format($f$select review_expense(%L, 'paid')$f$, :'c1'), '未批准不能直接标记已付款');
select pg_temp.expect_error(format($f$select review_expense(%L, 'rejected')$f$, :'c1'), '驳回必须填写原因');
select review_expense(:'c1', 'approved');
select review_expense(:'c1', 'paid', '已转账');
select pg_temp.check((select status = 'paid' and reviewed_by = :SO and reviewed_at is not null from company_expenses where id = :'c1'),
                     '报销批准并付款');

-- 汇总：保险 2400（2027-01）+ 燃油 120.50（今天提交）
select pg_temp.check((select total = 120.50 from expense_summary(current_date - 1, current_date + 1) where category = 'fuel'),
                     '已付款的报销计入成本');
select pg_temp.check((select total = 2400 from expense_summary(date '2027-01-01', date '2027-01-31') where category = 'insurance'),
                     '汇总按类别');

select pg_temp.act_as(:SD1);
select pg_temp.check((select count(*) = 2 from notifications where kind = 'expense_reviewed'), '批准、付款各通知司机一次');
delete from company_expenses where id = :'c1';
select pg_temp.check((select count(*) = 1 from company_expenses where id = :'c1'), '已处理的报销司机不能删除');
select pg_temp.check((select count(*) = 0 from expense_summary(date '2027-01-01', date '2027-01-31')), '司机看不到公司成本汇总');

select pg_temp.act_as(:XO);
select pg_temp.check((select count(*) = 0 from company_expenses), '其他公司看不到费用');
select pg_temp.expect_error(format($f$insert into company_expenses (company_id, category, amount) values (%L, 'fuel', 5)$f$, :'xc'),
                            '入门版没有费用模块');
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) = 0 from company_expenses), '平台管理员看不到公司费用');

reset role;
select pg_temp.act_as('');
select 'SCHEDULE EXPENSES TESTS PASSED';
