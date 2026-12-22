-- 第二阶段功能：司机排班（driver_schedule）、费用报销及成本管理（finance_ledger）。
-- 两个模块都由套餐控制（company_has_feature），平台管理员不看排班与公司费用。

-- ---------------------------------------------------------------------
-- 1. 司机排班
-- ---------------------------------------------------------------------
create table public.driver_shifts (
    id          uuid primary key default gen_random_uuid(),
    company_id  uuid not null references public.companies (id) on delete cascade,
    driver_id   uuid not null references public.drivers (id) on delete cascade,
    shift_date  date not null,
    start_time  time not null,
    end_time    time not null,               -- 小于等于开始时间 = 跨过午夜
    vehicle_id  uuid references public.vehicles (id) on delete set null,
    note        text check (char_length(note) <= 300),
    created_by  uuid default auth.uid(),
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);
create index driver_shifts_company_date on public.driver_shifts (company_id, shift_date);
create index driver_shifts_driver_date on public.driver_shifts (driver_id, shift_date);

-- 班次的实际时间段（跨午夜的班次结束在第二天）
create or replace function public.shift_range(d date, s time, e time) returns tsrange
language sql immutable as $$
    select tsrange(d + s, case when e > s then d + e else d + 1 + e end, '[)');
$$;

create or replace function public.guard_driver_shift() returns trigger
language plpgsql security definer set search_path = public as $$
begin
    if auth.uid() is not null and not public.company_has_feature(new.company_id, 'driver_schedule') then
        raise exception 'feature_driver_schedule: 司机排班为 Business 版功能，请升级套餐' using errcode = '42501';
    end if;
    if public.profile_company(new.driver_id) is distinct from new.company_id then
        raise exception '只能给本公司司机排班' using errcode = '42501';
    end if;
    if new.vehicle_id is not null
       and not exists (select 1 from vehicles where id = new.vehicle_id and company_id = new.company_id) then
        raise exception '只能安排本公司车辆' using errcode = '42501';
    end if;
    if exists (select 1 from driver_shifts s
                where s.driver_id = new.driver_id and s.id <> new.id
                  and s.shift_date between new.shift_date - 1 and new.shift_date + 1
                  and public.shift_range(s.shift_date, s.start_time, s.end_time)
                      && public.shift_range(new.shift_date, new.start_time, new.end_time)) then
        raise exception 'shift_overlap: 该司机这段时间已有班次' using errcode = '23P01';
    end if;
    new.updated_at := now();
    return new;
end $$;
create trigger driver_shifts_guard before insert or update on public.driver_shifts
    for each row execute function public.guard_driver_shift();

alter table public.driver_shifts enable row level security;
revoke all on public.driver_shifts from anon;
-- 公司后台（老板 / 管理者）管理本公司排班；司机只看自己的班次
create policy driver_shifts_select on public.driver_shifts for select to authenticated
    using (driver_id = auth.uid() or public.is_company_admin(company_id));
create policy driver_shifts_write on public.driver_shifts for all to authenticated
    using (public.is_company_admin(company_id))
    with check (public.is_company_admin(company_id));

-- 新排班 / 改班 / 取消班次通知司机
create or replace function public.notify_shift_change() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    r driver_shifts := coalesce(new, old);
    info jsonb := jsonb_build_object('date', r.shift_date, 'start', to_char(r.start_time, 'HH24:MI'), 'end', to_char(r.end_time, 'HH24:MI'),
                                     'plate', (select plate_number from vehicles where id = r.vehicle_id));
begin
    if tg_op = 'DELETE' then
        if old.shift_date >= current_date then perform public.notify(old.driver_id, 'shift_cancelled', info, null); end if;
        return old;
    end if;
    if tg_op = 'INSERT' then
        perform public.notify(new.driver_id, 'shift_assigned', info, new.id);
    elsif (new.shift_date, new.start_time, new.end_time, new.vehicle_id, new.driver_id)
          is distinct from (old.shift_date, old.start_time, old.end_time, old.vehicle_id, old.driver_id) then
        if old.driver_id <> new.driver_id then
            perform public.notify(old.driver_id, 'shift_cancelled', info, null);
            perform public.notify(new.driver_id, 'shift_assigned', info, new.id);
        else
            perform public.notify(new.driver_id, 'shift_changed', info, new.id);
        end if;
    end if;
    return new;
end $$;
create trigger driver_shifts_notify after insert or update or delete on public.driver_shifts
    for each row execute function public.notify_shift_change();

-- 按周复制排班：把 p_from 起 7 天的班次复制到 p_to 起的 7 天（已有冲突的班次跳过），返回复制条数
create or replace function public.copy_week_shifts(p_from date, p_to date) returns int
language plpgsql security definer set search_path = public as $$
declare
    cid uuid := public.my_company_id();
    s driver_shifts;
    n int := 0;
