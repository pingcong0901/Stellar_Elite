-- =====================================================================
-- 政策文件 V1.2：整篇重写（合并 V1.1 补充条款、去掉与系统不符的旧说法），中 / 英 / 马来三语
-- =====================================================================
-- 改动：
--   * 删除“超过 3 个月压缩归档”（系统没有这个机制），改为分类保存期限；
--   * 分清资料使用者 / 处理者：账号、KYC、聊天、客服由平台作为资料使用者；企业业务资料由企业作为资料使用者；
--   * 跨境传输（新加坡存放）由平台负责说明依据（PDPA s.129），不再写成“由入驻企业负责”；
--   * 第三方补全：AWS（经 Supabase）、Google Cloud（Vision / Places / Maps）、腾讯云 TRTC；
--   * 外泄：72 小时内通报专员（s.12B），处理者须尽快通知企业；
--   * Cookie：官网只用必要 Cookie，不用统计 Cookie；
--   * 手册按现行功能更新（老板 / 管理者角色、认证、套餐、聊天、上班定位、排班、报销）；
--   * 手册编号 34–36 改为 19–21，全部政策连续编号 1–21（与官网一致）。
-- 需同意的文件改版后，用户登录时会被要求重新同意。
-- ⚠️ 上线前请由马来西亚执业律师审阅。

create temp table legal_v12 (code text primary key, zh text not null, en text not null, ms text not null);

