-- 合规与运营支持测试：协议同意记录、企业文件、取消订阅、企业联系方式、操作日志、客户端预留开关。
-- 在 fleet_saas_test.sql 之后运行（先应用 20261207000000_compliance.sql 与 20261207000100_legal_documents_v1.sql）。
-- 全部通过时最后输出 “COMPLIANCE TESTS PASSED”。

\set A  '''44444444-4444-4444-4444-444444444444'''
\set P  '''11111111-1111-1111-1111-111111111111'''
\set CA '''aaaaaaaa-0000-0000-0000-00000000000a'''
\set CB '''bbbbbbbb-0000-0000-0000-00000000000b'''
\set DR '''dddddddd-0000-0000-0000-00000000000d'''
\set D2 '''dddddddd-0000-0000-0000-0000000000d2'''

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
create or replace function pg_temp.affected(sql text) returns int language plpgsql as $$
declare n int;
begin
    execute sql;
    get diagnostics n = row_count;
    return n;
end $$;
create or replace function pg_temp.act_as(uid text) returns void language sql as $$
    select set_config('request.jwt.claim.sub', uid, false);
$$;

reset role;
select pg_temp.check((select count(*) = 21 from legal_documents), '21 份政策与协议');
select pg_temp.check((select bool_and(body_zh !~ '^\s' and body_zh !~ '\s$') from legal_documents), '正文去掉首尾空行');
select pg_temp.check((select required_for @> '{company_admin}' from legal_documents where doc_no = 1), '入驻协议需要企业同意');

-- =====================================================================
-- 1. 注册勾选同意：按身份记录当前版本
-- =====================================================================
insert into auth.users (id, email, raw_user_meta_data) values
    (:CA, 'ca@test', '{"full_name":"甲公司老板","role":"company","company_name_zh":"甲旅运","company_name_en":"Alpha Tours","legal_accepted":true}'),
    (:CB, 'cb@test', '{"full_name":"乙公司老板","role":"company","company_name_zh":"乙旅运","company_name_en":"Beta Tours"}');
select company_id as ca_co from profiles where id = :CA \gset
select company_id as cb_co from profiles where id = :CB \gset
select pg_temp.check((select count(*) = 5 and bool_and(source = 'signup' and doc_version = 'V1.0' and company_id = :'ca_co')
                        from legal_consents where user_id = :CA), '注册时记录 5 份企业必签文件');
select pg_temp.check((select count(*) = 0 from legal_consents where user_id = :CB), '没勾选不记录');

set role anon;
select pg_temp.check((select count(*) = 21 from legal_documents), '未登录可阅读协议');
select pg_temp.expect_error($$select pending_legal_documents()$$, '未登录调用待签');
select pg_temp.expect_error($$select count(*) from legal_consents$$, '未登录读同意记录');

set role authenticated;
select pg_temp.act_as(:CA);
select pg_temp.check((select count(*) = 0 from pending_legal_documents()), '已同意的不再要求');
select pg_temp.act_as(:CB);
select pg_temp.check((select array_agg(doc_no order by doc_no) = '{1,2,7,9,16}' from pending_legal_documents()), '没同意的企业要补签');
select accept_legal_documents(array(select code from pending_legal_documents()));
select pg_temp.check((select count(*) = 0 from pending_legal_documents()), '补签后不再要求');
select pg_temp.check((select count(*) = 5 and bool_and(source = 'app') from legal_consents), '只看到自己的同意记录');
select pg_temp.check((select accept_legal_documents('{eula}') = 0), '重复同意不重复记录');
select pg_temp.expect_error($$insert into legal_consents (user_id, doc_code, doc_version, source) values (auth.uid(), 'dpa', 'V9', 'app')$$, '直接伪造同意记录');
select pg_temp.check(pg_temp.affected($q$update legal_documents set body_zh = 'x'$q$) = 0, '企业改平台协议无效');

-- 新版本要求重新同意
reset role;
update legal_documents set version = 'V1.1' where code = 'dpa';
set role authenticated;
select pg_temp.act_as(:CA);
select pg_temp.check((select array_agg(code) = '{dpa}' from pending_legal_documents()), '协议改版后重新同意');
select accept_legal_documents('{dpa}');
select pg_temp.check((select count(*) = 0 from pending_legal_documents()), '同意新版');
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) = 0 from pending_legal_documents()), '平台管理员不需要签');
select pg_temp.check((select count(*) >= 11 from legal_consents), '平台可查看所有同意记录');

