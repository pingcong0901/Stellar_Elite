-- 认证测试：精简注册、证件存储权限、企业资料、KYC、车辆认证、自动检测、复审、到期冻结。
-- 在 company_roles_test.sql 之后运行（先应用 20261210000000_verification.sql）。
-- 全部通过时最后输出 “VERIFICATION TESTS PASSED”。

\set A  '''44444444-4444-4444-4444-444444444444'''
\set VO '''0f000000-0000-0000-0000-0000000000f1'''
\set VM '''0f000000-0000-0000-0000-0000000000f2'''
\set VD '''0f000000-0000-0000-0000-0000000000f3'''
\set V2 '''0f000000-0000-0000-0000-0000000000f4'''
\set VX '''0f000000-0000-0000-0000-0000000000f5'''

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
-- 模拟上传：以当前账号身份写入 storage.objects（受存储桶 RLS 限制）
create or replace function pg_temp.upload(path text) returns void language sql as $$
    insert into storage.objects (bucket_id, name, owner) values ('verification', path, auth.uid());
$$;

reset role;
select pg_temp.check((select count(*) = 1 from storage.buckets where id = 'verification' and not public), '私有证件存储桶');
select pg_temp.check((select bool_and(verification_grace_until > now()) from companies), '已有企业有 30 天宽限期');

-- =====================================================================
-- 1. 注册：昵称 / 邮箱 / 手机号
-- =====================================================================
select pg_temp.expect_error($$insert into auth.users (id, email, raw_user_meta_data)
    values (gen_random_uuid(), 'p@test', '{"full_name":"阿明!","role":"driver"}')$$, '昵称含标点不能注册');
select pg_temp.expect_error($$insert into auth.users (id, email, raw_user_meta_data)
    values (gen_random_uuid(), 'p2@test', '{"full_name":"阿明，你好","role":"driver"}')$$, '昵称含中文标点不能注册');
insert into auth.users (id, email, raw_user_meta_data) values
    (:VO, 'vo@test', '{"full_name":"Ah Ming 老板","role":"company","phone":"+60123456789"}'),
    (:V2, 'v2@test', '{"full_name":"Other Boss","role":"company","phone":"+14155550100"}');
select company_id as co from profiles where id = :VO \gset
select company_id as co2 from profiles where id = :V2 \gset
select pg_temp.check((select status = 'pending' and profile_status = 'draft' and name_zh = 'Ah Ming 老板'
                             and verification_grace_until is null and contact_phone = '+60123456789'
                        from companies where id = :'co'), '入驻注册只建待审核公司，名称暂用昵称');
select pg_temp.check((select phone is null from profiles where id = :V2), '只接受 +60 / +65 / +86 / +852 手机号');
select join_code as jc from companies where id = :'co' \gset
insert into auth.users (id, email, raw_user_meta_data)
values (:VD, 'vd@test', jsonb_build_object('full_name', 'Driver Ali', 'role', 'driver', 'phone', '+6591234567', 'company_code', :'jc'));

-- =====================================================================
-- 2. 证件存储权限
-- =====================================================================
set role authenticated;
select pg_temp.act_as(:VO);
select pg_temp.upload(format('company/%s/kbis.pdf', :'co'));
select pg_temp.upload(format('kyc/%s/front.jpg', :VO));
select pg_temp.upload(format('kyc/%s/back.jpg', :VO));
select pg_temp.expect_error(format($f$select pg_temp.upload('company/%s/x.pdf')$f$, :'co2'), '不能往别家公司路径上传');
select pg_temp.expect_error(format($f$select pg_temp.upload('kyc/%s/x.jpg')$f$, :VD), '不能替别人上传证件');
select pg_temp.expect_error($$select pg_temp.upload('other/x.jpg')$$, '未知路径');
select pg_temp.expect_error(format($f$select register_verification_document('company', %L, 'k_bis_info', 'company/%s/none.pdf')$f$, :'co', :'co'),
                            '未上传的文件不能登记');
select pg_temp.expect_error(format($f$select register_verification_document('kyc', %L, 'id_front', 'kyc/%s/front.jpg')$f$, :VD, :VO),
                            '不能登记别人的证件');
select register_verification_document('company', :'co', 'k_bis_info', format('company/%s/kbis.pdf', :'co'), 'application/pdf', 1000);