begin
    if not public.is_company_admin(cid) then
        raise exception '无权操作' using errcode = '42501';
    end if;
    if not public.company_has_feature(cid, 'driver_schedule') then
        raise exception 'feature_driver_schedule: 司机排班为 Business 版功能，请升级套餐' using errcode = '42501';
    end if;
    if p_to = p_from then return 0; end if;
    for s in select * from driver_shifts where company_id = cid and shift_date >= p_from and shift_date < p_from + 7
                order by shift_date, start_time loop
        begin
            insert into driver_shifts (company_id, driver_id, shift_date, start_time, end_time, vehicle_id, note)
            values (cid, s.driver_id, p_to + (s.shift_date - p_from), s.start_time, s.end_time, s.vehicle_id, s.note);
            n := n + 1;
        exception when sqlstate '23P01' then null;  -- 目标周已有重叠班次：跳过
        end;
    end loop;
    return n;
end $$;

-- ---------------------------------------------------------------------
-- 2. 费用报销及成本
-- ---------------------------------------------------------------------
create table public.company_expenses (
    id            uuid primary key default gen_random_uuid(),
    company_id    uuid not null references public.companies (id) on delete cascade,
    -- cost = 公司直接记录的成本；claim = 司机提交的报销申请
    kind          text not null default 'cost' check (kind in ('cost', 'claim')),
    category      text not null check (category in ('fuel', 'toll', 'parking', 'maintenance', 'insurance', 'road_tax',
                                                    'salary', 'rental', 'office', 'meal', 'other')),
    amount        numeric(12, 2) not null check (amount > 0),
    currency      public.currency_code not null default 'MYR',
    expense_date  date not null default current_date,
    vehicle_id    uuid references public.vehicles (id) on delete set null,
    driver_id     uuid references public.drivers (id) on delete set null,
    booking_id    uuid references public.orders (id) on delete set null,
    description   text check (char_length(description) <= 500),
    -- pending 待审核 / approved 已批准 / rejected 已驳回 / paid 已付款（报销已发放）
    status        text not null default 'approved' check (status in ('pending', 'approved', 'rejected', 'paid')),
    submitted_by  uuid default auth.uid() references public.profiles (id) on delete set null,
    reviewed_by   uuid references public.profiles (id) on delete set null,
    reviewed_at   timestamptz,
    review_note   text check (char_length(review_note) <= 300),
    created_at    timestamptz not null default now(),
    updated_at    timestamptz not null default now()
);
create index company_expenses_company_date on public.company_expenses (company_id, expense_date desc);
create index company_expenses_pending on public.company_expenses (company_id) where status = 'pending';
create index company_expenses_submitter on public.company_expenses (submitted_by, created_at desc);

create or replace function public.guard_company_expense() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    staff boolean;
begin
    if auth.uid() is null or public.in_system_op() then
        new.updated_at := now();
        return new;
    end if;
    staff := public.is_company_admin(coalesce(new.company_id, old.company_id));
    if tg_op = 'INSERT' then
        if not staff then
            -- 司机只能为自己提交报销：公司、类型、状态都由数据库决定
            if not exists (select 1 from profiles where id = auth.uid() and role = 'driver' and company_id is not null) then
                raise exception '无权记录费用' using errcode = '42501';
            end if;
            new.company_id := public.my_company_id();
            new.kind := 'claim';
            new.status := 'pending';
            new.driver_id := auth.uid();
            if new.booking_id is not null
               and not exists (select 1 from orders where id = new.booking_id and driver_id = auth.uid()) then
                raise exception '只能关联自己的行程' using errcode = '42501';
            end if;
        else
            new.kind := coalesce(new.kind, 'cost');
            if new.kind = 'cost' and new.status = 'pending' then new.status := 'approved'; end if;
        end if;
        if not public.company_has_feature(new.company_id, 'finance_ledger') then
            raise exception 'feature_finance_ledger: 费用报销及成本管理为 Business 版功能，请升级或加购' using errcode = '42501';
        end if;
        new.submitted_by := auth.uid();
        new.reviewed_by := null; new.reviewed_at := null; new.review_note := null;
    else
        if not staff then
            raise exception '报销申请提交后只能由公司后台处理' using errcode = '42501';
        end if;
        if new.company_id <> old.company_id or new.kind <> old.kind or new.submitted_by is distinct from old.submitted_by then
            raise exception '不能修改费用的所属公司、类型或提交人' using errcode = '42501';
        end if;
        if new.status is distinct from old.status then
            new.reviewed_by := auth.uid();
            new.reviewed_at := now();
        end if;
    end if;
    if new.vehicle_id is not null
       and not exists (select 1 from vehicles where id = new.vehicle_id and company_id = new.company_id) then
        raise exception '只能关联本公司车辆' using errcode = '42501';
    end if;
    if new.driver_id is not null and public.profile_company(new.driver_id) is distinct from new.company_id then
        raise exception '只能关联本公司司机' using errcode = '42501';
    end if;
    if new.booking_id is not null
       and not exists (select 1 from orders where id = new.booking_id and company_id = new.company_id) then
        raise exception '只能关联本公司订单' using errcode = '42501';
    end if;
    new.updated_at := now();
    return new;
