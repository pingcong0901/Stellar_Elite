-- =====================================================================
-- 司机档案 / 车辆档案 / 定位轨迹
-- =====================================================================
-- 1. 司机：
--    * 驾照编号、类型、到期日与紧急联系人（号码、关系）由司机本人在司机端填写（update_my_driver_details），
--      公司后台只读；后台只能改工号、部门、分行、人事备注与在职状态（在职 / 休假 / 停职）；
--    * 在职状态新增“停职”（suspended）；休假、停职不能上班，改成休假 / 停职时自动下班；
--    * 入职日期 = 加入公司当天（自动，不可手改）；
--    * 出勤记录 driver_attendance：每天第一次上班、最后一次上报时间（营业记录，保存 7 年）；
--    * 统计 company_driver_stats(from, to)：出勤天数 / 排班天数、完成任务数、履约失当数
--      （履约失当 = 开始时间比预约晚 15 分钟以上的已完成订单 + 预约时间已过 1 小时仍未开始的已派车订单）；
--    * 证件资料 company_driver_identity(driver)：身份证 / 护照号码与护照到期日（来自 KYC，只读）。
-- 2. 定位轨迹 driver_location_points：上班期间 report_location 每 15 秒最多记一点，最长保存 3 天，
--    只能通过 driver_track(driver, day) 由本公司后台读取（平台管理员看不到）；下班不记录。
-- 3. 车辆：
--    * 新增 next_service_km（下次保养公里数）；
--    * 车牌、品牌、型号、颜色、路税与保险到期日只能经车辆认证（submit_vehicle_verification，老板）修改，
--      后台直接修改会被拒绝；新增车辆也只能经车辆认证；
--    * 车辆认证可同时填写颜色。
-- 4. PDPA：导出、注销、保存期限表、到期清理同步更新。

-- ---------------------------------------------------------------------
-- 1. 司机字段
-- ---------------------------------------------------------------------
alter table public.drivers
    add column emergency_phone    text check (emergency_phone is null or emergency_phone ~ '^\+[0-9]{8,15}$'),
    add column emergency_relation text check (emergency_relation is null or char_length(emergency_relation) between 1 and 30);
alter table public.drivers drop constraint drivers_employment_status_check;
alter table public.drivers add constraint drivers_employment_status_check
    check (employment_status in ('active', 'on_leave', 'suspended', 'resigned'));

-- 入职日期：加入公司当天
do $$
begin
    perform public.begin_system_op();
    update public.drivers d set joined_on = (p.created_at at time zone 'Asia/Kuala_Lumpur')::date
      from public.profiles p where p.id = d.id and d.joined_on is null;
end $$;
create or replace function public.driver_default_joined_on() returns trigger
language plpgsql as $$
begin
    new.joined_on := coalesce(new.joined_on, (now() at time zone 'Asia/Kuala_Lumpur')::date);
    return new;
end $$;
create trigger drivers_joined_on before insert on public.drivers
    for each row execute function public.driver_default_joined_on();

-- 档案字段的修改权限（在原有 drivers_guard 之外再加一道）
create or replace function public.guard_driver_profile_fields() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if auth.uid() is null or public.in_system_op() then
        return new;
    end if;
    if (new.license_number, new.license_class, new.license_expiry, new.psv_expiry, new.id_number, new.joined_on,
        new.emergency_contact, new.emergency_phone, new.emergency_relation)
       is distinct from
       (old.license_number, old.license_class, old.license_expiry, old.psv_expiry, old.id_number, old.joined_on,
        old.emergency_contact, old.emergency_phone, old.emergency_relation) then
        raise exception '驾照、证件、入职日期与紧急联系人由司机本人填写或系统记录，后台不能修改' using errcode = '42501';
    end if;
    -- 休假 / 停职 / 离职：不能上班，状态改变时自动下班
    if new.employment_status <> 'active' then
        if new.online_status = 'online' and old.online_status = 'offline' then
            raise exception '休假或停职期间不能上班' using errcode = '42501';
        end if;
        if new.employment_status is distinct from old.employment_status and new.online_status = 'online' then
            new.online_status := 'offline';
            new.current_lat := null; new.current_lng := null; new.last_located_at := null;
            new.location_accuracy := null; new.location_speed := null; new.location_heading := null;
        end if;
    end if;
    return new;
end $$;
create trigger drivers_guard_profile before update on public.drivers
    for each row execute function public.guard_driver_profile_fields();

