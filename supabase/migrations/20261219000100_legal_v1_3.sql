-- =====================================================================
-- 政策文件 V1.3：推送通知与后台定位（中 / 英 / 马来三语）
-- =====================================================================
-- 改动：
--   * 第三方披露：新增 Google Firebase Cloud Messaging（Android 推送）与 Apple 推送通知服务（iOS 推送）；
--     腾讯云 TRTC 已开通，去掉“开通后适用”；
--   * DPA 子处理者同步更新；
--   * 终端隐私政策 / 服务商隐私政策：设备信息含推送令牌（推送不含聊天正文）、跨境处理者补充推送服务；
--   * 终端隐私政策与司机手册：允许“始终”共享位置时，上班期间 App 在后台也会继续上报，下班即停止并清除。
-- 只做逐句替换（每句必须在 V1.2 正文里恰好出现一次，否则迁移失败），需同意的文件改版后用户会被要求重新同意。
-- ⚠️ 上线前请由马来西亚执业律师审阅。

create or replace function pg_temp.legal_patch(p_code text, p_col text, p_old text, p_new text) returns void
language plpgsql as $$
declare v_body text; v_n int;
begin
    execute format('select %I from public.legal_documents where code = $1', p_col) into v_body using p_code;
    v_n := (length(v_body) - length(replace(v_body, p_old, ''))) / greatest(length(p_old), 1);
    if v_n <> 1 then
        raise exception 'legal_v1_3: % / % 中待替换文字出现 % 次（应为 1）：%', p_code, p_col, v_n, left(p_old, 40);
    end if;
    execute format('update public.legal_documents set %I = replace(%I, $1, $2) where code = $3', p_col, p_col)
      using p_old, p_new, p_code;
end $$;

select pg_temp.legal_patch('third_parties', 'body_zh',
  $t$App 内语音 / 视频通话的音视频传输（开通后适用）；处理地点：境外（就近节点）$t$,
  $t$App 内语音 / 视频通话的音视频传输；处理地点：境外（就近节点）
- **Google Firebase Cloud Messaging**：Android 推送通知（只含提示文字与推送令牌，不含聊天正文）；处理地点：境外（Google 全球网络）
- **Apple 推送通知服务（APNs）**：iOS 推送通知（只含提示文字与推送令牌，不含聊天正文）；处理地点：境外$t$);
select pg_temp.legal_patch('third_parties', 'body_en',
  $t$Audio/video transport for in-app voice and video calls (once enabled); location: Outside Malaysia (nearest node)$t$,
  $t$Audio/video transport for in-app voice and video calls; location: Outside Malaysia (nearest node)
- **Google Firebase Cloud Messaging**: Android push notifications (notification text and push token only, never chat content); location: Outside Malaysia (Google global network)
- **Apple Push Notification service (APNs)**: iOS push notifications (notification text and push token only, never chat content); location: Outside Malaysia$t$);
select pg_temp.legal_patch('third_parties', 'body_ms',
  $t$Penghantaran audio/video bagi panggilan suara dan video dalam aplikasi (apabila diaktifkan); lokasi: Luar Malaysia (nod terdekat)$t$,
  $t$Penghantaran audio/video bagi panggilan suara dan video dalam aplikasi; lokasi: Luar Malaysia (nod terdekat)
- **Google Firebase Cloud Messaging**: Pemberitahuan tolak Android (teks pemberitahuan dan token sahaja, tidak termasuk kandungan sembang); lokasi: Luar Malaysia (rangkaian global Google)
- **Apple Push Notification service (APNs)**: Pemberitahuan tolak iOS (teks pemberitahuan dan token sahaja, tidak termasuk kandungan sembang); lokasi: Luar Malaysia$t$);
select pg_temp.legal_patch('dpa', 'body_zh',
  $t$腾讯云实时音视频 TRTC（开通通话后的音视频传输）、Maileroo（系统邮件）$t$,
  $t$腾讯云实时音视频 TRTC（通话音视频传输）、Google Firebase Cloud Messaging 与 Apple 推送通知服务（推送通知，不含聊天正文）、Maileroo（系统邮件）$t$);
