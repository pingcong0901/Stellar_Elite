-- 订单全流程 + 权限的端到端测试。
-- 用法（在空的 Postgres 上）：
--   psql -v ON_ERROR_STOP=1 -f supabase/tests/supabase_stub.sql \
--        -f supabase/migrations/20261201000000_init_schema.sql \
--        -f supabase/migrations/20261203000000_cities_currency_i18n.sql \
--        -f supabase/tests/order_flow_test.sql
-- 全部通过时最后输出 “ALL TESTS PASSED”。

\set P  '''11111111-1111-1111-1111-111111111111'''
\set D  '''22222222-2222-2222-2222-222222222222'''
\set D2 '''33333333-3333-3333-3333-333333333333'''
\set A  '''44444444-4444-4444-4444-444444444444'''

-- 断言某段 SQL 一定失败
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

-- 以某个用户身份执行（模拟 PostgREST：authenticated 角色 + JWT sub）
create or replace function pg_temp.act_as(uid text) returns void language sql as $$
    select set_config('request.jwt.claim.sub', uid, false);
$$;

-- ---------- 准备账号（以 service_role/后台身份） ----------
insert into auth.users (id, email, raw_user_meta_data) values
    (:P,  'p@test',  '{"full_name":"乘客甲","role":"passenger","phone":"+60123456789","language":"en"}'),
    (:D,  'd@test',  '{"full_name":"司机乙","role":"driver","phone":"0123456789"}'),
    (:D2, 'd2@test', '{"full_name":"司机丙","role":"driver"}'),
    (:A,  'a@test',  '{"full_name":"想当管理员","role":"admin"}');

do $$ begin
    assert (select role from profiles where id = '44444444-4444-4444-4444-444444444444') = 'passenger',
        '注册时请求 admin 必须被降级为 passenger';
    assert (select count(*) from drivers) = 2, '司机注册应自动建 drivers 记录';
    assert (select phone = '+60123456789' and preferred_language = 'en' from profiles where id = '11111111-1111-1111-1111-111111111111'),
        '注册时保存国际手机号与语言';
    assert (select phone is null from profiles where id = '22222222-2222-2222-2222-222222222222'),
        '非 E.164 格式的手机号不保存，且不影响注册';
end $$;
update profiles set role = 'admin' where id = :A;   -- 后台（auth.uid() 为空）授予管理员

set role authenticated;

-- ---------- 乘客下单 ----------
select pg_temp.act_as(:P);
select pg_temp.expect_error($$update profiles set role = 'admin' where id = auth.uid()$$, '乘客自提管理员');
select pg_temp.expect_error($$insert into orders (order_no, passenger_id, vehicle_class, pickup_address, pickup_lat, pickup_lng, dropoff_address, dropoff_lat, dropoff_lng) values ('X', auth.uid(), 'premium', 'a', 0, 0, 'b', 0, 0)$$, '乘客直接插入订单');
select pg_temp.expect_error($$update profiles set phone = '12345' where id = auth.uid()$$, '保存非国际格式手机号');
update profiles set preferred_currency = 'CNY' where id = auth.uid();
select pg_temp.expect_error($$select create_order('XXX', 'premium', 'a', 3, 101, 'b', 3.1, 101.1)$$, '未开通城市下单');
update fare_rules set base_fare = 0;   -- RLS 下不会命中任何行
select pg_temp.check((select min(base_fare) > 0 from fare_rules), '乘客无法改价格表');
select id as order_id from create_order('KUL', 'premium', 'KLIA 吉隆坡国际机场', 2.7456, 101.7099, 'KLCC 双子塔', 3.1579, 101.7123) \gset
select pg_temp.check((select status = 'pending' and currency = 'MYR' and city_code = 'KUL' and order_no like 'SEKUL%'
                             and estimated_distance_km between 45 and 47 and estimated_fare between 150 and 170
                        from orders where id = :'order_id'), '吉隆坡订单以 MYR 计价，按价格表估价');
select pg_temp.check((select count(*) = 2 from cities) and (select count(*) = 4 from exchange_rates), '乘客可读城市与汇率');
select pg_temp.expect_error($$select create_order('KUL', 'premium', 'a', 3, 101, 'b', 3.1, 101.1)$$, '有进行中订单时重复下单');
select pg_temp.expect_error($$update orders set status = 'completed'$$, '乘客直接改订单');

-- ---------- 司机未审核 ----------
select pg_temp.act_as(:D);
select pg_temp.expect_error($$update drivers set online_status = 'online' where id = auth.uid()$$, '未审核司机上线');
select pg_temp.expect_error($$update drivers set verification_status = 'approved' where id = auth.uid()$$, '司机自审');
select pg_temp.expect_error($$select set_driver_verification(auth.uid(), 'approved')$$, '司机调用审核 RPC');
do $$ begin assert (select count(*) from orders) = 0, '未上线司机看不到抢单池'; end $$;

-- ---------- 管理员审核 ----------
select pg_temp.act_as(:A);
select set_driver_verification(:D, 'approved');
select set_driver_verification(:D2, 'approved');
do $$ begin assert (select count(*) from orders) = 1, '管理员可见全部订单'; end $$;