-- 审核通过，建司机
select review_company_application(:'ca_co', true) is not null;
select review_company_application(:'cb_co', true) is not null;
reset role;
select join_code as ca_join from companies where id = :'ca_co' \gset
insert into auth.users (id, email, raw_user_meta_data) values
    (:DR, 'dr@test', format('{"full_name":"甲司机","role":"driver","company_code":"%s","legal_accepted":true}', :'ca_join')::jsonb),
    (:D2, 'd2@test', '{"full_name":"无公司司机","role":"driver"}');
select pg_temp.check((select array_agg(d.doc_no order by d.doc_no) = '{15,16}'
                        from legal_consents c join legal_documents d on d.code = c.doc_code where c.user_id = :DR), '司机注册同意隐私政策与 EULA');
select pg_temp.check((select company_id = :'ca_co' from legal_consents where user_id = :DR limit 1), '司机同意记录归属公司');

set role authenticated;
select pg_temp.act_as(:CA);
select pg_temp.check((select count(*) = 8 from legal_consents), '企业管理员看到本公司成员的同意记录（自己 6 条 + 司机 2 条）');
select pg_temp.act_as(:CB);
select pg_temp.check((select count(*) = 5 from legal_consents), '看不到其他公司的同意记录');

-- =====================================================================
-- 2. 企业文件：本公司管理员可写，本公司司机可读，其他公司看不到，平台只读
-- =====================================================================
select pg_temp.act_as(:CA);
insert into company_documents (company_id, kind, body) values (:'ca_co', 'driver_agreement', '甲公司司机协议');
insert into company_documents (company_id, kind, body) values (:'ca_co', 'passenger_terms', '甲公司乘客协议');
update company_documents set body = '甲公司司机协议 v2' where company_id = :'ca_co' and kind = 'driver_agreement';
select pg_temp.expect_error(format($$insert into company_documents (company_id, kind, body) values (%L, 'ride_rules', 'x')$$, :'cb_co'), '给别的公司写文件');
select pg_temp.expect_error(format($$insert into company_documents (company_id, kind, body) values (%L, 'unknown', 'x')$$, :'ca_co'), '未知文件类型');
select pg_temp.act_as(:DR);
select pg_temp.check((select count(*) = 2 from company_documents), '司机看到本公司文件');
select pg_temp.expect_error(format($$insert into company_documents (company_id, kind, body) values (%L, 'ride_rules', 'x')$$, :'ca_co'), '司机写企业文件');
select pg_temp.check(pg_temp.affected($q$update company_documents set body = 'x'$q$) = 0, '司机改企业文件无效');
select pg_temp.act_as(:CB);
select pg_temp.check((select count(*) = 0 from company_documents), '其他公司看不到');
select pg_temp.act_as(:D2);
select pg_temp.check((select count(*) = 0 from company_documents), '无公司司机看不到');
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) = 2 from company_documents), '平台可查看（处理投诉）');
select pg_temp.check(pg_temp.affected($q$update company_documents set body = 'x'$q$) = 0, '平台不能改企业文件');

-- =====================================================================
-- 3. 取消订阅 / 4. 联系方式
-- =====================================================================
select pg_temp.act_as(:CA);
select pg_temp.check((select cancel_at_period_end and cancel_requested_at is not null from set_subscription_cancellation(true)), '企业取消订阅');
select pg_temp.check((select company_service_active(:'ca_co')), '取消后当期仍可使用');
select pg_temp.check((select not cancel_at_period_end and cancel_requested_at is null from set_subscription_cancellation(false)), '恢复订阅');
select pg_temp.check(pg_temp.affected($q$update companies set cancel_at_period_end = true$q$) = 0, '企业直接改公司表无效');
select pg_temp.check((select contact_phone = '+60123456789' from update_company_contact('+60 12-345 6789', 'ops@alpha.test', '柔佛')), '修改客服电话');
select pg_temp.expect_error($$select update_company_contact('abc', null, null)$$, '电话格式');
select pg_temp.act_as(:DR);
select pg_temp.expect_error($$select set_subscription_cancellation(true)$$, '司机取消订阅');
select pg_temp.expect_error($$select update_company_contact('+60100000000', null, null)$$, '司机改公司电话');
select pg_temp.check((select contact_phone = '+60123456789' and name_zh = '甲旅运' from my_company_contact()), '司机看到公司紧急电话');
select pg_temp.act_as(:D2);
select pg_temp.check((select count(*) = 0 from my_company_contact()), '无公司司机没有公司电话');
select pg_temp.act_as(:A);
select pg_temp.expect_error($$select set_subscription_cancellation(true)$$, '平台管理员没有自己的订阅');

