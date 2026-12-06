-- =====================================================================
-- 政策文件 V1.4：头像与微信号、同步讯息 / 同步数据与保存期限、单设备登录、本机聊天记录与备份（中 / 英 / 马来三语）
-- =====================================================================
-- 改动（终端隐私政策、服务商隐私政策）：
--   * 收集的资料：头像、昵称、微信号（自愿填写）；当前登录设备名称（一个账号只能在一台设备登录）；
--   * 聊天：关闭“同步讯息”时服务器只做转送，送达后删除，记录与附件只保存在用户设备；开启时保存 3 个月后压缩、
--     6 个月后软删除（可申请恢复）、9 个月永久删除；
--   * 通知与个人设置：关闭“同步数据”时服务器只保存 30 天通知；开启时 6 个月软删除、9 个月永久删除；
--   * 本机聊天备份只存在用户设备，平台无法读取。
-- 只做逐句替换（每句必须在 V1.3 正文里恰好出现一次，否则迁移失败），改版后用户会被要求重新同意。
-- ⚠️ 上线前请由马来西亚执业律师审阅。

create or replace function pg_temp.legal_patch(p_code text, p_col text, p_old text, p_new text) returns void
language plpgsql as $$
declare v_body text; v_n int;
begin
    execute format('select %I from public.legal_documents where code = $1', p_col) into v_body using p_code;
    v_n := (length(v_body) - length(replace(v_body, p_old, ''))) / greatest(length(p_old), 1);
    if v_n <> 1 then
        raise exception 'legal_v1_4: % / % 中待替换文字出现 % 次（应为 1）：%', p_code, p_col, v_n, left(p_old, 40);
    end if;
    execute format('update public.legal_documents set %I = replace(%I, $1, $2) where code = $3', p_col, p_col)
      using p_old, p_new, p_code;
end $$;

select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$1. 姓名、手机号、邮箱、用户号：开设账号、联系与通知；$t$,
  $t$1. 姓名、手机号、邮箱、用户号，以及你自愿填写的头像、昵称与微信号：开设账号、联系与通知，让同事与聊天对象认出你；$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$1. Name, phone, email and user ID: to open your account, contact you and send notifications;$t$,
  $t$1. Name, phone, email and user ID, plus the profile photo, nickname and WeChat ID you choose to add: to open your account, contact you, send notifications and let colleagues and chat contacts recognise you;$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$1. Nama, telefon, e-mel dan ID pengguna: untuk membuka akaun, menghubungi anda dan menghantar pemberitahuan;$t$,
  $t$1. Nama, telefon, e-mel dan ID pengguna, serta foto profil, nama panggilan dan ID WeChat yang anda pilih untuk tambah: untuk membuka akaun, menghubungi anda, menghantar pemberitahuan dan membolehkan rakan sekerja serta kenalan sembang mengenali anda;$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$5. 聊天讯息、图片、视频、语音、文件与通话记录（不录音）：提供沟通服务；$t$,
  $t$5. 聊天讯息、图片、视频、语音、文件与通话记录（不录音）：提供沟通服务。关闭“同步讯息”（默认）时，服务器只负责转送，对方收到后删除，聊天记录与附件只保存在你的设备；开启后保存在服务器，换设备登录也能看到；$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$5. Chat messages, photos, videos, voice notes, files and call records (calls are not recorded): to provide communication;$t$,
  $t$5. Chat messages, photos, videos, voice notes, files and call records (calls are not recorded): to provide communication. With "Sync messages" off (the default), the server only relays messages and deletes them after delivery, and your chat history and attachments are kept only on your device; with it on, they are kept on the server so you can see them after switching devices;$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$5. Mesej sembang, foto, video, nota suara, fail dan rekod panggilan (panggilan tidak dirakam): untuk menyediakan komunikasi;$t$,
  $t$5. Mesej sembang, foto, video, nota suara, fail dan rekod panggilan (panggilan tidak dirakam): untuk menyediakan komunikasi. Apabila "Segerak mesej" dimatikan (lalai), pelayan hanya menyampaikan mesej dan memadamnya selepas dihantar, dan sejarah sembang serta lampiran disimpan pada peranti anda sahaja; apabila dihidupkan, ia disimpan di pelayan supaya anda boleh melihatnya selepas menukar peranti;$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$6. 设备信息（含推送令牌）与操作日志：$t$,
  $t$6. 设备信息（含推送令牌与当前登录设备名称；一个账号只能在一台设备登录，在新设备登录后旧设备自动退出）与操作日志：$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$6. Device information (including push tokens) and activity logs:$t$,
  $t$6. Device information (including push tokens and the name of the signed-in device; an account can be signed in on one device only, and signing in on a new device signs out the old one) and activity logs:$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$6. Maklumat peranti (termasuk token pemberitahuan tolak) dan log aktiviti:$t$,
  $t$6. Maklumat peranti (termasuk token pemberitahuan tolak dan nama peranti yang log masuk; satu akaun hanya boleh log masuk pada satu peranti, dan log masuk pada peranti baharu akan mengelog keluar peranti lama) dan log aktiviti:$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_zh',
  $t$通话记录 2 年；查找记录 90 天。到期资料由系统每天自动清理。$t$,
  $t$通话记录 2 年；查找记录 90 天。聊天：关闭“同步讯息”时送达后 24 小时内删除（30 天未送达也删除）；开启“同步讯息”或官方客服会话时满 3 个月压缩（照片降低画质），满 6 个月删除（6 个月内可申请恢复），满 9 个月永久删除。通知：关闭“同步数据”时保存 30 天；开启时满 6 个月删除（可申请恢复），满 9 个月永久删除。头像与微信号在账号存续期间保存，注销时删除。到期资料由系统自动清理。你在设备上的聊天记录与“聊天备份”只存在你的设备，平台无法读取，卸载 App 时随之删除。$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_en',
  $t$call records for 2 years; lookup records for 90 days. Expired data is deleted automatically every day.$t$,
  $t$call records for 2 years; lookup records for 90 days. Chats: with "Sync messages" off, deleted within 24 hours of delivery (or after 30 days if undelivered); with it on, or in official support chats, compressed after 3 months (photos at lower quality), deleted after 6 months (restorable on request within 6 months) and permanently deleted at 9 months. Notifications: with "Sync data" off, kept for 30 days; with it on, deleted after 6 months (restorable on request) and permanently deleted at 9 months. Profile photo and WeChat ID are kept while the account exists and deleted with it. Expired data is deleted automatically. Chat history and "Chat backup" files on your device stay on your device only, cannot be read by the Platform, and are removed when you uninstall the app.$t$);
