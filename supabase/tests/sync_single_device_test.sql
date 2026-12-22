-- 同步开关、单设备登录、讯息中转删除与 3 + 3 + 3 保存期限测试
-- （在 profile_trip_progress_test.sql 之后运行，先应用 20261222000000_sync_single_device.sql）。
-- 全部通过时最后输出 “SYNC SINGLE DEVICE TESTS PASSED”。

\set U1 '''c5000000-0000-0000-0000-0000000000a1'''
\set U2 '''c5000000-0000-0000-0000-0000000000a2'''
\set U3 '''c5000000-0000-0000-0000-0000000000a3'''
\set PA '''c5000000-0000-0000-0000-0000000000a9'''
\set S1 '''c5000000-0000-0000-0000-00000000f001'''
\set S2 '''c5000000-0000-0000-0000-00000000f002'''
\set CA '''c5000000-0000-0000-0000-00000000ca01'''
\set CB '''c5000000-0000-0000-0000-00000000cb01'''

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
-- 以某用户、某登录会话的身份执行
create or replace function pg_temp.act(u text, sid text default null) returns void language plpgsql as $$
begin
    perform set_config('request.jwt.claim.sub', coalesce(u, ''), false);
    perform set_config('request.jwt.claims', case when u is null or u = '' then '' else
        jsonb_build_object('sub', u, 'session_id', sid)::text end, false);
end $$;
grant execute on all functions in schema pg_temp to authenticated;

reset role;
select pg_temp.act('');
select pg_temp.check(not has_function_privilege('anon', 'public.claim_device(text, text)', 'execute'), '未登录不能占用设备');
select pg_temp.check(not has_function_privilege('anon', 'public.set_sync_settings(boolean, boolean, jsonb)', 'execute'), '未登录不能改同步');
select pg_temp.check(not has_function_privilege('authenticated', 'public.mark_chat_compressed(uuid, bigint)', 'execute'), '用户不能标记压缩');
select pg_temp.check(not has_function_privilege('authenticated', 'public.chat_images_to_compress(int)', 'execute'), '用户不能列待压缩照片');

insert into auth.users (id, email, raw_user_meta_data) values
    (:U1, 'u1@sync.test', '{"full_name":"Sync One","role":"passenger"}'),
    (:U2, 'u2@sync.test', '{"full_name":"Sync Two","role":"passenger"}'),
    (:U3, 'u3@sync.test', '{"full_name":"Sync Three","role":"passenger"}'),
    (:PA, 'pa@sync.test', '{"full_name":"Sync Admin","role":"passenger"}');
update profiles set role = 'admin', company_id = null where id = :PA;

-- ---------------------------------------------------------------------
-- 单设备登录
-- ---------------------------------------------------------------------
set role authenticated;
select pg_temp.act(:U1, :S1);
select pg_temp.check(is_active_session(), '还没占用设备时视为有效');
select register_push_device('token-old-device-0000000001', 'android', 'driver', 'production', 'zh');
select claim_device('Pixel 8', 'token-old-device-0000000001');
select pg_temp.check(is_active_session(), '第一台设备有效');
-- 在第二台设备登录
select pg_temp.act(:U1, :S2);
select pg_temp.check(not is_active_session(), '新会话占用前，旧设备仍是当前设备');
select claim_device('iPhone 16', null);
select pg_temp.check(is_active_session(), '第二台设备占用后有效');
select pg_temp.act(:U1, :S1);
select pg_temp.check(not is_active_session(), '旧设备被踢出');
select pg_temp.expect_error($$select register_push_device('token-old-device-0000000002', 'android', 'driver', 'production', 'zh')$$,
                            'session_replaced', '被踢出的设备不能登记推送');
reset role;
select pg_temp.act('');
select pg_temp.check((select count(*) = 0 from push_devices where user_id = :U1), '换设备后旧推送令牌删除');
select pg_temp.check((select active_device = 'iPhone 16' from profiles where id = :U1), '记下当前设备');

-- ---------------------------------------------------------------------
-- 同步开关
-- ---------------------------------------------------------------------
set role authenticated;
select pg_temp.act(:U2, :S1);
select pg_temp.check((select not sync_messages and not sync_data from profiles where id = :U2), '默认都关闭');
select pg_temp.check((select sync_messages and sync_data and app_settings ->> 'text_size' = 'LARGE'
                        from set_sync_settings(true, true, '{"text_size":"LARGE"}')), '开启同步并保存设置');
select pg_temp.check((select app_settings is null from set_sync_settings(null, false, null)), '关闭同步数据时删除服务器上的设置');
select pg_temp.expect_error($$select * from set_sync_settings(null, true, '[1]')$$, 'invalid_settings', '设置必须是对象');
select pg_temp.check((select sync_messages from set_sync_settings(false, false, null)) = false, '关闭同步讯息');