-- =====================================================================
-- 6. 客户端预留：只有平台能改，默认关闭
-- =====================================================================
reset role;
select pg_temp.check((select bool_and(customer_channel = 'off') from companies), '客户端入口默认关闭');
set role authenticated;
select pg_temp.act_as(:CA);
select pg_temp.check(pg_temp.affected($q$update companies set customer_channel = 'invite_only'$q$) = 0, '企业不能自己开放客户端');
select pg_temp.act_as(:A);
update companies set customer_channel = 'invite_only' where id = :'ca_co';
select pg_temp.expect_error(format($$update companies set customer_channel = 'public' where id = %L$$, :'ca_co'), '不存在公开撮合模式');
update companies set customer_channel = 'off' where id = :'ca_co';

-- =====================================================================
-- 5. 操作日志
-- =====================================================================
select pg_temp.act_as(:CA);
insert into vehicles (company_id, plate_number, brand, model, vehicle_class) values (:'ca_co', 'jaa 1', 'Toyota', 'Alphard', 'business_van');
update vehicles set color = '黑' where plate_number = 'JAA 1';
update vehicles set color = '黑' where plate_number = 'JAA 1';     -- 没变化不记录
select pg_temp.check((select count(*) = 2 from audit_entries(:'ca_co') where entity = 'vehicles'), '车辆新增与修改各一条');
select pg_temp.check((select changes -> 'color' = '[null, "黑"]'::jsonb and actor_name = '甲公司老板' and entity_id = 'JAA 1'
                        from audit_entries(:'ca_co') where entity = 'vehicles' and action = 'update'), '只记录变化的字段与操作人');
select pg_temp.check((select count(*) >= 3 from audit_entries(:'ca_co') where entity = 'company_documents'), '企业文件修改有日志');
select pg_temp.check((select count(*) >= 1 from audit_entries(:'ca_co') where entity = 'companies' and changes ? 'cancel_at_period_end'), '取消订阅有日志');
select pg_temp.check((select count(*) >= 1 from audit_entries(:'ca_co') where entity = 'companies' and changes ? 'customer_channel'
                        and actor_id = :A), '平台的修改也记录在该公司日志里');
select pg_temp.expect_error(format('select audit_entries(%L)', :'cb_co'), '看其他公司的日志');
select pg_temp.check((select count(*) = 0 from audit_log where company_id = :'cb_co'), '直接查表也看不到其他公司');
select pg_temp.expect_error($$insert into audit_log (entity, action) values ('x', 'insert')$$, '伪造日志');
select pg_temp.expect_error($$delete from audit_log$$, '删除日志');
select pg_temp.expect_error($$update audit_log set entity = 'x'$$, '修改日志');

-- 司机位置更新不进日志；人事修改进日志
reset role;
select count(*) as before_n from audit_log where entity = 'drivers' \gset
set role authenticated;
select pg_temp.act_as(:DR);
update drivers set current_lat = 1.5, current_lng = 103.7 where id = :DR;
reset role;
select pg_temp.check((select count(*) = :before_n from audit_log where entity = 'drivers'), '位置更新不记录');
set role authenticated;
select pg_temp.act_as(:CA);
update drivers set employee_no = 'E001' where id = :DR;
select pg_temp.check((select count(*) = 1 from audit_entries(:'ca_co') where entity = 'drivers' and action = 'update' and changes ? 'employee_no'), '人事修改有日志');
select pg_temp.act_as(:DR);
select pg_temp.expect_error(format('select audit_entries(%L)', :'ca_co'), '司机看日志');
select pg_temp.check((select count(*) = 0 from audit_log), '司机直接查表看不到日志');
select pg_temp.act_as(:A);
select pg_temp.check((select count(*) > 0 from audit_entries(:'ca_co')), '平台可查看任一公司日志');

-- 删除公司后日志保留（监管查询）
delete from companies where id = :'cb_co';
reset role;
select pg_temp.check((select count(*) > 0 from audit_log where company_id = :'cb_co' and entity = 'companies' and action = 'delete'), '删除公司后日志保留');

select 'COMPLIANCE TESTS PASSED' as result;
