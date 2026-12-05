-- =====================================================================
-- 政策英文版 / 马来文版 + 主题偏好
--
--   1. legal_documents 增加马来文标题与正文（title_ms / body_ms），并写入英文版（body_en）。
--      译文以平台提供的 EN / BM 官方译稿为基础，按 V1.0 中文定稿的修订同步调整，三种语言内容一致。
--      内容未变，版本仍为 V1.0，不要求用户重新同意。
--      App 按系统语言显示：中文系统 → 中文，马来文系统 → 马来文，其他 → 英文。
--   2. profiles.preferred_theme：界面主题，null = 跟随系统，'light' / 'dark' = 用户手动选择。
-- =====================================================================

alter table public.legal_documents
    add column title_ms text,
    add column body_ms  text;

alter table public.profiles
    add column preferred_theme text check (preferred_theme in ('light', 'dark'));

-- 操作日志忽略主题偏好（个人显示设置，不是业务数据）
create or replace function public.audit_row() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    j_new jsonb := case when tg_op <> 'DELETE' then to_jsonb(new) end;
    j_old jsonb := case when tg_op <> 'INSERT' then to_jsonb(old) end;
    j jsonb := coalesce(j_new, j_old);
    ignored text[] := array['updated_at', 'created_at', 'current_lat', 'current_lng', 'last_located_at',
                            'online_status', 'preferred_currency', 'preferred_language', 'preferred_theme', 'avatar_url'];
    diff jsonb := '{}'::jsonb;
    k text;
    v_id text;
    v_company uuid;
begin
    if tg_op = 'UPDATE' then
        for k in select jsonb_object_keys(j_new) loop
            if not (k = any (ignored)) and (j_new -> k) is distinct from (j_old -> k) then
                diff := diff || jsonb_build_object(k, jsonb_build_array(j_old -> k, j_new -> k));
            end if;
        end loop;
        if diff = '{}'::jsonb then
            return null;
        end if;
    else
        diff := j - ignored;
    end if;

    select string_agg(j ->> a, '/') into v_id from unnest(tg_argv) a;
    v_company := case tg_table_name
                     when 'companies' then (j ->> 'id')::uuid
                     when 'profiles' then (j ->> 'company_id')::uuid
                     when 'drivers' then public.profile_company((j ->> 'id')::uuid)
                     else (j ->> 'company_id')::uuid
                 end;
    if tg_table_name = 'profiles' and tg_op = 'UPDATE' and v_company is null then
        v_company := (j_old ->> 'company_id')::uuid;
    end if;

    insert into audit_log (actor_id, company_id, entity, entity_id, action, changes)
    values (auth.uid(), v_company, tg_table_name, v_id, lower(tg_op), diff);
    return null;
end $$;
revoke execute on function public.audit_row() from public, anon, authenticated;

-- 待同意文件也返回马来文标题（返回列变化，需重建）
drop function public.pending_legal_documents();
create function public.pending_legal_documents()
returns table (code text, doc_no int, version text, title_zh text, title_en text, title_ms text)
language sql stable security definer set search_path = public as $$
    select d.code, d.doc_no, d.version, d.title_zh, d.title_en, d.title_ms
      from legal_documents d
     where public.identity_kind(auth.uid()) = any (d.required_for)
       and not exists (select 1 from legal_consents c
                        where c.user_id = auth.uid() and c.doc_code = d.code and c.doc_version = d.version)
     order by d.doc_no;
$$;
revoke execute on function public.pending_legal_documents() from public, anon;
grant execute on function public.pending_legal_documents() to authenticated;

-- ---------------------------------------------------------------------
-- 译文
-- ---------------------------------------------------------------------
create temp table legal_i18n (code text primary key, title_en text, title_ms text, body_en text, body_ms text);