select pg_temp.legal_patch('dpa', 'body_en',
  $t$Tencent Cloud Real-Time Communication TRTC (audio/video transport once calls are enabled) and Maileroo (system email)$t$,
  $t$Tencent Cloud Real-Time Communication TRTC (call audio/video transport), Google Firebase Cloud Messaging and Apple Push Notification service (push notifications, never chat content) and Maileroo (system email)$t$);
select pg_temp.legal_patch('dpa', 'body_ms',
  $t$Tencent Cloud Real-Time Communication TRTC (penghantaran audio/video apabila panggilan diaktifkan) dan Maileroo (e-mel sistem)$t$,
  $t$Tencent Cloud Real-Time Communication TRTC (penghantaran audio/video panggilan), Google Firebase Cloud Messaging dan Apple Push Notification service (pemberitahuan tolak, tanpa kandungan sembang) dan Maileroo (e-mel sistem)$t$);
select pg_temp.legal_patch('admin_privacy', 'body_zh',
  $t$3. 登录与操作日志：安全审计；$t$,
  $t$3. 登录与操作日志、设备推送令牌：安全审计，以及发送讯息、来电与站内通知；$t$);
select pg_temp.legal_patch('admin_privacy', 'body_en',
  $t$3. Sign-in and activity logs: security audits;$t$,
  $t$3. Sign-in and activity logs, device push tokens: security audits, and message, call and in-app notifications;$t$);
select pg_temp.legal_patch('admin_privacy', 'body_ms',
  $t$3. Log masuk dan log aktiviti: audit keselamatan;$t$,
  $t$3. Log masuk dan log aktiviti, token pemberitahuan tolak peranti: audit keselamatan, serta pemberitahuan mesej, panggilan dan dalam aplikasi;$t$);
select pg_temp.legal_patch('admin_privacy', 'body_zh',
  $t$开通通话后音视频经腾讯云 TRTC 传输。$t$,
  $t$通话音视频经腾讯云 TRTC 传输；推送通知经 Google Firebase Cloud Messaging（Android）与 Apple 推送通知服务（iOS）发送。$t$);
select pg_temp.legal_patch('admin_privacy', 'body_en',
  $t$once calls are enabled, audio and video travel through Tencent Cloud TRTC.$t$,
  $t$call audio and video travel through Tencent Cloud TRTC; push notifications are sent through Google Firebase Cloud Messaging (Android) and Apple Push Notification service (iOS).$t$);
