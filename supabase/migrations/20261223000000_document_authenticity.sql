-- 证件真伪核对（KYC）：证件上传后由 Edge Function ocr-document 在服务器端识别文字并核对，
-- 结果只能由服务器（service_role）写入，App 改不了：
--   身份证正面：有卡面字样（KAD PENGENALAN / MyKad / IDENTITY CARD）且有出生日期有效的 12 位身份证号；
--   身份证背面：有出生日期有效的 12 位身份证号（背面不做一键填充，只核对）；
--   护照资料页：机读码（MRZ）校验位全部正确。
-- KYC 自动检测（kyc_issues）新增：证件未核对、证件无法确认为真、证件号码与填写的不一致。

alter table public.verification_documents
    add column if not exists ocr_checked_at timestamptz,
    add column if not exists ocr_genuine    boolean,
    add column if not exists ocr_number     text;

comment on column public.verification_documents.ocr_genuine is '服务器识别核对：是否像真实证件（只由 ocr-document 写入）';
comment on column public.verification_documents.ocr_number is '服务器从证件上读到的身份证号 / 护照号';

-- 换了文件就要重新核对
create or replace function public.verification_documents_reset_check() returns trigger
language plpgsql set search_path = public as $$
begin
    if new.storage_path is distinct from old.storage_path then
        new.ocr_checked_at := null; new.ocr_genuine := null; new.ocr_number := null;
    end if;
    return new;
end $$;
drop trigger if exists verification_documents_reset_check on public.verification_documents;
create trigger verification_documents_reset_check before update on public.verification_documents
    for each row execute function public.verification_documents_reset_check();

-- 只给服务器（Edge Function 内的 service_role）调用
create or replace function public.record_document_check(p_path text, p_genuine boolean, p_number text)
returns void language sql security definer set search_path = public as $$
    update verification_documents
       set ocr_checked_at = now(), ocr_genuine = p_genuine,
           ocr_number = nullif(upper(regexp_replace(coalesce(p_number, ''), '[^A-Za-z0-9]', '', 'g')), '')
     where storage_path = p_path;
$$;
revoke all on function public.record_document_check(text, boolean, text) from public, anon, authenticated;
grant execute on function public.record_document_check(text, boolean, text) to service_role;

-- 某几种证件的核对结果：'unchecked' / 'not_genuine' / 'mismatch' / null（都通过）
create or replace function public.kyc_document_problem(p_user uuid, p_kinds text[], p_number text) returns text
language sql stable security definer set search_path = public as $$
    select case
        when bool_or(d.ocr_checked_at is null) then 'unchecked'
        when bool_or(not coalesce(d.ocr_genuine, false)) then 'not_genuine'
        when bool_or(d.ocr_number is not null and d.ocr_number is distinct from p_number) then 'mismatch'
    end
      from verification_documents d
     where d.subject = 'kyc' and d.subject_id = p_user and d.kind = any (p_kinds);
$$;
revoke all on function public.kyc_document_problem(uuid, text[], text) from public, anon;

create or replace function public.kyc_issues(k public.kyc_profiles) returns text[]
language sql stable security definer set search_path = public as $$
    with docs as (
        select public.kyc_document_problem(k.user_id,
                   case when k.id_type = 'passport' then array['passport_front'] else array['id_front', 'id_back'] end,
                   k.id_number) as problem
    )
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
        case when k.id_type = 'passport' and not public.has_documents('kyc', k.user_id, array['passport_front']) then 'doc_passport' end,
        case when k.id_type is not null then (select case problem
            when 'unchecked' then 'doc_unchecked'
            when 'not_genuine' then 'doc_not_genuine'
            when 'mismatch' then 'doc_number_mismatch' end from docs) end
    ], null);
$$;
