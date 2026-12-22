-- 第三、四阶段测试（在 schedule_expenses_test.sql 之后运行，先应用 20261214000000_advanced_modules.sql）。
-- 全部通过时最后输出 “ADVANCED MODULES TESTS PASSED”。

\set EO '''af000000-0000-0000-0000-0000000000f1'''
\set EM '''af000000-0000-0000-0000-0000000000f2'''
\set ED1 '''af000000-0000-0000-0000-0000000000f3'''
\set ED2 '''af000000-0000-0000-0000-0000000000f4'''
\set BO '''af000000-0000-0000-0000-0000000000f5'''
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

-- 公司 E（Enterprise，全部模块）+ 管理者 + 两名司机；公司 B（Business）用来测试套餐限制
insert into auth.users (id, email, raw_user_meta_data) values
    (:EO, 'eo@test', '{"full_name":"Ent Owner","role":"company","phone":"+60123470001"}'),
    (:BO, 'bo@test', '{"full_name":"Biz Owner","role":"company","phone":"+60123470002"}');
select company_id as ec from profiles where id = :EO \gset
select company_id as bc from profiles where id = :BO \gset
update companies set status = 'active', tier = 'enterprise', subscription_ends_at = now() + interval '30 days',
                     verification_grace_until = now() + interval '30 days' where id = :'ec';
update companies set status = 'active', tier = 'business', subscription_ends_at = now() + interval '30 days',
                     verification_grace_until = now() + interval '30 days' where id = :'bc';
select join_code as ejc from companies where id = :'ec' \gset
insert into auth.users (id, email, raw_user_meta_data) values
    (:ED1, 'ed1@test', jsonb_build_object('full_name', 'North Driver', 'role', 'driver', 'company_code', :'ejc')),
    (:ED2, 'ed2@test', jsonb_build_object('full_name', 'South Driver', 'role', 'driver', 'company_code', :'ejc'));
update drivers set verification_status = 'approved' where id in (:ED1, :ED2);
select pg_temp.act_as(:EO);
select code as einv from create_manager_invite() \gset
select pg_temp.act_as('');
insert into auth.users (id, email, raw_user_meta_data)
values (:EM, 'em@test', jsonb_build_object('full_name', 'Ent Manager', 'role', 'manager', 'invite_code', :'einv'));

-- ---------------------------------------------------------------------
-- 部门与分行
-- ---------------------------------------------------------------------
set role authenticated;
select pg_temp.act_as(:EO);
insert into branches (company_id, name, city_code) values (:'ec', '北区', 'KUL') returning id as bn \gset
insert into branches (company_id, name, city_code) values (:'ec', '南区', 'KUL') returning id as bs \gset
insert into departments (company_id, name) values (:'ec', '机场组') returning id as dep \gset
insert into vehicles (company_id, plate_number, brand, model, vehicle_class, branch_id, department_id)
values (:'ec', 'NTH 1', 'TOYOTA', 'ALPHARD', 'business_van', :'bn', :'dep') returning id as vn \gset
insert into vehicles (company_id, plate_number, brand, model, vehicle_class, branch_id)
values (:'ec', 'STH 1', 'TOYOTA', 'HIACE', 'business_van', :'bs') returning id as vs \gset
update drivers set branch_id = :'bn', department_id = :'dep' where id = :ED1;
update drivers set branch_id = :'bs' where id = :ED2;
select pg_temp.check((select count(*) = 2 from drivers where branch_id is not null), '老板为司机设置分行');

select pg_temp.act_as(:BO);
select pg_temp.expect_error(format($f$insert into branches (company_id, name) values (%L, 'X')$f$, :'bc'), 'Business 版不能建分行');
select pg_temp.expect_error(format($f$insert into departments (company_id, name) values (%L, 'X')$f$, :'bc'), 'Business 版不能建部门');
select pg_temp.check((select count(*) = 0 from branches), '其他公司看不到分行');
select pg_temp.expect_error(format($f$insert into vehicles (company_id, plate_number, brand, model, vehicle_class, branch_id)
    values (%L, 'BIZ 9', 'TOYOTA', 'HIACE', 'business_van', %L)$f$, :'bc', :'bn'), '不能引用其他公司的分行');

