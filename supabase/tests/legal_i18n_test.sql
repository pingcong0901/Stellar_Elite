-- 政策三语与主题偏好测试（在 compliance_test.sql 之后、应用 20261208000000_legal_i18n_theme.sql 之后运行）。
-- 全部通过时最后输出 “LEGAL I18N TESTS PASSED”。
\set CA '''aaaaaaaa-0000-0000-0000-00000000000a'''
create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;

reset role;
select pg_temp.check((select count(*) = 21 and bool_and(length(body_en) > 100 or doc_no in (11, 17)) and bool_and(length(body_ms) > 100 or doc_no in (11, 17))
                        from legal_documents), '21 份文件都有英文与马来文');
select pg_temp.check((select bool_and(body_en !~ '^\s' and body_ms !~ '\s$') from legal_documents), '译文去掉首尾空行');
select pg_temp.check((select body_en like '%Transit Admin%' and body_ms like '%Transit Admin%' from legal_documents where code = 'eula'), 'EULA 含 Transit Admin');
select pg_temp.check((select body_en like '%Singapore%' and body_ms like '%Singapura%' from legal_documents where code = 'dpa'), 'DPA 披露新加坡存储');
select pg_temp.check((select body_en not like '%Web backend%' from legal_documents where code = 'cookie'), 'Cookie 政策无 Web 后台');
select pg_temp.check((select version = 'V1.0' from legal_documents where code = 'subscription_agreement'), '版本不变');

set role authenticated;
select set_config('request.jwt.claim.sub', :CA, false);
select pg_temp.check((select count(*) = 0 or bool_and(title_ms is not null) from pending_legal_documents()), '待签文件带马来文标题');
update profiles set preferred_theme = 'dark' where id = :CA;
select pg_temp.check((select preferred_theme = 'dark' from profiles where id = :CA), '保存深色主题');
update profiles set preferred_theme = null where id = :CA;
reset role;
select pg_temp.check((select count(*) = 0 from audit_log where entity = 'profiles' and changes ? 'preferred_theme'), '主题偏好不进操作日志');
do $$ begin
    update profiles set preferred_theme = 'blue' where id = 'aaaaaaaa-0000-0000-0000-00000000000a';
    raise exception 'EXPECTED FAILURE';
exception when check_violation then null;
end $$;

select 'LEGAL I18N TESTS PASSED' as result;
