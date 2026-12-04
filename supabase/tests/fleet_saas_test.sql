-- 车队 SaaS（第一阶段）测试：公司入驻审核、订单台账与派车、车队、司机人事、行程台账、报表。
-- 在 order_flow_test.sql 之后、于同一个数据库里运行（先跑完前三个迁移与 order_flow_test，再应用
-- 20261206000000_fleet_saas.sql，最后跑本文件），顺便验证迁移能在已有数据上执行。
-- 全部通过时最后输出 “FLEET TESTS PASSED”。

\set P  '''11111111-1111-1111-1111-111111111111'''
\set D  '''22222222-2222-2222-2222-222222222222'''
\set A  '''44444444-4444-4444-4444-444444444444'''
\set FA '''77777777-7777-7777-7777-777777777777'''
\set FB '''88888888-8888-8888-8888-888888888888'''
\set D4 '''99999999-9999-9999-9999-999999999999'''
\set CO '''00000000-0000-0000-0000-0000000d0001'''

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
select pg_temp.check((select count(*) > 0 and bool_and(company_id is not null) from vehicles), '迁移把旧车辆归到司机所属公司');
select pg_temp.check((select bool_and(status = 'active') from companies), '已有公司迁移后为已开通');
select id as demo_vehicle from vehicles where company_id = :CO limit 1 \gset

-- =====================================================================
-- 1. 公司自助入驻
-- =====================================================================
insert into auth.users (id, email, raw_user_meta_data) values
    (:FA, 'fa@test', '{"full_name":"车队老板","role":"company","company_name_zh":"星途旅运","company_name_en":"Star Tours","company_short":"star","company_license_no":"LP-001","company_reg_no":"2020-ABC"}'),
    (:FB, 'fb@test', '{"full_name":"抢简称","role":"company","company_name_en":"Copycat","company_short":"DEMO"}');
select pg_temp.check((select role = 'admin' and company_id is not null from profiles where id = :FA), '入驻申请人成为公司管理员');
select pg_temp.check((select status = 'pending' and code = 'STAR' and plan = 'trial' and applicant_id = :FA and contact_email = 'fa@test'
                        and name_en = 'Star Tours' and business_reg_no = '2020-ABC'
                        from companies c join profiles p on p.company_id = c.id where p.id = :FA), '建立待审核公司');
select pg_temp.check((select code <> 'DEMO' and code ~ '^T[0-9A-F]{5}$' and name_zh = 'Copycat'
                        from companies c join profiles p on p.company_id = c.id where p.id = :FB), '简称被占用时自动生成');
select pg_temp.expect_error($$insert into auth.users (email, raw_user_meta_data) values ('x@test', '{"role":"company"}')$$, '入驻不填公司名称');
select company_id as star from profiles where id = :FA \gset

set role authenticated;
select pg_temp.act_as(:FA);
select pg_temp.check((select count(*) = 1 from companies), '申请人只看到自己的公司');
select pg_temp.check(not is_admin(), '申请人不是平台管理员');
select pg_temp.expect_error(format('select save_booking(null, null, %L)', '{"customer_name":"a","pickup_address":"b","vehicle_class":"comfort","city_code":"KUL"}'), '待审核公司录单');
select pg_temp.expect_error(format('select review_company_application(%L, true)', :'star'), '申请人自己审核');
select pg_temp.act_as(:P);
select pg_temp.check((select count(*) = 0 from public_companies() where code = 'STAR'), '待审核公司不对外显示');

-- 平台退回 → 修改后重新提交 → 通过并开始试用
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) = 2 from companies where status = 'pending'), '平台看到待审核申请');
select pg_temp.expect_error(format('select review_company_application(%L, false)', :'star'), '退回不写原因');
select status from review_company_application(:'star', false, '执照号不清楚');
select pg_temp.act_as(:FA);
select pg_temp.check((select status = 'rejected' and reject_reason = '执照号不清楚' from companies), '申请人看到退回原因');
select status from resubmit_company_application('星途旅运', 'Star Tours', 'LP-001-2026', '2020-ABC', '+60123000111', 'ops@star.test', 'Kuala Lumpur');
select pg_temp.act_as(:A);
select status from review_company_application(:'star', true);
select pg_temp.expect_error(format('select review_company_application(%L, true)', :'star'), '重复审核');
select pg_temp.check((select status = 'active' and plan = 'trial' and license_no = 'LP-001-2026'
                             and subscription_ends_at between now() + interval '13 days' and now() + interval '15 days'
                        from companies where id = :'star'), '通过后试用 14 天');
