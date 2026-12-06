-- 政策 V1.4 测试（在 sync_single_device_test.sql 之后运行，先应用 20261222000100_legal_v1_4.sql）。
-- 全部通过时最后输出 “LEGAL V1.4 TESTS PASSED”。

\set CD '''c4000000-0000-0000-0000-0000000000c3'''

create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;

reset role;
select set_config('request.jwt.claim.sub', '', false);
select set_config('request.jwt.claims', '', false);

select pg_temp.check((select count(*) = 2 from legal_documents where version = 'V1.4'), '2 份升为 V1.4');
select pg_temp.check((select bool_and(body_zh like '%微信号%' and body_en like '%WeChat ID%' and body_ms like '%ID WeChat%'
                                      and body_zh like '%头像%' and body_en like '%profile photo%' and body_ms like '%foto profil%')
                        from legal_documents where code in ('end_user_privacy', 'admin_privacy')), '三语说明头像与微信号');
select pg_temp.check((select bool_and(body_zh like '%同步讯息%' and body_zh like '%9 个月%' and body_en like '%Sync messages%'
                                      and body_ms like '%Segerak mesej%' and body_zh like '%一台设备%' and body_en like '%one device%'
                                      and body_ms like '%satu peranti%')
                        from legal_documents where code in ('end_user_privacy', 'admin_privacy')), '三语说明同步、期限与单设备');
select pg_temp.check(not exists (select 1 from legal_documents where body_zh like '%|---%'), 'App 不支持表格');
select pg_temp.check((select array_agg(doc_no order by doc_no) = array(select generate_series(1, 21)) from legal_documents), '政策编号仍为 1–21');

set role authenticated;
select set_config('request.jwt.claim.sub', :CD, false);
select pg_temp.check(exists (select 1 from pending_legal_documents() where code = 'end_user_privacy' and version = 'V1.4'), '司机需重新同意 V1.4 隐私政策');
reset role;
select 'LEGAL V1.4 TESTS PASSED';
