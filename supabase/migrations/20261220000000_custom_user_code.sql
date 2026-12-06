-- =====================================================================
-- 自定义用户号（ID）
--
-- 默认 ID 由后端生成（8 位，new_user_code()）；用户可在「我」页改成自定义 ID：
--   * 6–20 位，字母开头，只含大写字母 / 数字 / 下划线（输入自动转大写）；
--     字母开头避免与手机号混淆（find_chat_user 先按用户号、再按手机号查找）；
--   * 全平台唯一；不能包含平台 / 官方 / 客服等字样（防止冒充官方）；
--   * 每 30 天只能改一次（user_code_changed_at）；改名后旧 ID 立即释放。
-- 只能通过 set_user_code() 修改，直接 update 仍被触发器拒绝。
-- PDPA：user_code_changed_at 属于账号资料，导出（export_my_data 的 profile）自动包含，注销时随账号处理。
-- =====================================================================

alter table public.profiles add column user_code_changed_at timestamptz;

create or replace function public.profile_user_code() returns trigger
language plpgsql set search_path = public as $$
begin
    if tg_op = 'INSERT' then
        new.user_code := coalesce(new.user_code, public.new_user_code());
    elsif new.user_code is distinct from old.user_code
          and coalesce(current_setting('transitpulse.user_code_change', true), '') <> 'on' then
        raise exception '用户号不能修改' using errcode = '42501';
    end if;
    return new;
end $$;

create or replace function public.set_user_code(p_code text) returns text
language plpgsql security definer set search_path = public as $$
declare
    v_me uuid := auth.uid();
    v_code text := upper(regexp_replace(coalesce(p_code, ''), '\s', '', 'g'));
    v_old text;
    v_changed timestamptz;
begin
    if v_me is null then raise exception 'not_authenticated'; end if;
    if v_code !~ '^[A-Z][A-Z0-9_]{5,19}$' then raise exception 'user_code_invalid'; end if;
    if v_code ~ '(TRANSITPULSE|TUMAI|STELLAR|OFFICIAL|ADMIN|SUPPORT|KEFU|GUANFANG|SYSTEM)' then
        raise exception 'user_code_reserved';
    end if;
    select user_code, user_code_changed_at into v_old, v_changed from profiles where id = v_me for update;
    if v_old = v_code then return v_code; end if;
    if v_changed is not null and v_changed > now() - interval '30 days' then
        raise exception 'user_code_too_soon';
    end if;
    if exists (select 1 from profiles where user_code = v_code) then raise exception 'user_code_taken'; end if;
    perform set_config('transitpulse.user_code_change', 'on', true);
    update profiles set user_code = v_code, user_code_changed_at = now() where id = v_me;
    perform set_config('transitpulse.user_code_change', '', true);
    return v_code;
exception when unique_violation then
    raise exception 'user_code_taken';
end $$;

revoke execute on function public.set_user_code(text) from public, anon;
grant execute on function public.set_user_code(text) to authenticated;