select pg_temp.act_as(:VD);
select pg_temp.upload(format('kyc/%s/front.jpg', :VD));
select pg_temp.upload(format('kyc/%s/back.jpg', :VD));
select pg_temp.check((select count(*) = 2 from storage.objects), '司机只看到自己的证件文件');
select pg_temp.act_as(:V2);
select pg_temp.check((select count(*) = 0 from storage.objects), '别家老板看不到证件文件');
select pg_temp.check((select count(*) = 0 from verification_documents), '别家老板看不到证件登记');

-- =====================================================================
-- 3. 企业资料：自动检测
-- =====================================================================
select pg_temp.act_as(:VD);
select pg_temp.expect_error($$select submit_company_profile('{}')$$, '司机不能填企业资料');
select pg_temp.act_as(:VO);
select pg_temp.check((select profile_issues @> '{name_en_format,ssm_format,address_required}' and profile_status = 'draft'
                        from submit_company_profile('{"name_en":"星辰 Tours","ssm_no":"12345"}')), '格式不对不能通过');
select pg_temp.check((select profile_issues = '{address_format}' from submit_company_profile(jsonb_build_object(
    'name_zh', '星辰旅运', 'name_en', 'Xing Chen Tours', 'ssm_no', '202401012345',
    'addr_street', 'Jalan Ampang 中文', 'addr_city', 'kuala lumpur', 'addr_state', 'wp', 'addr_country', 'malaysia',
    'business_start_date', '2024-01-01', 'registration_date', '2024-01-01', 'registration_expiry_date', (current_date + 365)::text,
    'email', 'hi@xingchen.my', 'phone', '+603 2141 0000'))), '地址只能英文');
select profile_status as ps from submit_company_profile(jsonb_build_object(
    'name_zh', '星辰旅运', 'name_en', 'Xing Chen Tours', 'ssm_no', '2024 0101 2345',
    'addr_unit', 'Level 8, Unit 8-1', 'addr_street', 'Jalan Ampang', 'addr_garden', 'Taman U-Thant', 'addr_postcode', '50450',
    'addr_city', 'kuala lumpur', 'addr_state', 'wilayah persekutuan', 'addr_country', 'malaysia',
    'business_start_date', '2024-01-01', 'registration_date', '2024-01-01', 'registration_expiry_date', (current_date + 365)::text,
    'email', 'hi@xingchen.my', 'website', 'www.xingchen.my', 'wechat', 'xingchen', 'phone', '+603 2141 0000')) \gset
select pg_temp.check(:'ps' = 'verified', '企业资料通过自动检测');
select pg_temp.check((select addr_city = 'KUALA LUMPUR' and business_reg_no = '202401012345'
                             and address like 'LEVEL 8, UNIT 8-1, JALAN AMPANG%' from companies where id = :'co'), '地址自动大写并合成');

-- 入驻审核：老板 KYC 未通过不能开通
select pg_temp.act_as(:A);
select pg_temp.expect_error(format('select review_company_application(%L, true)', :'co'), '老板 KYC 未通过不能开通');

-- =====================================================================
-- 4. KYC：自动检测
-- =====================================================================
select pg_temp.act_as(:VO);
select pg_temp.check((select issues @> '{mykad_birth_mismatch,mykad_gender_mismatch}' and status = 'draft'
                        from submit_kyc(jsonb_build_object('full_name', 'tan ah ming', 'id_number', '900101-14-5678',
                             'gender', 'male', 'birth_date', '1990-02-01', 'addr_street', 'Jalan 1', 'addr_city', 'KL',
                             'addr_state', 'WP', 'addr_postcode', '50450', 'email', 'vo@test.my', 'phone', '+60123456789'))),
                     '身份证号与出生日期、性别不一致');
select pg_temp.check((select status = 'draft' and issues = '{doc_id}' and id_type = 'mykad' and full_name = 'TAN AH MING' and id_number = '900101145677'
                        from submit_kyc(jsonb_build_object('full_name', 'tan  ah ming', 'id_number', '900101-14-5677',
                             'gender', 'male', 'birth_date', '1990-01-01', 'addr_street', 'Jalan 1', 'addr_city', 'KL',
                             'addr_state', 'WP', 'addr_postcode', '50450', 'email', 'vo@test.my', 'phone', '+60123456789'))),
                     '资料正确但证件未登记');
