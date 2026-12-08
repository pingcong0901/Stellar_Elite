-- 政策 V1.5 测试（在 driver_vehicle_profiles_test.sql 之后运行，先应用 20261224000100_legal_v1_5.sql）。
-- 全部通过时最后输出 “LEGAL V1.5 TESTS PASSED”。

create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;

reset role;
select set_config('request.jwt.claim.sub', '', false);
select set_config('request.jwt.claims', '', false);

select pg_temp.check((select version = 'V1.5' from legal_documents where code = 'end_user_privacy'), '终端隐私政策升为 V1.5');
select pg_temp.check((select body_zh like '%行驶轨迹%3 天%' and body_zh like '%出勤记录 7 年%' and body_zh like '%紧急联系人%'
                             and body_en like '%route driven while on duty%' and body_en like '%attendance records for 7 years%'
                             and body_en like '%emergency contact%'
                             and body_ms like '%laluan yang dipandu%' and body_ms like '%rekod kehadiran pemandu selama 7 tahun%'
                             and body_ms like '%kenalan kecemasan%'
                        from legal_documents where code = 'end_user_privacy'), '三语说明轨迹、出勤、紧急联系人');
select pg_temp.check(not exists (select 1 from legal_documents where body_zh like '%|---%'), 'App 不支持表格');
select pg_temp.check((select array_agg(doc_no order by doc_no) = array(select generate_series(1, 21)) from legal_documents), '政策编号仍为 1–21');
select 'LEGAL V1.5 TESTS PASSED';