select pg_temp.act_as(:FA);
select pg_temp.expect_error($$select resubmit_company_application('x', 'x', null, null, null, null, null)$$, '已开通后不能再走申请');

-- 删除公司：管理员降为普通账号，绝不能变成平台管理员
select pg_temp.act_as(:A);
delete from companies where id = (select company_id from profiles where id = :FB);
reset role;
select pg_temp.check((select role = 'passenger' and company_id is null from profiles where id = :FB), '删除公司后其管理员降级');

-- =====================================================================
-- 2. 司机人事
-- =====================================================================
select join_code as star_code from companies where id = :'star' \gset
insert into auth.users (id, email, raw_user_meta_data)
values (:D4, 'd4@test', jsonb_build_object('full_name', '司机戊', 'role', 'driver', 'company_code', :'star_code'));

set role authenticated;
select pg_temp.act_as(:FA);
select pg_temp.check((select count(*) = 1 from drivers), '本公司只看到自己的司机');
select set_driver_verification(:D4, 'approved');
update drivers set employee_no = 'S-001', license_class = 'D', license_expiry = current_date + 20, psv_expiry = current_date + 200,
                   joined_on = current_date - 30, emergency_contact = '妻子 +60111' where id = :D4;
select pg_temp.act_as(:D4);
select pg_temp.check((select employee_no = 'S-001' and license_expiry = current_date + 20 from drivers where id = auth.uid()), '司机可看自己的人事档案');
select pg_temp.expect_error($$update drivers set psv_expiry = current_date + 999 where id = auth.uid()$$, '司机自改证件到期日');
select pg_temp.expect_error($$update drivers set employment_status = 'resigned' where id = auth.uid()$$, '司机自改在职状态');

-- =====================================================================
-- 3. 车辆车队
-- =====================================================================
select pg_temp.expect_error(format('insert into vehicles (company_id, plate_number, brand, model, vehicle_class) values (%L, %L, %L, %L, %L)', :'star', 'DRV 1', 'a', 'b', 'comfort'), '司机自行登记车辆');
select pg_temp.act_as(:FA);
insert into vehicles (company_id, plate_number, brand, model, vehicle_class, seats, road_tax_expiry, insurance_expiry, odometer_km)
values (:'star', ' vbc 1234 ', 'Toyota', 'Alphard', 'business_van', 7, current_date + 10, current_date + 300, 1000)
returning id as van \gset
insert into vehicles (company_id, plate_number, brand, model, vehicle_class, fleet_status)
values (:'star', 'OLD 1', 'Proton', 'Perdana', 'comfort', 'retired') returning id as old_car \gset
select pg_temp.check((select plate_number = 'VBC 1234' and is_active from vehicles where id = :'van'), '车牌规范化，可用车辆 is_active');
select pg_temp.check((select not is_active from vehicles where id = :'old_car'), '停用车辆 is_active = false');
insert into vehicles (company_id, plate_number, brand, model, vehicle_class) values (:'star', 'WXY 8888', 'Honda', 'Odyssey', 'premium');  -- 与 DEMO 的车牌相同也可以
select pg_temp.expect_error(format('insert into vehicles (company_id, plate_number, brand, model, vehicle_class) values (%L, %L, %L, %L, %L)', :CO, 'HACK 1', 'a', 'b', 'comfort'), '给其他公司加车');
select pg_temp.expect_error(format('update vehicles set driver_id = %L where id = %L', :D, :'van'), '常用司机是外公司司机');
update vehicles set driver_id = :D4 where id = :'van';
select pg_temp.check((select count(*) = 3 from vehicles), '公司只看到自己的车辆');
insert into vehicle_maintenance (company_id, vehicle_id, service_date, kind, odometer_km, cost, next_due_date)
values (:'star', :'van', current_date - 5, '保养', 990, 450, current_date + 175);
select pg_temp.expect_error(format('insert into vehicle_maintenance (company_id, vehicle_id, service_date, kind) values (%L, %L, current_date, %L)', :'star', :'demo_vehicle', 'x'), '给其他公司的车写保养记录');
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) = 1 from vehicle_maintenance), '平台管理员可查看保养记录');

-- =====================================================================
-- 4. 订单台账 + 自主调度
-- =====================================================================
select pg_temp.act_as(:FA);
select pg_temp.expect_error($$select save_booking(null, null, '{"pickup_address":"KLIA","vehicle_class":"comfort","city_code":"KUL"}')$$, '录单不填客户');
select id as b1, order_no as b1_no from save_booking(null, null, jsonb_build_object(
    'service_type', 'airport_pickup', 'customer_name', '王先生', 'customer_phone', '+8613800000000', 'pax', 5, 'luggage', 6,
    'flight_no', 'mh 361', 'pickup_address', 'KLIA T1', 'dropoff_address', 'Genting Highlands',
    'scheduled_at', (now() + interval '1 day')::text, 'vehicle_class', 'business_van', 'city_code', 'KUL',
    'agreed_price', 380, 'internal_note', '客人带婴儿座椅')) \gset