select pg_temp.act_as(:EM);
select pg_temp.expect_error(format($f$insert into branches (company_id, name) values (%L, '东区')$f$, :'ec'), '管理者不能建分行');
select pg_temp.check((select count(*) = 2 from branches), '管理者可看分行');

select pg_temp.act_as(:ED1);
select pg_temp.expect_error(format($f$update drivers set branch_id = %L where id = %L$f$, :'bs', :ED1), '司机不能改自己的分行');

-- ---------------------------------------------------------------------
-- 管理者权限
-- ---------------------------------------------------------------------
select pg_temp.act_as(:EM);
select pg_temp.expect_error(format($f$select set_manager_access(%L, array['bookings'])$f$, :EM), '管理者不能设置权限');

select pg_temp.act_as(:EO);
select pg_temp.expect_error(format($f$select set_manager_access(%L, array['hack'])$f$, :EM), '无效权限项');
select pg_temp.expect_error(format($f$select set_manager_access(%L, array['bookings'])$f$, :ED1), '只能设置管理者');
select set_manager_access(:EM, array['bookings', 'reports'], :'bn');
select pg_temp.check((select permissions = '{bookings,reports}' and branch_id = :'bn' from manager_access where user_id = :EM), '保存权限');

select pg_temp.act_as(:EM);
select pg_temp.check((select count(*) = 1 from manager_access), '管理者看到自己的权限');
-- 只看到本分行的司机与车辆
select pg_temp.check((select array_agg(plate_number) = '{NTH 1}' from vehicles), '受限管理者只看到本分行车辆');
select pg_temp.check((select count(*) = 1 from drivers where id in (:ED1, :ED2)), '受限管理者只看到本分行司机');
-- 新订单自动归到本分行
select id as o1 from save_booking(null, null, '{"customer_name":"Acme","pickup_address":"KLIA","vehicle_class":"business_van","city_code":"KUL","agreed_price":"200"}') \gset
select pg_temp.check((select branch_id = :'bn' from orders where id = :'o1'), '受限管理者的订单自动归到其分行');
select pg_temp.expect_error(format('select set_booking_branch(%L, %L)', :'o1', :'bs'), '不能把订单移到其他分行');
-- 没有派车、车队、财务权限
select pg_temp.expect_error(format('select assign_booking(%L, %L, %L)', :'o1', :ED1, :'vn'), '没有派车权限');
select pg_temp.expect_error(format($f$update vehicles set color = 'red' where id = %L$f$, :'vn'), '没有车队权限（无报错则检查结果）');
select pg_temp.check((select color is null from vehicles where id = :'vn'), '没有车队权限不能改车辆');
select pg_temp.expect_error(format($f$select set_booking_payment(%L, 'paid')$f$, :'o1'), '没有财务权限');

select pg_temp.act_as(:EO);
select set_manager_access(:EM, array['bookings', 'dispatch', 'reports'], :'bn');
select pg_temp.act_as(:EM);
select pg_temp.expect_error(format('select assign_booking(%L, %L, %L)', :'o1', :ED2, :'vs'), '不能派其他分行的司机');
select pg_temp.check((select status = 'assigned' from assign_booking(:'o1', :ED1, :'vn')), '有派车权限可派本分行司机');

-- 老板看到全部；南区订单受限管理者看不到
select pg_temp.act_as(:EO);
select id as o2 from save_booking(null, null, '{"customer_name":"Beta","pickup_address":"KL Sentral","vehicle_class":"business_van","city_code":"KUL","agreed_price":"80"}') \gset
select set_booking_branch(:'o2', :'bs');
select pg_temp.check((select count(*) = 2 from orders where company_id = :'ec'), '老板看到全部订单');
select pg_temp.act_as(:EM);
select pg_temp.check((select count(*) = 1 from orders where company_id = :'ec'), '受限管理者只看到本分行订单');
select pg_temp.check((select bookings = 1 from company_report(:'ec', now() - interval '1 day', now() + interval '1 day') where dimension = 'total'),
                     '基础报表也按分行限制');

