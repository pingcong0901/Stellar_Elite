-- 订单客户的 WhatsApp 号码与微信号（司机端“当前任务”卡片一键联系）；司机一步“乘客已上车”。
-- 这两项属于订单资料：资料使用者是运输公司，随订单保存 7 年（data_retention_policies 的 orders 规则）。

alter table public.orders
    add column if not exists customer_whatsapp text
        check (customer_whatsapp is null or customer_whatsapp ~ '^\+?[0-9]{8,15}$'),
    add column if not exists customer_wechat text
        check (customer_wechat is null or customer_wechat ~ '^[A-Za-z0-9_-]{5,40}$');
comment on column public.orders.customer_whatsapp is '客户 WhatsApp 号码（只留数字与开头 +）';
comment on column public.orders.customer_wechat is '客户微信号';

-- save_booking 外包一层：原函数整单覆盖其他字段，这里再写入两个联系方式
alter function public.save_booking(uuid, uuid, jsonb) rename to save_booking_v24;
revoke execute on function public.save_booking_v24(uuid, uuid, jsonb) from public, anon, authenticated;

create or replace function public.save_booking(p_order_id uuid, p_company_id uuid, p_data jsonb)
returns public.orders
language plpgsql security definer set search_path = public as $$
declare
    result public.orders;
    v_wa text := nullif(regexp_replace(coalesce(p_data ->> 'customer_whatsapp', ''), '[^0-9+]', '', 'g'), '');
    v_wechat text := nullif(trim(coalesce(p_data ->> 'customer_wechat', '')), '');
begin
    if v_wa is not null and v_wa !~ '^\+?[0-9]{8,15}$' then
        raise exception 'WhatsApp 号码格式不正确' using errcode = '22023';
    end if;
    if v_wechat is not null and v_wechat !~ '^[A-Za-z0-9_-]{5,40}$' then
        raise exception '微信号格式不正确' using errcode = '22023';
    end if;
    result := public.save_booking_v24(p_order_id, p_company_id, p_data);
    update orders set customer_whatsapp = v_wa, customer_wechat = v_wechat
     where id = result.id
    returning * into result;
    return result;
end $$;
revoke execute on function public.save_booking(uuid, uuid, jsonb) from public, anon;
grant execute on function public.save_booking(uuid, uuid, jsonb) to authenticated;

-- 司机：乘客已上车（未上车的任何阶段 → 任务中），按状态机逐步推进，任何一步不允许就整体回滚
create or replace function public.driver_start_trip(p_order_id uuid)
returns public.orders
language plpgsql security invoker set search_path = public as $$
declare
    o public.orders;
    i int := 0;
begin
    select * into o from orders where id = p_order_id;
    if not found then
        raise exception '订单不存在' using errcode = 'P0002';
    end if;
    while o.status in ('assigned', 'driver_arriving', 'driver_arrived') and i < 3 loop
        o := public.advance_order_status(p_order_id,
                 case o.status when 'assigned' then 'driver_arriving'::order_status
                               when 'driver_arriving' then 'driver_arrived'::order_status
                               else 'in_progress'::order_status end);
        i := i + 1;
    end loop;
    if o.status <> 'in_progress' then
        raise exception '当前状态不能开始行程' using errcode = 'P0001';
    end if;
    return o;
end $$;
revoke execute on function public.driver_start_trip(uuid) from public, anon;
grant execute on function public.driver_start_trip(uuid) to authenticated;
