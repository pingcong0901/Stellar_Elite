-- 个人详情与首页订单进度测试（在 custom_user_code_test.sql 之后运行，先应用 20261221000000_profile_details_trip_progress.sql）。
-- 全部通过时最后输出 “PROFILE TRIP TESTS PASSED”。

\set CO '''c4000000-0000-0000-0000-0000000000c1'''
\set CM '''c4000000-0000-0000-0000-0000000000c2'''
\set CD '''c4000000-0000-0000-0000-0000000000c3'''
\set XO '''c4000000-0000-0000-0000-0000000000c4'''
\set T1 '''c4000000-0000-0000-0000-00000000cc01'''
\set T2 '''c4000000-0000-0000-0000-00000000cc02'''

create or replace function pg_temp.expect_error(sql text, needle text, label text) returns void language plpgsql as $$
begin
    execute sql;
    raise exception 'EXPECTED FAILURE BUT SUCCEEDED: %', label;
exception
    when raise_exception or insufficient_privilege or invalid_parameter_value then
        if sqlerrm like 'EXPECTED FAILURE%' then raise; end if;
        if needle <> '' and sqlerrm not like '%' || needle || '%' then raise exception 'WRONG ERROR (%): %', label, sqlerrm; end if;
end $$;
create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;
grant execute on all functions in schema pg_temp to authenticated;

reset role;
select set_config('request.jwt.claim.sub', '', false);
select pg_temp.check(not has_function_privilege('anon', 'public.update_my_profile(jsonb)', 'execute'), '未登录不能改资料');
select pg_temp.check(not has_function_privilege('anon', 'public.company_trip_progress()', 'execute'), '未登录不能看进度');