-- 清除限制后恢复全部
select pg_temp.act_as(:EO);
select set_manager_access(:EM, null, null);
select pg_temp.check((select count(*) = 0 from manager_access), '清除限制');
select pg_temp.act_as(:EM);
select pg_temp.check((select count(*) = 2 from orders where company_id = :'ec'), '清除后管理者看到全部订单');

-- Business 版不能设置进阶权限与分行范围
reset role;
select pg_temp.act_as('');
set role authenticated;
select pg_temp.act_as(:BO);
select pg_temp.expect_error(format($f$select set_manager_access(%L, array['bookings'])$f$, :EM), '不能设置其他公司的管理者');

-- ---------------------------------------------------------------------
-- 报表与财务
-- ---------------------------------------------------------------------
reset role;
select pg_temp.act_as('');
-- 两张订单都完成：o1 200（未收）、o2 80（已收 30）；o1 记录行程成本 20
set session_replication_role = replica;  -- 测试数据：跳过状态机触发器直接写入完成的订单
update orders set status = 'completed', completed_at = now(), final_fare = agreed_price, toll_fee = 20,
                  odometer_start = 100, odometer_end = 160 where id = :'o1';
update orders set status = 'completed', completed_at = now() - interval '45 days', scheduled_at = now() - interval '45 days',
                  final_fare = agreed_price, payment_status = 'partial', paid_amount = 30,
                  driver_id = :ED2, vehicle_id = :'vs' where id = :'o2';
set session_replication_role = origin;
insert into company_expenses (company_id, category, amount, expense_date, vehicle_id) values (:'ec', 'fuel', 50, current_date, :'vn');
set role authenticated;

select pg_temp.act_as(:EO);
select pg_temp.check((select sum(revenue) = 200 and sum(trip_cost) = 20 and sum(expenses) = 50
                        from report_trend(current_date - 7, current_date + 1, 'day', 'Asia/Kuala_Lumpur')), '趋势报表');
select pg_temp.check((select sum(bookings) = 2 from report_trend(current_date - 60, current_date + 1, 'month', 'Asia/Kuala_Lumpur')), '按月趋势');
select pg_temp.expect_error($$select * from report_trend(current_date, current_date, 'year')$$, '无效周期');
select pg_temp.expect_error($$select * from report_trend(current_date - 500, current_date, 'day')$$, '范围过长');
select pg_temp.check((select count(*) = 2 from report_pivot(current_date - 60, current_date + 1, 'branch', 'none')), '按分行');
select pg_temp.check((select row_label = '机场组' from report_pivot(current_date - 60, current_date + 1, 'department', 'service') where row_key <> ''),
                     '按部门 × 服务类型');
select pg_temp.check((select sum(bookings) = 2 from report_pivot(current_date - 60, current_date + 1, 'customer', 'month')), '按客户 × 月份');
select pg_temp.expect_error($$select * from report_pivot(current_date, current_date, 'drop table', 'none')$$, '无效维度');

select pg_temp.check((select outstanding = 200 and d0_30 = 200 from receivables_aging() where customer_key = 'acme'), '应收账龄 0–30 天');
select pg_temp.check((select outstanding = 50 and d31_60 = 50 from receivables_aging() where customer_key = 'beta'), '应收账龄 31–60 天');
select pg_temp.check((select profit = 130 and distance_km = 60 from vehicle_profit(current_date - 7, current_date + 1) where plate_number = 'NTH 1'),
                     '单车利润 = 200 − 20 − 50');
select pg_temp.check(record_payments(array[:'o1', :'o2']::uuid[], 'bank', '十二月对账') = 2, '批量对账');
select pg_temp.check((select count(*) = 0 from receivables_aging()), '对账后没有应收');
select pg_temp.check((select paid_amount = 80 and payment_method = 'bank' from orders where id = :'o2'), '对账收清余额');