-- 司机本人填写驾照与紧急联系人
create or replace function public.update_my_driver_details(p jsonb) returns public.drivers
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    r public.drivers;
    v_phone text := nullif(regexp_replace(coalesce(p ->> 'emergency_phone', ''), '[\s-]', '', 'g'), '');
    v_license text := nullif(upper(regexp_replace(coalesce(p ->> 'license_number', ''), '\s', '', 'g')), '');
begin
    if uid is null or not exists (select 1 from drivers where id = uid) then
        raise exception '只有司机可以填写' using errcode = '42501';
    end if;
    if v_phone is not null and v_phone !~ '^\+[0-9]{8,15}$' then
        raise exception '紧急联系人号码需含国家区号（+ 开头 8–15 位数字）' using errcode = '22023';
    end if;
    if v_license is not null and v_license !~ '^[A-Z0-9-]{4,30}$' then
        raise exception '驾照编号格式不正确' using errcode = '22023';
    end if;
    perform public.begin_system_op();
    update drivers set
        license_number = v_license,
        license_class = nullif(upper(trim(coalesce(p ->> 'license_class', ''))), ''),
        license_expiry = nullif(p ->> 'license_expiry', '')::date,
        psv_expiry = case when p ? 'psv_expiry' then nullif(p ->> 'psv_expiry', '')::date else psv_expiry end,
        emergency_phone = v_phone,
        emergency_relation = nullif(left(trim(coalesce(p ->> 'emergency_relation', '')), 30), '')
     where id = uid
    returning * into r;
    return r;
end $$;

-- ---------------------------------------------------------------------
-- 2. 出勤记录与轨迹
-- ---------------------------------------------------------------------
create table public.driver_attendance (
    driver_id     uuid not null references public.drivers (id) on delete cascade,
    work_date     date not null,
    company_id    uuid references public.companies (id) on delete set null,
    first_on_at   timestamptz not null default now(),
    last_seen_at  timestamptz not null default now(),
    primary key (driver_id, work_date)
);
create index driver_attendance_company on public.driver_attendance (company_id, work_date);
alter table public.driver_attendance enable row level security;
revoke all on public.driver_attendance from public, anon, authenticated;
grant select on public.driver_attendance to authenticated;
create policy driver_attendance_select on public.driver_attendance for select to authenticated
    using (driver_id = auth.uid()
           or (public.has_company_permission(company_id, 'drivers')
               and public.branch_visible(company_id, (select d.branch_id from drivers d where d.id = driver_id))));

create table public.driver_location_points (
    id           bigint generated always as identity primary key,
    driver_id    uuid not null references public.drivers (id) on delete cascade,
    company_id   uuid references public.companies (id) on delete cascade,
    lat          double precision not null check (lat between -90 and 90),
    lng          double precision not null check (lng between -180 and 180),
    heading      real,
    speed        real,
    recorded_at  timestamptz not null default now()
);
create index driver_location_points_driver on public.driver_location_points (driver_id, recorded_at);
create index driver_location_points_time on public.driver_location_points (recorded_at);
alter table public.driver_location_points enable row level security;
revoke all on public.driver_location_points from public, anon, authenticated;   -- 只能经 driver_track() 读取

create or replace function public.record_attendance(p_driver uuid) returns void
language plpgsql security definer set search_path = public as $$
begin
    insert into driver_attendance (driver_id, work_date, company_id)
    values (p_driver, (now() at time zone 'Asia/Kuala_Lumpur')::date, public.profile_company(p_driver))
    on conflict (driver_id, work_date) do update set last_seen_at = now();
end $$;

-- 上班即记出勤
create or replace function public.driver_attendance_on_duty() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if new.online_status <> 'offline' and old.online_status = 'offline' then
        perform public.record_attendance(new.id);
    end if;
    return new;
end $$;
create trigger drivers_attendance after update of online_status on public.drivers
    for each row execute function public.driver_attendance_on_duty();

-- report_location：沿用原逻辑，另外记轨迹点（每 15 秒最多一点）与出勤
create or replace function public.report_location(p_lat double precision, p_lng double precision,
                                                  p_accuracy real default null, p_speed real default null,
                                                  p_heading real default null) returns boolean
language plpgsql security definer set search_path = public as $$
declare
    uid uuid := auth.uid();
    v_heading real := case when p_heading >= 0 and p_heading < 360 then p_heading end;