insert into legal_i18n values
('subscription_agreement',
 'Transit Enterprise Onboarding and Software Subscription Service Agreement',
 'Perjanjian Penyertaan Perusahaan dan Perkhidmatan Langganan Perisian Transit', $en$
This Agreement is entered into by and between **Stellar Elite Enterprise (the “Platform”)** and the enterprise that completes the onboarding registration (the “Tenant Enterprise”). When the Tenant Enterprise ticks the box indicating acceptance and submits its onboarding application, it represents that it has fully read, understood and agreed to all terms of this Agreement.

### 1. Service Description
The Platform provides the Transit series of SaaS fleet management and dispatch software, including the driver application Transit Driver, the administration application Transit Admin and, once enabled by a Tenant Enterprise for its own customers, the passenger application Transit Pulse. The Platform provides software technology services only and charges subscription fees on a monthly or annual basis.

The Platform does not provide passenger transport, pick-up or transportation services; does not dispatch orders, does not collect fares on behalf of others, does not participate in settlement between passengers and drivers, and does not guarantee the fulfilment of transportation services. Order entry, pricing, dispatch and collection are decided and recorded by the Tenant Enterprise itself in the software. The Platform does not list, recommend or match Tenant Enterprises to the public; passengers may only use a Tenant Enterprise’s services through the dedicated access provided by that Tenant Enterprise.

### 2. Tenant Enterprise Undertakings
The Tenant Enterprise undertakes that it shall:
1. Hold all qualifications, licences and insurance required to conduct passenger transport and pick-up services in its operating region. If it conducts business in Singapore, the Tenant Enterprise shall independently bear all legal and regulatory responsibilities in Singapore;
2. Be solely responsible for driver vetting, vehicle inspections, commercial vehicle insurance, safety management, fare setting, collection of payments, refunds and dispute handling;
3. Enter its own privacy policy, service agreement, ride rules and other documents applicable to passengers and drivers under “Company documents” in the backend, for viewing by end users;
4. Ensure that all uploaded materials are true and valid, and proactively notify the Platform if any qualification or licence expires, is revoked or becomes invalid;
5. Indemnify the Platform against all losses, fines, legal fees and claim expenses arising from the Tenant Enterprise’s violations, false materials, transportation accidents or user complaints.

### 3. Subscription Fees and Cancellation Rules
Subscription fees shall be subject to the quotation confirmed by both parties. Once a subscription has been activated, the fees are non-refundable. The Tenant Enterprise may cancel its subscription at any time under “Subscription” in the backend. Subscription benefits shall remain effective until the end of the current subscription period and will not be renewed upon expiry. The Platform has not currently reached the Malaysian SST taxable threshold and therefore does not charge SST for the time being. The Platform will publish advance notice if it subsequently reaches the statutory threshold.

### 4. Intellectual Property
The intellectual property rights in the Transit software, interface, trademarks, source code and documentation belong to Stellar Elite Enterprise. The Tenant Enterprise is granted only a limited, non-exclusive and non-transferable right of use, and shall not reverse engineer, copy, further distribute or resell the system.

### 5. Platform Rights and Safe Harbour Mechanism
The Platform does not provide government-level verification or endorsement of the authenticity of the Tenant Enterprise’s operating qualifications or uploaded documents. The Platform reserves the right, upon receipt of a valid complaint, regulatory notice or credible indication of a violation, to temporarily suspend tenant access and require the enterprise to provide evidence and rectify the issue. If the enterprise refuses to rectify the issue, the Platform may permanently close the tenant account without refunding subscription fees.

### 6. Exclusion of Liability
The Platform shall not be liable for the Tenant Enterprise’s transportation services, traffic accidents, passenger or driver disputes, receipt or payment of funds, or insurance claims. The Platform only undertakes to maintain the operation of the software itself in accordance with the SLA.

### 7. Amendments and Termination
The Platform may publish updates to this Agreement in advance; after material terms are updated, the Tenant Enterprise’s administrators must confirm them again in the App. The Platform is entitled to terminate the service if a tenant violates the rules or fails to pay subscription fees when due. Upon termination of this Agreement, the enterprise may export its own data in accordance with the Data Export Policy.

### 8. Governing Law
This Agreement shall be governed by the laws of Malaysia. Any dispute shall be submitted to the courts of competent jurisdiction in the State of Johor, Malaysia.

### 9. Contact Channels
- General Enquiries: info@stellartechstudio.com
- Technical Support and Complaints: support@stellartechstudio.com
- Emergency Contact WhatsApp: +601167936058
$en$, $ms$
Perjanjian ini dibuat antara **Stellar Elite Enterprise (“Platform”)** dengan perusahaan yang melengkapkan pendaftaran penyertaan (“Perusahaan Penyewa”). Apabila Perusahaan Penyewa menandakan kotak persetujuan dan mengemukakan permohonan penyertaan, Perusahaan Penyewa dianggap telah membaca, memahami dan bersetuju sepenuhnya dengan semua terma dalam Perjanjian ini.

### 1. Perihalan Perkhidmatan
Platform menyediakan perisian pengurusan armada dan penghantaran SaaS siri Transit, termasuk aplikasi pemandu Transit Driver, aplikasi pentadbir Transit Admin dan, setelah diaktifkan oleh Perusahaan Penyewa untuk pelanggannya sendiri, aplikasi penumpang Transit Pulse. Platform hanya menyediakan perkhidmatan teknologi perisian dan mengenakan yuran langganan secara bulanan atau tahunan.

Platform tidak menyediakan perkhidmatan pengangkutan penumpang, pengambilan atau pengangkutan; tidak menghantar tugasan, tidak mengutip tambang bagi pihak mana-mana pihak, tidak mengambil bahagian dalam penyelesaian bayaran antara penumpang dengan pemandu, dan tidak menjamin pelaksanaan perkhidmatan pengangkutan. Kemasukan pesanan, penetapan harga, penghantaran tugasan dan kutipan bayaran ditentukan dan direkodkan sendiri oleh Perusahaan Penyewa dalam perisian. Platform tidak menyenaraikan, mengesyorkan atau memadankan Perusahaan Penyewa kepada orang awam; penumpang hanya boleh menggunakan perkhidmatan sesebuah Perusahaan Penyewa melalui akses khusus yang disediakan oleh Perusahaan Penyewa tersebut.

### 2. Aku Janji Perusahaan Penyewa
Perusahaan Penyewa beraku janji bahawa Perusahaan Penyewa hendaklah:
1. Mempunyai semua kelayakan, lesen dan insurans yang diperlukan untuk menjalankan perkhidmatan pengangkutan penumpang dan pengambilan di wilayah operasinya. Jika menjalankan perniagaan di Singapura, Perusahaan Penyewa hendaklah menanggung sendiri semua tanggungjawab undang-undang dan kawal selia di Singapura;
2. Bertanggungjawab sepenuhnya terhadap tapisan pemandu, pemeriksaan kenderaan, insurans kenderaan komersial, pengurusan keselamatan, penetapan tambang, kutipan bayaran, bayaran balik dan pengendalian pertikaian;
3. Memasukkan sendiri dasar privasi, perjanjian perkhidmatan, peraturan perjalanan dan dokumen lain yang terpakai kepada penumpang serta pemandu di bahagian “Dokumen syarikat” dalam sistem belakang untuk tatapan pengguna akhir;
4. Memastikan semua bahan yang dimuat naik adalah benar dan sah, serta memaklumkan Platform secara proaktif jika mana-mana kelayakan atau lesen tamat tempoh, dibatalkan atau menjadi tidak sah;
5. Menanggung rugi Platform terhadap semua kerugian, denda, yuran guaman dan perbelanjaan tuntutan yang timbul daripada pelanggaran oleh Perusahaan Penyewa, bahan palsu, kemalangan pengangkutan atau aduan pengguna.

### 3. Yuran Langganan dan Peraturan Pembatalan
Yuran langganan adalah tertakluk kepada sebut harga yang disahkan oleh kedua-dua pihak. Setelah langganan diaktifkan, yuran tidak akan dikembalikan. Perusahaan Penyewa boleh membatalkan langganan pada bila-bila masa di bahagian “Langganan” dalam sistem belakang. Manfaat langganan kekal berkuat kuasa sehingga tamat tempoh langganan semasa dan tidak akan diperbaharui selepas tamat tempoh. Platform pada masa ini belum mencapai ambang bercukai SST Malaysia dan oleh itu tidak mengenakan SST buat masa ini. Platform akan mengeluarkan notis awal jika ambang berkanun dicapai pada masa hadapan.

### 4. Harta Intelek
Hak harta intelek bagi perisian Transit, antara muka, tanda dagangan, kod sumber dan dokumentasi adalah milik Stellar Elite Enterprise. Perusahaan Penyewa hanya diberikan hak penggunaan yang terhad, bukan eksklusif dan tidak boleh dipindah milik, serta tidak boleh menjalankan kejuruteraan songsang, menyalin, mengedarkan semula atau menjual semula sistem ini.

### 5. Hak Platform dan Mekanisme Pelabuhan Selamat
Platform tidak menyediakan pengesahan atau pengendorsan di peringkat kerajaan terhadap ketulenan kelayakan operasi atau dokumen yang dimuat naik oleh Perusahaan Penyewa. Platform berhak, setelah menerima aduan yang sah, notis kawal selia atau petunjuk pelanggaran yang boleh dipercayai, menggantung sementara akses penyewa dan meminta perusahaan mengemukakan bukti serta mengambil tindakan pembetulan. Jika perusahaan enggan mengambil tindakan pembetulan, Platform boleh menutup akaun penyewa secara kekal tanpa memulangkan yuran langganan.

### 6. Pengecualian Liabiliti
Platform tidak bertanggungjawab terhadap perkhidmatan pengangkutan Perusahaan Penyewa, kemalangan jalan raya, pertikaian penumpang atau pemandu, penerimaan atau pembayaran wang, atau tuntutan insurans. Platform hanya bertanggungjawab untuk mengekalkan operasi perisian itu sendiri mengikut SLA.

### 7. Pindaan dan Penamatan
Platform boleh menerbitkan kemas kini kepada Perjanjian ini terlebih dahulu; selepas terma penting dikemas kini, pentadbir Perusahaan Penyewa perlu mengesahkannya semula dalam Aplikasi. Platform berhak menamatkan perkhidmatan jika penyewa melanggar peraturan atau gagal membayar yuran langganan apabila perlu dibayar. Selepas Perjanjian ini ditamatkan, perusahaan boleh mengeksport datanya sendiri mengikut Dasar Pengeksportan Data.

### 8. Undang-undang yang Mentadbir
Perjanjian ini ditadbir oleh undang-undang Malaysia. Sebarang pertikaian hendaklah dikemukakan kepada mahkamah yang mempunyai bidang kuasa di Negeri Johor, Malaysia.

### 9. Saluran Perhubungan
- Pertanyaan Umum: info@stellartechstudio.com
- Sokongan Teknikal dan Aduan: support@stellartechstudio.com
- WhatsApp Kecemasan: +601167936058
$ms$),

