-- 加购模块适用范围测试（在 plans_messages_location_test.sql 之后运行，先应用 20261212000000_addon_scope.sql）。
-- 全部通过时最后输出 “ADDON SCOPE TESTS PASSED”。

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

reset role;
select set_config('request.jwt.claim.sub', '', false);

select pg_temp.check(tier_addon_options('starter') = array['finance_ledger', 'maintenance', 'advanced_reports'], '入门版可加购三项');
select pg_temp.check(tier_addon_options('business') = array['advanced_finance', 'branches'], '商务版可加购进阶财务、多分行');
select pg_temp.check(tier_addon_options('professional') = array['branches'], '专业版只可加购多分行');
select pg_temp.check(cardinality(tier_addon_options('enterprise')) = 0, '企业版无可加购');

-- 计价只算适用范围内的加购
select pg_temp.check(subscription_monthly_fee('starter', 0, 0, 0, '{maintenance,finance_ledger}') = 207, '入门版加购维修 + 费用报销');
select pg_temp.check(subscription_monthly_fee('starter', 0, 0, 0, '{branches}') = 129, '入门版不能加购多分行，不计费');
select pg_temp.check(subscription_monthly_fee('business', 0, 0, 0, '{branches}') = 348, '商务版加购多分行 RM99');

-- 公司：已含的自动去掉、超出范围的拒绝
select id as cid from companies order by created_at limit 1 \gset
update companies set tier = 'business', addons = '{maintenance,branches}' where id = :'cid';
select pg_temp.check((select addons = '{branches}' from companies where id = :'cid'), '商务版已含维修保养，自动从加购中去掉');
select pg_temp.expect_error(format($$update companies set tier = 'starter' where id = %L$$, :'cid'), '降到入门版时多分行不可加购');
update companies set addons = '{advanced_reports}' where id = :'cid';
select pg_temp.check((select addons = '{}' from companies where id = :'cid'), '商务版已含进阶报表，加购自动清空');
select pg_temp.expect_error(format($$update companies set tier = 'starter', addons = '{advanced_finance}' where id = %L$$, :'cid'), '入门版不能加购进阶财务');
update companies set tier = 'professional', addons = '{branches,advanced_finance}' where id = :'cid';
select pg_temp.check((select addons = '{branches}' from companies where id = :'cid'), '专业版已含进阶财务，只保留多分行');
update companies set tier = 'business', addons = '{}' where id = :'cid';

-- 套餐申请同样校验
select pg_temp.expect_error(format($$insert into subscription_requests (company_id, tier, plan, addons, monthly_fee)
    values (%L, 'starter', 'monthly', '{branches}', 0)$$, :'cid'), '申请入门版加购多分行被拒绝');

select 'ADDON SCOPE TESTS PASSED';