begin
    if p_lat is null or p_lng is null or p_lat not between -90 and 90 or p_lng not between -180 and 180 then
        raise exception '坐标不正确' using errcode = '22023';
    end if;
    if public.actor_frozen() then return false; end if;
    perform begin_system_op();
    update drivers set current_lat = p_lat, current_lng = p_lng, last_located_at = now(),
                       location_accuracy = p_accuracy, location_speed = greatest(p_speed, 0),
                       location_heading = v_heading
     where id = uid and online_status <> 'offline';
    if not found then
        return false;
    end if;
    if not exists (select 1 from driver_location_points
                    where driver_id = uid and recorded_at > now() - interval '15 seconds') then
        insert into driver_location_points (driver_id, company_id, lat, lng, heading, speed)
        values (uid, public.profile_company(uid), p_lat, p_lng, v_heading, greatest(p_speed, 0));
    end if;
    perform public.record_attendance(uid);
    return true;
end $$;

-- 公司后台：某司机某天（马来西亚时间）的行驶轨迹
create or replace function public.driver_track(p_driver uuid, p_day date default null)
returns table (lat double precision, lng double precision, heading real, speed real, recorded_at timestamptz)
language plpgsql stable security definer set search_path = public as $$
declare
    v_company uuid := public.profile_company(p_driver);
    v_day date := coalesce(p_day, (now() at time zone 'Asia/Kuala_Lumpur')::date);
begin
    if v_company is null or not public.is_company_admin(v_company)
       or not public.has_company_permission(v_company, 'drivers')
       or not public.branch_visible(v_company, (select d.branch_id from drivers d where d.id = p_driver)) then
        raise exception '无权查看' using errcode = '42501';
    end if;
    return query
        select t.lat, t.lng, t.heading, t.speed, t.recorded_at
          from driver_location_points t
         where t.driver_id = p_driver and t.company_id = v_company
           and t.recorded_at >= (v_day::timestamp at time zone 'Asia/Kuala_Lumpur')
           and t.recorded_at < ((v_day + 1)::timestamp at time zone 'Asia/Kuala_Lumpur')
         order by t.recorded_at
         limit 5000;
end $$;

-- 定位页：车牌优先取进行中订单的车，其次今天班次的车，最后是常用车辆（其余与原函数相同）
create or replace function public.company_driver_locations()
returns table (driver_id uuid, full_name text, phone text, online_status public.driver_online_status,
               lat double precision, lng double precision, accuracy real, speed real, heading real,
               located_at timestamptz, order_id uuid, order_no text, order_status public.order_status,
               plate_number text, pickup_address text, dropoff_address text)
language sql stable security definer set search_path = public as $$
    select d.id, p.full_name, p.phone, d.online_status, d.current_lat, d.current_lng, d.location_accuracy,
           d.location_speed, d.location_heading, d.last_located_at, o.id, o.order_no, o.status,
           coalesce(v.plate_number,
                    (select sv.plate_number from driver_shifts s join vehicles sv on sv.id = s.vehicle_id
                      where s.driver_id = d.id and s.company_id = p.company_id
                        and s.shift_date = (now() at time zone 'Asia/Kuala_Lumpur')::date
                      order by s.start_time limit 1),
                    (select dv.plate_number from vehicles dv
                      where dv.driver_id = d.id and dv.company_id = p.company_id and dv.fleet_status = 'active'
                      order by dv.plate_number limit 1)),
           o.pickup_address, o.dropoff_address
      from profiles p
      join drivers d on d.id = p.id
      left join lateral (select * from orders o
                          where o.driver_id = d.id and o.company_id = p.company_id
                            and o.status in ('assigned', 'driver_arriving', 'driver_arrived', 'in_progress')
                          order by coalesce(o.scheduled_at, o.created_at) limit 1) o on true
      left join vehicles v on v.id = o.vehicle_id
     where p.role = 'driver' and p.company_id = public.my_company_id()
       and public.is_company_admin(p.company_id)
       and coalesce(d.employment_status, 'active') <> 'resigned'
     order by (d.online_status = 'offline'), p.full_name;
$$;

