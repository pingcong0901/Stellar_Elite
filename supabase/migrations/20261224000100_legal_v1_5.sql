-- =====================================================================
-- 终端隐私政策 V1.5：司机行驶轨迹、出勤记录、司机自行填写的紧急联系人（中 / 英 / 马来三语）
-- =====================================================================
-- 改动：
--   * 司机上班期间的行驶轨迹供所属企业查看当天路线，最长保存 3 天；上下班时间记为出勤记录（7 年）；
--   * 收集项增加司机自行填写的紧急联系人号码与关系。
-- 只做逐句替换（每句必须在 V1.4 正文里恰好出现一次，否则迁移失败），改版后用户会被要求重新同意。
-- ⚠️ 上线前请由马来西亚执业律师审阅。

create or replace function pg_temp.legal_patch(p_code text, p_col text, p_old text, p_new text) returns void
language plpgsql as $$
declare v_body text; v_n int;
begin
    execute format('select %I from public.legal_documents where code = $1', p_col) into v_body using p_code;
    v_n := (length(v_body) - length(replace(v_body, p_old, ''))) / greatest(length(p_old), 1);
    if v_n <> 1 then
        raise exception 'legal_v1_5: % / % 中待替换文字出现 % 次（应为 1）：%', p_code, p_col, v_n, left(p_old, 40);
    end if;
    execute format('update public.legal_documents set %I = replace(%I, $1, $2) where code = $3', p_col, p_col)
      using p_old, p_new, p_code;
end $$;

-- 收集项：紧急联系人
select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$司机的驾照与职业驾照资料：$t$,
  $t$司机的驾照与职业驾照资料，以及司机自行填写的紧急联系人号码与关系：$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$for drivers, driving licence and vocational licence details:$t$,
  $t$for drivers, driving licence and vocational licence details and the emergency contact number and relationship they enter:$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$bagi pemandu, butiran lesen memandu dan lesen vokasional:$t$,
  $t$bagi pemandu, butiran lesen memandu dan lesen vokasional serta nombor dan hubungan kenalan kecemasan yang dimasukkan oleh pemandu:$t$);

-- 位置：行驶轨迹与出勤
select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$只供所属企业调度，下班即停止并清除；$t$,
  $t$只供所属企业调度，下班即停止并清除实时位置；上班期间的行驶轨迹供所属企业查看当天路线，最长保存 3 天后自动删除；每天上班与最后上报的时间记为出勤记录；$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$for the company's dispatch only, stopped and cleared when going off duty;$t$,
  $t$for the company's dispatch only, stopped and cleared when going off duty; the route driven while on duty is kept so your company can view the day's route, and deleted automatically within 3 days; each day's first on-duty and last report times are kept as attendance records;$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$hanya untuk penghantaran oleh syarikat, dihentikan dan dikosongkan apabila tamat tugas;$t$,
  $t$hanya untuk penghantaran oleh syarikat, dihentikan dan dikosongkan apabila tamat tugas; laluan yang dipandu semasa bertugas disimpan supaya syarikat anda boleh melihat laluan hari itu, dan dipadam secara automatik dalam tempoh 3 hari; masa mula bertugas dan laporan terakhir setiap hari disimpan sebagai rekod kehadiran;$t$);

-- 保存期限
select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$通话记录 2 年；$t$,
  $t$通话记录 2 年；司机出勤记录 7 年；上班期间的行驶轨迹最长 3 天；$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$call records for 2 years;$t$,
  $t$call records for 2 years; driver attendance records for 7 years; routes driven while on duty for up to 3 days;$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$rekod panggilan selama 2 tahun;$t$,
  $t$rekod panggilan selama 2 tahun; rekod kehadiran pemandu selama 7 tahun; laluan yang dipandu semasa bertugas sehingga 3 hari;$t$);

update public.legal_documents set version = 'V1.5', effective_on = date '2026-12-08'
 where code = 'end_user_privacy';

do $$
begin
    if (select count(*) from public.legal_documents where version = 'V1.5') <> 1 then
        raise exception 'legal_v1_5: expected 1 updated document';
    end if;
end $$;
