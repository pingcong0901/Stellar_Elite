-- =====================================================================
-- 个人详情（头像、昵称、微信号、手机号）+ 首页订单进度
--
-- 1. profiles.wechat；update_my_profile() 统一校验并保存本人资料（昵称属于个人，不属于企业资料）
-- 2. 头像：私有 bucket avatars（登录用户可读，只能写自己的文件夹，5MB）；换头像 / 注销时旧文件进删除队列
-- 3. 订单坐标与城市：set_booking_geo()（后台录单后由 App 经 places 地址解析写入）；改地址时旧坐标自动清除
-- 4. company_trip_progress()：本公司进行中订单的剩余 / 总公里数（司机上班时上报的位置，只给本公司后台）；
--    needs_geo = 还没有坐标（旧订单或解析失败），App 会补做地址解析
-- 5. PDPA：导出含头像路径、注销清除微信号与头像、保存期限
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 个人资料
-- ---------------------------------------------------------------------
alter table public.profiles add column wechat text check (wechat is null or length(wechat) <= 40);

create or replace function public.update_my_profile(p jsonb) returns public.profiles
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    me public.profiles;
    v_name text;
    v_wechat text;
    v_phone text;
    v_avatar text;
begin
    if uid is null then raise exception 'not_authenticated' using errcode = '42501'; end if;
    select * into me from profiles where id = uid;
    if me.id is null then raise exception 'not_authenticated' using errcode = '42501'; end if;

    v_name := case when p ? 'full_name' then btrim(regexp_replace(coalesce(p ->> 'full_name', ''), '\s+', ' ', 'g')) else me.full_name end;
    if v_name is null or length(v_name) not between 1 and 40 then
        raise exception 'nickname_invalid' using errcode = '22023';
    end if;

    v_wechat := case when p ? 'wechat' then nullif(btrim(coalesce(p ->> 'wechat', '')), '') else me.wechat end;
    if v_wechat is not null and v_wechat !~ '^[A-Za-z0-9_-]{5,40}$' then
        raise exception 'wechat_invalid' using errcode = '22023';
    end if;

    v_phone := case when p ? 'phone' then nullif(regexp_replace(coalesce(p ->> 'phone', ''), '[\s()-]', '', 'g'), '') else me.phone end;
    if v_phone is not null and v_phone !~ '^\+[0-9]{8,15}$' then
        raise exception 'phone_invalid' using errcode = '22023';
    end if;

    v_avatar := case when p ? 'avatar_url' then nullif(p ->> 'avatar_url', '') else me.avatar_url end;
    if v_avatar is not null and v_avatar is distinct from me.avatar_url
       and (split_part(v_avatar, '/', 1) <> uid::text or v_avatar !~ '^[0-9a-f-]{36}/[A-Za-z0-9_.-]{1,80}$') then
        raise exception 'avatar_invalid' using errcode = '22023';
    end if;

    update profiles set full_name = v_name, wechat = v_wechat, phone = v_phone, avatar_url = v_avatar
     where id = uid
    returning * into me;
    return me;
end $$;
revoke execute on function public.update_my_profile(jsonb) from public, anon;
grant execute on function public.update_my_profile(jsonb) to authenticated;