-- ---------- 司机登记车辆、上线、抢单 ----------
select pg_temp.act_as(:D);
insert into vehicles (driver_id, plate_number, brand, model, vehicle_class) values (auth.uid(), 'WXY 8888', 'Mercedes-Benz', 'E 300', 'premium') returning id as d_vehicle \gset
update drivers set online_status = 'online' where id = auth.uid();
do $$ begin assert (select count(*) from orders where status = 'pending') = 1, '在线司机能看到匹配车型的待接单'; end $$;

select pg_temp.act_as(:D2);
insert into vehicles (driver_id, plate_number, brand, model, vehicle_class) values (auth.uid(), 'SLX 6666L', 'BMW', '7 Series', 'luxury') returning id as d2_vehicle \gset
update drivers set online_status = 'online' where id = auth.uid();
do $$ begin assert (select count(*) from orders) = 0, '车型不匹配的司机看不到该单'; end $$;
select pg_temp.expect_error(format('select accept_order(%L, %L)', :'order_id', :'d2_vehicle'), '车型不匹配仍接单');
select pg_temp.expect_error(format('select accept_order(%L, %L)', :'order_id', :'d_vehicle'), '用别人的车接单');

select pg_temp.act_as(:D);
select status from accept_order(:'order_id', :'d_vehicle');
do $$ begin assert (select online_status from drivers where id = auth.uid()) = 'busy', '接单后司机为 busy'; end $$;
select pg_temp.expect_error($$update drivers set online_status = 'offline' where id = auth.uid()$$, '行程中手动下线');
select pg_temp.expect_error(format('select advance_order_status(%L, %L)', :'order_id', 'completed'), '跳步直接完成');
select pg_temp.expect_error(format('select accept_order(%L, %L)', :'order_id', :'d_vehicle'), '重复接单');

-- 乘客此时能看到司机与车辆
select pg_temp.act_as(:P);
do $$ begin
    assert (select count(*) from drivers) = 1, '乘客可见本单司机';
    assert (select count(*) from vehicles) = 1, '乘客可见本单车辆';
    assert (select count(*) from profiles) = 2, '乘客可见自己 + 本单司机资料';
end $$;

-- ---------- 行程推进 ----------
select pg_temp.act_as(:D);
select advance_order_status(:'order_id', 'driver_arriving');
select advance_order_status(:'order_id', 'driver_arrived');
select advance_order_status(:'order_id', 'in_progress');

select pg_temp.act_as(:P);
select pg_temp.expect_error(format('select cancel_order(%L, %L)', :'order_id', '不想去了'), '上车后取消');

select pg_temp.act_as(:D);
select advance_order_status(:'order_id', 'completed');
do $$ begin
    assert (select online_status from drivers where id = auth.uid()) = 'online', '完单后司机恢复 online';
    assert (select final_fare is not null and final_fare = estimated_fare and estimated_fare > 50 from orders), '完单写入最终价格';
    assert (select count(*) from order_status_logs) = 6, '状态日志应有 6 条';
end $$;

-- 行程结束后乘客不再能看到司机资料
select pg_temp.act_as(:P);
do $$ begin assert (select count(*) from drivers) = 0, '行程结束后乘客看不到司机'; end $$;

-- ---------- 运营城市限制 + 取消流程 ----------
select id as order2 from create_order('SIN', 'luxury', 'Changi Airport T3', 1.3555, 103.9867, 'Marina Bay Sands', 1.2834, 103.8607) \gset
select pg_temp.check((select currency = 'SGD' and order_no like 'SESIN%' from orders where id = :'order2'), '新加坡订单以 SGD 计价');
select pg_temp.act_as(:D2);
select pg_temp.expect_error($$update drivers set city_code = 'SIN' where id = auth.uid()$$, '司机自改运营城市');
select pg_temp.act_as(:A);
update drivers set city_code = 'KUL' where id = :D2;
select pg_temp.act_as(:D2);
do $$ begin assert (select count(*) from orders) = 0, '吉隆坡司机看不到新加坡的单'; end $$;
select pg_temp.expect_error(format('select accept_order(%L, %L)', :'order2', :'d2_vehicle'), '跨城市接单');
select pg_temp.act_as(:A);
update drivers set city_code = 'SIN' where id = :D2;
select pg_temp.act_as(:D2);
do $$ begin assert (select count(*) from orders) = 1, '新加坡司机能看到新加坡的单'; end $$;
select accept_order(:'order2', :'d2_vehicle');
select pg_temp.act_as(:P);
select status from cancel_order(:'order2', '行程有变');
do $$ begin assert (select online_status from drivers where id = '33333333-3333-3333-3333-333333333333') is null, '乘客已看不到该司机'; end $$;
reset role;
do $$ begin assert (select online_status from drivers where id = '33333333-3333-3333-3333-333333333333') = 'online', '取消后司机恢复 online'; end $$;

select 'ALL TESTS PASSED' as result;