('dpa', 'Data Processing Agreement (DPA)', 'Perjanjian Pemprosesan Data (DPA)', $en$
This Agreement is made pursuant to Malaysia’s Personal Data Protection Act 2010 (PDPA 2010). The Tenant Enterprise is the Data Controller, and Stellar Elite Enterprise is the Data Processor.

### 1. Processing Purposes
The Platform processes data solely for the purpose of providing SaaS software services: account management, order and journey records, vehicle and driver records, operational log auditing, troubleshooting and customer support. The Platform will not use the Tenant Enterprise’s end-user data for independent marketing purposes.

### 2. Data Retention
All data shall comply with the minimum statutory retention requirements in Malaysia. The Platform may move historical data older than 3 months into compressed archives; archived data will be deleted upon expiry of the statutory retention period.

### 3. Data Security
The Platform adopts reasonable technical and organisational measures to protect data, including row-level access isolation in the database, operational log auditing and encrypted transmission. Sub-processing service providers used by the Platform include: Supabase (database, Singapore region), Tencent Cloud Lighthouse Server (website), Cloudflare, Maileroo (email), GitHub (application package distribution) and Apple (iOS application distribution).

### 4. Data Subject Rights
Data subjects (passengers and drivers) may submit requests for access, correction, withdrawal of consent and deletion of personal data to the Tenant Enterprise, which acts as the Controller. The Platform will assist the Tenant Enterprise in completing such requests.

### 5. Data Breach Notification
Once the Platform discovers a personal data breach, it will notify the Tenant Enterprise in a timely manner as required by the PDPA and cooperate in the investigation and remedial measures.

### 6. Data Storage Location and Cross-Border Transfers
The Platform’s database is hosted in the Supabase Singapore region; personal data is therefore transferred to and stored in Singapore. The Platform binds its sub-processors to data security obligations by agreement. The Tenant Enterprise shall inform its passengers and drivers in its own privacy policy that data is stored in Singapore; any other cross-border transfer initiated by the Tenant Enterprise is the Tenant Enterprise’s responsibility to make compliant with the PDPA.

### 7. DPO Contact
Data Protection Officer Contact Email: info@stellartechstudio.com
$en$, $ms$
Perjanjian ini dibuat menurut Akta Perlindungan Data Peribadi 2010 Malaysia (PDPA 2010). Perusahaan Penyewa ialah Pengawal Data, manakala Stellar Elite Enterprise ialah Pemproses Data.

### 1. Tujuan Pemprosesan
Platform memproses data semata-mata bagi tujuan menyediakan perkhidmatan perisian SaaS: pengurusan akaun, rekod pesanan dan perjalanan, rekod kenderaan dan pemandu, audit log operasi, penyelesaian masalah dan sokongan pelanggan. Platform tidak akan menggunakan data pengguna akhir Perusahaan Penyewa untuk tujuan pemasaran bebas.

### 2. Penyimpanan Data
Semua data hendaklah mematuhi keperluan penyimpanan minimum berkanun di Malaysia. Platform boleh memindahkan data sejarah yang melebihi 3 bulan ke dalam arkib termampat; data arkib akan dipadamkan selepas tamat tempoh berkanun.

### 3. Keselamatan Data
Platform menggunakan langkah teknikal dan organisasi yang munasabah untuk melindungi data, termasuk pengasingan akses peringkat baris dalam pangkalan data, audit log operasi dan penghantaran yang disulitkan. Penyedia perkhidmatan subpemproses yang digunakan oleh Platform termasuk: Supabase (pangkalan data, rantau Singapura), Tencent Cloud Lighthouse Server (laman web), Cloudflare, Maileroo (e-mel), GitHub (pengedaran pakej pemasangan) dan Apple (pengedaran aplikasi iOS).

### 4. Hak Subjek Data
Subjek data (penumpang dan pemandu) boleh mengemukakan permintaan akses, pembetulan, penarikan balik persetujuan dan pemadaman data peribadi kepada Perusahaan Penyewa yang bertindak sebagai Pengawal Data. Platform akan membantu Perusahaan Penyewa menyelesaikan permintaan tersebut.

### 5. Pemberitahuan Pelanggaran Data
Sebaik sahaja Platform mengesan pelanggaran data peribadi, Platform akan memaklumkan Perusahaan Penyewa dalam masa yang sewajarnya sebagaimana dikehendaki oleh PDPA serta bekerjasama dalam penyiasatan dan langkah pemulihan.

### 6. Lokasi Penyimpanan Data dan Pemindahan Rentas Sempadan
Pangkalan data Platform dihoskan di rantau Singapura Supabase; oleh itu data peribadi dipindahkan ke dan disimpan di Singapura. Platform mengikat subpemprosesnya dengan kewajipan keselamatan data melalui perjanjian. Perusahaan Penyewa hendaklah memaklumkan penumpang dan pemandunya dalam dasar privasinya sendiri bahawa data disimpan di Singapura; sebarang pemindahan rentas sempadan lain yang dimulakan oleh Perusahaan Penyewa adalah tanggungjawab Perusahaan Penyewa untuk dipatuhkan dengan PDPA.

### 7. Maklumat Perhubungan DPO
E-mel Pegawai Perlindungan Data: info@stellartechstudio.com
$ms$),

