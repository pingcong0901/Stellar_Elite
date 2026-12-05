-- 聊天测试（在 advanced_modules_test.sql 之后运行，先应用 20261215000000_chat.sql）。
-- 全部通过时最后输出 “CHAT TESTS PASSED”。

\set CO '''c4000000-0000-0000-0000-0000000000c1'''
\set CM '''c4000000-0000-0000-0000-0000000000c2'''
\set CD '''c4000000-0000-0000-0000-0000000000c3'''
\set XO '''c4000000-0000-0000-0000-0000000000c4'''
\set M1 '''c4000000-0000-0000-0000-00000000aa01'''
\set M2 '''c4000000-0000-0000-0000-00000000aa02'''
\set M3 '''c4000000-0000-0000-0000-00000000aa03'''
\set M4 '''c4000000-0000-0000-0000-00000000aa04'''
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

-- 公司 C：老板、管理者、司机；公司 X：另一位老板
insert into auth.users (id, email, raw_user_meta_data) values
    (:CO, 'co@test', '{"full_name":"Chat Owner","role":"company","phone":"+60123480001"}'),
    (:XO, 'xo@test', '{"full_name":"Other Owner","role":"company","phone":"+60123480002"}');
select company_id as cc from profiles where id = :CO \gset
select company_id as xc from profiles where id = :XO \gset
update companies set status = 'active', tier = 'business', subscription_ends_at = now() + interval '30 days',
                     verification_grace_until = now() + interval '30 days' where id in (:'cc', :'xc');
select join_code as cjc from companies where id = :'cc' \gset
insert into auth.users (id, email, raw_user_meta_data) values
    (:CD, 'cd@test', jsonb_build_object('full_name', 'Chat Driver', 'role', 'driver', 'company_code', :'cjc'));
select pg_temp.act_as(:CO);
select code as cinv from create_manager_invite() \gset
select pg_temp.act_as('');
insert into auth.users (id, email, raw_user_meta_data)
values (:CM, 'cm@test', jsonb_build_object('full_name', 'Chat Manager', 'role', 'manager', 'invite_code', :'cinv'));

set role authenticated;

-- ---------------------------------------------------------------------
-- 联系人与建立会话
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CO);
select pg_temp.check((select count(*) = 2 from chat_contacts()), '老板看到管理者与司机两位联系人');
select pg_temp.check(not exists (select 1 from chat_contacts() where user_id = :XO), '看不到其他公司的人');
select pg_temp.expect_error(format('select start_direct_chat(%L)', :XO), '不能和其他公司的人单聊');
select pg_temp.expect_error(format('select start_direct_chat(%L)', :CO), '不能和自己单聊');
select start_direct_chat(:CD) as dm \gset
select pg_temp.check((select start_direct_chat(:CD)) = :'dm', '重复发起单聊返回同一会话');

select pg_temp.act_as(:CD);
select pg_temp.check((select start_direct_chat(:CO)) = :'dm', '对方发起也是同一会话');

select pg_temp.act_as(:CO);
select pg_temp.expect_error(format($f$select create_group_chat('X', array[%L]::uuid[])$f$, :XO), '群聊不能拉其他公司的人');
select pg_temp.expect_error(format($f$select create_group_chat('', array[%L]::uuid[])$f$, :CD), '群名必填');
select create_group_chat('调度群', array[:CM, :CD]::uuid[]) as grp \gset
select pg_temp.check((select count(*) = 3 from conversation_members where conversation_id = :'grp'), '群聊三位成员');

-- ---------------------------------------------------------------------
-- 讯息、回执、未读
-- ---------------------------------------------------------------------
insert into chat_messages (id, conversation_id, sender_id, kind, body) values (:M1, :'dm', :CO, 'text', '你好');
-- 重复补发（离线后重试）不会出错也不会重复
insert into chat_messages (id, conversation_id, sender_id, kind, body) values (:M1, :'dm', :CO, 'text', '你好') on conflict do nothing;
select pg_temp.check((select count(*) = 1 from chat_messages where conversation_id = :'dm'), '补发不重复');
select pg_temp.expect_error(format($f$insert into chat_messages (id, conversation_id, sender_id, kind, body) values (gen_random_uuid(), %L, %L, 'text', 'x')$f$, :'dm', :CD),
    '不能冒充别人发送');
select pg_temp.expect_error(format($f$insert into chat_messages (id, conversation_id, sender_id, kind) values (gen_random_uuid(), %L, %L, 'call')$f$, :'dm', :CO),
    '客户端不能伪造通话记录');
select pg_temp.expect_error(format($f$insert into chat_messages (id, conversation_id, sender_id, kind, attachment_path) values (%L, %L, %L, 'file', 'other/x/a.pdf')$f$, :M2, :'dm', :CO),
    '附件路径必须在本会话目录');
select pg_temp.expect_error(format($f$insert into chat_messages (id, conversation_id, sender_id, kind, body) values (gen_random_uuid(), %L, %L, 'text', '  ')$f$, :'dm', :CO),
    '空白文字不能发送');

select pg_temp.act_as(:CM);
select pg_temp.check((select count(*) = 0 from chat_messages where conversation_id = :'dm'), '管理者看不到老板与司机的单聊');
select pg_temp.expect_error(format($f$insert into chat_messages (id, conversation_id, sender_id, kind, body) values (gen_random_uuid(), %L, %L, 'text', 'x')$f$, :'dm', :CM),
    '非成员不能发讯息');

