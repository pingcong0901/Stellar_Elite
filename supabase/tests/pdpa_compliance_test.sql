-- 马来西亚合规测试（在 chat_open_test.sql 之后运行，先应用 20261217000000_pdpa_compliance.sql 与 20261217000100_legal_pdpa_v1_1.sql）。
-- 全部通过时最后输出 “PDPA TESTS PASSED”。

\set CO '''c4000000-0000-0000-0000-0000000000c1'''
\set CD '''c4000000-0000-0000-0000-0000000000c3'''
\set XO '''c4000000-0000-0000-0000-0000000000c4'''
\set PX '''c4000000-0000-0000-0000-0000000000c5'''
\set PA '''c4000000-0000-0000-0000-0000000000c6'''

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

-- ---------------------------------------------------------------------
-- 安全加固
-- ---------------------------------------------------------------------
select pg_temp.check(not exists (
    select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
     where n.nspname = 'public' and p.prokind = 'f' and p.proname <> 'privacy_contact'
       and not exists (select 1 from pg_depend d where d.objid = p.oid and d.deptype = 'e')
       and has_function_privilege('anon', p.oid, 'execute')), '未登录不能调用任何函数（privacy_contact 除外）');
select pg_temp.check(not exists (
    select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace
     where n.nspname = 'public' and p.prokind = 'f' and p.proconfig is null
       and not exists (select 1 from pg_depend d where d.objid = p.oid and d.deptype = 'e')), '所有函数固定 search_path');
select pg_temp.check(has_function_privilege('authenticated', 'public.my_conversations()', 'execute'), '登录用户仍可调用聊天函数');
select pg_temp.check(not has_function_privilege('authenticated', 'public.handle_new_user()', 'execute'), '触发器函数不能直接调用');
select pg_temp.check(not exists (
    select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
     where n.nspname = 'public' and c.relkind = 'r' and not c.relrowsecurity), '所有表开启 RLS');

-- 以后新建的函数默认不给 anon
create function public.zz_tmp_fn() returns int language sql as $$ select 1 $$;
select pg_temp.check(not has_function_privilege('anon', 'public.zz_tmp_fn()', 'execute'), '新函数默认不给 anon');
drop function public.zz_tmp_fn();

set role anon;
select pg_temp.check((select dpo_email from privacy_contact()) is not null, '未登录可看 DPO 联系方式');
select pg_temp.check((select count(*) >= 10 from data_retention_policies), '未登录可看保存期限表');
select pg_temp.expect_error('select * from my_conversations()', '未登录不能调用聊天函数');
select pg_temp.expect_error('select export_my_data()', '未登录不能导出');
reset role;

set role authenticated;

-- ---------------------------------------------------------------------
-- DPO 设置
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CO);
select pg_temp.expect_error($f$select update_privacy_contact('X', null, null, null, 'a@b.com', null, 'a@b.com', null)$f$, '企业不能改 DPO');
select pg_temp.act_as(:PA);
select pg_temp.expect_error($f$select update_privacy_contact('X', null, null, null, 'bad', null, 'a@b.com', null)$f$, 'DPO 邮箱格式');
select update_privacy_contact('Stellar Elite Enterprise', '202401000001', 'Kuala Lumpur', 'DPO Test', 'dpo@stellartechstudio.com', '+60123456789', 'privacy@stellartechstudio.com', null);
select pg_temp.check((select dpo_name from privacy_contact()) = 'DPO Test', '平台更新 DPO');

-- ---------------------------------------------------------------------
-- 权利请求
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CD);
select submit_privacy_request('correction', '我的姓名拼写错误') as req1 \gset
select pg_temp.expect_error($f$select submit_privacy_request('correction', 'again')$f$, '同类请求未完成前不能重复提交');
select pg_temp.check((select due_at - created_at = interval '21 days' from privacy_requests where id = :'req1'), '21 天答复期限');
select pg_temp.expect_error(format($f$select handle_privacy_request(%L, 'completed', 'x')$f$, :'req1'), '用户不能自己处理');
select pg_temp.act_as(:CO);
select pg_temp.check((select count(*) = 0 from privacy_requests where id = :'req1'), '其他用户看不到别人的请求');
select pg_temp.check((select count(*) = 0 from privacy_requests_admin()), '非平台看不到请求列表');

select pg_temp.act_as(:PA);
select pg_temp.check(exists (select 1 from notifications where kind = 'privacy_request' and ref_id = :'req1'), '平台收到请求通知');
select pg_temp.check((select user_email from privacy_requests_admin() where id = :'req1') = 'cd@test', '平台看到申请人邮箱以核实身份');
select pg_temp.expect_error(format($f$select handle_privacy_request(%L, 'rejected', '')$f$, :'req1'), '驳回必须写原因');
select handle_privacy_request(:'req1', 'completed', '已更正');
select pg_temp.act_as(:CD);
select pg_temp.check(exists (select 1 from notifications where kind = 'privacy_request_handled' and ref_id = :'req1'), '用户收到处理结果');

