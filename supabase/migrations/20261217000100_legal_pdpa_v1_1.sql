-- =====================================================================
-- 政策文件 V1.1：按 PDPA 2010 及《个人资料保护（修订）法令 2024》补充条款（中 / 英 / 马来三语）
-- =====================================================================
-- 更新：第 9 号企业管理员隐私政策、第 15 号终端隐私政策（两者需重新同意）、
--       第 5 号数据导出与删除政策、第 13 号安全事件响应预案、第 14 号第三方服务商披露。
-- 做法：在原文后追加“补充条款（V1.1）”，版本升为 V1.1；需同意的文件改版后，用户登录时会被要求重新同意。
-- ⚠️ 上线前请由马来西亚执业律师审阅。

create temp table legal_v11 (code text primary key, add_zh text, add_en text, add_ms text);

insert into legal_v11 values
-- ---------------------------------------------------------------- 15 终端隐私政策
('end_user_privacy',
$zh$

【补充条款（V1.1，依据 PDPA 2010 及 2024 年修订）】
1. 资料使用者：账号、身份认证（KYC）、聊天、官方客服与通话信令由 Stellar Elite Enterprise 作为资料使用者（data controller）处理；订单、派车、行程台账与人事资料由您所属或所使用的入驻企业作为资料使用者，平台作为资料处理者。
2. 收集的资料与目的：姓名、手机号、邮箱、用户号；身份证件（MyKad / 护照）照片及识别出的证件号码、出生日期、地址，用于核实身份与防范冒用；司机上班期间的实时位置，仅供所属企业调度；聊天讯息、图片、视频、语音、文件、位置与通话记录，用于提供沟通服务；设备与操作日志，用于安全审计。
3. 敏感资料：我们不收集生物特征资料。如以后启用人脸核身，会另行取得您的明确同意。
4. 找到您的方式：其他用户只能凭您的用户号或完整手机号精确找到您，平台不提供可浏览的用户目录；您可在“我的”页关闭“允许别人用手机号找到我”，也可以拉黑、举报其他用户。
5. 跨境传输：资料存放于 Supabase（Amazon Web Services 新加坡区域）；证件识别与地图搜索经 Google Cloud 处理；启用通话后音视频经腾讯云实时音视频（TRTC）传输。上述地区或服务商具备与 PDPA 实质相似的保护水平，或已由合同约束（PDPA 第 129 条）。
6. 保存期限：见 App“隐私与个人资料”中的保存期限表；订单、财务与操作日志依《1967 年所得税法令》与《2016 年公司法令》保存 7 年。
7. 您的权利：查阅、更正、删除（注销账号）、资料可携、撤回同意、限制处理。可在 App“我的 → 隐私与个人资料”自助导出本人资料或提交请求，平台于 21 天内答复。撤回同意可能导致无法继续使用相关功能。
8. 资料外泄：如发生可能造成重大损害的外泄，平台会依 PDPA 第 12B 条及专员指引的期限通报个人资料保护专员，并通知受影响的用户。
9. 资料保护主任（DPO）：联系方式以 App“隐私与个人资料”页显示为准（目前为 info@stellartechstudio.com）。$zh$,
$en$

[Supplementary Terms (V1.1), under the PDPA 2010 as amended in 2024]
1. Data user: Stellar Elite Enterprise is the data controller for accounts, identity verification (KYC), chat, official support and call signalling. For bookings, dispatch, trip records and HR data, the transport company you belong to or use is the data controller and the platform acts as its data processor.
2. Data and purposes: name, phone, email and user ID; photos of your identity document (MyKad / passport) and the ID number, date of birth and address read from it, to verify identity and prevent impersonation; a driver's live location while on duty, for the company's dispatch only; chat messages, photos, videos, voice notes, files, locations and call records, to provide communication; device and activity logs, for security audits.
3. Sensitive data: we do not collect biometric data. If face verification is introduced later, we will ask for your explicit consent first.
4. How others find you: other users can find you only by your exact user ID or full phone number; there is no browsable directory. You can turn off "Let others find me by phone" under Me, and block or report other users.
5. Cross-border transfer: data is stored with Supabase (Amazon Web Services, Singapore region); document recognition and map search are processed by Google Cloud; once calls are enabled, audio and video are carried by Tencent Cloud TRTC. These locations or providers offer protection substantially similar to the PDPA or are bound by contract (PDPA s.129).
6. Retention: see the retention table under "Privacy & personal data" in the app. Bookings, financial records and audit logs are kept for 7 years under the Income Tax Act 1967 and the Companies Act 2016.
7. Your rights: access, correction, deletion (account closure), data portability, withdrawal of consent and limiting processing. Export your data or submit a request under Me → Privacy & personal data; we reply within 21 days. Withdrawing consent may stop related features from working.
8. Data breaches: if a breach is likely to cause significant harm, we will notify the Personal Data Protection Commissioner within the period set by PDPA s.12B and the Commissioner's guidelines, and notify affected users.
9. Data Protection Officer (DPO): see the contact shown on the "Privacy & personal data" page (currently info@stellartechstudio.com).$en$,
$ms$

[Terma Tambahan (V1.1), di bawah PDPA 2010 sebagaimana dipinda pada 2024]
1. Pengguna data: Stellar Elite Enterprise ialah pengawal data bagi akaun, pengesahan identiti (KYC), sembang, sokongan rasmi dan isyarat panggilan. Bagi tempahan, penghantaran, rekod perjalanan dan data sumber manusia, syarikat pengangkutan anda ialah pengawal data dan platform bertindak sebagai pemproses data.
2. Data dan tujuan: nama, telefon, e-mel dan ID pengguna; foto dokumen identiti (MyKad / pasport) serta nombor, tarikh lahir dan alamat yang dibaca daripadanya, untuk mengesahkan identiti dan mencegah penyamaran; lokasi langsung pemandu semasa bertugas, untuk penghantaran oleh syarikat sahaja; mesej sembang, foto, video, nota suara, fail, lokasi dan rekod panggilan, untuk menyediakan komunikasi; log peranti dan aktiviti, untuk audit keselamatan.
3. Data sensitif: kami tidak mengumpul data biometrik. Jika pengesahan wajah diperkenalkan kelak, kami akan meminta persetujuan nyata anda terlebih dahulu.
4. Cara orang lain menemui anda: pengguna lain hanya boleh menemui anda melalui ID pengguna yang tepat atau nombor telefon penuh; tiada direktori yang boleh dilayari. Anda boleh mematikan "Benarkan orang lain mencari saya melalui telefon" di bawah Saya, serta menyekat atau melaporkan pengguna lain.
5. Pemindahan rentas sempadan: data disimpan oleh Supabase (Amazon Web Services, rantau Singapura); pengecaman dokumen dan carian peta diproses oleh Google Cloud; apabila panggilan diaktifkan, audio dan video dihantar melalui Tencent Cloud TRTC. Lokasi atau pembekal ini menawarkan perlindungan yang sebahagian besarnya serupa dengan PDPA atau terikat dengan kontrak (PDPA s.129).
6. Tempoh simpanan: lihat jadual tempoh simpanan di "Privasi & data peribadi" dalam aplikasi. Tempahan, rekod kewangan dan log audit disimpan selama 7 tahun di bawah Akta Cukai Pendapatan 1967 dan Akta Syarikat 2016.
7. Hak anda: akses, pembetulan, pemadaman (penutupan akaun), kemudahalihan data, penarikan balik persetujuan dan pengehadan pemprosesan. Eksport data anda atau hantar permintaan di Saya → Privasi & data peribadi; kami membalas dalam masa 21 hari. Penarikan balik persetujuan mungkin menyebabkan fungsi berkaitan tidak dapat digunakan.
8. Pelanggaran data: jika pelanggaran mungkin menyebabkan kemudaratan yang ketara, kami akan memaklumkan Pesuruhjaya Perlindungan Data Peribadi dalam tempoh yang ditetapkan oleh PDPA s.12B dan garis panduan Pesuruhjaya, serta memaklumkan pengguna yang terjejas.
9. Pegawai Perlindungan Data (DPO): rujuk butiran hubungan di halaman "Privasi & data peribadi" (kini info@stellartechstudio.com).$ms$),