select register_verification_document('kyc', :VO, 'id_front', format('kyc/%s/front.jpg', :VO));
select register_verification_document('kyc', :VO, 'id_back', format('kyc/%s/back.jpg', :VO));
select pg_temp.check((select status = 'verified' from submit_kyc(jsonb_build_object('full_name', 'tan ah ming', 'id_number', '900101145677',
                             'gender', 'male', 'birth_date', '1990-01-01', 'addr_street', 'Jalan 1', 'addr_city', 'KL',
                             'addr_state', 'WP', 'addr_postcode', '50450', 'email', 'vo@test.my', 'phone', '+60123456789'))),
                     '上传证件后老板 KYC 通过');
select pg_temp.check((select kyc_valid and company_verification_ok from my_verification_status()), '企业认证有效');

-- 护照：含字母即护照，必须有未过期的到期日
select pg_temp.act_as(:VD);
select pg_temp.check((select id_type = 'passport' and issues @> '{passport_expired,doc_passport}'
                        from submit_kyc(jsonb_build_object('full_name', 'ali bin abu', 'id_number', 'a1234567', 'gender', 'male',
                             'birth_date', '1995-05-05', 'passport_expiry', (current_date - 1)::text,
                             'addr_street', 'Jalan 2', 'addr_city', 'JB', 'addr_state', 'Johor', 'addr_postcode', '80000',
                             'email', 'ali@test.my', 'phone', '+6591234567'))), '护照过期、没传护照页不能通过');
select pg_temp.check((select count(*) = 0 from kyc_profiles where user_id <> auth.uid()), '只看到自己的 KYC');
select pg_temp.expect_error($$update kyc_profiles set status = 'verified' where user_id = auth.uid()$$, '不能直接改 KYC 状态');

-- 平台开通
select pg_temp.act_as(:A);
select status as st from review_company_application(:'co', true) \gset
select pg_temp.check(:'st' = 'active', '资料与老板 KYC 通过后平台开通');

-- =====================================================================
-- 5. 车辆认证与派车
-- =====================================================================
select pg_temp.act_as(:VO);
update drivers set verification_status = 'approved' where id = :VD;
select id as car from submit_vehicle_verification(null, '{"plate_number":"vxa 1234","vehicle_class":"business_van"}') \gset
select pg_temp.check((select verification_status = 'draft' and verification_issues @> '{doc_vehicle_card,doc_road_tax,doc_insurance,fuel_required}'
                        from vehicles where id = :'car'), '新车缺资料');
select pg_temp.upload(format('vehicle/%s/%s/card_f.jpg', :'co', :'car'));
select pg_temp.upload(format('vehicle/%s/%s/card_b.jpg', :'co', :'car'));
select pg_temp.upload(format('vehicle/%s/%s/roadtax.jpg', :'co', :'car'));
select pg_temp.upload(format('vehicle/%s/%s/ins.pdf', :'co', :'car'));
select register_verification_document('vehicle', :'car', 'vehicle_card_front', format('vehicle/%s/%s/card_f.jpg', :'co', :'car'));
select register_verification_document('vehicle', :'car', 'vehicle_card_back', format('vehicle/%s/%s/card_b.jpg', :'co', :'car'));
select register_verification_document('vehicle', :'car', 'road_tax', format('vehicle/%s/%s/roadtax.jpg', :'co', :'car'));
select register_verification_document('vehicle', :'car', 'insurance', format('vehicle/%s/%s/ins.pdf', :'co', :'car'));
select pg_temp.check((select verification_status = 'verified' and brand = 'TOYOTA' and fuel_type = 'PETROL'
                        from submit_vehicle_verification(:'car', jsonb_build_object('plate_number', 'VXA 1234', 'vehicle_card_no', 'abc12345',
                             'brand', 'toyota', 'model', 'alphard', 'body_type', 'mpv', 'fuel_type', 'petrol',
                             'road_tax_expiry', (current_date + 200)::text, 'insurance_expiry', (current_date + 200)::text))),
                     '车辆认证通过');