-- ---------------------------------------------------------------------
-- 2. 头像存储
-- ---------------------------------------------------------------------
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('avatars', 'avatars', false, 5242880, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do update set public = false, file_size_limit = 5242880, allowed_mime_types = array['image/jpeg', 'image/png', 'image/webp'];

create policy avatars_select on storage.objects for select to authenticated
    using (bucket_id = 'avatars');
create policy avatars_insert on storage.objects for insert to authenticated
    with check (bucket_id = 'avatars' and split_part(name, '/', 1) = auth.uid()::text);
create policy avatars_delete on storage.objects for delete to authenticated
    using (bucket_id = 'avatars' and split_part(name, '/', 1) = auth.uid()::text);

-- 换头像或注销（avatar_url 被清空）时，旧文件进删除队列（由 privacy-purge 删除）
create or replace function public.profile_avatar_cleanup() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if old.avatar_url is not null and new.avatar_url is distinct from old.avatar_url
       and old.avatar_url ~ '^[0-9a-f-]{36}/' then
        insert into pending_file_deletions (bucket, path) values ('avatars', old.avatar_url) on conflict do nothing;
    end if;
    return new;
end $$;
create trigger profiles_avatar_cleanup after update of avatar_url on public.profiles
    for each row execute function public.profile_avatar_cleanup();
revoke execute on function public.profile_avatar_cleanup() from public, anon, authenticated;

-- ---------------------------------------------------------------------
-- 3. 订单坐标与城市
-- ---------------------------------------------------------------------
alter table public.orders
    add column pickup_city  text check (pickup_city is null or length(pickup_city) <= 80),
    add column dropoff_city text check (dropoff_city is null or length(dropoff_city) <= 80);

-- 地址改了而坐标没跟着改：清除旧坐标，避免进度按旧地点计算
create or replace function public.orders_clear_stale_geo() returns trigger
language plpgsql as $$
begin
    if new.pickup_address is distinct from old.pickup_address
       and new.pickup_lat is not distinct from old.pickup_lat and new.pickup_lng is not distinct from old.pickup_lng then
        new.pickup_lat := null; new.pickup_lng := null; new.pickup_city := null;
    end if;
    if new.dropoff_address is distinct from old.dropoff_address
       and new.dropoff_lat is not distinct from old.dropoff_lat and new.dropoff_lng is not distinct from old.dropoff_lng then
        new.dropoff_lat := null; new.dropoff_lng := null; new.dropoff_city := null;
    end if;
    return new;
end $$;
create trigger orders_clear_stale_geo before update of pickup_address, dropoff_address on public.orders
    for each row execute function public.orders_clear_stale_geo();
revoke execute on function public.orders_clear_stale_geo() from public, anon, authenticated;

create or replace function public.set_booking_geo(
    p_order_id uuid,
    p_pickup_lat double precision, p_pickup_lng double precision, p_pickup_city text,
    p_dropoff_lat double precision, p_dropoff_lng double precision, p_dropoff_city text)
returns void
language plpgsql security definer set search_path = public as $$
declare
    o public.orders;
begin
    select * into o from orders where id = p_order_id;
    if o.id is null or not public.can_manage_company(o.company_id) or not public.branch_visible(o.company_id, o.branch_id) then
        raise exception '仅本公司管理员可操作' using errcode = '42501';
    end if;
    if (p_pickup_lat is not null and (p_pickup_lat not between -90 and 90 or p_pickup_lng is null or p_pickup_lng not between -180 and 180))
       or (p_dropoff_lat is not null and (p_dropoff_lat not between -90 and 90 or p_dropoff_lng is null or p_dropoff_lng not between -180 and 180)) then
        raise exception '坐标不正确' using errcode = '22023';
    end if;
    update orders set
        pickup_lat = coalesce(p_pickup_lat, pickup_lat), pickup_lng = coalesce(p_pickup_lng, pickup_lng),
        pickup_city = coalesce(nullif(btrim(left(p_pickup_city, 80)), ''), pickup_city),
        dropoff_lat = coalesce(p_dropoff_lat, dropoff_lat), dropoff_lng = coalesce(p_dropoff_lng, dropoff_lng),
        dropoff_city = coalesce(nullif(btrim(left(p_dropoff_city, 80)), ''), dropoff_city)
     where id = o.id;
    update orders set estimated_distance_km = public.distance_km(pickup_lat, pickup_lng, dropoff_lat, dropoff_lng)
     where id = o.id and pickup_lat is not null and dropoff_lat is not null and source = 'manual';
end $$;
revoke execute on function public.set_booking_geo(uuid, double precision, double precision, text, double precision, double precision, text) from public, anon;
grant execute on function public.set_booking_geo(uuid, double precision, double precision, text, double precision, double precision, text) to authenticated;

-- ---------------------------------------------------------------------
-- 4. 首页订单进度（本公司后台；受限管理者只看自己分行；平台管理员不看司机位置）
--    剩余公里 = 司机当前位置到目的地的直线距离（乘客上车后才开始计算），已完成 = 0；
--    已完成的订单保留 3 分钟，让 App 显示完成动画后滑走。
-- ---------------------------------------------------------------------
create or replace function public.company_trip_progress()
returns table (order_id uuid, order_no text, status public.order_status, created_at timestamptz, scheduled_at timestamptz,
               plate_number text, pickup_city text, dropoff_city text, total_km numeric, remaining_km numeric,
               located_at timestamptz, pickup_address text, dropoff_address text, country text, needs_geo boolean)
language sql stable security definer set search_path = public as $$
    with base as (
        select o.*, v.plate_number as plate, d.current_lat, d.current_lng, d.last_located_at, ci.country as ctry,
               coalesce(public.distance_km(o.pickup_lat, o.pickup_lng, o.dropoff_lat, o.dropoff_lng), o.estimated_distance_km) as total
          from orders o
          left join vehicles v on v.id = o.vehicle_id
          left join drivers d on d.id = o.driver_id
          left join cities ci on ci.code = o.city_code
         where o.company_id = public.my_company_id()
           and public.can_manage_company(o.company_id)
           and public.branch_visible(o.company_id, o.branch_id)
           and o.driver_id is not null
           and (o.status in ('assigned', 'driver_arriving', 'driver_arrived', 'in_progress')
                or (o.status = 'completed' and o.updated_at > now() - interval '3 minutes'))
    )
    select b.id, b.order_no, b.status, b.created_at, b.scheduled_at, b.plate, b.pickup_city, b.dropoff_city, b.total,
           case
               when b.status = 'completed' then 0
               when b.status = 'in_progress' and b.current_lat is not null and b.dropoff_lat is not null and b.total is not null
                   then least(b.total, public.distance_km(b.current_lat, b.current_lng, b.dropoff_lat, b.dropoff_lng))
               else b.total
           end,
           b.last_located_at, b.pickup_address, b.dropoff_address, b.ctry,
           (b.pickup_lat is null or (b.dropoff_lat is null and b.dropoff_address <> ''))
      from base b
     order by (b.status = 'completed') desc, coalesce(b.scheduled_at, b.created_at)
     limit 50;
$$;
revoke execute on function public.company_trip_progress() from public, anon;
grant execute on function public.company_trip_progress() to authenticated;

-- ---------------------------------------------------------------------
-- 5. PDPA
-- ---------------------------------------------------------------------
insert into public.data_retention_policies values
 ('avatar', 15, '头像与微信号', 'Profile photo and WeChat ID', 'Foto profil dan ID WeChat',
  '账号存续期间；更换头像时旧图删除，注销时一并删除', 'While the account exists; old photos are deleted when replaced, all removed on account deletion',
  'Selagi akaun wujud; foto lama dipadam apabila ditukar, semua dibuang apabila akaun dipadam', 'PDPA s.10 保存原则');

-- 导出：在原有内容上加头像文件路径（资料中已含微信号）
alter function public.export_my_data() rename to export_my_data_v13;
revoke execute on function public.export_my_data_v13() from public, anon, authenticated;

create or replace function public.export_my_data() returns jsonb
language plpgsql stable security definer set search_path = public as $$
begin
    if auth.uid() is null then raise exception 'not_authenticated'; end if;
    return public.export_my_data_v13() || jsonb_build_object(
        'avatar', (select case when p.avatar_url is null then null
                               else jsonb_build_object('bucket', 'avatars', 'path', p.avatar_url) end
                     from profiles p where p.id = auth.uid()));
end $$;
revoke execute on function public.export_my_data() from public, anon;
grant execute on function public.export_my_data() to authenticated;

-- 注销：process_account_deletion 已清空头像（触发器把文件放进删除队列），这里再清除微信号
create or replace function public.profile_wechat_on_account_cleanup() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    update profiles set wechat = null, avatar_url = null where id = new.user_id;
    return new;
end $$;
create trigger pending_auth_cleanups_profile after insert on public.pending_auth_cleanups
    for each row execute function public.profile_wechat_on_account_cleanup();
revoke execute on function public.profile_wechat_on_account_cleanup() from public, anon, authenticated;