select pg_temp.legal_patch('admin_privacy', 'body_ms',
  $t$apabila panggilan diaktifkan, audio dan video melalui Tencent Cloud TRTC.$t$,
  $t$audio dan video panggilan melalui Tencent Cloud TRTC; pemberitahuan tolak dihantar melalui Google Firebase Cloud Messaging (Android) and Apple Push Notification service (iOS).$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$3. 司机上班期间的实时位置：只供所属企业调度，下班即清除；$t$,
  $t$3. 司机上班期间的实时位置（你在系统中允许“始终”共享位置时，App 在后台或未在使用中也会继续上报，通知栏显示“上班中”）：只供所属企业调度，下班即停止并清除；$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$3. A driver's live location while on duty: for the company's dispatch only, cleared when going off duty;$t$,
  $t$3. A driver's live location while on duty (if you allow "Always" location access, reporting continues while the app is in the background or not in use, with an "On duty" notification shown): for the company's dispatch only, stopped and cleared when going off duty;$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$3. Lokasi masa nyata pemandu semasa bertugas: hanya untuk penghantaran oleh syarikat, dikosongkan apabila tamat tugas;$t$,
  $t$3. Lokasi masa nyata pemandu semasa bertugas (jika anda membenarkan akses lokasi "Sentiasa", pelaporan diteruskan ketika aplikasi di latar belakang atau tidak digunakan, dengan pemberitahuan bertugas dipaparkan): hanya untuk penghantaran oleh syarikat, dihentikan dan dikosongkan apabila tamat tugas;$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$6. 设备信息与操作日志：安全审计与故障排查。$t$,
  $t$6. 设备信息（含推送令牌）与操作日志：安全审计、故障排查，以及发送讯息、来电与站内通知（推送不含聊天正文）。$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$6. Device information and activity logs: for security audits and troubleshooting.$t$,
  $t$6. Device information (including push tokens) and activity logs: for security audits, troubleshooting, and message, call and in-app notifications (push notifications never include chat content).$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$6. Maklumat peranti dan log aktiviti: untuk audit keselamatan dan penyelesaian masalah.$t$,
  $t$6. Maklumat peranti (termasuk token pemberitahuan tolak) dan log aktiviti: untuk audit keselamatan, penyelesaian masalah, serta pemberitahuan mesej, panggilan dan dalam aplikasi (pemberitahuan tolak tidak mengandungi kandungan sembang).$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$开通通话后音视频经腾讯云实时音视频（TRTC）传输。$t$,
  $t$通话音视频经腾讯云实时音视频（TRTC）传输；推送通知经 Google Firebase Cloud Messaging（Android）与 Apple 推送通知服务（iOS）发送。$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$once calls are enabled, audio and video travel through Tencent Cloud Real-Time Communication (TRTC).$t$,
  $t$call audio and video travel through Tencent Cloud Real-Time Communication (TRTC); push notifications are sent through Google Firebase Cloud Messaging (Android) and Apple Push Notification service (iOS).$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$apabila panggilan diaktifkan, audio dan video melalui Tencent Cloud Real-Time Communication (TRTC).$t$,
  $t$audio dan video panggilan melalui Tencent Cloud Real-Time Communication (TRTC); pemberitahuan tolak dihantar melalui Google Firebase Cloud Messaging (Android) and Apple Push Notification service (iOS).$t$);
select pg_temp.legal_patch('manual_driver', 'body_zh',
  $t$首页打开“上班”后，App 会上报你的位置，只有所属企业能看到；下班后位置立即清除。$t$,
  $t$首页打开“上班”后，App 会上报你的位置（允许“始终”共享位置时，App 在后台也会继续上报，通知栏显示“上班中”），只有所属企业能看到；下班后立即停止上报并清除位置。$t$);
select pg_temp.legal_patch('manual_driver', 'body_en',
  $t$the app reports your location, visible only to your company; it is cleared as soon as you go off duty.$t$,
  $t$the app reports your location (if you allow "Always" location access, it keeps reporting in the background with an "On duty" notification), visible only to your company; reporting stops and the location is cleared as soon as you go off duty.$t$);
select pg_temp.legal_patch('manual_driver', 'body_ms',
  $t$aplikasi melaporkan lokasi anda, yang hanya boleh dilihat oleh syarikat anda; lokasi dikosongkan sebaik sahaja anda tamat tugas.$t$,
  $t$aplikasi melaporkan lokasi anda (jika anda membenarkan akses lokasi "Sentiasa", ia terus melaporkan di latar belakang dengan pemberitahuan bertugas), yang hanya boleh dilihat oleh syarikat anda; pelaporan dihentikan dan lokasi dikosongkan sebaik sahaja anda tamat tugas.$t$);

update public.legal_documents set version = 'V1.3', effective_on = date '2026-12-06'
 where code in ('admin_privacy', 'dpa', 'end_user_privacy', 'manual_driver', 'third_parties');

do $$
begin
    if (select count(*) from public.legal_documents where version = 'V1.3') <> 5 then
        raise exception 'legal_v1_3: expected 5 updated documents';
    end if;
end $$;
