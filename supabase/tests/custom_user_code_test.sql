-- 自定义用户号测试（在 legal_v1_3_test.sql 之后运行，先应用 20261220000000_custom_user_code.sql）。
-- 全部通过时最后输出 “USER CODE TESTS PASSED”。

\set CD '''c4000000-0000-0000-0000-0000000000c3'''
\set CO '''c4000000-0000-0000-0000-0000000000c1'''

create or replace function pg_temp.expect_error(sql text, needle text, label text) returns void language plpgsql as $$
begin
    execute sql;
    raise exception 'EXPECTED FAILURE BUT SUCCEEDED: %', label;
exception
    when raise_exception or insufficient_privilege then
        if sqlerrm like 'EXPECTED FAILURE%' then raise; end if;
        if needle <> '' and sqlerrm not like '%' || needle || '%' then raise exception 'WRONG ERROR (%): %', label, sqlerrm; end if;
end $$;
create or replace function pg_temp.check(ok boolean, label text) returns void language plpgsql as $$
begin
    if ok is not true then raise exception 'CHECK FAILED: %', label; end if;
end $$;

grant execute on all functions in schema pg_temp to authenticated;
reset role;
select set_config('request.jwt.claim.sub', '', false);
select pg_temp.check(not has_function_privilege('anon', 'public.set_user_code(text)', 'execute'), '未登录不能改用户号');

set role authenticated;
select set_config('request.jwt.claim.sub', :CD, false);
select pg_temp.expect_error($$select set_user_code('12345678')$$, 'user_code_invalid', '数字开头（像手机号）');
select pg_temp.expect_error($$select set_user_code('ab')$$, 'user_code_invalid', '太短');
select pg_temp.expect_error($$select set_user_code('a-b-c-d-e')$$, 'user_code_invalid', '非法字符');
select pg_temp.expect_error($$select set_user_code('tumai_kefu')$$, 'user_code_reserved', '冒充官方');
select pg_temp.check(set_user_code(' driver_ali 88 ') = 'DRIVER_ALI88', '自动大写、去空格');
select pg_temp.check((select user_code = 'DRIVER_ALI88' from profiles where id = :CD), '已保存');
select pg_temp.check(set_user_code('driver_ali88') = 'DRIVER_ALI88', '改成同一个不算一次');
select pg_temp.expect_error($$select set_user_code('DRIVER_BOB99')$$, 'user_code_too_soon', '30 天内只能改一次');
select pg_temp.expect_error($$update profiles set user_code = 'HACKER01' where id = auth.uid()$$, '', '不能直接改');
-- 别人不能用已被占用的 ID
select set_config('request.jwt.claim.sub', :CO, false);
select pg_temp.expect_error($$select set_user_code('driver_ali88')$$, 'user_code_taken', 'ID 已被占用');
reset role;
select set_config('request.jwt.claim.sub', '', false);
-- 30 天后可以再改
update profiles set user_code_changed_at = now() - interval '31 days' where id = :CD;
set role authenticated;
select set_config('request.jwt.claim.sub', :CD, false);
select pg_temp.check(set_user_code('DRIVER_BOB99') = 'DRIVER_BOB99', '30 天后可再改');
-- 旧 ID 释放，可被查找到的是新 ID
reset role;
select set_config('request.jwt.claim.sub', '', false);
select pg_temp.check(not exists (select 1 from profiles where user_code = 'DRIVER_ALI88'), '旧 ID 已释放');
select 'USER CODE TESTS PASSED';