-- ---------------------------------------------------------------- 9 企业管理员隐私政策
('admin_privacy',
$zh$

【补充条款（V1.1，依据 PDPA 2010 及 2024 年修订）】
1. 平台对企业管理员账号、企业资料认证（含 SSM K_BIS_INFO）、KYC 与聊天资料作为资料使用者；对企业录入的订单、司机、车辆等业务资料作为资料处理者，按《数据处理协议（DPA）》处理。
2. 企业作为其乘客、司机资料的资料使用者，须自行取得所需同意、委任资料保护主任（如适用），并在资料外泄时履行通报义务；平台会提供协助。
3. 跨境传输、保存期限、权利请求（21 天内答复）、资料外泄通报与 DPO 联系方式，同《途脉平台终端隐私政策》补充条款第 5 至 9 条。$zh$,
$en$

[Supplementary Terms (V1.1), under the PDPA 2010 as amended in 2024]
1. The platform is the data controller for company administrator accounts, company verification (including the SSM K_BIS_INFO), KYC and chat data, and the data processor for the bookings, drivers, vehicles and other business data a company enters, handled under the Data Processing Agreement (DPA).
2. As data controller for its passengers' and drivers' data, the company must obtain the required consents, appoint a Data Protection Officer where applicable, and meet breach-notification duties; the platform will assist.
3. Cross-border transfer, retention, data-rights requests (answered within 21 days), breach notification and the DPO contact follow clauses 5 to 9 of the Supplementary Terms of the End-User Privacy Policy.$en$,
$ms$

[Terma Tambahan (V1.1), di bawah PDPA 2010 sebagaimana dipinda pada 2024]
1. Platform ialah pengawal data bagi akaun pentadbir syarikat, pengesahan syarikat (termasuk SSM K_BIS_INFO), KYC dan data sembang, dan pemproses data bagi tempahan, pemandu, kenderaan dan data perniagaan lain yang dimasukkan oleh syarikat, dikendalikan di bawah Perjanjian Pemprosesan Data (DPA).
2. Sebagai pengawal data bagi data penumpang dan pemandunya, syarikat mesti mendapatkan persetujuan yang diperlukan, melantik Pegawai Perlindungan Data jika berkenaan, dan memenuhi kewajipan pemberitahuan pelanggaran; platform akan membantu.
3. Pemindahan rentas sempadan, tempoh simpanan, permintaan hak data (dibalas dalam 21 hari), pemberitahuan pelanggaran dan hubungan DPO mengikut fasal 5 hingga 9 Terma Tambahan Dasar Privasi Pengguna Akhir.$ms$),

