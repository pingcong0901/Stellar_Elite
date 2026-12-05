-- =====================================================================
-- 认证：精简注册、企业资料（K_BIS_INFO）、KYC、车辆认证、证件存储、到期冻结
--
-- 1. 注册只收昵称、邮箱、手机号（区号仅 +60 马来西亚 / +65 新加坡 / +86 中国 / +852 香港）。
--    企业入驻注册不再填公司资料：先建一家“待审核”公司（名称暂用昵称），老板在设置里补全企业资料。
-- 2. 企业资料（老板）：中文名、英文名、SSM 12 位注册号、注册地址、营业 / 注册 / 到期日期、
--    公司邮箱 / 官网 / 微信 / 电话，必须上传 K_BIS_INFO 文件。
-- 3. KYC（老板、管理者、司机）：姓名、身份证 / 护照号码（含字母 = 护照）、性别、出生日期、
--    护照到期、居住地址、邮箱、手机；必须上传身份证正反面或护照资料页。
-- 4. 车辆认证（老板）：车牌、车卡编号、品牌、车款、车型、PETROL / DIESEL、路税 / 保险到期；
--    必须上传车卡正反面、路税、保单。
-- 5. 提交即由数据库自动检测（格式、日期、身份证号与出生日期 / 性别一致、必传文件），
--    通过即生效；平台（全部）与企业老板（本企业管理者、司机的 KYC）可随时人工复审并退回。
-- 6. 未通过或已过期即冻结：
--      企业资料 / 老板 KYC 无效或公司注册到期 → 企业停止服务（company_service_active = false）；
--      管理者 / 司机 KYC 无效或护照过期 → 该账号只读（不能写订单、车辆、司机等业务数据）；
--      车辆未认证或路税 / 保险过期 → 不能派车；司机 KYC 无效 → 不能被派车。
--    本迁移之前已存在的企业有 30 天宽限期（verification_grace_until）。
-- 7. 证件文件存放在私有存储桶 verification，只有本人、所属企业老板和平台管理员能读取。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 0. 通用校验
-- ---------------------------------------------------------------------
create or replace function public.allowed_mobile(p text) returns boolean
language sql immutable as $$
    select coalesce(p ~ '^\+(60|65|86|852)[0-9]{6,12}$', false);
$$;

create or replace function public.valid_email(p text) returns boolean
language sql immutable as $$
    select coalesce(p ~* '^[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}$', false);
$$;

-- 昵称：不允许标点符号（中英文常见标点）
create or replace function public.valid_nickname(p text) returns boolean
language sql immutable as $$
    select nullif(trim(p), '') is not null and length(trim(p)) <= 40
       and trim(p) !~ '[!-/:-@\[-`{-~，。、！？；：“”‘’（）【】《》…—·￥]';
$$;

-- 英文地址：只允许大写英文、数字、空格与标点
create or replace function public.valid_upper_address(p text) returns boolean
language sql immutable as $$
    select p is null or p ~ '^[A-Z0-9 !-/:-@\[-`{-~]*$';
$$;

-- ---------------------------------------------------------------------
-- 1. 注册：昵称 / 邮箱 / 手机号；企业入驻不再要求公司资料
-- ---------------------------------------------------------------------
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    meta jsonb := coalesce(new.raw_user_meta_data, '{}'::jsonb);
    requested public.user_role;
    v_company_role text;
    meta_phone text := nullif(regexp_replace(coalesce(meta ->> 'phone', ''), '[\s-]', '', 'g'), '');
    v_nickname text := nullif(trim(meta ->> 'full_name'), '');
    v_company uuid;
    v_code text;
    v_invite text;
    v_name_zh text;
    v_name_en text;
begin
    requested := case meta ->> 'role' when 'driver' then 'driver'::public.user_role
                                      when 'company' then 'admin'::public.user_role
                                      when 'manager' then 'admin'::public.user_role
                                      else 'passenger'::public.user_role end;
    if v_nickname is not null and not public.valid_nickname(v_nickname) then
        raise exception '昵称不能包含标点符号' using errcode = '22023';
    end if;
    if meta_phone is not null and not public.allowed_mobile(meta_phone) then
        meta_phone := null;      -- 只接受 +60 / +65 / +86 / +852
    end if;

    if requested = 'driver' then
        select id into v_company from companies
         where join_code = upper(trim(coalesce(meta ->> 'company_code', '')));
    elsif meta ->> 'role' = 'manager' then
        v_invite := upper(trim(coalesce(meta ->> 'invite_code', '')));
        select i.company_id into v_company from company_invites i
         where i.code = v_invite and i.used_at is null and i.expires_at > now()
         for update;
        if v_company is null then
            raise exception '邀请码无效或已过期，请向企业老板索取新的邀请码' using errcode = '22023';
        end if;
        v_company_role := 'manager';
    elsif requested = 'admin' then
        -- 运输公司入驻：申请人即老板；公司资料之后在“设置 → 企业资料”补全
        v_name_zh := coalesce(nullif(trim(meta ->> 'company_name_zh'), ''), v_nickname, '新企业');
        v_name_en := coalesce(nullif(trim(meta ->> 'company_name_en'), ''), v_nickname, 'NEW COMPANY');
        v_code := upper(trim(coalesce(meta ->> 'company_short', '')));
        if v_code !~ '^[A-Z0-9]{2,8}$' or exists (select 1 from companies where code = v_code) then
            v_code := generate_company_code();
        end if;
        insert into companies (code, name_zh, name_en, contact_phone, contact_email, subscription_ends_at, status, plan)
        values (v_code, v_name_zh, v_name_en, meta_phone, new.email, now(), 'pending', 'trial')
        returning id into v_company;
        v_company_role := 'owner';
    end if;

    insert into public.profiles (id, role, full_name, phone, preferred_language, company_id, company_role)
    values (new.id, requested, v_nickname, coalesce(new.phone, meta_phone),
            case meta ->> 'language' when 'en' then 'en'::public.app_language
                                     when 'zh' then 'zh'::public.app_language end,
            v_company, v_company_role);
    if requested = 'driver' then
        insert into public.drivers (id) values (new.id);
    elsif v_company_role = 'owner' then
        update companies set applicant_id = new.id where id = v_company;
    elsif v_company_role = 'manager' then
        update company_invites set used_by = new.id, used_at = now() where code = v_invite;
    end if;
    return new;