select id as bk from save_booking(null, null, jsonb_build_object('customer_name', '客人', 'pickup_address', 'KLIA',
    'vehicle_class', 'business_van', 'city_code', 'KUL', 'scheduled_at', (now() + interval '1 day')::text)) \gset
select pg_temp.expect_error(format('select assign_booking(%L, %L, %L)', :'bk', :VD, :'car'), '司机 KYC 未通过不能派车');

-- 司机护照 KYC 通过
select pg_temp.act_as(:VD);
select pg_temp.upload(format('kyc/%s/passport.jpg', :VD));
select register_verification_document('kyc', :VD, 'passport_front', format('kyc/%s/passport.jpg', :VD));
select pg_temp.check((select status = 'verified' from submit_kyc(jsonb_build_object('full_name', 'ali bin abu', 'id_number', 'A1234567',
                             'gender', 'male', 'birth_date', '1995-05-05', 'passport_expiry', (current_date + 400)::text,
                             'addr_street', 'Jalan 2', 'addr_city', 'JB', 'addr_state', 'Johor', 'addr_postcode', '80000',
                             'email', 'ali@test.my', 'phone', '+6591234567'))), '司机护照 KYC 通过');

select pg_temp.act_as(:VO);
reset role;
update vehicles set road_tax_expiry = current_date - 1 where id = :'car';
set role authenticated;
select pg_temp.expect_error(format('select assign_booking(%L, %L, %L)', :'bk', :VD, :'car'), '路税过期不能派车');
select pg_temp.check((select verification_status = 'verified'
                        from submit_vehicle_verification(:'car', jsonb_build_object('plate_number', 'VXA 1234', 'vehicle_card_no', 'abc12345',
                             'brand', 'toyota', 'model', 'alphard', 'body_type', 'mpv', 'fuel_type', 'petrol',
                             'road_tax_expiry', (current_date + 200)::text, 'insurance_expiry', (current_date + 200)::text))),
                     '更新路税后重新认证');
select pg_temp.check((select status = 'assigned' from assign_booking(:'bk', :VD, :'car')), 'KYC 与车辆有效后可派车');

-- =====================================================================
-- 6. 管理者：KYC 前只读；老板复审本企业成员
-- =====================================================================
select code as inv from create_manager_invite() \gset
reset role;
insert into auth.users (id, email, raw_user_meta_data)
values (:VM, 'vm@test', jsonb_build_object('full_name', 'Manager Lim', 'role', 'manager', 'invite_code', :'inv', 'phone', '+85291234567'));
set role authenticated;
select pg_temp.act_as(:VM);
select pg_temp.check((select frozen from my_verification_status()), 'KYC 前管理者冻结');
select pg_temp.check((select count(*) >= 1 from vehicles), '冻结时仍可查看');
select pg_temp.expect_error(format($f$update vehicles set color = 'BLACK' where id = %L$f$, :'car'), '冻结时不能改车辆');
select pg_temp.expect_error(format('select unassign_booking(%L)', :'bk'), '冻结时不能改订单');
select pg_temp.upload(format('kyc/%s/front.jpg', :VM));
select pg_temp.upload(format('kyc/%s/back.jpg', :VM));
select register_verification_document('kyc', :VM, 'id_front', format('kyc/%s/front.jpg', :VM));
select register_verification_document('kyc', :VM, 'id_back', format('kyc/%s/back.jpg', :VM));
select pg_temp.check((select status = 'verified' from submit_kyc(jsonb_build_object('full_name', 'lim mei ling', 'id_number', '000202105678',
                             'gender', 'female', 'birth_date', '2000-02-02', 'addr_street', 'Jalan 3', 'addr_city', 'PJ',
                             'addr_state', 'Selangor', 'addr_postcode', '46000', 'email', 'lim@test.my', 'phone', '+85291234567'))),
                     '管理者 KYC 通过');
update vehicles set color = 'BLACK' where id = :'car';
select pg_temp.check((select color = 'BLACK' from vehicles where id = :'car'), 'KYC 后管理者可写');
select pg_temp.check((select verification_status = 'verified' from vehicles where id = :'car'), '改颜色不影响认证');
update vehicles set insurance_expiry = insurance_expiry + 1 where id = :'car';
select pg_temp.check((select verification_status = 'draft' and verification_issues = '{changed}' from vehicles where id = :'car'),
                     '直接改到期日后需重新认证');