select pg_temp.act_as(:CD);
select pg_temp.check((select unread = 1 from my_conversations() where id = :'dm'), '司机有 1 条未读');
select pg_temp.check((select peer_name = 'Chat Owner' from my_conversations() where id = :'dm'), '单聊显示对方名字');
select pg_temp.check((select last_body = '你好' from my_conversations() where id = :'dm'), '列表显示最后一条讯息');
select pg_temp.check((select last_delivered_at < (select created_at from chat_messages where id = :M1)
                        from conversation_members where conversation_id = :'dm' and user_id = :CD), '送达前');
select mark_chats_delivered();
select pg_temp.check((select last_delivered_at >= (select created_at from chat_messages where id = :M1)
                        from conversation_members where conversation_id = :'dm' and user_id = :CD), '已送达');
select mark_conversation_read(:'dm');
select pg_temp.check((select unread = 0 from my_conversations() where id = :'dm'), '已读后未读为 0');

-- ---------------------------------------------------------------------
-- 附件存储
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CO);
insert into storage.objects (bucket_id, name) values ('chat', :'dm' || '/' || :M2 || '/a.pdf');
insert into chat_messages (id, conversation_id, sender_id, kind, attachment_path, attachment_name, attachment_size)
values (:M2, :'dm', :CO, 'file', :'dm' || '/' || :M2 || '/a.pdf', 'a.pdf', 1024);
insert into storage.objects (bucket_id, name) values ('chat', :'grp' || '/' || :M4 || '/y.png');
select pg_temp.act_as(:CM);
select pg_temp.check((select count(*) = 0 from storage.objects where bucket_id = 'chat' and name like :'dm' || '%'), '非成员看不到附件');
select pg_temp.expect_error(format($f$insert into storage.objects (bucket_id, name) values ('chat', %L)$f$, :'dm' || '/x/y.png'), '非成员不能上传');
select pg_temp.act_as(:XO);
select pg_temp.expect_error(format($f$insert into storage.objects (bucket_id, name) values ('chat', %L)$f$, 'not-a-uuid/x/y.png'), '路径不合法');

-- ---------------------------------------------------------------------
-- 实时位置
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CD);
insert into chat_messages (id, conversation_id, sender_id, kind, lat, lng, live_until)
values (:M3, :'grp', :CD, 'live_location', 3.1, 101.6, now() + interval '30 minutes');
select pg_temp.check(update_live_location(:M3, 3.2, 101.7), '司机更新自己的实时位置');
select pg_temp.act_as(:CO);
select pg_temp.check(not update_live_location(:M3, 0, 0), '别人不能改实时位置');
select pg_temp.check((select lat = 3.2 from chat_messages where id = :M3), '群成员看到最新位置');
select pg_temp.expect_error(format($f$insert into chat_messages (id, conversation_id, sender_id, kind, lat, lng, live_until) values (gen_random_uuid(), %L, %L, 'live_location', 1, 1, now() + interval '2 days')$f$, :'grp', :CO),
    '实时位置最长 8 小时');
select pg_temp.act_as(:CD);
select stop_live_location(:M3);
select pg_temp.check(not update_live_location(:M3, 3.3, 101.8), '停止后不能再更新');

-- ---------------------------------------------------------------------
-- 通话信令
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CO);
select pg_temp.expect_error(format($f$select start_call(%L, 'voice')$f$, :'grp'), '群聊不支持通话');
select id as call1 from start_call(:'dm', 'video') \gset
select pg_temp.act_as(:CM);
select pg_temp.check((select count(*) = 0 from calls), '第三人看不到通话');
select pg_temp.act_as(:CD);
select pg_temp.check((select id from my_incoming_call()) = :'call1', '司机收到来电');
select pg_temp.check((select status = 'accepted' from answer_call(:'call1')), '接听');
select pg_temp.expect_error(format('select answer_call(%L)', :'call1'), '不能重复接听');
select pg_temp.check((select status = 'ended' from end_call(:'call1')), '挂断后结束');
select pg_temp.check((select count(*) = 1 from chat_messages where conversation_id = :'dm' and kind = 'call'
                        and metadata->>'status' = 'ended'), '通话记录写入聊天');

select pg_temp.act_as(:CO);
select id as call2 from start_call(:'dm', 'voice') \gset
select pg_temp.check((select status = 'cancelled' from end_call(:'call2')), '主叫振铃中挂断 = 取消');
select id as call3 from start_call(:'dm', 'voice') \gset
select pg_temp.act_as(:CD);
select pg_temp.check((select status = 'declined' from end_call(:'call3')), '被叫拒绝');

-- 忙线：司机和管理者通话中，老板再打给司机
select start_direct_chat(:CM) as dm2 \gset
select id as call4 from start_call(:'dm2', 'voice') \gset
select pg_temp.act_as(:CM);
select answer_call(:'call4');
select pg_temp.act_as(:CO);
select pg_temp.check((select status = 'busy' from start_call(:'dm', 'voice')), '对方通话中 = 忙线');

-- ---------------------------------------------------------------------
-- 离开公司 = 失去全部聊天
-- ---------------------------------------------------------------------
reset role;
select pg_temp.act_as('');
update profiles set company_id = null where id = :CD;
set role authenticated;
select pg_temp.act_as(:CD);
select pg_temp.check((select count(*) = 0 from my_conversations()), '离开公司后没有会话');
select pg_temp.check((select count(*) = 0 from chat_messages), '离开公司后看不到讯息');
select pg_temp.act_as(:CO);
select pg_temp.check((select member_count = 2 from my_conversations() where id = :'grp'), '群里移除了离开的司机');

-- 平台管理员看不到任何聊天
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) = 0 from chat_messages) and (select count(*) = 0 from conversations), '平台管理员看不到聊天');

reset role;
select 'CHAT TESTS PASSED' as result;