-- 受限权限：没有财务权限不能看账龄
select set_manager_access(:EM, array['reports'], null);
select pg_temp.act_as(:EM);
select pg_temp.expect_error($$select * from receivables_aging()$$, '没有财务权限不能看账龄');
select pg_temp.check((select count(*) >= 1 from report_trend(current_date - 7, current_date + 1, 'day')), '有报表权限可看趋势');
select pg_temp.act_as(:EO);
select set_manager_access(:EM, null, null);

-- Business 版：有进阶报表，没有多维报表与进阶财务
select pg_temp.act_as(:BO);
select pg_temp.check((select count(*) = 0 from report_trend(current_date - 7, current_date + 1, 'day')), 'Business 版可看趋势');
select pg_temp.expect_error($$select * from report_pivot(current_date - 7, current_date + 1, 'driver', 'none')$$, 'Business 版没有多维报表');
select pg_temp.expect_error($$select * from receivables_aging()$$, 'Business 版没有进阶财务');
select pg_temp.expect_error($$select * from create_api_key('x')$$, 'Business 版没有 API');

-- ---------------------------------------------------------------------
-- 开放 API
-- ---------------------------------------------------------------------
select pg_temp.act_as(:EM);
select pg_temp.expect_error($$select * from create_api_key('mgr')$$, '管理者不能生成密钥');
select pg_temp.act_as(:EO);
select id as k1, api_key as k1_plain from create_api_key('ERP 读', false) \gset
select id as k2, api_key as k2_plain from create_api_key('ERP 写', true) \gset
select pg_temp.check((select count(*) = 2 and bool_and(key_hash <> :'k1_plain' and key_hash <> :'k2_plain') from company_api_keys),
                     '只保存密钥摘要');
select pg_temp.expect_error(format('select api_bookings(%L, null, null)', :'k1_plain'), '客户端不能直接调用 API 函数');

reset role;
set role service_role;
select pg_temp.act_as('');
select pg_temp.check(jsonb_array_length(api_bookings(:'k1_plain', now() - interval '60 days', now() + interval '1 day')) = 2, 'API 读取订单');
select pg_temp.check(jsonb_array_length(api_drivers(:'k1_plain')) = 2, 'API 读取司机');
select pg_temp.check(jsonb_array_length(api_vehicles(:'k1_plain')) = 2, 'API 读取车辆');
select pg_temp.check((select count(*) > 0 from jsonb_array_elements(api_report(:'k1_plain', now() - interval '60 days', now() + interval '1 day'))),
                     'API 读取报表');
select pg_temp.expect_error(format($f$select api_create_booking(%L, '{"customer_name":"API","pickup_address":"KLIA","vehicle_class":"business_van","city_code":"KUL"}')$f$, :'k1_plain'),
                            '只读密钥不能新建订单');
select pg_temp.check((api_create_booking(:'k2_plain', jsonb_build_object('customer_name', 'API Co', 'pickup_address', 'KLIA',
                        'vehicle_class', 'business_van', 'city_code', 'KUL', 'branch_id', :'bs')) ->> 'status') = 'pending', 'API 新建订单');
select pg_temp.check((select branch_id = :'bs' and created_by = :EO from orders where customer_name = 'API Co'), 'API 订单归属分行与老板');
select pg_temp.expect_error($$select api_bookings('tpk_wrong', null, null)$$, '错误密钥');
select pg_temp.check((select last_used_at is not null from company_api_keys where id = :'k1'), '记录最近使用时间');

reset role;
set role authenticated;
select pg_temp.act_as(:EO);
select revoke_api_key(:'k1');
reset role;
set role service_role;
select pg_temp.expect_error(format('select api_drivers(%L)', :'k1_plain'), '停用后的密钥不能用');
-- 限流：每分钟 120 次
reset role;
update company_api_usage set calls = 120 where key_id = :'k2';
set role service_role;
select pg_temp.expect_error(format('select api_drivers(%L)', :'k2_plain'), '超过每分钟限额');

-- 平台管理员不能管理公司密钥
reset role;
set role authenticated;
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) = 0 from company_api_keys), '平台管理员看不到 API 密钥');

reset role;
select pg_temp.act_as('');
select 'ADVANCED MODULES TESTS PASSED';