end $$;
create trigger company_expenses_guard before insert or update on public.company_expenses
    for each row execute function public.guard_company_expense();

alter table public.company_expenses enable row level security;
revoke all on public.company_expenses from anon;
create policy company_expenses_select on public.company_expenses for select to authenticated
    using (public.is_company_admin(company_id) or submitted_by = auth.uid());
create policy company_expenses_insert on public.company_expenses for insert to authenticated
    with check (public.is_company_admin(company_id)
                or (kind = 'claim' and company_id = public.my_company_id() and driver_id = auth.uid()));
create policy company_expenses_update on public.company_expenses for update to authenticated
    using (public.is_company_admin(company_id)) with check (public.is_company_admin(company_id));
-- 后台可删除任何费用；司机只能撤回自己还在待审核的报销
create policy company_expenses_delete on public.company_expenses for delete to authenticated
    using (public.is_company_admin(company_id) or (submitted_by = auth.uid() and kind = 'claim' and status = 'pending'));

-- 审核报销：approved / rejected / paid
create or replace function public.review_expense(p_id uuid, p_status text, p_note text default null) returns void
language plpgsql security definer set search_path = public as $$
declare
    e company_expenses;
begin
    select * into e from company_expenses where id = p_id for update;
    if e.id is null or not public.is_company_admin(e.company_id) then
        raise exception '费用不存在或无权处理' using errcode = '42501';
    end if;
    if p_status not in ('approved', 'rejected', 'paid') then
        raise exception '无效的审核结果' using errcode = '22023';
    end if;
    if p_status = 'rejected' and coalesce(trim(p_note), '') = '' then
        raise exception '驳回时请填写原因' using errcode = '22023';
    end if;
    if p_status = 'paid' and e.status not in ('approved', 'paid') then
        raise exception '只有已批准的报销才能标记为已付款' using errcode = '22023';
    end if;
    update company_expenses set status = p_status, review_note = nullif(trim(p_note), '') where id = p_id;
end $$;

-- 报销申请通知：司机提交 → 公司后台；审核结果 → 司机
create or replace function public.notify_expense_change() returns trigger
language plpgsql security definer set search_path = public as $$
declare
    info jsonb := jsonb_build_object('amount', new.amount, 'currency', new.currency, 'category', new.category,
                                     'date', new.expense_date, 'status', new.status, 'note', new.review_note,
                                     'driver', (select full_name from profiles where id = new.driver_id));
begin
    if new.kind <> 'claim' then return new; end if;
    if tg_op = 'INSERT' then
        perform public.notify_company_admins(new.company_id, 'expense_submitted', info, new.id);
    elsif new.status is distinct from old.status and new.submitted_by is not null then
        perform public.notify(new.submitted_by, 'expense_reviewed', info, new.id);
    end if;
    return new;
end $$;
create trigger company_expenses_notify after insert or update on public.company_expenses
    for each row execute function public.notify_expense_change();

-- 成本汇总（期间内已批准 / 已付款的费用 + 行程费用），按类别、币种
create or replace function public.expense_summary(p_from date, p_to date)
returns table (category text, currency public.currency_code, total numeric, entries int)
language sql stable security definer set search_path = public as $$
    with me as (select public.my_company_id() as cid)
    select e.category, e.currency, sum(e.amount), count(*)::int
      from company_expenses e, me
     where e.company_id = me.cid and public.is_company_admin(me.cid)
       and e.status in ('approved', 'paid') and e.expense_date between p_from and p_to
     group by e.category, e.currency
    union all
    select 'trip', o.currency,
           sum(coalesce(o.toll_fee, 0) + coalesce(o.fuel_fee, 0) + coalesce(o.parking_fee, 0) + coalesce(o.other_fee, 0)),
           count(*)::int
      from orders o, me
     where o.company_id = me.cid and public.is_company_admin(me.cid)
       and o.status = 'completed' and coalesce(o.scheduled_at, o.created_at)::date between p_from and p_to
       and coalesce(o.toll_fee, 0) + coalesce(o.fuel_fee, 0) + coalesce(o.parking_fee, 0) + coalesce(o.other_fee, 0) > 0
     group by o.currency;
$$;

revoke all on function public.copy_week_shifts(date, date), public.review_expense(uuid, text, text),
                       public.expense_summary(date, date) from public, anon;
grant execute on function public.copy_week_shifts(date, date), public.review_expense(uuid, text, text),
                          public.expense_summary(date, date) to authenticated;
revoke all on function public.guard_driver_shift(), public.guard_company_expense(), public.notify_shift_change(),
                       public.notify_expense_change() from public, anon, authenticated;
grant select, insert, update, delete on public.driver_shifts, public.company_expenses to authenticated;