-- ---------------------------------------------------------------------
-- 个人资料
-- ---------------------------------------------------------------------
set role authenticated;
select set_config('request.jwt.claim.sub', :CD, false);
select pg_temp.expect_error($$select update_my_profile('{"full_name":"  "}')$$, 'nickname_invalid', '昵称不能为空');
select pg_temp.expect_error($$select update_my_profile('{"wechat":"a b"}')$$, 'wechat_invalid', '微信号格式');
select pg_temp.expect_error($$select update_my_profile('{"phone":"0123"}')$$, 'phone_invalid', '手机号格式');
select pg_temp.expect_error(format($f$select update_my_profile('{"avatar_url":"%s/a.jpg"}')$f$, replace(:CO, '''', '')), 'avatar_invalid', '不能用别人的头像路径');
select pg_temp.check((select full_name = '阿里 司机' and wechat = 'ali_wx88' and phone = '+60123456789'
                        from update_my_profile(jsonb_build_object('full_name', ' 阿里   司机 ', 'wechat', 'ali_wx88', 'phone', '+60 12-345 6789'))),
                     '保存昵称、微信号、手机号');
select pg_temp.check((select company_id is not null from update_my_profile('{"full_name":"阿里"}')), '只改昵称不影响其他资料');
select pg_temp.check((select wechat = 'ali_wx88' from profiles where id = auth.uid()), '未传的字段保持不变');
select update_my_profile(jsonb_build_object('avatar_url', replace(:CD, '''', '') || '/1.jpg'));
select update_my_profile(jsonb_build_object('avatar_url', replace(:CD, '''', '') || '/2.jpg'));
reset role;
select set_config('request.jwt.claim.sub', '', false);
select pg_temp.check(exists (select 1 from pending_file_deletions where bucket = 'avatars' and path = replace(:CD, '''', '') || '/1.jpg'),
                     '换头像后旧图进删除队列');

-- 头像存储：只能写自己的文件夹
set role authenticated;
select set_config('request.jwt.claim.sub', :CD, false);
insert into storage.objects (bucket_id, name) values ('avatars', replace(:CD, '''', '') || '/3.jpg');
select pg_temp.expect_error(format($f$insert into storage.objects (bucket_id, name) values ('avatars', '%s/x.jpg')$f$, replace(:CO, '''', '')),
                            '', '不能写别人的头像文件夹');
select set_config('request.jwt.claim.sub', :XO, false);
select pg_temp.check(exists (select 1 from storage.objects where bucket_id = 'avatars'), '登录用户可读头像');
select pg_temp.check((export_my_data() ->> 'avatar') is null, '没头像时导出为空');
select set_config('request.jwt.claim.sub', :CD, false);
select pg_temp.check((export_my_data() -> 'avatar' ->> 'path') like '%/2.jpg', '导出含头像路径');
select pg_temp.check((export_my_data() -> 'profile' ->> 'wechat') = 'ali_wx88', '导出含微信号');

-- ---------------------------------------------------------------------
-- 订单坐标与进度
-- ---------------------------------------------------------------------
reset role;
select set_config('request.jwt.claim.sub', '', false);
select company_id as cc from profiles where id = :CO \gset
insert into vehicles (company_id, plate_number, brand, model, vehicle_class) values (:'cc', 'VTP 1234', 'Toyota', 'Vellfire', 'comfort')
returning id as tv \gset
insert into orders (id, order_no, company_id, source, customer_name, city_code, currency, vehicle_class, pickup_address, dropoff_address, driver_id, vehicle_id, status)
values (:T1, 'TPROG1', :'cc', 'manual', 'Acme', 'KUL', 'MYR', 'comfort', 'KLIA', 'KL Sentral', :CD, :'tv', 'in_progress'),
       (:T2, 'TPROG2', :'cc', 'manual', 'Beta', 'KUL', 'MYR', 'comfort', 'KL Sentral', 'Genting', :CD, :'tv', 'assigned');
update drivers set current_lat = 2.9, current_lng = 101.7, last_located_at = now() where id = :CD;

set role authenticated;
select set_config('request.jwt.claim.sub', :XO, false);
select pg_temp.expect_error(format('select set_booking_geo(%L, 2.74, 101.70, %L, 3.13, 101.69, %L)', :T1, 'Sepang', 'Kuala Lumpur'), '', '其他公司不能写坐标');
select pg_temp.check(not exists (select 1 from company_trip_progress() where order_id = :T1), '其他公司看不到进度');
select set_config('request.jwt.claim.sub', :CD, false);
select pg_temp.expect_error(format('select set_booking_geo(%L, 2.74, 101.70, %L, 3.13, 101.69, %L)', :T1, 'Sepang', 'Kuala Lumpur'), '', '司机不能写坐标');
select pg_temp.check(not exists (select 1 from company_trip_progress()), '司机看不到后台进度');

select set_config('request.jwt.claim.sub', :CO, false);
select pg_temp.expect_error(format('select set_booking_geo(%L, 99, 101.70, null, null, null, null)', :T1), '坐标不正确', '坐标范围');
select set_booking_geo(:T1, 2.74, 101.70, 'Sepang', 3.13, 101.69, 'Kuala Lumpur');
select pg_temp.check((select pickup_city = 'Sepang' and dropoff_city = 'Kuala Lumpur' and estimated_distance_km > 40 from orders where id = :T1),
                     '写入城市与估算里程');
select pg_temp.check((select remaining_km < total_km and remaining_km > 0 and pickup_city = 'Sepang' and plate_number = 'VTP 1234'
                        from company_trip_progress() where order_id = :T1), '行程中：剩余 < 总里程');
select pg_temp.check((select remaining_km is not distinct from total_km and needs_geo from company_trip_progress() where order_id = :T2), '未上车：剩余 = 总里程；无坐标需补解析');
select set_config('request.jwt.claim.sub', :CM, false);
select pg_temp.check(exists (select 1 from company_trip_progress() where order_id = :T1), '管理者也能看进度');

-- 改地址后旧坐标清除
reset role;
select set_config('request.jwt.claim.sub', '', false);
update orders set dropoff_address = 'Putrajaya' where id = :T1;
select pg_temp.check((select dropoff_lat is null and dropoff_city is null and pickup_lat is not null from orders where id = :T1), '改目的地后清除旧坐标');
-- 完成后 3 分钟内仍显示（剩余 0），之后不再显示
update orders set status = 'completed' where id = :T1;
set role authenticated;
select set_config('request.jwt.claim.sub', :CO, false);
select pg_temp.check((select remaining_km = 0 from company_trip_progress() where order_id = :T1), '刚完成：剩余 0');
reset role;
select set_config('request.jwt.claim.sub', '', false);
alter table orders disable trigger user;
update orders set updated_at = now() - interval '10 minutes' where id = :T1;
alter table orders enable trigger user;
set role authenticated;
select set_config('request.jwt.claim.sub', :CO, false);
select pg_temp.check(not exists (select 1 from company_trip_progress() where order_id = :T1), '完成超过 3 分钟不再显示');

-- 注销清除微信号与头像
reset role;
select set_config('request.jwt.claim.sub', '', false);
insert into pending_auth_cleanups (user_id) values (:CD);
select pg_temp.check((select wechat is null and avatar_url is null from profiles where id = :CD), '注销清除微信号与头像');
select pg_temp.check(exists (select 1 from pending_file_deletions where bucket = 'avatars' and path = replace(:CD, '''', '') || '/2.jpg'),
                     '注销后头像进删除队列');
delete from pending_auth_cleanups where user_id = :CD;
select 'PROFILE TRIP TESTS PASSED';