select pg_temp.legal_patch('end_user_privacy', 'body_ms',
  $t$rekod panggilan selama 2 tahun; rekod carian selama 90 hari. Data yang tamat tempoh dipadam secara automatik setiap hari.$t$,
  $t$rekod panggilan selama 2 tahun; rekod carian selama 90 hari. Sembang: apabila "Segerak mesej" dimatikan, dipadam dalam 24 jam selepas dihantar (atau selepas 30 hari jika tidak dihantar); apabila dihidupkan, atau dalam sembang sokongan rasmi, dimampatkan selepas 3 bulan (foto dengan kualiti lebih rendah), dipadam selepas 6 bulan (boleh dipulihkan atas permintaan dalam tempoh 6 bulan) dan dipadam kekal pada 9 bulan. Pemberitahuan: apabila "Segerak data" dimatikan, disimpan selama 30 hari; apabila dihidupkan, dipadam selepas 6 bulan (boleh dipulihkan atas permintaan) dan dipadam kekal pada 9 bulan. Foto profil dan ID WeChat disimpan selagi akaun wujud dan dipadam bersamanya. Data yang tamat tempoh dipadam secara automatik. Sejarah sembang dan fail "Sandaran sembang" pada peranti anda kekal pada peranti anda sahaja, tidak boleh dibaca oleh Platform, dan dibuang apabila anda menyahpasang aplikasi.$t$);
select pg_temp.legal_patch('admin_privacy', 'body_zh',
  $t$1. 姓名、邮箱、手机号、用户号、企业角色：开设与管理账号、订阅通知、技术支持；$t$,
  $t$1. 姓名、邮箱、手机号、用户号、企业角色，以及你自愿填写的头像、昵称与微信号：开设与管理账号、订阅通知、技术支持；$t$);
select pg_temp.legal_patch('admin_privacy', 'body_en',
  $t$1. Name, email, phone, user ID and company role: to open and manage accounts, send subscription notices and provide support;$t$,
  $t$1. Name, email, phone, user ID and company role, plus the profile photo, nickname and WeChat ID you choose to add: to open and manage accounts, send subscription notices and provide support;$t$);
select pg_temp.legal_patch('admin_privacy', 'body_ms',
  $t$1. Nama, e-mel, telefon, ID pengguna dan peranan syarikat: untuk membuka dan mengurus akaun, menghantar notis langganan dan memberi sokongan;$t$,
  $t$1. Nama, e-mel, telefon, ID pengguna dan peranan syarikat, serta foto profil, nama panggilan dan ID WeChat yang anda pilih untuk tambah: untuk membuka dan mengurus akaun, menghantar notis langganan dan memberi sokongan;$t$);
select pg_temp.legal_patch('admin_privacy', 'body_zh',
  $t$3. 登录与操作日志、设备推送令牌：$t$,
  $t$3. 登录与操作日志、设备推送令牌、当前登录设备名称（一个账号只能在一台设备登录）：$t$);