-- 公司后台：司机统计（期间内出勤 / 排班天数、完成任务数、履约失当数）
create or replace function public.company_driver_stats(p_from date, p_to date)
returns table (driver_id uuid, attendance_days int, scheduled_days int, completed int, misconduct int)
language sql stable security definer set search_path = public as $$
    with me as (select public.my_company_id() as cid)
    select d.id,
           (select count(*)::int from driver_attendance a
             where a.driver_id = d.id and a.company_id = me.cid and a.work_date between p_from and p_to),
           (select count(distinct s.shift_date)::int from driver_shifts s
             where s.driver_id = d.id and s.company_id = me.cid and s.shift_date between p_from and p_to),
           (select count(*)::int from orders o
             where o.driver_id = d.id and o.company_id = me.cid and o.status = 'completed'
               and (coalesce(o.completed_at, o.scheduled_at) at time zone 'Asia/Kuala_Lumpur')::date between p_from and p_to),
           (select count(*)::int from orders o
             where o.driver_id = d.id and o.company_id = me.cid and o.scheduled_at is not null
               and (o.scheduled_at at time zone 'Asia/Kuala_Lumpur')::date between p_from and p_to
               and ((o.status = 'completed' and o.actual_start_at > o.scheduled_at + interval '15 minutes')
                 or (o.status in ('assigned', 'driver_arriving') and o.scheduled_at < now() - interval '1 hour')))
      from me
      join profiles p on p.company_id = me.cid and p.role = 'driver'
      join drivers d on d.id = p.id
     where public.is_company_admin(me.cid) and public.has_company_permission(me.cid, 'drivers')
       and public.branch_visible(me.cid, d.branch_id);
$$;

-- 公司后台：司机的证件资料（来自 KYC，只读）
create or replace function public.company_driver_identity(p_driver uuid)
returns table (id_type text, id_number text, passport_expiry date, kyc_status text)
language plpgsql stable security definer set search_path = public as $$
declare
    v_company uuid := public.profile_company(p_driver);
begin
    if v_company is null or not public.is_company_admin(v_company)
       or not public.has_company_permission(v_company, 'drivers')
       or not exists (select 1 from profiles where id = p_driver and role = 'driver') then
        raise exception '无权查看' using errcode = '42501';
    end if;
    return query select k.id_type::text, k.id_number, k.passport_expiry, k.status::text
                   from kyc_profiles k where k.user_id = p_driver;
end $$;

-- ---------------------------------------------------------------------
-- 3. 车辆
-- ---------------------------------------------------------------------
alter table public.vehicles
    add column next_service_km int check (next_service_km is null or next_service_km >= 0);

-- 认证字段只能经车辆认证修改；新增车辆只能经车辆认证
create or replace function public.guard_vehicle_certified_fields() returns trigger
language plpgsql as $$
begin
    if auth.uid() is null or public.in_system_op() then
        return new;
    end if;
    if tg_op = 'INSERT' then
        raise exception '请通过“车辆认证”添加车辆（只有企业老板可以）' using errcode = '42501';
    end if;
    if (new.plate_number, new.brand, new.model, new.color, new.road_tax_expiry, new.insurance_expiry)
       is distinct from
       (old.plate_number, old.brand, old.model, old.color, old.road_tax_expiry, old.insurance_expiry) then
        raise exception '车牌、品牌、型号、颜色、路税与保险到期日跟随车辆认证，请由老板重新认证' using errcode = '42501';
    end if;
    return new;
end $$;
create trigger vehicles_guard_certified before insert or update on public.vehicles
    for each row execute function public.guard_vehicle_certified_fields();

-- 车辆认证可同时填写颜色（其他逻辑不变）
alter function public.submit_vehicle_verification(uuid, jsonb) rename to submit_vehicle_verification_base;
revoke execute on function public.submit_vehicle_verification_base(uuid, jsonb) from public, anon, authenticated;
create or replace function public.submit_vehicle_verification(p_vehicle_id uuid, p jsonb) returns public.vehicles
language plpgsql security definer set search_path = public as $$
declare
    v public.vehicles;
begin
    v := public.submit_vehicle_verification_base(p_vehicle_id, p);
    if p ? 'color' then
        perform public.begin_system_op();
        update vehicles set color = nullif(left(trim(p ->> 'color'), 30), '') where id = v.id
        returning * into v;
    end if;
    return v;
end $$;

-- ---------------------------------------------------------------------
-- 4. PDPA：保存期限、导出、注销、到期清理
-- ---------------------------------------------------------------------
insert into public.data_retention_policies values
 ('attendance', 33, '司机出勤记录（每天上班、最后上报时间）', 'Driver attendance (daily on-duty and last report times)',
  'Rekod kehadiran pemandu (masa mula bertugas dan laporan terakhir setiap hari)',
  '7 年（注销后匿名化保留）', '7 years (kept anonymised after account deletion)', '7 tahun (disimpan tanpa nama selepas akaun dipadam)',
  'Employment Act 1955 s.61；Companies Act 2016 s.245'),
 ('location_track', 35, '司机上班期间的行驶轨迹', 'Route driven while on duty', 'Laluan dipandu semasa bertugas',
  '最长 3 天，到期自动删除；注销时删除', 'Up to 3 days, then deleted automatically; deleted on account deletion',
  'Sehingga 3 hari, kemudian dipadam secara automatik; dipadam apabila akaun dipadam',
  'PDPA s.10 保存原则；只供所属企业查看当天路线');