select pg_temp.check((select source = 'manual' and status = 'pending' and order_no like 'STARKUL%' and flight_no = 'MH 361'
                             and agreed_price = 380 and currency = 'MYR' and passenger_id is null and created_by = :FA
                        from orders where id = :'b1'), '录入台账订单');
select pg_temp.check((select count(*) = 1 from orders), '公司只看到本公司订单');

-- 司机看不到未指派的订单（没有抢单池）
select pg_temp.act_as(:D4);
select pg_temp.check((select count(*) = 0 from orders), '司机看不到未指派订单');
select pg_temp.expect_error(format('select accept_order(%L, %L)', :'b1', :'van'), '司机自己抢单');
select pg_temp.expect_error(format('select assign_booking(%L, %L, %L)', :'b1', :D4, :'van'), '司机给自己派单');

select pg_temp.act_as(:FA);
select pg_temp.expect_error(format('select assign_booking(%L, %L, %L)', :'b1', :D, :'van'), '派给其他公司的司机');
select pg_temp.expect_error(format('select assign_booking(%L, %L, %L)', :'b1', :D4, :'old_car'), '派停用车辆');
select status from assign_booking(:'b1', :D4, :'van');
select pg_temp.act_as(:D4);
select pg_temp.check((select count(*) = 1 and bool_and(customer_phone = '+8613800000000') from orders), '司机看到指派给自己的任务与客户电话');
select pg_temp.check((select count(*) = 1 from vehicles), '司机看到派给自己的车辆');

-- 撤回指派 → 再次派车
select pg_temp.act_as(:FA);
select status from unassign_booking(:'b1');
select pg_temp.check((select status = 'pending' and driver_id is null and vehicle_id is null from orders where id = :'b1'), '撤回指派');
select pg_temp.act_as(:D4);
select pg_temp.check((select count(*) = 0 from orders), '撤回后司机看不到');
select pg_temp.act_as(:FA);
select status from assign_booking(:'b1', :D4, :'van');
-- 修改订单内容（整单覆盖）
select status from save_booking(:'b1', null, jsonb_build_object(
    'service_type', 'airport_pickup', 'customer_name', '王先生', 'customer_phone', '+8613800000000', 'pax', 6, 'luggage', 6,
    'flight_no', 'MH361', 'pickup_address', 'KLIA T1', 'dropoff_address', 'Genting Highlands',
    'vehicle_class', 'business_van', 'city_code', 'KUL', 'agreed_price', 400));
select pg_temp.check((select pax = 6 and agreed_price = 400 and status = 'assigned' and internal_note is null from orders where id = :'b1'), '修改订单');
select pg_temp.expect_error(format('select save_booking(%L, null, %L)', :'b1', '{"customer_name":"a","pickup_address":"b","vehicle_class":"comfort","city_code":"SIN"}'), '已指派后换城市');

-- =====================================================================
-- 5. 行程推进 + 行程台账
-- =====================================================================
select pg_temp.act_as(:D4);
select pg_temp.expect_error(format('select save_trip_record(%L, %L)', :'b1', '{"odometer_start":1200,"odometer_end":1100}'), '结束里程小于开始里程');
select advance_order_status(:'b1', 'driver_arriving');
select pg_temp.act_as(:FA);
select pg_temp.expect_error(format('select unassign_booking(%L)', :'b1'), '司机出发后撤回');
select pg_temp.expect_error(format('select assign_booking(%L, %L, %L)', :'b1', :D4, :'van'), '司机出发后改派');
select pg_temp.act_as(:D4);
select advance_order_status(:'b1', 'driver_arrived');
select advance_order_status(:'b1', 'in_progress');
select save_trip_record(:'b1', '{"odometer_start":1000,"odometer_end":1150,"toll_fee":12.5,"parking_fee":5,"trip_note":"客人迟到 20 分钟"}');
select pg_temp.expect_error(format('select set_booking_payment(%L, %L)', :'b1', 'paid'), '司机改收款状态');
select advance_order_status(:'b1', 'completed');
select pg_temp.check((select status = 'completed' and final_fare = 400 and actual_start_at is not null and actual_end_at is not null
                        from orders where id = :'b1'), '完成后按约定价格入账，记录实际时间');
