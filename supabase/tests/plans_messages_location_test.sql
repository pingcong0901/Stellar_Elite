-- 套餐配额、加购计价、套餐变更申请、站内讯息、司机位置测试。
-- 在 verification_test.sql 之后运行（先应用 20261211000000_plans_messages_location.sql）。
-- 全部通过时最后输出 “PLANS TESTS PASSED”。

\set A  '''44444444-4444-4444-4444-444444444444'''
\set PO '''0c000000-0000-0000-0000-0000000000c1'''
\set D1 '''0c000000-0000-0000-0000-0000000000c2'''
\set D2 '''0c000000-0000-0000-0000-0000000000c3'''
\set D3 '''0c000000-0000-0000-0000-0000000000c4'''
\set D4 '''0c000000-0000-0000-0000-0000000000c5'''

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
select pg_temp.check((select bool_and(tier = 'business') from companies), '已有企业默认 Business');
select pg_temp.check((select bool_and(company_has_feature(id, 'maintenance') and not company_has_feature(id, 'departments'))
                        from companies), 'Business 含维修保养、不含多部门');

-- 计价：基础月费 + 增购 + 加购模块（套餐已含的不计费）
select pg_temp.check(subscription_monthly_fee('business', 3, 2, 5, '{}') = 317, 'Business + 3 车 + 2 管理 + 5 司机 = RM317');
select pg_temp.check(subscription_monthly_fee('business', 0, 0, 0, '{maintenance}') = 249, 'Business 已含维修保养不重复收费');
select pg_temp.check(subscription_monthly_fee('starter', 0, 0, 0, '{maintenance,finance_ledger}') = 207, 'Starter 加购维修 + 财务');
select pg_temp.check(subscription_monthly_fee('enterprise', 0, 0, 0, '{}', 1500) = 1500, '企业定制月费');

-- ---------------------------------------------------------------------
-- 配额：Starter（车 3 / 管理 2 / 司机 3）
-- ---------------------------------------------------------------------
insert into auth.users (id, email, raw_user_meta_data) values
    (:PO, 'po@test', '{"full_name":"Plan Owner","role":"company","phone":"+60123450001"}');
select company_id as pc from profiles where id = :PO \gset
update companies set status = 'active', tier = 'starter', subscription_ends_at = now() + interval '30 days',
                     verification_grace_until = now() + interval '30 days' where id = :'pc';
select join_code as pjc from companies where id = :'pc' \gset

insert into auth.users (id, email, raw_user_meta_data) values
    (:D1, 'd1@test', jsonb_build_object('full_name', 'Driver One', 'role', 'driver', 'company_code', :'pjc')),
    (:D2, 'd2@test', jsonb_build_object('full_name', 'Driver Two', 'role', 'driver', 'company_code', :'pjc')),
    (:D3, 'd3@test', jsonb_build_object('full_name', 'Driver Three', 'role', 'driver', 'company_code', :'pjc')),
    (:D4, 'd4@test', jsonb_build_object('full_name', 'Driver Four', 'role', 'driver', 'company_code', :'pjc'));
select pg_temp.check((select count(*) = 3 from profiles where company_id = :'pc' and role = 'driver'), '司机名额满后不再加入');
select pg_temp.check((select company_id is null from profiles where id = :D4), '名额已满时注册邀请码视同无效');

insert into vehicles (company_id, plate_number, brand, model, vehicle_class)
values (:'pc', 'PLN 1', 'TOYOTA', 'VELLFIRE', 'business_van'), (:'pc', 'PLN 2', 'TOYOTA', 'ALPHARD', 'business_van'),
       (:'pc', 'PLN 3', 'TOYOTA', 'HIACE', 'business_van');
select pg_temp.expect_error(format($f$insert into vehicles (company_id, plate_number, brand, model, vehicle_class)
    values (%L, 'PLN 4', 'TOYOTA', 'HIACE', 'business_van')$f$, :'pc'), 'Starter 最多 3 辆车');
update vehicles set fleet_status = 'retired' where plate_number = 'PLN 3' and company_id = :'pc';
insert into vehicles (company_id, plate_number, brand, model, vehicle_class)
values (:'pc', 'PLN 4', 'TOYOTA', 'HIACE', 'business_van');
select pg_temp.check(true, '报废车辆不占配额');
select pg_temp.expect_error(format($f$update vehicles set fleet_status = 'active' where plate_number = 'PLN 3' and company_id = %L$f$, :'pc'),
                            '恢复报废车辆也受配额限制');