end $$;

-- ---------------------------------------------------------------------
-- 2. 证件文件：私有存储桶 + 文件登记表
-- ---------------------------------------------------------------------
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('verification', 'verification', false, 10485760,
        array['image/jpeg', 'image/png', 'image/heic', 'image/webp', 'application/pdf'])
on conflict (id) do nothing;

create table public.verification_documents (
    id            uuid primary key default gen_random_uuid(),
    subject       text not null check (subject in ('company', 'kyc', 'vehicle')),
    subject_id    uuid not null,              -- 公司 id / 用户 id / 车辆 id
    company_id    uuid references public.companies (id) on delete cascade,
    kind          text not null check (kind in ('k_bis_info', 'id_front', 'id_back', 'passport_front',
                                                'vehicle_card_front', 'vehicle_card_back', 'road_tax', 'insurance')),
    storage_path  text not null,
    mime_type     text,
    size_bytes    int,
    uploaded_by   uuid default auth.uid() references public.profiles (id) on delete set null,
    uploaded_at   timestamptz not null default now(),
    unique (subject, subject_id, kind)        -- 同一种文件只保留最新一份
);
create index verification_documents_company on public.verification_documents (company_id);
alter table public.verification_documents enable row level security;
revoke insert, update, delete on public.verification_documents from anon, authenticated;
revoke all on public.verification_documents from anon;

-- 用户所属企业的老板（审核本企业管理者 / 司机的 KYC）
create or replace function public.is_owner_of_user(p_user uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.profiles p
                    where p.id = p_user and p.id <> auth.uid() and p.company_id is not null
                      and public.is_company_owner(p.company_id));
$$;

