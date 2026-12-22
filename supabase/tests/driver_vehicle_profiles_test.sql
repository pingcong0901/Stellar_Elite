-- 司机档案 / 车辆档案 / 定位轨迹测试（在 document_authenticity_test.sql 之后运行，
-- 先应用 20261224000000_driver_vehicle_profiles.sql）。全部通过时最后输出 “DRIVER VEHICLE PROFILES TESTS PASSED”。
-- 测试数据全部虚构。

\set OW '''d5000000-0000-0000-0000-0000000000a1'''
\set DR '''d5000000-0000-0000-0000-0000000000a2'''
\set OT '''d5000000-0000-0000-0000-0000000000a3'''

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

-- 准备：一家公司（老板 OW）、一位司机 DR、另一家公司的老板 OT
insert into auth.users (id, email, raw_user_meta_data) values
    (:OW, 'dvp-owner@test.invalid', '{"role":"company","full_name":"档案老板","company_short":"DVPT"}'),
    (:OT, 'dvp-other@test.invalid', '{"role":"company","full_name":"别家老板","company_short":"DVPO"}');
update companies set status = 'active', tier = 'enterprise', subscription_ends_at = now() + interval '30 days',
       verification_grace_until = now() + interval '7 days', join_code = 'DVPJOIN1'
 where code = 'DVPT';
update companies set status = 'active', verification_grace_until = now() + interval '7 days' where code = 'DVPO';
insert into auth.users (id, email, raw_user_meta_data) values
    (:DR, 'dvp-driver@test.invalid', '{"role":"driver","company_code":"DVPJOIN1","full_name":"档案司机"}');
update drivers set verification_status = 'approved' where id = :DR;

select pg_temp.check((select joined_on = (now() at time zone 'Asia/Kuala_Lumpur')::date from drivers where id = :DR), '入职日期自动为加入当天');
select pg_temp.check((select employment_status = 'active' from drivers where id = :DR), '默认在职');

-- 司机本人填写驾照与紧急联系人
set role authenticated;
select set_config('request.jwt.claim.sub', :DR, false);
select update_my_driver_details('{"license_number":"d 1234 567","license_class":"d, gdl","license_expiry":"2028-05-01",
                                  "emergency_phone":"+60 12-000 0000","emergency_relation":"配偶"}');
select pg_temp.check((select license_number = 'D1234567' and license_class = 'D, GDL' and emergency_phone = '+60120000000'
                             and emergency_relation = '配偶' from drivers where id = :DR), '司机本人可填写驾照与紧急联系人');
select pg_temp.expect_error($$select update_my_driver_details('{"emergency_phone":"0120000000"}')$$, '紧急联系人号码需含区号');
select pg_temp.expect_error($$update drivers set license_number = 'X9999' where id = auth.uid()$$, '司机不能直接改驾照');

-- 老板：只能改工号、部门、分行、备注、在职状态
select set_config('request.jwt.claim.sub', :OW, false);
update drivers set employee_no = 'D001', hr_note = '测试备注' where id = :DR;
select pg_temp.check((select employee_no = 'D001' from drivers where id = :DR), '老板可改工号');
select pg_temp.expect_error(format($$update drivers set license_number = 'X1' where id = %L$$, :DR), '老板不能改驾照编号');
select pg_temp.expect_error(format($$update drivers set emergency_phone = '+60111111111' where id = %L$$, :DR), '老板不能改紧急联系人');
select pg_temp.expect_error(format($$update drivers set joined_on = '2020-01-01' where id = %L$$, :DR), '老板不能改入职日期');
select pg_temp.check((select count(*) = 0 from company_driver_identity(:DR)), '没有 KYC 时证件资料为空');

-- 上班、上报位置 → 出勤与轨迹
select set_config('request.jwt.claim.sub', :DR, false);
update drivers set online_status = 'online' where id = auth.uid();
select pg_temp.check(report_location(3.1390, 101.6869, 5, 10, 90), '上报位置');
select pg_temp.check(report_location(3.1400, 101.6880, 5, 10, 95), '15 秒内再次上报');
reset role;
select pg_temp.check((select count(*) = 1 from driver_location_points where driver_id = :DR), '15 秒内只记一点');
select pg_temp.check((select count(*) = 1 from driver_attendance where driver_id = :DR), '上班记出勤');
update driver_location_points set recorded_at = recorded_at - interval '1 minute' where driver_id = :DR;
set role authenticated;
select set_config('request.jwt.claim.sub', :DR, false);
select report_location(3.1410, 101.6890, 5, 10, 100);
select pg_temp.expect_error($$select * from driver_location_points$$, '司机端不能直接读轨迹表');

select set_config('request.jwt.claim.sub', :OW, false);
select pg_temp.check((select count(*) = 2 from driver_track(:DR)), '老板看今天轨迹');
select pg_temp.check((select attendance_days = 1 and completed = 0 and misconduct = 0
                        from company_driver_stats(current_date - 30, current_date + 1) where driver_id = :DR), '司机统计');
