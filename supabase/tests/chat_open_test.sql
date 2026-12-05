-- 聊天开放测试（在 chat_test.sql 之后运行，先应用 20261216000000_chat_open.sql）。
-- 全部通过时最后输出 “CHAT OPEN TESTS PASSED”。

\set CO '''c4000000-0000-0000-0000-0000000000c1'''
\set CM '''c4000000-0000-0000-0000-0000000000c2'''
\set CD '''c4000000-0000-0000-0000-0000000000c3'''
\set XO '''c4000000-0000-0000-0000-0000000000c4'''
\set PX '''c4000000-0000-0000-0000-0000000000c5'''
\set PA '''c4000000-0000-0000-0000-0000000000c6'''
\set N1 '''c4000000-0000-0000-0000-00000000bb01'''
\set N2 '''c4000000-0000-0000-0000-00000000bb02'''
\set N3 '''c4000000-0000-0000-0000-00000000bb03'''
\set N4 '''c4000000-0000-0000-0000-00000000bb04'''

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
-- 乘客（将来的客户端）与平台管理员
insert into auth.users (id, email, raw_user_meta_data) values
    (:PX, 'px@test', '{"full_name":"Open Passenger","role":"passenger","phone":"+60 12-348 0099"}'),
    (:PA, 'pa@test', '{"full_name":"Support Agent","role":"passenger","phone":"+60123480098"}');
update profiles set role = 'admin', company_id = null where id = :PA;
-- chat_test 最后把司机移出了公司，这里放回去
update profiles set company_id = (select company_id from profiles where id = :CO) where id = :CD;

select pg_temp.check((select count(*) = 0 from profiles where user_code is null), '每个账号都有用户号');
select pg_temp.check((select bool_and(user_code ~ '^[A-HJ-NP-Z2-9]{8}$') from profiles), '用户号 8 位且无易混字符');
select user_code as xo_code from profiles where id = :XO \gset
select user_code as px_code from profiles where id = :PX \gset
select user_code as co_code from profiles where id = :CO \gset

set role authenticated;

-- ---------------------------------------------------------------------
-- 查找：用户号 / 手机号精确匹配；之前不能联系
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CO);
select pg_temp.expect_error(format('select start_direct_chat(%L)', :XO), '没查找过不能联系其他公司的人');
select pg_temp.check((select user_code from my_chat_identity()) is not null, '看到自己的用户号');
select pg_temp.expect_error(format($f$update profiles set user_code = 'AAAAAAAA' where id = %L$f$, :CO), '用户号不能修改');
select pg_temp.expect_error($f$select * from find_chat_user('ABC')$f$, '太短的查询被拒绝');
select pg_temp.check((select count(*) = 0 from find_chat_user('ZZZZZZZZ')), '不存在的用户号查不到');
select pg_temp.check((select user_id from find_chat_user(lower(:'xo_code'))) = :XO, '用户号不分大小写');
select pg_temp.check((select member_kind from find_chat_user(:'xo_code')) = 'owner', '显示身份');
select pg_temp.check((select user_id from find_chat_user('0123480099')) = :PX, '手机号 0 开头可以查到 +60 号码');
select pg_temp.check((select count(*) = 0 from find_chat_user('+60123480098')), '平台管理员查不到');

select start_direct_chat(:XO) as xdm \gset
select pg_temp.check((select company_id is null from conversations where id = :'xdm'), '跨公司单聊不属于公司');

-- 关闭手机号查找
select pg_temp.act_as(:PX);
select set_phone_discoverable(false);
select pg_temp.act_as(:CM);
select pg_temp.check((select count(*) = 0 from find_chat_user('0123480099')), '关闭后手机号查不到');
select pg_temp.check((select user_id from find_chat_user(:'px_code')) = :PX, '关闭后用户号仍可查到');