update vehicles set verification_status = 'verified' where id = :'car';
select pg_temp.check((select verification_status = 'draft' from vehicles where id = :'car'), '不能直接把车辆改成已认证');

select pg_temp.check((select count(*) = 0 from company_member_kyc()), '管理者不能查看成员 KYC');
select pg_temp.expect_error(format('select review_kyc(%L, false, %L)', :VD, '不清晰'), '管理者不能复审');

select pg_temp.act_as(:VO);
select pg_temp.check((select count(*) = 2 and bool_and(valid) from company_member_kyc()), '老板看到管理者和司机的 KYC');
select pg_temp.check((select count(*) = 3 from kyc_profiles), '老板可查看本企业成员 KYC');
select pg_temp.check((select count(*) >= 5 from storage.objects where name like 'kyc/%'), '老板可读取本企业成员证件');
select pg_temp.expect_error(format('select review_kyc(%L, false)', :VM), '退回需写原因');
select pg_temp.expect_error(format('select review_kyc(%L, false, %L)', :VO, 'x'), '老板不能复审自己');
select status as rs from review_kyc(:VM, false, '证件照片不清晰') \gset
select pg_temp.check(:'rs' = 'rejected', '老板退回管理者 KYC');
select pg_temp.act_as(:VM);
select pg_temp.check((select frozen from my_verification_status()), '被退回后冻结');
select pg_temp.act_as(:V2);
select pg_temp.expect_error(format('select review_kyc(%L, true)', :VM), '别家老板不能复审');
select pg_temp.act_as(:A);
select pg_temp.check((select status = 'verified' from review_kyc(:VM, true)), '平台复审恢复');
select pg_temp.check((select count(*) = 3 from company_member_kyc(:'co')), '平台按企业查看所有成员 KYC（含老板）');
select pg_temp.check((select count(*) = 0 from company_member_kyc()), '平台不传企业时不返回');
select pg_temp.act_as(:VO);
select pg_temp.check((select count(*) = 0 from company_member_kyc(:'co')), '老板不能用平台参数');
select pg_temp.act_as(:A);

-- =====================================================================
-- 7. 到期冻结
-- =====================================================================
reset role;
update kyc_profiles set passport_expiry = current_date - 1 where user_id = :VD;
set role authenticated;
select pg_temp.act_as(:VD);
select pg_temp.check((select frozen and not kyc_valid from my_verification_status()), '护照过期后司机冻结');
select pg_temp.expect_error(format($f$select advance_order_status(%L, 'on_the_way')$f$, :'bk'), '冻结的司机不能更新行程');
reset role;
update kyc_profiles set passport_expiry = current_date + 400 where user_id = :VD;
update companies set registration_expiry_date = current_date - 1 where id = :'co';
select pg_temp.check(not company_service_active(:'co'), '公司注册到期后企业停止服务');
update companies set registration_expiry_date = current_date + 365 where id = :'co';
select pg_temp.check(company_service_active(:'co'), '更新后恢复');

-- 平台退回企业资料 → 冻结
set role authenticated;
select pg_temp.act_as(:A);
select pg_temp.expect_error(format('select review_company_profile(%L, false)', :'co'), '退回企业资料需写原因');
select profile_status as pst from review_company_profile(:'co', false, 'K_BIS_INFO 与填写不符') \gset
select pg_temp.check(:'pst' = 'rejected' and not company_service_active(:'co'), '企业资料被退回后停止服务');
select pg_temp.check((select verification_status = 'rejected' from review_vehicle(:'car', false, '保单过期')), '平台退回车辆');
select pg_temp.act_as(:VO);
select pg_temp.expect_error(format('select review_vehicle(%L, true)', :'car'), '老板不能自己复审车辆');

-- =====================================================================
-- 8. 证件识别用量
-- =====================================================================
select pg_temp.check((select bool_and(consume_ocr_quota()) from generate_series(1, 30)), '每天 30 次以内');
select pg_temp.check(not consume_ocr_quota(), '超过 30 次拒绝');
select pg_temp.expect_error($$select * from ocr_usage$$, '用量表不对客户端开放');

reset role;
select 'VERIFICATION TESTS PASSED' as result;