insert into legal_v12 values
-- ================================================================ 2 DPA
('dpa',
$zh$本协议依据马来西亚《2010 年个人资料保护法》（PDPA）及《2024 年个人资料保护（修订）法》订立，是《途脉企业入驻与软件订阅服务协议》的组成部分。

### 1. 双方角色
入驻企业是其订单、乘客、司机人事、车辆、行程台账、价格、报表等业务资料的资料使用者（数据控制者）；Stellar Elite Enterprise（下称“平台”）按入驻企业的指示处理这些资料，是资料处理者。
平台账号、身份认证（KYC）、企业资料认证、聊天、官方客服与通话信令由平台作为资料使用者自行处理，适用《途脉平台终端隐私政策》与《Stellar 服务商隐私政策》。

### 2. 处理目的与范围
平台只为提供 SaaS 软件服务而处理业务资料：账号与权限、订单与派车记录、行程台账、司机与车辆资料、到期提醒、司机上班期间的位置、报表与导出、操作日志、故障排查、客服支持。平台不会把入驻企业的业务资料用于自身营销，也不会出售。

### 3. 平台的义务
1. 只按入驻企业通过系统功能或书面作出的指示处理资料；
2. 采取第 5 节的安全措施（PDPA 第 9 条保安原则同样适用于资料处理者）；
3. 能接触资料的人员负有保密义务；平台员工只在故障排查、客服必要时访问，平台管理员对企业订单只读，看不到司机位置和用户之间的聊天；
4. 协助入驻企业回应资料当事人的请求（第 6 节）和处理资料外泄（第 7 节）；
5. 服务终止后按第 8 节处理资料。

### 4. 子处理者与存放地点
入驻企业同意平台使用《第三方服务商披露政策》所列的子处理者，主要包括：Supabase（数据库、登录、文件存储，存放于 Amazon Web Services 新加坡区域 ap-southeast-1）、Google Cloud（证件文字识别、地点搜索与地图）、腾讯云实时音视频 TRTC（开通通话后的音视频传输）、Maileroo（系统邮件）。新增或更换子处理者时，平台会先更新该政策并通知入驻企业。
个人资料因此会传输并存放在马来西亚境外（新加坡）。平台依据 PDPA 第 129 条，选择对个人资料有实质相似保护、或以合同约束安全与保密义务的服务商，并负责说明传输依据。入驻企业应在其面向乘客、司机的隐私政策中告知资料存放于新加坡。

### 5. 安全措施
1. 数据库行级权限（RLS）按企业隔离，任何权限都在数据库强制执行；
2. 按角色授权：企业老板、管理者、受限管理者（按模块与分行授权）、司机；
3. 新增、修改、删除写入不可修改的操作日志；
4. 传输全程加密（TLS），存储由服务商加密；证件与聊天附件存放在私有存储空间；
5. 服务密钥只存放在服务端，不下发到任何 App；
6. 未登录的访问不能调用任何业务函数。

### 6. 资料当事人权利
乘客、司机向入驻企业提出查阅、更正、删除、资料可携或撤回同意的请求时，入驻企业可在后台直接修改或导出相关资料；需要平台协助的，发送至 support@stellartechstudio.com，平台会及时协助，使入驻企业能在 PDPA 规定的 21 天内答复。直接向平台提出、但属于入驻企业资料的请求，平台会转交入驻企业。

### 7. 资料外泄
平台发现涉及入驻企业资料的外泄，会尽快通知入驻企业，说明经过、影响的资料类别与人数、已采取的措施，并配合调查与补救。入驻企业作为资料使用者，负责依 PDPA 第 12B 条在 72 小时内通报个人资料保护专员并通知受影响的人；平台会提供所需资料。平台自身作为资料使用者的资料发生外泄时，由平台负责通报。

### 8. 保存、返还与删除
订阅有效期内，入驻企业可随时在后台导出订单、报表等资料。订单、收款与费用记录、操作日志保存 7 年（便于入驻企业履行《1967 年所得税法令》第 82 条与《2016 年公司法令》第 245 条的保存义务），期满由系统删除；其他资料按《客户数据导出与删除政策》与 App 内的保存期限表处理。

### 9. 联系
资料保护事务：以 App“我的 → 隐私与个人资料”页显示的资料保护主任（DPO）联系方式为准（目前为 info@stellartechstudio.com）。$zh$,
$en$This Agreement is made under Malaysia's Personal Data Protection Act 2010 (PDPA) and the Personal Data Protection (Amendment) Act 2024, and forms part of the Transit Pulse Company Onboarding and Software Subscription Agreement.

### 1. Roles
The Company is the data user (data controller) of its business data: bookings, passengers, driver HR records, vehicles, trip records, fares and reports. Stellar Elite Enterprise (the "Platform") processes that data on the Company's instructions as its data processor.
For platform accounts, identity verification (KYC), company verification, chat, official support and call signalling, the Platform is the data user in its own right; the Transit Pulse End-User Privacy Policy and the Stellar Provider Privacy Policy apply.

### 2. Purpose and scope
The Platform processes business data only to provide the SaaS service: accounts and permissions, booking and dispatch records, trip records, driver and vehicle data, expiry reminders, drivers' location while on duty, reports and exports, audit logs, troubleshooting and support. The Platform does not use the Company's business data for its own marketing and does not sell it.

### 3. Platform obligations
1. Process data only on the Company's instructions, given through the system or in writing;
2. Apply the security measures in Section 5 (the PDPA Security Principle in s.9 also applies to data processors);
3. Bind everyone with access to confidentiality; staff access data only for troubleshooting or support; platform administrators have read-only access to bookings and cannot see driver locations or chats between users;
4. Assist the Company with data subject requests (Section 6) and data breaches (Section 7);
5. Handle data after termination under Section 8.

### 4. Sub-processors and location
The Company agrees to the sub-processors listed in the Third-Party Service Provider Disclosure Policy, mainly: Supabase (database, sign-in and file storage, hosted on Amazon Web Services in Singapore, ap-southeast-1), Google Cloud (document text recognition, place search and maps), Tencent Cloud Real-Time Communication TRTC (audio/video transport once calls are enabled) and Maileroo (system email). Before adding or replacing a sub-processor, the Platform updates that policy and notifies the Company.
Personal data is therefore transferred to and stored outside Malaysia (Singapore). Under PDPA s.129 the Platform selects providers that offer substantially similar protection or are contractually bound to security and confidentiality, and is responsible for documenting the basis of the transfer. The Company should tell its passengers and drivers in its own privacy policy that data is stored in Singapore.

### 5. Security measures
1. Database row-level security (RLS) isolates each company; every permission is enforced in the database;
2. Role-based access: company owner, manager, restricted manager (by module and branch) and driver;
3. Every create, update and delete is written to an immutable audit log;
4. Encryption in transit (TLS) and at rest by the providers; ID documents and chat attachments are kept in private storage;
5. Service keys stay on the server and are never shipped in any app;
6. Unauthenticated requests cannot call any business function.

### 6. Data subject rights
When a passenger or driver asks the Company for access, correction, deletion, portability or withdrawal of consent, the Company can edit or export the data directly in the admin app. Where the Platform's help is needed, write to support@stellartechstudio.com; the Platform will help promptly so that the Company can reply within the 21 days required by the PDPA. Requests sent to the Platform about the Company's data are forwarded to the Company.

### 7. Data breaches
If the Platform discovers a breach affecting the Company's data, it notifies the Company without undue delay with what happened, the categories and number of people affected and the measures taken, and cooperates with the investigation and remediation. As data user, the Company is responsible for notifying the Personal Data Protection Commissioner within 72 hours under PDPA s.12B and for notifying affected individuals; the Platform provides the information needed. For data the Platform controls itself, the Platform makes the notifications.

### 8. Retention, return and deletion
During the subscription the Company can export bookings, reports and other data at any time. Booking, payment and expense records and audit logs are kept for 7 years (to support the Company's record-keeping duties under s.82 of the Income Tax Act 1967 and s.245 of the Companies Act 2016) and then deleted by the system. Other data is handled under the Customer Data Export and Deletion Policy and the in-app retention table.

### 9. Contact
Data protection matters: the Data Protection Officer (DPO) contact shown in the app under "Me → Privacy & personal data" (currently info@stellartechstudio.com).$en$,
$ms$Perjanjian ini dibuat di bawah Akta Perlindungan Data Peribadi 2010 (PDPA) Malaysia dan Akta Perlindungan Data Peribadi (Pindaan) 2024, dan merupakan sebahagian daripada Perjanjian Penyertaan Syarikat dan Langganan Perisian Transit Pulse.

### 1. Peranan
Syarikat ialah pengguna data (pengawal data) bagi data perniagaannya: tempahan, penumpang, rekod sumber manusia pemandu, kenderaan, rekod perjalanan, tambang dan laporan. Stellar Elite Enterprise ("Platform") memproses data tersebut atas arahan Syarikat sebagai pemproses data.
Bagi akaun platform, pengesahan identiti (KYC), pengesahan syarikat, sembang, sokongan rasmi dan isyarat panggilan, Platform ialah pengguna data dengan sendirinya; Dasar Privasi Pengguna Akhir Transit Pulse dan Dasar Privasi Penyedia Stellar terpakai.

### 2. Tujuan dan skop
Platform memproses data perniagaan hanya untuk menyediakan perkhidmatan SaaS: akaun dan kebenaran, rekod tempahan dan penghantaran, rekod perjalanan, data pemandu dan kenderaan, peringatan tamat tempoh, lokasi pemandu semasa bertugas, laporan dan eksport, log audit, penyelesaian masalah dan sokongan. Platform tidak menggunakan data perniagaan Syarikat untuk pemasarannya sendiri dan tidak menjualnya.

### 3. Kewajipan Platform
1. Memproses data hanya atas arahan Syarikat, sama ada melalui sistem atau secara bertulis;
2. Melaksanakan langkah keselamatan dalam Seksyen 5 (Prinsip Keselamatan PDPA s.9 juga terpakai kepada pemproses data);
3. Semua yang mempunyai akses terikat dengan kerahsiaan; kakitangan mengakses data hanya untuk penyelesaian masalah atau sokongan; pentadbir platform hanya boleh membaca tempahan dan tidak dapat melihat lokasi pemandu atau sembang antara pengguna;
4. Membantu Syarikat dengan permintaan subjek data (Seksyen 6) dan pelanggaran data (Seksyen 7);
5. Mengendalikan data selepas penamatan mengikut Seksyen 8.

### 4. Subpemproses dan lokasi
Syarikat bersetuju dengan subpemproses yang disenaraikan dalam Dasar Pendedahan Penyedia Perkhidmatan Pihak Ketiga, terutamanya: Supabase (pangkalan data, log masuk dan storan fail, dihoskan di Amazon Web Services Singapura, ap-southeast-1), Google Cloud (pengecaman teks dokumen, carian tempat dan peta), Tencent Cloud Real-Time Communication TRTC (penghantaran audio/video apabila panggilan diaktifkan) dan Maileroo (e-mel sistem). Sebelum menambah atau menukar subpemproses, Platform mengemas kini dasar tersebut dan memaklumkan Syarikat.
Oleh itu data peribadi dipindahkan dan disimpan di luar Malaysia (Singapura). Di bawah PDPA s.129, Platform memilih penyedia yang memberikan perlindungan yang pada dasarnya serupa atau terikat secara kontrak kepada keselamatan dan kerahsiaan, dan bertanggungjawab mendokumenkan asas pemindahan. Syarikat hendaklah memaklumkan penumpang dan pemandunya dalam dasar privasinya sendiri bahawa data disimpan di Singapura.

### 5. Langkah keselamatan
1. Keselamatan peringkat baris (RLS) pangkalan data mengasingkan setiap syarikat; setiap kebenaran dikuatkuasakan dalam pangkalan data;
2. Akses mengikut peranan: pemilik syarikat, pengurus, pengurus terhad (mengikut modul dan cawangan) dan pemandu;
3. Setiap penambahan, pindaan dan pemadaman direkodkan dalam log audit yang tidak boleh diubah;
4. Penyulitan semasa penghantaran (TLS) dan semasa disimpan oleh penyedia; dokumen pengenalan dan lampiran sembang disimpan dalam storan persendirian;
5. Kunci perkhidmatan kekal di pelayan dan tidak dimasukkan ke dalam mana-mana aplikasi;
6. Permintaan tanpa log masuk tidak boleh memanggil sebarang fungsi perniagaan.

### 6. Hak subjek data
Apabila penumpang atau pemandu meminta Syarikat untuk akses, pembetulan, pemadaman, kemudahalihan atau penarikan balik persetujuan, Syarikat boleh mengedit atau mengeksport data terus dalam aplikasi pentadbir. Jika bantuan Platform diperlukan, tulis kepada support@stellartechstudio.com; Platform akan membantu dengan segera supaya Syarikat dapat menjawab dalam tempoh 21 hari yang dikehendaki PDPA. Permintaan kepada Platform mengenai data Syarikat akan dimajukan kepada Syarikat.

### 7. Pelanggaran data
Jika Platform mengesan pelanggaran yang melibatkan data Syarikat, Platform memaklumkan Syarikat tanpa kelewatan yang tidak wajar tentang apa yang berlaku, kategori dan bilangan individu terjejas serta langkah yang diambil, dan bekerjasama dalam siasatan dan pemulihan. Sebagai pengguna data, Syarikat bertanggungjawab memaklumkan Pesuruhjaya Perlindungan Data Peribadi dalam tempoh 72 jam di bawah PDPA s.12B dan memaklumkan individu terjejas; Platform menyediakan maklumat yang diperlukan. Bagi data yang dikawal sendiri oleh Platform, Platform membuat pemberitahuan tersebut.

### 8. Penyimpanan, pemulangan dan pemadaman
Sepanjang langganan, Syarikat boleh mengeksport tempahan, laporan dan data lain pada bila-bila masa. Rekod tempahan, bayaran dan perbelanjaan serta log audit disimpan selama 7 tahun (bagi menyokong kewajipan penyimpanan rekod Syarikat di bawah s.82 Akta Cukai Pendapatan 1967 dan s.245 Akta Syarikat 2016) dan kemudian dipadam oleh sistem. Data lain dikendalikan mengikut Dasar Eksport dan Pemadaman Data Pelanggan dan jadual tempoh penyimpanan dalam aplikasi.

### 9. Hubungan
Hal perlindungan data: hubungan Pegawai Perlindungan Data (DPO) yang dipaparkan dalam aplikasi di "Saya → Privasi & data peribadi" (kini info@stellartechstudio.com).$ms$),

-- ================================================================ 4 租户隔离与数据安全
('tenant_security',
$zh$1. 多公司隔离：每家入驻企业的订单、司机、车辆、价格、报表等资料在数据库层用行级权限（RLS）隔离，一家企业无法读取或修改另一家企业的资料；所有权限都在数据库强制执行，不依赖 App 端检查。
2. 角色与授权：平台管理员、企业老板、管理者、受限管理者（只能使用被授权的模块与分行）、司机。订阅、员工管理、API 密钥只限企业老板。
3. 操作日志：订单、司机、车辆、价格、企业资料等的新增、修改、删除全部写入操作日志，任何人都不能修改或删除；企业可查看本企业的日志。
4. 加密：传输全程使用 TLS；数据库与文件存储由服务商加密；证件照片与聊天附件存放在私有存储空间，只有有权的用户才能读取。
5. 最少接触：平台员工只在故障排查、客服必要时访问资料并负有保密义务；平台管理员对企业订单只读，看不到司机实时位置，也看不到用户之间的聊天（只能看客服会话与用户提交的举报内容）。
6. 位置：司机位置只在上班时上报，下班即清除，只有所属企业能看到。
7. 禁止平台内部人员未经授权导出、分发租户业务资料。
8. 安全加固：未登录的访问不能调用任何业务函数；服务密钥只存放在服务端；定期检查数据库安全建议。$zh$,
$en$1. Company isolation: each company's bookings, drivers, vehicles, fares and reports are isolated in the database with row-level security (RLS); one company cannot read or change another's data. Every permission is enforced in the database, not by app-side checks.
2. Roles: platform administrator, company owner, manager, restricted manager (only the modules and branches granted) and driver. Subscription, staff management and API keys are owner-only.
3. Audit log: every create, update and delete of bookings, drivers, vehicles, fares, company details, etc. is written to an audit log that nobody can change or delete; companies can view their own log.
4. Encryption: TLS in transit; database and file storage encrypted at rest by the providers; ID photos and chat attachments are kept in private storage readable only by authorised users.
5. Minimal access: platform staff access data only for troubleshooting or support, under confidentiality; platform administrators have read-only access to bookings, cannot see drivers' live locations and cannot see chats between users (only support conversations and reported content).
6. Location: a driver's location is reported only while on duty, cleared when going off duty, and visible only to their company.
7. Platform staff may not export or distribute tenant business data without authorisation.
8. Hardening: unauthenticated requests cannot call any business function; service keys stay on the server; database security advisories are reviewed regularly.$en$,
$ms$1. Pengasingan syarikat: tempahan, pemandu, kenderaan, tambang dan laporan setiap syarikat diasingkan dalam pangkalan data dengan keselamatan peringkat baris (RLS); sesebuah syarikat tidak boleh membaca atau mengubah data syarikat lain. Setiap kebenaran dikuatkuasakan dalam pangkalan data, bukan melalui semakan dalam aplikasi.
2. Peranan: pentadbir platform, pemilik syarikat, pengurus, pengurus terhad (hanya modul dan cawangan yang diberi) dan pemandu. Langganan, pengurusan kakitangan dan kunci API hanya untuk pemilik.
3. Log audit: setiap penambahan, pindaan dan pemadaman tempahan, pemandu, kenderaan, tambang, maklumat syarikat dan lain-lain direkodkan dalam log audit yang tidak boleh diubah atau dipadam oleh sesiapa; syarikat boleh melihat log mereka sendiri.
4. Penyulitan: TLS semasa penghantaran; pangkalan data dan storan fail disulitkan oleh penyedia; foto pengenalan dan lampiran sembang disimpan dalam storan persendirian yang hanya boleh dibaca oleh pengguna yang dibenarkan.
5. Akses minimum: kakitangan platform mengakses data hanya untuk penyelesaian masalah atau sokongan, tertakluk kepada kerahsiaan; pentadbir platform hanya boleh membaca tempahan, tidak dapat melihat lokasi masa nyata pemandu dan tidak dapat melihat sembang antara pengguna (hanya perbualan sokongan dan kandungan yang dilaporkan).
6. Lokasi: lokasi pemandu dilaporkan hanya semasa bertugas, dikosongkan apabila tamat tugas, dan hanya boleh dilihat oleh syarikatnya.
7. Kakitangan platform tidak boleh mengeksport atau mengedarkan data perniagaan penyewa tanpa kebenaran.
8. Pengukuhan: permintaan tanpa log masuk tidak boleh memanggil sebarang fungsi perniagaan; kunci perkhidmatan kekal di pelayan; nasihat keselamatan pangkalan data disemak secara berkala.$ms$),

-- ================================================================ 5 客户数据导出与删除
('data_export',
$zh$### 1. 企业资料
1. 订阅有效期内，入驻企业可在后台自助导出订单台账、营运报表（CSV；商务版及以上可导出 Excel）；其他属于本企业的业务资料可发邮件至 support@stellartechstudio.com 申请导出。
2. 订阅终止或企业被关闭后，企业仍可在 30 天内申请导出；订单、收款与费用记录、操作日志保存 7 年后由系统删除；其他资料按 App 内的保存期限表处理。
3. 平台不会主动向第三方交付企业资料，除非收到马来西亚法定有权机关的正式文书；如法律允许，平台会先通知企业。

### 2. 个人资料
1. 每位用户可在 App“我的 → 隐私与个人资料”自助导出本人资料（JSON 文件，包括账号、个人资料、身份认证、同意记录、订单与行程、排班、报销、本人发送的讯息、通知与请求记录），满足查阅权与资料可携权。
2. 也可在同一页提交查阅、更正、资料可携、撤回同意等请求，平台于 21 天内答复。
3. 注销账号：在同一页申请，平台核实身份后执行——个人资料匿名化，身份证件照片、本人发送的聊天讯息与附件、通知、客服会话删除，登录账号永久停用；订单、财务记录、同意记录与操作日志依法匿名保留 7 年后删除。仍在营运的企业老板须先取消订阅或转交企业。

### 3. 到期自动清理
各类资料的保存期限公示于 App 内的保存期限表；系统每天自动清理到期资料（例如查找记录 90 天、通话记录 2 年、已读通知 1 年）。$zh$,
$en$### 1. Company data
1. During the subscription the Company can export its booking ledger and operating reports from the admin app (CSV; Excel on Business and above). Other business data can be requested at support@stellartechstudio.com.
2. After the subscription ends or the company is closed, the Company may still request an export within 30 days. Booking, payment and expense records and audit logs are kept for 7 years and then deleted by the system; other data follows the in-app retention table.
3. The Platform does not hand company data to third parties unless it receives a formal instrument from a competent Malaysian authority; where the law allows, the Platform notifies the Company first.

### 2. Personal data
1. Every user can export their own data in the app under "Me → Privacy & personal data" (a JSON file with account, profile, identity verification, consents, bookings and trips, shifts, expense claims, messages they sent, notifications and requests), meeting the rights of access and data portability.
2. On the same page users can submit access, correction, portability, consent-withdrawal and other requests; the Platform replies within 21 days.
3. Account deletion: requested on the same page and carried out after identity verification — the profile is anonymised; ID photos, messages and attachments the user sent, notifications and the support conversation are deleted; the login is permanently disabled. Booking, financial and consent records and audit logs are kept anonymised for 7 years as required by law, then deleted. Owners of an active company must first cancel the subscription or hand over the company.

### 3. Automatic clean-up
Retention periods for each category are published in the in-app retention table; the system deletes expired data every day (for example lookup records after 90 days, call records after 2 years, read notifications after 1 year).$en$,
$ms$### 1. Data syarikat
1. Sepanjang langganan, Syarikat boleh mengeksport lejar tempahan dan laporan operasi daripada aplikasi pentadbir (CSV; Excel bagi pelan Business dan ke atas). Data perniagaan lain boleh dipohon melalui support@stellartechstudio.com.
2. Selepas langganan tamat atau syarikat ditutup, Syarikat masih boleh memohon eksport dalam tempoh 30 hari. Rekod tempahan, bayaran dan perbelanjaan serta log audit disimpan selama 7 tahun dan kemudian dipadam oleh sistem; data lain mengikut jadual tempoh penyimpanan dalam aplikasi.
3. Platform tidak menyerahkan data syarikat kepada pihak ketiga melainkan menerima surat rasmi daripada pihak berkuasa Malaysia yang berwibawa; jika dibenarkan undang-undang, Platform memaklumkan Syarikat terlebih dahulu.

### 2. Data peribadi
1. Setiap pengguna boleh mengeksport data sendiri dalam aplikasi di "Saya → Privasi & data peribadi" (fail JSON yang mengandungi akaun, profil, pengesahan identiti, persetujuan, tempahan dan perjalanan, syif, tuntutan perbelanjaan, mesej yang dihantar, pemberitahuan dan permintaan), memenuhi hak akses dan kemudahalihan data.
2. Di halaman yang sama pengguna boleh menghantar permintaan akses, pembetulan, kemudahalihan, penarikan balik persetujuan dan lain-lain; Platform menjawab dalam tempoh 21 hari.
3. Pemadaman akaun: dipohon di halaman yang sama dan dilaksanakan selepas pengesahan identiti — profil dianonimkan; foto pengenalan, mesej dan lampiran yang dihantar, pemberitahuan dan perbualan sokongan dipadam; log masuk dinyahaktifkan secara kekal. Rekod tempahan, kewangan dan persetujuan serta log audit disimpan secara tanpa nama selama 7 tahun seperti dikehendaki undang-undang, kemudian dipadam. Pemilik syarikat yang masih aktif mesti membatalkan langganan atau menyerahkan syarikat terlebih dahulu.

### 3. Pembersihan automatik
Tempoh penyimpanan bagi setiap kategori diterbitkan dalam jadual tempoh penyimpanan dalam aplikasi; sistem memadam data yang tamat tempoh setiap hari (contohnya rekod carian selepas 90 hari, rekod panggilan selepas 2 tahun, pemberitahuan yang telah dibaca selepas 1 tahun).$ms$),

-- ================================================================ 6 内容与合规审核
('content_compliance',
$zh$1. 入驻企业上传的企业资料、协议、宣传文案、资质文件，由入驻企业保证真实合法。平台会对企业资料（含 SSM K_BIS_INFO）、身份证件与车辆证件做自动检测与人工审核，但不构成政府级核验；证件过期或未通过时，系统会冻结相关账号的派车等功能。
2. 投诉渠道：App 内“设置 → 协议与联系我们”、“途脉官方客服”会话，或邮件 support@stellartechstudio.com。可举报企业违规、无证营运、欺诈等。
3. 聊天举报：用户可在聊天中举报其他用户或群组（骚扰、诈骗、色情暴力、垃圾广告等），举报时保存相关讯息快照供平台处理。平台只能看到举报快照与客服会话，看不到用户之间的其他聊天。用户也可以随时拉黑对方。
4. 收到有效证据、监管函件后，平台会通知企业限期举证整改；逾期不配合，平台可以暂停、关闭租户或停用账号。
5. 全部投诉、举报、核查与处置记录留存归档，供监管查询。$zh$,
$en$1. Companies warrant that the company details, agreements, promotional materials and licences they upload are true and lawful. The Platform runs automated checks and manual reviews on company details (including the SSM K_BIS_INFO), identity documents and vehicle documents, but this is not a government-grade verification. When a document expires or fails review, the system freezes dispatch and related functions for that account.
2. Complaints: "Settings → Policies & contact" in the app, the "Transit Pulse Official Support" conversation, or email support@stellartechstudio.com. Users may report company violations, unlicensed operation, fraud and similar matters.
3. Chat reports: users can report another user or a group in chat (harassment, scams, sexual or violent content, spam, etc.); a snapshot of the relevant messages is saved for the Platform to review. The Platform can only see report snapshots and support conversations, not other chats between users. Users can also block others at any time.
4. On valid evidence or a regulator's letter, the Platform asks the company to respond and remedy within a deadline; if it does not cooperate, the Platform may suspend or close the tenant or disable accounts.
5. All complaints, reports, reviews and actions are archived for regulators.$en$,
$ms$1. Syarikat menjamin bahawa maklumat syarikat, perjanjian, bahan promosi dan lesen yang dimuat naik adalah benar dan sah. Platform menjalankan semakan automatik dan semakan manual ke atas maklumat syarikat (termasuk SSM K_BIS_INFO), dokumen pengenalan dan dokumen kenderaan, tetapi ini bukan pengesahan setaraf kerajaan. Apabila dokumen tamat tempoh atau gagal semakan, sistem membekukan penghantaran dan fungsi berkaitan bagi akaun tersebut.
2. Aduan: "Tetapan → Dasar & hubungan" dalam aplikasi, perbualan "Sokongan Rasmi Transit Pulse", atau e-mel support@stellartechstudio.com. Pengguna boleh melaporkan pelanggaran syarikat, operasi tanpa lesen, penipuan dan perkara serupa.
3. Laporan sembang: pengguna boleh melaporkan pengguna lain atau kumpulan dalam sembang (gangguan, penipuan, kandungan lucah atau ganas, spam dan lain-lain); petikan mesej berkaitan disimpan untuk semakan Platform. Platform hanya dapat melihat petikan laporan dan perbualan sokongan, bukan sembang lain antara pengguna. Pengguna juga boleh menyekat pihak lain pada bila-bila masa.
4. Apabila menerima bukti yang sah atau surat pengawal selia, Platform meminta syarikat memberi penjelasan dan membuat pembetulan dalam tempoh tertentu; jika tidak bekerjasama, Platform boleh menggantung atau menutup penyewa atau menyahaktifkan akaun.
5. Semua aduan, laporan, semakan dan tindakan diarkibkan untuk pengawal selia.$ms$),

-- ================================================================ 7 可接受使用
('acceptable_use',
$zh$入驻企业及其员工、司机，以及所有使用途脉 App 的用户，不得用途脉系统从事：
1. 无合法资质的客运、接送业务；
2. 欺诈、非法跨境接送、人口贩运、违禁品运输；
3. 骚扰、威胁、诈骗、发送色情暴力内容或垃圾广告，或利用聊天、通话侵害他人权益；
4. 批量或反复查找用户号、手机号以收集他人资料，或把查到的资料用于营销；
5. 冒用他人身份、上传伪造证件；
6. 破坏平台、攻击服务器、爬虫、绕过权限、批量恶意请求。

发现违规时，平台可立即冻结租户或停用账号，终止订阅且不予退款；涉嫌违法的，平台会配合执法机关调查。$zh$,
$en$Companies, their staff and drivers, and every user of the Transit Pulse apps must not use the system for:
1. Passenger transport or transfer services without the required licences;
2. Fraud, illegal cross-border transport, human trafficking or carriage of prohibited goods;
3. Harassment, threats, scams, sexual or violent content, spam, or otherwise harming others through chat or calls;
4. Bulk or repeated lookups of user IDs or phone numbers to collect other people's data, or using looked-up data for marketing;
5. Impersonation or uploading forged documents;
6. Disrupting the platform, attacking servers, scraping, bypassing permissions or sending malicious bulk requests.

On a violation the Platform may immediately freeze the tenant or disable the account and terminate the subscription without refund; suspected offences will be reported to and investigated with the authorities.$en$,
$ms$Syarikat, kakitangan dan pemandunya, serta setiap pengguna aplikasi Transit Pulse tidak boleh menggunakan sistem untuk:
1. Perkhidmatan pengangkutan atau pemindahan penumpang tanpa lesen yang diperlukan;
2. Penipuan, pengangkutan rentas sempadan secara haram, pemerdagangan manusia atau membawa barang larangan;
3. Gangguan, ugutan, penipuan, kandungan lucah atau ganas, spam, atau merugikan orang lain melalui sembang atau panggilan;
4. Carian ID pengguna atau nombor telefon secara pukal atau berulang untuk mengumpul data orang lain, atau menggunakan data yang dicari untuk pemasaran;
5. Menyamar sebagai orang lain atau memuat naik dokumen palsu;
6. Mengganggu platform, menyerang pelayan, mengikis data, memintas kebenaran atau menghantar permintaan pukal berniat jahat.

Jika berlaku pelanggaran, Platform boleh serta-merta membekukan penyewa atau menyahaktifkan akaun dan menamatkan langganan tanpa bayaran balik; kesalahan yang disyaki akan dilaporkan dan disiasat bersama pihak berkuasa.$ms$),

-- ================================================================ 9 服务商隐私政策（企业管理员）
('admin_privacy',
$zh$本政策适用于入驻企业的老板、管理者与企业对接人，依据马来西亚《2010 年个人资料保护法》（PDPA）及 2024 年修订。

### 1. 资料使用者
Stellar Elite Enterprise（SSM 202603215560）对以下资料是资料使用者：企业管理员账号、企业资料认证（含 SSM K_BIS_INFO）、身份认证（KYC）、聊天与官方客服、订阅与收款记录。企业录入的订单、司机、车辆等业务资料由企业作为资料使用者，平台按《数据处理协议（DPA）》作为处理者。

### 2. 收集的资料与目的
1. 姓名、邮箱、手机号、用户号、企业角色：开设与管理账号、订阅通知、技术支持；
2. 企业资料与 SSM 证件、身份证件（MyKad / 护照）照片及识别出的号码、出生日期、地址：核实企业与本人身份，防止冒用；
3. 登录与操作日志：安全审计；
4. 聊天讯息、附件、通话记录：提供沟通服务。
我们不收集生物特征资料。

### 3. 企业的责任
企业作为其乘客、司机资料的资料使用者，须自行告知并取得所需同意、在适用时委任资料保护主任（DPO），并在资料外泄时履行通报义务；平台会提供协助。

### 4. 存放地点与跨境
资料存放于 Supabase（Amazon Web Services 新加坡区域）；证件识别与地图经 Google Cloud 处理；开通通话后音视频经腾讯云 TRTC 传输。平台依据 PDPA 第 129 条选择有实质相似保护或受合同约束的服务商。

### 5. 保存期限
见 App 内的保存期限表：账号资料在账号存续期间保存，注销后匿名化；证件在注销或被替换后删除；订阅、收款与操作日志保存 7 年。

### 6. 你的权利
可在 App“我的 → 隐私与个人资料”导出本人资料，提交查阅、更正、删除、资料可携、撤回同意等请求，平台于 21 天内答复。

### 7. 资料外泄与联系
可能造成重大损害的外泄，平台依 PDPA 第 12B 条在 72 小时内通报个人资料保护专员，并通知受影响的人。资料保护主任（DPO）联系方式以 App“隐私与个人资料”页为准（目前为 info@stellartechstudio.com）。$zh$,
$en$This policy applies to company owners, managers and contact persons, under Malaysia's Personal Data Protection Act 2010 (PDPA) as amended in 2024.

### 1. Data user
Stellar Elite Enterprise (SSM 202603215560) is the data user for: company administrator accounts, company verification (including the SSM K_BIS_INFO), identity verification (KYC), chat and official support, and subscription and payment records. Business data the company enters (bookings, drivers, vehicles, etc.) is controlled by the company, with the Platform acting as processor under the Data Processing Agreement (DPA).

### 2. Data and purposes
1. Name, email, phone, user ID and company role: to open and manage accounts, send subscription notices and provide support;
2. Company details and SSM documents, photos of identity documents (MyKad / passport) and the number, date of birth and address read from them: to verify the company and the individual and prevent impersonation;
3. Sign-in and activity logs: security audits;
4. Chat messages, attachments and call records: to provide communication.
We do not collect biometric data.

### 3. Company responsibilities
As data user for its passengers and drivers, the company must give notice and obtain any required consent, appoint a Data Protection Officer (DPO) where applicable, and meet breach-notification duties; the Platform will assist.

### 4. Location and cross-border transfer
Data is stored on Supabase (Amazon Web Services, Singapore); document recognition and maps are processed by Google Cloud; once calls are enabled, audio and video travel through Tencent Cloud TRTC. Under PDPA s.129 the Platform selects providers with substantially similar protection or contractual safeguards.

### 5. Retention
See the in-app retention table: account data is kept while the account exists and anonymised after deletion; ID documents are deleted on account deletion or replacement; subscription, payment and audit records are kept for 7 years.

### 6. Your rights
Under "Me → Privacy & personal data" you can export your data and submit access, correction, deletion, portability and consent-withdrawal requests; the Platform replies within 21 days.

### 7. Breaches and contact
For a breach likely to cause significant harm, the Platform notifies the Personal Data Protection Commissioner within 72 hours under PDPA s.12B and informs affected individuals. The Data Protection Officer (DPO) contact is shown on the in-app "Privacy & personal data" page (currently info@stellartechstudio.com).$en$,
$ms$Dasar ini terpakai kepada pemilik syarikat, pengurus dan orang hubungan syarikat, di bawah Akta Perlindungan Data Peribadi 2010 (PDPA) Malaysia sebagaimana dipinda pada 2024.

### 1. Pengguna data
Stellar Elite Enterprise (SSM 202603215560) ialah pengguna data bagi: akaun pentadbir syarikat, pengesahan syarikat (termasuk SSM K_BIS_INFO), pengesahan identiti (KYC), sembang dan sokongan rasmi, serta rekod langganan dan bayaran. Data perniagaan yang dimasukkan oleh syarikat (tempahan, pemandu, kenderaan dan lain-lain) dikawal oleh syarikat, dengan Platform bertindak sebagai pemproses di bawah Perjanjian Pemprosesan Data (DPA).

### 2. Data dan tujuan
1. Nama, e-mel, telefon, ID pengguna dan peranan syarikat: untuk membuka dan mengurus akaun, menghantar notis langganan dan memberi sokongan;
2. Maklumat syarikat dan dokumen SSM, foto dokumen pengenalan (MyKad / pasport) serta nombor, tarikh lahir dan alamat yang dibaca daripadanya: untuk mengesahkan syarikat dan individu serta mencegah penyamaran;
3. Log masuk dan log aktiviti: audit keselamatan;
4. Mesej sembang, lampiran dan rekod panggilan: untuk menyediakan komunikasi.
Kami tidak mengumpul data biometrik.

### 3. Tanggungjawab syarikat
Sebagai pengguna data bagi penumpang dan pemandunya, syarikat mesti memberi notis dan mendapatkan persetujuan yang diperlukan, melantik Pegawai Perlindungan Data (DPO) jika berkenaan, dan memenuhi kewajipan pemberitahuan pelanggaran; Platform akan membantu.

### 4. Lokasi dan pemindahan rentas sempadan
Data disimpan di Supabase (Amazon Web Services, Singapura); pengecaman dokumen dan peta diproses oleh Google Cloud; apabila panggilan diaktifkan, audio dan video melalui Tencent Cloud TRTC. Di bawah PDPA s.129, Platform memilih penyedia dengan perlindungan yang pada dasarnya serupa atau perlindungan kontrak.

### 5. Tempoh penyimpanan
Lihat jadual tempoh penyimpanan dalam aplikasi: data akaun disimpan selagi akaun wujud dan dianonimkan selepas pemadaman; dokumen pengenalan dipadam apabila akaun dipadam atau dokumen diganti; rekod langganan, bayaran dan audit disimpan selama 7 tahun.

### 6. Hak anda
Di "Saya → Privasi & data peribadi" anda boleh mengeksport data anda dan menghantar permintaan akses, pembetulan, pemadaman, kemudahalihan dan penarikan balik persetujuan; Platform menjawab dalam tempoh 21 hari.

### 7. Pelanggaran dan hubungan
Bagi pelanggaran yang mungkin menyebabkan kemudaratan ketara, Platform memaklumkan Pesuruhjaya Perlindungan Data Peribadi dalam tempoh 72 jam di bawah PDPA s.12B dan memaklumkan individu terjejas. Hubungan Pegawai Perlindungan Data (DPO) dipaparkan di halaman "Privasi & data peribadi" dalam aplikasi (kini info@stellartechstudio.com).$ms$),

-- ================================================================ 10 Cookie
('cookie',
$zh$本政策只适用于途脉官网与下载页。途脉司机端、后台端是原生 App，不使用浏览器 Cookie。

1. 官网只使用必要的 Cookie 与本地存储：记住你对本提示的选择（浏览器本地存储 tp-consent），以及 Cloudflare 安全防护所需的 Cookie（用于识别恶意流量）。
2. 官网目前不使用统计、广告或跨站追踪 Cookie。如以后启用，会先更新本政策，并在你同意后才启用。
3. 你可以在浏览器设置中清除或阻止 Cookie；阻止必要 Cookie 可能导致网站无法正常访问。$zh$,
$en$This policy applies only to the Transit Pulse website and download pages. The Transit Driver and Transit Admin apps are native apps and do not use browser cookies.

1. The website uses only strictly necessary cookies and local storage: remembering your choice on the notice (browser local storage "tp-consent") and the cookies Cloudflare needs for security (to identify malicious traffic).
2. The website currently uses no analytics, advertising or cross-site tracking cookies. If that changes, we will update this policy first and enable them only with your consent.
3. You can clear or block cookies in your browser settings; blocking necessary cookies may stop the website from working properly.$en$,
$ms$Dasar ini hanya terpakai kepada laman web dan halaman muat turun Transit Pulse. Aplikasi Transit Driver dan Transit Admin ialah aplikasi asli dan tidak menggunakan kuki pelayar.

1. Laman web hanya menggunakan kuki dan storan setempat yang benar-benar perlu: mengingati pilihan anda pada notis (storan setempat pelayar "tp-consent") dan kuki yang diperlukan Cloudflare untuk keselamatan (bagi mengenal pasti trafik berniat jahat).
2. Laman web kini tidak menggunakan kuki analitik, pengiklanan atau penjejakan merentas laman. Jika ini berubah, kami akan mengemas kini dasar ini terlebih dahulu dan hanya mengaktifkannya dengan persetujuan anda.
3. Anda boleh memadam atau menyekat kuki dalam tetapan pelayar; menyekat kuki yang perlu mungkin menyebabkan laman web tidak berfungsi dengan betul.$ms$),

-- ================================================================ 13 安全事件响应
('security_incident',
$zh$平台检测到资料外泄、系统入侵或安全漏洞时，按以下流程处理：
1. 隔离：第一时间控制风险，例如停用受影响的密钥、账号或功能；
2. 评估：确认经过、受影响的资料类别与人数，判断是否可能造成重大损害；
3. 登记：写入平台的资料外泄事件登记簿（发现时间、影响范围、资料类别、通报与通知时间、处置措施），记录不能删除，供监管查核；
4. 通报：可能造成重大损害的外泄，平台依 PDPA 第 12B 条在发现后 72 小时内通报个人资料保护专员，并尽快通知受影响的用户；涉及入驻企业资料的，平台会尽快通知该企业并协助其履行通报义务；
5. 修复：修补漏洞、加固安全策略，并复盘改进。

企业或用户如怀疑资料异常，请立即发送邮件至 support@stellartechstudio.com，紧急情况可联系 WhatsApp +601167936058。$zh$,
$en$When the Platform detects a data breach, intrusion or security vulnerability, it follows this process:
1. Contain: control the risk immediately, for example by revoking affected keys, accounts or features;
2. Assess: establish what happened, the categories and number of people affected, and whether significant harm is likely;
3. Record: log the incident in the Platform's data breach register (detection time, scope, data categories, notification times, remediation); records cannot be deleted and are kept for regulators;
4. Notify: for a breach likely to cause significant harm, the Platform notifies the Personal Data Protection Commissioner within 72 hours of discovery under PDPA s.12B and informs affected users without undue delay; where company data is involved, the Platform notifies that company promptly and helps it meet its own duties;
5. Remediate: fix the vulnerability, strengthen controls and review lessons learned.

If a company or user suspects a problem with their data, email support@stellartechstudio.com immediately; in an emergency, WhatsApp +601167936058.$en$,
$ms$Apabila Platform mengesan pelanggaran data, pencerobohan atau kelemahan keselamatan, proses berikut diikuti:
1. Kawal: kawal risiko dengan segera, contohnya membatalkan kunci, akaun atau fungsi yang terjejas;
2. Nilai: tentukan apa yang berlaku, kategori dan bilangan individu terjejas, dan sama ada kemudaratan ketara mungkin berlaku;
3. Rekod: catat insiden dalam daftar pelanggaran data Platform (masa dikesan, skop, kategori data, masa pemberitahuan, pemulihan); rekod tidak boleh dipadam dan disimpan untuk pengawal selia;
4. Maklumkan: bagi pelanggaran yang mungkin menyebabkan kemudaratan ketara, Platform memaklumkan Pesuruhjaya Perlindungan Data Peribadi dalam tempoh 72 jam selepas dikesan di bawah PDPA s.12B dan memaklumkan pengguna terjejas tanpa kelewatan yang tidak wajar; jika data syarikat terlibat, Platform memaklumkan syarikat tersebut dengan segera dan membantu syarikat memenuhi kewajipannya;
5. Pulihkan: baiki kelemahan, perkukuh kawalan dan semak pengajaran yang diperoleh.

Jika syarikat atau pengguna mengesyaki masalah dengan data mereka, e-mel support@stellartechstudio.com dengan segera; dalam kecemasan, WhatsApp +601167936058.$ms$),

-- ================================================================ 14 第三方服务商披露
('third_parties',
$zh$平台使用以下第三方服务商。处理个人资料的服务商均为子处理者，平台以合同约束其保密与安全义务。

- **Supabase（基础设施为 Amazon Web Services）**：数据库、登录、文件存储、实时讯息；处理地点：新加坡（ap-southeast-1）
- **Google Cloud**：证件文字识别（Vision）、地点搜索与地图图片（Places / Maps）、后台端内嵌地图；处理地点：境外（Google 全球网络）
- **腾讯云实时音视频（TRTC）**：App 内语音 / 视频通话的音视频传输（开通后适用）；处理地点：境外（就近节点）
- **Maileroo（底层 Gmail）**：系统邮件（注册确认、找回密码）；处理地点：境外
- **Cloudflare**：官网 CDN 与安全防护；处理地点：全球节点
- **腾讯云轻量应用服务器**：官网与下载页托管；处理地点：境外
- **GitHub**：应用构建与安装包分发；处理地点：境外
- **Apple**：iOS 应用分发（App Store、TestFlight）；处理地点：境外

司机端“一键导航”会打开设备上已安装的地图应用（如 Google Maps、Waze、Apple 地图），目的地由该应用按其自身隐私政策处理。

以上处理涉及跨境传输。平台依据马来西亚 PDPA 第 129 条，选择对个人资料有实质相似保护或受合同约束的服务商。新增或更换处理个人资料的服务商时，平台会先更新本政策。$zh$,
$en$The Platform uses the following third-party providers. Providers that process personal data are sub-processors bound by contract to confidentiality and security.

- **Supabase (infrastructure: Amazon Web Services)**: Database, sign-in, file storage, real-time messaging; location: Singapore (ap-southeast-1)
- **Google Cloud**: Document text recognition (Vision), place search and map images (Places / Maps), embedded maps in the admin app; location: Outside Malaysia (Google global network)
- **Tencent Cloud Real-Time Communication (TRTC)**: Audio/video transport for in-app voice and video calls (once enabled); location: Outside Malaysia (nearest node)
- **Maileroo (on Gmail)**: System email (sign-up confirmation, password reset); location: Outside Malaysia
- **Cloudflare**: Website CDN and security; location: Global network
- **Tencent Cloud Lighthouse**: Website and download page hosting; location: Outside Malaysia
- **GitHub**: App builds and installer distribution; location: Outside Malaysia
- **Apple**: iOS app distribution (App Store, TestFlight); location: Outside Malaysia

"Navigate" in the driver app opens a map app installed on the device (such as Google Maps, Waze or Apple Maps); the destination is handled by that app under its own privacy policy.

This processing involves cross-border transfers. Under PDPA s.129 the Platform selects providers with substantially similar protection or contractual safeguards, and updates this policy before adding or replacing any provider that processes personal data.$en$,
$ms$Platform menggunakan penyedia pihak ketiga berikut. Penyedia yang memproses data peribadi ialah subpemproses yang terikat secara kontrak kepada kerahsiaan dan keselamatan.

- **Supabase (infrastruktur: Amazon Web Services)**: Pangkalan data, log masuk, storan fail, pemesejan masa nyata; lokasi: Singapura (ap-southeast-1)
- **Google Cloud**: Pengecaman teks dokumen (Vision), carian tempat dan imej peta (Places / Maps), peta terbenam dalam aplikasi pentadbir; lokasi: Luar Malaysia (rangkaian global Google)
- **Tencent Cloud Real-Time Communication (TRTC)**: Penghantaran audio/video bagi panggilan suara dan video dalam aplikasi (apabila diaktifkan); lokasi: Luar Malaysia (nod terdekat)
- **Maileroo (atas Gmail)**: E-mel sistem (pengesahan pendaftaran, tetapan semula kata laluan); lokasi: Luar Malaysia
- **Cloudflare**: CDN dan keselamatan laman web; lokasi: Rangkaian global
- **Tencent Cloud Lighthouse**: Pengehosan laman web dan halaman muat turun; lokasi: Luar Malaysia
- **GitHub**: Binaan aplikasi dan pengedaran pemasang; lokasi: Luar Malaysia
- **Apple**: Pengedaran aplikasi iOS (App Store, TestFlight); lokasi: Luar Malaysia

"Navigasi" dalam aplikasi pemandu membuka aplikasi peta yang dipasang pada peranti (seperti Google Maps, Waze atau Apple Maps); destinasi dikendalikan oleh aplikasi tersebut di bawah dasar privasinya sendiri.

Pemprosesan ini melibatkan pemindahan rentas sempadan. Di bawah PDPA s.129, Platform memilih penyedia dengan perlindungan yang pada dasarnya serupa atau perlindungan kontrak, dan mengemas kini dasar ini sebelum menambah atau menukar mana-mana penyedia yang memproses data peribadi.$ms$),

-- ================================================================ 15 终端隐私政策
('end_user_privacy',
$zh$本政策适用于司机端与乘客端（乘客端暂未开放）用户，依据马来西亚《2010 年个人资料保护法》（PDPA）及 2024 年修订。

### 1. 谁处理你的资料
1. Stellar Elite Enterprise（SSM 202603215560，下称“平台”）是以下资料的资料使用者：账号、身份认证（KYC）、聊天、官方客服、通话记录、用户号。
2. 你所属或所使用的运输企业是订单、派车、行程台账、排班、报销与司机人事资料的资料使用者；平台按该企业的指示处理这些资料（资料处理者）。
3. 途脉只提供软件，不提供客运服务，不代收车费。

### 2. 收集的资料与目的
1. 姓名、手机号、邮箱、用户号：开设账号、联系与通知；
2. 身份证件（MyKad / 护照）照片及识别出的证件号码、出生日期、地址；司机的驾照与职业驾照资料：核实身份、防止冒用，以及企业的用工核查；
3. 司机上班期间的实时位置：只供所属企业调度，下班即清除；你在聊天中主动发送或共享的位置，只发给该会话的成员；
4. 订单、行程、里程与费用记录：完成订单记录、行程台账与报表；
5. 聊天讯息、图片、视频、语音、文件与通话记录（不录音）：提供沟通服务；
6. 设备信息与操作日志：安全审计与故障排查。
我们不收集生物特征资料；如以后启用人脸核身，会另行取得你的明确同意。必填资料不提供时，可能无法使用相关功能。

### 3. 谁能找到你
本公司同事会出现在你的联系人中；其他用户只能凭你的用户号或完整手机号精确找到你，平台不提供可浏览的用户或企业目录。你可在“我的”页关闭“允许别人用手机号找到我”，也可以拉黑、举报其他用户。平台管理员看不到你与其他用户之间的聊天，也看不到司机位置。

### 4. 披露对象
你所属或所使用的运输企业；第 5 节所列的服务商（只为提供服务）；依法有权的机关。平台不会出售你的资料，也不会单独用于营销推送，除非你另行同意营销通讯。

### 5. 存放地点与跨境传输
资料存放于 Supabase（Amazon Web Services 新加坡区域）；证件识别与地图搜索经 Google Cloud 处理；开通通话后音视频经腾讯云实时音视频（TRTC）传输。平台依据 PDPA 第 129 条，选择有实质相似保护或受合同约束的服务商。详见《第三方服务商披露政策》。

### 6. 保存期限
见 App“我的 → 隐私与个人资料”中的保存期限表。主要包括：账号资料在账号存续期间保存，注销后匿名化；证件照片在注销或被替换后删除；订单、财务与操作日志依《1967 年所得税法令》与《2016 年公司法令》保存 7 年；通话记录 2 年；查找记录 90 天。到期资料由系统每天自动清理。

### 7. 你的权利
查阅、更正、删除（注销账号）、资料可携、撤回同意、限制处理。可在 App“我的 → 隐私与个人资料”自助导出本人资料或提交请求，平台于 21 天内答复。订单、行程等企业资料的请求，平台会转交或协助你所属的企业处理。撤回同意可能导致无法继续使用相关功能。

### 8. 资料安全与外泄
数据库按企业隔离、全程加密传输、证件与附件存放在私有空间。如发生可能造成重大损害的外泄，平台依 PDPA 第 12B 条在 72 小时内通报个人资料保护专员，并通知受影响的用户。

### 9. 联系与变更
资料保护主任（DPO）：以 App“隐私与个人资料”页显示的联系方式为准（目前为 info@stellartechstudio.com）。本政策更新时会在 App 内提示，重要变更需要你重新同意。

### 10. 企业服务确认告知
通过运输企业提供的专属入口使用乘客服务时，客运服务由该企业提供，车费、退款、保险、安全与纠纷由该企业负责；你可以在 App 内查看该企业提供的乘客协议、隐私政策与乘车规则。$zh$,
$en$This policy applies to users of the driver app and the passenger app (not yet released), under Malaysia's Personal Data Protection Act 2010 (PDPA) as amended in 2024.

### 1. Who processes your data
1. Stellar Elite Enterprise (SSM 202603215560, the "Platform") is the data user for: accounts, identity verification (KYC), chat, official support, call records and user IDs.
2. The transport company you belong to or use is the data user for bookings, dispatch, trip records, shifts, expense claims and driver HR data; the Platform processes that data on the company's instructions (as data processor).
3. Transit Pulse only provides software. It does not provide passenger transport and does not collect fares.

### 2. Data we collect and why
1. Name, phone, email and user ID: to open your account, contact you and send notifications;
2. Photos of your identity document (MyKad / passport) and the ID number, date of birth and address read from it; for drivers, driving licence and vocational licence details: to verify identity, prevent impersonation and support the company's workforce checks;
3. A driver's live location while on duty: for the company's dispatch only, cleared when going off duty; locations you send or share in chat go only to the members of that conversation;
4. Booking, trip, mileage and expense records: for booking records, trip logs and reports;
5. Chat messages, photos, videos, voice notes, files and call records (calls are not recorded): to provide communication;
6. Device information and activity logs: for security audits and troubleshooting.
We do not collect biometric data; if face verification is introduced later we will ask for your explicit consent. If you do not provide required data, some features may not be available.

### 3. Who can find you
Colleagues in your company appear in your contacts. Other users can find you only by your exact user ID or full phone number; there is no browsable user or company directory. You can turn off "Let others find me by phone number" on the Me page, and block or report other users. Platform administrators cannot see your chats with other users or drivers' locations.

### 4. Disclosure
To the transport company you belong to or use; to the providers in Section 5, only to provide the service; and to authorities entitled by law. The Platform does not sell your data and does not use it for marketing unless you separately opt in to marketing communications.

### 5. Location and cross-border transfer
Data is stored on Supabase (Amazon Web Services, Singapore); document recognition and place search are processed by Google Cloud; once calls are enabled, audio and video travel through Tencent Cloud Real-Time Communication (TRTC). Under PDPA s.129 the Platform selects providers with substantially similar protection or contractual safeguards. See the Third-Party Service Provider Disclosure Policy.

### 6. Retention
See the retention table in the app under "Me → Privacy & personal data". In short: account data is kept while the account exists and anonymised after deletion; ID photos are deleted on account deletion or replacement; booking, financial and audit records are kept for 7 years under the Income Tax Act 1967 and the Companies Act 2016; call records for 2 years; lookup records for 90 days. Expired data is deleted automatically every day.

### 7. Your rights
Access, correction, deletion (account deletion), data portability, withdrawal of consent and restriction of processing. Under "Me → Privacy & personal data" you can export your data or submit a request; the Platform replies within 21 days. Requests about company data such as bookings and trips are forwarded to, or handled with, your company. Withdrawing consent may mean some features can no longer be used.

### 8. Security and breaches
Data is isolated per company in the database, encrypted in transit, and ID documents and attachments are kept in private storage. For a breach likely to cause significant harm, the Platform notifies the Personal Data Protection Commissioner within 72 hours under PDPA s.12B and informs affected users.

### 9. Contact and changes
Data Protection Officer (DPO): the contact shown on the in-app "Privacy & personal data" page (currently info@stellartechstudio.com). We will tell you in the app when this policy changes; material changes require your consent again.

### 10. Company service notice
When you use passenger services through a transport company's dedicated entry, the ride is provided by that company, which is responsible for fares, refunds, insurance, safety and disputes. You can read that company's passenger agreement, privacy policy and ride rules in the app.$en$,
$ms$Dasar ini terpakai kepada pengguna aplikasi pemandu dan aplikasi penumpang (belum dilancarkan), di bawah Akta Perlindungan Data Peribadi 2010 (PDPA) Malaysia sebagaimana dipinda pada 2024.

### 1. Siapa yang memproses data anda
1. Stellar Elite Enterprise (SSM 202603215560, "Platform") ialah pengguna data bagi: akaun, pengesahan identiti (KYC), sembang, sokongan rasmi, rekod panggilan dan ID pengguna.
2. Syarikat pengangkutan yang anda sertai atau gunakan ialah pengguna data bagi tempahan, penghantaran, rekod perjalanan, syif, tuntutan perbelanjaan dan data sumber manusia pemandu; Platform memproses data tersebut atas arahan syarikat (sebagai pemproses data).
3. Transit Pulse hanya menyediakan perisian. Ia tidak menyediakan pengangkutan penumpang dan tidak mengutip tambang.

### 2. Data yang kami kumpul dan sebabnya
1. Nama, telefon, e-mel dan ID pengguna: untuk membuka akaun, menghubungi anda dan menghantar pemberitahuan;
2. Foto dokumen pengenalan (MyKad / pasport) serta nombor, tarikh lahir dan alamat yang dibaca daripadanya; bagi pemandu, butiran lesen memandu dan lesen vokasional: untuk mengesahkan identiti, mencegah penyamaran dan menyokong semakan tenaga kerja syarikat;
3. Lokasi masa nyata pemandu semasa bertugas: hanya untuk penghantaran oleh syarikat, dikosongkan apabila tamat tugas; lokasi yang anda hantar atau kongsi dalam sembang hanya dihantar kepada ahli perbualan tersebut;
4. Rekod tempahan, perjalanan, perbatuan dan perbelanjaan: untuk rekod tempahan, log perjalanan dan laporan;
5. Mesej sembang, foto, video, nota suara, fail dan rekod panggilan (panggilan tidak dirakam): untuk menyediakan komunikasi;
6. Maklumat peranti dan log aktiviti: untuk audit keselamatan dan penyelesaian masalah.
Kami tidak mengumpul data biometrik; jika pengesahan wajah diperkenalkan kemudian, kami akan meminta persetujuan nyata anda. Jika anda tidak memberikan data yang diperlukan, sesetengah fungsi mungkin tidak tersedia.

### 3. Siapa yang boleh mencari anda
Rakan sekerja dalam syarikat anda muncul dalam kenalan anda. Pengguna lain hanya boleh mencari anda melalui ID pengguna yang tepat atau nombor telefon penuh; tiada direktori pengguna atau syarikat yang boleh disemak imbas. Anda boleh mematikan "Benarkan orang lain mencari saya melalui nombor telefon" di halaman Saya, serta menyekat atau melaporkan pengguna lain. Pentadbir platform tidak dapat melihat sembang anda dengan pengguna lain atau lokasi pemandu.

### 4. Pendedahan
Kepada syarikat pengangkutan yang anda sertai atau gunakan; kepada penyedia dalam Seksyen 5, hanya untuk menyediakan perkhidmatan; dan kepada pihak berkuasa yang berhak di sisi undang-undang. Platform tidak menjual data anda dan tidak menggunakannya untuk pemasaran melainkan anda bersetuju secara berasingan untuk menerima komunikasi pemasaran.

### 5. Lokasi dan pemindahan rentas sempadan
Data disimpan di Supabase (Amazon Web Services, Singapura); pengecaman dokumen dan carian tempat diproses oleh Google Cloud; apabila panggilan diaktifkan, audio dan video melalui Tencent Cloud Real-Time Communication (TRTC). Di bawah PDPA s.129, Platform memilih penyedia dengan perlindungan yang pada dasarnya serupa atau perlindungan kontrak. Lihat Dasar Pendedahan Penyedia Perkhidmatan Pihak Ketiga.

### 6. Tempoh penyimpanan
Lihat jadual tempoh penyimpanan dalam aplikasi di "Saya → Privasi & data peribadi". Ringkasnya: data akaun disimpan selagi akaun wujud dan dianonimkan selepas pemadaman; foto pengenalan dipadam apabila akaun dipadam atau dokumen diganti; rekod tempahan, kewangan dan audit disimpan selama 7 tahun di bawah Akta Cukai Pendapatan 1967 dan Akta Syarikat 2016; rekod panggilan selama 2 tahun; rekod carian selama 90 hari. Data yang tamat tempoh dipadam secara automatik setiap hari.

### 7. Hak anda
Akses, pembetulan, pemadaman (pemadaman akaun), kemudahalihan data, penarikan balik persetujuan dan sekatan pemprosesan. Di "Saya → Privasi & data peribadi" anda boleh mengeksport data anda atau menghantar permintaan; Platform menjawab dalam tempoh 21 hari. Permintaan mengenai data syarikat seperti tempahan dan perjalanan akan dimajukan kepada, atau dikendalikan bersama, syarikat anda. Penarikan balik persetujuan mungkin menyebabkan sesetengah fungsi tidak lagi boleh digunakan.

### 8. Keselamatan dan pelanggaran
Data diasingkan mengikut syarikat dalam pangkalan data, disulitkan semasa penghantaran, dan dokumen pengenalan serta lampiran disimpan dalam storan persendirian. Bagi pelanggaran yang mungkin menyebabkan kemudaratan ketara, Platform memaklumkan Pesuruhjaya Perlindungan Data Peribadi dalam tempoh 72 jam di bawah PDPA s.12B dan memaklumkan pengguna terjejas.

### 9. Hubungan dan perubahan
Pegawai Perlindungan Data (DPO): hubungan yang dipaparkan di halaman "Privasi & data peribadi" dalam aplikasi (kini info@stellartechstudio.com). Kami akan memaklumkan anda dalam aplikasi apabila dasar ini berubah; perubahan penting memerlukan persetujuan anda semula.

### 10. Notis perkhidmatan syarikat
Apabila anda menggunakan perkhidmatan penumpang melalui pintu masuk khas syarikat pengangkutan, perjalanan disediakan oleh syarikat tersebut, yang bertanggungjawab atas tambang, bayaran balik, insurans, keselamatan dan pertikaian. Anda boleh membaca perjanjian penumpang, dasar privasi dan peraturan perjalanan syarikat tersebut dalam aplikasi.$ms$),

-- ================================================================ 19 管理员手册
('manual_admin',
$zh$本手册供入驻企业的老板与管理者使用（后台端 Transit Admin，支持 iOS、Android、Windows、macOS）。

### 1. 入驻与账号
1. 老板在后台端注册“运输公司入驻”，填写企业资料，平台审核通过后开始试用；
2. 管理者凭老板生成的一次性邀请码注册；老板可以撤销邀请码、移除管理者，并设置管理者可用的模块与分行（专业版起）；
3. 订阅、员工管理、API 密钥只限老板。

### 2. 认证
企业资料（含 SSM K_BIS_INFO 扫描识别）、每个人的身份认证（KYC）、车辆证件由系统自动检测并经平台审核；证件过期或未通过时，相关派车功能会被冻结，请留意首页提醒。

### 3. 日常功能
1. 订单：录入订单台账（客户、人数、行李、航班、服务类型、约定价格等），把订单指派给本公司司机与车辆，可改派、撤回、取消，记录收款；
2. 定位：查看上班中司机的位置（只限本公司）；
3. 司机与车辆：司机凭企业的司机邀请码注册后由你审核；维护驾照、PSV、路税、保险、验车等到期日，系统会提前提醒；
4. 价格：按城市、车型设置本企业的运价；
5. 报表与导出：营运报表、订单台账导出 CSV（商务版起可导出 Excel、进阶报表）；
6. 排班、报销与财务、保养维修、部门、分行、开放 API：按套餐或加购开通；
7. 讯息：站内通知（右上角铃铛）、与同事或凭用户号 / 手机号找到的用户聊天、“途脉官方客服”；
8. 企业资料与文件：维护企业联系方式（司机端紧急按钮会拨打），填写本企业的乘客协议、隐私政策、乘车规则、司机协议、保险说明；
9. 操作日志：查看本企业账号的全部关键操作。

### 4. 订阅与付款
在“我的 → 订阅”查看套餐、配额与到期日，提交套餐变更申请；付款在线下完成，平台确认后开通。老板可随时取消订阅，权益持续至当期结束。平台不代收任何车费。

### 5. 隐私与支持
1. 你的企业是乘客、司机资料的资料使用者，请在“企业文件”中提供自己的隐私政策，并按 PDPA 处理他们的请求；
2. 每个人都可以在“我的 → 隐私与个人资料”导出本人资料、提交请求或申请注销；
3. 常规问题：support@stellartechstudio.com 或官方客服；全平台重大故障：WhatsApp +601167936058。$zh$,
$en$This manual is for company owners and managers (Transit Admin, available on iOS, Android, Windows and macOS).

### 1. Onboarding and accounts
1. The owner registers as a "transport company" in the admin app and fills in the company details; after the Platform approves, the trial begins;
2. Managers register with a one-time invite code created by the owner; the owner can revoke codes, remove managers and, from the Professional plan, set which modules and branches each manager may use;
3. Subscription, staff management and API keys are owner-only.

### 2. Verification
Company details (including scanning the SSM K_BIS_INFO), every person's identity verification (KYC) and vehicle documents are checked automatically and reviewed by the Platform. When a document expires or fails review, dispatch functions are frozen — watch the reminders on the home page.

### 3. Everyday features
1. Bookings: record bookings (customer, passengers, luggage, flight, service type, agreed price, etc.), assign them to your own drivers and vehicles, reassign, withdraw or cancel, and record payments;
2. Map: see the location of your drivers who are on duty (your company only);
3. Drivers and vehicles: drivers register with your driver invite code and you approve them; keep licence, PSV, road tax, insurance and inspection expiry dates up to date and get reminders in advance;
4. Fares: set your fares by city and vehicle class;
5. Reports and export: operating reports and booking ledger export to CSV (Excel and advanced reports from the Business plan);
6. Shifts, expense claims and finance, maintenance, departments, branches and open API: available by plan or add-on;
7. Messages: notifications (bell icon), chat with colleagues or with users found by user ID / phone number, and "Transit Pulse Official Support";
8. Company details and documents: keep your contact details up to date (the driver app's emergency button calls this number) and provide your passenger agreement, privacy policy, ride rules, driver agreement and insurance information;
9. Audit log: every key action by your company's accounts.

### 4. Subscription and payment
Under "Me → Subscription" view your plan, quotas and expiry date and submit plan change requests; payment is made offline and the Platform activates it after confirming. The owner can cancel at any time and keeps access until the end of the current period. The Platform never collects fares.

### 5. Privacy and support
1. Your company is the data user for its passengers and drivers: provide your own privacy policy under company documents and handle their requests under the PDPA;
2. Everyone can export their data, submit requests or ask to delete their account under "Me → Privacy & personal data";
3. Routine issues: support@stellartechstudio.com or official support; platform-wide outages: WhatsApp +601167936058.$en$,
$ms$Manual ini untuk pemilik dan pengurus syarikat (Transit Admin, tersedia di iOS, Android, Windows dan macOS).

### 1. Penyertaan dan akaun
1. Pemilik mendaftar sebagai "syarikat pengangkutan" dalam aplikasi pentadbir dan mengisi maklumat syarikat; selepas Platform meluluskan, tempoh percubaan bermula;
2. Pengurus mendaftar dengan kod jemputan sekali guna yang dijana oleh pemilik; pemilik boleh membatalkan kod, membuang pengurus dan, mulai pelan Professional, menetapkan modul dan cawangan yang boleh digunakan oleh setiap pengurus;
3. Langganan, pengurusan kakitangan dan kunci API hanya untuk pemilik.

### 2. Pengesahan
Maklumat syarikat (termasuk imbasan SSM K_BIS_INFO), pengesahan identiti (KYC) setiap individu dan dokumen kenderaan disemak secara automatik dan disemak oleh Platform. Apabila dokumen tamat tempoh atau gagal semakan, fungsi penghantaran dibekukan — perhatikan peringatan di halaman utama.

### 3. Fungsi harian
1. Tempahan: rekod tempahan (pelanggan, bilangan penumpang, bagasi, penerbangan, jenis perkhidmatan, harga dipersetujui dan lain-lain), tugaskan kepada pemandu dan kenderaan anda sendiri, tukar tugasan, tarik balik atau batalkan, dan rekod bayaran;
2. Peta: lihat lokasi pemandu anda yang sedang bertugas (syarikat anda sahaja);
3. Pemandu dan kenderaan: pemandu mendaftar dengan kod jemputan pemandu anda dan anda meluluskan mereka; kemas kini tarikh tamat lesen, PSV, cukai jalan, insurans dan pemeriksaan serta terima peringatan lebih awal;
4. Tambang: tetapkan tambang mengikut bandar dan kelas kenderaan;
5. Laporan dan eksport: laporan operasi dan lejar tempahan dieksport ke CSV (Excel dan laporan lanjutan mulai pelan Business);
6. Syif, tuntutan perbelanjaan dan kewangan, penyelenggaraan, jabatan, cawangan dan API terbuka: tersedia mengikut pelan atau tambahan;
7. Mesej: pemberitahuan (ikon loceng), sembang dengan rakan sekerja atau pengguna yang ditemui melalui ID pengguna / nombor telefon, dan "Sokongan Rasmi Transit Pulse";
8. Maklumat dan dokumen syarikat: kemas kini maklumat hubungan anda (butang kecemasan aplikasi pemandu akan menghubungi nombor ini) dan sediakan perjanjian penumpang, dasar privasi, peraturan perjalanan, perjanjian pemandu dan maklumat insurans anda;
9. Log audit: setiap tindakan penting oleh akaun syarikat anda.

### 4. Langganan dan bayaran
Di "Saya → Langganan" lihat pelan, kuota dan tarikh tamat serta hantar permintaan penukaran pelan; bayaran dibuat secara luar talian dan Platform mengaktifkannya selepas pengesahan. Pemilik boleh membatalkan pada bila-bila masa dan kekal mempunyai akses hingga akhir tempoh semasa. Platform tidak pernah mengutip tambang.

### 5. Privasi dan sokongan
1. Syarikat anda ialah pengguna data bagi penumpang dan pemandunya: sediakan dasar privasi anda sendiri dalam dokumen syarikat dan kendalikan permintaan mereka mengikut PDPA;
2. Setiap orang boleh mengeksport data, menghantar permintaan atau memohon pemadaman akaun di "Saya → Privasi & data peribadi";
3. Isu biasa: support@stellartechstudio.com atau sokongan rasmi; gangguan seluruh platform: WhatsApp +601167936058.$ms$),

-- ================================================================ 20 司机手册
('manual_driver',
$zh$本手册供入驻企业的司机使用（司机端 Transit Driver，支持 iOS、Android、Windows、macOS）。

1. 注册登录：用所属企业提供的司机邀请码注册，由企业审核；完成身份认证（KYC），证件过期或未通过时无法接任务。
2. 上下班：首页打开“上班”后，App 会上报你的位置，只有所属企业能看到；下班后位置立即清除。
3. 任务：司机端没有抢单，只显示企业指派给你的任务；按步骤确认出发、到达、乘客上车、送达。
4. 行程操作：一键导航（打开手机上的地图应用）、一键拨打客户电话；送达后填写里程与过路费、油费、停车费等行程台账。
5. 排班与报销：在企业开通相关功能后，可查看自己的排班、提交费用报销。
6. 讯息：查看企业通知；与同事、凭用户号或手机号找到的用户聊天、语音或视频通话；可拉黑、举报；“途脉官方客服”置顶。在“我的”页可关闭手机号查找。
7. 企业文件：在“设置 → 协议与联系我们”查看所属企业的司机协议、乘车规则、保险说明。
8. 紧急求助：首页“紧急求助”可一键拨打所属企业电话或 999。
9. 隐私：在“我的 → 隐私与个人资料”导出本人资料、提交请求或申请注销账号。
10. 注意：司机与企业的合作、结算、奖惩规则以该企业自己的司机协议为准；订单争议请联系所属企业。$zh$,
$en$This manual is for drivers of onboarded companies (Transit Driver, available on iOS, Android, Windows and macOS).

1. Sign-up: register with your company's driver invite code; the company approves you. Complete identity verification (KYC); you cannot take jobs while a document is expired or rejected.
2. On / off duty: when you switch "On duty" on the home page, the app reports your location, visible only to your company; it is cleared as soon as you go off duty.
3. Jobs: there is no job pool; you only see jobs your company assigns to you. Confirm each step: depart, arrive, passenger on board, completed.
4. Trips: one-tap navigation (opens your phone's map app) and one-tap calling; after completion, record mileage and tolls, fuel, parking and other trip costs.
5. Shifts and expenses: when your company enables them, view your shifts and submit expense claims.
6. Messages: company notifications; chat and voice or video calls with colleagues or users found by user ID or phone number; block and report; "Transit Pulse Official Support" is pinned. You can turn off phone-number lookup on the Me page.
7. Company documents: under "Settings → Policies & contact", read your company's driver agreement, ride rules and insurance information.
8. Emergency: the "SOS" button on the home page calls your company or 999.
9. Privacy: under "Me → Privacy & personal data", export your data, submit requests or ask to delete your account.
10. Note: cooperation, settlement and incentive rules between you and your company follow that company's own driver agreement; contact your company about booking disputes.$en$,
$ms$Manual ini untuk pemandu syarikat yang menyertai platform (Transit Driver, tersedia di iOS, Android, Windows dan macOS).

1. Pendaftaran: daftar dengan kod jemputan pemandu syarikat anda; syarikat akan meluluskan anda. Lengkapkan pengesahan identiti (KYC); anda tidak boleh menerima tugasan jika dokumen tamat tempoh atau ditolak.
2. Bertugas / tamat tugas: apabila anda menghidupkan "Bertugas" di halaman utama, aplikasi melaporkan lokasi anda, yang hanya boleh dilihat oleh syarikat anda; lokasi dikosongkan sebaik sahaja anda tamat tugas.
3. Tugasan: tiada kumpulan tugasan terbuka; anda hanya melihat tugasan yang ditugaskan oleh syarikat anda. Sahkan setiap langkah: bertolak, tiba, penumpang menaiki kenderaan, selesai.
4. Perjalanan: navigasi satu ketikan (membuka aplikasi peta telefon anda) dan panggilan satu ketikan; selepas selesai, rekod perbatuan serta tol, bahan api, letak kereta dan kos perjalanan lain.
5. Syif dan perbelanjaan: apabila syarikat anda mengaktifkannya, lihat syif anda dan hantar tuntutan perbelanjaan.
6. Mesej: pemberitahuan syarikat; sembang serta panggilan suara atau video dengan rakan sekerja atau pengguna yang ditemui melalui ID pengguna atau nombor telefon; sekat dan laporkan; "Sokongan Rasmi Transit Pulse" disematkan. Anda boleh mematikan carian melalui nombor telefon di halaman Saya.
7. Dokumen syarikat: di "Tetapan → Dasar & hubungan", baca perjanjian pemandu, peraturan perjalanan dan maklumat insurans syarikat anda.
8. Kecemasan: butang "SOS" di halaman utama menghubungi syarikat anda atau 999.
9. Privasi: di "Saya → Privasi & data peribadi", eksport data anda, hantar permintaan atau mohon pemadaman akaun.
10. Nota: peraturan kerjasama, penyelesaian bayaran dan insentif antara anda dan syarikat mengikut perjanjian pemandu syarikat tersebut; hubungi syarikat anda mengenai pertikaian tempahan.$ms$);

update public.legal_documents d
   set body_zh = v.zh, body_en = v.en, body_ms = v.ms, version = 'V1.2', effective_on = date '2026-12-06'
  from legal_v12 v
 where d.code = v.code;

-- 手册改为连续编号 19–21
update public.legal_documents set doc_no = 19 where code = 'manual_admin';
update public.legal_documents set doc_no = 20 where code = 'manual_driver';
update public.legal_documents set doc_no = 21 where code = 'manual_passenger';

do $$
begin
    if (select count(*) from public.legal_documents where version = 'V1.2') <> 12 then
        raise exception 'legal_v1_2: expected 12 updated documents';
    end if;
end $$;

drop table legal_v12;
