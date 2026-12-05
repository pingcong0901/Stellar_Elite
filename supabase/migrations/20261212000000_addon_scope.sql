-- =====================================================================
-- 加购模块的适用范围（与价格表一致，Plans.kt 的 Tier.addonOptions 同步）
--   入门版 starter：费用报销及成本管理、车辆维修及保养、进阶数据分析报表
--   商务版 business：进阶财务及对账、多分行
--   专业版 professional：多分行
--   企业版 enterprise：全部已含，无可加购
-- 套餐已含的模块自动从 addons 中去掉（不重复计费）；不在范围内的加购直接拒绝。
-- =====================================================================

create or replace function public.tier_addon_options(p_tier text) returns text[]
language sql immutable as $$
    select case p_tier
        when 'starter' then array['finance_ledger', 'maintenance', 'advanced_reports']
        when 'business' then array['advanced_finance', 'branches']
        when 'professional' then array['branches']
        else array[]::text[]
    end
$$;

create or replace function public.normalize_addons() returns trigger
language plpgsql as $$
declare
    v_bad text;
begin
    new.addons := coalesce(array(
        select distinct a from unnest(new.addons) a
        where not (a = any (public.tier_features(new.tier)))
        order by a
    ), '{}');
    select a into v_bad from unnest(new.addons) a where not (a = any (public.tier_addon_options(new.tier))) limit 1;
    if v_bad is not null then
        raise exception 'addon_not_available: 该套餐不能加购此模块（%），请升级套餐', v_bad using errcode = '22023';
    end if;
    return new;
end $$;

drop trigger if exists companies_normalize_addons on companies;
create trigger companies_normalize_addons before insert or update of tier, addons on companies
    for each row execute function public.normalize_addons();

drop trigger if exists subscription_requests_normalize_addons on subscription_requests;
create trigger subscription_requests_normalize_addons before insert or update of tier, addons on subscription_requests
    for each row execute function public.normalize_addons();

-- 月费计算同样只计入适用范围内、且套餐未含的加购
create or replace function public.subscription_monthly_fee(p_tier text, p_extra_vehicles int, p_extra_managers int,
                                                           p_extra_drivers int, p_addons text[], p_custom_fee numeric default null)
returns numeric language sql immutable as $$
    select coalesce(p_custom_fee, (select monthly_fee from public.tier_quota(p_tier)))
         + 8 * p_extra_vehicles + 12 * p_extra_managers + 4 * p_extra_drivers
         + coalesce((select sum(public.addon_price(a)) from unnest(p_addons) a
                     where a = any (public.tier_addon_options(p_tier)) and not (a = any (public.tier_features(p_tier)))), 0)
$$;

grant execute on function public.tier_addon_options(text) to authenticated;