set role authenticated;
select pg_temp.act_as(:PO);
select pg_temp.check((select vehicle_limit = 3 and manager_limit = 2 and driver_limit = 3 and vehicles_used = 3
                             and managers_used = 1 and drivers_used = 3 and monthly_fee = 129 and yearly_fee = 1290
                             and not ('maintenance' = any (coalesce(features, '{}')))
                        from company_entitlements()), '老板看到套餐用量与月费');
select pg_temp.check(not company_has_feature(:'pc', 'maintenance'), 'Starter 没有维修保养模块');
select (select id from vehicles where plate_number = 'PLN 1' and company_id = :'pc') as pv \gset
select pg_temp.expect_error(format($f$insert into vehicle_maintenance (company_id, vehicle_id, service_date, kind)
    values (%L, %L, current_date, '保养')$f$, :'pc', :'pv'), 'Starter 不能记录维修保养');

select code as pinv from create_manager_invite() \gset
select pg_temp.expect_error($$select * from create_manager_invite()$$, '老板 + 1 个未用邀请码已占满 2 个管理账号');

-- 套餐变更申请
select pg_temp.expect_error($$select * from request_subscription_change('{"tier":"business","addons":["unknown"]}')$$, '加购模块不正确');
select id as rq1 from request_subscription_change('{"tier":"business","plan":"monthly","extra_vehicles":1}') \gset
select id as rq, monthly_fee as rqfee from request_subscription_change(
    '{"tier":"business","plan":"yearly","extra_vehicles":3,"extra_managers":2,"extra_drivers":5,"note":"已转账"}') \gset
select pg_temp.check(:'rqfee'::numeric = 317, '申请时计算月费');
select pg_temp.check((select status = 'cancelled' from subscription_requests where id = :'rq1'), '新申请取代未处理的旧申请');

select pg_temp.act_as(:D1);
select pg_temp.expect_error($$select * from request_subscription_change('{"tier":"business"}')$$, '司机不能变更订阅');
select pg_temp.check((select count(*) = 0 from company_entitlements()), '司机看不到套餐与费用');
select pg_temp.expect_error(format('select * from apply_subscription(%L, %L)', :'pc', '{"tier":"enterprise"}'), '司机不能开通套餐');

-- 平台确认收款后开通
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) >= 1 from subscription_requests where id = :'rq'), '平台看到申请');
select tier as nt, plan as np from apply_subscription(:'pc', '{"tier":"business","plan":"yearly","extra_vehicles":3,
    "extra_managers":2,"extra_drivers":5,"addons":[]}', 12, :'rq') \gset
select pg_temp.check(:'nt' = 'business' and :'np' = 'yearly', '平台开通 Business 年付');
select pg_temp.check((select status = 'approved' from subscription_requests where id = :'rq'), '申请已处理');
select pg_temp.check((select vehicle_limit = 13 and manager_limit = 7 and driver_limit = 15 and monthly_fee = 317
                        from company_entitlements(:'pc')), '增购后配额与月费');

select pg_temp.act_as(:D4);
select pg_temp.check(join_company(:'pjc') = :'pc'::uuid, '扩容后司机可以加入');

select pg_temp.act_as(:PO);
select pg_temp.check((select count(*) >= 2 from notifications where kind = 'driver_joined'), '司机加入通知老板');
select pg_temp.check((select count(*) = 1 from notifications where kind = 'subscription_updated'), '开通结果通知老板');
select id as rqx from request_subscription_change('{"tier":"professional","plan":"monthly"}') \gset
select pg_temp.act_as(:A);
select pg_temp.expect_error(format('select reject_subscription_request(%L, %L)', :'rqx', ' '), '退回需写原因');
select reject_subscription_request(:'rqx', '未收到款项');
select pg_temp.act_as(:PO);
select pg_temp.check((select params ->> 'note' = '未收到款项' from notifications where kind = 'subscription_rejected'), '退回原因通知老板');