-- ---------------------------------------------------------------- 5 数据导出与删除政策
('data_export',
$zh$

【补充条款（V1.1）】
1. 个人用户可在 App“我的 → 隐私与个人资料”自助导出本人资料（JSON 格式，满足资料可携权），或提交查阅、更正、删除、撤回同意等请求，平台于 21 天内答复。
2. 注销账号时：个人资料匿名化，身份证件照片与本人发送的聊天讯息、附件删除；订单、财务记录与操作日志依法匿名保留 7 年后清除。
3. 各类资料的保存期限公示于 App 内的保存期限表，到期资料由系统每日自动清理。$zh$,
$en$

[Supplementary Terms (V1.1)]
1. Individual users can export their own data (JSON, for data portability) under Me → Privacy & personal data, or submit access, correction, deletion or consent-withdrawal requests; we reply within 21 days.
2. On account closure, personal details are anonymised, identity-document photos and the user's sent chat messages and attachments are deleted; bookings, financial records and audit logs are kept anonymised for 7 years as required by law, then removed.
3. Retention periods for each data category are published in the in-app retention table; expired data is purged automatically every day.$en$,
$ms$

[Terma Tambahan (V1.1)]
1. Pengguna individu boleh mengeksport data sendiri (JSON, untuk kemudahalihan data) di Saya → Privasi & data peribadi, atau menghantar permintaan akses, pembetulan, pemadaman atau penarikan balik persetujuan; kami membalas dalam masa 21 hari.
2. Apabila akaun ditutup, butiran peribadi dianonimkan, foto dokumen identiti serta mesej dan lampiran sembang yang dihantar oleh pengguna dipadam; tempahan, rekod kewangan dan log audit disimpan tanpa nama selama 7 tahun seperti dikehendaki undang-undang, kemudian dipadam.
3. Tempoh simpanan setiap kategori data diterbitkan dalam jadual tempoh simpanan dalam aplikasi; data yang tamat tempoh dibersihkan secara automatik setiap hari.$ms$),