select pg_temp.check((select count(*) = 1 from driver_attendance where driver_id = :DR), '老板可看出勤');
select set_config('request.jwt.claim.sub', :OT, false);
select pg_temp.expect_error(format($$select * from driver_track(%L)$$, :DR), '别家公司不能看轨迹');
select pg_temp.check((select count(*) = 0 from driver_attendance where driver_id = :DR), '别家公司看不到出勤');
select pg_temp.check((select count(*) = 0 from company_driver_stats(current_date - 30, current_date) where driver_id = :DR), '别家统计不含此司机');

-- 停职：自动下班，不能再上班
select set_config('request.jwt.claim.sub', :OW, false);
update drivers set employment_status = 'suspended' where id = :DR;
select pg_temp.check((select online_status = 'offline' and current_lat is null from drivers where id = :DR), '停职自动下班并清除位置');
select set_config('request.jwt.claim.sub', :DR, false);
select pg_temp.expect_error($$update drivers set online_status = 'online' where id = auth.uid()$$, '停职不能上班');
select pg_temp.check(not report_location(3.14, 101.69), '下班不记位置');
select set_config('request.jwt.claim.sub', :OW, false);
update drivers set employment_status = 'active' where id = :DR;

-- 车辆：只能经车辆认证新增；认证字段不能在后台直接改
select pg_temp.expect_error(format($$insert into vehicles (company_id, plate_number, brand, model, vehicle_class)
                                     values (%L, 'TST 1', 'X', 'Y', 'comfort')$$, (select company_id from profiles where id = :OW)),
                            '不能直接新增车辆');
select set_config('request.jwt.claim.sub', :OW, false);
select submit_vehicle_verification(null, '{"plate_number":"tst 1001","brand":"toyota","model":"alphard","color":"白色",
                                          "road_tax_expiry":"2027-06-01","insurance_expiry":"2027-06-01"}');
select pg_temp.check((select plate_number = 'TST 1001' and color = '白色' from vehicles where plate_number = 'TST 1001'), '车辆认证新增并填颜色');
update vehicles set odometer_km = 5000, next_service_km = 10000, seats = 7, vehicle_class = 'luxury', fleet_status = 'maintenance',
                    note = '测试' where plate_number = 'TST 1001';
select pg_temp.check((select next_service_km = 10000 and seats = 7 and fleet_status = 'maintenance' from vehicles where plate_number = 'TST 1001'),
                     '可改公里数、下次保养、座位、车型、状态');
select pg_temp.expect_error($$update vehicles set plate_number = 'TST 9' where plate_number = 'TST 1001'$$, '不能直接改车牌');
select pg_temp.expect_error($$update vehicles set color = '黑色' where plate_number = 'TST 1001'$$, '不能直接改颜色');
select pg_temp.expect_error($$update vehicles set insurance_expiry = '2030-01-01' where plate_number = 'TST 1001'$$, '不能直接改保险到期日');
select submit_vehicle_verification((select id from vehicles where plate_number = 'TST 1001'),
                                   '{"plate_number":"TST 1001","brand":"TOYOTA","model":"ALPHARD","color":"黑色",
                                     "road_tax_expiry":"2027-06-01","insurance_expiry":"2028-06-01"}');
select pg_temp.check((select color = '黑色' and insurance_expiry = '2028-06-01' from vehicles where plate_number = 'TST 1001'), '重新认证可改');

-- 导出与注销
select set_config('request.jwt.claim.sub', :DR, false);
select pg_temp.check((select (export_my_data() -> 'driver_details' ->> 'emergency_relation') = '配偶'
                             and jsonb_array_length(export_my_data() -> 'location_track') = 2
                             and jsonb_array_length(export_my_data() -> 'attendance') = 1), '导出含驾照、紧急联系人、出勤、轨迹');
reset role;
select set_config('request.jwt.claim.sub', '', false);
insert into pending_auth_cleanups (user_id) values (:DR);
select pg_temp.check((select count(*) = 0 from driver_location_points where driver_id = :DR), '注销删除轨迹');
select pg_temp.check((select emergency_phone is null and emergency_relation is null from drivers where id = :DR), '注销删除紧急联系人');
update driver_location_points set recorded_at = now() - interval '4 days';
select purge_expired_data();
select pg_temp.check((select count(*) = 0 from driver_location_points where recorded_at < now() - interval '3 days'), '轨迹最长 3 天');
select pg_temp.check((select count(*) = 2 from data_retention_policies where category in ('attendance', 'location_track')), '保存期限表');
select pg_temp.check(not has_function_privilege('anon', 'public.driver_track(uuid, date)', 'execute'), 'anon 不能查轨迹');

select 'DRIVER VEHICLE PROFILES TESTS PASSED';
