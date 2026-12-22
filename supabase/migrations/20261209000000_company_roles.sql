-- =====================================================================
-- 企业后台角色：老板（owner）与管理者（manager）
--
-- * 后台端账号仍是 profiles.role = 'admin' 且 company_id 不为空；新增 company_role 区分：
--     owner   = 企业老板：全部权限（含订阅、员工管理）。自助入驻注册的申请人即老板。
--     manager = 管理者：除“订阅（取消 / 恢复）”和“员工（邀请、移除管理者）”外的全部后台功能。
-- * 管理者只能凭老板生成的邀请码注册加入（一次性，7 天有效）；司机端仍用企业的 join_code。
-- * 平台管理员（role = 'admin' 且 company_id 为空）的 company_role 恒为空。
-- * 角色只能由数据库函数修改（guard_profile_update），客户端不能自行提升。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. profiles.company_role
-- ---------------------------------------------------------------------
alter table public.profiles add column company_role text
    check (company_role in ('owner', 'manager'));

-- 已有的企业管理员都是自助入驻（或平台建的）负责人：设为老板
update public.profiles set company_role = 'owner'
 where role = 'admin' and company_id is not null;

-- 规范化：只有企业后台账号才有 company_role；漏填时按权限更小的管理者处理
create or replace function public.normalize_company_role() returns trigger
language plpgsql as $$
begin
    if new.role = 'admin' and new.company_id is not null then
        new.company_role := coalesce(new.company_role, 'manager');
    else
        new.company_role := null;
    end if;
    return new;
end $$;
create trigger profiles_company_role before insert or update on public.profiles
    for each row execute function public.normalize_company_role();

-- 客户端不能改自己的角色、公司或企业角色
create or replace function public.guard_profile_update() returns trigger
language plpgsql as $$
begin
    if auth.uid() is not null and not public.in_system_op() and not public.is_admin()
       and (new.role is distinct from old.role or new.company_id is distinct from old.company_id
            or new.company_role is distinct from old.company_role) then
        raise exception '无权修改账号角色或所属公司' using errcode = '42501';
    end if;
    return new;
end $$;

create or replace function public.is_company_owner(p_company uuid) returns boolean
language sql stable security definer set search_path = public as $$
    select p_company is not null and exists (
        select 1 from public.profiles
         where id = auth.uid() and role = 'admin' and company_id = p_company and company_role = 'owner');
$$;

-- ---------------------------------------------------------------------
-- 2. 订阅：只有老板能取消 / 恢复
-- ---------------------------------------------------------------------
create or replace function public.set_subscription_cancellation(p_cancel boolean) returns public.companies
language plpgsql security definer set search_path = public as $$
declare
    result public.companies;
begin
    update companies
       set cancel_at_period_end = coalesce(p_cancel, false),
           cancel_requested_at = case when coalesce(p_cancel, false) then now() end
     where id = public.my_company_id() and public.is_company_owner(id) and status = 'active'
    returning * into result;
    if not found then
        raise exception '仅已开通企业的老板可操作' using errcode = '42501';
    end if;
    return result;
end $$;

-- ---------------------------------------------------------------------
-- 3. 管理者邀请码（只经 RPC 访问，表本身对客户端不可见）
-- ---------------------------------------------------------------------
create table public.company_invites (
    code        text primary key,
    company_id  uuid not null references public.companies (id) on delete cascade,
    created_by  uuid references public.profiles (id) on delete set null,
    created_at  timestamptz not null default now(),
    expires_at  timestamptz not null default now() + interval '7 days',
    used_by     uuid references public.profiles (id) on delete set null,
    used_at     timestamptz
);
create index company_invites_company on public.company_invites (company_id);
alter table public.company_invites enable row level security;
revoke all on public.company_invites from public, anon, authenticated;

-- 老板生成一个管理者邀请码（一次性、7 天有效；每家公司同时最多 20 个未使用的）
create or replace function public.create_manager_invite()
returns table (code text, created_at timestamptz, expires_at timestamptz)
language plpgsql security definer set search_path = public as $$
declare
    v_company uuid := public.my_company_id();
    v_code text;
begin
    if not public.is_company_owner(v_company) then
        raise exception '只有企业老板可以邀请管理者' using errcode = '42501';
    end if;
    delete from company_invites i where i.company_id = v_company and i.used_at is null and i.expires_at <= now();
    if (select count(*) from company_invites i where i.company_id = v_company and i.used_at is null) >= 20 then
        raise exception '未使用的邀请码过多，请先撤销不用的邀请码' using errcode = '22023';
    end if;
    loop
        v_code := 'M' || upper(substr(md5(gen_random_uuid()::text), 1, 9));
        exit when not exists (select 1 from company_invites i where i.code = v_code);
    end loop;
    insert into company_invites (code, company_id, created_by) values (v_code, v_company, auth.uid());
    return query select i.code, i.created_at, i.expires_at from company_invites i where i.code = v_code;
end $$;