-- ---------------------------------------------------------------------
-- 讯息：中转删除（双方都没开同步）
-- ---------------------------------------------------------------------
reset role;
select pg_temp.act('');
-- 还没到中转删除启用时间：不删除
insert into conversations (id, kind, direct_key, created_by) values (:CA, 'direct', 'sync-test-a', :U2);
insert into conversation_members (conversation_id, user_id) values (:CA, :U2), (:CA, :U3);
insert into chat_messages (id, conversation_id, sender_id, kind, body) values
    ('c5000000-0000-0000-0000-00000000aa01', :CA, :U2, 'text', '已送达的旧讯息'),
    ('c5000000-0000-0000-0000-00000000aa02', :CA, :U2, 'text', '未送达的讯息');
insert into chat_messages (id, conversation_id, sender_id, kind, attachment_path, attachment_name)
    values ('c5000000-0000-0000-0000-00000000aa03', :CA, :U3, 'file', replace(:CA, '''', '') || '/aa03/a.pdf', 'a.pdf');
select pg_temp.check((select unread_count = 1 from conversation_members where conversation_id = :CA and user_id = :U2), '未读数累加，自己发的不算');
select pg_temp.check((select unread_count = 0 from conversation_members where conversation_id = :CA and user_id = :U3), '发讯息即视为已读');
update chat_messages set created_at = now() - interval '2 days' where id in ('c5000000-0000-0000-0000-00000000aa01', 'c5000000-0000-0000-0000-00000000aa03');
update chat_messages set created_at = now() - interval '2 days' + interval '1 hour' where id = 'c5000000-0000-0000-0000-00000000aa02';
-- U3 收到第一条后离线（送达时间在两条之间），U2 收到了文件
update conversation_members set last_delivered_at = now() - interval '2 days' + interval '30 minutes' where conversation_id = :CA and user_id = :U3;
update conversation_members set last_delivered_at = now() - interval '1 day' where conversation_id = :CA and user_id = :U2;
select purge_chat_lifecycle();
select pg_temp.check(exists (select 1 from chat_messages where id = 'c5000000-0000-0000-0000-00000000aa01'), '启用前不做中转删除（旧版 App 还没本机记录）');
update platform_settings set chat_relay_since = now() - interval '60 days';
select purge_chat_lifecycle();
select pg_temp.check(not exists (select 1 from chat_messages where id = 'c5000000-0000-0000-0000-00000000aa01'), '送达满 24 小时后删除');
select pg_temp.check(exists (select 1 from chat_messages where id = 'c5000000-0000-0000-0000-00000000aa02'), '未送达的保留');
select pg_temp.check(not exists (select 1 from chat_messages where id = 'c5000000-0000-0000-0000-00000000aa03'), '附件讯息送达后删除');
select pg_temp.check(exists (select 1 from pending_file_deletions where bucket = 'chat' and path like '%/aa03/a.pdf'), '附件进删除队列');
update chat_messages set created_at = now() - interval '31 days' where id = 'c5000000-0000-0000-0000-00000000aa02';
update conversations set last_message_at = now() - interval '31 days' where id = :CA;
select purge_chat_lifecycle();
select pg_temp.check(not exists (select 1 from chat_messages where conversation_id = :CA), '30 天未送达也删除');
select pg_temp.check((select last_body is null and last_kind is not null from conversations where id = :CA), '列表只留类型不留正文');
set role authenticated;
select pg_temp.act(:U2, :S1);
select pg_temp.check((select unread = 1 and last_kind = 'file' from my_conversations() where id = :CA), '讯息删除后列表仍有未读与类型');
select mark_conversation_read(:CA);
select pg_temp.check((select unread = 0 from my_conversations() where id = :CA), '已读后清零');

-- ---------------------------------------------------------------------
-- 讯息：同步保存期限（U1 开启同步讯息）
-- ---------------------------------------------------------------------
select pg_temp.act(:U1, :S2);
select * from set_sync_settings(true, null, null);
reset role;
select pg_temp.act('');
insert into conversations (id, kind, direct_key, created_by) values (:CB, 'direct', 'sync-test-b', :U1);
insert into conversation_members (conversation_id, user_id) values (:CB, :U1), (:CB, :U2);
insert into chat_messages (id, conversation_id, sender_id, kind, body) values
    ('c5000000-0000-0000-0000-00000000bb01', :CB, :U2, 'text', '四个月前'),
    ('c5000000-0000-0000-0000-00000000bb03', :CB, :U2, 'text', '七个月前'),
    ('c5000000-0000-0000-0000-00000000bb04', :CB, :U2, 'text', '十个月前'),
    ('c5000000-0000-0000-0000-00000000bb05', :CB, :U1, 'text', '昨天');
insert into chat_messages (id, conversation_id, sender_id, kind, attachment_path, attachment_name)
    values ('c5000000-0000-0000-0000-00000000bb02', :CB, :U2, 'image', replace(:CB, '''', '') || '/bb02/p.jpg', 'p.jpg');
update chat_messages set created_at = now() - interval '4 months' where id in ('c5000000-0000-0000-0000-00000000bb01', 'c5000000-0000-0000-0000-00000000bb02');
update chat_messages set created_at = now() - interval '7 months' where id = 'c5000000-0000-0000-0000-00000000bb03';
update chat_messages set created_at = now() - interval '10 months', deleted_at = now() - interval '4 months' where id = 'c5000000-0000-0000-0000-00000000bb04';
update chat_messages set created_at = now() - interval '1 day' where id = 'c5000000-0000-0000-0000-00000000bb05';
update conversation_members set last_delivered_at = now() where conversation_id = :CB;
select purge_chat_lifecycle();
select pg_temp.check(exists (select 1 from chat_messages where id = 'c5000000-0000-0000-0000-00000000bb05'), '同步会话送达后不删除');
select pg_temp.check((select compressed_at is not null and deleted_at is null from chat_messages where id = 'c5000000-0000-0000-0000-00000000bb01'), '满 3 个月归档');
select pg_temp.check((select compressed_at is null from chat_messages where id = 'c5000000-0000-0000-0000-00000000bb02'), '照片等压缩函数处理');
select pg_temp.check((select count(*) = 1 from chat_images_to_compress(10) where id = 'c5000000-0000-0000-0000-00000000bb02'), '照片在待压缩列表');
select mark_chat_compressed('c5000000-0000-0000-0000-00000000bb02', 1234);
select pg_temp.check((select compressed_at is not null and attachment_size = 1234 from chat_messages where id = 'c5000000-0000-0000-0000-00000000bb02'), '压缩后记录新大小');
select pg_temp.check((select deleted_at is not null from chat_messages where id = 'c5000000-0000-0000-0000-00000000bb03'), '满 6 个月软删除');
select pg_temp.check(not exists (select 1 from chat_messages where id = 'c5000000-0000-0000-0000-00000000bb04'), '软删除满 3 个月永久删除');
set role authenticated;
select pg_temp.act(:U2, :S1);
select pg_temp.check(not exists (select 1 from chat_messages where id = 'c5000000-0000-0000-0000-00000000bb03'), '软删除的看不到');
select pg_temp.check(exists (select 1 from chat_messages where id = 'c5000000-0000-0000-0000-00000000bb01'), '归档的仍可看');
select pg_temp.expect_error(format('select restore_user_history(%L)', :U2), 'no_permission', '普通用户不能恢复');
select pg_temp.act(:PA, :S1);
select pg_temp.check((select (restore_user_history(:U2) ->> 'messages')::int = 1), '平台管理员恢复');
reset role;
select pg_temp.act('');
select purge_chat_lifecycle();
select pg_temp.check((select deleted_at is null and retain_until > now() from chat_messages where id = 'c5000000-0000-0000-0000-00000000bb03'), '恢复后保留期内不再软删除');

-- 客服会话始终保存在服务器
select pg_temp.check(conversation_synced((select id from conversations where kind = 'support' limit 1))
                     or not exists (select 1 from conversations where kind = 'support'), '客服会话视为同步');

-- ---------------------------------------------------------------------
-- 通知
-- ---------------------------------------------------------------------
insert into notifications (user_id, kind, created_at) values
    (:U2, 'test', now() - interval '40 days'), (:U2, 'test', now() - interval '10 days'),
    (:U1, 'test', now() - interval '40 days');
update profiles set sync_data = true where id = :U1;
insert into notifications (user_id, kind, created_at) values (:U1, 'test', now() - interval '7 months');
select purge_chat_lifecycle();
select pg_temp.check((select count(*) = 1 from notifications where user_id = :U2), '未同步：30 天后删除');
select pg_temp.check((select count(*) = 2 from notifications where user_id = :U1), '同步：40 天的保留');
select pg_temp.check((select count(*) = 1 from notifications where user_id = :U1 and deleted_at is not null), '同步：6 个月软删除');
set role authenticated;
select pg_temp.act(:U1, :S2);
select pg_temp.check((select count(*) = 1 from notifications), '软删除的通知看不到');

-- 导出与注销
select pg_temp.check((export_my_data() -> 'sync' ->> 'active_device') = 'iPhone 16', '导出含登录设备与同步设置');
reset role;
select pg_temp.act('');
insert into pending_auth_cleanups (user_id) values (:U1);
select pg_temp.check((select active_device is null and not sync_messages and app_settings is null from profiles where id = :U1), '注销清除设备与设置');
select pg_temp.check(exists (select 1 from data_retention_policies where category = 'device'), '保存期限表有设备一项');

select 'SYNC SINGLE DEVICE TESTS PASSED';