alter function public.export_my_data() rename to export_my_data_v15;
revoke execute on function public.export_my_data_v15() from public, anon, authenticated;
create or replace function public.export_my_data() returns jsonb
language plpgsql stable security definer set search_path = public as $$
begin
    if auth.uid() is null then raise exception 'not_authenticated'; end if;
    return public.export_my_data_v15() || jsonb_build_object(
        'driver_details', (select jsonb_build_object('license_number', d.license_number, 'license_class', d.license_class,
                                                     'license_expiry', d.license_expiry, 'psv_expiry', d.psv_expiry,
                                                     'joined_on', d.joined_on, 'emergency_phone', d.emergency_phone,
                                                     'emergency_relation', d.emergency_relation, 'employee_no', d.employee_no,
                                                     'employment_status', d.employment_status)
                             from drivers d where d.id = auth.uid()),
        'attendance', coalesce((select jsonb_agg(jsonb_build_object('date', a.work_date, 'first_on_at', a.first_on_at,
                                                                    'last_seen_at', a.last_seen_at) order by a.work_date)
                                  from driver_attendance a where a.driver_id = auth.uid()), '[]'::jsonb),
        'location_track', coalesce((select jsonb_agg(jsonb_build_object('lat', t.lat, 'lng', t.lng, 'at', t.recorded_at)
                                                     order by t.recorded_at)
                                      from driver_location_points t where t.driver_id = auth.uid()), '[]'::jsonb));
end $$;
revoke execute on function public.export_my_data() from public, anon;
grant execute on function public.export_my_data() to authenticated;

-- 注销：删除轨迹、紧急联系人（出勤记录作为营业记录匿名保留）
create or replace function public.driver_details_on_account_cleanup() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    perform public.begin_system_op();
    delete from driver_location_points where driver_id = new.user_id;
    update drivers set emergency_phone = null, emergency_relation = null, license_class = null,
                       license_expiry = null, psv_expiry = null
     where id = new.user_id;
    return new;
end $$;
create trigger pending_auth_cleanups_driver_details after insert on public.pending_auth_cleanups
    for each row execute function public.driver_details_on_account_cleanup();

alter function public.purge_expired_data() rename to purge_expired_data_v15;
revoke execute on function public.purge_expired_data_v15() from public, anon, authenticated;
create or replace function public.purge_expired_data() returns jsonb
language plpgsql security definer set search_path = public as $$
declare v jsonb; n_track int; n_att int;
begin
    if auth.uid() is not null and not public.is_admin() then raise exception 'no_permission' using errcode = '42501'; end if;
    v := public.purge_expired_data_v15();
    delete from driver_location_points where recorded_at < now() - interval '3 days';
    get diagnostics n_track = row_count;
    delete from driver_attendance where work_date < current_date - interval '7 years';
    get diagnostics n_att = row_count;
    return v || jsonb_build_object('location_track', n_track, 'attendance', n_att);
end $$;

-- 轨迹每小时清一次（3 天）；有 pg_cron 时排程
do $$
begin
    if exists (select 1 from pg_extension where extname = 'pg_cron') then
        perform cron.schedule('purge-location-track', '17 * * * *',
            $c$delete from public.driver_location_points where recorded_at < now() - interval '3 days'$c$);
    end if;
end $$;

-- ---------------------------------------------------------------------
-- 5. 权限
-- ---------------------------------------------------------------------
revoke execute on function public.update_my_driver_details(jsonb), public.driver_track(uuid, date),
    public.company_driver_stats(date, date), public.company_driver_identity(uuid),
    public.submit_vehicle_verification(uuid, jsonb), public.export_my_data(),
    public.report_location(double precision, double precision, real, real, real)
    from public, anon;
grant execute on function public.update_my_driver_details(jsonb), public.driver_track(uuid, date),
    public.company_driver_stats(date, date), public.company_driver_identity(uuid),
    public.submit_vehicle_verification(uuid, jsonb), public.export_my_data(),
    public.report_location(double precision, double precision, real, real, real)
    to authenticated;
revoke execute on function public.record_attendance(uuid), public.driver_attendance_on_duty(),
    public.guard_driver_profile_fields(), public.guard_vehicle_certified_fields(), public.driver_default_joined_on(),
    public.driver_details_on_account_cleanup()
    from public, anon, authenticated;
-- purge_expired_data 函数内部只允许平台管理员（与原来相同）
revoke execute on function public.purge_expired_data() from public, anon;
grant execute on function public.purge_expired_data() to authenticated;