create or replace function public.can_read_verification(p_subject text, p_subject_id uuid, p_company uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select public.is_admin()
        or (p_subject = 'kyc' and (p_subject_id = auth.uid() or public.is_owner_of_user(p_subject_id)))
        or (p_subject in ('company', 'vehicle') and public.is_company_owner(p_company));
$$;

create policy verification_documents_select on public.verification_documents for select to authenticated
    using (public.can_read_verification(subject, subject_id, company_id));

-- 存储桶路径：kyc/<用户id>/… 、company/<公司id>/… 、vehicle/<公司id>/<车辆id>/…
create or replace function public.verification_path_allowed(p_name text, p_write boolean) returns boolean
language sql stable security definer set search_path = public as $$
    select case when coalesce((string_to_array(p_name, '/'))[2], '') !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then false
           else case (string_to_array(p_name, '/'))[1]
             when 'kyc' then
                 (string_to_array(p_name, '/'))[2] = auth.uid()::text
                 or (not p_write and (public.is_admin()
                     or public.is_owner_of_user(nullif((string_to_array(p_name, '/'))[2], '')::uuid)))
             when 'company' then
                 public.is_company_owner(nullif((string_to_array(p_name, '/'))[2], '')::uuid)
                 or (not p_write and public.is_admin())
             when 'vehicle' then
                 public.is_company_owner(nullif((string_to_array(p_name, '/'))[2], '')::uuid)
                 or (not p_write and public.is_admin())
             else false
           end end;
$$;

create policy verification_objects_insert on storage.objects for insert to authenticated
    with check (bucket_id = 'verification' and public.verification_path_allowed(name, true));
create policy verification_objects_select on storage.objects for select to authenticated
    using (bucket_id = 'verification' and public.verification_path_allowed(name, false));

-- 上传文件后登记（检查路径权限与文件确实已上传）
create or replace function public.register_verification_document(
    p_subject text, p_subject_id uuid, p_kind text, p_path text, p_mime text default null, p_size int default null
) returns public.verification_documents
language plpgsql security definer set search_path = public as $$
declare
    v_company uuid;
    result public.verification_documents;
begin
    if p_subject = 'kyc' then
        if p_subject_id is distinct from auth.uid() or p_kind not in ('id_front', 'id_back', 'passport_front') then
            raise exception '只能上传本人的证件' using errcode = '42501';
        end if;
        if p_path not like 'kyc/' || auth.uid()::text || '/%' then
            raise exception '文件路径不正确' using errcode = '22023';
        end if;
        v_company := public.my_company_id();
    elsif p_subject = 'company' then
        if not public.is_company_owner(p_subject_id) or p_kind <> 'k_bis_info' then
            raise exception '只有企业老板可以上传企业文件' using errcode = '42501';
        end if;
        if p_path not like 'company/' || p_subject_id::text || '/%' then
            raise exception '文件路径不正确' using errcode = '22023';
        end if;
        v_company := p_subject_id;
    elsif p_subject = 'vehicle' then
        select company_id into v_company from vehicles where id = p_subject_id;
        if v_company is null or not public.is_company_owner(v_company)
           or p_kind not in ('vehicle_card_front', 'vehicle_card_back', 'road_tax', 'insurance') then
            raise exception '只有企业老板可以上传车辆文件' using errcode = '42501';
        end if;
        if p_path not like 'vehicle/' || v_company::text || '/' || p_subject_id::text || '/%' then
            raise exception '文件路径不正确' using errcode = '22023';
        end if;
    else
        raise exception '文件类型不正确' using errcode = '22023';
    end if;
    if not exists (select 1 from storage.objects o where o.bucket_id = 'verification' and o.name = p_path) then
        raise exception '文件尚未上传成功，请重试' using errcode = 'P0002';
    end if;
    insert into verification_documents (subject, subject_id, company_id, kind, storage_path, mime_type, size_bytes)
    values (p_subject, p_subject_id, v_company, p_kind, p_path, p_mime, p_size)
    on conflict (subject, subject_id, kind) do update
        set storage_path = excluded.storage_path, mime_type = excluded.mime_type, size_bytes = excluded.size_bytes,
            uploaded_by = auth.uid(), uploaded_at = now(), company_id = excluded.company_id
    returning * into result;
    return result;
end $$;

create or replace function public.has_documents(p_subject text, p_subject_id uuid, p_kinds text[]) returns boolean
language sql stable security definer set search_path = public as $$
    select (select count(distinct kind) from public.verification_documents
             where subject = p_subject and subject_id = p_subject_id and kind = any (p_kinds)) = cardinality(p_kinds);
$$;

-- ---------------------------------------------------------------------
-- 3. 企业资料
-- ---------------------------------------------------------------------
alter table public.companies
    add column addr_unit                 text,
    add column addr_street               text,
    add column addr_garden               text,
    add column addr_city                 text,
    add column addr_state                text,
    add column addr_postcode             text,
    add column addr_country              text,
    add column business_start_date       date,
    add column registration_date         date,
    add column registration_expiry_date  date,
    add column website                   text,
    add column wechat                    text,
    add column profile_status            text not null default 'draft' check (profile_status in ('draft', 'verified', 'rejected')),
    add column profile_issues            text[] not null default '{}',
    add column profile_submitted_at      timestamptz,
    add column profile_reviewed_at       timestamptz,
    add column profile_review_note       text,
    add column verification_grace_until  timestamptz;

-- 已有企业：30 天内补齐认证，期间不冻结
update public.companies set verification_grace_until = now() + interval '30 days';

create or replace function public.company_profile_issues(c public.companies) returns text[]
language sql stable security definer set search_path = public as $$
    select array_remove(array[
        case when nullif(trim(c.name_zh), '') is null then 'name_zh_required' end,
        case when c.name_en is null or c.name_en !~ '^[A-Za-z0-9 ]+$' then 'name_en_format' end,
        case when c.business_reg_no is null or c.business_reg_no !~ '^[0-9]{12}$' then 'ssm_format' end,
        case when nullif(c.addr_street, '') is null or nullif(c.addr_city, '') is null
                  or nullif(c.addr_state, '') is null or nullif(c.addr_country, '') is null then 'address_required' end,
        case when not (public.valid_upper_address(c.addr_unit) and public.valid_upper_address(c.addr_street)
                       and public.valid_upper_address(c.addr_garden) and public.valid_upper_address(c.addr_city)
                       and public.valid_upper_address(c.addr_state) and public.valid_upper_address(c.addr_postcode)
                       and public.valid_upper_address(c.addr_country)) then 'address_format' end,
        case when c.business_start_date is null or c.business_start_date > current_date then 'business_start_date' end,
        case when c.registration_date is null or c.registration_date > current_date then 'registration_date' end,
        case when c.registration_expiry_date is null or c.registration_expiry_date < current_date
                  or c.registration_expiry_date < c.registration_date then 'registration_expired' end,
        case when not public.valid_email(c.contact_email) then 'email_format' end,
        case when c.contact_phone is null or regexp_replace(c.contact_phone, '[\s-]', '', 'g') !~ '^\+?[0-9]{6,15}$' then 'phone_format' end,
        case when c.website is not null and c.website !~* '^(https?://)?[a-z0-9.-]+\.[a-z]{2,}(/\S*)?$' then 'website_format' end,
        case when not public.has_documents('company', c.id, array['k_bis_info']) then 'doc_k_bis_info' end
    ], null);
$$;

-- 老板保存并提交企业资料：自动检测，通过即生效；被退回的入驻申请会重新进入待审核
create or replace function public.submit_company_profile(p jsonb) returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    v_company uuid := public.my_company_id();
    c public.companies;
    v_issues text[];
    up text;
begin
    if not public.is_company_owner(v_company) then
        raise exception '只有企业老板可以填写企业资料' using errcode = '42501';
    end if;
    update companies set
        name_zh = coalesce(nullif(trim(p ->> 'name_zh'), ''), name_zh),
        name_en = coalesce(nullif(regexp_replace(trim(coalesce(p ->> 'name_en', '')), '\s+', ' ', 'g'), ''), name_en),
        business_reg_no = nullif(regexp_replace(coalesce(p ->> 'ssm_no', ''), '\s', '', 'g'), ''),
        addr_unit = nullif(upper(trim(coalesce(p ->> 'addr_unit', ''))), ''),
        addr_street = nullif(upper(trim(coalesce(p ->> 'addr_street', ''))), ''),
        addr_garden = nullif(upper(trim(coalesce(p ->> 'addr_garden', ''))), ''),
        addr_city = nullif(upper(trim(coalesce(p ->> 'addr_city', ''))), ''),
        addr_state = nullif(upper(trim(coalesce(p ->> 'addr_state', ''))), ''),
        addr_postcode = nullif(upper(trim(coalesce(p ->> 'addr_postcode', ''))), ''),
        addr_country = nullif(upper(trim(coalesce(p ->> 'addr_country', ''))), ''),
        business_start_date = nullif(p ->> 'business_start_date', '')::date,
        registration_date = nullif(p ->> 'registration_date', '')::date,
        registration_expiry_date = nullif(p ->> 'registration_expiry_date', '')::date,
        contact_email = nullif(trim(coalesce(p ->> 'email', '')), ''),
        website = nullif(trim(coalesce(p ->> 'website', '')), ''),
        wechat = nullif(trim(coalesce(p ->> 'wechat', '')), ''),
        contact_phone = nullif(regexp_replace(coalesce(p ->> 'phone', ''), '[\s-]', '', 'g'), ''),
        profile_submitted_at = now()
     where id = v_company
    returning * into c;

    v_issues := public.company_profile_issues(c);
    select concat_ws(', ', c.addr_unit, c.addr_street, c.addr_garden, c.addr_postcode, c.addr_city, c.addr_state, c.addr_country)
      into up;
    update companies set
        profile_issues = v_issues,
        profile_status = case when cardinality(v_issues) = 0 then 'verified' else 'draft' end,
        address = case when cardinality(v_issues) = 0 then up else address end,
        status = case when cardinality(v_issues) = 0 and status = 'rejected' then 'pending' else status end,
        reject_reason = case when cardinality(v_issues) = 0 and status = 'rejected' then null else reject_reason end
     where id = v_company
    returning * into c;
    return c;
end $$;

-- ---------------------------------------------------------------------
-- 4. KYC
-- ---------------------------------------------------------------------
create table public.kyc_profiles (
    user_id          uuid primary key references public.profiles (id) on delete cascade,
    full_name        text,
    id_type          text check (id_type in ('mykad', 'passport')),
    id_number        text,
    gender           text check (gender in ('male', 'female')),
    birth_date       date,
    passport_expiry  date,
    addr_unit        text,
    addr_street      text,
    addr_garden      text,
    addr_city        text,
    addr_state       text,
    addr_postcode    text,
    email            text,
    phone            text,
    status           text not null default 'draft' check (status in ('draft', 'verified', 'rejected')),
    issues           text[] not null default '{}',
    submitted_at     timestamptz,
    verified_at      timestamptz,
    reviewed_by      uuid references public.profiles (id) on delete set null,
    reviewed_at      timestamptz,
    review_note      text,
    updated_at       timestamptz not null default now()
);
alter table public.kyc_profiles enable row level security;
revoke all on public.kyc_profiles from anon;
revoke insert, update, delete on public.kyc_profiles from authenticated;
create policy kyc_profiles_select on public.kyc_profiles for select to authenticated
    using (user_id = auth.uid() or public.is_admin() or public.is_owner_of_user(user_id));

-- 马来西亚身份证号 YYMMDD-PB-###G：前 6 位为出生日期，末位单数为男、双数为女
create or replace function public.mykad_birth_date(p text) returns date
language plpgsql immutable as $$
declare
    yy int; full_year int;
begin
    if p !~ '^[0-9]{12}$' then return null; end if;
    yy := substr(p, 1, 2)::int;
    full_year := case when yy > (extract(year from current_date)::int % 100) then 1900 + yy else 2000 + yy end;
    return make_date(full_year, substr(p, 3, 2)::int, substr(p, 5, 2)::int);
exception when others then
    return null;
end $$;

create or replace function public.kyc_issues(k public.kyc_profiles) returns text[]
language sql stable security definer set search_path = public as $$
    select array_remove(array[
        case when k.full_name is null or k.full_name !~ '^[A-Z][A-Z ]{1,99}$' then 'name_format' end,
        case when k.id_number is null or k.id_number !~ '^[A-Z0-9]{6,20}$' then 'id_format' end,
        case when k.id_type = 'mykad' and public.mykad_birth_date(k.id_number) is null then 'mykad_format' end,
        case when k.id_type = 'mykad' and public.mykad_birth_date(k.id_number) is distinct from k.birth_date then 'mykad_birth_mismatch' end,
        case when k.id_type = 'mykad' and k.gender is distinct from
                  case when k.id_number ~ '[13579]$' then 'male' else 'female' end then 'mykad_gender_mismatch' end,
        case when k.gender is null then 'gender_required' end,
        case when k.birth_date is null or k.birth_date > current_date - interval '18 years'
                  or k.birth_date < current_date - interval '100 years' then 'birth_date' end,
        case when k.id_type = 'passport' and (k.passport_expiry is null or k.passport_expiry < current_date) then 'passport_expired' end,
        case when nullif(k.addr_street, '') is null or nullif(k.addr_city, '') is null
                  or nullif(k.addr_state, '') is null then 'address_required' end,
        case when k.addr_postcode is null or k.addr_postcode !~ '^[0-9A-Za-z -]{4,10}$' then 'postcode_format' end,
        case when not public.valid_email(k.email) then 'email_format' end,
        case when not public.allowed_mobile(k.phone) then 'phone_format' end,
        case when k.id_type = 'mykad' and not public.has_documents('kyc', k.user_id, array['id_front', 'id_back']) then 'doc_id' end,
        case when k.id_type = 'passport' and not public.has_documents('kyc', k.user_id, array['passport_front']) then 'doc_passport' end
    ], null);
$$;

create or replace function public.submit_kyc(p jsonb) returns public.kyc_profiles
language plpgsql security definer set search_path = public as $$
declare
    k public.kyc_profiles;
    v_id text := upper(regexp_replace(coalesce(p ->> 'id_number', ''), '[^A-Za-z0-9]', '', 'g'));
    v_issues text[];
begin
    if auth.uid() is null or not exists (select 1 from profiles where id = auth.uid() and role in ('admin', 'driver')
                                          and (role = 'driver' or company_id is not null)) then
        raise exception '只有企业老板、管理者和司机需要 KYC' using errcode = '42501';
    end if;
    insert into kyc_profiles (user_id) values (auth.uid()) on conflict (user_id) do nothing;
    update kyc_profiles set
        full_name = nullif(upper(regexp_replace(trim(coalesce(p ->> 'full_name', '')), '\s+', ' ', 'g')), ''),
        id_number = nullif(v_id, ''),
        id_type = case when v_id = '' then null when v_id ~ '[A-Z]' then 'passport' else 'mykad' end,
        gender = nullif(p ->> 'gender', ''),
        birth_date = nullif(p ->> 'birth_date', '')::date,
        passport_expiry = case when v_id ~ '[A-Z]' then nullif(p ->> 'passport_expiry', '')::date end,
        addr_unit = nullif(trim(coalesce(p ->> 'addr_unit', '')), ''),
        addr_street = nullif(trim(coalesce(p ->> 'addr_street', '')), ''),
        addr_garden = nullif(trim(coalesce(p ->> 'addr_garden', '')), ''),
        addr_city = nullif(trim(coalesce(p ->> 'addr_city', '')), ''),
        addr_state = nullif(trim(coalesce(p ->> 'addr_state', '')), ''),
        addr_postcode = nullif(trim(coalesce(p ->> 'addr_postcode', '')), ''),
        email = nullif(trim(coalesce(p ->> 'email', '')), ''),
        phone = nullif(regexp_replace(coalesce(p ->> 'phone', ''), '[\s-]', '', 'g'), ''),
        submitted_at = now(), updated_at = now()
     where user_id = auth.uid()
    returning * into k;
    v_issues := public.kyc_issues(k);
    update kyc_profiles set
        issues = v_issues,
        status = case when cardinality(v_issues) = 0 then 'verified' else 'draft' end,
        verified_at = case when cardinality(v_issues) = 0 then now() else verified_at end
     where user_id = auth.uid()
    returning * into k;
    return k;
end $$;

-- KYC 有效：已通过且护照未过期
create or replace function public.kyc_valid(p_user uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.kyc_profiles k
                    where k.user_id = p_user and k.status = 'verified'
                      and (k.id_type <> 'passport' or k.passport_expiry >= current_date));
$$;

-- 人工复审：平台可复审所有人；企业老板可复审本企业管理者、司机
create or replace function public.review_kyc(p_user uuid, p_approve boolean, p_note text default null)
returns public.kyc_profiles
language plpgsql security definer set search_path = public as $$
declare
    k public.kyc_profiles;
begin
    if not (public.is_admin() or public.is_owner_of_user(p_user)) then
        raise exception '无权复审该账号' using errcode = '42501';
    end if;
    if not p_approve and nullif(trim(p_note), '') is null then
        raise exception '退回需填写原因' using errcode = '22023';
    end if;
    select * into k from kyc_profiles where user_id = p_user;
    if not found then
        raise exception '该账号尚未提交 KYC' using errcode = 'P0002';
    end if;
    update kyc_profiles set
        status = case when not p_approve then 'rejected'
                      when cardinality(public.kyc_issues(k)) = 0 then 'verified' else 'draft' end,
        review_note = case when p_approve then null else trim(p_note) end,
        reviewed_by = auth.uid(), reviewed_at = now()
     where user_id = p_user
    returning * into k;
    return k;
end $$;

-- 老板查看本企业成员的 KYC 状态（复审用）
-- 老板：本企业其他成员；平台管理员：传入企业 id 查看该企业所有成员（含老板）。
create or replace function public.company_member_kyc(p_company_id uuid default null)
returns table (user_id uuid, full_name text, role public.user_role, company_role text,
               status text, id_type text, passport_expiry date, submitted_at timestamptz,
               reviewed_at timestamptz, review_note text, valid boolean)
language sql stable security definer set search_path = public as $$
    select p.id, p.full_name, p.role, p.company_role, coalesce(k.status, 'none'), k.id_type, k.passport_expiry,
           k.submitted_at, k.reviewed_at, k.review_note, public.kyc_valid(p.id)
      from public.profiles p left join public.kyc_profiles k on k.user_id = p.id
     where p.role in ('admin', 'driver')
       and case when public.is_admin()
                then p.company_id = p_company_id
                else p_company_id is null and p.company_id = public.my_company_id()
                     and public.is_company_owner(p.company_id) and p.id <> auth.uid()
           end
     order by public.kyc_valid(p.id), p.full_name;
$$;

-- ---------------------------------------------------------------------
-- 5. 车辆认证
-- ---------------------------------------------------------------------
alter table public.vehicles
    add column vehicle_card_no      text,
    add column body_type            text,
    add column fuel_type            text check (fuel_type in ('PETROL', 'DIESEL')),
    add column verification_status  text not null default 'draft' check (verification_status in ('draft', 'verified', 'rejected')),
    add column verification_issues  text[] not null default '{}',
    add column verified_at          timestamptz,
    add column reviewed_at          timestamptz,
    add column review_note          text;

create or replace function public.vehicle_issues(v public.vehicles) returns text[]
language sql stable security definer set search_path = public as $$
    select array_remove(array[
        case when v.plate_number !~ '^[A-Z0-9 ]{2,12}$' then 'plate_format' end,
        case when v.vehicle_card_no is null or v.vehicle_card_no !~ '^[A-Z0-9-]{4,30}$' then 'card_format' end,
        case when nullif(trim(v.brand), '') is null or nullif(trim(v.model), '') is null
                  or nullif(trim(v.body_type), '') is null then 'vehicle_required' end,
        case when v.fuel_type is null then 'fuel_required' end,
        case when v.road_tax_expiry is null or v.road_tax_expiry < current_date then 'road_tax_expired' end,
        case when v.insurance_expiry is null or v.insurance_expiry < current_date then 'insurance_expired' end,
        case when not public.has_documents('vehicle', v.id, array['vehicle_card_front', 'vehicle_card_back']) then 'doc_vehicle_card' end,
        case when not public.has_documents('vehicle', v.id, array['road_tax']) then 'doc_road_tax' end,
        case when not public.has_documents('vehicle', v.id, array['insurance']) then 'doc_insurance' end
    ], null);
$$;

-- 老板新建（p_vehicle_id 为空）或更新车辆认证资料；文件上传需要车辆 id，所以新车先保存再上传
create or replace function public.submit_vehicle_verification(p_vehicle_id uuid, p jsonb) returns public.vehicles
language plpgsql security definer set search_path = public as $$
declare
    v_company uuid := public.my_company_id();
    v public.vehicles;
    v_issues text[];
    v_plate text := upper(regexp_replace(trim(coalesce(p ->> 'plate_number', '')), '\s+', ' ', 'g'));
begin
    if not public.is_company_owner(v_company) then
        raise exception '只有企业老板可以认证车辆' using errcode = '42501';
    end if;
    perform public.begin_system_op();
    if v_plate = '' then
        raise exception '请填写车牌号' using errcode = '22023';
    end if;
    if p_vehicle_id is null then
        insert into vehicles (company_id, plate_number, brand, model, vehicle_class)
        values (v_company, v_plate, coalesce(nullif(trim(p ->> 'brand'), ''), '-'), coalesce(nullif(trim(p ->> 'model'), ''), '-'),
                coalesce(nullif(p ->> 'vehicle_class', ''), 'comfort')::public.vehicle_class)
        returning id into p_vehicle_id;
    elsif not exists (select 1 from vehicles where id = p_vehicle_id and company_id = v_company) then
        raise exception '车辆不存在' using errcode = 'P0002';
    end if;
    update vehicles set
        plate_number = v_plate,
        vehicle_card_no = nullif(upper(regexp_replace(coalesce(p ->> 'vehicle_card_no', ''), '\s', '', 'g')), ''),
        brand = coalesce(nullif(upper(trim(coalesce(p ->> 'brand', ''))), ''), brand),
        model = coalesce(nullif(upper(trim(coalesce(p ->> 'model', ''))), ''), model),
        body_type = nullif(upper(trim(coalesce(p ->> 'body_type', ''))), ''),
        fuel_type = nullif(upper(p ->> 'fuel_type'), ''),
        road_tax_expiry = nullif(p ->> 'road_tax_expiry', '')::date,
        insurance_expiry = nullif(p ->> 'insurance_expiry', '')::date
     where id = p_vehicle_id
    returning * into v;
    v_issues := public.vehicle_issues(v);
    update vehicles set
        verification_issues = v_issues,
        verification_status = case when cardinality(v_issues) = 0 then 'verified' else 'draft' end,
        verified_at = case when cardinality(v_issues) = 0 then now() else verified_at end
     where id = p_vehicle_id
    returning * into v;
    return v;
end $$;

-- 在“车辆”页面直接改了车牌、证件信息或到期日的已认证车辆，需要重新认证
create or replace function public.guard_vehicle_verification() returns trigger
language plpgsql as $$
begin
    if public.in_system_op() then
        return new;
    end if;
    -- 认证状态只能由认证 / 复审函数修改
    new.verification_status := old.verification_status;
    new.verification_issues := old.verification_issues;
    new.verified_at := old.verified_at;
    if old.verification_status = 'verified'
       and (new.plate_number, new.vehicle_card_no, new.brand, new.model, new.body_type, new.fuel_type,
            new.road_tax_expiry, new.insurance_expiry)
           is distinct from
           (old.plate_number, old.vehicle_card_no, old.brand, old.model, old.body_type, old.fuel_type,
            old.road_tax_expiry, old.insurance_expiry) then
        new.verification_status := 'draft';
        new.verification_issues := array['changed'];
    end if;
    return new;
end $$;
create trigger vehicles_guard_verification before update on public.vehicles
    for each row execute function public.guard_vehicle_verification();

create or replace function public.vehicle_valid(p_vehicle uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.vehicles v
                    where v.id = p_vehicle and v.verification_status = 'verified'
                      and v.road_tax_expiry >= current_date and v.insurance_expiry >= current_date);
$$;

-- ---------------------------------------------------------------------
-- 6. 平台复审：企业资料、车辆
-- ---------------------------------------------------------------------
create or replace function public.review_company_profile(p_company_id uuid, p_approve boolean, p_note text default null)
returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    c public.companies;
begin
    if not public.is_admin() then
        raise exception '仅平台管理员可操作' using errcode = '42501';
    end if;
    if not p_approve and nullif(trim(p_note), '') is null then
        raise exception '退回需填写原因' using errcode = '22023';
    end if;
    select * into c from companies where id = p_company_id;
    if not found then raise exception '企业不存在' using errcode = 'P0002'; end if;
    update companies set
        profile_status = case when not p_approve then 'rejected'
                              when cardinality(public.company_profile_issues(c)) = 0 then 'verified' else 'draft' end,
        profile_review_note = case when p_approve then null else trim(p_note) end,
        profile_reviewed_at = now()
     where id = p_company_id
    returning * into c;
    return c;
end $$;

create or replace function public.review_vehicle(p_vehicle_id uuid, p_approve boolean, p_note text default null)
returns public.vehicles
language plpgsql security definer set search_path = public as $$
declare
    v public.vehicles;
begin
    if not public.is_admin() then
        raise exception '仅平台管理员可操作' using errcode = '42501';
    end if;
    if not p_approve and nullif(trim(p_note), '') is null then
        raise exception '退回需填写原因' using errcode = '22023';
    end if;
    select * into v from vehicles where id = p_vehicle_id;
    if not found then raise exception '车辆不存在' using errcode = 'P0002'; end if;
    perform public.begin_system_op();
    update vehicles set
        verification_status = case when not p_approve then 'rejected'
                                   when cardinality(public.vehicle_issues(v)) = 0 then 'verified' else 'draft' end,
        review_note = case when p_approve then null else trim(p_note) end,
        reviewed_at = now()
     where id = p_vehicle_id
    returning * into v;
    return v;
end $$;

-- ---------------------------------------------------------------------
-- 7. 冻结规则
-- ---------------------------------------------------------------------
create or replace function public.in_verification_grace(p_company uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.companies where id = p_company and verification_grace_until > now());
$$;

-- 企业认证有效：企业资料通过、公司注册未到期、老板 KYC 有效
create or replace function public.company_verification_ok(p_company uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select public.in_verification_grace(p_company) or exists (
        select 1 from public.companies c
         where c.id = p_company and c.profile_status = 'verified'
           and c.registration_expiry_date >= current_date
           and exists (select 1 from public.profiles o
                        where o.company_id = c.id and o.role = 'admin' and o.company_role = 'owner'
                          and public.kyc_valid(o.id)));
$$;

create or replace function public.company_service_active(p_company uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select exists (select 1 from public.companies c
                    where c.id = p_company and c.status = 'active' and not c.suspended
                      and now() < c.subscription_ends_at + make_interval(days => c.grace_days))
       and public.company_verification_ok(p_company);
$$;

-- 当前账号是否被冻结（管理者 / 司机 KYC 无效）；平台、老板、乘客不在此列
create or replace function public.actor_frozen() returns boolean
language sql stable security definer set search_path = public as $$
    select coalesce((
        select ((p.role = 'admin' and p.company_role = 'manager') or (p.role = 'driver' and p.company_id is not null))
               and not public.kyc_valid(p.id) and not public.in_verification_grace(p.company_id)
          from public.profiles p where p.id = auth.uid()), false);
$$;

create or replace function public.guard_frozen_actor() returns trigger
language plpgsql as $$
begin
    if auth.uid() is not null and public.actor_frozen() then
        raise exception 'KYC 未通过或已过期，账号暂时冻结，请在设置中完成 KYC 认证' using errcode = '42501';
    end if;
    return case when tg_op = 'DELETE' then old else new end;
end $$;

create trigger orders_guard_frozen before insert or update or delete on public.orders
    for each row execute function public.guard_frozen_actor();
create trigger drivers_guard_frozen before insert or update or delete on public.drivers
    for each row execute function public.guard_frozen_actor();
create trigger vehicles_guard_frozen before insert or update or delete on public.vehicles
    for each row execute function public.guard_frozen_actor();
create trigger vehicle_maintenance_guard_frozen before insert or update or delete on public.vehicle_maintenance
    for each row execute function public.guard_frozen_actor();
create trigger fare_rules_guard_frozen before insert or update or delete on public.fare_rules
    for each row execute function public.guard_frozen_actor();
create trigger company_documents_guard_frozen before insert or update or delete on public.company_documents
    for each row execute function public.guard_frozen_actor();

-- 派车：司机 KYC 有效、车辆认证有效且路税 / 保险未过期（宽限期内不检查）
create or replace function public.assign_booking(p_order_id uuid, p_driver_id uuid, p_vehicle_id uuid)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    o public.orders;
    result public.orders;
begin
    select * into o from orders where id = p_order_id;
    if not found or not public.can_manage_company(o.company_id) then
        raise exception '订单不存在或无权操作' using errcode = '42501';
    end if;
    if not public.company_service_active(o.company_id) then
        raise exception '所属公司未开通、已暂停服务或认证已失效' using errcode = '42501';
    end if;
    if o.status not in ('pending', 'assigned') then
        raise exception '行程已开始或已结束，不能改派' using errcode = 'P0001';
    end if;
    if not exists (select 1 from drivers d join profiles p on p.id = d.id
                    where d.id = p_driver_id and p.company_id = o.company_id and p.role = 'driver'
                      and d.verification_status = 'approved' and d.employment_status = 'active') then
        raise exception '司机不可用（需本公司、已审核、在职）' using errcode = 'P0001';
    end if;
    if not exists (select 1 from vehicles where id = p_vehicle_id and company_id = o.company_id and fleet_status = 'active') then
        raise exception '车辆不可用（需本公司、可用状态）' using errcode = 'P0001';
    end if;
    if not public.in_verification_grace(o.company_id) then
        if not public.kyc_valid(p_driver_id) then
            raise exception '司机 KYC 未通过或已过期，不能派车' using errcode = 'P0001';
        end if;
        if not public.vehicle_valid(p_vehicle_id) then
            raise exception '车辆未认证或路税 / 保险已过期，不能派车' using errcode = 'P0001';
        end if;
    end if;
    update orders
       set status = 'assigned', driver_id = p_driver_id, vehicle_id = p_vehicle_id, assigned_at = now()
     where id = o.id
    returning * into result;
    return result;
end $$;

-- 入驻审核通过前：企业资料、老板 KYC 必须已通过
create or replace function public.review_company_application(
    p_company_id uuid, p_approve boolean, p_reason text default null, p_trial_days int default 14
) returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    result public.companies;
begin
    if not public.is_admin() then
        raise exception '仅平台管理员可操作' using errcode = '42501';
    end if;
    if p_approve and (p_trial_days is null or p_trial_days < 0 or p_trial_days > 90) then
        raise exception '试用天数不正确' using errcode = '22023';
    end if;
    if not p_approve and nullif(trim(p_reason), '') is null then
        raise exception '退回申请需填写原因' using errcode = '22023';
    end if;
    if p_approve and not exists (
        select 1 from companies c where c.id = p_company_id and c.profile_status = 'verified'
           and exists (select 1 from profiles o where o.company_id = c.id and o.company_role = 'owner' and public.kyc_valid(o.id))) then
        raise exception '企业资料或老板 KYC 尚未通过，不能开通' using errcode = 'P0001';
    end if;
    update companies
       set status = case when p_approve then 'active' else 'rejected' end,
           plan = case when p_approve then 'trial' else plan end,
           subscription_ends_at = case when p_approve then now() + make_interval(days => p_trial_days) else subscription_ends_at end,
           reject_reason = case when p_approve then null else trim(p_reason) end,
           reviewed_at = now()
     where id = p_company_id and status = 'pending'
    returning * into result;
    if not found then
        raise exception '该申请不存在或已处理' using errcode = 'P0002';
    end if;
    return result;
end $$;

-- 当前账号的认证概况（设置页提示、冻结横幅）
create or replace function public.my_verification_status()
returns table (kyc_status text, kyc_valid boolean, passport_expiry date, frozen boolean,
               company_profile_status text, company_verification_ok boolean,
               registration_expiry_date date, grace_until timestamptz)
language sql stable security definer set search_path = public as $$
    select coalesce(k.status, 'none'), public.kyc_valid(p.id), k.passport_expiry, public.actor_frozen(),
           c.profile_status, case when c.id is null then null else public.company_verification_ok(c.id) end,
           c.registration_expiry_date, c.verification_grace_until
      from public.profiles p
      left join public.kyc_profiles k on k.user_id = p.id
      left join public.companies c on c.id = p.company_id
     where p.id = auth.uid();
$$;

-- ---------------------------------------------------------------------
-- 8. 证件识别用量（Edge Function ocr-document 调用前扣减，控制 Google 费用）
-- ---------------------------------------------------------------------
create table public.ocr_usage (
    user_id  uuid not null references public.profiles (id) on delete cascade,
    day      date not null default current_date,
    count    int not null default 0,
    primary key (user_id, day)
);
alter table public.ocr_usage enable row level security;
revoke all on public.ocr_usage from anon, authenticated;

create or replace function public.consume_ocr_quota() returns boolean
language plpgsql security definer set search_path = public as $$
declare
    n int;
begin
    if auth.uid() is null then return false; end if;
    insert into ocr_usage (user_id, count) values (auth.uid(), 1)
    on conflict (user_id, day) do update set count = ocr_usage.count + 1
    returning count into n;
    return n <= 30;     -- 每人每天最多 30 次
end $$;

-- ---------------------------------------------------------------------
-- 9. 权限
-- ---------------------------------------------------------------------
do $$
declare f text;
begin
    foreach f in array array[
        'register_verification_document(text, uuid, text, text, text, int)',
        'submit_company_profile(jsonb)', 'submit_kyc(jsonb)', 'review_kyc(uuid, boolean, text)',
        'company_member_kyc(uuid)', 'submit_vehicle_verification(uuid, jsonb)',
        'review_company_profile(uuid, boolean, text)', 'review_vehicle(uuid, boolean, text)',
        'my_verification_status()', 'consume_ocr_quota()', 'kyc_valid(uuid)', 'vehicle_valid(uuid)',
        'company_verification_ok(uuid)', 'actor_frozen()']
    loop
        execute format('revoke execute on function public.%s from public, anon', f);
        execute format('grant execute on function public.%s to authenticated', f);
    end loop;
    foreach f in array array['company_profile_issues(public.companies)', 'kyc_issues(public.kyc_profiles)',
                             'vehicle_issues(public.vehicles)', 'has_documents(text, uuid, text[])',
                             'verification_path_allowed(text, boolean)', 'can_read_verification(text, uuid, uuid)',
                             'is_owner_of_user(uuid)', 'in_verification_grace(uuid)']
    loop
        execute format('revoke execute on function public.%s from public, anon', f);
    end loop;
end $$;
grant execute on function public.verification_path_allowed(text, boolean) to authenticated;
grant execute on function public.can_read_verification(text, uuid, uuid) to authenticated;
grant execute on function public.is_owner_of_user(uuid) to authenticated;
grant execute on function public.in_verification_grace(uuid) to authenticated;