('sla', 'Service Level Agreement (SLA)', 'Perjanjian Tahap Perkhidmatan (SLA)', $en$
This SLA sets out the service availability, response times and exclusions applicable to the Transit SaaS Platform.

### 1. Availability Target
The Platform’s target monthly service availability is 99.5%. Scheduled maintenance shall not be counted as downtime. Scheduled maintenance will generally be arranged during off-peak early-morning hours in Malaysia, and Tenant Enterprises will be notified in advance by email.

### 2. Incident Classification and Response
- P0 (the entire platform is down for all tenants and booking entry and dispatch are unavailable): 30-minute response. On weekends and public holidays, reports will be accepted only through the emergency WhatsApp number +601167936058;
- P1 (failure of the core booking or dispatch process, affecting the operations of some tenants): 2-hour response (business days, 09:00–18:00 UTC+8);
- P2 (abnormalities in reports or non-core functions): 8 business-hour response.

Regular enquiry support hours: Monday to Friday, 09:00–18:00 UTC+8. No regular proactive technical support is provided on weekends or public holidays. Only P0 critical incidents may be reported through the designated WhatsApp number.

### 3. Remedies
If the Platform fails to meet the monthly availability target, the remedy shall be an extension of the subscription period. No cash refund shall be provided. The Platform shall not be liable for any indirect loss, loss of profits, transportation business loss or third-party claims.

### 4. Exclusions from Coverage
The Tenant Enterprise’s own payment gateway, driver mobile phones, local networks, failures of third-party map applications, operational errors by the Tenant Enterprise, the Tenant Enterprise’s own violations, DDoS attacks and force majeure events are all excluded from coverage under this SLA.
$en$, $ms$
SLA ini menetapkan ketersediaan perkhidmatan, masa tindak balas dan pengecualian yang terpakai kepada Platform SaaS Transit.

### 1. Sasaran Ketersediaan
Sasaran ketersediaan perkhidmatan bulanan Platform ialah 99.5%. Penyelenggaraan berjadual tidak dikira sebagai masa henti. Penyelenggaraan berjadual lazimnya akan diatur pada waktu awal pagi di luar waktu puncak di Malaysia, dan Perusahaan Penyewa akan dimaklumkan terlebih dahulu melalui e-mel.

### 2. Pengelasan Insiden dan Tindak Balas
- P0 (seluruh platform tergendala untuk semua penyewa dan kemasukan tempahan serta penghantaran tugasan tidak tersedia): Respons dalam 30 minit. Pada hujung minggu dan cuti umum, laporan hanya diterima melalui nombor WhatsApp kecemasan +601167936058;
- P1 (kegagalan proses teras tempahan atau penghantaran tugasan yang menjejaskan operasi sesetengah penyewa): Respons dalam 2 jam (hari bekerja, 09:00–18:00 UTC+8);
- P2 (gangguan laporan atau fungsi bukan teras): Respons dalam 8 jam waktu bekerja.

Waktu sokongan pertanyaan biasa: Isnin hingga Jumaat, 09:00–18:00 UTC+8. Tiada sokongan teknikal proaktif biasa disediakan pada hujung minggu atau cuti umum. Hanya insiden kritikal P0 boleh dilaporkan melalui nombor WhatsApp yang ditetapkan.

### 3. Remedi
Jika Platform gagal mencapai sasaran ketersediaan bulanan, remedi yang diberikan ialah pelanjutan tempoh langganan. Tiada bayaran balik tunai akan diberikan. Platform tidak bertanggungjawab terhadap sebarang kerugian tidak langsung, kehilangan keuntungan, kerugian perniagaan pengangkutan atau tuntutan pihak ketiga.

### 4. Pengecualian daripada Perlindungan
Gerbang pembayaran milik Perusahaan Penyewa, telefon mudah alih pemandu, rangkaian tempatan, kegagalan aplikasi peta pihak ketiga, kesilapan operasi oleh Perusahaan Penyewa, pelanggaran oleh Perusahaan Penyewa sendiri, serangan DDoS dan kejadian force majeure semuanya dikecualikan daripada perlindungan di bawah SLA ini.
$ms$),

('tenant_security', 'Tenant Isolation and Data Security Policy', 'Dasar Pengasingan Penyewa dan Keselamatan Data', $en$
1. The Platform adopts a multi-tenant isolation design that isolates the data, permissions and order information of different Tenant Enterprises at the database level and prevents cross-tenant data access;
2. Accounts are separated by role into platform administrators, enterprise administrators and drivers; every creation, modification and deletion of orders, drivers, vehicles, maintenance records, prices, enterprise details and enterprise documents is retained in an operation log, which enterprise administrators can view for their own enterprise in the backend;
3. All data transmissions use encrypted channels; stored data is managed in accordance with the DPA;
4. Platform employees may access data only when necessary for troubleshooting or customer support and shall comply with confidentiality obligations; platform administrators have read-only access to enterprise orders;
5. Platform personnel are prohibited from exporting or distributing tenant business data without authorisation.
$en$, $ms$
1. Platform menggunakan reka bentuk pengasingan berbilang penyewa yang mengasingkan data, kebenaran dan maklumat pesanan Perusahaan Penyewa yang berlainan di peringkat pangkalan data serta mencegah akses data rentas penyewa;
2. Akaun diasingkan mengikut peranan kepada pentadbir platform, pentadbir perusahaan dan pemandu; setiap penciptaan, pengubahsuaian dan pemadaman pesanan, pemandu, kenderaan, rekod penyelenggaraan, harga, butiran perusahaan dan dokumen perusahaan disimpan dalam log operasi, yang boleh dilihat oleh pentadbir perusahaan bagi perusahaan mereka sendiri dalam sistem belakang;
3. Semua penghantaran data menggunakan saluran yang disulitkan; data yang disimpan diuruskan mengikut DPA;
4. Kakitangan Platform hanya boleh mengakses data apabila perlu untuk penyelesaian masalah atau sokongan pelanggan dan hendaklah mematuhi kewajipan kerahsiaan; pentadbir platform hanya mempunyai akses baca sahaja kepada pesanan perusahaan;
5. Kakitangan Platform dilarang mengeksport atau mengedarkan data perniagaan penyewa tanpa kebenaran.
$ms$),

('data_export', 'Customer Data Export and Deletion Policy', 'Dasar Pengeksportan dan Pemadaman Data Pelanggan', $en$
1. During an active subscription, a Tenant Enterprise may export its booking ledger and operating reports (CSV format) itself in the backend, and may request the export of other business data belonging to its own tenant;
2. After subscription termination, the Platform will retain archived data for the minimum period required by law and delete it after the statutory retention period expires;
3. The Platform will not proactively provide tenant data to any third party unless it receives formal documentation from a legally authorised Malaysian authority;
4. Export requests other than self-service exports shall be submitted to support@stellartechstudio.com.
$en$, $ms$
1. Semasa langganan masih aktif, Perusahaan Penyewa boleh mengeksport sendiri lejar tempahan dan laporan operasi (format CSV) dalam sistem belakang, dan boleh memohon pengeksportan data perniagaan lain milik penyewanya sendiri;
2. Selepas langganan ditamatkan, Platform akan menyimpan data arkib untuk tempoh minimum yang dikehendaki oleh undang-undang dan memadamkannya selepas tempoh berkanun tamat;
3. Platform tidak akan secara proaktif memberikan data penyewa kepada mana-mana pihak ketiga melainkan Platform menerima dokumen rasmi daripada pihak berkuasa Malaysia yang diberi kuasa di sisi undang-undang;
4. Permohonan pengeksportan selain eksport layan diri hendaklah dikemukakan kepada support@stellartechstudio.com.
$ms$),