select pg_temp.legal_patch('admin_privacy', 'body_en',
  $t$3. Sign-in and activity logs, device push tokens:$t$,
  $t$3. Sign-in and activity logs, device push tokens and the name of the signed-in device (an account can be signed in on one device only):$t$);
select pg_temp.legal_patch('admin_privacy', 'body_ms',
  $t$3. Log masuk dan log aktiviti, token pemberitahuan tolak peranti:$t$,
  $t$3. Log masuk dan log aktiviti, token pemberitahuan tolak peranti dan nama peranti yang log masuk (satu akaun hanya boleh log masuk pada satu peranti):$t$);
select pg_temp.legal_patch('admin_privacy', 'body_zh',
  $t$4. 聊天讯息、附件、通话记录：提供沟通服务。$t$,
  $t$4. 聊天讯息、附件、通话记录：提供沟通服务。关闭“同步讯息”（默认）时服务器只负责转送，对方收到后删除，记录只保存在你的设备；开启后保存在服务器，换设备登录也能看到。$t$);
select pg_temp.legal_patch('admin_privacy', 'body_en',
  $t$4. Chat messages, attachments and call records: to provide communication.$t$,
  $t$4. Chat messages, attachments and call records: to provide communication. With "Sync messages" off (the default), the server only relays messages and deletes them after delivery, and history is kept only on your device; with it on, it is kept on the server so you can see it after switching devices.$t$);
select pg_temp.legal_patch('admin_privacy', 'body_ms',
  $t$4. Mesej sembang, lampiran dan rekod panggilan: untuk menyediakan komunikasi.$t$,
  $t$4. Mesej sembang, lampiran dan rekod panggilan: untuk menyediakan komunikasi. Apabila "Segerak mesej" dimatikan (lalai), pelayan hanya menyampaikan mesej dan memadamnya selepas dihantar, dan sejarah disimpan pada peranti anda sahaja; apabila dihidupkan, ia disimpan di pelayan supaya anda boleh melihatnya selepas menukar peranti.$t$);
select pg_temp.legal_patch('admin_privacy', 'body_zh',
  $t$订阅、收款与操作日志保存 7 年。$t$,
  $t$订阅、收款与操作日志保存 7 年；头像与微信号在账号存续期间保存，注销时删除。聊天：关闭“同步讯息”时送达后 24 小时内删除；开启“同步讯息”或官方客服会话时满 3 个月压缩，满 6 个月删除（可申请恢复），满 9 个月永久删除。通知：关闭“同步数据”时保存 30 天；开启时满 6 个月删除，满 9 个月永久删除。设备上的聊天记录与“聊天备份”只存在你的设备，平台无法读取。$t$);
select pg_temp.legal_patch('admin_privacy', 'body_en',
  $t$subscription, payment and audit records are kept for 7 years.$t$,
  $t$subscription, payment and audit records are kept for 7 years; profile photo and WeChat ID are kept while the account exists and deleted with it. Chats: with "Sync messages" off, deleted within 24 hours of delivery; with it on, or in official support chats, compressed after 3 months, deleted after 6 months (restorable on request) and permanently deleted at 9 months. Notifications: with "Sync data" off, kept for 30 days; with it on, deleted after 6 months and permanently deleted at 9 months. Chat history and "Chat backup" files on your device stay on your device only and cannot be read by the Platform.$t$);
select pg_temp.legal_patch('admin_privacy', 'body_ms',
  $t$rekod langganan, bayaran dan audit disimpan selama 7 tahun.$t$,
  $t$rekod langganan, bayaran dan audit disimpan selama 7 tahun; foto profil dan ID WeChat disimpan selagi akaun wujud dan dipadam bersamanya. Sembang: apabila "Segerak mesej" dimatikan, dipadam dalam 24 jam selepas dihantar; apabila dihidupkan, atau dalam sembang sokongan rasmi, dimampatkan selepas 3 bulan, dipadam selepas 6 bulan (boleh dipulihkan atas permintaan) dan dipadam kekal pada 9 bulan. Pemberitahuan: apabila "Segerak data" dimatikan, disimpan selama 30 hari; apabila dihidupkan, dipadam selepas 6 bulan dan dipadam kekal pada 9 bulan. Sejarah sembang dan fail "Sandaran sembang" pada peranti anda kekal pada peranti anda sahaja dan tidak boleh dibaca oleh Platform.$t$);

update public.legal_documents set version = 'V1.4', effective_on = date '2026-12-06'
 where code in ('admin_privacy', 'end_user_privacy');

do $$
begin
    if (select count(*) from public.legal_documents where version = 'V1.4') <> 2 then
        raise exception 'legal_v1_4: expected 2 updated documents';
    end if;
end $$;