-- ---------------------------------------------------------------------
-- 站内讯息：派单、进度、已读
-- ---------------------------------------------------------------------
reset role;
select pg_temp.act_as('');
insert into orders (order_no, company_id, source, vehicle_class, pickup_address, dropoff_address, customer_name, city_code, currency)
values ('PLNTEST001', :'pc', 'manual', 'business_van', 'KLIA T1', 'KL Sentral', 'Guest', (select code from cities limit 1), (select currency from cities limit 1)) returning id as po1 \gset
update orders set driver_id = :D1, vehicle_id = :'pv', status = 'assigned' where id = :'po1';

set role authenticated;
select pg_temp.act_as(:D1);
select pg_temp.check((select count(*) = 1 and bool_and(params ->> 'order_no' = 'PLNTEST001' and ref_id = :'po1'::uuid)
                        from notifications where kind = 'order_assigned'), '派单通知司机');
select pg_temp.check(unread_notification_count() = 1, '未读数');
select pg_temp.check(mark_notifications_read() = 1, '标记已读');
select pg_temp.check(unread_notification_count() = 0, '全部已读');
select pg_temp.expect_error($$insert into notifications (user_id, kind) values (auth.uid(), 'x')$$, '客户端不能写讯息');
select pg_temp.act_as(:D2);
select pg_temp.check((select count(*) = 0 from notifications where kind = 'order_assigned'), '看不到别人的讯息');

reset role;
select pg_temp.act_as('');
update orders set status = 'driver_arriving' where id = :'po1';
update orders set driver_id = :D2 where id = :'po1';
set role authenticated;
select pg_temp.act_as(:PO);
select pg_temp.check((select count(*) = 1 and bool_and(params ->> 'driver' = 'Driver One')
                        from notifications where kind = 'order_progress'), '行程进度通知公司后台');
select pg_temp.act_as(:D1);
select pg_temp.check((select count(*) = 1 from notifications where kind = 'order_unassigned'), '改派通知原司机');

-- 到期提醒
reset role;
select pg_temp.act_as('');
update vehicles set road_tax_expiry = current_date + 10 where id = :'pv';
update drivers set license_expiry = current_date + 5 where id = :D1;
set role authenticated;
select pg_temp.act_as(:PO);
select pg_temp.check((select count(*) = 1 from my_alerts() where kind = 'road_tax' and subject = 'PLN 1'), '车辆路税到期提醒');
select pg_temp.check((select count(*) = 1 from my_alerts() where kind = 'driver_license'), '司机驾照到期提醒（后台）');
select pg_temp.act_as(:D1);
select pg_temp.check((select count(*) = 1 from my_alerts() where kind = 'driver_license') and
                     (select count(*) = 0 from my_alerts() where kind = 'road_tax'), '司机只看自己的提醒');

-- ---------------------------------------------------------------------
-- 司机位置：只在上班时上报，下班清除
-- ---------------------------------------------------------------------
reset role;
select pg_temp.act_as('');
update drivers set online_status = 'offline' where id = :D3;
set role authenticated;
select pg_temp.act_as(:D3);
select pg_temp.check(not report_location(3.139, 101.687), '下班不记录位置');
select pg_temp.expect_error($$select report_location(91, 0)$$, '坐标不正确');
reset role;
select pg_temp.act_as('');
update drivers set online_status = 'online' where id = :D3;
set role authenticated;
select pg_temp.act_as(:D3);
select pg_temp.check(report_location(3.139, 101.687, 12, 8.5, 90), '上班上报位置');

select pg_temp.act_as(:PO);
select pg_temp.check((select lat = 3.139 and lng = 101.687 and speed = 8.5 and located_at is not null
                        from company_driver_locations() where driver_id = :D3), '老板看到在班司机位置');
select pg_temp.check((select order_no = 'PLNTEST001' from company_driver_locations() where driver_id = :D2), '显示司机当前行程');
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) = 0 from company_driver_locations()), '平台管理员不看司机位置');
select pg_temp.act_as(:D1);
select pg_temp.check((select count(*) = 0 from company_driver_locations()), '司机看不到同事位置');

reset role;
select pg_temp.act_as('');
update drivers set online_status = 'offline' where id = :D3;
select pg_temp.check((select current_lat is null and last_located_at is null from drivers where id = :D3), '下班清除位置');

select 'PLANS TESTS PASSED' as result;