('content_compliance', 'Platform Content and Compliance Review Policy', 'Dasar Kandungan Platform dan Semakan Pematuhan', $en$
1. The Tenant Enterprise is responsible for ensuring that the agreements, promotional copy and qualification documents it uploads are authentic and lawful. The Platform does not conduct government-level verification;
2. The Platform provides a complaint channel — “Settings → Policies & contact” in the App and the email support@stellartechstudio.com — through which users may report enterprise violations, unlicensed operations, fraud and other misconduct;
3. Upon receipt of valid evidence or regulatory correspondence, the Platform will notify the enterprise to provide evidence and rectify the issue within a specified period. If the enterprise fails to cooperate by the deadline, the Platform may suspend or close the tenant;
4. All complaints, investigations and handling records will be retained and archived for regulatory inspection.
$en$, $ms$
1. Perusahaan Penyewa bertanggungjawab memastikan perjanjian, bahan promosi dan dokumen kelayakan yang dimuat naik adalah tulen dan sah. Platform tidak menjalankan pengesahan di peringkat kerajaan;
2. Platform menyediakan saluran aduan — “Tetapan → Dasar & hubungi kami” dalam Aplikasi dan e-mel support@stellartechstudio.com — yang membolehkan pengguna melaporkan pelanggaran oleh perusahaan, operasi tanpa lesen, penipuan dan salah laku lain;
3. Setelah menerima bukti yang sah atau surat-menyurat kawal selia, Platform akan memaklumkan perusahaan supaya mengemukakan bukti dan mengambil tindakan pembetulan dalam tempoh yang ditetapkan. Jika perusahaan gagal bekerjasama sebelum tarikh akhir, Platform boleh menggantung atau menutup penyewa;
4. Semua rekod aduan, penyiasatan dan pengendalian akan disimpan serta diarkibkan untuk pemeriksaan pihak berkuasa.
$ms$),

('acceptable_use', 'Acceptable Use Policy', 'Dasar Penggunaan Yang Boleh Diterima', $en$
Tenant Enterprises must not use the Transit system for:
1. Passenger transport or pick-up services without lawful qualifications;
2. Fraud, illegal cross-border pick-up and drop-off services, human trafficking or the transportation of prohibited goods;
3. Harassment, false advertising or infringement of the rights and interests of others;
4. Disruption of the Platform, attacks on servers, web scraping or malicious high-volume requests.

If a violation is discovered, the Platform may immediately freeze the tenant and terminate the subscription without a refund.
$en$, $ms$
Perusahaan Penyewa tidak boleh menggunakan sistem Transit untuk:
1. Perkhidmatan pengangkutan penumpang atau pengambilan tanpa kelayakan yang sah;
2. Penipuan, perkhidmatan pengambilan dan penghantaran rentas sempadan yang menyalahi undang-undang, pemerdagangan manusia atau pengangkutan barangan larangan;
3. Gangguan, pengiklanan palsu atau pelanggaran hak dan kepentingan orang lain;
4. Penggangguan Platform, serangan terhadap pelayan, pengikisan web (web scraping) atau permintaan berskala besar yang berniat jahat.

Jika pelanggaran dikesan, Platform boleh serta-merta membekukan penyewa dan menamatkan langganan tanpa bayaran balik.
$ms$),

('support', 'Technical Support Policy', 'Dasar Sokongan Teknikal', $en$
Regular support hours: Monday to Friday, 09:00–18:00 UTC+8.
- Free support scope: faults in the Platform’s own functions, system bugs and guidance on Platform configuration;
- Additional charges: custom development, separate implementation, tenant-side networks and troubleshooting of the tenant’s own payment gateway;
- Weekends and public holidays: only P0 full-platform critical incidents will be handled through WhatsApp +601167936058;
- Support channel: support@stellartechstudio.com.
$en$, $ms$
Waktu sokongan biasa: Isnin hingga Jumaat, 09:00–18:00 UTC+8.
- Skop sokongan percuma: Kerosakan fungsi Platform itu sendiri, pepijat sistem dan panduan konfigurasi Platform;
- Caj tambahan: Pembangunan tersuai, pelaksanaan berasingan, rangkaian di pihak perusahaan dan penyelesaian masalah gerbang pembayaran milik perusahaan;
- Hujung minggu dan cuti umum: Hanya insiden kecemasan P0 yang melibatkan keseluruhan platform akan dikendalikan melalui WhatsApp +601167936058;
- Saluran sokongan: support@stellartechstudio.com.
$ms$),

('admin_privacy', 'Stellar Service Provider Privacy Policy (For Enterprise Administrators)', 'Dasar Privasi Penyedia Perkhidmatan Stellar (Untuk Pentadbir Perusahaan)', $en$
This Policy applies to Tenant Enterprise administrators and enterprise contacts.

The Platform collects enterprise administrators’ names, email addresses, contact telephone numbers, login logs, operation logs and operational support messages for account management, subscription notifications, technical support and security auditing. Data is stored in the Supabase Singapore region, handled in accordance with the PDPA and retained for the minimum period required by law, after which it is archived and deleted. Administrators may submit data rights requests by emailing info@stellartechstudio.com.
$en$, $ms$
Dasar ini terpakai kepada pentadbir Perusahaan Penyewa dan pegawai perhubungan perusahaan.

Platform mengumpul nama pentadbir perusahaan, alamat e-mel, nombor telefon untuk dihubungi, log log masuk, log operasi dan mesej sokongan operasi bagi tujuan pengurusan akaun, pemberitahuan langganan, sokongan teknikal dan audit keselamatan. Data disimpan di rantau Singapura Supabase, dikendalikan mengikut PDPA dan disimpan untuk tempoh minimum yang dikehendaki oleh undang-undang, selepas itu diarkibkan dan dipadamkan. Pentadbir boleh mengemukakan permintaan hak data dengan menghantar e-mel kepada info@stellartechstudio.com.
$ms$),

('cookie', 'Cookie Policy (Official Website)', 'Dasar Kuki (Laman Web Rasmi)', $en$
This Policy applies only to the official Transit website and download page. The official website uses Cookies and similar technologies for session persistence, website access statistics and functional stability. Visitors may use their browser settings to reject non-essential Cookies. The website uses security and access statistics services provided by Cloudflare.

The Transit driver and administration applications are native Apps and do not use browser Cookies.
$en$, $ms$
Dasar ini hanya terpakai kepada laman web rasmi dan halaman muat turun Transit. Laman web rasmi menggunakan Kuki dan teknologi yang serupa untuk mengekalkan sesi, statistik akses laman web dan kestabilan fungsi. Pelawat boleh menggunakan tetapan pelayar mereka untuk menolak Kuki yang tidak penting. Laman web ini menggunakan perkhidmatan keselamatan dan statistik akses yang disediakan oleh Cloudflare.

Aplikasi pemandu dan pentadbir Transit ialah Aplikasi asli dan tidak menggunakan Kuki pelayar.
$ms$),

('ip', 'Intellectual Property Policy', 'Dasar Harta Intelek', $en$
The trademarks, UI, software code, documentation and design copyrights of Transit Pulse, Transit Driver and Transit Admin belong entirely to Stellar Elite Enterprise. No person may copy, distribute, modify, resell or reverse engineer the Platform software without written permission. Tenant Enterprises are granted only the limited right of use provided under the Agreement.
$en$, $ms$
Tanda dagangan, UI, kod perisian, dokumentasi dan hak cipta reka bentuk Transit Pulse, Transit Driver dan Transit Admin adalah milik sepenuhnya Stellar Elite Enterprise. Tiada sesiapa boleh menyalin, mengedarkan, mengubah suai, menjual semula atau menjalankan kejuruteraan songsang terhadap perisian Platform tanpa kebenaran bertulis. Perusahaan Penyewa hanya diberikan hak penggunaan terhad seperti yang diperuntukkan dalam Perjanjian.
$ms$),

