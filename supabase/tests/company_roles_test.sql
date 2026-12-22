-- 企业后台角色测试：老板 / 管理者、邀请码注册、订阅与员工管理只限老板。
-- 在 legal_i18n_test.sql 之后运行（先应用 20261209000000_company_roles.sql）。
-- 全部通过时最后输出 “COMPANY ROLES TESTS PASSED”。

\set A  '''44444444-4444-4444-4444-444444444444'''
\set OW '''0e000000-0000-0000-0000-0000000000e1'''
\set MG '''0e000000-0000-0000-0000-0000000000e2'''
\set M2 '''0e000000-0000-0000-0000-0000000000e3'''
\set XX '''0e000000-0000-0000-0000-0000000000e4'''
\set O2 '''0e000000-0000-0000-0000-0000000000e5'''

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
select pg_temp.check((select bool_and(company_role = 'owner') from profiles where role = 'admin' and company_id is not null),
                     '已有企业管理员迁移为老板');
select pg_temp.check((select bool_and(company_role is null) from profiles where role <> 'admin' or company_id is null),
                     '司机、乘客、平台管理员没有企业角色');

-- =====================================================================
-- 1. 入驻注册的申请人是老板
-- =====================================================================
insert into auth.users (id, email, raw_user_meta_data) values
    (:OW, 'owner@test', '{"full_name":"丙老板","role":"company","company_name_zh":"丙旅运","company_name_en":"Gamma Tours"}'),
    (:O2, 'owner2@test', '{"full_name":"丁老板","role":"company","company_name_zh":"丁旅运","company_name_en":"Delta Tours"}');
select company_id as co from profiles where id = :OW \gset
select company_id as co2 from profiles where id = :O2 \gset
select pg_temp.check((select company_role = 'owner' from profiles where id = :OW), '入驻申请人是老板');
update companies set status = 'active', subscription_ends_at = now() + interval '30 days' where id in (:'co', :'co2');

-- 伪造 role=admin 的元数据不会变成后台账号
insert into auth.users (id, email, raw_user_meta_data) values (:XX, 'x@test', '{"role":"admin","company_role":"owner"}');
select pg_temp.check((select role = 'passenger' and company_role is null from profiles where id = :XX), '不能自封管理员或老板');

-- =====================================================================
-- 2. 邀请码：只有老板能生成；注册后成为管理者，邀请码一次性
-- =====================================================================
set role authenticated;
select pg_temp.act_as(:OW);
select code as inv from create_manager_invite() \gset
select pg_temp.check(:'inv' ~ '^M[0-9A-F]{9}$', '邀请码格式');
select pg_temp.check((select count(*) = 1 from manager_invites()), '老板看到未使用的邀请码');
select pg_temp.expect_error($$select * from company_invites$$, '客户端不能直接读邀请码表');

select pg_temp.act_as(:O2);
select pg_temp.check((select count(*) = 0 from manager_invites()), '别家老板看不到邀请码');

reset role;
select pg_temp.expect_error(format($f$insert into auth.users (id, email, raw_user_meta_data)
    values (%L, 'bad@test', '{"role":"manager","invite_code":"MNOTEXIST0"}')$f$, gen_random_uuid()), '无效邀请码不能注册');
insert into auth.users (id, email, raw_user_meta_data)
values (:MG, 'mgr@test', jsonb_build_object('full_name', '管理者甲', 'role', 'manager', 'invite_code', lower(:'inv')));
select pg_temp.check((select role = 'admin' and company_id = :'co' and company_role = 'manager' from profiles where id = :MG),
                     '凭邀请码注册成为管理者');
select pg_temp.check((select used_by = :MG from company_invites where code = :'inv'), '邀请码记录使用人');
select pg_temp.expect_error(format($f$insert into auth.users (id, email, raw_user_meta_data)
    values (%L, 'again@test', %L::jsonb)$f$, gen_random_uuid(), json_build_object('role', 'manager', 'invite_code', :'inv')),
    '邀请码只能用一次');

