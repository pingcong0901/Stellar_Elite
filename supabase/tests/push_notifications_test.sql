-- 推送通知测试（在 legal_v1_2_test.sql 之后运行，先应用 20261219000000_push_notifications.sql）。
-- 全部通过时最后输出 “PUSH TESTS PASSED”。

\set CO '''c4000000-0000-0000-0000-0000000000c1'''
\set CD '''c4000000-0000-0000-0000-0000000000c3'''
\set XO '''c4000000-0000-0000-0000-0000000000c4'''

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

-- 安全：新函数都不给 anon、固定 search_path；新表开 RLS；客户端读不到推送配置
select pg_temp.check(not exists (
    select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
     where n.nspname = 'public' and p.prokind = 'f' and p.proname <> 'privacy_contact'
       and not exists (select 1 from pg_depend d where d.objid = p.oid and d.deptype = 'e')
       and has_function_privilege('anon', p.oid, 'execute')), '未登录不能调用任何函数');
select pg_temp.check(not exists (
    select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
     where n.nspname = 'public' and p.prokind = 'f' and p.proconfig is null
       and not exists (select 1 from pg_depend d where d.objid = p.oid and d.deptype = 'e')), '所有函数固定 search_path');
select pg_temp.check(not has_function_privilege('authenticated', 'public.push_dispatch(text, uuid)', 'execute'), '客户端不能直接触发推送');
select pg_temp.check(not has_function_privilege('authenticated', 'public.export_my_data_base()', 'execute'), '旧导出函数不再开放');
select pg_temp.check(not has_function_privilege('authenticated', 'public.purge_expired_data_base()', 'execute'), '旧清理函数不再开放');
select pg_temp.check(not has_table_privilege('authenticated', 'public.push_config', 'select'), '客户端读不到推送配置');
select pg_temp.check((select relrowsecurity from pg_class where oid = 'public.push_devices'::regclass), 'push_devices 开 RLS');

-- 登记 / 只看到自己的设备
set role authenticated;
select pg_temp.act_as(:CD);
select register_push_device('tok-cd-android-0000000001', 'android', 'driver', 'production', 'zh');
select register_push_device('tok-cd-android-0000000001', 'android', 'driver', 'production', 'en');   -- 重复登记只更新
select pg_temp.check((select count(*) = 1 from push_devices), '同一令牌只保留一条');
select pg_temp.check((select language = 'en' from push_devices), '重复登记更新语言');
select pg_temp.expect_error($$select register_push_device('short', 'android', 'driver', 'production', 'zh')$$, '令牌太短');
select pg_temp.expect_error($$select register_push_device('tok-cd-bad-platform-000001', 'web', 'driver', 'production', 'zh')$$, '平台只能是 android / ios');
select pg_temp.act_as(:CO);
select register_push_device('tok-co-ios-000000000000001', 'ios', 'admin', 'sandbox', 'zh');
select pg_temp.check((select count(*) = 1 from push_devices), '老板只看到自己的设备');
-- 同一台设备换人登录：令牌归新用户
select register_push_device('tok-cd-android-0000000001', 'android', 'admin', 'production', 'zh');
select pg_temp.check((select count(*) = 2 from push_devices), '换人登录后令牌归新用户');
select pg_temp.act_as(:CD);
select pg_temp.check((select count(*) = 0 from push_devices), '原用户不再拥有该令牌');
select register_push_device('tok-cd-android-0000000001', 'android', 'driver', 'production', 'zh');
-- 每人最多 10 台
do $$ begin for i in 1..12 loop perform register_push_device('tok-cd-many-' || lpad(i::text, 16, '0'), 'android', 'driver', 'production', 'zh'); end loop; end $$;
select pg_temp.check((select count(*) = 10 from push_devices), '每人最多 10 台设备');
-- 导出包含设备（只含令牌后 8 位）
select pg_temp.check(jsonb_array_length(export_my_data() -> 'push_devices') = 10, '导出包含推送设备');
select pg_temp.check(not (export_my_data()::text like '%tok-cd-many-0000000000000012%'), '导出不含完整令牌');
select unregister_push_device('tok-cd-many-0000000000000012');
select pg_temp.check((select count(*) = 9 from push_devices), '注销设备');
reset role;
select pg_temp.act_as('');

-- 触发器：未配置时插入照常；配置后（本地没有 pg_net）也不影响写入
insert into notifications (user_id, kind, params) values (:CD, 'test_push', '{}');
update push_config set endpoint = 'https://example.invalid/functions/v1/push-dispatch', secret = 'test-secret';
insert into notifications (user_id, kind, params) values (:CD, 'test_push', '{}');
select pg_temp.check((select count(*) = 2 from notifications where user_id = :CD and kind = 'test_push'), '推送失败不影响通知写入');
update push_config set endpoint = null, secret = null;

-- 到期清理：270 天未更新的令牌
update push_devices set updated_at = now() - interval '300 days' where token = 'tok-cd-many-0000000000000011';
select pg_temp.check((purge_expired_data() ->> 'push_devices')::int = 1, '清理 270 天未用的令牌');
select pg_temp.check((purge_expired_data() ? 'notifications'), '原有清理项仍在');
select pg_temp.check(exists (select 1 from data_retention_policies where category = 'push_devices'), '保存期限表有推送令牌');

-- 注销账号：进入待清理队列时删除令牌
insert into pending_auth_cleanups (user_id) values (:CD) on conflict do nothing;
select pg_temp.check(not exists (select 1 from push_devices where user_id = :CD), '注销时删除推送令牌');
delete from pending_auth_cleanups where user_id = :CD;

delete from notifications where kind = 'test_push';
delete from push_devices;
select 'PUSH TESTS PASSED';