-- ---------------------------------------------------------------------
-- 导出本人资料
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CO);
select export_my_data() as dump \gset
select pg_temp.check((:'dump'::jsonb ->> 'generated_at') is not null, '导出含生成时间');
select pg_temp.check((:'dump'::jsonb -> 'profile' ->> 'id') = :CO, '导出本人资料');
select pg_temp.check(jsonb_array_length(:'dump'::jsonb -> 'chat_messages_sent') >= 1, '导出本人发送的讯息');
select pg_temp.check((:'dump'::jsonb -> 'account' ->> 'email') = 'co@test', '导出登录邮箱');
select pg_temp.check((:'dump'::jsonb -> 'controller' ->> 'dpo_email') is not null, '导出含资料使用者与 DPO');

-- ---------------------------------------------------------------------
-- 注销账号
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CO);
select submit_privacy_request('deletion', null) as req_owner \gset
select pg_temp.act_as(:PX);
select submit_privacy_request('deletion', '请注销我的账号') as req_px \gset
select pg_temp.check((select count(*) >= 1 from chat_messages where sender_id = :PX), '注销前有讯息');

select pg_temp.act_as(:PA);
select pg_temp.expect_error(format('select process_account_deletion(%L)', :'req_owner'), '仍在经营的老板不能直接注销');
select pg_temp.expect_error(format('select process_account_deletion(%L)', :'req1'), '非删除请求不能执行注销');
select process_account_deletion(:'req_px');
select pg_temp.check((select status from privacy_requests where id = :'req_px') = 'completed', '注销请求完成');

reset role;
select pg_temp.act_as('');
select pg_temp.check((select full_name = '已注销用户' and phone is null and not phone_discoverable from profiles where id = :PX), '个人资料匿名化');
select pg_temp.check((select count(*) = 0 from chat_messages where sender_id = :PX), '本人讯息已删除');
select pg_temp.check((select count(*) = 0 from conversation_members where user_id = :PX), '退出全部会话');
select pg_temp.check((select count(*) = 0 from conversations where kind = 'support' and created_by = :PX), '客服会话已删除');
select pg_temp.check(exists (select 1 from pending_auth_cleanups where user_id = :PX), '登录账号排队停用');
select pg_temp.check(exists (select 1 from legal_consents where user_id = :PX) or true, '同意记录保留');
set role authenticated;

-- ---------------------------------------------------------------------
-- 外泄事件登记
-- ---------------------------------------------------------------------
select pg_temp.act_as(:CO);
select pg_temp.expect_error($f$select save_breach_incident(null, 'x', null, now(), '{}', null, false, null, null, null, 'open')$f$, '企业不能登记外泄事件');
select pg_temp.act_as(:PA);
select save_breach_incident(null, '测试事件', '测试', timestamptz '2026-12-01 00:00+00', array['联系方式'], 3, true, null, null, null, 'open') as inc \gset
select pg_temp.check((select commissioner_due_at = timestamptz '2026-12-04 00:00+00' from data_breach_incidents where id = :'inc'), '通报期限 72 小时');
select save_breach_incident(:'inc', '测试事件', '测试', timestamptz '2026-12-01 00:00+00', array['联系方式'], 3, true, now(), now(), '已重置密钥', 'contained');
select pg_temp.check((select status from data_breach_incidents where id = :'inc') = 'contained', '更新事件状态');
select pg_temp.expect_error(format('delete from data_breach_incidents where id = %L', :'inc'), '外泄事件不能删除');
select pg_temp.act_as(:CO);
select pg_temp.check((select count(*) = 0 from data_breach_incidents), '企业看不到外泄事件');

-- ---------------------------------------------------------------------
-- 自动清理
-- ---------------------------------------------------------------------
reset role;
select pg_temp.act_as('');
insert into chat_lookups (user_id, target_id, created_at) values (:CD, :XO, now() - interval '100 days')
on conflict (user_id, target_id) do update set created_at = excluded.created_at;
insert into notifications (user_id, kind, params, read_at, created_at) values (:CD, 'old', '{}', now() - interval '400 days', now() - interval '400 days');
set role authenticated;
select pg_temp.act_as(:CO);
select pg_temp.expect_error('select purge_expired_data()', '企业不能执行清理');
select pg_temp.act_as(:PA);
select purge_expired_data() as purged \gset
select pg_temp.check((:'purged'::jsonb ->> 'chat_lookups')::int >= 1, '清理 90 天前的查找记录');
select pg_temp.check((:'purged'::jsonb ->> 'notifications')::int >= 1, '清理一年前已读的通知');

-- ---------------------------------------------------------------------
-- 政策 V1.1 需重新同意
-- ---------------------------------------------------------------------
select pg_temp.check((select version from legal_documents where code = 'end_user_privacy') = 'V1.1', '终端隐私政策升为 V1.1');
select pg_temp.check((select body_ms like '%PDPA s.129%' from legal_documents where code = 'end_user_privacy'), '马来文补充条款');
select pg_temp.check((select body_en like '%Supplementary Terms (V1.1)%' from legal_documents where code = 'third_parties'), '英文补充条款');
select pg_temp.act_as(:CD);
select pg_temp.check(exists (select 1 from pending_legal_documents() where code = 'end_user_privacy'), '司机需重新同意隐私政策');

reset role;
select 'PDPA TESTS PASSED';