-- 每天 30 次
select pg_temp.act_as(:CD);
do $$ begin for i in 1..30 loop perform * from find_chat_user('ZZZZZZZZ'); end loop; end $$;
select pg_temp.expect_error($f$select * from find_chat_user('ZZZZZZZZ')$f$, '超过每天 30 次');

-- ---------------------------------------------------------------------
-- 跨公司讯息、群聊
-- ---------------------------------------------------------------------
select pg_temp.act_as(:XO);
select pg_temp.check((select start_direct_chat(:CO)) = :'xdm', '对方回聊是同一会话（已有单聊即可联系）');
insert into chat_messages (id, conversation_id, sender_id, kind, body) values (:N1, :'xdm', :XO, 'text', 'hi from X');
select pg_temp.check(exists (select 1 from my_conversations() where id = :'xdm' and peer_id = :CO), 'X 的列表里有这个会话');
select pg_temp.check(exists (select 1 from chat_contacts() where user_id = :CO and not colleague), '单聊过的外部用户出现在联系人里');

select pg_temp.act_as(:CO);
select pg_temp.check((select unread from my_conversations() where id = :'xdm') = 1, '老板看到 1 条未读');
-- 有外部成员的群不属于公司；公司群不能加外部的人
select create_group_chat('混合群', array[:CD, :XO]::uuid[]) as mix \gset
select pg_temp.check((select company_id is null from conversations where id = :'mix'), '有外部成员的群不属于公司');
select create_group_chat('同事群', array[:CD]::uuid[]) as inner_grp \gset
select pg_temp.check((select company_id is not null from conversations where id = :'inner_grp'), '全是同事的群属于公司');
select pg_temp.expect_error(format('select add_group_members(%L, array[%L]::uuid[])', :'inner_grp', :XO), '公司群不能加外部的人');
select pg_temp.check((select count(*) = 3 from conversation_people(:'mix')), '群成员名单含外部成员');
select pg_temp.check((select company_name from conversation_people(:'mix') where user_id = :XO) is not null, '显示外部成员公司');
select pg_temp.act_as(:CM);
select pg_temp.check((select count(*) = 0 from conversation_people(:'mix')), '非成员看不到群成员');
select pg_temp.act_as(:CO);

-- 司机换公司：单聊、混合群保留，公司群退出
reset role;
select pg_temp.act_as('');
update profiles set company_id = (select company_id from profiles where id = :XO) where id = :CD;
set role authenticated;
select pg_temp.act_as(:CD);
select pg_temp.check(is_conversation_member(:'mix'), '换公司后混合群保留');
select pg_temp.check(not is_conversation_member(:'inner_grp'), '换公司后退出原公司群');
reset role;
select pg_temp.act_as('');
update profiles set company_id = (select company_id from profiles where id = :CO) where id = :CD;
set role authenticated;

-- ---------------------------------------------------------------------
-- 拉黑
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CO);
select block_chat_user(:XO);
select pg_temp.check(exists (select 1 from my_blocked_users() where user_id = :XO), '拉黑名单');
select pg_temp.act_as(:XO);
select pg_temp.expect_error(format($f$insert into chat_messages (id, conversation_id, sender_id, kind, body) values (%L, %L, %L, 'text', 'x')$f$, :N2, :'xdm', :XO),
    '被拉黑后不能发单聊讯息');
select pg_temp.expect_error(format($f$select start_call(%L, 'voice')$f$, :'xdm'), '被拉黑后不能呼叫');
select pg_temp.check((select count(*) = 0 from find_chat_user(:'co_code')), '拉黑我的人查不到');
select pg_temp.act_as(:CO);
select pg_temp.expect_error(format($f$insert into chat_messages (id, conversation_id, sender_id, kind, body) values (%L, %L, %L, 'text', 'x')$f$, :N2, :'xdm', :CO),
    '拉黑对方后自己也不能发');
select unblock_chat_user(:XO);
insert into chat_messages (id, conversation_id, sender_id, kind, body) values (:N2, :'xdm', :CO, 'text', '解除拉黑');