-- 过期的邀请码不能用
set role authenticated;
select pg_temp.act_as(:OW);
select code as old_inv from create_manager_invite() \gset
reset role;
update company_invites set expires_at = now() - interval '1 minute' where code = :'old_inv';
select pg_temp.expect_error(format($f$insert into auth.users (id, email, raw_user_meta_data)
    values (%L, 'late@test', %L::jsonb)$f$, gen_random_uuid(), json_build_object('role', 'manager', 'invite_code', :'old_inv')),
    '过期邀请码不能注册');

-- =====================================================================
-- 3. 管理者：日常后台功能可用，订阅与员工不可用
-- =====================================================================
set role authenticated;
select pg_temp.act_as(:MG);
select pg_temp.check(is_company_admin(:'co'), '管理者仍是企业后台账号');
select pg_temp.check(not is_company_owner(:'co'), '管理者不是老板');
select pg_temp.check((select count(*) = 1 from companies where id = :'co'), '管理者能看到本公司资料');
select pg_temp.check((select contact_phone = '+60111111111' from update_company_contact('+60111111111', 'a@b.c', 'KL')), '管理者可改企业联系方式');
select pg_temp.expect_error($$select set_subscription_cancellation(true)$$, '管理者不能取消订阅');
select pg_temp.expect_error($$select * from create_manager_invite()$$, '管理者不能邀请管理者');
select pg_temp.check((select count(*) = 0 from manager_invites()), '管理者看不到邀请码');
select pg_temp.check((select count(*) = 0 from company_staff()), '管理者看不到员工列表');
select pg_temp.expect_error(format('select remove_manager(%L)', :MG), '管理者不能移除管理者');
select pg_temp.expect_error($$update profiles set company_role = 'owner' where id = auth.uid()$$, '管理者不能自升为老板');

-- =====================================================================
-- 4. 老板：订阅、员工列表、撤销邀请码、移除管理者
-- =====================================================================
select pg_temp.act_as(:OW);
select pg_temp.check((select cancel_at_period_end from set_subscription_cancellation(true)), '老板可取消订阅');
select pg_temp.check((select not cancel_at_period_end from set_subscription_cancellation(false)), '老板可恢复订阅');
select pg_temp.check((select array_agg(company_role order by company_role desc) = '{owner,manager}' from company_staff()), '老板看到老板和管理者');
select pg_temp.check((select email = 'mgr@test' from company_staff() where id = :MG), '员工列表含邮箱');
select code as inv2 from create_manager_invite() \gset
select revoke_manager_invite(:'inv2');
select pg_temp.check((select count(*) = 0 from manager_invites() where code = :'inv2'), '撤销邀请码');
reset role;
select pg_temp.expect_error(format($f$insert into auth.users (id, email, raw_user_meta_data)
    values (%L, 'm2@test', %L::jsonb)$f$, :M2, json_build_object('role', 'manager', 'invite_code', :'inv2')), '撤销后的邀请码不能注册');

set role authenticated;
select pg_temp.act_as(:O2);
select pg_temp.expect_error(format('select remove_manager(%L)', :MG), '不能移除别家公司的管理者');
select pg_temp.act_as(:OW);
select pg_temp.expect_error(format('select remove_manager(%L)', :OW), '老板不能被当作管理者移除');
select remove_manager(:MG);
reset role;
select pg_temp.check((select role = 'passenger' and company_id is null and company_role is null from profiles where id = :MG),
                     '被移除的管理者失去后台权限');
set role authenticated;
select pg_temp.act_as(:MG);
select pg_temp.check((select count(*) = 0 from companies where id = :'co'), '被移除后看不到公司资料');

-- 平台管理员可以看到企业角色
select pg_temp.act_as(:A);
select pg_temp.check((select company_role = 'owner' from profiles where id = :OW), '平台管理员可查看企业角色');

reset role;
select 'COMPANY ROLES TESTS PASSED' as result;