-- ---------------------------------------------------------------- 13 安全事件响应预案
('security_incident',
$zh$

【补充条款（V1.1）】
1. 平台设有资料外泄事件登记，记录发现时间、影响范围、受影响资料类别、通报专员与通知用户的时间及处置措施，记录不可删除，供监管查核。
2. 可能造成重大损害的外泄，平台依 PDPA 第 12B 条及个人资料保护专员指引的期限通报专员，并及时通知受影响的企业与用户。$zh$,
$en$

[Supplementary Terms (V1.1)]
1. The platform keeps a data-breach register recording when a breach was detected, its scope, affected data categories, when the Commissioner and users were notified, and the actions taken. Entries cannot be deleted and are available for regulatory inspection.
2. For breaches likely to cause significant harm, the platform notifies the Commissioner within the period set by PDPA s.12B and the Commissioner's guidelines, and promptly notifies affected companies and users.$en$,
$ms$

[Terma Tambahan (V1.1)]
1. Platform menyimpan daftar pelanggaran data yang merekodkan masa pelanggaran dikesan, skopnya, kategori data terjejas, masa Pesuruhjaya dan pengguna dimaklumkan, serta tindakan yang diambil. Rekod tidak boleh dipadam dan tersedia untuk pemeriksaan pihak berkuasa.
2. Bagi pelanggaran yang mungkin menyebabkan kemudaratan ketara, platform memaklumkan Pesuruhjaya dalam tempoh yang ditetapkan oleh PDPA s.12B dan garis panduan Pesuruhjaya, serta segera memaklumkan syarikat dan pengguna yang terjejas.$ms$),

-- ---------------------------------------------------------------- 14 第三方服务商披露
('third_parties',
$zh$

【补充条款（V1.1）】
7. Amazon Web Services（经 Supabase）：数据库与文件存储所在的云基础设施（新加坡区域）；
8. Google Cloud：证件文字识别（Vision）、地点搜索与地图图片（Places / Maps）、后台端内嵌地图；
9. 腾讯云实时音视频（TRTC）：App 内语音 / 视频通话的音视频传输（启用后适用）。
以上均属跨境处理，平台以合同约束其保密与安全义务（PDPA 第 129 条）。$zh$,
$en$

[Supplementary Terms (V1.1)]
7. Amazon Web Services (via Supabase): cloud infrastructure for the database and file storage (Singapore region);
8. Google Cloud: document text recognition (Vision), place search and map images (Places / Maps), and the embedded map in the admin app;
9. Tencent Cloud Real-Time Communication (TRTC): audio and video for in-app voice and video calls (once enabled).
These involve cross-border processing; the platform binds each provider to confidentiality and security obligations by contract (PDPA s.129).$en$,
$ms$

[Terma Tambahan (V1.1)]
7. Amazon Web Services (melalui Supabase): infrastruktur awan bagi pangkalan data dan storan fail (rantau Singapura);
8. Google Cloud: pengecaman teks dokumen (Vision), carian tempat dan imej peta (Places / Maps), serta peta terbenam dalam aplikasi pentadbir;
9. Tencent Cloud Real-Time Communication (TRTC): audio dan video bagi panggilan suara dan video dalam aplikasi (apabila diaktifkan).
Ini melibatkan pemprosesan rentas sempadan; platform mengikat setiap pembekal dengan kewajipan kerahsiaan dan keselamatan melalui kontrak (PDPA s.129).$ms$);

update public.legal_documents d
   set body_zh = d.body_zh || v.add_zh,
       body_en = coalesce(d.body_en, d.body_zh) || v.add_en,
       body_ms = coalesce(d.body_ms, d.body_en, d.body_zh) || v.add_ms,
       version = 'V1.1',
       effective_on = date '2026-12-05'
  from legal_v11 v
 where d.code = v.code;

drop table legal_v11;