('subscription_payment', 'Subscription Fee Payment Policy', 'Dasar Pembayaran Yuran Langganan', $en$
Subscription fees shall be subject to the quotation confirmed by both parties. Fees are non-refundable after subscription activation. An enterprise may cancel its subscription at any time under “Subscription” in the backend; its benefits will continue until the end of the current subscription period and will not be renewed upon expiry. The Platform has not currently reached the Malaysian SST threshold and therefore does not charge SST for the time being. Enquiries concerning bills and invoices shall be sent to support@stellartechstudio.com. If renewal payment is overdue, the Platform is entitled to restrict or close the tenant’s access.
$en$, $ms$
Yuran langganan adalah tertakluk kepada sebut harga yang disahkan oleh kedua-dua pihak. Yuran tidak akan dikembalikan selepas langganan diaktifkan. Perusahaan boleh membatalkan langganan pada bila-bila masa di bahagian “Langganan” dalam sistem belakang; manfaatnya akan berterusan sehingga tamat tempoh langganan semasa dan tidak akan diperbaharui selepas tamat tempoh. Platform pada masa ini belum mencapai ambang SST Malaysia dan oleh itu tidak mengenakan SST buat masa ini. Pertanyaan berkaitan bil dan invois hendaklah dihantar kepada support@stellartechstudio.com. Jika bayaran pembaharuan lewat dibuat, Platform berhak mengehadkan atau menutup akses penyewa.
$ms$),

('security_incident', 'Security Incident Response Plan (Public Summary)', 'Pelan Tindak Balas Insiden Keselamatan (Ringkasan Awam)', $en$
If the Platform detects a data breach, system intrusion or security vulnerability, its internal process will be as follows:
1. Isolate the risk immediately;
2. Assess the scope of the breach;
3. Notify affected Tenant Enterprises within the time limits required by the PDPA;
4. Retain incident logs and cooperate with regulatory investigations;
5. Fix the vulnerability and strengthen security measures.

If an enterprise suspects abnormal data activity, it may immediately contact the Platform by email or emergency WhatsApp.
$en$, $ms$
Jika Platform mengesan kebocoran data, pencerobohan sistem atau kelemahan keselamatan, proses dalaman Platform adalah seperti berikut:
1. Asingkan risiko dengan segera;
2. Nilai skop kebocoran;
3. Maklumkan Perusahaan Penyewa yang terjejas dalam tempoh masa yang dikehendaki oleh PDPA;
4. Simpan log insiden dan bekerjasama dalam penyiasatan pihak berkuasa;
5. Baiki kelemahan dan perkukuh langkah keselamatan.

Jika perusahaan mengesyaki aktiviti data yang tidak normal, perusahaan boleh segera menghubungi Platform melalui e-mel atau WhatsApp kecemasan.
$ms$),

('third_parties', 'Third-Party Service Provider Disclosure Policy', 'Dasar Pendedahan Penyedia Perkhidmatan Pihak Ketiga', $en$
The Platform uses the following third-party service providers for technical support:
1. Supabase: database, accounts and backend storage (Singapore region);
2. Tencent Cloud Lighthouse Application Server: hosting of the website and download page;
3. Cloudflare: CDN and DDoS protection;
4. Maileroo (underlying Gmail service): email sending and receiving;
5. GitHub: application builds and distribution of installation packages;
6. Apple: distribution of iOS / iPadOS applications (App Store, TestFlight). If the applications are later listed on Google Play, Google will be responsible for Android application distribution.

The driver application’s “one-tap navigation” opens a map application installed on the device (such as Google Maps, Waze or Apple Maps); destination information is processed by that application under its own privacy policy. The Platform itself does not send data to map service providers.

The above service providers are all data sub-processors. The Platform will impose data security obligations on them under the DPA framework.
$en$, $ms$
Platform menggunakan penyedia perkhidmatan pihak ketiga berikut untuk sokongan teknikal:
1. Supabase: Pangkalan data, akaun dan storan bahagian belakang (rantau Singapura);
2. Tencent Cloud Lighthouse Application Server: Pengehosan laman web dan halaman muat turun;
3. Cloudflare: CDN dan perlindungan DDoS;
4. Maileroo (perkhidmatan asas Gmail): Penghantaran dan penerimaan e-mel;
5. GitHub: Binaan aplikasi dan pengedaran pakej pemasangan;
6. Apple: Pengedaran aplikasi iOS / iPadOS (App Store, TestFlight). Jika aplikasi kemudiannya disenaraikan di Google Play, Google akan bertanggungjawab terhadap pengedaran aplikasi Android.

Fungsi “navigasi satu sentuhan” dalam aplikasi pemandu membuka aplikasi peta yang dipasang pada peranti (seperti Google Maps, Waze atau Apple Maps); maklumat destinasi diproses oleh aplikasi tersebut mengikut dasar privasinya sendiri. Platform sendiri tidak menghantar data kepada penyedia perkhidmatan peta.

Semua penyedia perkhidmatan di atas ialah subpemproses data. Platform akan mengenakan kewajipan keselamatan data ke atas mereka di bawah rangka kerja DPA.
$ms$),

('end_user_privacy', 'Transit Platform End-User Privacy Policy', 'Dasar Privasi Pengguna Akhir Platform Transit', $en$
This Policy applies to end users of the driver and passenger applications.

Transit is multi-tenant SaaS software. The Tenant Enterprise you belong to or use is the Data Controller of your journey-related business data; Stellar Elite Enterprise acts only as a technical processor providing software services.

The information collected by the Platform includes: name, mobile phone number, email address, device information, order and journey records and App operation records; for the driver application, it also includes the HR and licence information recorded for you by your enterprise. The purposes are to complete order records, dispatch, journey records and security troubleshooting.

Data is stored in the Supabase Singapore region, handled in accordance with Malaysia’s PDPA and retained for the minimum period required by law; historical data older than 3 months may be moved into compressed archives. Requests relating to your data should be submitted to the Tenant Enterprise you belong to or use; the Platform will assist that enterprise in handling the requests.

The Platform will not independently use your information for marketing communications unless you have actively consented to receive marketing communications.

DPO Contact Email: info@stellartechstudio.com
$en$, $ms$
Dasar ini terpakai kepada pengguna akhir aplikasi pemandu dan penumpang.

Transit ialah perisian SaaS berbilang penyewa. Perusahaan Penyewa yang anda sertai atau gunakan ialah Pengawal Data bagi data perniagaan perjalanan anda; Stellar Elite Enterprise hanya bertindak sebagai pemproses teknikal yang menyediakan perkhidmatan perisian.

Maklumat yang dikumpulkan oleh Platform termasuk: nama, nombor telefon mudah alih, alamat e-mel, maklumat peranti, rekod pesanan dan perjalanan serta rekod operasi Aplikasi; bagi aplikasi pemandu, ia turut merangkumi maklumat sumber manusia dan lesen yang direkodkan untuk anda oleh perusahaan anda. Tujuannya adalah untuk melengkapkan rekod pesanan, penghantaran tugasan, rekod perjalanan dan penyelesaian masalah keselamatan.

Data disimpan di rantau Singapura Supabase, dikendalikan mengikut PDPA Malaysia dan disimpan untuk tempoh minimum yang dikehendaki oleh undang-undang; data sejarah yang melebihi 3 bulan mungkin dipindahkan ke dalam arkib termampat. Permintaan berkaitan data anda hendaklah dikemukakan kepada Perusahaan Penyewa yang anda sertai atau gunakan; Platform akan membantu perusahaan tersebut mengendalikan permintaan berkenaan.

Platform tidak akan menggunakan maklumat anda secara bebas untuk komunikasi pemasaran melainkan anda telah memberikan persetujuan secara aktif untuk menerima komunikasi pemasaran.

E-mel Perhubungan DPO: info@stellartechstudio.com
$ms$),

