-- 订单客户 WhatsApp / 微信号、司机一步开始行程测试（在 legal_v1_5_test.sql 之后运行，
-- 先应用 20261225000000_order_customer_contacts.sql）。全部通过时最后输出 “ORDER CUSTOMER CONTACTS TESTS PASSED”。
-- 测试数据全部虚构。

\set OW '''d6000000-0000-0000-0000-0000000000a1'''
\set DR '''d6000000-0000-0000-0000-0000000000a2'''
\set D2 '''d6000000-0000-0000-0000-0000000000a3'''

create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;

create or replace function pg_temp.expect_error(sql text, label text) returns void language plpgsql as $$
begin
    execute sql;
    raise exception 'CHECK FAILED (expected error): %', label;
exception when others then
    if sqlerrm like 'CHECK FAILED%' then raise; end if;
end $$;
grant execute on all functions in schema pg_temp to public;

reset role;
select set_config('request.jwt.claim.sub', '', false);
select set_config('request.jwt.claims', '', false);

insert into auth.users (id, email, raw_user_meta_data) values
    (:OW, 'occ-owner@test.invalid', '{"role":"company","full_name":"联系老板","company_short":"OCCT"}');
update companies set status = 'active', tier = 'enterprise', subscription_ends_at = now() + interval '30 days',
       verification_grace_until = now() + interval '7 days', join_code = 'OCCJOIN1'
 where code = 'OCCT';
insert into auth.users (id, email, raw_user_meta_data) values
    (:DR, 'occ-driver@test.invalid', '{"role":"driver","company_code":"OCCJOIN1","full_name":"联系司机"}'),
    (:D2, 'occ-driver2@test.invalid', '{"role":"driver","company_code":"OCCJOIN1","full_name":"别的司机"}');
update drivers set verification_status = 'approved' where id in (:DR, :D2);

-- 老板录单：WhatsApp 去掉空格横线后保存，微信号原样保存
select set_config('request.jwt.claim.sub', :OW, false);
set role authenticated;
create temp table t_o as
select (public.save_booking(null, null, jsonb_build_object(
    'customer_name', '虚构客户', 'customer_whatsapp', '+60 12-345 6789', 'customer_wechat', 'demo_wx-01',
    'pickup_address', '虚构上车点', 'dropoff_address', '虚构目的地', 'vehicle_class', 'premium', 'city_code', 'KUL'))).*;
select pg_temp.check((select customer_whatsapp = '+60123456789' and customer_wechat = 'demo_wx-01' from orders where id = (select id from t_o)),
    '保存 WhatsApp 与微信号');
select pg_temp.expect_error(format($q$select public.save_booking(%L, null, '{"customer_name":"x","pickup_address":"y","vehicle_class":"premium","city_code":"KUL","customer_whatsapp":"12"}')$q$,
    (select id from t_o)), 'WhatsApp 太短');
select pg_temp.expect_error(format($q$select public.save_booking(%L, null, '{"customer_name":"x","pickup_address":"y","vehicle_class":"premium","city_code":"KUL","customer_wechat":"有 空 格"}')$q$,
    (select id from t_o)), '微信号格式不正确');
-- 不传就清空
select public.save_booking((select id from t_o), null, jsonb_build_object(
    'customer_name', '虚构客户', 'pickup_address', '虚构上车点', 'vehicle_class', 'premium', 'city_code', 'KUL', 'customer_wechat', 'demo_wx-02'));
select pg_temp.check((select customer_whatsapp is null and customer_wechat = 'demo_wx-02' from orders where id = (select id from t_o)), '整单覆盖');
reset role;
select set_config('request.jwt.claim.sub', '', false);
-- 派车（测试里直接写，派车规则另有测试）
select public.begin_system_op();
insert into vehicles (company_id, driver_id, plate_number, brand, model, vehicle_class, seats, note)
values ((select id from companies where code = 'OCCT'), :DR, 'OCC 1', 'Toyota', 'Vellfire', 'premium', 7, '测试');
update orders set status = 'assigned', driver_id = :DR, assigned_at = now(),
       vehicle_id = (select id from vehicles where plate_number = 'OCC 1') where id = (select id from t_o);

-- 别的司机不能开始行程
select set_config('request.jwt.claim.sub', :D2, false);
set role authenticated;
select pg_temp.expect_error(format('select public.driver_start_trip(%L)', (select id from t_o)), '别人的订单不能开始');
reset role;

-- 本人：已派车 → 任务中（一步）；重复调用不报错；完成后不能再开始
select set_config('request.jwt.claim.sub', :DR, false);
set role authenticated;
select pg_temp.check((select customer_wechat = 'demo_wx-02' from orders where id = (select id from t_o)), '司机能看到客户微信号');
select public.driver_start_trip((select id from t_o));
select pg_temp.check((select status = 'in_progress' and actual_start_at is not null from orders where id = (select id from t_o)), '一步进入任务中');
select pg_temp.check((select (public.driver_start_trip((select id from t_o))).status = 'in_progress'), '重复滑动不报错');
select public.advance_order_status((select id from t_o), 'completed');
select pg_temp.check((select status = 'completed' from orders where id = (select id from t_o)), '已下车 = 完成');
select pg_temp.expect_error(format('select public.driver_start_trip(%L)', (select id from t_o)), '已完成不能再开始');
reset role;
select set_config('request.jwt.claim.sub', '', false);

select 'ORDER CUSTOMER CONTACTS TESTS PASSED' as result;