-- 老板查看尚未使用、未过期的邀请码
create or replace function public.manager_invites()
returns table (code text, created_at timestamptz, expires_at timestamptz)
language sql stable security definer set search_path = public as $$
    select i.code, i.created_at, i.expires_at from public.company_invites i
     where public.is_company_owner(i.company_id) and i.company_id = public.my_company_id()
       and i.used_at is null and i.expires_at > now()
     order by i.created_at desc;
$$;

create or replace function public.revoke_manager_invite(p_code text) returns void
language plpgsql security definer set search_path = public as $$
begin
    if not public.is_company_owner(public.my_company_id()) then
        raise exception '只有企业老板可以撤销邀请码' using errcode = '42501';
    end if;
    delete from company_invites
     where code = upper(trim(p_code)) and company_id = public.my_company_id() and used_at is null;
end $$;

-- 老板查看本公司后台账号（老板与管理者）
create or replace function public.company_staff()
returns table (id uuid, full_name text, phone text, email text, company_role text, created_at timestamptz)
language sql stable security definer set search_path = public as $$
    select p.id, p.full_name, p.phone, u.email::text, p.company_role, p.created_at
      from public.profiles p left join auth.users u on u.id = p.id
     where p.role = 'admin' and p.company_id = public.my_company_id()
       and public.is_company_owner(public.my_company_id())
     order by (p.company_role = 'owner') desc, p.created_at;
$$;

-- 老板移除管理者：账号保留但不再属于该公司，失去后台权限
create or replace function public.remove_manager(p_user uuid) returns void
language plpgsql security definer set search_path = public as $$
declare
    v_company uuid := public.my_company_id();
begin
    if not public.is_company_owner(v_company) then
        raise exception '只有企业老板可以移除管理者' using errcode = '42501';
    end if;
    perform public.begin_system_op();
    update profiles set role = 'passenger', company_id = null, company_role = null
     where id = p_user and role = 'admin' and company_id = v_company and company_role = 'manager';
    if not found then
        raise exception '只能移除本公司的管理者' using errcode = '22023';
    end if;
end $$;

-- ---------------------------------------------------------------------
-- 4. 注册：metadata.role = 'manager' + invite_code → 成为该公司的管理者
-- ---------------------------------------------------------------------
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    meta jsonb := coalesce(new.raw_user_meta_data, '{}'::jsonb);
    requested public.user_role;
    v_company_role text;
    meta_phone text := nullif(trim(meta ->> 'phone'), '');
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
    if meta_phone is not null and meta_phone !~ '^\+[1-9][0-9]{6,14}$' then
        meta_phone := null;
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
    else  -- 运输公司入驻：申请人即老板
        v_name_zh := nullif(trim(meta ->> 'company_name_zh'), '');
        v_name_en := nullif(trim(meta ->> 'company_name_en'), '');
        if requested = 'admin' then
            if v_name_zh is null and v_name_en is null then
                raise exception '请填写公司名称' using errcode = '22023';
            end if;
            v_code := upper(trim(coalesce(meta ->> 'company_short', '')));
            if v_code !~ '^[A-Z0-9]{2,8}$' or exists (select 1 from companies where code = v_code) then
                v_code := generate_company_code();
            end if;
            insert into companies (code, name_zh, name_en, license_no, business_reg_no, contact_phone, contact_email,
                                   address, subscription_ends_at, status, plan)
            values (v_code, coalesce(v_name_zh, v_name_en), coalesce(v_name_en, v_name_zh),
                    nullif(trim(meta ->> 'company_license_no'), ''), nullif(trim(meta ->> 'company_reg_no'), ''),
                    coalesce(meta_phone, nullif(trim(meta ->> 'company_phone'), '')),
                    coalesce(nullif(trim(meta ->> 'company_email'), ''), new.email),
                    nullif(trim(meta ->> 'company_address'), ''), now(), 'pending', 'trial')
            returning id into v_company;
            v_company_role := 'owner';
        end if;
    end if;

    insert into public.profiles (id, role, full_name, phone, preferred_language, company_id, company_role)
    values (new.id, requested, meta ->> 'full_name', coalesce(new.phone, meta_phone),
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
-- 5. 权限
-- ---------------------------------------------------------------------
revoke execute on function public.is_company_owner(uuid) from public, anon;
revoke execute on function public.create_manager_invite() from public, anon;
revoke execute on function public.manager_invites() from public, anon;
revoke execute on function public.revoke_manager_invite(text) from public, anon;
revoke execute on function public.company_staff() from public, anon;
revoke execute on function public.remove_manager(uuid) from public, anon;
grant execute on function public.is_company_owner(uuid) to authenticated;
grant execute on function public.create_manager_invite() to authenticated;
grant execute on function public.manager_invites() to authenticated;
grant execute on function public.revoke_manager_invite(text) to authenticated;
grant execute on function public.company_staff() to authenticated;
grant execute on function public.remove_manager(uuid) to authenticated;