('eula', 'End User Licence Agreement (EULA)', 'Perjanjian Lesen Pengguna Akhir (EULA)', $en$
By downloading, logging in to or using Transit Pulse, Transit Driver or Transit Admin, you agree to this Licence Agreement.

The Platform grants you a limited, non-transferable and non-exclusive licence to use this App. This App is provided solely as a fleet management and dispatch tool. The transportation service and ride contract relationship are between the passenger and the Tenant Enterprise providing the service; the cooperation between a driver and a Tenant Enterprise is governed by that enterprise’s driver agreement. The Platform assumes no responsibility for transportation, accidents, fares or insurance. You must not use the App for illegal activities. You are responsible for the security of your account. The Platform may update the App and discontinue support for older versions.
$en$, $ms$
Dengan memuat turun, log masuk ke atau menggunakan Transit Pulse, Transit Driver atau Transit Admin, anda bersetuju dengan Perjanjian Lesen ini.

Platform memberikan kepada anda lesen yang terhad, tidak boleh dipindah milik dan bukan eksklusif untuk menggunakan Aplikasi ini. Aplikasi ini disediakan semata-mata sebagai alat pengurusan armada dan penghantaran tugasan. Perkhidmatan pengangkutan dan hubungan kontrak perjalanan adalah antara penumpang dengan Perusahaan Penyewa yang menyediakan perkhidmatan; kerjasama antara pemandu dengan Perusahaan Penyewa adalah tertakluk kepada perjanjian pemandu perusahaan tersebut. Platform tidak bertanggungjawab terhadap pengangkutan, kemalangan, tambang atau insurans. Anda tidak boleh menggunakan Aplikasi untuk aktiviti yang menyalahi undang-undang. Anda bertanggungjawab terhadap keselamatan akaun anda. Platform boleh mengemas kini Aplikasi dan menghentikan sokongan untuk versi yang lebih lama.
$ms$),

('marketing_consent', 'Platform Marketing Communications Consent Policy', 'Dasar Persetujuan Komunikasi Pemasaran Platform', $en$
The Platform will not proactively send marketing messages to passengers or drivers. If a user actively consents to receiving notifications, the Platform will only send notifications concerning Platform maintenance and version announcements. Marketing messages may be unsubscribed from at any time. WhatsApp and SMS notifications shall comply with Malaysian marketing consent rules. Commercial advertisements will not be sent proactively without consent.
$en$, $ms$
Platform tidak akan secara proaktif menghantar mesej pemasaran kepada penumpang atau pemandu. Jika pengguna secara aktif bersetuju untuk menerima pemberitahuan, Platform hanya akan menghantar pemberitahuan berkaitan penyelenggaraan Platform dan pengumuman versi. Komunikasi pemasaran boleh dilanggan keluar pada bila-bila masa. Pemberitahuan WhatsApp dan SMS hendaklah mematuhi peraturan persetujuan pemasaran Malaysia. Iklan komersial tidak akan dihantar secara proaktif tanpa persetujuan.
$ms$),

('company_selection_notice', 'Operator Confirmation Notice', 'Notis Pengesahan Pengendali Perkhidmatan', $en$
(Shown before a passenger places an order. The passenger application is not yet available.)

When you place an order through the dedicated access provided by a Tenant Enterprise, you confirm that the passenger transport service for this order is provided by that Tenant Enterprise and that the passenger enters into a service contract with that enterprise. All matters relating to fares, refunds, insurance, safety and disputes are the responsibility of that Tenant Enterprise. You may view the passenger agreement, privacy policy and ride rules provided by that enterprise in the App. Stellar Elite Enterprise provides software technology services only and does not participate in transportation fulfilment.
$en$, $ms$
(Dipaparkan sebelum penumpang membuat pesanan. Aplikasi penumpang belum tersedia.)

Apabila anda membuat pesanan melalui akses khusus yang disediakan oleh sesebuah Perusahaan Penyewa, anda mengesahkan bahawa perkhidmatan pengangkutan penumpang bagi pesanan ini disediakan oleh Perusahaan Penyewa tersebut dan penumpang memasuki kontrak perkhidmatan dengan perusahaan tersebut. Semua perkara berkaitan tambang, bayaran balik, insurans, keselamatan dan pertikaian adalah tanggungjawab Perusahaan Penyewa tersebut. Anda boleh melihat perjanjian penumpang, dasar privasi dan peraturan perjalanan yang disediakan oleh perusahaan tersebut dalam Aplikasi. Stellar Elite Enterprise hanya menyediakan perkhidmatan teknologi perisian dan tidak terlibat dalam pelaksanaan pengangkutan.
$ms$),