select pg_temp.act_as(:FA);
select pg_temp.check((select odometer_km = 1150 from vehicles where id = :'van'), '行程里程同步到车辆');
select payment_status from set_booking_payment(:'b1', 'paid', null, '银行转账');
select pg_temp.check((select paid_amount = 400 and payment_method = '银行转账' from orders where id = :'b1'), '标记已收款默认金额为订单价格');

-- 第二单：管理员代司机补录完成；第三单取消
select id as b2 from save_booking(null, null, '{"service_type":"charter","customer_name":"ABC Travel","pickup_address":"KL Sentral","vehicle_class":"business_van","city_code":"KUL","charter_hours":8,"agreed_price":600}') \gset
select assign_booking(:'b2', :D4, :'van');
select advance_order_status(:'b2', 'driver_arriving');
select advance_order_status(:'b2', 'driver_arrived');
select advance_order_status(:'b2', 'in_progress');
select advance_order_status(:'b2', 'completed');
select set_booking_payment(:'b2', 'partial', 200);
select id as b3 from save_booking(null, null, '{"service_type":"cross_border","customer_name":"李小姐","pickup_address":"JB CIQ","dropoff_address":"Changi","vehicle_class":"business_van","city_code":"SIN","cross_border":true,"agreed_price":250}') \gset
select cancel_order(:'b3', '客人改期');
select pg_temp.check((select cross_border and currency = 'SGD' from orders where id = :'b3'), '跨境单按城市币种');

-- 平台管理员可代某公司录单
select pg_temp.act_as(:A);
select pg_temp.expect_error($$select save_booking(null, null, '{"customer_name":"a","pickup_address":"b","vehicle_class":"comfort","city_code":"KUL"}')$$, '平台录单不指定公司');
select pg_temp.check((select company_id = :'star' from save_booking(null, :'star', '{"customer_name":"平台代录","pickup_address":"b","vehicle_class":"comfort","city_code":"KUL"}')), '平台管理员代公司录单');

-- 离职司机不能再派
select pg_temp.act_as(:FA);
select id as b4 from orders where customer_name = '平台代录' \gset
update drivers set employment_status = 'resigned' where id = :D4;
select pg_temp.expect_error(format('select assign_booking(%L, %L, %L)', :'b4', :D4, :'van'), '派给离职司机');

-- =====================================================================
-- 6. 营运报表
-- =====================================================================
create temp table r as select * from company_report(:'star', now() - interval '7 days', now() + interval '7 days');
select pg_temp.check((select bookings = 3 and completed = 2 and cancelled = 0 and revenue = 1000 and collected = 600
                             and expenses = 17.5 and distance_km = 150
                        from r where dimension = 'total' and currency = 'MYR'), '报表总计（MYR）');
select pg_temp.check((select bookings = 1 and cancelled = 1 and revenue = 0 from r where dimension = 'total' and currency = 'SGD'), '报表总计按币种分开');
select pg_temp.check((select completed = 2 and label = '司机戊' and revenue = 1000 from r where dimension = 'driver'), '按司机汇总');
select pg_temp.check((select completed = 2 and label = 'VBC 1234' from r where dimension = 'vehicle'), '按车辆汇总');
select pg_temp.check((select count(*) = 4 from r where dimension = 'service'), '按服务类型汇总');
select pg_temp.act_as(:D4);
select pg_temp.expect_error(format('select company_report(%L, now() - interval %L, now())', :'star', '1 day'), '司机看报表');
select pg_temp.act_as(:P);
select pg_temp.expect_error(format('select company_report(%L, now() - interval %L, now())', :'star', '1 day'), '外人看报表');
select pg_temp.check((select count(*) = 0 from orders where company_id = :'star'), '外人看不到台账');

-- =====================================================================
-- 7. 平台删除公司：订单、车辆、保养记录一并删除，管理员降级，司机保留账号
-- =====================================================================
select pg_temp.act_as(:A);
delete from companies where id = :'star';
reset role;
select pg_temp.check((select count(*) = 0 from orders where company_id = :'star')
                     and (select count(*) = 0 from vehicles where company_id = :'star')
                     and (select count(*) = 0 from vehicle_maintenance), '删除公司清除其数据');
select pg_temp.check((select role = 'passenger' and company_id is null from profiles where id = :FA), '删除公司后管理员降级');
select pg_temp.check((select role = 'driver' and company_id is null from profiles where id = :D4), '司机账号保留、脱离公司');

select 'FLEET TESTS PASSED' as result;
