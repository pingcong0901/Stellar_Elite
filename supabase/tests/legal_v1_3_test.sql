-- 政策 V1.3 测试（在 push_notifications_test.sql 之后运行，先应用 20261219000100_legal_v1_3.sql）。
-- 全部通过时最后输出 “LEGAL V1.3 TESTS PASSED”。

\set CD '''c4000000-0000-0000-0000-0000000000c3'''

create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;

reset role;
select set_config('request.jwt.claim.sub', '', false);

select pg_temp.check((select count(*) = 5 from legal_documents where version = 'V1.3'), '5 份升为 V1.3');
select pg_temp.check((select body_zh like '%Firebase Cloud Messaging%' and body_zh like '%APNs%'
                         and body_en like '%Apple Push Notification service%' and body_ms like '%Firebase Cloud Messaging%'
                        from legal_documents where code = 'third_parties'), '第三方披露新增推送服务');
select pg_temp.check(not exists (select 1 from legal_documents
    where body_zh like '%开通后适用%' or body_zh like '%开通通话后%' or body_en like '%once calls are enabled%'
       or body_en like '%(once enabled)%' or body_ms like '%apabila panggilan diaktifkan%' or body_ms like '%(apabila diaktifkan)%'), 'TRTC 不再写“开通后”');
select pg_temp.check((select bool_and(body_zh like '%推送%' and body_en ilike '%push%' and body_ms ilike '%tolak%')
                        from legal_documents where code in ('dpa', 'admin_privacy', 'end_user_privacy')), '隐私政策与 DPA 三语都说明推送');
select pg_temp.check((select body_zh like '%“始终”%' and body_en like '%"Always"%' and body_ms like '%"Sentiasa"%'
                        from legal_documents where code = 'end_user_privacy'), '隐私政策说明后台定位');
select pg_temp.check((select body_zh like '%“始终”%' and body_en like '%"Always"%' and body_ms like '%"Sentiasa"%'
                        from legal_documents where code = 'manual_driver'), '司机手册说明后台定位');
select pg_temp.check(not exists (select 1 from legal_documents where body_zh like '%|---%'), 'App 不支持表格');
select pg_temp.check((select array_agg(doc_no order by doc_no) = array(select generate_series(1, 21)) from legal_documents), '政策编号仍为 1–21');

-- 需同意的文件改版后要重新同意
set role authenticated;
select set_config('request.jwt.claim.sub', :CD, false);
select pg_temp.check(exists (select 1 from pending_legal_documents() where code = 'end_user_privacy' and version = 'V1.3'), '司机需重新同意 V1.3 隐私政策');
reset role;
select 'LEGAL V1.3 TESTS PASSED';
