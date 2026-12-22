-- 政策 V1.2 测试（在 pdpa_compliance_test.sql 之后运行，先应用 20261218000000_legal_v1_2.sql）。
-- 全部通过时最后输出 “LEGAL V1.2 TESTS PASSED”。

\set CD '''c4000000-0000-0000-0000-0000000000c3'''

create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;

reset role;
select set_config('request.jwt.claim.sub', '', false);

select pg_temp.check((select array_agg(doc_no order by doc_no) = array(select generate_series(1, 21)) from legal_documents), '政策连续编号 1–21');
select pg_temp.check((select count(*) = 12 from legal_documents where version = 'V1.2'), '12 份升为 V1.2');
select pg_temp.check(not exists (select 1 from legal_documents
    where body_zh ~ '3 ?个月|三个月|压缩归档' or body_en ~* '3 months|three months|compressed archiv' or body_ms ~* '3 bulan|tiga bulan'), '没有“3 个月压缩归档”的旧说法');
select pg_temp.check(not exists (select 1 from legal_documents where body_zh like '%入驻企业负责满足 PDPA 跨境%'), '跨境不再写成由企业负责');
select pg_temp.check(not exists (select 1 from legal_documents where body_zh like '%补充条款（V1.1%' or body_en like '%Supplementary Terms (V1.1)%'), '补充条款已并入正文');
select pg_temp.check(not exists (select 1 from legal_documents where body_zh like '%Web 后台%' or body_zh like '%网页版%'), '没有网页版的说法');
select pg_temp.check(not exists (select 1 from legal_documents where body_zh like '%|---%'), 'App 不支持表格');
select pg_temp.check((select body_zh like '%Vision%' and body_zh like '%TRTC%' and body_zh like '%新加坡%' from legal_documents where code = 'third_parties'), '第三方补全');
select pg_temp.check((select body_zh like '%72 小时%' and body_en like '%72 hours%' and body_ms like '%72 jam%' from legal_documents where code = 'security_incident'), '72 小时通报');
select pg_temp.check((select body_zh like '%不使用统计%' and body_zh not like '%访问统计%' and body_en like '%no analytics%' from legal_documents where code = 'cookie'), '官网不用统计 Cookie');
select pg_temp.check((select bool_and(length(body_en) > 300 and length(body_ms) > 300) from legal_documents where version = 'V1.2'), 'V1.2 三语齐全');

-- 需同意的文件改版后要重新同意
set role authenticated;
select set_config('request.jwt.claim.sub', :CD, false);
select pg_temp.check(exists (select 1 from pending_legal_documents() where code = 'end_user_privacy' and version = 'V1.2'), '司机需重新同意 V1.2 隐私政策');
reset role;
select 'LEGAL V1.2 TESTS PASSED';
