-- 证件真伪核对测试（在 legal_v1_4_test.sql 之后运行，先应用 20261223000000_document_authenticity.sql）。
-- 用 verification_test.sql 里的老板 VO（MyKad 900101145677，已上传身份证正反面）。
-- 全部通过时最后输出 “DOCUMENT AUTHENTICITY TESTS PASSED”。

\set VO '''0f000000-0000-0000-0000-0000000000f1'''

create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;

create or replace function pg_temp.expect_error(sql text, label text) returns void language plpgsql as $$
begin
    execute sql;
    raise exception 'CHECK FAILED (expected error): %', label;
exception when others then
    if sqlerrm like 'CHECK FAILED%' then raise; end if;
end $$;

create or replace function pg_temp.submit() returns text[] language sql as $$
    select issues from submit_kyc(jsonb_build_object('full_name', 'tan ah ming', 'id_number', '900101145677',
        'gender', 'male', 'birth_date', '1990-01-01', 'addr_street', 'Jalan 1', 'addr_city', 'KL',
        'addr_state', 'WP', 'addr_postcode', '50450', 'email', 'vo@test.my', 'phone', '+60123456789'));
$$;
grant execute on all functions in schema pg_temp to public;

reset role;
select set_config('request.jwt.claims', '', false);

-- 旧证件没有核对结果：不能自动通过
set role authenticated;
select set_config('request.jwt.claim.sub', :VO, false);
select pg_temp.check((select pg_temp.submit() = array['doc_unchecked']), '证件未核对不能通过');
select pg_temp.check((select status = 'draft' from kyc_profiles where user_id = auth.uid()), 'KYC 回到待完善');
-- App 不能自己写核对结果
select pg_temp.expect_error($$select record_document_check('kyc/x/front.jpg', true, '900101145677')$$, 'App 不能写核对结果');
select pg_temp.expect_error($$update verification_documents set ocr_genuine = true$$, 'App 不能直接改证件记录');

-- 服务器核对：正面真、背面读不出
reset role;
set role service_role;
select record_document_check(format('kyc/%s/front.jpg', :VO), true, '900101-14-5677');
select record_document_check(format('kyc/%s/back.jpg', :VO), false, null);
reset role;
set role authenticated;
select set_config('request.jwt.claim.sub', :VO, false);
select pg_temp.check((select pg_temp.submit() = array['doc_not_genuine']), '背面无法确认为真');

-- 背面读到的号码与填写的不一致
reset role;
set role service_role;
select record_document_check(format('kyc/%s/back.jpg', :VO), true, '900101145679');
reset role;
set role authenticated;
select set_config('request.jwt.claim.sub', :VO, false);
select pg_temp.check((select pg_temp.submit() = array['doc_number_mismatch']), '证件号码不一致');

-- 都对：通过
reset role;
set role service_role;
select record_document_check(format('kyc/%s/back.jpg', :VO), true, '900101145677');
reset role;
set role authenticated;
select set_config('request.jwt.claim.sub', :VO, false);
select pg_temp.check((select cardinality(pg_temp.submit()) = 0), '核对通过');
select pg_temp.check((select status = 'verified' from kyc_profiles where user_id = auth.uid()), 'KYC 通过');

-- 换了正面文件：核对结果清空，要重新核对
insert into storage.objects (bucket_id, name, owner) values ('verification', format('kyc/%s/front2.jpg', :VO), auth.uid());
select register_verification_document('kyc', :VO, 'id_front', format('kyc/%s/front2.jpg', :VO));
select pg_temp.check((select ocr_checked_at is null and ocr_genuine is null and ocr_number is null
                        from verification_documents where subject_id = auth.uid() and kind = 'id_front'), '换文件后核对清空');
select pg_temp.check((select pg_temp.submit() = array['doc_unchecked']), '换文件后要重新核对');
reset role;
select 'DOCUMENT AUTHENTICITY TESTS PASSED';