-- ---------------------------------------------------------------------
-- 官方客服
-- ---------------------------------------------------------------------
select pg_temp.act_as(:PX);
select support_chat() as sup \gset
select pg_temp.check((select support_chat()) = :'sup', '每人一个客服会话');
insert into chat_messages (id, conversation_id, sender_id, kind, body) values (:N3, :'sup', :PX, 'text', '请问怎么开通？');
select pg_temp.expect_error(format($f$select start_call(%L, 'voice')$f$, :'sup'), '客服不能通话');
select pg_temp.check(exists (select 1 from my_conversations() where id = :'sup' and kind = 'support'), '用户列表里有客服会话');

select pg_temp.act_as(:CO);
select pg_temp.check(not is_conversation_member(:'sup'), '其他用户看不到别人的客服会话');
select pg_temp.check((select count(*) = 0 from chat_messages where conversation_id = :'sup'), '其他用户读不到客服讯息');

select pg_temp.act_as(:PA);
select pg_temp.expect_error('select support_chat()', '平台管理员没有自己的客服会话');
select pg_temp.check((select count(*) = 0 from chat_messages where conversation_id = :'xdm'), '平台管理员看不到用户之间的聊天');
select pg_temp.check((select peer_id from my_conversations() where id = :'sup') = :PX, '平台列表显示提问的用户');
select pg_temp.check(not exists (select 1 from my_conversations() where kind <> 'support'), '平台列表只有客服会话');
select pg_temp.check((select unread from my_conversations() where id = :'sup') = 1, '平台看到 1 条未读');
select pg_temp.expect_error(format('select start_direct_chat(%L)', :PX), '平台管理员不能发起普通聊天');
insert into chat_messages (id, conversation_id, sender_id, kind, body) values (:N4, :'sup', :PA, 'text', '您好，请到“我的 → 订阅”提交申请。');
select pg_temp.check(exists (select 1 from conversation_members where conversation_id = :'sup' and user_id = :PA), '回复后平台管理员成为成员');
select mark_conversation_read(:'sup');
select pg_temp.check((select unread from my_conversations() where id = :'sup') = 0, '平台已读');

select pg_temp.act_as(:PX);
select pg_temp.check((select unread from my_conversations() where id = :'sup') = 1, '用户看到客服回复未读');

-- ---------------------------------------------------------------------
-- 举报
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CM);
select pg_temp.expect_error(format($f$select report_chat(%L, null, %L, '骚扰')$f$, :'xdm', :N1), '不是会话成员不能举报');
select pg_temp.act_as(:CO);
select pg_temp.expect_error(format($f$select report_chat(%L, null, %L, '')$f$, :'xdm', :N1), '举报原因必填');
select report_chat(:'xdm', null, :N1, '骚扰讯息') as rep \gset
select pg_temp.check((select reported_user_id from chat_reports where id = :'rep') = :XO, '被举报人取讯息发送者');
select pg_temp.check((select snapshot ->> 'body' from chat_reports where id = :'rep') = 'hi from X', '保存讯息快照');
select pg_temp.expect_error(format($f$select handle_chat_report(%L, 'resolved')$f$, :'rep'), '普通用户不能处理举报');
select pg_temp.act_as(:XO);
select pg_temp.check((select count(*) = 0 from chat_reports), '被举报人看不到举报');

select pg_temp.act_as(:PA);
select pg_temp.check(exists (select 1 from notifications where kind = 'chat_report' and ref_id = :'rep'), '平台收到举报通知');
select pg_temp.check((select reported_code from chat_reports_admin() where id = :'rep') = :'xo_code', '平台看到被举报人的用户号');
select handle_chat_report(:'rep', 'resolved', '已警告');
select pg_temp.check((select status from chat_reports where id = :'rep') = 'resolved', '举报已处理');

reset role;
select 'CHAT OPEN TESTS PASSED';