('manual_admin', 'Transit Admin Administrator User Manual', 'Manual Pengguna Pentadbir Transit Admin', $en$
This manual is for backend administrators of Tenant Enterprises.
1. Onboarding and enterprise details: register as a transport company in the administration App; a free trial starts once the Platform approves the application. Maintain the customer service phone number, email and address under “Company” (the driver application’s Emergency button calls the customer service number);
2. Company documents: under “Company → Company documents”, enter your enterprise’s passenger terms, passenger privacy policy, ride rules, driver agreement and insurance information; drivers can view the driver-related documents in the driver application;
3. Driver management: drivers register with your invitation code and are reviewed by an administrator; maintain HR records such as employee number, employment status, and driving licence and PSV expiry dates;
4. Vehicles and fleet: register vehicles, road tax / insurance / permit / inspection expiry dates and maintenance records;
5. Bookings and dispatch: enter bookings in the ledger; your dispatcher assigns each booking to one of your own drivers and vehicles; record payment status and journey records;
6. Fares: set your enterprise’s prices by city and vehicle class;
7. Reports and export: view operating reports by period; the booking ledger and operating reports can be exported as CSV;
8. Operation log: view key operations performed by your enterprise’s accounts under “Audit log”;
9. Subscription: view the expiry date under “Company → Subscription” and cancel at any time (benefits continue until the end of the current period);
10. Account permissions: currently every backend account of an enterprise is an enterprise administrator; role-based permissions for customer service, dispatch and finance will be provided in a later version;
11. Platform limitation: the backend is used only for record-keeping; payments are collected by the enterprise itself, and the Platform does not collect any money on its behalf;
12. Fault reporting: send general issues to support@stellartechstudio.com; report major incidents through emergency WhatsApp +601167936058.
$en$, $ms$
Manual ini adalah untuk pentadbir sistem belakang Perusahaan Penyewa.
1. Penyertaan dan butiran perusahaan: daftar sebagai syarikat pengangkutan dalam Aplikasi pentadbir; percubaan percuma bermula setelah Platform meluluskan permohonan. Kemas kini nombor telefon khidmat pelanggan, e-mel dan alamat di bahagian “Syarikat” (butang Kecemasan dalam aplikasi pemandu akan menghubungi nombor khidmat pelanggan);
2. Dokumen syarikat: di bahagian “Syarikat → Dokumen syarikat”, masukkan terma penumpang, dasar privasi penumpang, peraturan perjalanan, perjanjian pemandu dan maklumat insurans perusahaan anda; pemandu boleh melihat dokumen berkaitan pemandu dalam aplikasi pemandu;
3. Pengurusan pemandu: pemandu mendaftar dengan kod jemputan anda dan disemak oleh pentadbir; kemas kini rekod sumber manusia seperti nombor pekerja, status pekerjaan serta tarikh tamat lesen memandu dan PSV;
4. Kenderaan dan armada: daftar kenderaan, tarikh tamat cukai jalan / insurans / permit / pemeriksaan dan rekod penyelenggaraan;
5. Tempahan dan penghantaran tugasan: masukkan tempahan dalam lejar; penghantar tugas anda menugaskan setiap tempahan kepada pemandu dan kenderaan anda sendiri; rekod status bayaran dan rekod perjalanan;
6. Tambang: tetapkan harga perusahaan anda mengikut bandar dan kelas kenderaan;
7. Laporan dan eksport: lihat laporan operasi mengikut tempoh; lejar tempahan dan laporan operasi boleh dieksport sebagai CSV;
8. Log operasi: lihat operasi penting yang dilakukan oleh akaun perusahaan anda di bahagian “Log audit”;
9. Langganan: lihat tarikh tamat di bahagian “Syarikat → Langganan” dan batalkan pada bila-bila masa (manfaat berterusan sehingga akhir tempoh semasa);
10. Kebenaran akaun: pada masa ini setiap akaun sistem belakang sesebuah perusahaan ialah pentadbir perusahaan; kebenaran mengikut peranan untuk khidmat pelanggan, penghantaran tugasan dan kewangan akan disediakan dalam versi akan datang;
11. Had Platform: sistem belakang hanya digunakan untuk tujuan rekod; bayaran dikutip sendiri oleh perusahaan, dan Platform tidak mengutip sebarang wang bagi pihaknya;
12. Pelaporan kerosakan: hantar isu biasa kepada support@stellartechstudio.com; laporkan insiden besar melalui WhatsApp kecemasan +601167936058.
$ms$),

('manual_driver', 'Transit Driver Driver Application User Manual', 'Manual Pengguna Aplikasi Pemandu Transit Driver', $en$
This manual is to be provided by the Tenant Enterprise to its drivers.
1. Registration and login: register with the invitation code provided by your enterprise; your account is reviewed by the enterprise administrator;
2. Job process: the driver application has no job pool; it only shows jobs assigned to you by your enterprise. Confirm each step in turn: on the way, arrived, passenger on board, dropped off;
3. Journey operations: one-tap navigation (opens the map application on your phone) and one-tap calling of the customer; after drop-off, record odometer readings and tolls, fuel, parking and other costs in the journey record;
4. Company documents: view your enterprise’s driver agreement, ride rules and insurance information under “Settings → Policies & contact”;
5. Appeals: submit order disputes to your enterprise’s customer service;
6. Emergency assistance: the “Emergency” button on the jobs page calls your enterprise or 999 with one tap;
7. Note: the cooperation, settlement, rewards and penalties between drivers and the enterprise are governed by that enterprise’s own driver agreement.
$en$, $ms$
Manual ini hendaklah diberikan oleh Perusahaan Penyewa kepada pemandunya.
1. Pendaftaran dan log masuk: daftar dengan kod jemputan yang diberikan oleh perusahaan anda; akaun anda disemak oleh pentadbir perusahaan;
2. Proses tugasan: aplikasi pemandu tidak mempunyai kolam tugasan; ia hanya memaparkan tugasan yang ditugaskan kepada anda oleh perusahaan anda. Sahkan setiap langkah mengikut urutan: dalam perjalanan, tiba, penumpang menaiki kenderaan, penumpang diturunkan;
3. Operasi perjalanan: navigasi satu sentuhan (membuka aplikasi peta pada telefon anda) dan panggilan pelanggan satu sentuhan; selepas penumpang diturunkan, rekodkan bacaan odometer serta tol, bahan api, letak kereta dan kos lain dalam rekod perjalanan;
4. Dokumen syarikat: lihat perjanjian pemandu, peraturan perjalanan dan maklumat insurans perusahaan anda di bahagian “Tetapan → Dasar & hubungi kami”;
5. Rayuan: kemukakan pertikaian pesanan kepada khidmat pelanggan perusahaan anda;
6. Bantuan kecemasan: butang “Kecemasan” di halaman tugasan menghubungi perusahaan anda atau 999 dengan satu sentuhan;
7. Nota: kerjasama, penyelesaian bayaran, ganjaran dan penalti antara pemandu dengan perusahaan adalah tertakluk kepada perjanjian pemandu milik perusahaan tersebut.
$ms$),

('manual_passenger', 'Transit Pulse Passenger Application User Manual', 'Manual Pengguna Aplikasi Penumpang Transit Pulse', $en$
(The passenger application is not yet available. The following is a reserved description.)
1. Open the booking page of the transport enterprise you use through the dedicated link or company code that enterprise provides;
2. Review that enterprise’s ride rules and privacy policy and confirm;
3. Enter the journey details and submit the order;
4. View the driver and vehicle assigned by the enterprise, and contact the driver;
5. After the journey ends, pay in accordance with that enterprise’s payment method;
6. Complaints, lost property and refunds: contact that transport enterprise’s customer service directly;
7. The Platform provides software only, does not collect fares and is not responsible for transportation fulfilment.
$en$, $ms$
(Aplikasi penumpang belum tersedia. Yang berikut ialah penerangan simpanan.)
1. Buka halaman tempahan perusahaan pengangkutan yang anda gunakan melalui pautan khusus atau kod syarikat yang diberikan oleh perusahaan tersebut;
2. Semak peraturan perjalanan dan dasar privasi perusahaan tersebut serta berikan pengesahan;
3. Masukkan butiran perjalanan dan hantar pesanan;
4. Lihat pemandu dan kenderaan yang ditugaskan oleh perusahaan, serta hubungi pemandu;
5. Selepas perjalanan tamat, buat bayaran mengikut kaedah pembayaran perusahaan tersebut;
6. Aduan, barang hilang dan bayaran balik: hubungi terus khidmat pelanggan perusahaan pengangkutan tersebut;
7. Platform hanya menyediakan perisian, tidak mengutip tambang dan tidak bertanggungjawab terhadap pelaksanaan pengangkutan.
$ms$);

update public.legal_documents d
   set title_en = i.title_en,
       title_ms = i.title_ms,
       body_en = btrim(i.body_en, E'\n'),
       body_ms = btrim(i.body_ms, E'\n')
  from legal_i18n i
 where i.code = d.code;

do $$
begin
    if exists (select 1 from public.legal_documents where body_en is null or body_ms is null or title_ms is null) then
        raise exception '政策译文不完整';
    end if;
end $$;

drop table legal_i18n;
